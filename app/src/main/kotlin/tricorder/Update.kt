package tricorder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** "v1.10.0" is newer than "1.9": compared number by number. A version that cannot be read is never newer. */
fun newer(there: String, here: String): Boolean {
    fun parts(s: String): List<Int>? = Regex("""^v?(\d+(?:\.\d+)*)$""").find(s.trim())?.groupValues?.get(1)?.split('.')?.map { it.toIntOrNull() ?: return null }
    val a = parts(there) ?: return false; val b = parts(here) ?: return false
    for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
    return false
}

class Release(val version: String, val notes: String, val url: String, val size: Long, val sha256: String?)

/** Asks the releases of the project at a start. Nothing is loaded or installed before a press, and Android itself accepts only the same signature. */
class Updater(private val app: Context, private val scope: CoroutineScope, private val say: (Boolean, String) -> Unit) {
    private val prefs = app.getSharedPreferences("settings", 0)
    val possible = BuildConfig.UPDATES.isNotEmpty()
    var on by mutableStateOf(prefs.getBoolean("updates", true)); private set
    var offer by mutableStateOf<Release?>(null); private set
    /** From 0 to 100 while it loads, otherwise less than 0. */
    var percent by mutableIntStateOf(-1); private set
    private val action = app.packageName + ".INSTALL"
    private val answer = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> { @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT); if (ask != null) runCatching { app.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> say(false, "THE UPDATE WAS NOT INSTALLED")
        } } }
    init { ContextCompat.registerReceiver(app, answer, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED) }
    fun close() { runCatching { app.unregisterReceiver(answer) } }
    fun flip() { on = !on; prefs.edit().putBoolean("updates", on).apply(); if (on) check(true) }
    fun later() { if (percent < 0) offer = null }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10000; readTimeout = 20000; setRequestProperty("User-Agent", "app"); setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream"); if (responseCode == 404) throw java.io.FileNotFoundException(url); if (responseCode != 200) error("HTTP $responseCode") }
    /** [asked]: by a press, so it also answers when there is nothing new. */
    fun check(asked: Boolean = false) { if (possible && (on || asked) && percent < 0) scope.launch {
        val got = withContext(Dispatchers.IO) { runCatching { read(open(BuildConfig.UPDATES).inputStream.bufferedReader().use { it.readText() }) } }
        val r = got.getOrNull(); val answered = got.isSuccess || got.exceptionOrNull() is java.io.FileNotFoundException // no release yet is an answer too
        if (r != null && newer(r.version, BuildConfig.VERSION_NAME)) offer = r else if (asked) say(answered, if (answered) "NO NEWER VERSION" else "NO CONNECTION")
    } }
    private fun read(s: String): Release? { val j = JSONObject(s); val all = j.getJSONArray("assets"); val f = (0 until all.length()).map { all.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
        return Release(j.getString("tag_name").removePrefix("v"), j.optString("body").trim(), f.getString("browser_download_url"), f.optLong("size"), f.optString("digest").takeIf { it.startsWith("sha256:") }?.substring(7)) }

    fun load() { val r = offer ?: return; if (percent >= 0) return; percent = 0; scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching {
            val file = File(app.cacheDir, "update.apk"); val sum = MessageDigest.getInstance("SHA-256"); var n = 0L
            open(r.url).inputStream.use { from -> file.outputStream().use { to -> val b = ByteArray(65536); while (true) { val k = from.read(b); if (k < 0) break; to.write(b, 0, k); sum.update(b, 0, k); n += k; if (r.size > 0) percent = (n * 100 / r.size).toInt().coerceIn(0, 100) } } }
            if (r.sha256 != null && !sum.digest().joinToString("") { "%02x".format(it) }.equals(r.sha256, true)) error("not the file of the release")
            install(file); file.delete()
        }.isSuccess }
        percent = -1; if (ok) offer = null else say(false, "THE UPDATE COULD NOT BE LOADED")
    } }
    private fun install(f: File) {
        val all = app.packageManager.packageInstaller; val id = all.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setSize(f.length()) })
        all.openSession(id).use { s ->
            s.openWrite("app", 0, f.length()).use { to -> f.inputStream().use { it.copyTo(to) }; s.fsync(to) }
            s.commit(PendingIntent.getBroadcast(app, id, Intent(action).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)).intentSender)
        }
    }
}

/** The question, over whatever is shown. */
@Composable fun UpdateOffer(u: Updater) { val r = u.offer ?: return
    androidx.activity.compose.BackHandler { u.later() }
    Question(t("VERSION %s IS READY", r.version), r.notes, u.percent, { u.later() }) { u.load() }
}
@Composable fun Question(title: String, text: String, percent: Int, later: (() -> Unit)?, yes: () -> Unit) { val none = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.72f)).clickable(none, null) { }.safeDrawingPadding().padding(22.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).background(Color.Black, RoundedCornerShape(18.dp)).border(2.dp, PEACH, RoundedCornerShape(18.dp)).padding(18.dp)) {
            Say(t(title), 24.sp, PEACH, lines = 2)
            if (text.isNotEmpty()) Column(Modifier.padding(top = 8.dp).heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { Say(t(text), 15.sp, Color(0xFFE8E4DC), lines = 60) }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(42.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (later == null) Pill("OK", GREEN, Modifier.fillMaxWidth().fillMaxHeight()) { yes() }
                else if (percent < 0) { Pill("LATER", LILAC, Modifier.weight(1f).fillMaxHeight()) { later() }; Pill("UPDATE", GREEN, Modifier.weight(1f).fillMaxHeight()) { yes() } }
                else Pill(t("LOADING: %s", "$percent %"), LILAC, Modifier.fillMaxWidth().fillMaxHeight()) { }
            }
        }
    }
}
