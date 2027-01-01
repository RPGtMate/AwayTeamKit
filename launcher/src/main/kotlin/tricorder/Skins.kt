package tricorder

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What keys and panels are made of, as in AwayTeamKit: the flat colours of LCARS, or the consoles before it. NX: grey metal and lit keys. SNW: black glass and light. TOS: gloss black, jewels, rockers. */
enum class Skin(val hull: Int) { LCARS(Color.BLACK), NX(0xFF4A4E54.toInt()), SNW(0xFF14161A.toInt()), TOS(0xFF0D0D10.toInt()) }
/** The material of the era that is on; set by [HomeActivity.dress] before anything is drawn. */
var skin = Skin.LCARS

fun mix(a: Int, b: Int, k: Float) = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())
private fun veil(c: Int, a: Float) = (c and 0xFFFFFF) or ((a * 255).toInt() shl 24)

/** Something painted that needs no state of its own. */
abstract class Painted : Drawable() { protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun setAlpha(a: Int) = Unit; override fun setColorFilter(f: ColorFilter?) = Unit; @Deprecated("") override fun getOpacity() = PixelFormat.TRANSLUCENT
    protected fun Canvas.face(w: Float, h: Float, at: Float, r: Float, vararg c: Int) { paint.style = Paint.Style.FILL; paint.color = Color.BLACK /* a gradient takes the alpha of the last colour */; paint.shader = LinearGradient(0f, at, 0f, h - at, if (c.size == 1) intArrayOf(c[0], c[0]) else c, null, Shader.TileMode.CLAMP); drawRoundRect(RectF(at, at, w - at, h - at), r, r, paint); paint.shader = null }
    protected fun Canvas.rim(w: Float, h: Float, at: Float, r: Float, c: Int, thick: Float) { paint.style = Paint.Style.STROKE; paint.strokeWidth = thick; paint.color = c; drawRoundRect(RectF(at, at, w - at, h - at), r, r, paint); paint.style = Paint.Style.FILL } }

/** The face of a key. */
class Cap(private val c: Int, private val skin: Skin, private val d: Float, private val lit: Boolean = true) : Painted() {
    override fun draw(g: Canvas) { g.save(); g.translate(bounds.left.toFloat(), bounds.top.toFloat()); val w = bounds.width().toFloat(); val h = bounds.height().toFloat(); val f = if (lit) c else mix(c, Color.BLACK, .55f)
        when (skin) {
            Skin.TOS -> { g.face(w, h, 0f, 5 * d, 0xFF3A3B40.toInt(), Color.BLACK); g.face(w, h, 2 * d, 4 * d, mix(f, Color.WHITE, .45f), f, mix(f, Color.BLACK, .25f)) // cast resin: a ridge catches the light
                paint.color = veil(Color.WHITE, if (lit) .3f else .12f); g.drawPath(Path().apply { moveTo(2 * d, 2 * d); lineTo(w - 2 * d, 2 * d); lineTo(w - 6 * d, h * .32f); lineTo(6 * d, h * .32f); close() }, paint) }
            Skin.NX -> { g.face(w, h, 0f, 3 * d, 0xFF17191C.toInt(), 0xFF7B8087.toInt()); paint.color = Color.BLACK; paint.shader = RadialGradient(w / 2, h / 2, maxOf(w * .55f, 1f), mix(f, Color.WHITE, if (lit) .4f else .05f), f, Shader.TileMode.CLAMP); g.drawRoundRect(RectF(2 * d, 2 * d, w - 2 * d, h - 2 * d), 2 * d, 2 * d, paint); paint.shader = null; g.rim(w, h, 2 * d, 2 * d, veil(Color.BLACK, .35f), d) }
            Skin.SNW -> { g.face(w, h, 0f, 6 * d, 0xFFDDE3E6.toInt(), 0xFF5B6166.toInt()); g.face(w, h, 1.5f * d, 5 * d, mix(f, Color.WHITE, .25f), mix(f, Color.BLACK, .12f)); paint.color = veil(Color.WHITE, if (lit) .75f else .2f); if (w > 20 * d) g.drawRoundRect(RectF(8 * d, 3.5f * d, w - 8 * d, 5 * d), d, d, paint) }
            Skin.LCARS -> { paint.color = f; g.drawRect(0f, 0f, w, h, paint) } }
        g.restore() } }
/** The metal around the keys. [line]: the coloured edge that the bridge of that time had; 1 above, 2 below. */
class Plate(private val skin: Skin, private val d: Float, private val line: Int = 0) : Painted() {
    override fun draw(g: Canvas) { g.save(); g.translate(bounds.left.toFloat(), bounds.top.toFloat()); val w = bounds.width().toFloat(); val h = bounds.height().toFloat(); val c = skin.hull
        if (skin == Skin.TOS) g.face(w, h, 0f, 4 * d, 0xFF2B2C31.toInt(), c, 0xFF050506.toInt()) else g.face(w, h, 0f, 4 * d, mix(c, Color.WHITE, .18f), c, mix(c, Color.BLACK, .25f))
        if (skin == Skin.NX) for (x in listOf(5 * d, w - 5 * d)) for (y in listOf(5 * d, h - 5 * d)) { paint.color = 0xFF16181B.toInt(); g.drawCircle(x, y, 2.4f * d, paint); paint.color = 0xFFA9AEB4.toInt(); g.drawCircle(x, y, 1.5f * d, paint) }
        if (skin == Skin.TOS && line > 0) { paint.color = 0xFFD5452B.toInt(); if (line == 2) g.drawRect(0f, h - 4 * d, w, h, paint) else g.drawRect(0f, 0f, w, 3 * d, paint) }
        if (skin == Skin.SNW && line == 2) { paint.color = Color.WHITE; g.drawRect(0f, h - 3 * d, w, h - d, paint); paint.color = 0xFFB3202A.toInt(); g.drawRect(0f, 0f, w, 5 * d, paint) }
        g.restore() } }
/** The frame of the monitor; the picture lies inside of it. */
class Bezel(private val skin: Skin, private val d: Float) : Painted() {
    override fun draw(g: Canvas) { g.save(); g.translate(bounds.left.toFloat(), bounds.top.toFloat()); val w = bounds.width().toFloat(); val h = bounds.height().toFloat(); val r = (if (skin == Skin.TOS) 22 else if (skin == Skin.SNW) 14 else 5) * d
        when (skin) { Skin.TOS -> g.face(w, h, 0f, r, 0xFFB4C0D2.toInt(), 0xFF6D7A90.toInt()); Skin.SNW -> g.face(w, h, 0f, r, 0xFFD6DCDF.toInt(), 0xFF4F565B.toInt()); else -> g.face(w, h, 0f, r, 0xFF24262A.toInt(), 0xFF101113.toInt()) }; g.rim(w, h, d / 2, r, veil(Color.WHITE, .25f), d)
        if (skin == Skin.NX) { paint.color = 0xFF5B6067.toInt(); for (i in 0 until 9) { val y = h * (i + .7f) / 9.4f; g.drawRoundRect(RectF(w - 5.5f * d, y, w - 1.5f * d, y + 11 * d), d, d, paint) } }
        g.restore() } }

/** Small lamps that go on and off, as at the stations of the bridge. They rest when the panel is not seen or the device has its animations switched off. */
@SuppressLint("ViewConstructor") class Lamps(c: Context, private val skin: Skin) : View(c) { private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private var tick = 3; private val d = c.unit
    private val next = object : Runnable { override fun run() { tick++; invalidate(); postDelayed(this, 900) } }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); removeCallbacks(next); if (v == VISIBLE && android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0) postDelayed(next, 900) }
    override fun onDetachedFromWindow() { removeCallbacks(next); super.onDetachedFromWindow() }
    override fun onDraw(g: Canvas) = g.lamps(skin, d, width.toFloat(), height.toFloat(), tick, paint) }
private val LAMPS = mapOf(Skin.TOS to listOf(0xFFFFD23A, 0xFFFF4B3E, 0xFF59D66F, 0xFF4DA6FF, 0xFFFFF3D0), Skin.NX to listOf(0xFF63B4FF, 0xFFFFB84D, 0xFFB8E986, 0xFFEAF4FF), Skin.SNW to listOf(0xFFFF4B3A, 0xFFF4B860, 0xFF5CE0EE), Skin.LCARS to listOf(0xFFFF4B3A, 0xFFF4B860, 0xFF5CE0EE)).mapValues { (_, l) -> l.map { it.toInt() } }
fun Canvas.lamps(skin: Skin, d: Float, width: Float, height: Float, tick: Int, paint: Paint) { val g = this; val colors = LAMPS.getValue(skin); val w = 13 * d; val h = 7 * d; val r = if (skin == Skin.SNW) h else d
        for (y in 0 until (height / h).toInt().coerceAtLeast(1)) for (x in 0 until (width / w).toInt()) { val seed = x * 7 + y * 13; if (seed % 5 == 4) continue; val on = (seed * 31 + (tick + seed) / (2 + seed % 4) * 17) % 5 < 2; val c = colors[(x * 3 + y * 5) % colors.size]
            paint.color = if (on) c else veil(c, .16f); g.drawRoundRect(RectF(x * w, y * h, x * w + w * .74f, y * h + h * .6f), r, r, paint) } }

/** A knob: turned by the finger, a tap goes one step on. */
@SuppressLint("ViewConstructor") class Knob(c: Context, name: String, private val p: Palette, private val skin: Skin, private val steps: Int, private var at: Int, private val turn: (Int) -> Unit) : View(c) { private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private val d = c.unit; private var x0 = 0f; private var y0 = 0f; private var moved = false; private var sum = 0
    init { contentDescription = name; isFocusable = true; setOnClickListener { turn(1) } }
    @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent): Boolean { when (e.actionMasked) {
        MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; moved = false; sum = 0; parent?.requestDisallowInterceptTouchEvent(true) }
        MotionEvent.ACTION_MOVE -> { val pull = e.x - x0 - (e.y - y0); if (abs(pull) > 22 * d) { moved = true; x0 = e.x; y0 = e.y; val k = if (pull > 0) 1 else -1; sum += k; at = (at + k).mod(steps); performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); invalidate() } }
        // Only now, because the panel is built anew after it and the knob is gone.
        MotionEvent.ACTION_UP -> if (!moved) performClick() else if (sum != 0) turn(sum); MotionEvent.ACTION_CANCEL -> { at = (at - sum).mod(steps); sum = 0; invalidate() } }; return true }
    override fun onDraw(g: Canvas) { val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) * .36f; fun a(i: Int) = -2.4f + 4.8f * i / (steps - 1).coerceAtLeast(1)
        for (i in 0 until steps) { paint.color = if (i == at) p.y else veil(p.s, .45f); g.drawCircle(cx + sin(a(i)) * r * 1.28f, cy - cos(a(i)) * r * 1.28f, if (i == at) r * .13f else r * .075f, paint) }
        val body = when (skin) { Skin.TOS -> 0xFF2A2B2F; Skin.NX -> 0xFF8B9097; else -> 0xFFC9CED1 }.toInt(); paint.color = veil(Color.BLACK, .6f); g.drawCircle(cx, cy + r * .12f, r * 1.08f, paint)
        paint.color = Color.BLACK; paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, intArrayOf(mix(body, Color.WHITE, .55f), body, mix(body, Color.BLACK, .5f)), null, Shader.TileMode.CLAMP); g.drawCircle(cx, cy, r, paint); paint.shader = null; paint.strokeWidth = r * .06f; paint.color = veil(Color.BLACK, .35f)
        for (i in 0..23) { val b = i * PI.toFloat() / 12; g.drawLine(cx + sin(b) * r * .86f, cy - cos(b) * r * .86f, cx + sin(b) * r, cy - cos(b) * r, paint) }
        paint.color = Color.BLACK; paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, mix(body, Color.BLACK, .15f), mix(body, Color.WHITE, .3f), Shader.TileMode.CLAMP); g.drawCircle(cx, cy, r * .74f, paint); paint.shader = null
        paint.color = p.y; paint.strokeWidth = r * .15f; paint.strokeCap = Paint.Cap.ROUND; val t = a(at); g.drawLine(cx + sin(t) * r * .2f, cy - cos(t) * r * .2f, cx + sin(t) * r * .8f, cy - cos(t) * r * .8f, paint); if (isFocused) { paint.style = Paint.Style.STROKE; paint.color = Color.WHITE; g.drawCircle(cx, cy, r * 1.1f, paint); paint.style = Paint.Style.FILL } } }
