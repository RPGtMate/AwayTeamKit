package tricorder

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * The devices before the 24th century, drawn after pictures of the props on the screen. They carry no prints, so the names of the keys show from the start.
 * ENT: the head slides up out of the body and shows the screen. SNW: the instrument panel folds down from the screen. TOS: the hood turns up, a small door turns down.
 */
private const val TALL = 980f
/** How far the head of the scanner slides. */
private const val SLIDE = 300f
private const val FOLD = 385f

private fun screenOf(k: Mark) = when (k) { Mark.ENT -> Rect(105f, 178f, 385f, 458f); Mark.SNW -> Rect(74f, 92f, 354f, 282f); else -> Rect(66f, 66f, 356f, 256f) }
private fun classicKeys(m: Model): List<Key> {
    val four = listOf("ALPHA", "BETA", "GAMMA", "DELTA"); val names = if (m.live) m.probes.map { it.short } else Scene.entries.filter { it.medical == m.medical && it.key }.map { it.title }
    fun key(id: String, x: Float, y: Float, w: Float, h: Float, help: String) = Key(id, x, y, w, h, "", help)
    fun four(i: Int, x: Float, y: Float, w: Float, h: Float) = key(four[i], x, y, w, h, names.getOrElse(i) { "" })
    val swap = if (m.medical) "NEXT" else if (m.live) "SIM" else "LIVE"; val compare = if (m.medical) "OWNER" else "COMPARE"; val desk = m.desk
    return when (m.mark) {
        Mark.ENT -> listOf(key("I", 398f, 196f, 48f, 100f, "VIEW"), key("E", 396f, 322f, 52f, 52f, "RANGE"), key("ERASE", 396f, 398f, 52f, 48f, "ERASE"), key("F1/F2", 78f, 492f, 84f, 38f, swap), key("INPUT", 78f, 536f, 84f, 38f, "RECORD"),
            key("RIGHT", 200f, 474f, 130f, 130f, "NEXT"), key("LIBRARY", 356f, 498f, 54f, 54f, "SCANS"), key("PWR", 418f, 498f, 54f, 54f, "CLOSE"), key("ACPT", 170f, 660f, 190f, 70f, desk), key("ID", 205f, 830f, 120f, 70f, "KEYS"))
        Mark.SNW -> listOf(key("LIBRARY", 374f, 96f, 92f, 48f, "SCANS"), key("I", 369f, 154f, 34f, 40f, "VIEW"), key("E", 403f, 154f, 34f, 40f, "RANGE"), key("ID", 437f, 154f, 34f, 40f, "KEYS"), key("RES", 369f, 214f, 34f, 44f, "RES"), key("SCALE", 403f, 214f, 34f, 44f, "SCALE"), key("ZERO", 437f, 214f, 34f, 44f, "ZERO")) +
            List(4) { four(it, if (it % 2 == 0) 78f else 134f, 412f + it / 2 * 72, 54f, 60f) } + listOf(key("RVS", 78f, 556f, 54f, 60f, "OLDER"), key("FWD", 134f, 556f, 54f, 60f, "NEWER"), key("INPUT", 196f, 408f, 34f, 214f, "RECORD"), key("LIBRARY I", 232f, 408f, 34f, 214f, compare), key("ERASE", 268f, 408f, 34f, 214f, "ERASE"),
                key("F1/F2", 326f, 449f, 132f, 132f, swap), key("ACPT", 205f, 690f, 120f, 150f, desk))
        else -> listOf(key("LIBRARY", 378f, 62f, 96f, 62f, "SCANS"), key("I", 376f, 138f, 34f, 46f, "VIEW"), key("E", 410f, 138f, 34f, 46f, "RANGE"), key("ID", 444f, 138f, 34f, 46f, "KEYS"), key("RES", 376f, 190f, 34f, 46f, "RES"), key("SCALE", 410f, 190f, 34f, 46f, "SCALE"), key("ZERO", 444f, 190f, 34f, 46f, "ZERO")) +
            List(4) { four(it, 72f + it * 36, 340f, 36f, 106f) } + listOf(key("RVS", 216f, 340f, 36f, 106f, "OLDER"), key("FWD", 252f, 340f, 36f, 106f, "NEWER"), key("ERASE", 288f, 340f, 36f, 106f, "ERASE"), key("F1/F2", 346f, 338f, 110f, 110f, swap), key("INPUT", 215f, 496f, 100f, 44f, "RECORD"), key("ACPT", 205f, 570f, 120f, 150f, desk))
    } + if (m.medical && m.mark != Mark.ENT) listOf(key("PROBE", 205f, 860f, 120f, 50f, "PROBE")) else emptyList()
}

@Composable fun Classic(m: Model, modifier: Modifier = Modifier) {
    val pen = rememberPen(); val print = rememberPrint(); val k = m.mark; val open = rememberLid(m, 560); val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val density = LocalDensity.current; val s = with(density) { min(maxWidth.toPx() / W, maxHeight.toPx() / TALL) }; val shut = m.lid == Lid.CLOSED; val on = m.lid == Lid.READY || m.lid == Lid.SCANNING || m.lid == Lid.RESULT; val keys = classicKeys(m)
        fun Float.u() = with(density) { (this@u * s).toDp() }
        fun Modifier.at(r: Rect) = offset(r.left.u(), r.top.u()).size(r.width.u(), r.height.u())
        @Composable fun Part(r: Rect, name: Any, draw: DrawScope.() -> Unit) = Still(s, r, Modifier.at(r), k, name, draw = draw)
        @Composable fun Keys(of: List<Key>) = of.forEach { ClassicKey(m, it, on, Modifier.at(box(it.x, it.y, it.w, it.h)), s) }
        @Composable fun Screen() = Canvas(Modifier.at(screenOf(k)).then(if (!shut) Modifier.semantics { contentDescription = "DISPLAY " + m.lid + " " + m.message }.sideways(m).clickable(onClickLabel = t("FULL SCREEN")) { m.press("FULL SCREEN") } else Modifier)) { if (on) display(m, pen, frame(k, Rect(Offset.Zero, size), print)) }
        /** What glows within [y0]..[y1], and the names of the keys. It belongs to the part it is on and moves and hides with it: a finger can hold the lid shut while the device still counts as open. */
        @Composable fun Face(y0: Float, y1: Float, of: List<Key>, names: Boolean = true) = Canvas(Modifier.fillMaxSize()) { scale(s, s, Offset.Zero) { if (on) clipRect(-W, y0, 2 * W, y1) { lamps(m, k) }; if (names && m.labels) tags(of, pen) } }
        /** A layer that turns about a line at [y]; what it holds is never drawn anew while it moves. */
        @Composable fun Turning(y: Float, how: GraphicsLayerScope.(Float) -> Unit, content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxSize().graphicsLayer { transformOrigin = TransformOrigin(.5f, y / TALL); cameraDistance = 14 * density.density; how(open.value) }, content = content)
        // Shut, the scanner and the old tricorder are shorter: they stay in the middle. The head and the hood open upwards, the panel downwards.
        Box(Modifier.size(W.u(), TALL.u()).graphicsLayer { translationY = -(1 - open.value) * s * when (k) { Mark.ENT -> 150f; Mark.TOS -> 115f; else -> 0f } }.lidDrag(m, open, scope, 340f * s, k != Mark.SNW)) {
            // The lower edge shuts it; lies under the keys.
            if (on) { val y = when (k) { Mark.ENT -> 750f; Mark.SNW -> 850f; else -> 740f }; Box(Modifier.at(box(0f, y, W, TALL - y)).edge("EDGE", m)) }
            when (k) {
                Mark.ENT -> {
                    Turning(0f, { translationY = (1 - it) * SLIDE * s }) { Part(Rect(40f, 10f, 490f, 545f), "head") { scannerHead() }; Screen(); keys.filter { it.y < 470 }.let { Keys(it); Face(0f, 470f, it) } }
                    Part(Rect(16f, 466f, 514f, TALL), "body") { scannerBody() }; keys.filter { it.y > 470 }.let { Keys(it); Face(470f, TALL, it, on) }
                }
                Mark.SNW -> {
                    Part(Rect(20f, 30f, 510f, TALL), if (m.medical) "case, medical" else "case") { foldingCase(m.medical) }; Screen(); keys.filter { it.y < 300 }.let { Keys(it); Face(0f, FOLD, it) }; keys.filter { it.y > 660 }.let { Keys(it); Face(660f, TALL, it, on) }
                    Turning(FOLD, { val a = (1 - it) * 180; rotationX = a; alpha = if (a > 90) 0f else 1f }) { Part(Rect(48f, FOLD, 482f, 660f), "panel") { foldingPanel() }; keys.filter { it.y > 400 && it.y < 660 }.let { Keys(it); Face(FOLD, 660f, it) } }
                    Turning(FOLD, { val a = (1 - it) * 180; rotationX = -(180 - a); alpha = if (a > 90) 1f else 0f }) { Part(Rect(48f, 60f, 482f, FOLD + 6), "cover") { foldingCover() } }
                }
                else -> {
                    Part(Rect(0f, 256f, W, TALL), if (m.medical) "case, medical" else "case") { hoodedCase(m.medical) }; keys.filter { it.y in 330f..460f }.let { Keys(it); Face(326f, 462f, it) }; keys.filter { it.y > 550 }.let { Keys(it); Face(550f, TALL, it, on) }
                    Turning(462f, { scaleY = cos(it * PI.toFloat()).coerceAtLeast(.01f); alpha = if (it < .5f) 1f else 0f }) { Part(Rect(40f, 322f, 490f, 466f), "door") { slab(box(44f, 326f, 442f, 136f), Color(0xFF1E1F22), 4f, .12f); slab(box(222f, 334f, 86f, 22f), STEEL, 5f) } }
                    Turning(462f, { scaleY = -cos(it * PI.toFloat()).coerceAtMost(-.01f); alpha = if (it < .5f) 0f else 1f }) { Part(Rect(40f, 458f, 490f, 540f), "door, open") { slab(box(44f, 462f, 442f, 62f), Color(0xFF26272B), 4f, .2f); slab(box(222f, 506f, 86f, 26f), STEEL, 5f) }; keys.filter { it.id == "INPUT" }.let { Keys(it); Face(462f, 550f, it) } }
                    Turning(288f, { scaleY = .16f + .84f * sin(it * PI.toFloat() / 2); alpha = if (it < .5f) 1f else 0f }) { Part(Rect(30f, 30f, 500f, 296f), "hood") { slab(box(34f, 34f, 462f, 254f), BLACK, 16f, .16f) } }
                    Turning(288f, { scaleY = .16f + .84f * sin(it * PI.toFloat() / 2); alpha = if (it < .5f) 0f else 1f }) { Part(Rect(30f, 30f, 500f, 296f), "hood, open") { hoodFace() }; Screen(); keys.filter { it.y < 280 }.let { Keys(it); Face(0f, 288f, it) } }
                    Part(Rect(36f, 280f, 494f, 330f), "band") { slab(box(40f, 284f, 450f, 40f), Color(0xFF9DA1A4), 5f, .4f) }
                }
            }
            // What has no key of its own opens and shuts: all of the shut device, the cap, the upper rim or the band.
            Box(Modifier.at(if (shut) box(0f, 0f, W, TALL) else when (k) { Mark.ENT -> box(0f, 0f, W, 165f); Mark.SNW -> box(0f, 30f, W, 40f); else -> box(0f, 282f, W, 46f) }).press("LID") { m.toggleLid() })
            if (m.probeOut && k != Mark.ENT) { val r = Rect(442f, 640f, 520f, 913f); Still(s * 1.3f, box(0f, 0f, 60f, 210f), Modifier.at(r)) { handProbe() }; Canvas(Modifier.at(r)) { scale(s * 1.3f, s * 1.3f, Offset.Zero) { m.beats; probeLights(m.lid == Lid.SCANNING && !m.calm, m.time, k == Mark.SNW) } } }
        }
    }
}
@Composable private fun ClassicKey(m: Model, key: Key, on: Boolean, place: Modifier, s: Float) {
    var down by remember { mutableStateOf(false) }; val help = t(key.help)
    Canvas(if (!on) place else place.semantics { contentDescription = key.id; role = Role.Button; onClick(help) { m.press(key.id); true } }.pointerInput(key.id) { awaitEachGesture { awaitFirstDown().consume(); down = true; val up = waitForUpOrCancellation(); down = false; if (up != null) { up.consume(); m.press(key.id) } } }) {
        scale(s, s, Offset.Zero) {
            if (down) drawRoundRect(Color.White.copy(.35f), size = Size(key.w, key.h), cornerRadius = CornerRadius(min(key.w, key.h) * .3f))
        }
    }
}

/** The names of the keys, as small tags above all lamps; along a narrow key they stand upright. */
private fun DrawScope.tags(keys: List<Key>, pen: Pen) = with(pen) { for (k in keys) { val help = t(k.help); if (help.isEmpty()) continue
    val upright = k.h > k.w * 2.2f; val long = if (upright) k.h else k.w; val c = Offset(k.x + k.w / 2, k.y + k.h / 2); val lines = if (upright || k.w > 60) listOf(help) else twoLines(help); val z = if (k.w > 100) 21f else if (upright) 18f else 15f; val h = lines.size * z * 1.1f + 5
    val w = min(lines.maxOf { width(it, z) } + 8, long - 1)
    rotate(if (upright) -90f else 0f, c) { drawRoundRect(Color.Black.copy(.72f), Offset(c.x - w / 2, c.y - h / 2), Size(w, h), CornerRadius(4f)); lines.forEachIndexed { i, x -> text(x, c.x, c.y + (i - (lines.size - 1) / 2f) * z * 1.1f, z, Color(0xFFFFE9B0), Paint.Align.CENTER, w - 5) } }
} }
// --- parts
private val STEEL = Color(0xFFB9BCBE); private val BLACK = Color(0xFF1B1C1F); private val COPPER = Color(0xFFB9714F); private val ORANGE = Color(0xFFFF7A2E); private val BLUE = Color(0xFF3FA9FF)
private fun DrawScope.slab(r: Rect, c: Color, radius: Float, shine: Float = .25f) {
    drawRoundRect(Color.Black.copy(.5f), Offset(r.left, r.top + 3), r.size, CornerRadius(radius))
    drawRoundRect(Brush.verticalGradient(listOf(mix(c, Color.White, shine), c, mix(c, Color.Black, .22f)), r.top, r.bottom), r.topLeft, r.size, CornerRadius(radius)); drawRoundRect(mix(c, Color.White, .4f).copy(.5f), r.topLeft, r.size, CornerRadius(radius), style = Stroke(1.5f))
}
private fun DrawScope.knob(x: Float, y: Float, r: Float, c: Color = STEEL, turn: Float = -.5f) { val o = Offset(x, y)
    drawCircle(Color.Black.copy(.55f), r + 2.5f, Offset(x, y + 2.5f)); drawCircle(Brush.linearGradient(listOf(mix(c, Color.White, .55f), c, mix(c, Color.Black, .5f)), Offset(x - r, y - r), Offset(x + r, y + r)), r, o); drawCircle(mix(c, Color.Black, .35f), r * .72f, o, style = Stroke(1.3f))
    drawLine(Color.Black.copy(.75f), Offset(x + sin(turn) * r * .15f, y - cos(turn) * r * .15f), Offset(x + sin(turn) * r * .85f, y - cos(turn) * r * .85f), r * .17f, StrokeCap.Round) }
/** The round window with the turning pattern. */
private fun DrawScope.moire(x: Float, y: Float, r: Float, t: Float, c: Color, lit: Boolean) { val o = Offset(x, y)
    drawCircle(Color.Black, r + 12, Offset(x, y + 3)); drawCircle(Brush.linearGradient(listOf(Color.White, STEEL, Color(0xFF55585C)), Offset(x - r, y - r), Offset(x + r, y + r)), r + 9, o); drawCircle(mix(Color.Black, c, if (lit) .28f else .1f), r, o)
    for (n in 0..1) { val p = Path(); for (i in 0 until 26) { val a = i * 2 * PI.toFloat() / 26 + (if (n == 0) t * .5f else -t * .35f); val b = a + if (n == 0) .8f else -.35f; p.moveTo(x + cos(a) * r * .12f, y + sin(a) * r * .12f); p.quadraticTo(x + cos(a) * r * .6f, y + sin(a) * r * .6f, x + cos(b) * r * .97f, y + sin(b) * r * .97f) }; drawPath(p, c.copy(if (lit) .75f else .25f), style = Stroke(r * .035f)) }
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(.28f), Color.Transparent), Offset(x - r * .35f, y - r * .4f), r * .7f), r, o) }
/** A case covered with black leather, silver rails at its sides. */
private fun DrawScope.leather(r: Rect, radius: Float, rail: Float) {
    val p = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(r, CornerRadius(radius))) }; drawRoundRect(Color.Black, Offset(r.left, r.top + 5), r.size, CornerRadius(radius)); metal(p, BLACK, r.top, r.bottom, .1f, .35f)
    if (rail > 0) for (x in listOf(r.left + rail, r.right - rail - 8)) drawRect(Brush.horizontalGradient(listOf(Color(0xFF6A6D70), Color.White, Color(0xFF85888B)), x, x + 8), Offset(x, r.top + 14), Size(8f, r.height - 28))
}
/** The hollow for the thumb. */
private fun DrawScope.scoop(y: Float, h: Float) { val p = Path().apply { moveTo(215f, y); lineTo(315f, y); cubicTo(312f, y + h * .6f, 290f, y + h, 265f, y + h); cubicTo(240f, y + h, 218f, y + h * .6f, 215f, y); close() }; drawPath(p, Brush.verticalGradient(listOf(Color.Black, Color(0xFF2A2B2F)), y, y + h)); drawPath(p, Color.White.copy(.09f), style = Stroke(1.6f)) }

// --- the hand scanner of 2151
private val DARK = Color(0xFF45474C)
private fun DrawScope.scannerHead() {
    val r = box(74f, 120f, 384f, 420f); val p = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(r, CornerRadius(8f))) }; metal(p, DARK, r.top, r.bottom, .12f, .3f)
    drawRect(Color.Black, Offset(97f, 170f), Size(296f, 296f)); drawRect(Color(0xFF070B2C), Offset(105f, 178f), Size(280f, 280f))
    slab(box(402f, 200f, 40f, 92f), COPPER, 14f); drawRoundRect(Color(0xFF6E3A25), Offset(414f, 214f), Size(16f, 64f), CornerRadius(8f)); drawCircle(Color(0xFF26272A), 25f, Offset(422f, 348f)); drawCircle(Brush.radialGradient(listOf(Color(0xFF6E3A25), COPPER), Offset(422f, 348f), 20f), 20f, Offset(422f, 348f)); drawCircle(Color(0xFF3B1D12), 8f, Offset(422f, 348f))
    for (i in 0..1) drawRoundRect(Color(0xFF1B1C1F), Offset(402f, 406f + i * 18), Size(40f, 10f), CornerRadius(5f))
    // The cap: round at the top, with two slots and a step in the middle.
    val cap = Path().apply { moveTo(48f, 160f); lineTo(48f, 104f); cubicTo(54f, 42f, 160f, 18f, 265f, 18f); cubicTo(370f, 18f, 476f, 42f, 482f, 104f); lineTo(482f, 160f); lineTo(462f, 172f); lineTo(340f, 172f); lineTo(322f, 148f); lineTo(208f, 148f); lineTo(190f, 172f); lineTo(68f, 172f); close() }
    translate(0f, 5f) { drawPath(cap, Color.Black.copy(.6f)) }; metal(cap, Color(0xFFD9DADB), 18f, 172f, .5f, .3f)
    for (x in listOf(140f, 366f)) { drawRoundRect(Color(0xFF3A3C40), Offset(x, 34f), Size(24f, 92f), CornerRadius(12f)); drawRoundRect(Color.Black.copy(.5f), Offset(x + 4, 38f), Size(9f, 84f), CornerRadius(5f)) }
    drawPath(Path().apply { moveTo(214f, 144f); lineTo(226f, 112f); lineTo(304f, 112f); lineTo(316f, 144f) }, Color.Black.copy(.25f), style = Stroke(3f))
}
/** The body lies over the part that slides, with rubber grips at its sides. */
private fun DrawScope.scannerBody() {
    for (x in listOf(24f, 474f)) { slab(box(x, 556f, 32f, 380f), Color(0xFF2B2C30), 10f, .15f); for (i in 0..5) slab(box(x - 3, 574f + i * 60, 38f, 42f), Color(0xFF35363B), 12f, .2f) }
    val body = Path().apply { moveTo(50f, 480f); lineTo(174f, 480f); lineTo(206f, 474f); lineTo(324f, 474f); lineTo(356f, 480f); lineTo(480f, 480f); lineTo(480f, 926f); quadraticTo(480f, 958f, 448f, 958f); lineTo(82f, 958f); quadraticTo(50f, 958f, 50f, 926f); close() }
    metal(body, DARK, 474f, 958f, .15f, .3f)
    val plate = Path().apply { moveTo(62f, 584f); lineTo(188f, 584f); lineTo(222f, 624f); lineTo(308f, 624f); lineTo(342f, 584f); lineTo(468f, 584f); lineTo(468f, 922f); quadraticTo(468f, 946f, 444f, 946f); lineTo(86f, 946f); quadraticTo(62f, 946f, 62f, 922f); close() }; metal(plate, Color(0xFFC3C4C6), 584f, 946f, .3f, .16f)
    for (i in 0..1) { drawRoundRect(Color.Black.copy(.35f), Offset(226f + i * 46, 812f), Size(16f, 104f), CornerRadius(8f)); drawRoundRect(Color.White.copy(.6f), Offset(229f + i * 46, 814f), Size(5f, 100f), CornerRadius(3f)) }
    slab(box(84f, 497f, 72f, 26f), ORANGE, 9f); slab(box(84f, 541f, 72f, 26f), Color(0xFFEDEDEA), 9f); slab(box(362f, 504f, 42f, 42f), Color(0xFFF1F1EE), 10f); drawCircle(Color(0xFF1B1C1F), 24f, Offset(445f, 525f))
    // The big key for the thumb: six sides, a flat top and a hollow in it.
    fun six(q: Float, y: Float) = Path().apply { val c = Offset(265f, 539f + y); moveTo(c.x - q * .5f, c.y - q); lineTo(c.x + q * .5f, c.y - q); lineTo(c.x + q, c.y - q * .35f); lineTo(c.x + q, c.y + q * .45f); lineTo(c.x + q * .55f, c.y + q); lineTo(c.x - q * .55f, c.y + q); lineTo(c.x - q, c.y + q * .45f); lineTo(c.x - q, c.y - q * .35f); close() }
    drawPath(six(66f, 4f), Color.Black.copy(.7f)); metal(six(60f, 0f), Color(0xFF6D7074), 478f, 600f, .35f, .4f); slab(box(231f, 506f, 68f, 68f), Color(0xFFCFD0D1), 8f, .5f); drawCircle(Brush.radialGradient(listOf(Color(0xFF55585C), Color(0xFFA5A7A9)), Offset(262f, 534f), 30f), 24f, Offset(265f, 540f))
}

// --- the tricorder of 2259
private fun DrawScope.foldingCase(medical: Boolean) {
    leather(box(24f, 40f, 482f, 920f), 26f, 14f)
    drawRect(Color(0xFF050506), Offset(56f, 58f), Size(418f, 330f)); val sheet = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(box(56f, 72f, 418f, 230f), CornerRadius(8f))) }; metal(sheet, Color(0xFF9FA3A3), 72f, 302f, .35f, .25f)
    drawRoundRect(Color.Black, Offset(66f, 84f), Size(296f, 206f), CornerRadius(16f)); drawRoundRect(Color(0xFF07131A), Offset(74f, 92f), Size(280f, 190f), CornerRadius(10f)); drawRoundRect(Color.Black, Offset(376f, 98f), Size(88f, 44f), CornerRadius(6f)); drawRoundRect(Color(0xFF16262C), Offset(381f, 103f), Size(78f, 34f), CornerRadius(4f))
    for (i in 0..2) { knob(386f + i * 34, 174f, 13f, Color(0xFF4E8791), .4f + i); knob(386f + i * 34, 236f, 15f, STEEL, -.7f + i * .8f) }
    drawRect(Brush.verticalGradient(listOf(Color(0xFF55585C), Color(0xFF17181A)), 306f, 380f), Offset(56f, 306f), Size(418f, 74f)); for (i in 0..13) drawRoundRect(Color.Black, Offset(82f + i * 27, 330f), Size(15f, 30f), CornerRadius(7f))
    // Below the panel: the lower case.
    drawRect(Color.Black.copy(.6f), Offset(58f, 660f), Size(414f, 3f)); drawRoundRect(Color(0xFF8E9194), Offset(228f, 672f), Size(74f, 12f), CornerRadius(3f)); scoop(690f, 150f)
    if (medical) { drawRect(Color.Black.copy(.6f), Offset(58f, 852f), Size(414f, 3f)); slab(box(215f, 868f, 100f, 34f), Color(0xFF8E9194), 8f) }
}
private fun DrawScope.foldingPanel() {
    drawRoundRect(Color.Black.copy(.6f), Offset(54f, FOLD + 6), Size(422f, 262f), CornerRadius(8f)); slab(box(56f, FOLD + 4, 418f, 256f), Color(0xFF24262A), 8f, .12f)
    val left = Path().apply { addRect(box(64f, FOLD + 14, 246f, 236f)) }; metal(left, Color(0xFFB4B6B2), FOLD + 14, FOLD + 250, .4f, .2f)
    for (i in 0..2) { knob(105f, 442f + i * 72, 22f, STEEL, -.8f + i * .7f); knob(161f, 442f + i * 72, 14f, Color(0xFF4E8791), .5f + i); drawRoundRect(Color.Black, Offset(200f + i * 36, 414f), Size(26f, 202f), CornerRadius(5f)) }
    moire(392f, 515f, 56f, 0f, BLUE, false)
}
private fun DrawScope.foldingCover() { slab(box(56f, 66f, 418f, FOLD - 66), Color(0xFF202226), 10f, .1f); drawRoundRect(Color(0xFF9A9DA0), Offset(222f, 84f), Size(86f, 18f), CornerRadius(4f)); drawRect(Color.Black.copy(.5f), Offset(100f, FOLD - 30), Size(330f, 4f)) }

// --- the tricorder of the 2260s
private fun DrawScope.hoodedCase(medical: Boolean) {
    // The strap hangs from both sides.
    for (x in listOf(8f to 26f, 522f to 504f)) drawPath(Path().apply { moveTo(x.second, 350f); cubicTo(x.first, 420f, x.first, 640f, x.second, 760f) }, Color(0xFF0C0C0E), style = Stroke(13f))
    leather(box(20f, 262f, 490f, 698f), 20f, 14f)
    // Inside: the discs, a warm light behind them and the round window.
    val steel = Path().apply { addRect(box(48f, 326f, 434f, 132f)) }; metal(steel, Color(0xFF8F9396), 326f, 458f, .25f, .35f); drawRect(Color(0xFF17130C), Offset(66f, 336f), Size(262f, 114f))
    for (i in 0..6) { val x = 74f + i * 36; drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3B3D40), Color.White, Color(0xFFA9ACAF), Color(0xFF2C2D30)), 340f, 446f), Offset(x, 340f), Size(30f, 106f), CornerRadius(5f)); drawLine(Color.Black.copy(.4f), Offset(x + 15, 344f), Offset(x + 15, 442f), 1.4f) }
    moire(401f, 392f, 44f, 0f, Color(0xFFB9C6CF), false)
    // The door before them, and the lower case.
    drawRect(Color.Black.copy(.6f), Offset(46f, 552f), Size(438f, 3f)); scoop(566f, 176f)
    if (medical) { drawRect(Color.Black.copy(.6f), Offset(46f, 846f), Size(438f, 3f)); slab(box(215f, 866f, 100f, 36f), STEEL, 6f) }
}
private fun DrawScope.hoodFace() {
    slab(box(34f, 34f, 462f, 254f), BLACK, 16f, .12f); val face = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(box(46f, 46f, 438f, 236f), CornerRadius(10f))) }; metal(face, Color(0xFF7B7F83), 46f, 282f, .3f, .25f)
    drawRoundRect(Color.Black, Offset(57f, 57f), Size(308f, 208f), CornerRadius(26f)); drawRoundRect(Color(0xFF10151B), Offset(66f, 66f), Size(290f, 190f), CornerRadius(18f))
    drawRoundRect(Color(0xFF2A2C2F), Offset(380f, 64f), Size(92f, 58f), CornerRadius(5f)); for (i in 0..8) for (j in 0..4) drawCircle(Color.Black, 2.6f, Offset(389f + i * 9.3f, 72f + j * 10.5f))
    for (i in 0..5) knob(393f + i % 3 * 34, 161f + i / 3 * 52, 14f, if (i < 3) Color(0xFF3A3C40) else STEEL, -.8f + i * .5f)
}

// --- what glows
private fun DrawScope.lamps(m: Model, k: Mark) {
    m.beats; val on = m.lid == Lid.SCANNING; val t = if (m.calm) 0f else m.time; val step = (t * 6).toInt(); val pick = m.chosen
    fun p(lit: Boolean, idle: Float = .7f) = if (!on || m.calm) idle else if (lit) 1f else .15f
    when (k) {
        Mark.ENT -> { led(box(427f, 507f, 36f, 36f), ORANGE, p(step % 2 == 0, .9f), true); led(box(84f, 497f, 72f, 26f), ORANGE, if (m.live) 1f else .45f); led(box(84f, 541f, 72f, 26f), Color(0xFFF5F3EA), if (m.lid == Lid.RESULT) 1f else .75f)
            if (on) drawCircle(BLUE.copy(.35f + .3f * Finding.wave(t * 2)), 25f, Offset(265f, 540f)); for (i in 0..1) led(box(404f, 407f + i * 18, 36f, 8f), BLUE, p((step + i) % 2 == 0, .4f), true) }
        Mark.SNW -> { moire(392f, 515f, 56f, t, BLUE, true); val v = m.strength
            for ((i, c) in listOf(Color(0xFFFF4B4B), Color(0xFFE4E85A), Color(0xFFFF5F8A)).withIndex()) { val h = 190 * (if (on) (v * (.7f + .3f * Finding.wave(t * (1.3f + i * .4f) + i))).coerceIn(.05f, 1f) else if (m.lid == Lid.RESULT) v.coerceIn(.05f, 1f) else .2f + .15f * i); drawRect(c, Offset(206f + i * 36, 610f - h), Size(14f, h)) }
            for (i in 0..3) if (pick == i) drawCircle(Color(0xFF7CF3FF), if (i % 2 == 0) 26f else 18f, Offset(if (i % 2 == 0) 105f else 161f, 442f + i / 2 * 72), style = Stroke(3f))
            for (i in 0..2) led(box(379f + i * 34, 167f, 14f, 14f), Color(0xFF7CF3FF), p((step + i) % 3 == 0, .45f), true); for (i in 0..5) drawRect(Color(0xFF7CF3FF).copy(p((step + i) % 3 == 0, .6f)), Offset(389f + i * 11, 130f - 5 * ((i * 7 + step) % 5)), Size(6f, 4f + 5 * ((i * 7 + step) % 5))) }
        else -> { moire(401f, 392f, 44f, t, Color(0xFFD8E6F0), true); drawRect(Brush.verticalGradient(listOf(Color(0x66FFD98A), Color.Transparent), 336f, 372f), Offset(66f, 336f), Size(262f, 36f))
            for (i in 0..3) if (pick == i) drawRoundRect(Color(0xFFFFC35A), Offset(73f + i * 36, 339f), Size(32f, 108f), CornerRadius(6f), style = Stroke(3.4f))
            for ((i, c) in listOf(Color(0xFFFF4B3E), Color(0xFFFFC23A), Color(0xFF57E07A), Color(0xFF5AB4FF)).withIndex()) led(box(384f + i * 22, 250f, 15f, 15f), c, p(if (on) m.strength * 4 > i || step % 4 == i else true, if (i == 2) .9f else .35f), true) }
    }
}
