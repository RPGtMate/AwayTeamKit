package tricorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Asks the releases of the project at a start. Nothing is loaded or installed before a press, and Android itself accepts only the same signature. */
class Updater(private val app: Context, private val scope: CoroutineScope, private val say: (Boolean, String) -> Unit) {
    private val prefs = app.getSharedPreferences("settings", 0)
    val possible = BuildConfig.UPDATES.isNotEmpty()
    var on by mutableStateOf(prefs.getBoolean("updates", true)); private set
    var offer by mutableStateOf<Release?>(null); private set
    /** From 0 to 100 while it loads, otherwise less than 0. */
    var percent by mutableIntStateOf(-1); private set
    private val fetch = Fetch(app, BuildConfig.UPDATES); private val action = fetch.action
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

    /** [asked]: by a press, so it also answers when there is nothing new. */
    fun check(asked: Boolean = false) { if (possible && (on || asked) && percent < 0) scope.launch {
        val got = withContext(Dispatchers.IO) { runCatching { fetch.ask() } }
        val r = got.getOrNull(); val answered = got.isSuccess || got.exceptionOrNull() is java.io.FileNotFoundException // no release yet is an answer too
        if (r != null && newer(r.version, BuildConfig.VERSION_NAME)) offer = r else if (asked) say(answered, if (answered) "NO NEWER VERSION" else "NO CONNECTION")
    } }
    fun load() { val r = offer ?: return; if (percent >= 0) return; percent = 0; scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching {
            fetch.load(r) { percent = it }
        }.isSuccess }
        percent = -1; if (ok) offer = null else say(false, "THE UPDATE COULD NOT BE LOADED")
    } }
}
