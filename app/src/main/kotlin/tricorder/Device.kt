package tricorder

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

@Composable fun rememberPen(): Pen { val c = LocalContext.current; return remember { Pen(Typeface.create(c.resources.getFont(R.font.antonio), 600, false), Typeface.create("sans-serif-condensed", Typeface.BOLD), c.resources.getFont(R.font.cyrillic_bold)) } }
/** The broad letters printed on the props. */
@Composable fun rememberPrint(): Pen = remember { Pen(Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 600, false), wide = 1.22f) }

/** The scan key: held or, by choice, tapped on and off. */
@Composable fun Modifier.scanKey(m: Model, down: MutableState<Boolean>): Modifier {
    val tap = m.tapToScan
    return semantics { contentDescription = "SCAN"; role = Role.Button; onClick { if (m.lid == Lid.SCANNING) m.release() else m.scan(); true } }.pointerInput(tap) {
        awaitEachGesture {
            awaitFirstDown().consume(); down.value = true
            if (tap) { if (m.lid == Lid.SCANNING) m.release() else m.scan(); waitForUpOrCancellation() }
            else { m.scan(); do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }); m.release() }
            down.value = false
        }
    }
}
@Composable fun ScanKey(m: Model, pen: Pen, modifier: Modifier) { val down = remember { mutableStateOf(false) }
    Canvas(modifier.scanKey(m, down)) { keyFace(size, GREEN, down.value || m.lid == Lid.SCANNING, true); with(pen) { text(t(if (m.lid == Lid.CLOSED) "OPEN" else "SCAN"), size.width / 2, size.height / 2, min(size.height * .46f, 34.dp.toPx()), Color(0xFF101014), Paint.Align.CENTER, size.width * .86f) } } }

/** A swipe over the screen goes to the next sensor or program. */
fun Modifier.sideways(m: Model) = pointerInput(Unit) { var sum = 0f; detectHorizontalDragGestures(onDragStart = { sum = 0f }, onDragEnd = { if (abs(sum) > 48.dp.toPx() && m.lid != Lid.SCANNING) m.press(if (sum < 0) "RIGHT" else "LEFT") }) { c, d -> c.consume(); sum += d } }

@Composable fun Device(m: Model, modifier: Modifier = Modifier) {
    if (m.mark.classic) return Classic(m, modifier)
    val pen = rememberPen(); val print = rememberPrint(); val open = rememberLid(m, 620); val k = m.mark; val crown = k.crown(m.medical); val tall = FOOT + crown; val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val density = LocalDensity.current; val s = with(density) { min(maxWidth.toPx() / W, maxHeight.toPx() / tall) }
        fun Float.u() = with(density) { (this@u * s).toDp() }
        fun Modifier.at(x: Float, y: Float, w: Float, h: Float) = offset(x.u(), (y + crown).u()).size(w.u(), h.u())
        val axis = TransformOrigin(.5f, (HINGE + crown) / tall); val shut = m.lid == Lid.CLOSED; val on = m.lid == Lid.READY || m.lid == Lid.SCANNING || m.lid == Lid.RESULT
        @Composable fun Part(r: Rect, vararg of: Any, draw: DrawScope.() -> Unit) = Still(s, r, Modifier.at(r.left, r.top, r.width, r.height), *of, draw = draw)
        // The lid follows the finger: down opens, up closes. Let go early, it falls back.
        Box(Modifier.size(W.u(), tall.u()).graphicsLayer { translationY = (1 - open.value) * (FOOT - HINGE) / 2 * s }.lidDrag(m, open, scope, 420f * s, false)) {
            Part(Rect(0f, -crown, W, HINGE + 20), k, m.medical) { body(k, m.medical, print); hinge(k) }
            Canvas(Modifier.matchParentSize()) { scale(s, s, Offset.Zero) { translate(0f, crown) { lights(m, k) } } }
            // The head and, when it is shut, the whole lid.
            Box(Modifier.at(0f, 0f, W, if (shut) HINGE + 20 else HEAD_END + 16).press("LID") { m.toggleLid() })
            if (m.medical) Box(Modifier.at(if (crown > 0) 60f else 74f, if (crown > 0) -crown else 0f, if (crown > 0) 410f else 382f, if (crown > 0) crown - 6 else 84f).press("PROBE") { if (m.lid == Lid.CLOSED) m.toggleLid() else m.press("PROBE") })
            val keys = keysOf(m)
            // Everything is there from the start and is only moved, shown or hidden: nothing is made while the lid turns.
            Canvas(Modifier.at(SCREEN.left, SCREEN.top, SCREEN.width, SCREEN.height).then(if (!shut) Modifier.semantics { contentDescription = "DISPLAY " + m.lid + " " + m.message }.sideways(m).clickable(onClickLabel = t("FULL SCREEN")) { m.press("FULL SCREEN") } else Modifier)) { if (on) display(m, pen, frame(k, Rect(Offset.Zero, size), print)) else drawRect(Color(0xFF05070A)) }
            for (x in keys.filter { it.y < HINGE }) DeviceKey(m, k, x, on, print, pen, Modifier.at(x.x, x.y, x.w, x.h), s)
            // The lid turns about the hinge: first its outer side over the screen, then the inner one below.
            Box(Modifier.matchParentSize().graphicsLayer { val a = (1 - open.value) * 180; transformOrigin = axis; rotationX = -(180 - a); cameraDistance = 14 * density.density; alpha = if (a > 90) 1f else 0f }) { Part(Rect(0f, 150f, W, HINGE + 24), k) { lidOutside(k) } }
            Box(Modifier.matchParentSize().graphicsLayer { val a = (1 - open.value) * 180; transformOrigin = axis; rotationX = a; cameraDistance = 14 * density.density; alpha = if (a > 90) 0f else 1f }) {
                Part(Rect(0f, HINGE, W, FOOT), k, "in") { lidInside(k, print) }
                // Free metal: the hinge and the lower rim, with the name plate.
                if (on) for ((name, y, h) in listOf(Triple("HINGE", HINGE - 18, 48f), Triple("EDGE", 878f, FOOT - 878))) Box(Modifier.at(0f, y, W, h).edge(name, m))
                for (x in keys.filter { it.y > HINGE }) DeviceKey(m, k, x, on, print, pen, Modifier.at(x.x, x.y, x.w, x.h), s)
            }
            if (m.probeOut) { val z = if (crown > 0) 1.5f else 1f // the scanner in the hand, beside the head and clear of keys and screen
                val place = Modifier.at(if (crown > 0) 430f else 462f, if (crown > 0) -crown + 20 else -4f, 60 * z, 210 * z); Still(s * z, Rect(0f, 0f, 60f, 210f), place) { handProbe() }
                Canvas(place) { scale(s * z, s * z, Offset.Zero) { m.beats; probeLights(m.lid == Lid.SCANNING && !m.calm, m.time, k == Mark.TR590) } } }
        }
    }
}

/** 0 is shut, 1 is open; read it only where something is drawn or moved, never while composing: that would make all anew in every frame. */
@Composable fun rememberLid(m: Model, ms: Int): Animatable<Float, AnimationVector1D> {
    val open = remember { Animatable(if (m.lid == Lid.CLOSED) 0f else 1f) }
    LaunchedEffect(m.lid) { if (m.lid == Lid.OPENING || m.lid == Lid.CLOSING) { swing(m, open, if (m.lid == Lid.OPENING) 1f else 0f, ms); m.settled() } }
    return open
}
private suspend fun swing(m: Model, open: Animatable<Float, AnimationVector1D>, to: Float, ms: Int = 620) { open.animateTo(to, tween(if (m.calm) 1 else (ms * abs(to - open.value)).toInt().coerceAtLeast(120), easing = FastOutSlowInEasing)) }
/** The part that moves follows the finger over [way]; [up]: it opens upwards. */
fun Modifier.lidDrag(m: Model, open: Animatable<Float, AnimationVector1D>, scope: CoroutineScope, way: Float, up: Boolean) = pointerInput(way, up) {
    var from = 0f; var sum = 0f
    fun may() = m.lid == Lid.CLOSED || m.lid == Lid.READY || m.lid == Lid.RESULT
    fun end(done: Boolean) { val far = abs(sum) > min(way * .3f, 56.dp.toPx()); if (done && may() && far && (sum > 0) == (from == 0f)) m.toggleLid() else if (may()) scope.launch { swing(m, open, from) } }
    detectVerticalDragGestures(onDragStart = { sum = 0f; from = if (m.lid == Lid.CLOSED) 0f else 1f }, onDragEnd = { end(true) }, onDragCancel = { end(false) }) { c, d -> if (may()) { c.consume(); sum += if (up) -d else d; val to = (from + sum / way).coerceIn(0f, 1f); if (!m.calm) scope.launch { open.snapTo(to) } } }
}
fun Modifier.press(name: String, act: () -> Unit) = semantics { contentDescription = name; role = Role.Button; onClick { act(); true } }.pointerInput(name) { awaitEachGesture { awaitFirstDown(); if (waitForUpOrCancellation() != null) act() } }

/** A press on free metal shuts the open device; the keys on it go first. */
fun Modifier.edge(name: String, m: Model) = press(name) { if (m.lid == Lid.READY || m.lid == Lid.RESULT) m.toggleLid() }

/** Metal painted once into a picture of [r] and kept while [of] stays the same: moving it costs next to nothing. */
@Composable fun Still(s: Float, r: Rect, place: Modifier, vararg of: Any, draw: DrawScope.() -> Unit) {
    val image = remember(s, r, *of) { val i = ImageBitmap((r.width * s).toInt().coerceAtLeast(1), (r.height * s).toInt().coerceAtLeast(1)); CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(i), Size(i.width.toFloat(), i.height.toFloat())) { scale(s, s, Offset.Zero) { translate(-r.left, -r.top) { draw() } } }; i.prepareToDraw(); i }
    Canvas(place) { drawImage(image) }
}

@Composable private fun DeviceKey(m: Model, k: Mark, key: Key, on: Boolean, print: Pen, pen: Pen, place: Modifier, s: Float) {
    val down = remember { mutableStateOf(false) }
    val act = if (!on) Modifier else Modifier.semantics { contentDescription = key.id; role = Role.Button; onClick(t(key.help)) { m.press(key.id); true } }.pointerInput(key.id) { awaitEachGesture { awaitFirstDown().consume(); down.value = true; val up = waitForUpOrCancellation(); down.value = false; if (up != null) { up.consume(); m.press(key.id) } } }
    Canvas(place.then(act)) { m.beats; scale(s, s, Offset.Zero) { printedKey(m, k, key, down.value, print, pen) } }
}

/** The display alone, as large as the phone, upright or on its side. */
@Composable fun FullScreen(m: Model) {
    val pen = rememberPen()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(6.dp)) {
        val tall = maxHeight > maxWidth; val screen: @Composable (Modifier) -> Unit = { mod -> Canvas(mod.semantics { contentDescription = "DISPLAY " + m.lid + " " + m.message }.sideways(m).clickable(remember { MutableInteractionSource() }, null, onClickLabel = t("SMALL")) { m.view = View.DEVICE }) { drawRoundRect(Color(0xFF02050A), cornerRadius = CornerRadius(18f)); display(m, pen, Rect(Offset.Zero, size)) } }
        val keys = listOf("LEFT" to "◀", "RIGHT" to "▶", "I" to "VIEW", "INPUT" to "RECORD") + (if (m.live) listOf("ZERO" to "ZERO", "SCALE" to "SCALE", "RES" to "RES") else listOf("RVS" to "OLDER", "FWD" to "NEWER", "ERASE" to "ERASE")) + ("SMALL" to "SMALL")
        @Composable fun small(id: String, text: String, mod: Modifier) = PlainKey(id, t(text), if (id == "SMALL") LILAC else PEACH, pen, mod) { if (id == "SMALL") { m.press("SMALL"); m.view = View.DEVICE } else m.press(id) }
        if (tall) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            screen(Modifier.weight(1f).fillMaxWidth()); Canvas(Modifier.fillMaxWidth().height(18.dp)) { meter(m, Rect(Offset.Zero, size), true) }
            keys.chunked(4).forEach { r -> Row(Modifier.height(44.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { r.forEach { (a, b) -> small(a, b, Modifier.weight(1f).fillMaxHeight()) } } }
            ScanKey(m, pen, Modifier.fillMaxWidth().height(84.dp))
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            screen(Modifier.weight(1f).fillMaxHeight()); Canvas(Modifier.fillMaxHeight().width(18.dp)) { meter(m, Rect(Offset.Zero, size)) }
            Column(Modifier.width(150.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { keys.chunked(2).forEach { r -> Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) { r.forEach { (a, b) -> small(a, b, Modifier.weight(1f).fillMaxHeight()) } } }; ScanKey(m, pen, Modifier.fillMaxWidth().weight(2.2f)) }
        }
    }
}
@Composable fun PlainKey(id: String, label: String, color: Color, pen: Pen, modifier: Modifier, press: () -> Unit) {
    val down = remember { mutableStateOf(false) }; val now by rememberUpdatedState(press)
    Canvas(modifier.semantics { contentDescription = id; role = Role.Button; onClick(label) { now(); true } }.pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); down.value = true; val up = waitForUpOrCancellation(); down.value = false; if (up != null) now() } }) {
        keyFace(size, color, down.value, true); with(pen) { text(label, size.width / 2, size.height / 2, min(size.height * .4f, 17.dp.toPx()), Color(0xFF101014), Paint.Align.CENTER, size.width * .88f) }
    }
}
