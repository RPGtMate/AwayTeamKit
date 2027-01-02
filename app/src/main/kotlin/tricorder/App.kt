package tricorder

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/** All that is seen, the same on a phone and on a Mac. */
@Composable fun App(m: Model, d: Desk, u: Updater) {
    LaunchedEffect(m.lid) { if (m.lid == Lid.SCANNING) { var last = withFrameNanos { it }; while (true) withFrameNanos { m.frame((it - last) / 1e9f); last = it } } }
    // The panels are the same in every language; only the words of Hebrew run the other way.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { when (m.view) {
        View.PADD -> Padd(m, d)
        View.FULL -> { BackHandler { m.view = View.DEVICE }; if (!d.game.on) FullScreen(m) else Column(Modifier.fillMaxSize().background(Color.Black).pulse(d.alert, m.calm)) { Siren(m, d); CompositionLocalProvider(LocalLook provides LOOKS.getValue(m.era)) { Above(m, d, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) }; Box(Modifier.weight(1f).then(if (d.game.table?.traits.isNullOrEmpty() && d.alert == null) Modifier else Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)))) { FullScreen(m) } } }
        View.DEVICE -> { BackHandler(d.guest || d.game.on) { m.tone("off"); if (d.guest) d.leave() else d.hide() }; Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF22222A), Color(0xFF0C0C10)))).pulse(d.alert.takeIf { d.game.on }, m.calm).safeDrawingPadding().padding(4.dp)) {
            if (d.game.on) { Siren(m, d); CompositionLocalProvider(LocalLook provides LOOKS.getValue(m.era)) { Above(m, d) } }
            Device(m, Modifier.weight(1f).fillMaxWidth())
            val pen = rememberPen()
            Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanKey(m, pen, Modifier.weight(2.2f).fillMaxHeight())
                PlainKey("ENLARGE", t("FULL SCREEN"), PEACH, pen, Modifier.weight(1f).fillMaxHeight()) { if (m.lid == Lid.CLOSED) m.toggleLid(); m.view = View.FULL }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(42.dp).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlainKey("MARK", m.mark.title, LILAC, pen, Modifier.weight(1f).fillMaxHeight()) { m.press("MARK"); m.take(m.mark.next()) }
                PlainKey("KIND", t(if (m.medical) "MEDICAL" else "SCIENCE"), LILAC, pen, Modifier.weight(1.2f).fillMaxHeight()) { m.press("KIND"); m.kind(!m.medical) }
                if (d.mayWake != null) PlainKey("KEEP AWAKE", (if (d.awake) "● " else "○ ") + t("KEEP AWAKE"), if (d.awake) Color.White else Color(0xFF8A8A94), pen, Modifier.weight(1.2f).fillMaxHeight()) { m.tone("key"); d.flipAwake() }
                PlainKey("PADD", t(m.desk), PEACH, pen, Modifier.weight(1f).fillMaxHeight()) { m.openPadd("HOME") }
            }
        } }
    }; if (d.legal) Legal(d.page) { d.legal = false }; if (d.sounds) Sounds(m, d) { d.sounds = false }; if (u.offer != null) UpdateOffer(u) else if (!d.sounds) { SoundsOffer(m.sound.store); SourcesNotice(m.sound.store) } else SourcesNotice(m.sound.store)
        if (m.view != View.PADD && !d.sounds && d.status.isNotEmpty()) { // the PADD and the list of sounds show it themselves
            LaunchedEffect(d.status) { kotlinx.coroutines.delay(6000); d.status = "" }
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), androidx.compose.ui.Alignment.TopCenter) { Say(t(d.status), 18.sp, GREEN, Modifier.background(Color.Black, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp), lines = 2) } } }
}

private fun dirs(d: Desk) = mapOf("notes" to d.notes.dir, "pages" to d.pages)
suspend fun backUp(m: Model, d: Desk, tell: (Boolean, String) -> Unit, to: () -> OutputStream) {
    val lists = mapOf("scans.json" to m.backup(), "crew.json" to d.creator.backup(), "marks.txt" to d.marks.joinToString("\n") { it.first + "\t" + it.second })
    val ok = withContext(Dispatchers.IO) { runCatching { Backup.write(to(), lists, dirs(d)) }.isSuccess }; tell(ok, if (ok) "BACKUP SAVED" else "NOT SAVED")
}
suspend fun restore(m: Model, d: Desk, tell: (Boolean, String) -> Unit, from: () -> InputStream) {
    val got = withContext(Dispatchers.IO) { runCatching { Backup.read(from(), setOf("scans.json", "crew.json", "marks.txt"), dirs(d)) }.getOrNull() } ?: return tell(false, "NOT A BACKUP OF THIS APP")
    var n = got.second; val lists = got.first
    runCatching { lists["scans.json"]?.let { n += m.restore(it) }; lists["crew.json"]?.let { n += d.creator.restore(it) }
        lists["marks.txt"]?.lines()?.filter { '\t' in it }?.map { it.substringBefore('\t') to it.substringAfter('\t') }?.filter { x -> d.marks.none { it.second == x.second } }?.let { d.marks.addAll(it); n += it.size; d.saveMarks() } }.onFailure { return tell(false, "CANNOT BE READ") }
    tell(true, if (n == 0) "NOTHING NEW IN THE BACKUP" else t("ADDED: %s", n))
}
/** awayteamkit://creator?…: the translation workbench wants to see an entry. */
fun creatorLink(m: Model, d: Desk, u: Uri) { val s = spot(u.getQueryParameter("at"), u.getQueryParameter("key"), u.getQueryParameter("lang")) ?: return; m.openPadd("CREW"); d.ask = s }
