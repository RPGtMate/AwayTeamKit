package tricorder

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** What the keys and panels are made of: flat colours of LCARS, or the consoles before it. NX: grey metal and lit keys. SNW: black glass and light. TOS: gloss black, jewels, rockers. */
enum class Skin(val hull: Color, val rim: Color) { LCARS(Color.Black, Color.Black), NX(Color(0xFF4A4E54), Color(0xFF16181B)), SNW(Color(0xFF14161A), Color(0xFF9AA2A8)), TOS(Color(0xFF0D0D10), Color(0xFF8D9BB0)) }

/** The face of a key in the material of [skin]. */
fun DrawScope.cap(c: Color, skin: Skin, lit: Boolean = true) {
    val f = if (lit) c else mix(c, Color.Black, .55f); val w = size.width; val h = size.height; val d = 1.dp.toPx()
    fun face(r: Float, at: Float, b: Brush) = drawRoundRect(b, Offset(at, at), Size(w - 2 * at, h - 2 * at), CornerRadius(r))
    when (skin) {
        Skin.TOS -> { face(5 * d, 0f, Brush.verticalGradient(listOf(Color(0xFF3A3B40), Color.Black))); face(4 * d, 2 * d, Brush.verticalGradient(listOf(mix(f, Color.White, .45f), f, mix(f, Color.Black, .25f)))) // cast resin: a ridge catches the light
            drawPath(Path().apply { moveTo(2 * d, 2 * d); lineTo(w - 2 * d, 2 * d); lineTo(w - 6 * d, h * .32f); lineTo(6 * d, h * .32f); close() }, Color.White.copy(if (lit) .3f else .12f)) }
        Skin.NX -> { face(3 * d, 0f, Brush.verticalGradient(listOf(Color(0xFF17191C), Color(0xFF7B8087)))); face(2 * d, 2 * d, Brush.radialGradient(listOf(mix(f, Color.White, if (lit) .4f else .05f), f), Offset(w / 2, h / 2), w * .55f)); drawRoundRect(Color.Black.copy(.35f), Offset(2 * d, 2 * d), Size(w - 4 * d, h - 4 * d), CornerRadius(2 * d), style = Stroke(d)) }
        Skin.SNW -> { face(6 * d, 0f, Brush.verticalGradient(listOf(Color(0xFFDDE3E6), Color(0xFF5B6166)))); face(5 * d, 1.5f * d, Brush.verticalGradient(listOf(mix(f, Color.White, .25f), mix(f, Color.Black, .12f)))); drawRoundRect(Color.White.copy(if (lit) .75f else .2f), Offset(8 * d, 3.5f * d), Size(w - 16 * d, 1.5f * d), CornerRadius(d)) }
        Skin.LCARS -> drawRect(f)
    }
}

/** Small lamps that go on and off, as at the stations of the bridge. */
@Composable private fun Lamps(skin: Skin, calm: Boolean, modifier: Modifier) {
    var tick by remember { mutableIntStateOf(3) }; if (!calm) LaunchedEffect(Unit) { while (true) { delay(900); tick++ } }
    Canvas(modifier) { val colors = when (skin) { Skin.TOS -> listOf(Color(0xFFFFD23A), Color(0xFFFF4B3E), Color(0xFF59D66F), Color(0xFF4DA6FF), Color(0xFFFFF3D0)); Skin.NX -> listOf(Color(0xFF63B4FF), Color(0xFFFFB84D), Color(0xFFB8E986), Color(0xFFEAF4FF)); else -> listOf(Color(0xFFFF4B3A), Color(0xFFF4B860), Color(0xFF5CE0EE)) }
        val w = 13.dp.toPx(); val h = 7.dp.toPx(); val nx = (size.width / w).toInt(); val ny = (size.height / h).toInt().coerceAtLeast(1)
        for (y in 0 until ny) for (x in 0 until nx) { val seed = x * 7 + y * 13; if (seed % 5 == 4) continue; val on = (seed * 31 + (tick + seed) / (2 + seed % 4) * 17) % 5 < 2; val c = colors[(x * 3 + y * 5) % colors.size]
            drawRoundRect(if (on) c else c.copy(.16f), Offset(x * w, y * h), Size(w * .74f, h * .6f), CornerRadius(if (skin == Skin.SNW) h else 1f)) } }
}

/** A knob: turned by the finger, a tap goes one step on. */
@Composable private fun Knob(name: String, at: Int, steps: Int, look: Look, press: Modifier, tap: () -> Unit, turn: (Int) -> Unit) {
    val now by rememberUpdatedState(turn); val next by rememberUpdatedState(tap); var pull by remember { mutableFloatStateOf(0f) }
    Column(press, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(50.dp).semantics { contentDescription = name; role = Role.Button; onClick(name) { next(); true } }.pointerInput(Unit) { awaitEachGesture { val a = awaitFirstDown(); val b = withTimeoutOrNull(300) { var e = awaitPointerEvent(); while (e.changes.any { it.pressed }) e = awaitPointerEvent(); e.changes.first() }; if (b != null && (b.position - a.position).getDistance() < viewConfiguration.touchSlop) next() } }
            .pointerInput(Unit) { val step = 20.dp.toPx(); detectDragGestures(onDragEnd = { pull = 0f }, onDragCancel = { pull = 0f }) { c, d -> c.consume(); pull += d.x - d.y; while (pull > step) { pull -= step; now(1) }; while (pull < -step) { pull += step; now(-1) } } }) {
            val c = center; val r = size.minDimension * .36f; val from = -2.4f; val a = { i: Int -> from + 4.8f * i / (steps - 1).coerceAtLeast(1) }
            for (i in 0 until steps) drawCircle(if (i == at) look.title else look.b.copy(.45f), if (i == at) r * .13f else r * .075f, Offset(c.x + sin(a(i)) * r * 1.28f, c.y - cos(a(i)) * r * 1.28f))
            val body = when (look.skin) { Skin.TOS -> Color(0xFF2A2B2F); Skin.NX -> Color(0xFF8B9097); else -> Color(0xFFC9CED1) }
            drawCircle(Color.Black.copy(.6f), r * 1.08f, Offset(c.x, c.y + r * .12f)); drawCircle(Brush.linearGradient(listOf(mix(body, Color.White, .55f), body, mix(body, Color.Black, .5f)), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r, c)
            for (i in 0..23) { val b = i * PI.toFloat() / 12; drawLine(Color.Black.copy(.35f), Offset(c.x + sin(b) * r * .86f, c.y - cos(b) * r * .86f), Offset(c.x + sin(b) * r, c.y - cos(b) * r), r * .06f) }
            drawCircle(Brush.linearGradient(listOf(mix(body, Color.Black, .15f), mix(body, Color.White, .3f)), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r * .74f, c); val t = a(at); drawLine(look.title, Offset(c.x + sin(t) * r * .2f, c.y - cos(t) * r * .2f), Offset(c.x + sin(t) * r * .8f, c.y - cos(t) * r * .8f), r * .15f, StrokeCap.Round)
        }
        Say(name, 11.sp, look.b)
    }
}
/** A rocker: the pressed half is dark, the raised one shines. */
@Composable private fun Rocker(name: String, color: Color, on: Boolean, look: Look, modifier: Modifier, flip: () -> Unit) { val w = t(name)
    Box(modifier.key(w, flip).drawBehind { cap(color, look.skin, look.skin != Skin.TOS || on); val h = size.height; if (look.skin == Skin.TOS) drawRect(Color.Black.copy(.4f), Offset(3.dp.toPx(), if (on) h * .5f else 3.dp.toPx()), Size(size.width - 6.dp.toPx(), h * .5f - 3.dp.toPx())) }.padding(horizontal = 6.dp), Alignment.Center) { Fit(w, if (look.skin == Skin.TOS && !on) Color(0xFFF1E9DA) else Color.Black) } }

/** The frame around the pages in the three eras before the panels: lamps above, keys at the side, a monitor, knobs and rockers below. */
@Composable fun ColumnScope.Console(m: Model, d: Desk, look: Look, pages: List<String>, go: (String) -> Unit, page: @Composable (Modifier) -> Unit) { val skin = look.skin
    val tall = LocalConfiguration.current.screenHeightDp > 480; val at = pages.indexOf(place(m)).coerceAtLeast(0)
    Row(Modifier.fillMaxWidth().height(if (tall) 54.dp else 34.dp).drawBehind { plate(skin); if (skin == Skin.TOS) drawRect(Color(0xFFD5452B), Offset(0f, size.height - 4.dp.toPx()), Size(size.width, 4.dp.toPx())) else if (skin == Skin.SNW) { drawRect(Color.White, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 2.dp.toPx())); drawRect(Color(0xFFB3202A), Offset(0f, 0f), Size(size.width, 5.dp.toPx())) } }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Lamps(skin, m.calm, Modifier.weight(1f).height(if (tall) 28.dp else 14.dp)); Awake(m, d, Modifier.padding(start = 8.dp).height(if (tall) 30.dp else 24.dp)); Say(if (m.page == "HOME") t("CONSOLE") else heading(m), if (tall) 25.sp else 19.sp, look.title, Modifier.padding(start = 10.dp)) }
    Row(Modifier.weight(1f).padding(vertical = 6.dp)) {
        Column(Modifier.width(92.dp).fillMaxHeight().drawBehind { plate(skin) }.padding(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            pages.forEachIndexed { i, p -> val on = p == place(m); val c = listOf(look.b, look.c, look.d, look.a)[i % 4]; val w = title(d, p)
                // TOS: a jewel with its printed name beside it; the others carry the name on the key.
                if (skin == Skin.TOS) Row(Modifier.fillMaxWidth().weight(1f).key(w) { go(p) }, verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.width(22.dp).height(24.dp)) { if (on) drawCircle(Brush.radialGradient(listOf(c.copy(.7f), Color.Transparent), center, size.maxDimension), size.maxDimension); cap(c, skin, on) }; Box(Modifier.padding(start = 5.dp)) { Fit(w, if (on) Color.White else look.text) } }
                else Box(Modifier.fillMaxWidth().weight(1f).key(w) { go(p) }.drawBehind { cap(if (on) Color.White else c, skin) }.padding(horizontal = 6.dp), Alignment.Center) { Fit(w, Color.Black) } }
        }
        // The monitor. LIGHT makes it darker without touching the phone's own setting.
        Box(Modifier.weight(1f).fillMaxHeight().padding(start = 6.dp).drawBehind { monitor(skin) }.padding(if (skin == Skin.TOS) 9.dp else 7.dp).clip(RoundedCornerShape(if (skin == Skin.TOS) 16.dp else if (skin == Skin.SNW) 10.dp else 2.dp)).background(look.back)) {
            page(Modifier.fillMaxSize().padding(8.dp)); val dark = (LIGHTS - 1 - d.light) * .13f; if (dark > 0) Box(Modifier.matchParentSize().drawWithContent { drawRect(Color.Black.copy(dark)) }) }
    }
    Row(Modifier.fillMaxWidth().height(78.dp).drawBehind { plate(skin); if (skin == Skin.TOS) drawRect(Color(0xFFD5452B), size = Size(size.width, 3.dp.toPx())) }.padding(horizontal = 6.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Knob(t("PAGE"), at, pages.size, look, Modifier.width(56.dp), { go(pages[(at + 1) % pages.size]) }) { go(pages[(at + it).mod(pages.size)]) }
        Knob(t("LIGHT"), d.light, LIGHTS, look, Modifier.width(56.dp), { m.tone("key"); d.dim((d.light + 1) % LIGHTS) }) { val to = (d.light + it).coerceIn(0, LIGHTS - 1); if (to != d.light) { m.tone("key"); d.dim(to) } }
        Column(Modifier.weight(1f).widthIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) { alertKeys(m.era, d.alert).forEach { a -> val on = d.alert == a; Rocker(if (on) "STAND DOWN" else a.name(m.era), a.color, on, look, Modifier.weight(1f).fillMaxHeight()) { d.call(if (on) null else a) } } }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) { Rocker("WIDE", look.b, false, look, Modifier.weight(1f).fillMaxHeight()) { m.tone("key"); d.wide = true }; Rocker("TRICORDER", look.d, false, look, Modifier.weight(1f).fillMaxHeight()) { m.tone("off"); m.view = View.DEVICE } }
        }
    }
}
const val LIGHTS = 5
fun DrawScope.plate(skin: Skin) { val d = 1.dp.toPx(); val c = skin.hull
    drawRoundRect(Brush.verticalGradient(if (skin == Skin.TOS) listOf(Color(0xFF2B2C31), c, Color(0xFF050506)) else listOf(mix(c, Color.White, .18f), c, mix(c, Color.Black, .25f))), size = size, cornerRadius = CornerRadius(4 * d))
    if (skin == Skin.NX) for (x in listOf(5 * d, size.width - 5 * d)) for (y in listOf(5 * d, size.height - 5 * d)) { drawCircle(Color(0xFF16181B), 2.4f * d, Offset(x, y)); drawCircle(Color(0xFFA9AEB4), 1.5f * d, Offset(x, y)) } }
private fun DrawScope.monitor(skin: Skin) { val d = 1.dp.toPx(); val r = CornerRadius((if (skin == Skin.TOS) 22 else if (skin == Skin.SNW) 14 else 5) * d)
    drawRoundRect(Brush.verticalGradient(when (skin) { Skin.TOS -> listOf(Color(0xFFB4C0D2), Color(0xFF6D7A90)); Skin.SNW -> listOf(Color(0xFFD6DCDF), Color(0xFF4F565B)); else -> listOf(Color(0xFF24262A), Color(0xFF101113)) }), size = size, cornerRadius = r); drawRoundRect(Color.White.copy(.25f), size = size, cornerRadius = r, style = Stroke(d))
    if (skin == Skin.NX) { val n = 9; for (i in 0 until n) drawRoundRect(Color(0xFF5B6067), Offset(size.width - 5.5f * d, size.height * (i + .7f) / (n + .4f)), Size(4 * d, 11 * d), CornerRadius(d)) } }
