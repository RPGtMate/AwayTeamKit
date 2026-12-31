package tricorder

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import java.util.concurrent.Executors

enum class Page(val title: String) { HOME("HOME"), APPS("APPS"), FOLDERS("FOLDERS"), AGENDA("AGENDA"), TASKS("TASKS"), PEOPLE("CONTACTS"), SETUP("SETUP") }

/** What the user has set. */
class Settings(c: Context) { private val p = c.getSharedPreferences("padd", 0)
    var era: Era get() = Era.entries.firstOrNull { it.name == p.getString("era", "") && it in PALETTES } ?: Era.TNG; set(v) = p.edit().putString("era", v.name).apply()
    private fun flag(k: String, d: Boolean) = object { operator fun getValue(o: Any?, x: Any?) = p.getBoolean(k, d); operator fun setValue(o: Any?, x: Any?, v: Boolean) = p.edit().putBoolean(k, v).apply() }
    var sound by flag("sound", true); var icons by flag("icons", false); var updates by flag("updates", true); var welcomed by flag("welcomed", false)
    var asked: String get() = p.getString("asked", "")!!; set(v) = p.edit().putString("asked", v).apply()
    /** Three crashes within ten minutes of each other: something here cannot be repaired by starting again. */
    val broken get() = p.getInt("crashes", 0) >= 3
    fun crashed() { val now = System.currentTimeMillis(); val n = if (now - p.getLong("crash", 0) in 0..600000) p.getInt("crashes", 0) + 1 else 1; p.edit().putLong("crash", now).putInt("crashes", n).commit() }
    fun healed() { p.edit().remove("crashes").commit() }
    /** A layout that cannot be read is kept aside, not thrown away. */
    fun layout(): Layout { val s = p.getString("layout", null) ?: return Layout(); return runCatching { Layout.read(s) }.getOrElse { p.edit().putString("layout-broken", s).apply(); Layout() } }
    fun keep(l: Layout) = p.edit().putString("layout", l.json().toString()).apply()
    fun forget() = p.edit().remove("layout").commit()
}

class HomeActivity : Activity() {
    lateinit var set: Settings; lateinit var catalog: Catalog; lateinit var layout: Layout; lateinit var cloud: Cloud; lateinit var local: Local; private lateinit var beeps: Beeps; private lateinit var fetch: Fetch
    val look get() = PALETTES.getValue(set.era); val records get() = beeps.records; val theirs get() = beeps.theirs
    val main = Handler(Looper.getMainLooper()); private val worker = Executors.newFixedThreadPool(3)
    var page = Page.HOME; var folder: Folder? = null; var wall = false; private var board: Deck? = null; private var alive = false; private var simple = false
    // What the calendar, the task lists and the address books have given.
    var kept: Cloud.Kept? = null; var events: List<Event> = emptyList(); var tasks: List<Task> = emptyList(); var people: List<Person> = emptyList(); var loading = false; var trouble = ""; private var read = 0L; private var asked = 0L
    /** Tasks that were ticked just now stay in the list until the next reading. */
    val ticked = HashSet<String>()

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); set = Settings(this); Words.start(this)
        simple = set.broken; watch()
        if (simple) return plain()
        layout = set.layout(); cloud = Cloud(this); local = Local(this); fetch = Fetch(this, BuildConfig.UPDATES)
        beeps = Beeps(this).apply { on = set.sound; use(set.era) }; catalog = Catalog(applicationContext) { refresh() }
        window.decorView.setBackgroundColor(0xFF000000.toInt()); val b = Deck(this); board = b; setContentView(b); insets(b)
        val f = IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_BATTERY_CHANGED) }; registerReceiver(clock, f)
        if (SDK_INT >= 33) registerReceiver(installer, IntentFilter(fetch.action), RECEIVER_NOT_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(installer, IntentFilter(fetch.action), android.Manifest.permission.INSTALL_PACKAGES, null)
        if (SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        work({ runCatching { records.meet() }.getOrDefault(false) }) { if (it) beeps.use(set.era); if (records.old && set.asked != Community.STAMP) newSounds() }
        work({ cloud.kept() }) { kept = it; if (it != null) gather() }
        if (!set.welcomed) welcome() else if (saved == null && set.updates) update(false) }
    /** Counts crashes before Android ends the app. */
    private fun watch() { if (watched) return; watched = true; val next = Thread.getDefaultUncaughtExceptionHandler(); val s = set; Thread.setDefaultUncaughtExceptionHandler { t, e -> runCatching { s.crashed() }; next?.uncaughtException(t, e) } }
    private fun insets(b: View) { if (SDK_INT >= 30) b.setOnApplyWindowInsetsListener { v, i -> val x = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()); v.setPadding(x.left, x.top, x.right, x.bottom); WindowInsets.CONSUMED } else b.fitsSystemWindows = true }

    private val clock = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (alive) { if (i.action == Intent.ACTION_TIME_TICK && System.currentTimeMillis() - read > 30 * 60000) load() else if (today != java.util.Calendar.getInstance()[java.util.Calendar.DAY_OF_YEAR]) gather(); board?.tick() } } }
    private val installer = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { when (val s = i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -1)) {
        android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION -> { @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT); if (ask != null) go(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        android.content.pm.PackageInstaller.STATUS_SUCCESS, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
        else -> { beep("denied"); say(t("THE UPDATE WAS NOT INSTALLED") + " ($s)") } } } }

    override fun onResume() { super.onResume(); alive = true; if (simple) return; if (wall) wall(true); board?.tick(); if (page == Page.SETUP) refresh(); if (System.currentTimeMillis() - read > 10 * 60000) load() else gather() }
    override fun onPause() { alive = false; super.onPause() }
    override fun onDestroy() { main.removeCallbacksAndMessages(null); if (!simple && board != null) { runCatching { unregisterReceiver(clock) }; runCatching { unregisterReceiver(installer) }; catalog.close(); beeps.close() }; worker.shutdown(); super.onDestroy() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (!simple) show(Page.HOME) }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); board?.let { it.post { it.build() } } }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f && wall) wall(true) }
    @Deprecated("before Android 13") override fun onBackPressed() = back()
    /** A Home screen has nothing behind it. */
    private fun back() { if (simple) return; when { folder != null -> { folder = null; beep("close"); refresh() }; wall -> wall(false); page != Page.HOME -> { beep("close"); show(Page.HOME) } } }

    fun beep(c: String) { if (!simple) beeps.play(c) }
    fun sound(on: Boolean) { set.sound = on; beeps.on = on; beeps.use(set.era); beep("ok") }
    fun era(e: Era) { set.era = e; beeps.use(e); beep("ok"); board?.build() }
    fun freshSounds() = beeps.use(set.era)
    fun show(p: Page) { board?.let { quiet(it) }; page = p; folder = null; board?.build() }
    fun refresh() { board?.fill() }
    fun keep() { for (k in layout.used()) catalog[k]?.let { layout.labels[k] = it.label }; layout.labels.keys.retainAll(layout.used()); set.keep(layout); refresh() }
    fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    fun <T> work(what: () -> T, then: (T) -> Unit) { if (!worker.isShutdown) worker.execute { val r = what(); main.post { if (!isDestroyed) then(r) } } }
    fun go(i: Intent): Boolean = try { startActivity(i); true } catch (e: android.content.ActivityNotFoundException) { beep("denied"); say(t("NO APP ON THIS DEVICE CAN DO THAT")); false } catch (e: SecurityException) { beep("denied"); false }
    fun name(key: String) = catalog[key]?.label ?: layout.labels[key] ?: key.substringBefore('/')
    fun open(key: String) { if (catalog.ready && catalog[key] == null) return lost(key); beep("open"); if (!catalog.open(key)) { beep("denied"); say(t("THE APP COULD NOT BE OPENED")) } }
    @Suppress("DEPRECATION") fun wall(on: Boolean) { wall = on; if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (SDK_INT >= 30) window.insetsController?.let { it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; if (on) it.hide(WindowInsets.Type.systemBars()) else it.show(WindowInsets.Type.systemBars()) } else window.decorView.systemUiVisibility = if (on) View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE else 0; refresh() }

    /** Reads the cloud again, then everything of this device. */
    fun load(byHand: Boolean = false) { if (loading || !byHand && System.currentTimeMillis() - asked < 60000) return; asked = System.currentTimeMillis(); if (!cloud.on) { read = asked; return gather() }; loading = true; refresh()
        work({ runCatching { cloud.load(System.currentTimeMillis(), 60) }.exceptionOrNull() to cloud.kept() }) { (e, k) -> loading = false; if (k != null) kept = k; if (e == null) read = System.currentTimeMillis()
            trouble = when { e is Cloud.Denied -> t("NEXTCLOUD REFUSES THE PASSWORD. CONNECT AGAIN IN SETUP."); e != null -> t("NO CONNECTION TO NEXTCLOUD"); k?.failed?.isNotEmpty() == true -> t("NOT READ: %s", k.failed.joinToString()); else -> "" }
            if (byHand) beep(if (e == null) "ok" else "denied"); if (e == null) ticked.clear(); gather() } }
    private var today = 0
    fun gather() { today = java.util.Calendar.getInstance()[java.util.Calendar.DAY_OF_YEAR]; val k = kept.takeIf { cloud.on }; work({ val now = System.currentTimeMillis(); val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        Triple(mergeEvents(local.events(today, now + 60 * 86400000L) + k?.events.orEmpty().filter { it.to > today || it.from >= today }), mergeTasks(local.tasks() + k?.tasks.orEmpty()), mergePeople(local.people() + k?.people.orEmpty())) }) { (e, t, p) -> events = e; tasks = t; people = p; refresh() } }

    private var given: ((Boolean) -> Unit)? = null
    fun ask(vararg p: String, then: (Boolean) -> Unit) { if (SDK_INT < 23 || p.all(local::may)) return then(true); given = then; requestPermissions(p, 1) }
    override fun onRequestPermissionsResult(n: Int, p: Array<String>, r: IntArray) { super.onRequestPermissionsResult(n, p, r); val ok = r.isNotEmpty() && r.all { it == 0 }; given?.invoke(ok); given = null; if (!ok) { beep("denied"); say(t("WITHOUT THE PERMISSION THIS PAGE STAYS EMPTY. IT CAN BE GIVEN LATER IN THE SETTINGS OF THE DEVICE.")) }; gather() }
    override fun onActivityResult(n: Int, r: Int, i: Intent?) { super.onActivityResult(n, r, i); val u = i?.data; if (r == RESULT_OK && u != null) when (n) { SAVE -> saveCopy(u); READ -> readCopy(u) }; refresh() }

    /** After several starts that ended at once: every app, and ways out, without anything that could fail. */
    private fun plain() { val pm = packageManager; val all = runCatching { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0) }.getOrDefault(emptyList()).map { it.loadLabel(pm).toString() to it.activityInfo }.sortedBy { it.first.lowercase() }
        val top = listOf(t("SIMPLE MODE: TRY THE NORMAL SCREEN AGAIN") to { set.healed(); recreate() }, t("CHOOSE ANOTHER HOME APP") to { runCatching { startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) }; Unit }, t("FORGET MY FAVOURITES AND FOLDERS") to { set.forget(); set.healed(); recreate() })
        setContentView(android.widget.ListView(this).apply { fitsSystemWindows = true; adapter = android.widget.ArrayAdapter(this@HomeActivity, android.R.layout.simple_list_item_1, top.map { it.first } + all.map { it.first })
            setOnItemClickListener { _, _, i, _ -> if (i < top.size) top[i].second() else all[i - top.size].second.let { a -> runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(a.packageName, a.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } } }) }

    fun update(byHand: Boolean) { if (BuildConfig.UPDATES.isEmpty()) return; work({ runCatching { fetch.ask() } }) { g -> val r = g.getOrNull()
        if (r != null && newer(r.version, BuildConfig.VERSION_NAME)) { beep("open"); Panel(this, look, t("VERSION %s IS READY", r.version), r.notes).key(t("LOAD AND INSTALL")) { say(t("LOADING…")); work({ runCatching { fetch.load(r) { } }.isSuccess }) { if (!it) { beep("denied"); say(t("THE UPDATE COULD NOT BE LOADED")) } } }.shut(t("LATER")) }
        else if (byHand) { val ok = g.isSuccess || g.exceptionOrNull() is java.io.FileNotFoundException; beep(if (ok) "ok" else "denied"); say(t(if (ok) "NO NEWER VERSION" else "NO CONNECTION")) } } }
    companion object { private var watched = false; const val SAVE = 11; const val READ = 12 }
}
