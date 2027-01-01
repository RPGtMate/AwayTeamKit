package tricorder

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import java.io.File

/** Colours of one era: orange, lilac, blue, sand, red, light blue, yellow. [skin]: what its keys are made of; [back]: the picture on its monitor. */
class Palette(vararg c: Long, val skin: Skin = Skin.LCARS, val back: Int = Color.BLACK) { private val all = c.map { it.toInt() }; val o = all[0]; val l = all[1]; val b = all[2]; val p = all[3]; val r = all[4]; val s = all[5]; val y = all[6]; val pills = listOf(o, l, b, p, s, y); val dim = 0xFF443355.toInt() }
val PALETTES = PANELS.mapValues { Palette(*it.value) } + mapOf(
    // Before the panels: the colours of the consoles in AwayTeamKit.
    Era.ENT to Palette(0xFF7EC3F2, 0xFFF3D36B, 0xFFBFD3E6, 0xFFE6EEF5, 0xFFF08A72, 0xFFBFD3E6, 0xFFD9ECFF, skin = Skin.NX, back = 0xFF0A1030.toInt()),
    Era.SNW to Palette(0xFFF4A94A, 0xFF5CD3E4, 0xFFD9DEE1, 0xFFF3E9DA, 0xFFE2574A, 0xFF5CD3E4, 0xFFFFC777, skin = Skin.SNW, back = 0xFF05080B.toInt()),
    Era.TOS to Palette(0xFFFFC43A, 0xFF5FCF74, 0xFF5AAEFF, 0xFFEFE9DC, 0xFFFF7A3C, 0xFF9CCBFF, 0xFFFFE08A, skin = Skin.TOS, back = 0xFF0B1016.toInt()))

/** The fonts lie among the resources; before Android 8 those cannot be read as a font, so they are copied once. */
object Faces { private val made = HashMap<Int, Typeface>()
    @Synchronized private fun face(c: Context, id: Int): Typeface = made.getOrPut(id) { runCatching { val f = File(c.cacheDir, "font$id-${BuildConfig.VERSION_CODE}"); if (!f.exists()) { val t = File(f.path + ".new"); c.resources.openRawResource(id).use { a -> t.outputStream().use { a.copyTo(it) } }; t.renameTo(f) }; Typeface.createFromFile(f) }.getOrDefault(Typeface.DEFAULT_BOLD) }
    fun of(c: Context, s: CharSequence, bold: Boolean): Typeface = when { s.any { it in '\u0400'..'\u052F' } -> face(c, if (bold) R.font.cyrillic_bold else R.font.cyrillic); s.any { it > '\u02FF' && it.isLetter() } -> if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT; else -> face(c, if (bold) R.font.antonio_bold else R.font.antonio) } }

/** The size that the user has chosen, and that of the view; every measure goes through it. */
var zoom = 1f
val Context.unit get() = resources.displayMetrics.density * zoom
fun Context.dp(x: Number) = Math.round(x.toFloat() * unit)
/** In the consoles a key has the form that its time gave it, whatever [left] and [right] ask for. */
fun Context.shape(c: Int, left: Float, right: Float): Drawable { val now = skin; val d = unit; fun one(k: Int): Drawable = if (now != Skin.LCARS) Cap(k, now, d) else GradientDrawable().apply { setColor(k); cornerRadii = floatArrayOf(left, left, right, right, right, right, left, left) }
    return StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), one(Color.WHITE)); addState(intArrayOf(android.R.attr.state_focused), one(Color.WHITE)); addState(intArrayOf(), one(c)) } }

/** A text in the letters of a PADD. [size] in dp, because the panel has a fixed size; the setting of the device for large letters still counts, up to a limit. */
@SuppressLint("ViewConstructor", "AppCompatCustomView") open class Say(c: Context, s: CharSequence, size: Float, color: Int, private val bold: Boolean = false, lines: Int = 1, private val upper: Boolean = true) : TextView(c) {
    init { includeFontPadding = false; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, c.dp(size) * c.resources.configuration.fontScale.coerceIn(1f, 1.25f)); maxLines = lines; ellipsize = TextUtils.TruncateAt.END; isAllCaps = upper; gravity = Gravity.START or Gravity.CENTER_VERTICAL; put(s) }
    private val full = textSize; /** How much smaller the letters may get, so that the text is not cut off. */ var least = 1f
    override fun onMeasure(w: Int, h: Int) { if (least < 1f && MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) { val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight; val s = if (upper) text.toString().uppercase() else text.toString(); paint.textSize = full; fun need() = if (maxLines > 1) s.split(' ').maxOf { paint.measureText(it) } else paint.measureText(s)
        var to = full * (room / (need() + 1)).coerceIn(least, 1f); paint.textSize = to; while (need() > room - 2 && to > full * least) { to *= .97f; paint.textSize = to } // letters do not shrink evenly
        setTextSize(TypedValue.COMPLEX_UNIT_PX, to + .01f); setTextSize(TypedValue.COMPLEX_UNIT_PX, to) }; super.onMeasure(w, h) }
    fun put(s: CharSequence) { if (s.toString() != text.toString() || typeface == null) { typeface = Faces.of(context, s, bold); text = s } } }
/** A key: a coloured piece with black letters at its lower right, or a pill. */
@SuppressLint("ViewConstructor") class Key(c: Context, s: CharSequence, size: Float, color: Int, pill: Boolean = false, left: Boolean = pill, right: Boolean = pill, press: (() -> Unit)? = null) : Say(c, s, size, Color.BLACK, true) {
    init { least = .5f; background = c.shape(color, if (left) 999f else 0f, if (right) 999f else 0f); gravity = if (skin != Skin.LCARS) Gravity.CENTER else Gravity.END or if (pill || left || right) Gravity.CENTER_VERTICAL else Gravity.BOTTOM
        setPadding(c.dp(if (left) 14 else 6), c.dp(4), c.dp(if (right) 18 else 7), c.dp(4)); if (press != null) { isFocusable = true; setOnClickListener { press() } } else importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } }
/** The corner of a frame: a bar that runs into the column of keys. [up]: the bar is at the top. */
@SuppressLint("ViewConstructor") class Elbow(c: Context, private val side: Int, private val bar: Int, color: Int, private val up: Boolean) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    override fun onDraw(g: Canvas) { val h = height.toFloat(); if (!up) g.scale(1f, -1f, 0f, h / 2); g.drawPath(elbow(width.toFloat(), h, side.toFloat(), bar.toFloat()), paint) } }
/** The bar is above, the column at the left. */
fun elbow(w: Float, h: Float, s: Float, b: Float): Path { val big = minOf(s * .47f, h * .62f); val small = minOf(big * .5f, h - b); val p = Path()
        p.moveTo(w, 0f); p.lineTo(big, 0f); p.arcTo(RectF(0f, 0f, 2 * big, 2 * big), 270f, -90f); p.lineTo(0f, h); p.lineTo(s, h); p.lineTo(s, b + small); p.arcTo(RectF(s, b, s + 2 * small, b + 2 * small), 180f, 90f); p.lineTo(w, b); p.close(); return p }

/** Puts views at fixed places. */
class Board(c: Context) : FrameLayout(c) { fun <T : View> at(v: T, x: Int, y: Int, w: Int, h: Int): T { addView(v, LayoutParams(w, h).apply { leftMargin = x; topMargin = y; gravity = Gravity.TOP or Gravity.LEFT }); return v }
    /** The pieces of a frame bar up to [end]. */
    fun bar(x: Int, y: Int, end: Int, h: Int, vararg parts: Pair<Int, Int>) { var a = x; val gap = context.dp(4); for ((w, c) in parts) { val k = if (w == 0) end - a else minOf(w, end - a); if (k <= 0) return; at(View(context).apply { setBackgroundColor(c) }, a, y, k, h); a += k + gap } } }
fun ViewGroup.lay(w: Int, h: Int, weight: Float = 0f, left: Int = 0, top: Int = 0) = android.widget.LinearLayout.LayoutParams(w, h, weight).apply { leftMargin = left; topMargin = top }
