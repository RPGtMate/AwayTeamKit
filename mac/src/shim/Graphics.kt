@file:Suppress("PackageDirectoryMismatch", "unused", "UNUSED_PARAMETER")
package android.graphics

import androidx.compose.ui.graphics.asComposeImageBitmap
import org.jetbrains.skia.*

/** A family, or one of our own files. */
class Typeface(val skia: org.jetbrains.skia.Typeface) {
    companion object {
        const val NORMAL = 0; const val BOLD = 1; private val files = HashMap<String, Typeface>()
        fun ofFile(id: String) = files.getOrPut(id) { Typeface(FontMgr.default.makeFromData(Data.makeFromBytes(Typeface::class.java.getResourceAsStream("/font/$id.ttf")!!.readBytes()))!!) }
        fun create(family: String, style: Int): Typeface { val narrow = family.endsWith("condensed"); val st = FontStyle(FontWeight(if (style == BOLD) 700 else 400), if (narrow) FontWidth.CONDENSED else FontWidth.NORMAL, FontSlant.UPRIGHT)
            return Typeface((if (narrow) listOf("Avenir Next Condensed", "Helvetica Neue") else listOf("Helvetica Neue", "Helvetica")).firstNotNullOfOrNull { FontMgr.default.matchFamilyStyle(it, st) } ?: FontMgr.default.matchFamilyStyle(null, st)!!) }
        fun create(t: Typeface, weight: Int, italic: Boolean): Typeface = if (t.skia.variationAxes.isNullOrEmpty()) FontMgr.default.matchFamilyStyle(t.skia.familyName, FontStyle(FontWeight(weight), FontWidth.NORMAL, FontSlant.UPRIGHT))?.let(::Typeface) ?: t else Typeface(t.skia.makeClone(FontVariation("wght", weight.toFloat())))
    }
}
/** The text part of Android's Paint. */
class Paint(flags: Int) {
    enum class Align { LEFT, CENTER, RIGHT }
    class FontMetrics { @JvmField var ascent = 0f }
    var typeface: Typeface? = null; var letterSpacing = 0f; var textScaleX = 1f; var textSize = 12f; var color = 0; var textAlign = Align.LEFT
    private fun font(t: org.jetbrains.skia.Typeface?) = Font(t, textSize).apply { scaleX = textScaleX; isSubpixel = true; edging = FontEdging.ANTI_ALIAS }
    private class Run(val font: Font, val glyphs: ShortArray, val at: FloatArray)
    /** Letters that the face lacks come from a font of the system. */
    private fun lay(s: String): Pair<List<Run>, Float> {
        val main = typeface?.skia; var x = 0f; val out = mutableListOf<Run>(); var i = 0; val gap = letterSpacing * textSize * textScaleX
        fun face(cp: Int) = if (main != null && main.getUTF32Glyph(cp).toInt() != 0) main else FontMgr.default.matchFamilyStyleCharacter(null, FontStyle.NORMAL, emptyArray(), cp) ?: main
        val cps = s.codePoints().toArray()
        while (i < cps.size) { val f = face(cps[i]); var j = i + 1; while (j < cps.size && face(cps[j]) == f) j++
            val font = font(f); val g = ShortArray(j - i) { f?.getUTF32Glyph(cps[i + it]) ?: 0 }; val w = font.getWidths(g); val at = FloatArray(g.size) { k -> x.also { x += w[k] + gap } }; out += Run(font, g, at); i = j }
        return out to x
    }
    fun measureText(s: String) = lay(s).second
    fun getFontMetrics(m: FontMetrics) { m.ascent = font(typeface?.skia).metrics.ascent }
    internal fun draw(c: org.jetbrains.skia.Canvas, s: String, x: Float, y: Float) { val (runs, w) = lay(s); val left = when (textAlign) { Align.LEFT -> x; Align.CENTER -> x - w / 2; Align.RIGHT -> x - w }
        org.jetbrains.skia.Paint().use { p -> p.color = color; p.isAntiAlias = true; for (r in runs) TextBlobBuilder().use { b -> b.appendRunPosH(r.font, r.glyphs, r.at, 0f); b.build()?.use { c.drawTextBlob(it, left, y, p) } } } }
    companion object { const val ANTI_ALIAS_FLAG = 1 }
}
class Bitmap(internal val skia: org.jetbrains.skia.Bitmap) {
    enum class Config { ARGB_8888 }
    companion object { fun createBitmap(px: IntArray, w: Int, h: Int, c: Config) = Bitmap(org.jetbrains.skia.Bitmap().apply { val i = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL); allocPixels(i); val b = java.nio.ByteBuffer.allocate(px.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN); px.forEach { b.putInt(it) }; installPixels(i, b.array(), w * 4) }) }
}
object Shader { enum class TileMode { REPEAT } }
fun BitmapShader(b: Bitmap, x: Shader.TileMode, y: Shader.TileMode) = androidx.compose.ui.graphics.ImageShader(b.skia.asComposeImageBitmap(), androidx.compose.ui.graphics.TileMode.Repeated, androidx.compose.ui.graphics.TileMode.Repeated)
