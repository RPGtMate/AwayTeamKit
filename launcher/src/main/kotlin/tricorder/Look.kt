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

/** Colours of one era of LCARS: orange, lilac, blue, sand, red, light blue, yellow. */
class Palette(vararg c: Long) { private val all = c.map { it.toInt() }; val o = all[0]; val l = all[1]; val b = all[2]; val p = all[3]; val r = all[4]; val s = all[5]; val y = all[6]; val pills = listOf(o, l, b, p, s, y); val dim = 0xFF443355.toInt() }
val PALETTES = mapOf(
    Era.TNG to Palette(0xFFFF9900, 0xFFCC99CC, 0xFF9999FF, 0xFFFFCC99, 0xFFCC6666, 0xFF99CCFF, 0xFFFFCC66),
    Era.DS9 to Palette(0xFFD9A441, 0xFF7FA69B, 0xFF8FB8C9, 0xFFE9DDBB, 0xFFC46A3C, 0xFF8FB8C9, 0xFFE8BD63),
    Era.VOY to Palette(0xFFF1B65A, 0xFFB9A3E3, 0xFF7E9DF0, 0xFFDCE4FF, 0xFFD0706A, 0xFF6FC3D8, 0xFFAEC3FF),
    Era.FILM to Palette(0xFF5C93C4, 0xFF9DBAD1, 0xFF6F95BD, 0xFFD5E6F2, 0xFFC4574F, 0xFFB7C8D6, 0xFF9CD0F5))

/** The fonts lie among the resources; before Android 8 those cannot be read as a font, so they are copied once. */
object Faces { private val made = HashMap<Int, Typeface>()
    private fun face(c: Context, id: Int): Typeface = made.getOrPut(id) { runCatching { val f = File(c.cacheDir, "font$id-${BuildConfig.VERSION_CODE}"); if (!f.exists()) { val t = File(f.path + ".new"); c.resources.openRawResource(id).use { a -> t.outputStream().use { a.copyTo(it) } }; t.renameTo(f) }; Typeface.createFromFile(f) }.getOrDefault(Typeface.DEFAULT_BOLD) }
    fun of(c: Context, s: CharSequence, bold: Boolean): Typeface = when { s.any { it in '\u0400'..'\u052F' } -> face(c, if (bold) R.font.cyrillic_bold else R.font.cyrillic); s.any { it > '\u02FF' && it.isLetter() } -> if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT; else -> face(c, if (bold) R.font.antonio_bold else R.font.antonio) } }

fun Context.dp(x: Number) = Math.round(x.toFloat() * resources.displayMetrics.density)
fun shape(c: Int, left: Float, right: Float): Drawable { fun one(k: Int) = GradientDrawable().apply { setColor(k); cornerRadii = floatArrayOf(left, left, right, right, right, right, left, left) }
    return StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), one(Color.WHITE)); addState(intArrayOf(android.R.attr.state_focused), one(Color.WHITE)); addState(intArrayOf(), one(c)) } }

/** A text in the letters of a PADD. [size] in dp, because the panel has a fixed size; the setting of the device for large letters still counts, up to a limit. */
@SuppressLint("ViewConstructor", "AppCompatCustomView") open class Say(c: Context, s: CharSequence, size: Float, color: Int, private val bold: Boolean = false, lines: Int = 1, upper: Boolean = true) : TextView(c) {
    init { includeFontPadding = false; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, c.dp(size) * c.resources.configuration.fontScale.coerceIn(1f, 1.25f)); maxLines = lines; ellipsize = TextUtils.TruncateAt.END; isAllCaps = upper; gravity = Gravity.START or Gravity.CENTER_VERTICAL; put(s) }
    fun put(s: CharSequence) { if (s.toString() != text.toString() || typeface == null) { typeface = Faces.of(context, s, bold); text = s } } }
/** A key: a coloured piece with black letters at its lower right, or a pill. */
@SuppressLint("ViewConstructor") class Key(c: Context, s: CharSequence, size: Float, color: Int, pill: Boolean = false, left: Boolean = pill, right: Boolean = pill, press: (() -> Unit)? = null) : Say(c, s, size, Color.BLACK, true) {
    init { background = shape(color, if (left) 999f else 0f, if (right) 999f else 0f); gravity = Gravity.END or if (pill || left || right) Gravity.CENTER_VERTICAL else Gravity.BOTTOM
        setPadding(c.dp(if (left) 14 else 6), c.dp(4), c.dp(if (right) 18 else 7), c.dp(4)); if (press != null) { isFocusable = true; setOnClickListener { press() } } else importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } }
/** The corner of a frame: a bar that runs into the column of keys. [up]: the bar is at the top. */
@SuppressLint("ViewConstructor") class Elbow(c: Context, private val side: Int, private val bar: Int, color: Int, private val up: Boolean) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    override fun onDraw(g: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val big = minOf(side * .47f, h * .62f); val small = minOf(big * .5f, h - bar); val s = side.toFloat(); val b = bar.toFloat(); val p = Path()
        p.moveTo(w, 0f); p.lineTo(big, 0f); p.arcTo(RectF(0f, 0f, 2 * big, 2 * big), 270f, -90f); p.lineTo(0f, h); p.lineTo(s, h); p.lineTo(s, b + small); p.arcTo(RectF(s, b, s + 2 * small, b + 2 * small), 180f, 90f); p.lineTo(w, b); p.close()
        if (!up) g.scale(1f, -1f, 0f, h / 2); g.drawPath(p, paint) } }

/** Puts views at fixed places. */
class Board(c: Context) : FrameLayout(c) { fun <T : View> at(v: T, x: Int, y: Int, w: Int, h: Int): T { addView(v, LayoutParams(w, h).apply { leftMargin = x; topMargin = y; gravity = Gravity.TOP or Gravity.LEFT }); return v }
    /** The pieces of a frame bar up to [end]. */
    fun bar(x: Int, y: Int, end: Int, h: Int, vararg parts: Pair<Int, Int>) { var a = x; val gap = context.dp(4); for ((w, c) in parts) { val k = if (w == 0) end - a else minOf(w, end - a); if (k <= 0) return; at(View(context).apply { setBackgroundColor(c) }, a, y, k, h); a += k + gap } } }
fun ViewGroup.lay(w: Int, h: Int, weight: Float = 0f, left: Int = 0, top: Int = 0) = android.widget.LinearLayout.LayoutParams(w, h, weight).apply { leftMargin = left; topMargin = top }
