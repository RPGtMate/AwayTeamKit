package tricorder

import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var m: Model
    private lateinit var d: Desk
    private lateinit var u: Updater
    private var waiting: ValueCallback<Array<Uri>>? = null
    private val upload = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { waiting?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(it.resultCode, it.data)); waiting = null }
    private val file = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) read(it) }
    private val folder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) { runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }; d.useTree(it) } }

    private val saveTo = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { if (it != null) backUp(it) }
    private val restoreFrom = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) restore(it) }
    private val extension = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) d.extensions?.take { contentResolver.openInputStream(u)!! } }
    private val characters = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) { d.imported.clear(); for (u in l.take(50)) character(d.folder.name(u)) { contentResolver.openInputStream(u)!!.use { i -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); require(o.size() < 20_000_000) }; o.toByteArray() } } } }
    private lateinit var importer: Importer
    /** Reads one file or text with the importer; what is clear goes to the crew at once. */
    private fun character(name: String, load: () -> ByteArray) { d.importsLeft++; lifecycleScope.launch { val b = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching(load).getOrNull() }
        fun done(l: List<Import>) { d.importsLeft--; for (x in l) { if (x.person != null && x.made == null) { val p = x.person; x.state = if (d.creator.people.any { it.code == p.code }) "ALREADY HERE" else { d.creator.keep(p); "ADDED" } }; d.imported += x }; if (d.importsLeft == 0) m.tone(if (d.imported.any { it.person != null }) "ok" else "denied") }
        if (b == null) done(listOf(Import(name, null, error = "CANNOT BE READ"))) else importer.read(b, d.creator.tongueNow) { done(imports(name, it)) } } }
    private var soundFor: String? = null
    private val sound = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) soundFor.let { c -> if (c == null) m.sound.store.pack(it) else m.sound.store.choose(c, it) } }
    private fun tell(ok: Boolean, text: String) { m.tone(if (ok) "ok" else "denied"); d.status = text }
    private fun backUp(to: Uri) { lifecycleScope.launch { backUp(m, d, ::tell) { contentResolver.openOutputStream(to, "wt")!! } } }
    private fun restore(from: Uri) { lifecycleScope.launch { restore(m, d, ::tell) { contentResolver.openInputStream(from)!! } } }

    private val healthRights = if (Build.VERSION.SDK_INT >= 26) registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { m.health.refresh() } else null
    private var toSave: (() -> Unit)? = null
    private val saveRight = registerForActivityResult(ActivityResultContracts.RequestPermission()) { toSave?.invoke(); toSave = null }
    private val bluetoothRights = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (m.health.mayConnect) m.health.find() else d.status = "NOT ALLOWED" }
    private fun askHealth() {
        if (m.health.available) healthRights?.launch(Health.WANTED) else if (Build.VERSION.SDK_INT < 28) d.status = "HEALTH CONNECT IS NOT ON THIS PHONE" else runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))) }.onFailure { d.status = "HEALTH CONNECT IS NOT ON THIS PHONE" }
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); soundFor = saved?.getString("cue")
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); volumeControlStream = AudioManager.STREAM_MUSIC
        Words.start(this); m = Model(this, Health(applicationContext, lifecycleScope), lifecycleScope) { ok, s -> tell(ok, s) }
        m.send = { text -> runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) } }
        val pick: (ValueCallback<Array<Uri>>, Intent) -> Unit = { done, i -> waiting?.onReceiveValue(null); waiting = done; runCatching { upload.launch(i) }.onFailure { waiting = null; done.onReceiveValue(null) } }
        val creator = Creator(this) { d.status = it; m.tone(if (it.startsWith("NOT")) "denied" else "ok") }
        creator.askRight = { then -> toSave = then; saveRight.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) }
        d = Desk(Web(this, pick), Web(this, pick, creator) { u -> d.browsing = true; d.web.open(u); m.page = "WEB" }, creator, Notes(this), Folder(this), { file.launch(arrayOf("text/*", "application/octet-stream")) }, { folder.launch(null) }, ::askHealth, { bluetoothRights.launch(Health.BLUETOOTH) }, { runCatching { saveTo.launch("awayteamkit-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date()) + ".zip") } }, { runCatching { restoreFrom.launch(arrayOf("application/zip", "application/octet-stream")) } }, this)
        u = Updater(applicationContext, lifecycleScope) { ok, s -> tell(ok, s) }; d.updater = u
        d.pickSound = { cue -> soundFor = cue; runCatching { sound.launch(if (cue == null) arrayOf("application/zip", "application/octet-stream") else arrayOf("audio/*", "application/ogg", "application/octet-stream")) } }
        val x = Extensions(java.io.File(filesDir, "extensions"), getSharedPreferences("settings", 0), BuildConfig.UPDATES.takeIf { it.isNotEmpty() }?.let { it.substringBeforeLast('/') + "/extensions.json" } ?: "", lifecycleScope, { Trust.open(applicationContext, it).apply { connectTimeout = 10000; readTimeout = 20000; setRequestProperty("User-Agent", "app"); if (responseCode != 200) error("HTTP $responseCode") }.inputStream }) { ok, s -> tell(ok, s) }
        importer = Importer(this) { x.dir(IMPORTER) }; x.changed = { if (it == IMPORTER) importer.close() }; d.extensions = x
        d.pickExtension = { runCatching { extension.launch(arrayOf("*/*")) } }; d.pickImport = { runCatching { characters.launch(arrayOf("application/json", "application/pdf", "text/*", "application/octet-stream")) } }
        d.pasteImport = { val s = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty(); d.imported.clear(); if (s.isBlank()) tell(false, "NOTHING WAS COPIED") else character(t("PASTED TEXT")) { s.toByteArray() } }
        d.leave = { if (!Joint.cross(this, "HOME")) m.tone("denied") }; d.part = { Joint.part(this); twin() }; d.share = { Joint.share(this, it, !Joint.shares(this, it)); twin() }
        d.join = { theirs -> Joint.join(this, theirs) { ok -> runOnUiThread { if (!isDestroyed) { twin(); tell(ok, if (ok) "JOINED" else "THE OTHER APP DID NOT ANSWER") } } } }
        play()
        Joint.meet(this); twin()
        if (saved == null) { take(intent); m.sound.store.meet(); m.sound.store.checkOnce() }
        setContent {
            LaunchedEffect(m.view) { requestedOrientation = if (m.view == View.DEVICE) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_FULL_USER }
            LaunchedEffect(m.view, d.roof) { androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).let { c -> val top = androidx.core.view.WindowInsetsCompat.Type.statusBars(); if (d.roof != null && m.view == View.PADD) { c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; c.hide(top) } else c.show(top) } }
            LaunchedEffect(d.awake, d.alert) { if (d.awake || d.alert != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            LaunchedEffect(d.game.role, d.game.table?.name) { Watch.follow(applicationContext, d.game) }
            // Whatever is changed here goes to the launcher, if it follows.
            LaunchedEffect(m.era) { if (!m.borrowed) Joint.put(this@MainActivity, "era", m.era.name); d.game.led(m.era.name) }; LaunchedEffect(m.muted) { Joint.put(this@MainActivity, "sound", if (m.muted) "0" else "1") }
            LaunchedEffect(Words.choice) { Joint.put(this@MainActivity, "language", Words.choice) }; LaunchedEffect(d.light) { Joint.put(this@MainActivity, "light", "${d.light}") }
            App(m, d, u)
        }
    }
    // --- a game with other kits
    private lateinit var nearby: Nearby; private var front = false; private var then: (() -> Unit)? = null
    private val nearRights = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { val next = then; then = null; next?.invoke() }
    private val switchOn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { val next = then; then = null; next?.invoke() }
    private fun shared() = d.game.table?.takeIf { d.game.role != Role.LOST || d.game.trying }?.alert?.let { a -> Alert.entries.firstOrNull { it.name == a } }
    private fun play() { val p = getSharedPreferences("game", 0); nearby = Nearby(applicationContext); val main = android.os.Handler(mainLooper)
        val g = Game(nearby, { p.getString(it, null) }, { k, v -> p.edit().putString(k, v).apply() }) { ms, work -> main.postDelayed(work, ms) }; d.game = g
        var last: Table? = null
        g.show = { t -> if (t == null && g.role == Role.NONE) Watch.follow(applicationContext, g); val ended = t != null && t.alert.isEmpty() && last?.alert?.isNotEmpty() == true; val n = t?.let { news(last, it) }; if (t != null) last = t else if (g.role == Role.NONE) last = null
            if (!front && ended && Watch.news.isEmpty()) Watch.calm(this)
            if (!front && g.wakes) { if (n != null && n.alert.isNotEmpty()) Watch.wake(this, (Alert.entries.firstOrNull { it.name == n.alert }?.let { t(it.name(Era.entries.firstOrNull { e -> e.name == t.era } ?: m.era)) } ?: n.alert) + "  ·  " + n.by, true, g.loud); for (a in n?.asks.orEmpty()) Watch.wake(this, t("%s wants to join", a), false, g.loud); for (x in n?.traits.orEmpty()) Watch.wake(this, t("New in the game: %s", x), false, g.loud); if (t == null && g.role == Role.LOST) Watch.wake(this, t("CONNECTION LOST"), false, g.loud);  }
            if (g.role != Role.GM) m.borrow(t?.let { x -> Era.entries.firstOrNull { it.name == x.era } }.takeIf { g.on }) else Era.entries.firstOrNull { it.name == t?.era }?.let { if (it != m.era) m.choose(it) }; d.alert = if (front && t != null) shared() else null }
        d.startGame = { again -> ready(g.ways, true) { g.start(m.era.name, again); if (Way.BLUETOOTH in g.ways) d.beSeen() } }; d.findGame = { ready(g.ways, false) { g.find() } }
        d.flipWay = { w -> if (w == Way.BLUETOOTH && w !in g.ways && g.role == Role.GM) ready(setOf(w), true) { g.flip(w) } else g.flip(w) }
        Watch.model = m; Watch.desk = d; d.mayWake = { Watch.may(this) }; d.allowWake = { Watch.allow(this) }; d.hide = { moveTaskToBack(true) }
        d.nearName = { nearby.ownName }
        // Android asks by itself whether others may see this device.
        d.beSeen = { if (nearby.missing(setOf(Way.BLUETOOTH), true).isEmpty() && packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH)) runCatching { startActivity(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(android.bluetooth.BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)) } } }
    /** Asks for what Bluetooth needs, once; without it the game goes on by Wi-Fi. */
    private fun ready(ways: Set<Way>, lead: Boolean, go: () -> Unit) { val on: () -> Unit = { if (Way.BLUETOOTH in ways && nearby.bluetoothOff && nearby.missing(ways, lead).isEmpty()) { then = go; runCatching { switchOn.launch(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)) }.onFailure { then = null; go() } } else go() }
        val need = nearby.missing(ways, lead) + Watch.missing(this); if (need.isEmpty()) on() else { then = on; nearRights.launch(need) } }
    /** Takes over what the launcher has changed meanwhile. */
    private fun twin() { d.twin = Twin(Joint.here(this), Joint.joined(this), Joint.KEYS.filter { Joint.shares(this, it) }.toSet())
        d.roof = if (Joint.value(this, "roof") == "1") { l -> Roof(l) } else null
        Joint.value(this, "era")?.let { v -> Era.entries.firstOrNull { it.name == v } }?.let(m::adopt); Joint.value(this, "sound")?.let { if ((it == "0") != m.muted) m.flipMute() }
        Joint.value(this, "language")?.let { v -> if (v != Words.choice && Words.ALL.any { it.first == v }) { Words.choose(this, v); d.creator.follow() } }; Joint.value(this, "light")?.toIntOrNull()?.let { if (it in 0 until LIGHTS && it != d.light) d.dim(it) } }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
    /** Something shared with the PADD: a link opens, a text becomes a note, a file is shown. */
    private fun take(i: Intent) {
        // A page that the launcher asks for. Only names of pages are taken.
        i.getStringExtra(Joint.PAGE)?.let { p -> d.guest = Joint.joined(this); if (p == "DEVICE") { m.view = View.DEVICE; return }; if (p in PAGES && (p != "GAME" || d.game.possible)) { if (m.view == View.PADD) m.page = p else m.openPadd(p) }; return }
        d.guest = false
        // Health Connect asks why the app wants to read: the privacy page says it.
        if (i.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" || i.action == "android.intent.action.VIEW_PERMISSION_USAGE") { m.openPadd("SETUP"); d.page = PRIVACY; d.legal = true; return }
        if (i.action == Intent.ACTION_VIEW && i.data?.scheme == "awayteamkit") { creatorLink(m, d, i.data!!); return }
        @Suppress("DEPRECATION") val uri = if (i.action == Intent.ACTION_VIEW) i.data else if (i.action == Intent.ACTION_SEND) i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) else return
        val text = i.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        if (uri != null && uri.scheme == "content") read(uri)
        else if (text != null && Regex("""https?://\S+""").matches(text)) { d.browsing = true; d.web.open(text); m.openPadd("WEB") }
        else if (!text.isNullOrEmpty()) { d.note = d.notes.create(text); m.openPadd("NOTES") }
    }
    private fun read(uri: Uri) { m.openPadd("READER"); lifecycleScope.launch { val t = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { d.folder.read(uri)?.let { d.folder.name(uri) to it } }; if (t != null) d.reading = t else { m.tone("denied"); d.status = "CANNOT BE READ" } } }
    /** Android may end the app while the picker is open; the file still belongs to this cue. */
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("cue", soundFor) }
    /** Android also resumes the app for a moment behind the lock: nobody looks at it then. */
    private fun look() { if (front || (getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked) return; front = true; Watch.rest(this); if (d.game.on) d.alert = shared() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) look() }
    override fun onPause() { super.onPause(); front = false; m.interrupt(); m.health.disconnect(); d.alert = null; d.web.view.onPause(); d.crew.view.onPause() }
    override fun onResume() { super.onResume(); twin(); look(); if (!d.creating) u.come(); m.health.refresh(); if (m.owner && m.lid != Lid.CLOSED) m.health.connect(); d.web.view.onResume(); d.crew.view.onResume(); d.workbench = runCatching { packageManager.getPackageInfo(WORKBENCH, 0) }.isSuccess }
    override fun onDestroy() { Watch.desk?.let { if (it === d) { stopService(Intent(this, Watch::class.java)); Watch.model = null; Watch.desk = null } }; d.game.show = { }; nearby.close(); u.close(); importer.close(); m.interrupt(); d.web.view.destroy(); d.crew.view.destroy(); super.onDestroy() }
}
