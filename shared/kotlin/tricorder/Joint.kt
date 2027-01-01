package tricorder

import android.app.Activity
import android.app.ActivityOptions
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build.VERSION.SDK_INT
import java.util.concurrent.Executors

/** AwayTeamKit and PADDLauncher as one: settings that both follow, and the way from one to the other. Each app has the same small list; a change is written to both. Only names and values from [check] are taken, and only from an app with the same signature. */
object Joint {
    const val KIT = "org.handscanner.tr580"; const val LAUNCHER = "org.handscanner.padd"
    /** What can be shared. */
    val KEYS = listOf("era", "sound", "language", "light")
    const val PAGE = "org.handscanner.PAGE"
    private val worker = Executors.newSingleThreadExecutor()
    private fun notes(c: Context) = c.getSharedPreferences("joint", 0)
    private fun other(c: Context) = if (c.packageName == KIT) LAUNCHER else KIT
    fun check(k: String, v: String) = when (k) { "joined", "share.era", "share.sound", "share.language", "share.light", "sound", "roof" -> v == "1" || v == "0"; "era" -> Era.entries.any { it.name == v }; "language" -> Regex("[A-Za-z-]{0,7}").matches(v); "light" -> Regex("[0-9]").matches(v); else -> false }
    /** The other app is here, and new enough to answer. */
    fun here(c: Context) = c.packageManager.resolveContentProvider(other(c) + ".joint", 0) != null
    fun joined(c: Context) = notes(c).getString("joined", "0") == "1" && here(c)
    fun shares(c: Context, k: String) = notes(c).getString("share.$k", "1") == "1"
    /** The common value, if [k] is shared. */
    fun value(c: Context, k: String): String? = if (joined(c) && shares(c, k)) notes(c).getString(k, null) else null
    internal fun keep(c: Context, v: Map<String, String>) { val e = notes(c).edit(); for ((k, x) in v) if (check(k, x)) e.putString(k, x); e.commit() }
    internal fun all(c: Context) = notes(c).all.mapNotNull { (k, v) -> (v as? String)?.takeIf { check(k, it) }?.let { k to it } }.toMap()
    private fun row(v: Map<String, String>) = ContentValues().apply { for ((k, x) in v) put(k, x) }
    private fun send(c: Context, v: Map<String, String>) { val app = c.applicationContext; val to = Uri.parse("content://${other(c)}.joint"); worker.execute { if (!runCatching { app.contentResolver.update(to, row(v), null, null) > 0 }.getOrDefault(false)) notes(app).edit().putStringSet("unsent", unsent(app) + v.keys).commit() } }
    private fun unsent(c: Context) = notes(c).getStringSet("unsent", null).orEmpty().toSet()
    /** What did not arrive, for example because the other app was just being renewed. */
    private fun again(c: Context) { val left = unsent(c); if (left.isEmpty() || !here(c)) return; notes(c).edit().remove("unsent").commit(); val v = all(c).filterKeys { it in left && (joined(c) || it !in KEYS) }; if (v.isNotEmpty()) send(c, v) }
    /** This app's own setting is now [v]. It is told to the other one when both follow it. */
    fun put(c: Context, k: String, v: String) { if (notes(c).getString(k, null) == v) return; keep(c, mapOf(k to v)); if (joined(c) && shares(c, k)) send(c, mapOf(k to v)) }
    fun share(c: Context, k: String, on: Boolean) { val v = mapOf("share.$k" to if (on) "1" else "0") + (notes(c).getString(k, null)?.takeIf { on }?.let { mapOf(k to it) } ?: emptyMap()); keep(c, v); send(c, v) }
    fun part(c: Context) { val v = mapOf("joined" to "0"); keep(c, v); send(c, v) }
    /** [theirs]: both take the settings of the other app, otherwise those of this one. [then] comes on a thread of its own, with false when the other app gave no answer. */
    fun join(c: Context, theirs: Boolean, then: (Boolean) -> Unit) { val app = c.applicationContext; val to = Uri.parse("content://${other(c)}.joint"); worker.execute { then(runCatching {
        val got = app.contentResolver.query(to, null, null, null, null)!!.use { q -> generateSequence { if (q.moveToNext()) q.getString(0) to q.getString(1) else null }.toMap() }
        keep(app, got.filterKeys { it in KEYS && theirs || it == "roof" && app.packageName == KIT }) // the upper row is the launcher's
        keep(app, KEYS.associate { "share.$it" to "1" } + ("joined" to "1")); check(app.contentResolver.update(to, row(all(app)), null, null) > 0) }.onFailure { keep(app, mapOf("joined" to "0")) }.isSuccess) } }
    /** Once at a start: the other app may have been installed anew, and then knows nothing of this. */
    fun meet(c: Context) { again(c); if (!joined(c)) return; val app = c.applicationContext; worker.execute { runCatching { val q = app.contentResolver.query(Uri.parse("content://${other(app)}.joint"), null, null, null, null)!!.use { q -> generateSequence { if (q.moveToNext()) q.getString(0) to q.getString(1) else null }.toMap() }; if (q["joined"] != "1") keep(app, mapOf("joined" to "0")) } } }
    /** Opens the other app; joined, without any movement in between, as if it were a page of this one. */
    fun cross(a: Activity, page: String): Boolean { val i = a.packageManager.getLaunchIntentForPackage(other(a)) ?: return false; i.putExtra(PAGE, page); if (!joined(a)) return runCatching { a.startActivity(i) }.isSuccess
        i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION); val o = ActivityOptions.makeCustomAnimation(a, 0, 0); if (SDK_INT >= 33) o.setSplashScreenStyle(android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
        return runCatching { a.startActivity(i, o.toBundle()); if (SDK_INT < 34) @Suppress("DEPRECATION") a.overridePendingTransition(0, 0) }.isSuccess }
}
/** Lets the sibling read and write the common settings. */
class JointProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor = MatrixCursor(arrayOf("name", "value")).apply { for ((k, v) in Joint.all(context!!)) addRow(arrayOf(k, v)) }
    override fun update(uri: Uri, v: ContentValues?, w: String?, a: Array<String>?): Int { val m = v?.keySet().orEmpty().associateWith { v!!.getAsString(it).orEmpty() }.filter { Joint.check(it.key, it.value) }; Joint.keep(context!!, m); return m.size }
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, v: ContentValues?) = null
    override fun delete(uri: Uri, w: String?, a: Array<String>?) = 0
}
