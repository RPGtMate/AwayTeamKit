package tricorder

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.goBack
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import dev.nucleusframework.application.Window
import dev.nucleusframework.application.nucleusApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Everything(scope: CoroutineScope) {
    val context = Activity().also { Words.start(it) }
    lateinit var d: Desk; lateinit var u: Updater
    private fun tell(ok: Boolean, text: String) { m.tone(if (ok) "ok" else "denied"); d.status = text }
    val m = Model(context, Health(context, scope), scope) { ok, s -> tell(ok, s) }
    private val none: (android.webkit.ValueCallback<Array<Uri>>, android.content.Intent) -> Unit = { done, _ -> done.onReceiveValue(null) }
    private val creator = Creator(context) { d.status = it; m.tone(if (it.startsWith("NOT")) "denied" else "ok") }
    val crew = Web(context, none, creator) { u -> d.browsing = true; d.web.open(u); m.page = "WEB" }
    val home = Loopback { crew.view }
    init {
        fun pick(how: () -> Uri?, then: (Uri) -> Unit) { scope.launch { withContext(Dispatchers.IO) { how() }?.let(then) } }
        fun read(uri: Uri) { val t = d.folder.read(uri); m.openPadd("READER"); if (t != null) d.reading = d.folder.name(uri) to t else tell(false, "CANNOT BE READ") }
        d = Desk(Web(context, none), crew, creator, Notes(context), Folder(context), { pick({ Pick.file(t("OPEN FILE")) }, ::read) }, { pick({ Pick.folder(t("CHOOSE FOLDER")) }) { d.useTree(it) } }, { }, { },
            { pick({ Pick.save(t("BACK UP"), "awayteamkit-" + java.time.LocalDate.now() + ".zip") }) { to -> scope.launch { backUp(m, d, ::tell) { context.contentResolver.openOutputStream(to)!! } } } },
            { pick({ Pick.file(t("RESTORE")) }) { from -> scope.launch { restore(m, d, ::tell) { context.contentResolver.openInputStream(from)!! } } } }, context)
        u = Updater(context, scope) { ok, s -> tell(ok, s) }; d.updater = u
        d.pickSound = { cue -> pick({ Pick.file(t("LOAD SOUNDS")) }) { if (cue == null) m.sound.store.pack(it) else m.sound.store.choose(cue, it) } }
        m.send = { text -> context.startActivity(android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_TEXT, text)); d.status = "COPIED" }
        m.sound.store.checkOnce()
        // The workbench may be anywhere on the disk; macOS knows it by its name.
        scope.launch { d.workbench = withContext(Dispatchers.IO) { !ask("/usr/bin/mdfind", "kMDItemCFBundleIdentifier == 'it.pitron.sta.translation-workbench'", seconds = 10).isNullOrEmpty() } }
    }
}

/** What the shared screens expect around them. */
@Composable fun Kit(all: Everything, what: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val size = remember(maxWidth, maxHeight) { android.content.res.Configuration().apply { smallestScreenWidthDp = minOf(maxWidth, maxHeight).value.toInt(); screenHeightDp = maxHeight.value.toInt() } }
        all.context.resources.configuration.apply { smallestScreenWidthDp = maxWidth.value.toInt(); screenHeightDp = size.screenHeightDp }
        CompositionLocalProvider(LocalContext provides all.context, LocalConfiguration provides size) { Box(Modifier.fillMaxSize()) { what() } }
    }
}

fun main(args: Array<String>) = nucleusApplication(args) {
    val link = remember { mutableStateOf<Uri?>(null) }
    onDeepLink { uri -> link.value = Uri.parse(uri.toString()) }
    Window(onCloseRequest = ::exitApplication, title = "AwayTeamKit", state = rememberWindowState(size = DpSize(560.dp, 920.dp)), onKeyEvent = { e -> e.type == KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.Escape && goBack() }) {
        val scope = rememberCoroutineScope(); val all = remember { Everything(scope) }
        LaunchedEffect(Unit) { for (job in Screen.jobs) job() }
        LaunchedEffect(link.value) { val u = link.value ?: return@LaunchedEffect; link.value = null; if (u.scheme == "awayteamkit") creatorLink(all.m, all.d, u) }
        val front = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused; LaunchedEffect(front) { if (front && !all.d.creating) all.u.come() }
        Kit(all) { App(all.m, all.d, all.u); Pages(all.home) }
    }
}
