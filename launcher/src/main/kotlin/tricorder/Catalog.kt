package tricorder

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import java.text.Collator
import java.util.concurrent.Executors

class Entry(val key: String, val label: String, val pack: String, val info: LauncherActivityInfo, val work: Boolean)
/** All apps that can be started, in every profile that Android shows to this app. */
class Catalog(private val context: Context, private val changed: () -> Unit) {
    private val apps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps; private val users = context.getSystemService(Context.USER_SERVICE) as UserManager
    private val main = Handler(Looper.getMainLooper()); private val worker = Executors.newSingleThreadExecutor()
    var all: List<Entry> = emptyList(); private set
    var ready = false; private set
    private var byKey: Map<String, Entry> = emptyMap()
    val own = users.getSerialNumberForUser(android.os.Process.myUserHandle()).toString()
    private val icons = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }
    private val again = Runnable { load() }
    private fun soon() { main.removeCallbacks(again); main.postDelayed(again, 400) }
    @Volatile private var age = 0
    /** The pictures may be others now, also those that are being made. */
    private fun anew() { age++; icons.evictAll(); soon() }
    private val watch = object : LauncherApps.Callback() {
        override fun onPackageAdded(p: String, u: UserHandle) = anew(); override fun onPackageRemoved(p: String, u: UserHandle) = anew(); override fun onPackageChanged(p: String, u: UserHandle) = anew()
        override fun onPackagesAvailable(p: Array<String>, u: UserHandle, r: Boolean) = soon(); override fun onPackagesUnavailable(p: Array<String>, u: UserHandle, r: Boolean) = soon() }
    init { apps.registerCallback(watch, main); load() }
    fun close() { apps.unregisterCallback(watch); worker.shutdown() }
    private fun load() { if (!worker.isShutdown) worker.execute {
        val sort = Collator.getInstance(); val me = android.os.Process.myUserHandle()
        val list = runCatching { users.userProfiles.flatMap { u -> val n = users.getSerialNumberForUser(u); runCatching { apps.getActivityList(null, u) }.getOrDefault(emptyList()).filter { it.componentName.packageName != context.packageName }.map { i ->
            Entry(i.componentName.flattenToString() + "#" + n, i.label?.toString().orEmpty().trim().ifEmpty { i.componentName.packageName }, i.componentName.packageName, i, u != me) } } }.getOrDefault(emptyList())
            .sortedWith { a, b -> sort.compare(a.label, b.label).let { if (it != 0) it else a.key.compareTo(b.key) } }
        main.post { all = list; byKey = list.associateBy { it.key }; ready = true; changed() } } }
    operator fun get(key: String) = byKey[key]
    private fun place(key: String): Pair<ComponentName, UserHandle>? { val c = ComponentName.unflattenFromString(key.substringBeforeLast('#')) ?: return null; val u = users.getUserForSerialNumber(key.substringAfterLast('#').toLongOrNull() ?: return null) ?: return null; return c to u }
    fun open(key: String): Boolean = runCatching { val (c, u) = place(key)!!; apps.startMainActivity(c, u, null, null) }.isSuccess
    fun about(key: String): Boolean = runCatching { val (c, u) = place(key)!!; apps.startAppDetailsActivity(c, u, null, null) }.isSuccess
    /** Apps by what they are for: what they say themselves (Android 8 or newer), and the kinds of app that Android knows by an intent. */
    fun kinds(): Map<String, List<String>> { val out = linkedMapOf<String, MutableList<String>>(); val pm = context.packageManager; val done = HashSet<String>(); fun put(n: String, e: Entry) { if (done.add(e.key)) out.getOrPut(n) { mutableListOf() } += e.key }
        for (e in all) { val i = runCatching { e.info.applicationInfo }.getOrNull() ?: continue; @Suppress("DEPRECATION") val game = i.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME != 0
            val n = if (game) "GAMES" else if (android.os.Build.VERSION.SDK_INT < 26) null else when (i.category) { 0 -> "GAMES"; 1 -> "MUSIC AND SOUND"; 2 -> "VIDEO"; 3 -> "PICTURES"; 4 -> "MESSAGES"; 5 -> "NEWS"; 6 -> "MAPS"; 7 -> "WORK TOOLS"; else -> null }; if (n != null) put(n, e) }
        for ((n, c) in listOf("MUSIC AND SOUND" to "MUSIC", "PICTURES" to "GALLERY", "MAPS" to "MAPS", "MESSAGES" to "MESSAGING", "MESSAGES" to "EMAIL", "MESSAGES" to "CONTACTS", "WORK TOOLS" to "CALENDAR", "WORK TOOLS" to "CALCULATOR")) for (r in runCatching { pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory("android.intent.category.APP_$c"), 0) }.getOrDefault(emptyList())) all.filter { it.pack == r.activityInfo.packageName }.forEach { put(n, it) }
        return out }
    /** From the store of ready pictures, or later through [then]. */
    fun icon(e: Entry, size: Int, then: (Bitmap) -> Unit) { icons.get(e.key)?.let { return then(it) }
        if (!worker.isShutdown) worker.execute { val n = age; val b = runCatching { val d = e.info.getBadgedIcon(0); Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, size, size); d.draw(Canvas(it)) } }.getOrNull() ?: return@execute; if (n == age) icons.put(e.key, b); main.post { then(b) } } }
}
