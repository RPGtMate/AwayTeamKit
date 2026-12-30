package tricorder

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.abs
import kotlin.random.Random

/**
 * The devices, drawn after photographs of the props. The three TR have the same controls; the case, the prints, the lights and the screen differ. The older ones are in Classic.kt.
 * [w0], [w1]: how far the lid comes in at the hinge and at its end. [cut]: the size of the corners. [round]: the frame of the screen has round corners.
 */
enum class Mark(val title: String, val roman: String, val seen: String, val metal: Color, val print: Color, val key: Color, val cut: Float, val round: Boolean, val year: Int = 2365) {
    TR560("TR-560", "VI", "THE NEXT GENERATION, SEASONS 1-2", Color(0xFF85877F), Color(0xFF5A5046), Color(0xFFF7CB7C), 48f, true),
    TR580("TR-580", "VII", "THE NEXT GENERATION 3-7, DEEP SPACE NINE 1-3, VOYAGER 1, GENERATIONS", Color(0xFF84848A), Color(0xFF29292C), Color(0xFFEFE3B2), 44f, true),
    TR590("TR-590", "X", "DEEP SPACE NINE FROM 4, VOYAGER FROM 2, FIRST CONTACT, INSURRECTION", Color(0xFF666B6C), Color(0xFF64544F), Color(0xFFEBDACD), 26f, false),
    // The order is that of the saved choice; the lists show them by [year].
    ENT("ENT 2151", "", "ENTERPRISE", Color(0xFFC3C4C6), Color.Black, Color.White, 0f, false, 2151), SNW("SNW 2259", "", "STRANGE NEW WORLDS", Color(0xFF1B1C1F), Color.Black, Color.White, 0f, false, 2259), TOS("TOS 2266", "", "THE ORIGINAL SERIES", Color(0xFF1B1C1F), Color.Black, Color.White, 0f, false, 2266);

    val classic get() = roman.isEmpty()
    val full get() = if (this == ENT) "$title HAND SCANNER" else if (classic) "$title TRICORDER" else "$title TRICORDER $roman"
    /** The folder for sounds of this device alone; the TR share the common ones. */
    val folder get() = if (classic) "tricorder-" + name.lowercase() else ""
    fun next() = BY_YEAR[(BY_YEAR.indexOf(this) + 1) % BY_YEAR.size]
    companion object { val BY_YEAR by lazy { entries.sortedBy { it.year } } }

    /** The medical kind of the first two carries a second head with the hand scanner; the third keeps it in its back. */
    fun crown(medical: Boolean) = if (medical && this != TR590 && !classic) 150f else 0f
}

/** The units of the drawing: the case is 514 wide and stands in [W]. All heights count from the head; a [Mark.crown] pushes them down. */
const val W = 530f
const val HINGE = 575f
const val FOOT = 1010f
/** The lower edge of the head: the closed lid begins here. */
const val HEAD_END = 180f
val SCREEN = Rect(180f, 276f, 480f, 468f)

val GREEN = Color(0xFF8CF57A)
val LILAC = Color(0xFFA892C6)
val PEACH = Color(0xFFEDA288)
private val INK = Color(0xFF17140F)
private val LAMP = Color(0xFFC6FF1A)
private val GLOW = Color(0xFFFF3B47)
private val WARM = Color(0xFFFFB52E)

/** [print]: what stands on the prop. [help]: what it does here, shown after a press on ID. */
data class Key(val id: String, val x: Float, val y: Float, val w: Float, val h: Float, val print: String, val help: String)
fun keysOf(m: Model): List<Key> {
    val med = m.medical; val names = if (m.live) m.probes.map { it.short } else Scene.entries.filter { it.medical == med && it.key }.map { it.title }
    return listOf(Key("PWR", 58f, 212f, 62f, 44f, "PWR", "CLOSE"), Key("F1/F2", 166f, 212f, 46f, 44f, "F1 F2", if (med) "NEXT" else if (m.live) "SIM" else "LIVE"), Key("I", 392f, 212f, 40f, 44f, "I", "VIEW"), Key("E", 438f, 212f, 40f, 44f, "E", "RANGE")) +
        listOf("ALPHA", "BETA", "GAMMA", "DELTA").mapIndexed { i, n -> Key(n, 56f, 266f + i * 45, 104f, 43f, n, names.getOrElse(i) { "" }) } +
        listOf(Key("LIBRARY", 62f, 468f, 84f, 74f, "", "SCANS"), Key("GEO", 188f, 500f, 62f, 45f, "GEO", "GEOLOGY"), Key("MET", 258f, 500f, 62f, 45f, "MET", "AIR"), Key("BIO", 328f, 500f, 62f, 45f, "BIO", "LIFE")) +
        listOf(Key("ACPT", 58f, 642f, 74f, 100f, "ACPT POOL", "PADD"), Key("INTRSHP", 141f, 642f, 131f, 100f, "INTRSHP TRICRDR", "SEND SCAN"), Key("EMRG", 334f, 624f, 144f, 118f, "", "SEND ALL")) +
        listOf(Key("FWD", 58f, 800f, 110f, 38f, "FWD", "NEWER"), Key("RVS", 168f, 800f, 110f, 38f, "RVS", "OLDER"), Key("INPUT", 58f, 838f, 110f, 38f, "INPUT", "RECORD"), Key("ERASE", 168f, 838f, 110f, 38f, "ERASE", "ERASE")) +
        listOf(Key("LIBRARY I", 304f, 800f, 82f, 76f, "I", if (med) "OWNER" else "COMPARE"), Key("LIBRARY E", 396f, 800f, 82f, 76f, "E", if (med) "PATIENT" else "ANALYZE"), Key("ID", 76f, 914f, 96f, 52f, "", "KEYS"))
}

private val grain by lazy {
    val r = Random(7); val n = 256
    Bitmap.createBitmap(IntArray(n * n) { val v = r.nextInt(256); (r.nextInt(6, 26) shl 24) or (v shl 16) or (v shl 8) or v }, n, n, Bitmap.Config.ARGB_8888)
}
fun mix(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

/** Straight or slightly leaning sides from [x0] in at the top to [x1] in at the bottom, with corners of [a] above and [b] below. */
private fun plate(y0: Float, y1: Float, x0: Float, x1: Float, a: Float, b: Float, round: Boolean) = Path().apply {
    fun corner(cx: Float, cy: Float, x: Float, y: Float) { if (round) quadraticTo(cx, cy, x, y) else lineTo(x, y) }
    moveTo(x0, y0 + a); corner(x0, y0, x0 + a, y0); lineTo(W - x0 - a, y0); corner(W - x0, y0, W - x0, y0 + a); lineTo(W - x1, y1 - b); corner(W - x1, y1, W - x1 - b, y1); lineTo(x1 + b, y1); corner(x1, y1, x1, y1 - b); close()
}
fun DrawScope.metal(p: Path, c: Color, y0: Float, y1: Float, top: Float = .22f, low: Float = .2f) {
    drawPath(p, Brush.verticalGradient(listOf(mix(c, Color.White, top), c, mix(c, Color.Black, low)), y0, y1))
    drawPath(p, Brush.horizontalGradient(0f to Color.Black.copy(.3f), .05f to Color.White.copy(.14f), .12f to Color.Transparent, .9f to Color.Transparent, 1f to Color.Black.copy(.38f), startX = 0f, endX = W))
    clipPath(p) { drawRect(ShaderBrush(BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)), Offset(0f, y0), Size(W, y1 - y0), blendMode = BlendMode.Overlay) }
    drawPath(p, mix(c, Color.White, .35f).copy(.5f), style = Stroke(1.4f))
}
/** A printed foil on the case. */
private fun DrawScope.foil(k: Mark, r: Rect, radius: Float = 9f) { drawRoundRect(k.print, r.topLeft, r.size, CornerRadius(radius)); drawRoundRect(Color.White.copy(.13f), r.topLeft, r.size, CornerRadius(radius), style = Stroke(1.5f)) }
fun box(x: Float, y: Float, w: Float, h: Float) = Rect(Offset(x, y), Size(w, h))

/** What stands still above the hinge. [medical] adds the crown, drawn above zero. */
fun DrawScope.body(k: Mark, medical: Boolean, print: Pen) {
    val c = k.metal; val crown = k.crown(medical); val white = Color(0xFFEDE9E2)
    if (crown > 0) {
        metal(plate(-crown, 34f, 10f, 8f, 56f, 6f, true), c, -crown, 34f, .3f)
        drawRoundRect(Brush.verticalGradient(listOf(Color.Black, Color(0xFF26262A))), Offset(120f, -crown + 6), Size(290f, 20f), CornerRadius(10f)) // the mouth in which the hand scanner lies
        drawRoundRect(mix(c, Color.Black, .35f), Offset(178f, -crown + 44), Size(262f, 66f), CornerRadius(10f)); drawRoundRect(mix(c, Color.White, .25f), Offset(178f, -crown + 44), Size(262f, 66f), CornerRadius(10f), style = Stroke(1.6f))
        drawRoundRect(mix(c, Color.Black, .45f), Offset(84f, -crown + 56), Size(58f, 38f), CornerRadius(7f))
        drawLine(Color.Black.copy(.6f), Offset(10f, 0f), Offset(520f, 0f), 3f)
    }
    val y = if (crown > 0) 2f else 0f
    metal(plate(y, HINGE - 8, if (k == Mark.TR590) 26f else 10f, if (k == Mark.TR590) 14f else 10f, if (crown > 0) 8f else k.cut, 16f, true), c, y, HINGE - 8)
    val side = if (k == Mark.TR590) 24f else 12f
    // The head stands higher than the field below it: a slope with its shadow.
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.42f), Color.Black.copy(.12f)), 150f, 206f), Offset(side, 150f), Size(W - 2 * side, 56f)); drawLine(mix(c, Color.White, .5f).copy(.5f), Offset(side + 3, 152f), Offset(W - side - 3, 152f), 2f)
    // Prints of the end of the head, seen at a low angle.
    if (crown == 0f && k == Mark.TR580) foil(k, box(62f, 6f, 406f, 74f), 12f)
    if (k == Mark.TR590) foil(k, box(74f, 4f, 382f, 76f), 10f)
    foil(k, box(62f, 104f, 126f, 44f)); if (k == Mark.TR590) foil(k, box(342f, 104f, 126f, 44f))
    // One foil frames the screen on three sides.
    foil(k, box(48f, 204f, 436f, 60f)); foil(k, box(48f, 204f, 118f, 344f)); foil(k, box(48f, 480f, 436f, 68f))
    drawRect(k.print, Offset(51f, 230f), Size(112f, 300f))
    drawRoundRect(Color(0xFF08080A), Offset(SCREEN.left - 9, SCREEN.top - 7), Size(SCREEN.width + 18, SCREEN.height + 8), CornerRadius(if (k.round) 14f else 4f)); drawRoundRect(mix(c, Color.White, .3f).copy(.5f), Offset(SCREEN.left - 9, SCREEN.top - 7), Size(SCREEN.width + 18, SCREEN.height + 8), CornerRadius(if (k.round) 14f else 4f), style = Stroke(1.5f))
    with(print) {
        text("Σx", 143f, 225f, 17f, white, Paint.Align.CENTER); text("SYS", 143f, 246f, 13f, white, Paint.Align.CENTER, 40f)
        text("–DATA", 220f, 224f, 16f, white); text("SENSE–", 386f, 246f, 16f, white, Paint.Align.RIGHT)
        text("LIBRARY", 105f, 458f, 14f, white, Paint.Align.CENTER, 96f)
        text("DEVICE INPUT", 289f, 490f, 13f, white, Paint.Align.CENTER, 130f)
    }
    for ((x, s) in listOf(196f to 1, 382f to -1)) { drawLine(white, Offset(x, 490f), Offset(x + s * 24, 490f), 1.6f); drawLine(white, Offset(x, 490f), Offset(x, 497f), 1.6f) }
}
fun DrawScope.hinge(k: Mark) {
    drawRect(Color(0xFF141416), Offset(20f, HINGE - 12), Size(490f, 26f)); val c = mix(k.metal, Color.White, .1f)
    for (x in listOf(54f, 356f)) for (i in 0..3) drawRoundRect(Brush.verticalGradient(listOf(mix(c, Color.Black, .4f), mix(c, Color.White, .4f), mix(c, Color.Black, .5f)), HINGE - 14, HINGE + 16), Offset(x + i * 30, HINGE - 14), Size(28.5f, 30f), CornerRadius(5f))
}
private fun lid(k: Mark, y0: Float, y1: Float) = if (k == Mark.TR590) plate(y0, y1, 18f, 4f, 12f, 28f, true) else plate(y0, y1, 12f, 8f, 16f, 46f, true)
/** The inner side of the lid, open. */
fun DrawScope.lidInside(k: Mark, print: Pen) {
    val white = Color(0xFFEDE9E2); metal(lid(k, HINGE + 12, FOOT - 4), k.metal, HINGE + 12, FOOT)
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.25f)), 886f, 900f), Offset(12f, 886f), Size(506f, 14f))
    foil(k, box(48f, 608f, 436f, 142f)); foil(k, box(48f, 772f, 436f, 112f)); foil(k, box(70f, 910f, 108f, 60f)); foil(k, box(206f, 910f, 278f, 60f))
    with(print) {
        text("COM TRANSMISSION", 58f, 626f, 16f, white, room = 226f); "EMRG".forEachIndexed { i, ch -> text("$ch", 304f, 634f + i * 31, 27f, white, Paint.Align.CENTER) }
        text("IMAGE RECORD", 168f, 787f, 14f, white, Paint.Align.CENTER, 150f); text("LIBRARY B", 391f, 787f, 14f, white, Paint.Align.CENTER, 116f); text("ID", 168f, 948f, 21f, white, Paint.Align.RIGHT)
        text("${k.title} TRICORDER ${k.roman}", 218f, 930f, 19f, white, room = 254f); text("STARFLEET R&D–SAN FRANCISCO", 218f, 953f, 14f, white, room = 254f)
    }
    for ((a, b) in listOf(64f to 272f, 310f to 472f)) for ((x, s) in listOf(a to 1, b to -1)) { drawLine(white, Offset(x, 787f), Offset(x + s * 16, 787f), 1.6f); drawLine(white, Offset(x, 787f), Offset(x, 795f), 1.6f) }
}
/** Its plain outer side, closed over the screen. */
fun DrawScope.lidOutside(k: Mark) {
    // Shut, it lies level with the head, as wide as the case and over the hinge: nothing but a seam is left between them.
    val top = 158f; val end = HINGE + 18; val x0 = if (k == Mark.TR590) 21.5f else 9f; val x1 = if (k == Mark.TR590) 13f else 9f
    drawRect(Color.Black.copy(.65f), Offset(x0 + 2, top - 4), Size(W - 2 * x0 - 4, 12f))
    metal(plate(top, end, x0, x1, 7f, if (k == Mark.TR590) 26f else 40f, true), k.metal, top, end, .16f, .26f)
    if (k == Mark.TR590) for (i in 0..5) drawLine(Color.Black.copy(.35f), Offset(480f - i * 6, 174f + i * 5), Offset(496f, 174f + i * 5), 2f)
}

// --- lights
fun DrawScope.led(r: Rect, c: Color, power: Float, round: Boolean = false) {
    val q = power.coerceIn(0f, 1f); val dark = mix(Color.Black, c, .26f); val radius = CornerRadius(if (round) r.height / 2 else 2.5f)
    if (q > .3f) drawRoundRect(Brush.radialGradient(listOf(c.copy(.5f * q), Color.Transparent), r.center, r.maxDimension), Offset(r.center.x - r.maxDimension, r.center.y - r.maxDimension), Size(2 * r.maxDimension, 2 * r.maxDimension))
    drawRoundRect(mix(dark, c, q), r.topLeft, r.size, radius); if (q > .3f) drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(.75f * q), Color.Transparent), r.center, r.maxDimension * .6f), r.topLeft, r.size, radius)
}
/** All lights but those in the lid. */
fun DrawScope.lights(m: Model, k: Mark) {
    m.beats; val open = m.lid != Lid.CLOSED; val on = m.lid == Lid.SCANNING; val t = if (m.calm) 0f else m.time; val crown = k.crown(m.medical); val step = (t * 7).toInt()
    fun p(lit: Boolean, idle: Float = .75f) = if (!open) 0f else if (!on || m.calm) idle else if (lit) 1f else .1f
    if (k == Mark.TR590) {
        // Running lights of the head.
        for (i in 0..15) led(box(96f + i * 12.5f, 14f, 10f, 17f), LAMP, p(step % 16 == i || (step + 8) % 16 == i, .35f))
        for (i in 0..6) led(box(330f + i * 14f, 14f, 11f, 17f), WARM, p(step % 7 <= i, .5f)); for (i in 0..1) led(box(104f + i * 40, 52f, 13f, 13f), GLOW, p((step / 2 + i) % 2 == 0), true); for (i in 0..1) led(box(196f + i * 30, 50f, 13f, 17f), LAMP, p((step / 3 + i) % 2 == 0), true); led(box(396f, 48f, 30f, 20f), WARM, p(true))
        for (i in 0..1) led(box(356f, 109f + i * 19, 14f, 14f), GLOW, p((step / 2 + i) % 2 == 0), true); for (i in 0..3) led(box(388f + i * 17, 116f, 11f, 22f), WARM, p(m.strength * 4 > i, .4f))
    } else if (k == Mark.TR580 && crown == 0f) {
        for (i in 0..7) drawRoundRect(mix(Color(0xFF6E7C86), Color(0xFFBFF3FF), p(step % 2 == 0, .4f)), Offset(78f + i * 12, 14f), Size(10f, 28f), CornerRadius(3f))
        for (i in 0..1) { drawRoundRect(Color(0xFFE6E4DE), Offset(200f + i * 30, 13f), Size(18f, 30f), CornerRadius(9f)); led(box(202f + i * 30, 15f, 14f, 14f), LAMP, p((step / 3 + i) % 2 == 0), true) }
        for (i in 0..1) led(box(278f, 13f + i * 18, 12f, 12f), GLOW, p((step / 2 + i) % 2 == 0), true); drawRect(Color(0xFFE6E4DE), Offset(372f, 14f), Size(78f, 28f), style = Stroke(2.5f)); drawRect(Color(0xFFB02026), Offset(410f, 17f), Size(37f, 14f))
        // The light that runs to and fro.
        val at = abs((t * 1.1f) % 2 - 1) * 23; for (i in 0..23) led(box(82f + i * 15.4f, 54f, 13f, 9f), LAMP, if (!open) 0f else if (on && !m.calm) (1 - abs(i - at) / 3).coerceIn(.08f, 1f) else .3f)
    } else if (crown == 0f) for ((i, c) in listOf(LAMP, GLOW, LAMP, WARM).withIndex()) led(box(180f + i * 48, 0f, 22f, 9f), c, p((step / 2 + i) % 2 == 0, .5f)) // beads at the far edge
    if (crown > 0) {
        led(box(98f, -crown + 66, 30f, 17f), GLOW, p((step / 3) % 2 == 0)); val four = k == Mark.TR580; val n = if (four) 4 else 9; val w = if (four) 32f else 17f
        for (i in 0..1) led(box(196f, -crown + 56 + i * 24, 15f, 15f), if (four) GLOW else LAMP, p((step / 2 + i) % 2 == 0), true)
        for (i in 0 until n) led(box(232f + i * (w + 4), -crown + 60, w, 34f), if (four) WARM else Color(0xFF2EE06A), p(m.strength * n > i || step % n == i, .45f))
    }
    led(box(76f, 112f, 34f, 12f), GLOW, p((step / 2) % 2 == 0)); led(box(146f, 108f, 26f, 36f), LAMP, p((step / 2) % 2 == 1))
    if (!open) return
    val pick = m.chosen; for (i in 0..3) led(box(66f, 270f + i * 45, 82f, 19f), LAMP, if (on && !m.calm) (if (step % 4 == i) 1f else .12f) else if (pick == i) 1f else .12f)
    for ((i, c) in (if (k == Mark.TR590) listOf(LAMP, LAMP, LAMP) else listOf(LAMP, LAMP, GLOW)).withIndex()) led(box(422f, 492f + i * 18, 38f, 13f), c, when (i) { 0 -> .9f; 1 -> if (on) .4f + .6f * m.strength else if (m.lid == Lid.RESULT) .9f else .1f; else -> if (m.lid == Lid.RESULT && !m.live && m.finding.nothing) 1f else .12f })
}

// --- keys
fun DrawScope.keyFace(size: Size, c: Color, down: Boolean, lit: Boolean) {
    val y = if (down) 2f else 0f; val s = Size(size.width, size.height - 3); val f = if (lit) c else mix(c, Color.Black, .5f)
    drawRoundRect(Color.Black, Offset(0f, 3f), s, CornerRadius(6f)); drawRoundRect(Brush.verticalGradient(listOf(mix(f, Color.White, if (down) .05f else .28f), f, mix(f, Color.Black, .18f)), y, y + s.height), Offset(0f, y), s, CornerRadius(6f))
    if (down) drawRoundRect(Color.White.copy(.3f), Offset(0f, y), s, CornerRadius(6f))
}
/** A key of the device, from its own corner. */
fun DrawScope.printedKey(m: Model, k: Mark, key: Key, down: Boolean, print: Pen, pen: Pen) = with(print) {
    val help = m.labels; val s = Size(key.w, key.h); val c = Offset(key.w / 2, key.h / 2); val face = if (down) mix(k.key, Color.White, .6f) else k.key; val word = key.print.split(' ')
    fun plain(r: Float = 7f) = drawRoundRect(face, Offset.Zero, s, CornerRadius(r))
    fun say(color: Color = INK, y: Float = c.y) { val l = twoLines(t(key.help)); val size = minOf(if (key.w > 100) 21f else 17f, key.h * .4f); with(pen) { l.forEachIndexed { i, x -> text(x, c.x, y + (i - (l.size - 1) / 2f) * size * 1.08f, size, color, Paint.Align.CENTER, key.w - 6) } } }
    fun over() { text(word[0], c.x, c.y * .5f, 17f, INK, Paint.Align.CENTER, key.w - 10); drawLine(INK, Offset(10f, c.y), Offset(key.w - 10, c.y), 1.8f); text(word[1], c.x, c.y * 1.5f, 17f, INK, Paint.Align.CENTER, key.w - 10) }
    val on = m.lid == Lid.SCANNING; val blink = !on || m.calm || (m.time * 2).toInt() % 2 == 0
    when (key.id) {
        "ALPHA", "BETA", "GAMMA", "DELTA" -> { if (help) with(pen) { text(t(key.help), 48f, 34f, 16f, Color(0xFFFFE9B0), Paint.Align.CENTER, 98f) } else text(key.print, 48f, 34f, 14f, Color(0xFFEDE9E2), Paint.Align.CENTER, 90f); if (down) drawRoundRect(Color.White.copy(.35f), Offset(10f, 4f), Size(82f, 19f), CornerRadius(3f)) }
        "PWR" -> { plain(); if (help) say() else { text("PWR", c.x, 14f, 15f, INK, Paint.Align.CENTER, key.w - 8); led(box(c.x - 12, 25f, 24f, 11f), GLOW, .9f) } }
        "F1/F2" -> { plain(); if (help) say() else { text("F₁", c.x, 13f, 16f, INK, Paint.Align.CENTER); text("F₂", c.x, 32f, 16f, INK, Paint.Align.CENTER) } }
        "GEO", "MET", "BIO" -> { plain(); if (help) say() else { text(key.print, c.x, 13f, 15f, INK, Paint.Align.CENTER, key.w - 8); led(box(c.x - 12, 25f, 24f, 11f), WARM, if (m.field == key.id) 1f else .3f) } }
        "LIBRARY" -> { plain(); if (help) say() else { drawRect(if (k == Mark.TR590) Color(0xFF3C6FA8) else INK, Offset(30f, 14f), Size(24f, 48f)); text("A", 15f, 60f, 15f, INK, Paint.Align.CENTER); text("B", 69f, 15f, 15f, INK, Paint.Align.CENTER)
            for ((x, a, b) in listOf(Triple(15f, 48f, 12f), Triple(69f, 28f, 62f))) { val q = if (b > a) -1 else 1; drawLine(INK, Offset(x, a), Offset(x, b), 1.8f); drawLine(INK, Offset(x, b), Offset(x - 4, b + 8 * q), 1.8f); drawLine(INK, Offset(x, b), Offset(x + 4, b + 8 * q), 1.8f) } } }
        "ACPT", "INTRSHP" -> { plain(9f); if (help) say() else over() }
        "FWD", "RVS", "INPUT", "ERASE" -> { val left = key.x < 100; val top = key.y < 830; val r = CornerRadius(7f); drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(Offset.Zero, s), if (left && top) r else CornerRadius.Zero, if (!left && top) r else CornerRadius.Zero, if (!left && !top) r else CornerRadius.Zero, if (left && !top) r else CornerRadius.Zero)) }, face)
            if (top) drawLine(INK, Offset(if (left) 14f else 18f, key.h), Offset(if (left) 94f else 96f, key.h), 2f); if (!left) drawLine(INK, Offset(0f, if (top) 7f else 0f), Offset(0f, if (top) key.h else key.h - 8), 3.4f); if (help) say() else text(key.print, c.x, c.y, 16f, INK, Paint.Align.CENTER, key.w - 16) }
        "EMRG" -> { drawRoundRect(Color(0xFF060607), Offset.Zero, s, CornerRadius(4f)); for ((x, y) in listOf(0f to 0f, key.w to 0f, 0f to key.h, key.w to key.h)) drawLine(Color.White.copy(.14f), Offset(x, y), Offset(c.x + (if (x > 0) 34 else -34), c.y + (if (y > 0) 24 else -24)), 1.4f)
            val r = box(c.x - 34, c.y - 24, 68f, 48f); if (k == Mark.TR590) { drawRoundRect(Color(0xFF3A0A0C), r.topLeft, r.size, CornerRadius(4f)); led(box(c.x - 13, c.y - 15, 26f, 30f), GLOW, if (blink) 1f else .35f) } else drawRoundRect(if (down) Color(0xFFFF5A4D) else Color(0xFFC8141B), r.topLeft, r.size, CornerRadius(5f)); if (help) say(Color.White) }
        "ID" -> { val x = when { m.medical && k == Mark.TR590 -> Color(0xFF2F9BFF); k == Mark.TR580 -> WARM; else -> GLOW }; led(box(8f, 10f, 34f, 32f), x, if (blink) .95f else .3f); if (help) with(pen) { text(t("KEYS"), 92f, 12f, 13f, Color(0xFFFFE9B0), Paint.Align.RIGHT, 48f) } }
        else -> { plain(); if (help) say() else text(key.print, c.x, c.y, if (key.h > 50) 34f else 24f, INK, Paint.Align.CENTER) }
    }
}
/** The words of a label in one line or in two of about the same length. */
fun twoLines(s: String): List<String> { val w = s.split(' ').filter { it.isNotEmpty() }; if (w.size < 2) return listOf(s); val at = (1 until w.size).minBy { abs(w.take(it).joinToString(" ").length - w.drop(it).joinToString(" ").length) }; return listOf(w.take(at).joinToString(" "), w.drop(at).joinToString(" ")) }

/** What the screen of the device shows around the readings; the rest is for them. */
fun DrawScope.frame(k: Mark, r: Rect, print: Pen): Rect = when (k) {
    Mark.TR560 -> { drawRoundRect(Color(0xFF050B10), r.topLeft, r.size, CornerRadius(r.width * .03f)); r }
    Mark.TR580 -> { val u = r.width / 300; drawRect(Color(0xFF060814), r.topLeft, r.size); val y = Color(0xFFF2C230)
        drawPath(Path().apply { moveTo(r.left, r.top + 14 * u); quadraticTo(r.left, r.top, r.left + 14 * u, r.top); lineTo(r.right, r.top); lineTo(r.right, r.top + 5 * u); lineTo(r.left + 22 * u, r.top + 5 * u); quadraticTo(r.left + 13 * u, r.top + 5 * u, r.left + 13 * u, r.top + 14 * u); lineTo(r.left + 13 * u, r.bottom); lineTo(r.left, r.bottom); close() }, y)
        for (i in 1..4) drawRect(Color(0xFF060814), Offset(r.left, r.top + r.height * i / 5), Size(13 * u, 2 * u)); for ((i, c) in listOf(Color(0xFFE0436B), Color(0xFFB765C8), Color(0xFFEDA288), Color(0xFFF2C230), Color(0xFFE0436B), Color(0xFFB765C8)).withIndex()) drawRoundRect(c, Offset(r.right - 13 * u, r.top + (14 + i * 30) * u), Size(13 * u, 22 * u), CornerRadius(5 * u))
        Rect(r.left + 14 * u, r.top + 5 * u, r.right - 13 * u, r.bottom) }
    Mark.TR590 -> { val u = r.width / 300; drawRect(Color(0xFF07080A), r.topLeft, r.size); val y = Color(0xFFF4E51C); drawRect(y, Offset(r.left, r.top + 13 * u), Size(24 * u, r.height - 13 * u)); drawRect(y, Offset(r.left, r.top), Size(178 * u, 10 * u)); for (i in 0..1) drawRect(Color(0xFF07080A), Offset(r.left, r.top + (64 + i * 60) * u), Size(24 * u, 2 * u))
        with(print) { text("STARFLEET DATA R–9053", r.right - 2 * u, r.top + 5 * u, 10 * u, y, Paint.Align.RIGHT, 114 * u) }; Rect(r.left + 25 * u, r.top + 11 * u, r.right, r.bottom) }
    Mark.ENT -> { drawRect(Color(0xFF070B2C), r.topLeft, r.size); drawRect(Color(0xFF39F26A), r.topLeft, r.size, style = Stroke(r.width * .012f)); r }
    Mark.SNW -> { val u = r.width / 300; drawRoundRect(Color(0xFF07131A), r.topLeft, r.size, CornerRadius(10 * u)); for (i in 0..5) drawRect(Color(0xFFF0B25A).copy(if (i % 2 == 0) .9f else .4f), Offset(r.left + 4 * u, r.top + (22 + i * 27) * u), Size(4 * u, 18 * u)); Rect(r.left + 6 * u, r.top, r.right, r.bottom) }
    Mark.TOS -> { drawRoundRect(Color(0xFF10151B), r.topLeft, r.size, CornerRadius(r.width * .06f)); drawRoundRect(Brush.radialGradient(listOf(Color(0xFF274058), Color.Transparent), r.center, r.width * .6f), r.topLeft, r.size, CornerRadius(r.width * .06f)); val q = r.width * .012f; Rect(r.left + q, r.top + q, r.right - q, r.bottom - q) }
}

/** The scanner for the hand: polished metal with a cone, a groove and a ring with lights at the end. 60 x 210 units. */
fun DrawScope.handProbe() {
    val steel = Color(0xFFDCDDE0); val shine = listOf(Color(0xFF4A4B50), steel, Color.White, Color(0xFF9A9BA0), Color(0xFF38393D))
    fun ring(y: Float, h: Float, w: Float, a: Color = steel) = drawRoundRect(Brush.horizontalGradient(shine.map { if (it == steel) a else it }, 30 - w / 2, 30 + w / 2), Offset(30 - w / 2, y), Size(w, h), CornerRadius(4f))
    ring(6f, 34f, 54f); ring(40f, 48f, 50f); ring(88f, 5f, 44f, Color(0xFF3A3B40)); ring(93f, 62f, 50f)
    drawPath(Path().apply { moveTo(5f, 155f); lineTo(55f, 155f); lineTo(43f, 196f); quadraticTo(30f, 206f, 17f, 196f); close() }, Brush.horizontalGradient(shine, 5f, 55f))
}
/** Its lights, apart from the metal: they change with every frame. */
fun DrawScope.probeLights(on: Boolean, t: Float, blue: Boolean) {
    val c = if (blue) Color(0xFF3FA9FF) else GLOW; val q = if (!on) .25f else .55f + .45f * Finding.wave(t * 2.4f)
    if (on) drawCircle(Brush.radialGradient(listOf(c.copy(.6f * q), Color.Transparent), Offset(30f, 6f), 58f), 58f, Offset(30f, 6f))
    for (i in 0..3) led(box(9f + i * 11.5f, 14f, 8f, 13f), c, if (on && (t * 8).toInt() % 4 == i) 1f else .2f); drawOval(mix(Color(0xFF2A0C0E), c, q), Offset(17f, 0f), Size(26f, 11f))
}
