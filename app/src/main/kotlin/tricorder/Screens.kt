package tricorder

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The two colours of the readings: each device has its own. */
private var CYAN = Color(0xFF45DDF5); private var AMBER = Color(0xFFFFC94A)
private fun ink(m: Model) { when (m.mark) {
    Mark.ENT -> { CYAN = if (m.medical) Color(0xFF6FB4FF) else Color(0xFF4DF27A); AMBER = Color(0xFFBFE0FF) }
    Mark.SNW -> { CYAN = Color(0xFF5CE0EE); AMBER = Color(0xFFF4B860) }
    Mark.TOS -> { CYAN = Color(0xFF9CCBFF); AMBER = Color(0xFFFF9F55) }
    else -> { CYAN = Color(0xFF45DDF5); AMBER = Color(0xFFFFC94A) }
} }
private val VIOLET = Color(0xFF8E6BC8)
val RED = Color(0xFFFF6A55)

fun latin(s: String) = s.all { it.code < 0x250 || it.code in 0x2000..0x2BFF }
fun cyrillic(s: String) = s.all { it.code < 0x250 || it.code in 0x400..0x52F || it.code in 0x2000..0x2BFF }
/** [other]: for letters that neither [face] nor [cyr] has. [wide]: as the prints on the props. */
class Pen(private val face: Typeface, private val other: Typeface = face, private val cyr: Typeface = other, wide: Float = 1f) {
    private fun pick(s: String) = if (latin(s)) face else if (cyrillic(s)) cyr else other
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; letterSpacing = .04f; textScaleX = wide }
    private val c = Paint.FontMetrics()
    fun width(s: String, size: Float): Float { p.typeface = pick(s); p.textSize = size; return p.measureText(s) }
    /** [y] is the middle of the capitals; [room] makes long texts smaller. */
    fun DrawScope.text(s: String, x: Float, y: Float, size: Float, color: Color, align: Paint.Align = Paint.Align.LEFT, room: Float = 0f) {
        p.typeface = pick(s); p.textSize = size; p.color = color.toArgb(); p.textAlign = align
        if (room > 0) { val w = p.measureText(s); if (w > room) p.textSize = size * room / w }
        p.getFontMetrics(c); drawContext.canvas.nativeCanvas.drawText(s, x, y - (c.ascent * .82f) / 2, p)
    }
}

/** The display. It fills any [r]: small in the device, wide or tall when enlarged. */
fun DrawScope.display(m: Model, pen: Pen, r: Rect) = with(pen) {
    m.beats; ink(m) // read, so that each frame of a scan is drawn
    val tall = r.height > r.width; val u = if (tall) r.width / 230f else min(r.width / 301f, r.height / 196f); val pad = 11 * u
    val on = m.lid == Lid.SCANNING; val done = m.lid == Lid.RESULT; val live = m.live && m.probe != null; val old = m.replay
    val x0 = r.left + pad; val x1 = r.right - pad; var y = r.top + 17 * u
    text(t(if (old != null) old.title else if (live) m.probe!!.title else if (m.owner) "OWNER" else m.scene.title), x0, y, 17 * u, CYAN, room = (x1 - x0) * .6f)
    val real = old?.live ?: (live || m.owner); val tag = t(if (old != null) (if (old.live) "RECORDED" else "SIM") else if (live || m.owner && m.health.pulse != null) "LIVE" else if (m.owner) "HEALTH DATA" else if (m.medical) "SIMULATION" else "SIM")
    val tw = width(tag, 11 * u); drawRoundRect(if (real) CYAN.copy(.2f) else AMBER.copy(.25f), Offset(x1 - tw - 8 * u, y - 8 * u), Size(tw + 8 * u, 16 * u), CornerRadius(3 * u)); text(tag, x1 - 4 * u, y, 11 * u, if (real) CYAN else AMBER, Paint.Align.RIGHT)
    y += 12 * u; drawLine(CYAN.copy(.7f), Offset(x0, y), Offset(x1, y), u); y += 4 * u
    val foot = r.bottom - 13 * u; val body = Rect(x0, y, x1, foot - 9 * u)
    val rows = if (live) liveRows(m) else if (m.owner) m.health.rows(m.graph == Graph.NUMBERS || tall) else m.finding.rows
    if (old != null) { val rows2 = old.lines; val h = min(body.height / rows2.size.coerceAtLeast(5), 30 * u); rows2.forEachIndexed { i, l -> text(l, body.left, body.top + h * (i + .5f), min(15 * u, h * .62f), Color.White, room = body.width) } }
    else if (!on && !done) {
        text(t(if (real || !m.medical) "STANDBY" else "NO SAMPLE"), r.center.x, body.center.y - 9 * u, 24 * u, CYAN.copy(.8f), Paint.Align.CENTER, body.width)
        text(t(if (m.tapToScan) "TAP SCAN" else "HOLD SCAN"), r.center.x, body.center.y + 16 * u, 13 * u, AMBER, Paint.Align.CENTER, body.width)
    } else if (live) {
        val (a, b) = split(body, tall, u, if (m.graph == Graph.NUMBERS) .99f else .36f)
        if (m.graph == Graph.NUMBERS) big(pen, rows, a, u) else { table(pen, rows, a, u, on); trace(m, b, u) }
    } else if (m.owner) {
        if (m.graph == Graph.NUMBERS) table(pen, rows, body, u, on) else {
            val a = if (tall) Rect(body.left, body.top, body.right, body.top + min(body.height * .62f, 25 * u * rows.size)) else Rect(body.left, body.top, body.left + body.width * .5f, body.bottom)
            table(pen, rows, a, u, on); pulses(m, pen, if (tall) Rect(body.left, a.bottom + 6 * u, body.right, body.bottom) else Rect(a.right + 6 * u, body.top, body.right, body.bottom), u)
        }
    } else when (m.scene) {
        Scene.SPECTRUM -> { val (a, b) = split(body, tall, u, .37f); table(pen, rows, a, u, on); if (m.graph == Graph.TRACE) wave(m, b, u) else spectrum(m, b, u) }
        Scene.VITALS -> { val (a, b) = split(body, tall, u, .4f); table(pen, rows, a, u, on); val fw = if (tall) b.width * .3f else b.width * .34f; heart(m, Rect(b.left, b.top, b.right - fw - 5 * u, b.bottom), u); figure(Rect(b.right - fw, b.top, b.right, b.bottom), u, on, m.time) }
        Scene.LIFE -> { val (a, b) = split(body, tall, u, .37f); table(pen, rows, a, u, on); radar(m, b, u) }
        Scene.ENERGY -> { val (a, b) = split(body, tall, u, .37f); table(pen, rows, a, u, on); wave(m, b, u) }
        Scene.CORE, Scene.GRID, Scene.HULL, Scene.SUBSPACE, Scene.RADIATION -> if (m.graph == Graph.NUMBERS) table(pen, rows, body, u, on) else { val (a, b) = split(body, tall, u, .5f); table(pen, rows, a, u, on); when (m.scene) { Scene.CORE -> core(m, b, u); Scene.GRID -> conduits(m, b, u); Scene.HULL -> hull(m, b, u); Scene.SUBSPACE -> bubble(m, b, u); else -> wave(m, b, u) } }
        else -> bars(pen, rows, body, u, on, m.time)
    }
    val say = when { m.message.isNotEmpty() -> m.message; old != null -> java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(old.time)); on -> t("SCANNING") + "  %.1f s".format(m.time); done && !m.live && m.finding.nothing -> t("NO LIFE SIGNS"); done && !m.live && m.finding.fault -> t("FAULT FOUND"); done -> t("SCAN COMPLETE"); m.view == View.DEVICE && !m.labels && !m.mark.classic -> t("ID: WHAT THE KEYS DO"); else -> "" }
    text(say, x0, foot + 3 * u, 12 * u, if (on) GREEN else AMBER, room = (x1 - x0) * .78f)
    if (m.scans.isNotEmpty()) text(if (old != null) "${m.scans.indexOf(old) + 1} / ${m.scans.size}" else t("REC %s", m.scans.size), x1, foot + 3 * u, 10 * u, CYAN.copy(.6f), Paint.Align.RIGHT)
}
private fun split(r: Rect, tall: Boolean, u: Float, part: Float): Pair<Rect, Rect> =
    if (tall) { val h = min(r.height * .42f, 120 * u); Rect(r.left, r.top, r.right, r.top + h) to Rect(r.left, r.top + h + 6 * u, r.right, r.bottom) }
    else Rect(r.left, r.top, r.left + r.width * part, r.bottom) to Rect(r.left + r.width * part + 6 * u, r.top, r.right, r.bottom)
private fun liveRows(m: Model): List<Row> {
    val t = m.trace; val p = m.probe!!
    fun f(v: Float) = if (v.isNaN()) "--" else if (abs(v) >= 1000) "%.0f".format(v) else "%.2f".format(v)
    return listOf(Row("NOW", f(t.last - m.zero) + " " + p.unit), Row("MIN", f(t.min - m.zero)), Row("MAX", f(t.max - m.zero)), Row("AVG", f(t.mean - m.zero)))
}

private fun DrawScope.table(pen: Pen, rows: List<Row>, r: Rect, u: Float, on: Boolean) = with(pen) {
    val h = min(r.height / rows.size, 27 * u); val s = min(15 * u, h * .62f)
    rows.forEachIndexed { i, row -> val y = r.top + h * (i + .5f); text(t(row.name), r.left, y, s, AMBER, room = r.width * .34f); text(t(row.value), r.left + r.width * .37f, y, s, if (on) AMBER.copy(.75f) else Color.White, room = r.width * .63f) }
}
private fun DrawScope.big(pen: Pen, rows: List<Row>, r: Rect, u: Float) = with(pen) {
    text(rows[0].value, r.center.x, r.top + r.height * .36f, 58 * u, CYAN, Paint.Align.CENTER, r.width)
    rows.drop(1).forEachIndexed { i, row -> text("${t(row.name)}  ${row.value}", r.left + r.width * (i * 2 + 1) / 6, r.top + r.height * .82f, 14 * u, AMBER, Paint.Align.CENTER, r.width / 3.2f) }
}
private fun DrawScope.grid(r: Rect, u: Float, nx: Int = 6, ny: Int = 4) {
    for (i in 0..nx) { val x = r.left + r.width * i / nx; drawLine(CYAN.copy(.16f), Offset(x, r.top), Offset(x, r.bottom), .7f * u) }
    for (i in 0..ny) { val y = r.top + r.height * i / ny; drawLine(CYAN.copy(.16f), Offset(r.left, y), Offset(r.right, y), .7f * u) }
    drawLine(CYAN, Offset(r.left, r.top), Offset(r.left, r.bottom), 1.4f * u); drawLine(CYAN, Offset(r.left, r.bottom), Offset(r.right, r.bottom), 1.4f * u)
}
private fun DrawScope.curve(r: Rect, n: Int, color: Color, width: Float, f: (Int) -> Float) {
    if (n < 2) return; val p = Path(); for (i in 0 until n) { val x = r.left + r.width * i / (n - 1); val y = r.bottom - r.height * f(i).coerceIn(0f, 1f); if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
    drawPath(p, color.copy(.25f), style = Stroke(width * 3)); drawPath(p, color, style = Stroke(width))
}
private fun DrawScope.trace(m: Model, r: Rect, u: Float) {
    grid(r, u); val t = m.trace; val n = min(t.count, 240 / m.zoom); if (n < 2) return; val from = t.count - n
    var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE; for (i in from until t.count) { lo = min(lo, t[i]); hi = max(hi, t[i]) }
    if (!m.ownScale) { lo = 0f; hi = max(hi, m.probe!!.full) } else { val gap = max((hi - lo) * .15f, m.probe!!.full * .004f); lo -= gap; hi += gap }
    m.before?.let { b -> val k = min(b.size, n); curve(r, k, VIOLET, 1.2f * u) { (b[b.size - k + it] - lo) / (hi - lo) } }
    curve(r, n, AMBER, 1.6f * u) { (t[from + it] - lo) / (hi - lo) }
}
private fun DrawScope.spectrum(m: Model, r: Rect, u: Float) {
    grid(r, u, 5, 5); val on = m.lid == Lid.SCANNING; val grown = if (on) (m.time / 1.6f).coerceAtMost(1f) else 1f; val n = 110; val w = r.width / n
    for (i in 0 until n) { val x = i / (n - 1f); val v = m.finding.spectrum(x, if (on) m.time else 0f) * grown; val low = min(v, .16f); drawRect(VIOLET, Offset(r.left + i * w, r.bottom - r.height * low), Size(w * .8f, r.height * low)); if (v > low) drawRect(AMBER, Offset(r.left + i * w, r.bottom - r.height * v), Size(w * .8f, r.height * (v - low))) }
    m.before?.let { b -> curve(r, b.size, CYAN, u) { b[it] } }
    if (on) { val x = r.left + r.width * (m.time * .6f % 1f); drawLine(GREEN, Offset(x, r.top), Offset(x, r.bottom), 1.5f * u) }
}
private fun DrawScope.wave(m: Model, r: Rect, u: Float) {
    grid(r, u); val t = if (m.calm) 0f else m.time; val f = m.finding.peaks
    for ((k, color) in listOf(VIOLET, CYAN, AMBER).withIndex()) curve(r, 120, color, 1.3f * u) { i -> val x = i / 119f; .5f + .4f * f[k].second * Finding.wave(x * (2 + 5 * f[k].first) + t * (.5f + k * .3f)) * Finding.wave(x * .5f) }
}
private fun DrawScope.heart(m: Model, r: Rect, u: Float) {
    grid(r, u); val per = m.finding.patient.pulse / 60f; val now = m.time * per; val span = min(3.2f, 2.6f * per)
    curve(r, 180, CYAN, 1.6f * u) { .22f + .62f * Finding.beat(now - span + span * it / 179f) }
}
/** The owner's heart rate as measured: from the sensor now, or of the last day. No invented heart trace. */
private fun DrawScope.pulses(m: Model, pen: Pen, r: Rect, u: Float) {
    val g = Rect(r.left, r.top, r.right, r.bottom - 13 * u); grid(g, u); val live = m.health.pulse != null; val v: List<Float> = if (live) m.health.recent else m.health.day
    if (v.size > 1) { val lo = v.min() - 5; val hi = v.max() + 5; curve(g, v.size, CYAN, 1.5f * u) { (v[it] - lo) / (hi - lo) }; with(pen) { text("${v.max().toInt()}", g.right - 2 * u, g.top + 7 * u, 10 * u, AMBER, Paint.Align.RIGHT); text("${v.min().toInt()}", g.right - 2 * u, g.bottom - 6 * u, 10 * u, AMBER, Paint.Align.RIGHT) } }
    with(pen) { text(t(if (live) "HEART RATE" else if (v.size > 1) "HEART RATE, 24 H" else "NO HEART RATE TODAY"), r.center.x, r.bottom - 4 * u, 10 * u, CYAN.copy(.8f), Paint.Align.CENTER, r.width) }
}
private fun DrawScope.figure(r: Rect, u: Float, on: Boolean, t: Float) {
    val h = min(r.height * .94f, r.width * 2.6f); val c = r.center.x; val y0 = r.center.y - h / 2; val w = h * .5f
    fun y(v: Float) = y0 + h * v

    val s = Stroke(1.6f * u); drawCircle(CYAN, h * .062f, Offset(c, y(.07f)), style = s)
    val half = listOf(.03f to .14f, .035f to .165f, .13f to .185f, .16f to .23f, .19f to .4f, .2f to .54f, .165f to .54f, .135f to .36f, .115f to .27f, .11f to .42f, .125f to .56f, .1f to .78f, .095f to .97f, .035f to .97f, .035f to .78f, .012f to .58f)
    val p = Path(); half.forEachIndexed { i, (a, b) -> if (i == 0) p.moveTo(c + a * w, y(b)) else p.lineTo(c + a * w, y(b)) }; half.reversed().forEach { (a, b) -> p.lineTo(c - a * w, y(b)) }; p.close()
    drawPath(p, CYAN.copy(.12f)); drawPath(p, CYAN, style = s)
    if (on) { val q = y0 + h * (.5f + .5f * Finding.wave(t * .35f)); drawLine(GREEN, Offset(r.left, q), Offset(r.right, q), 2 * u) }
    val k = 7 * u; for ((x, sx) in listOf(r.left to 1, r.right to -1)) for ((yy, sy) in listOf(r.top to 1, r.bottom to -1)) { drawLine(CYAN, Offset(x, yy), Offset(x + k * sx, yy), u); drawLine(CYAN, Offset(x, yy), Offset(x, yy + k * sy), u) }
}
private fun DrawScope.radar(m: Model, r: Rect, u: Float) {
    val c = r.center; val q = min(r.width, r.height) / 2 - u; for (i in 1..3) drawCircle(CYAN.copy(.35f), q * i / 3, c, style = Stroke(u)); drawLine(CYAN.copy(.3f), Offset(c.x - q, c.y), Offset(c.x + q, c.y), u); drawLine(CYAN.copy(.3f), Offset(c.x, c.y - q), Offset(c.x, c.y + q), u)
    if (m.lid == Lid.SCANNING) { val a = m.time * 2.2f; drawLine(GREEN, c, Offset(c.x + q * kotlin.math.cos(a), c.y + q * kotlin.math.sin(a)), 2 * u) }
    val n = m.finding.rows[0].value.toInt(); m.finding.peaks.take(n).forEach { (a, d, _) -> val o = Offset(c.x + q * .9f * d * kotlin.math.cos(a * 6.28f), c.y + q * .9f * d * kotlin.math.sin(a * 6.28f)); drawCircle(AMBER.copy(.3f), 6 * u, o); drawCircle(AMBER, 3 * u, o) }
}
/** Matter from above, antimatter from below; they meet in the chamber in the middle. */
private fun DrawScope.core(m: Model, r: Rect, u: Float) {
    val t = if (m.calm) 0f else m.time; val bad = m.finding.fault; val c = r.center; val w = min(r.width * .3f, r.height * .3f); val room = w * .8f; val n = 6; val h = (r.height / 2 - room * .75f) / n
    for (i in 0 until n) for (s in listOf(-1, 1)) { val y = c.y + s * (room * .75f + (i + .5f) * h); val lit = (.5f + .5f * Finding.wave(t * 1.4f + i / n.toFloat())).coerceIn(.15f, 1f); val color = if (s < 0) CYAN else AMBER
        drawRoundRect(color.copy(.2f + .7f * lit), Offset(c.x - w / 2, y - h * .38f), Size(w, h * .76f), CornerRadius(h * .3f)) }
    val hot = if (bad) RED else CYAN; val q = .6f + .4f * Finding.wave(t * 1.4f); drawCircle(hot.copy(.25f * q), room, c); drawCircle(hot, room * .62f, c, style = Stroke(2 * u)); drawCircle(hot.copy(.45f + .4f * q), room * .34f, c)
    // The field that holds it, open where it fails.
    for (s in listOf(-1, 1)) { val x = c.x + s * w * 1.1f; for (i in 0 until 12) { val y = r.top + r.height * (i + .5f) / 12; if (!(bad && s > 0 && i in 5..7)) drawLine(VIOLET, Offset(x, y - r.height / 32), Offset(x, y + r.height / 32), 2 * u) else drawLine(RED.copy(.4f + .5f * q), Offset(x, y), Offset(x + 9 * u, y), 1.5f * u) } }
}
/** Conduits with what flows in them, and the place of a leak. */
private fun DrawScope.conduits(m: Model, r: Rect, u: Float) {
    val t = if (m.calm) 0f else m.time; val f = m.finding; val rows = 4; val leak = (f.peaks[0].first * rows).toInt().coerceIn(0, rows - 1); fun y(i: Int) = r.top + r.height * (i + .5f) / rows
    val bus = r.left + r.width * .12f; val end = r.right - r.width * .1f; drawLine(CYAN, Offset(bus, y(0)), Offset(bus, y(rows - 1)), 4 * u)
    for (i in 0 until rows) { val bad = f.fault && i == leak; val at = bus + (end - bus) * (.35f + .4f * f.peaks[i].second); drawLine(CYAN.copy(.35f), Offset(bus, y(i)), Offset(end, y(i)), 5 * u); val stop = if (bad) at else end
        for (k in 0..4) { val p = ((k + t * (1 + f.peaks[i].second)) / 5f) % 1f; drawCircle(AMBER, 2 * u, Offset(bus + (stop - bus) * p, y(i))) }
        drawCircle(if (bad) Color(0xFF50606A) else GREEN, 5 * u, Offset(end, y(i))); if (bad) { val q = .6f + .4f * Finding.wave(t * 2); drawCircle(RED.copy(.3f * q), 13 * u, Offset(at, y(i))); drawCircle(RED, 7 * u * q, Offset(at, y(i)), style = Stroke(2 * u)) } }
}
/** A plate in fields, the more stress the warmer; cracks run from the worst place. */
private fun DrawScope.hull(m: Model, r: Rect, u: Float) {
    val f = m.finding; val nx = 8; val ny = 6; val w = r.width / nx; val h = r.height / ny; val grown = if (m.lid == Lid.SCANNING) (m.time / 1.6f).coerceAtMost(1f) else 1f; val cx = .2f + .6f * f.peaks[0].first; val cy = .2f + .6f * f.peaks[1].first
    for (i in 0 until nx) for (j in 0 until ny) { if ((i + .5f) / nx > grown) continue; val dx = (i + .5f) / nx - cx; val dy = (j + .5f) / ny - cy; val v = kotlin.math.exp(-(dx * dx + dy * dy) * 9) * if (f.fault) 1f else .45f; val color = if (v > .7f) RED else if (v > .3f) AMBER else CYAN
        drawRect(color.copy(.18f + .55f * v), Offset(r.left + i * w + u * .7f, r.top + j * h + u * .7f), Size(w - 1.4f * u, h - 1.4f * u)) }
    if (f.fault && grown == 1f) { val o = Offset(r.left + r.width * cx, r.top + r.height * cy); for (k in 0 until f.rows[3].value.toInt()) { val p = Path(); p.moveTo(o.x, o.y); var a = k * 1.7f + f.peaks[2].first * 6; var x = o.x; var y = o.y; for (s in 1..4) { a += if (s % 2 == 0) .7f else -.6f; x = (x + kotlin.math.cos(a) * 11 * u).coerceIn(r.left, r.right); y = (y + kotlin.math.sin(a) * 11 * u).coerceIn(r.top, r.bottom); p.lineTo(x, y) }; drawPath(p, Color.White, style = Stroke(1.4f * u)) } }
    if (grown < 1f) { val x = r.left + r.width * grown; drawLine(GREEN, Offset(x, r.top), Offset(x, r.bottom), 2 * u) }
}
/** The two lobes of a warp field around a ship, layer in layer. */
private fun DrawScope.bubble(m: Model, r: Rect, u: Float) {
    grid(r, u); val t = if (m.calm) 0f else m.time; val c = r.center; val a = r.width * .25f; val b = r.height * .46f
    for (i in 0..4) { val k = ((i + (t * .5f) % 1f) / 5f).coerceIn(.06f, 1f); val color = listOf(VIOLET, CYAN, AMBER)[i % 3].copy(1.1f - k); for (s in listOf(-1, 1)) drawOval(color.copy(color.alpha.coerceIn(.15f, 1f)), Offset(c.x + s * a * .9f - a * k, c.y - b * k), Size(2 * a * k, 2 * b * k), style = Stroke(1.5f * u)) }
    drawLine(AMBER, Offset(c.x - a * 1.2f, c.y), Offset(c.x + a * 1.2f, c.y), 2.5f * u)
}
private fun DrawScope.bars(pen: Pen, rows: List<Row>, r: Rect, u: Float, on: Boolean, t: Float) = with(pen) {
    val h = min(r.height / rows.size, 44 * u); val s = min(16 * u, h * .5f)
    rows.forEachIndexed { i, row ->
        val y = r.top + h * (i + .5f); text(t(row.name), r.left, y, s, AMBER, room = r.width * .36f); val x = r.left + r.width * .39f; val w = r.width * .36f
        if (row.part >= 0) { val v = if (on) row.part * (t / 1.5f).coerceAtMost(1f) * (1 + .08f * Finding.wave(t * 2 + i)) else row.part; drawRect(CYAN.copy(.15f), Offset(x, y - s * .4f), Size(w, s * .8f)); drawRect(listOf(CYAN, AMBER, VIOLET, GREEN)[i % 4], Offset(x, y - s * .4f), Size(w * v.coerceIn(0f, 1f), s * .8f)); text(row.value, r.right, y, s, Color.White, Paint.Align.RIGHT, r.width * .23f) }
        else text(t(row.value), x, y, s, if (on) AMBER.copy(.7f) else Color.White, room = r.width * .6f)
    }
}
/** The five lights at the side: green first, amber above it. */
fun DrawScope.meter(m: Model, r: Rect, across: Boolean = false) {
    m.beats; val lit = if (m.lid == Lid.CLOSED) 0f else m.strength * 5
    for (i in 0..4) {
        val step = (if (across) r.width else r.height) / 5; val g = step * .2f; val color = if (i == 0) Color(0xFF7CE000) else Color(0xFFFFB400); val p = (lit - i).coerceIn(if (m.lid == Lid.CLOSED) 0f else .16f, 1f)
        val o = if (across) Offset(r.left + i * step + g / 2, r.top) else Offset(r.left, r.bottom - (i + 1) * step + g / 2); val s = if (across) Size(step - g, r.height) else Size(r.width, step - g)
        drawRoundRect(color.copy(alpha = .1f + .9f * p), o, s, CornerRadius(3f)); if (p > .5f) drawRoundRect(color.copy(.22f), Offset(o.x - 4, o.y - 4), Size(s.width + 8, s.height + 8), CornerRadius(6f))
    }
}
