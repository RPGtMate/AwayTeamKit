package tricorder

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** The steps of an update, for a background thread: ask, load, compare the sum, hand over to Android, which accepts only the same signature. */
class Fetch(private val app: Context, private val from: String) {
    val action = app.packageName + ".INSTALL"
    private fun open(url: String) = Trust.open(app, url).apply { connectTimeout = 10000; readTimeout = 20000; setRequestProperty("User-Agent", "app"); setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream"); if (responseCode == 404) throw java.io.FileNotFoundException(url); if (responseCode != 200) error("HTTP $responseCode") }
    fun ask(): Release? = read(open(from).inputStream.bufferedReader().use { it.readText() })
    private fun read(s: String): Release? { val j = JSONObject(s); val all = j.getJSONArray("assets"); val f = (0 until all.length()).map { all.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
        return Release(j.getString("tag_name").removePrefix("v"), newsOf(j), f.getString("browser_download_url"), f.optLong("size"), f.optString("digest").takeIf { it.startsWith("sha256:") }?.substring(7)) }

    fun load(r: Release, step: (Int) -> Unit) {
        val file = File(app.cacheDir, "update.apk"); val sum = MessageDigest.getInstance("SHA-256"); var n = 0L
        open(r.url).inputStream.use { from -> file.outputStream().use { to -> val b = ByteArray(65536); while (true) { val k = from.read(b); if (k < 0) break; to.write(b, 0, k); sum.update(b, 0, k); n += k; if (r.size > 0) step((n * 100 / r.size).toInt().coerceIn(0, 100)) } } }
        if (r.sha256 != null && !sum.digest().joinToString("") { "%02x".format(it) }.equals(r.sha256, true)) error("not the file of the release")
        install(file); file.delete()
    }
    private fun install(f: File) {
        val all = app.packageManager.packageInstaller; val id = all.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setSize(f.length()) })
        try { all.openSession(id).use { s ->
            s.openWrite("app", 0, f.length()).use { to -> f.inputStream().use { it.copyTo(to) }; s.fsync(to) }
            s.commit(PendingIntent.getBroadcast(app, id, Intent(action).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)).intentSender)
        } } catch (e: Exception) { runCatching { all.abandonSession(id) }; throw e } // otherwise the half copy stays on the device
    }
}
