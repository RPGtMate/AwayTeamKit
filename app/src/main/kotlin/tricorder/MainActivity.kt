package tricorder

import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private var soundFor: String? = null
    private val sound = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) soundFor.let { c -> if (c == null) m.sound.store.pack(it) else m.sound.store.choose(c, it) } }
    private val dirs get() = mapOf("notes" to d.notes.dir, "pages" to d.pages)
    private fun tell(ok: Boolean, text: String) { m.tone(if (ok) "ok" else "denied"); d.status = text }
    private fun backUp(to: Uri) {
        val lists = mapOf("scans.json" to m.backup(), "crew.json" to d.creator.backup(), "marks.txt" to d.marks.joinToString("\n") { it.first + "\t" + it.second })
        lifecycleScope.launch { val ok = withContext(Dispatchers.IO) { runCatching { Backup.write(contentResolver.openOutputStream(to, "wt")!!, lists, dirs) }.isSuccess }; tell(ok, if (ok) "BACKUP SAVED" else "NOT SAVED") }
    }
    private fun restore(from: Uri) { lifecycleScope.launch {
        val got = withContext(Dispatchers.IO) { runCatching { Backup.read(contentResolver.openInputStream(from)!!, setOf("scans.json", "crew.json", "marks.txt"), dirs) }.getOrNull() } ?: return@launch tell(false, "NOT A BACKUP OF THIS APP")
        var n = got.second; val lists = got.first
        runCatching { lists["scans.json"]?.let { n += m.restore(it) }; lists["crew.json"]?.let { n += d.creator.restore(it) }
            lists["marks.txt"]?.lines()?.filter { '\t' in it }?.map { it.substringBefore('\t') to it.substringAfter('\t') }?.filter { x -> d.marks.none { it.second == x.second } }?.let { d.marks.addAll(it); n += it.size; d.saveMarks() } }.onFailure { return@launch tell(false, "CANNOT BE READ") }
        tell(true, if (n == 0) "NOTHING NEW IN THE BACKUP" else t("ADDED: %s", n))
    } }

    private val healthRights = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { m.health.refresh() }
    private val bluetoothRights = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (m.health.mayConnect) m.health.find() else d.status = "NOT ALLOWED" }
    private fun askHealth() {
        if (m.health.available) healthRights.launch(Health.WANTED) else runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))) }.onFailure { d.status = "HEALTH CONNECT IS NOT ON THIS PHONE" }
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); volumeControlStream = AudioManager.STREAM_MUSIC
        Words.start(this); m = Model(this, Health(applicationContext, lifecycleScope), lifecycleScope) { ok, s -> tell(ok, s) }
        m.send = { text -> runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) } }
        val pick: (ValueCallback<Array<Uri>>, Intent) -> Unit = { done, i -> waiting?.onReceiveValue(null); waiting = done; runCatching { upload.launch(i) }.onFailure { waiting = null; done.onReceiveValue(null) } }
        val creator = Creator(this) { d.status = it; m.tone(if (it.startsWith("NOT")) "denied" else "ok") }
        d = Desk(Web(this, pick), Web(this, pick, creator) { u -> d.browsing = true; d.web.open(u); m.page = "WEB" }, creator, Notes(this), Folder(this), { file.launch(arrayOf("text/*", "application/octet-stream")) }, { folder.launch(null) }, ::askHealth, { bluetoothRights.launch(Health.BLUETOOTH) }, { runCatching { saveTo.launch("awayteamkit-" + java.time.LocalDate.now() + ".zip") } }, { runCatching { restoreFrom.launch(arrayOf("application/zip", "application/octet-stream")) } }, this)
        u = Updater(applicationContext, lifecycleScope) { ok, s -> tell(ok, s) }; d.updater = u
        d.pickSound = { cue -> soundFor = cue; runCatching { sound.launch(if (cue == null) arrayOf("application/zip", "application/octet-stream") else arrayOf("audio/*", "application/ogg", "application/octet-stream")) } }
        if (saved == null) { take(intent); u.check(); m.sound.store.checkOnce() }
        setContent {
            LaunchedEffect(m.view) { requestedOrientation = if (m.view == View.DEVICE) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_FULL_USER }
            LaunchedEffect(m.lid) {
                if (m.lid == Lid.CLOSED) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (m.lid == Lid.SCANNING) { var last = withFrameNanos { it }; while (true) withFrameNanos { m.frame((it - last) / 1e9f); last = it } }
            }
            // The panels are the same in every language; only the words of Hebrew run the other way.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { when (m.view) {
                View.PADD -> Padd(m, d)
                View.FULL -> { BackHandler { m.view = View.DEVICE }; FullScreen(m) }
                View.DEVICE -> Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF22222A), Color(0xFF0C0C10)))).safeDrawingPadding().padding(4.dp)) {
                    Device(m, Modifier.weight(1f).fillMaxWidth())
                    val pen = rememberPen()
                    Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScanKey(m, pen, Modifier.weight(2.2f).fillMaxHeight())
                        PlainKey("ENLARGE", t("FULL SCREEN"), PEACH, pen, Modifier.weight(1f).fillMaxHeight()) { if (m.lid == Lid.CLOSED) m.toggleLid(); m.view = View.FULL }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(42.dp).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlainKey("MARK", m.mark.title, LILAC, pen, Modifier.weight(1f).fillMaxHeight()) { m.press("MARK"); m.take(m.mark.next()) }
                        PlainKey("KIND", t(if (m.medical) "MEDICAL" else "SCIENCE"), LILAC, pen, Modifier.weight(1.2f).fillMaxHeight()) { m.press("KIND"); m.kind(!m.medical) }
                        PlainKey("PADD", t(m.desk), PEACH, pen, Modifier.weight(1f).fillMaxHeight()) { m.openPadd("HOME") }
                    }
                }
            }; if (d.legal) Legal(d.page) { d.legal = false }; if (d.sounds) Sounds(m, d) { d.sounds = false }; if (u.offer != null) UpdateOffer(u) else if (!d.sounds) { SoundsOffer(m.sound.store); SourcesNotice(m.sound.store) } else SourcesNotice(m.sound.store)
                if (m.view != View.PADD && !d.sounds && d.status.isNotEmpty()) { // the PADD and the list of sounds show it themselves
                    LaunchedEffect(d.status) { kotlinx.coroutines.delay(6000); d.status = "" }
                    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), androidx.compose.ui.Alignment.TopCenter) { Say(t(d.status), 18.sp, GREEN, Modifier.background(Color.Black, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp), lines = 2) } } }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
    /** Something shared with the PADD: a link opens, a text becomes a note, a file is shown. */
    private fun take(i: Intent) {
        // Health Connect asks why the app wants to read: the privacy page says it.
        if (i.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" || i.action == "android.intent.action.VIEW_PERMISSION_USAGE") { m.openPadd("SETUP"); d.page = PRIVACY; d.legal = true; return }
        @Suppress("DEPRECATION") val uri = if (i.action == Intent.ACTION_VIEW) i.data else if (i.action == Intent.ACTION_SEND) i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) else return
        val text = i.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        if (uri != null && uri.scheme == "content") read(uri)
        else if (text != null && Regex("""https?://\S+""").matches(text)) { d.browsing = true; d.web.open(text); m.openPadd("WEB") }
        else if (!text.isNullOrEmpty()) { d.note = d.notes.create(text); m.openPadd("NOTES") }
    }
    private fun read(uri: Uri) { val t = d.folder.read(uri); m.openPadd("READER"); if (t != null) d.reading = d.folder.name(uri) to t else { m.tone("denied"); d.status = "CANNOT BE READ" } }
    override fun onPause() { super.onPause(); m.interrupt(); m.health.disconnect(); d.alert = null; d.web.view.onPause(); d.crew.view.onPause() }
    override fun onResume() { super.onResume(); m.health.refresh(); if (m.owner && m.lid != Lid.CLOSED) m.health.connect(); d.web.view.onResume(); d.crew.view.onResume() }
    override fun onDestroy() { u.close(); m.interrupt(); d.web.view.destroy(); d.crew.view.destroy(); super.onDestroy() }
}
