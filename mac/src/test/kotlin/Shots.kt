package tricorder

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Draws the screens without a window. The pictures are for looking at; the test itself only finds what cannot be drawn. */
class Shots {
    @Test fun screens() {
        val to = File(System.getProperty("shots")).apply { mkdirs() }; val all = Everything(CoroutineScope(Dispatchers.Default + Job())); val m = all.m
        fun shot(name: String, w: Int = 560, h: Int = 892, steps: Int = 40, set: () -> Unit) { set(); ImageComposeScene(w * 2, h * 2, Density(2f)) { Kit(all) { App(all.m, all.d, all.u) } }.let { s ->
            var t = 0L; repeat(steps) { s.render(t).close(); t += 50_000_000; Thread.sleep(5) }; val png = s.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes; File(to, "$name.png").writeBytes(png); assertTrue(png.size > 5000, name); s.close() } }
        shot("device") { }; shot("open") { m.toggleLid() }
        shot("home") { m.openPadd("HOME") }
        for (p in listOf("NOTES", "SCANS", "DICE", "ALERTS", "SETUP", "CREW", "READER")) shot(p.lowercase()) { m.page = p }
        shot("wide", 1300, 800) { m.page = "HOME" }
        for (e in Era.entries) shot("era-" + e.name.lowercase()) { m.choose(e) }
        shot("ru") { Words.choose(all.context, "ru"); m.choose(Era.TNG) }
    }
}
