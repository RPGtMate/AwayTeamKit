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

enum class Page(val title: String) { HOME("HOME"), APPS("APPS"), FOLDERS("FOLDERS"), AGENDA("AGENDA"), TASKS("TASKS"), PEOPLE("CONTACTS"), SYSTEMS("SYSTEMS"), CREW("AWAY TEAM"), SETUP("SETUP") }

/** What the user has set. */
class Settings(c: Context) { private val p = c.getSharedPreferences("padd", 0)
    var era: Era get() = Era.entries.firstOrNull { it.name == p.getString("era", "") && it in PALETTES } ?: Era.TNG; set(v) = p.edit().putString("era", v.name).apply()
    /** The era that is on the screen, also when a place or AwayTeamKit has chosen it; the wallpaper follows it. */
    var shown: Era get() = Era.entries.firstOrNull { it.name == p.getString("era.now", "") && it in PALETTES } ?: era; set(v) { if (p.getString("era.now", "") != v.name) p.edit().putString("era.now", v.name).apply() }
    /** What the app may do with the lock screen: nothing, unless it is chosen. */
    var lock: Lock get() = Lock.entries.firstOrNull { it.name == p.getString("lock", "") } ?: Lock.OFF; set(v) = p.edit().putString("lock", v.name).apply()
    var frame: Frame get() = Frame.entries.firstOrNull { it.name == p.getString("frame", "") } ?: Frame.AUTO; set(v) = p.edit().putString("frame", v.name).apply()
    var size: Int get() = p.getInt("size", 100).coerceIn(SIZES.first(), SIZES.last()); set(v) = p.edit().putInt("size", v).apply()
    var light: Int get() = p.getInt("light", LIGHTS - 1).coerceIn(0, LIGHTS - 1); set(v) = p.edit().putInt("light", v).apply()
    /** How loud the sounds of the app are, in tenths. The ear hears half the power as little less, so the steps are squared. */
    var loud: Int get() = p.getInt("loud", 10).coerceIn(1, 10); set(v) = p.edit().putInt("loud", v).apply()
    var language: String get() = p.getString("language", "")!!; set(v) = p.edit().putString("language", v).apply()
    var readouts: List<Readout> get() = p.getString("readouts", "")!!.split(',').mapNotNull { n -> Readout.entries.firstOrNull { it.name == n } }.takeIf { it.size == 4 } ?: listOf(Readout.POWER, Readout.LINK, Readout.ALARM, Readout.STARDATE); set(v) = p.edit().putString("readouts", v.joinToString(",") { it.name }).apply()
    /** The three fields of the upper row above the home screen: see [upper]. */
    var tops: List<String> get() = p.getString("tops", "")!!.split(',').map { n -> n.takeIf { it == BLANK || Readout.entries.any { r -> r.name == it } }.orEmpty() }.takeIf { it.size == 3 } ?: listOf("", "", ""); set(v) = p.edit().putString("tops", v.joinToString(",")).apply()
    /** Where the places are stays in here; a saved copy of the arrangement does not hold it. */
    var places: List<Place> get() = Place.read(p.getString("places", null)); set(v) = p.edit().putString("places", Place.text(v)).apply()
    /** Chosen by hand; empty: found by the app. */
    var stay: String get() = p.getString("stay", "")!!; set(v) = p.edit().putString("stay", v).apply()
    /** The place that was found last. */
    var last: String get() = p.getString("last", "")!!; set(v) = p.edit().putString("last", v).apply()
    private fun flag(k: String, d: Boolean) = object { operator fun getValue(o: Any?, x: Any?) = p.getBoolean(k, d); operator fun setValue(o: Any?, x: Any?, v: Boolean) = p.edit().putBoolean(k, v).apply() }
    var sound by flag("sound", true); var icons by flag("icons", false); /** The row with the camera is drawn by this app, and that of Android is hidden. */ var roof by flag("roof", false); var updates by flag("updates", true); var welcomed by flag("welcomed", false)
    val due = Due(p)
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
    lateinit var set: Settings; lateinit var catalog: Catalog; lateinit var layout: Layout; lateinit var cloud: Cloud; lateinit var local: Local; lateinit var beeps: Beeps; private set; private lateinit var fetch: Fetch
    val status by lazy { Status(this) }; var places: List<Place> = emptyList(); var here: Spot? = null; private val finder = Finder(); var part: Section? = null; private val now get() = places.firstOrNull { it.spot == here }
    /** The era of the place where the device is, or the usual one. */
    val era get() = now?.era ?: set.era; val look get() = PALETTES.getValue(era); val readouts get() = set.readouts; val big get() = resources.configuration.smallestScreenWidthDp >= 600
    /** The keys at the left. The consoles have WALL among their switches below already. */
    val side get() = layout.side(big && look.skin == Skin.LCARS)
    val kit get() = packageManager.getLaunchIntentForPackage(Joint.KIT) != null; var joined = false; private set
    val records get() = beeps.records; val theirs get() = beeps.theirs
    val main = Handler(Looper.getMainLooper()); private val worker = Executors.newFixedThreadPool(3)
    var page = Page.HOME; var folder: Folder? = null; var wall = false; var board: Deck? = null; private set; private var alive = false; private var simple = false
    // What the calendar, the task lists and the address books have given.
    var kept: Cloud.Kept? = null; var events: List<Event> = emptyList(); var tasks: List<Task> = emptyList(); var people: List<Person> = emptyList(); var loading = false; var trouble = ""; private var read = 0L; private var asked = 0L
    /** Tasks that were ticked just now stay in the list until the next reading. */
    val ticked = HashSet<String>()

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); set = Settings(this); Words.choice = set.language; Words.start(this)
        simple = set.broken; watch()
        if (simple) return plain()
        layout = set.layout(); places = set.places; here = Spot.entries.firstOrNull { s -> s.name == set.stay.ifEmpty { set.last } && places.any { it.spot == s && it.on } }; cloud = Cloud(this); local = Local(this); fetch = Fetch(this, BuildConfig.UPDATES)
        beeps = Beeps(this); Joint.meet(this); twin(); dress(); if (now?.wall == true) wall = true; catalog = Catalog(applicationContext) { refresh() }
        @Suppress("DEPRECATION") (lastNonConfigurationInstance as? Stay)?.let { s -> page = s.page; part = s.part; wall = s.wall; folder = layout.folders.firstOrNull { it.id == s.folder }; if (folder == null && page == Page.FOLDERS && s.folder != null) page = Page.HOME }
        window.decorView.setBackgroundColor(0xFF000000.toInt()); val b = Deck(this); board = b; setContentView(b); insets(b); bars()
        val f = IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_BATTERY_CHANGED) }; registerReceiver(clock, f)
        if (SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        work({ runCatching { records.meet() }.getOrDefault(false) }) { if (it) beeps.use(era); if (records.old && set.asked != Community.STAMP) newSounds() }
        work({ cloud.kept() }) { kept = it; if (it != null) gather() }
        LockWatch.tune(this); if (!set.welcomed) welcome() }
    /** Counts crashes before Android ends the app. */
    private fun watch() { if (watched) return; watched = true; val next = Thread.getDefaultUncaughtExceptionHandler(); val s = set; Thread.setDefaultUncaughtExceptionHandler { t, e -> runCatching { s.crashed() }; next?.uncaughtException(t, e) } }
    private fun insets(b: View) { if (SDK_INT >= 30) window.setDecorFitsSystemWindows(false); if (SDK_INT >= 30) b.setOnApplyWindowInsetsListener { v, i -> val x = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()); v.setPadding(x.left, if (set.roof) 0 else x.top, x.right, x.bottom); WindowInsets.CONSUMED }
        else @Suppress("DEPRECATION") b.setOnApplyWindowInsetsListener { v, i -> v.setPadding(i.systemWindowInsetLeft, if (set.roof) 0 else i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); i.consumeSystemWindowInsets() } }
    /** Hides what the wall mode and the own upper row do not need. */
    @Suppress("DEPRECATION") fun bars(window: android.view.Window = this.window) { if (SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = if (set.roof) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT }
        if (SDK_INT >= 30) window.insetsController?.let { it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; val top = WindowInsets.Type.statusBars(); val low = WindowInsets.Type.navigationBars(); if (wall || set.roof) it.hide(top) else it.show(top); if (wall) it.hide(low) else it.show(low) }
        else window.decorView.systemUiVisibility = (if (wall || set.roof) View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN else 0) or if (wall) View.SYSTEM_UI_FLAG_HIDE_NAVIGATION else 0 }
    fun roof(on: Boolean) { set.roof = on; bars(); tell(); window.decorView.requestApplyInsets(); beep("ok"); board?.let { it.post { it.build() } } }

    private val clock = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (alive) { if (i.action == Intent.ACTION_TIME_TICK && Due.past(read, 30 * 60000, System.currentTimeMillis())) load() else if (today != java.util.Calendar.getInstance()[java.util.Calendar.DAY_OF_YEAR]) gather(); board?.tick(); look(); status.locate(); arrive() } } }

    override fun onResume() { super.onResume(); alive = true; if (simple) return; if (twin()) { dress(); board?.build() }; if (wall) wall(true); board?.tick(); if (page == Page.SETUP) refresh(); senses(); if (located) status.locate(); arrive(); if (Due.past(read, 10 * 60000, System.currentTimeMillis())) load() else gather(); look() }
    override fun onPause() { alive = false; if (!simple) { status.listen(false); status.stop() }; super.onPause() }
    override fun onDestroy() { main.removeCallbacksAndMessages(null); if (!simple && board != null) { runCatching { unregisterReceiver(clock) }; catalog.close(); beeps.close(); status.close() }; worker.shutdown(); super.onDestroy() }
    private class Stay(val page: Page, val part: Section?, val folder: Long?, val wall: Boolean)
    /** Android builds the panel anew when its colours change, which a new wallpaper does; the open page stays. */
    @Deprecated("") override fun onRetainNonConfigurationInstance(): Any? = if (simple) null else Stay(page, part, folder?.id, wall)
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (!simple) show(Page.HOME) }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); board?.let { it.post { it.build() } } }
    /** Old devices have a menu key; Android would open an empty menu over the panel. */
    override fun onCreatePanelMenu(id: Int, menu: android.view.Menu) = false
    override fun onKeyUp(k: Int, e: android.view.KeyEvent?): Boolean { if (k != android.view.KeyEvent.KEYCODE_MENU || simple) return super.onKeyUp(k, e); show(Page.SYSTEMS); return true }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f && (wall || !simple && set.roof)) bars() }
    @Deprecated("before Android 13") override fun onBackPressed() = back()
    /** A Home screen has nothing behind it. */
    private fun back() { if (simple) return; when { folder != null -> { folder = null; beep("close"); rebuild() }; page == Page.SETUP -> { beep("close"); if (part != null && !wide) setup(null) else show(Page.SYSTEMS) }; wall && page == Page.HOME -> wall(false); page != Page.HOME -> { beep("close"); show(Page.HOME) } } }

    fun beep(c: String) { if (!simple) beeps.play(c) }
    fun sound(on: Boolean) { set.sound = on; dress(); beep("ok") }
    /** In a place with an era of its own that one is changed. */
    fun era(e: Era) { now?.takeIf { it.era != null }?.let { it.era = e; set.places = places } ?: run { set.era = e }; dress(); beep("ok"); board?.build() }
    /** Colours, sounds and favourites of the place that is on. */
    fun dress() { val n = now; skin = look.skin; val fresh = set.shown != era; set.shown = era; if (fresh && set.lock == Lock.STILL) { val e = era; work({ runCatching { if (!Wall.follow(this, e)) set.lock = Lock.OFF } }) { if (page == Page.SETUP) refresh() } }; layout.where = n?.takeIf { it.own }?.spot?.name; beeps.on = n?.sound ?: set.sound; beeps.loud = set.loud * set.loud / 100f; beeps.use(era); tell() }
    /** Whatever is changed here goes to AwayTeamKit, if it follows. */
    fun tell() { Joint.put(this, "era", era.name); Joint.put(this, "sound", if (beeps.on) "1" else "0"); Joint.put(this, "language", set.language); Joint.put(this, "light", "${set.light}"); Joint.put(this, "roof", if (set.roof) "1" else "0") }
    /** Takes over what AwayTeamKit has changed meanwhile. In a place with a setting of its own that one is changed. True if something is different now. */
    fun twin(): Boolean { val was = joined; joined = Joint.joined(this); layout.joined = joined; var new = was != joined; val n = now
        Joint.value(this, "era")?.let { v -> Era.entries.firstOrNull { it.name == v } }?.takeIf { it != era }?.let { if (n?.era != null) { n.era = it; set.places = places } else set.era = it; new = true }
        Joint.value(this, "sound")?.let { it == "1" }?.takeIf { it != (n?.sound ?: set.sound) }?.let { if (n?.sound != null) { n.sound = it; set.places = places } else set.sound = it; new = true }
        Joint.value(this, "language")?.takeIf { it != set.language }?.let { set.language = it; Words.choice = it; Words.start(this); new = true }
        Joint.value(this, "light")?.toIntOrNull()?.takeIf { it != set.light && it in 0 until LIGHTS }?.let { set.light = it; new = true }; return new }
    fun language(l: String) { set.language = l; Words.choice = l; Words.start(this); tell(); beep("ok"); board?.build() }
    val wide get() = board?.wide == true
    fun enter(f: Folder) { board?.let { quiet(it) }; page = Page.FOLDERS; part = null; folder = f; board?.build() }
    fun setup(p: Section?) { board?.let { quiet(it) }; part = p; page = Page.SETUP; folder = null; board?.build() }
    fun nameOf(s: Spot) = places.firstOrNull { it.spot == s }?.name?.ifEmpty { null } ?: t(s.title)
    fun seek() { board?.seek() }; fun rebuild() { board?.build() }; fun tick() { board?.tick() }
    /** All readouts of the home screen, with those chosen for the upper row. */
    private fun seen() = readouts + if (set.roof) Readout.entries.filter { it.name in set.tops } else emptyList()
    private val located get() = places.any { it.on && it.fix != null } || seen().any { it.located } || page == Page.SYSTEMS
    /** Sensors run only while something shows them. */
    fun senses() = status.listen(alive && (page == Page.SYSTEMS || page == Page.HOME && seen().any { it == Readout.LIGHT || it == Readout.AIR }))
    /** A better position has come. */
    fun moved() { arrive(); board?.tick() }
    /** Looks where the device is, and puts on what belongs there. [by]: chosen by hand. */
    fun arrive(by: Boolean = false) { if (simple || !alive && !by) return; val hand = Spot.entries.firstOrNull { s -> s.name == set.stay && places.any { it.spot == s && it.on } }; val to = hand ?: finder.where(places, here, status.ssid(), status.near(), System.currentTimeMillis()); if (to == here && !by) return
        val was = now?.wall; val before = here; here = to; set.last = to?.name.orEmpty(); dress(); val n = now; val on = n?.wall ?: if (was != null) false else wall; if (on != wall) wall(on)
        if (to != before) { if (to != null) { beep("open"); say(nameOf(to)) }; n?.page?.takeIf { page == Page.HOME && it != Page.HOME && folder == null }?.let { page = it } }; board?.build(); senses() }
    /** After the places were changed in the setup. */
    fun settle() { set.places = places; if (here != null && places.none { it.spot == here && it.on }) here = null; if (set.stay.isNotEmpty() && places.none { it.spot.name == set.stay && it.on }) set.stay = ""; arrive(true) }
    fun freshSounds() = beeps.use(era)
    fun show(p: Page) { board?.let { quiet(it) }; page = p; part = null; folder = null; board?.build(); senses(); if (p == Page.SYSTEMS) status.locate() }
    fun refresh() { board?.fill() }
    fun keep() { for (k in layout.used()) catalog[k]?.let { layout.labels[k] = it.label }; layout.labels.keys.retainAll(layout.used()); set.keep(layout); refresh() }
    fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    fun <T> work(what: () -> T, then: (T) -> Unit) { if (!worker.isShutdown) worker.execute { val r = what(); main.post { if (!isDestroyed) then(r) } } }
    fun go(i: Intent): Boolean = try { startActivity(i); true } catch (e: android.content.ActivityNotFoundException) { beep("denied"); say(t("NO APP ON THIS DEVICE CAN DO THAT")); false } catch (e: SecurityException) { beep("denied"); false }
    fun name(key: String) = catalog[key]?.label ?: layout.labels[key] ?: key.substringBefore('/')
    fun open(key: String) { if (catalog.ready && catalog[key] == null) return lost(key); beep("open"); if (!catalog.open(key)) { beep("denied"); say(t("THE APP COULD NOT BE OPENED")) } }
    @Suppress("DEPRECATION") fun wall(on: Boolean) { wall = on; if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        bars(); refresh() }

    /** Reads the cloud again, then everything of this device. */
    fun load(byHand: Boolean = false) { if (loading || !byHand && !Due.past(asked, 60000, System.currentTimeMillis())) return; asked = System.currentTimeMillis(); if (!cloud.on) { read = asked; return gather() }; loading = true; refresh()
        work({ runCatching { cloud.load(System.currentTimeMillis(), 60) }.exceptionOrNull() to cloud.kept() }) { (e, k) -> loading = false; if (k != null) kept = k; if (e == null) read = System.currentTimeMillis()
            trouble = when { e is Cloud.Denied -> t("NEXTCLOUD REFUSES THE PASSWORD. CONNECT AGAIN IN SETUP."); e != null -> t("NO CONNECTION TO NEXTCLOUD"); k?.failed?.isNotEmpty() == true -> t("NOT READ: %s", k.failed.joinToString()); else -> "" }
            if (byHand) beep(if (e == null) "ok" else "denied"); if (e == null) ticked.clear(); gather() } }
    private var today = 0
    fun gather() { today = java.util.Calendar.getInstance()[java.util.Calendar.DAY_OF_YEAR]; val k = kept.takeIf { cloud.on }; work({ val now = System.currentTimeMillis(); val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        Triple(mergeEvents(local.events(today, now + 60 * 86400000L) + k?.events.orEmpty().filter { it.to > today || it.from >= today }), mergeTasks(local.tasks() + k?.tasks.orEmpty()), mergePeople(local.people() + k?.people.orEmpty())) }) { (e, t, p) -> events = e; tasks = t; people = p; refresh() } }

    private var given: ((Boolean) -> Unit)? = null
    fun ask(vararg p: String, then: (Boolean) -> Unit) { if (SDK_INT < 23 || p.all(local::may)) return then(true); given = then; requestPermissions(p, 1) }
    override fun onRequestPermissionsResult(n: Int, p: Array<String>, r: IntArray) { super.onRequestPermissionsResult(n, p, r); val ok = r.isNotEmpty() && r.all { it == 0 }; given?.invoke(ok); given = null; if (!ok) { beep("denied"); if (p.isNotEmpty() && SDK_INT >= 23 && p.none { shouldShowRequestPermissionRationale(it) }) closed() else say(t("WITHOUT THE PERMISSION THIS PAGE STAYS EMPTY. IT CAN BE GIVEN LATER IN THE SETTINGS OF THE DEVICE.")) }; gather() }
    override fun onActivityResult(n: Int, r: Int, i: Intent?) { super.onActivityResult(n, r, i); val u = i?.data; if (r == RESULT_OK && u != null) when (n) { SAVE -> saveCopy(u); READ -> readCopy(u) }; refresh() }

    /** After several starts that ended at once: every app, and ways out, without anything that could fail. */
    private fun plain() { val pm = packageManager; val all = runCatching { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0) }.getOrDefault(emptyList()).map { it.loadLabel(pm).toString() to it.activityInfo }.sortedBy { it.first.lowercase() }
        val top = listOf(t("SIMPLE MODE: TRY THE NORMAL SCREEN AGAIN") to { set.healed(); recreate() }, t("CHOOSE ANOTHER HOME APP") to { runCatching { startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) }; Unit }, t("FORGET MY FAVOURITES AND FOLDERS") to { set.forget(); set.healed(); recreate() })
        setContentView(android.widget.ListView(this).apply { fitsSystemWindows = true; adapter = android.widget.ArrayAdapter(this@HomeActivity, android.R.layout.simple_list_item_1, top.map { it.first } + all.map { it.first })
            setOnItemClickListener { _, _, i, _ -> if (i < top.size) top[i].second() else all[i - top.size].second.let { a -> runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(a.packageName, a.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } } }) }

    /** Asked when this screen comes to the front and the last answer is old, never over a question that stands. */
    private var offer: Panel? = null; /** While it asks. */ var asking = false; private set
    private fun look() { if (set.welcomed && set.updates && offer?.isShowing != true && set.due.time) update(false) }
    fun update(byHand: Boolean) { if (BuildConfig.UPDATES.isEmpty() || asking) return; asking = true; board?.pulled(); work({ runCatching { fetch.ask() } }) { g -> asking = false; board?.pulled(); val r = g.getOrNull(); val ok = g.isSuccess || g.exceptionOrNull() is java.io.FileNotFoundException; set.due.asked()
        if (r != null && newer(r.version, BuildConfig.VERSION_NAME)) { if (!byHand && !set.due.offers(r.version)) return@work; if (!alive) return@work set.due.unseen(); offer(r) }
        else if (byHand) { beep(if (ok) "ok" else "denied"); say(t(if (ok) "NO NEWER VERSION" else "NO CONNECTION")) } } }
    private fun offer(r: Release) { if (offer?.isShowing == true) return; beep("open"); val q = Panel(this, look, t("VERSION %s IS READY", r.version), r.notes)
        q.key(t("LOAD AND INSTALL")) { say(t("LOADING…")); work({ runCatching { fetch.load(r) { } }.isSuccess }) { if (!it) { beep("denied"); say(t("THE UPDATE COULD NOT BE LOADED")) } } }.key(t("NOT NOW"), look.r) { leave(r) }; q.setOnCancelListener { leave(r) }; offer = q; q.show() }
    /** Turned down: for how long? Going back means later. */
    private fun leave(r: Release) { val q = Panel(this, look, t("VERSION %s", r.version), t("Later means tomorrow. A skipped version is not offered again, but the next one is. A check by hand still finds it."))
        q.key(t("REMIND ME LATER")) { set.due.later(r.version) }.key(t("SKIP THIS VERSION")) { set.due.skip(r.version) }; q.setOnCancelListener { set.due.later(r.version) }; offer = q; q.show() }
    companion object { private var watched = false; const val SAVE = 11; const val READ = 12 }
}
