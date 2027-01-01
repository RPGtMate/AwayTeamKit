package tricorder

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.RectF
import android.os.Build.VERSION.SDK_INT
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Four pictures a second are enough for lamps, digits and a sweep; an old tablet has little work with that. */
private const val BEAT = 250L

/** The panel of the era that the launcher shows as a live wallpaper; it changes together with it, meant for the lock screen. It rests when nobody sees it, and stands still while the device saves power. */
class PaddWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Moving()
    private inner class Moving : Engine(), SharedPreferences.OnSharedPreferenceChangeListener { private val set = Settings(this@PaddWallpaper); private val main = Handler(Looper.getMainLooper()); private var scene: Scene? = null; private var seen = false; private var w = 0; private var h = 0
        private val step = object : Runnable { override fun run() { paint(); main.removeCallbacks(this); if (seen && !rests()) main.postDelayed(this, BEAT) } }
        private val saving = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (seen) step.run() } }
        private fun rests() = (getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode || android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        override fun onCreate(s: SurfaceHolder) { super.onCreate(s); setTouchEventsEnabled(false); getSharedPreferences("padd", 0).registerOnSharedPreferenceChangeListener(this); registerReceiver(saving, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)) }
        override fun onSurfaceChanged(s: SurfaceHolder, f: Int, nw: Int, nh: Int) { super.onSurfaceChanged(s, f, nw, nh); w = nw; h = nh; scene = null; step.run() }
        override fun onVisibilityChanged(v: Boolean) { seen = v; main.removeCallbacks(step); if (v) step.run() }
        override fun onSurfaceDestroyed(s: SurfaceHolder) { seen = false; main.removeCallbacks(step); scene = null; super.onSurfaceDestroyed(s) }
        override fun onDestroy() { main.removeCallbacks(step); getSharedPreferences("padd", 0).unregisterOnSharedPreferenceChangeListener(this); runCatching { unregisterReceiver(saving) }; super.onDestroy() }
        override fun onSharedPreferenceChanged(p: SharedPreferences, k: String?) { if (k == "era.now") { scene = null; if (seen) step.run(); if (SDK_INT >= 27) notifyColorsChanged() } }
        override fun onComputeColors(): WallpaperColors? = if (SDK_INT < 27) null else PALETTES.getValue(set.shown).let { WallpaperColors(Color.valueOf(if (it.skin == Skin.LCARS) it.o else it.skin.hull), Color.valueOf(it.l), Color.valueOf(it.b)) }
        private fun paint() { if (w <= 0 || h <= 0) return; val s = surfaceHolder; val g = runCatching { if (SDK_INT >= 26) s.lockHardwareCanvas() else s.lockCanvas() }.getOrNull() ?: return
            try { (scene ?: Scene(this@PaddWallpaper, w, h, set.shown).also { scene = it }).draw(g, SystemClock.elapsedRealtime() / BEAT) } finally { runCatching { s.unlockCanvasAndPost(g) } } } }
}

enum class Lock(val title: String) { OFF("OFF"), STILL("STILL PICTURE"), MOVING("MOVING"), PAGE("PADD PAGE") }

/** The picture of the era on the lock screen. Since Android 7 that screen has a wallpaper of its own; before, both have the same. */
object Wall {
    private fun moves(c: Context) = runCatching { val m = WallpaperManager.getInstance(c); m.wallpaperInfo?.packageName == c.packageName || SDK_INT >= 34 && m.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.packageName == c.packageName }.getOrDefault(false)
    private fun notes(c: Context) = c.getSharedPreferences("wall", 0)
    /** Some points of a picture, to know it again before Android 7, which gives no numbers. */
    private fun points(b: Bitmap) = (1..15).joinToString(",") { y -> (1..15).fold(0) { n, x -> n * 31 + b.getPixel(b.width * x / 16, b.height * y / 16) }.toString(16) }
    /** The still picture that is there now is the one from here, and no other that the user has taken since. */
    private fun own(c: Context): Boolean = runCatching { val m = WallpaperManager.getInstance(c); val mine = notes(c).getString("mark", null) ?: return@runCatching true
        mine == if (SDK_INT >= 24) m.getWallpaperId(WallpaperManager.FLAG_LOCK).toString() else if (m.wallpaperInfo != null) "" else { m.forgetLoadedWallpaper(); points((m.drawable as android.graphics.drawable.BitmapDrawable).bitmap) } }.getOrDefault(false)
    /** What is really on: the user may have turned back on Android's page, or has taken another wallpaper since. Before Android 7 that takes long to find out, and is only looked up when the picture would change. */
    fun now(c: Context, chosen: Lock) = if (chosen == Lock.PAGE && SDK_INT < 24) chosen else if (moves(c)) Lock.MOVING else if (chosen == Lock.STILL && (SDK_INT < 24 || own(c))) Lock.STILL else Lock.OFF
    /** After the era has changed. False: there is another wallpaper now, which stays. */
    @Synchronized fun follow(c: Context, era: Era): Boolean { if (!own(c)) return false; still(c, era); return true }
    @Synchronized fun still(c: Context, era: Era) { val m = WallpaperManager.getInstance(c); if (SDK_INT >= 24 && !m.isSetWallpaperAllowed) error("not allowed")
        val s = Point(); @Suppress("DEPRECATION") (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealSize(s); val tablet = c.resources.configuration.smallestScreenWidthDp >= 600; val w = if (tablet) s.x else minOf(s.x, s.y); val h = if (tablet) s.y else maxOf(s.x, s.y)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Scene(c, w, h, era).draw(Canvas(b), 57); if (SDK_INT >= 24) { if (m.setBitmap(b, null, true, WallpaperManager.FLAG_LOCK) == 0) error("refused") } else m.setBitmap(b); notes(c).edit().putString("mark", if (SDK_INT >= 24) m.getWallpaperId(WallpaperManager.FLAG_LOCK).toString() else points(b)).commit(); b.recycle()
        if (SDK_INT < 24) for (i in 1..20) { if (own(c)) break; Thread.sleep(200) } } // Android writes it down a little later
    /** Takes away only what this app has put there. */
    @Synchronized fun away(c: Context, still: Boolean) { val m = WallpaperManager.getInstance(c); val ours = m.wallpaperInfo?.packageName == c.packageName
        if (still && own(c) && (SDK_INT >= 24 || !ours)) { if (SDK_INT >= 24) m.clear(WallpaperManager.FLAG_LOCK) else m.clear() }; if (moves(c)) { if (SDK_INT >= 34 && m.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.packageName == c.packageName) m.clear(WallpaperManager.FLAG_LOCK); if (ours) { if (SDK_INT >= 24) m.clear(WallpaperManager.FLAG_SYSTEM) else m.clear() } } }
}

/** What stands still is painted once; over it come the moving parts. */
/** [page]: with room for the time and a key, see [clock] and [foot]. */
class Scene(private val c: Context, private val w: Int, private val h: Int, private val era: Era, private val page: Boolean = false) {
    private val p = PALETTES.getValue(era); private val u = minOf(w, h) / 400f; private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private val lcars = p.skin == Skin.LCARS; private val tall = h > w
    private val seg = mutableListOf<Pair<RectF, Int>>(); private val glass: RectF; private val rows: RectF; private val lamps = mutableListOf<RectF>(); private val keys = mutableListOf<Pair<RectF, Int>>()
    private val still: Bitmap; val clock: RectF; val foot: RectF
    init { if (lcars) { val side = if (tall) w * .17f else w * .1f; val e = 6 * u; val x = e + side + 14 * u
            glass = RectF(x, h * .36f, w - 12 * u, if (tall) h * .62f else h - 90 * u); rows = if (tall) RectF(x, h * .65f, w - 12 * u, minOf(h * .9f, h - 90 * u)) else RectF(w * .62f, h * .38f, w - 12 * u, h - 90 * u); if (!tall) glass.right = w * .58f }
        else { glass = RectF(20 * u, h * .2f, w - 20 * u, h * (if (tall) .7f else .74f)); rows = RectF(glass.left + 16 * u, glass.bottom - glass.height() * .2f, glass.right - 16 * u, glass.bottom - 10 * u) }
        clock = if (lcars) RectF(glass.left, h * .03f, w - 12 * u, h * .31f - 26 * u) else RectF(24 * u, h * .075f, w - 24 * u, h * .175f); if (lcars && !tall) clock.left = w * .4f
        foot = if (lcars) RectF(glass.left, h - 56 * u, w - 12 * u, h - 12 * u) else RectF(8 * u, h * .925f, w - 8 * u, h - 8 * u)
        still = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val g = Canvas(still); g.drawColor(Color.BLACK); if (lcars) frame(g) else console(g) }

    private fun frame(g: Canvas) { val side = if (tall) w * .17f else w * .1f; val e = 6 * u; val gap = 4 * u; val bar = 16 * u; val end = w.toFloat(); val mid = h * .31f; val eh = 64 * u; val el = e + side + w * .2f
        fun piece(x: Float, y: Float, x2: Float, y2: Float, col: Int, label: String = "") { paint.color = col; g.drawRect(x, y, x2, y2, paint); if (label.isNotEmpty()) { text(label, 13 * u); paint.color = Color.BLACK; g.drawText(label, x2 - 5 * u - paint.measureText(label), y2 - 6 * u, paint) } }
        fun bars(x0: Float, y: Float, vararg s: Pair<Float, Int>) { var x = x0; for ((k, col) in s) { val to = if (k == 0f) end else minOf(end, x + k * w); piece(x, y, to, y + bar, col); x = to + gap } }
        val top = (mid - eh - gap) / 2; piece(e, 0f, e + side, top - gap, p.b, "02-262"); piece(e, top, e + side, mid - eh - gap, p.s, "47-3021")
        corner(g, e, mid - eh, el - e, eh, side, bar, p.l, false); bars(el + gap, mid - bar, .24f to p.l, .08f to p.o, 0f to p.r)
        val y2 = mid + 6 * u; corner(g, e, y2, el - e, eh, side, bar, p.o, true); bars(el + gap, y2, .15f to p.p, 0f to p.o)
        val from = y2 + eh + gap; val low = h - 64 * u - eh; val cs = listOf(p.b, p.p, p.l, p.y, p.s); val n = if (tall) 5 else 3; val k = (low - from) / n; for (i in 0 until n) { val r = RectF(e, from + i * k, e + side, from + (i + 1) * k - gap); seg += r to cs[i]; piece(r.left, r.top, r.right, r.bottom, cs[i], "%02d-%d".format(3 + i, 1701 + i * 373)) }
        corner(g, e, low, el - e, eh, side, bar, p.r, false); bars(el + gap, low + eh - bar, .3f to p.o, .1f to p.l, 0f to p.b) }
    private fun corner(g: Canvas, x: Float, y: Float, cw: Float, ch: Float, side: Float, bar: Float, col: Int, up: Boolean) { g.save(); g.translate(x, y); paint.color = col; if (!up) g.scale(1f, -1f, 0f, ch / 2); g.drawPath(elbow(cw, ch, side, bar), paint); g.restore() }

    private fun console(g: Canvas) { fun put(d: Painted, r: RectF) { d.setBounds(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()); d.draw(g) }; val e = 8 * u
        put(Plate(p.skin, u), RectF(0f, 0f, w.toFloat(), h.toFloat())); val upper = RectF(e, h * .07f, w - e, h * .18f); put(Plate(p.skin, u, 2), upper); if (!page) lamps += RectF(upper.left + 14 * u, upper.top + 10 * u, upper.right - 14 * u, upper.bottom - 12 * u)
        put(Bezel(p.skin, u), RectF(glass.left - 9 * u, glass.top - 9 * u, glass.right + 9 * u, glass.bottom + 9 * u)); paint.color = p.back; val r = round(); g.drawRoundRect(glass, r, r, paint)
        val low = RectF(e, glass.bottom + 18 * u, w - e, h * if (page) .91f else .93f); put(Plate(p.skin, u, 1), low); val n = if (tall) 4 else 8; val lines = if (tall) 2 else 1; val kw = (low.width() - 20 * u) / n; val kh = (low.height() * .62f - 16 * u) / lines; val cs = listOf(p.r, p.b, p.o, p.l, p.y)
        for (i in 0 until n * lines) keys += RectF(low.left + 10 * u + i % n * kw, low.top + 10 * u + i / n * kh, low.left + 10 * u + i % n * kw + kw - 6 * u, low.top + 10 * u + i / n * kh + kh - 6 * u).also { put(Cap(cs[i * 3 % 5], p.skin, u, false), it) } to cs[i * 3 % 5]
        lamps += RectF(low.left + 14 * u, low.top + 10 * u + lines * kh + 6 * u, low.right - 14 * u, low.bottom - 8 * u) }
    private fun round() = (if (p.skin == Skin.TOS) 16 else if (p.skin == Skin.SNW) 10 else 2) * u
    private fun text(s: String, size: Float) { paint.textSize = size; paint.typeface = Faces.of(c, s, true) }
    private fun veil(col: Int, a: Float) = (col and 0xFFFFFF) or ((a * 255).toInt() shl 24)
    /** The same place and time always give the same digits. */
    private fun chance(a: Int, b: Int, n: Int) = ((a * 73856093) xor (b * 19349663) xor 0x5bd1e995).let { (it xor (it ushr 13)) * 1274126177 }.let { (it xor (it ushr 16)) and 0x7fffffff } % n

    fun draw(g: Canvas, beat: Long) { g.drawBitmap(still, 0f, 0f, null); val slow = (beat / 4).toInt()
        if (lcars) { val i = chance(slow / 3, 1, seg.size); if (slow % 3 != 0) { val (r, col) = seg[i]; paint.color = veil(Color.BLACK, .45f); g.drawRect(r.left, r.top, r.right, r.bottom, paint); paint.color = mix(col, Color.WHITE, .35f); g.drawRect(r.left, r.top, r.left + 7 * u, r.bottom, paint) } }
        else { for (r in lamps) { g.save(); g.translate(r.left, r.top); g.lamps(p.skin, u * 1.4f, r.width(), r.height(), slow, paint); g.restore() }
            for (k in 0..1) { val (r, col) = keys[chance(slow / 2, k, keys.size)]; Cap(col, p.skin, u, true).apply { setBounds(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()); draw(g) } } }
        g.save(); g.clipRect(glass); if (p.skin == Skin.TOS) waves(g, beat) else scan(g, beat); g.restore(); if (p.skin != Skin.TOS) cascade(g, beat) }

    /** Rings, a cross and a sweep that leaves contacts behind. */
    private fun scan(g: Canvas, beat: Long) { val area = RectF(glass); if (!lcars) area.bottom = rows.top; val x = area.centerX(); val y = area.centerY(); val r = minOf(area.width(), area.height()) * .44f; paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * u; paint.color = veil(p.b, .55f); for (i in 1..4) g.drawCircle(x, y, r * i / 4, paint); paint.color = veil(p.l, .5f); g.drawLine(area.left + 4 * u, y, area.right - 4 * u, y, paint); g.drawLine(x, y - r * 1.08f, x, y + r * 1.08f, paint)
        for (i in 0 until 36) { val a = i * PI / 18; val k = if (i % 3 == 0) .94f else .97f; g.drawLine(x + (r * k * cos(a)).toFloat(), y + (r * k * sin(a)).toFloat(), x + (r * cos(a)).toFloat(), y + (r * sin(a)).toFloat(), paint) }
        val turn = beat % 64; paint.style = Paint.Style.FILL; for (i in 0 until 8) { paint.color = veil(p.o, .30f - i * .035f); g.drawArc(RectF(x - r, y - r, x + r, y + r), (turn - i) * 5.625f - 5.625f, 5.8f, true, paint) }
        val round = (beat / 64).toInt(); for (i in 0 until 7) { val at = chance(i, 7, 64); val old = ((turn - at + 64) % 64).toInt(); val lap = if (at > turn) round - 1 else round; val d = r * (.2f + chance(i, lap / 2, 75) / 100f); val a = at * PI / 32; val s = 1f - old / 64f; paint.color = veil(if (i % 3 == 0) p.r else p.y, .15f + .85f * s); g.drawCircle(x + (d * cos(a)).toFloat(), y + (d * sin(a)).toFloat(), (2.5f + 2 * s) * u, paint) } }

    /** Columns of digits; a bright line runs down through them. */
    private fun cascade(g: Canvas, beat: Long) { val size = (if (lcars) 13 else 11) * u; val line = size * 1.5f; val n = (rows.height() / line).toInt(); if (n < 1) return; text("0", size); val each = paint.measureText("000000") + 12 * u; val cols = (rows.width() / each).toInt(); val lit = (beat / 2 % (n + 4)).toInt(); val time = (beat / 2 / (n + 4)).toInt()
        for (y in 0 until n) { paint.color = if (y == lit) Color.WHITE else if (y == lit - 1) p.y else veil(if (y % 4 == 3) p.o else p.s, .75f); for (x in 0 until cols) { val now = if (y <= lit) time else time - 1; val s = when (chance(x, y * 31 + now, 5)) { 0 -> "%03d".format(chance(x + 9, y + now, 1000)); 1 -> "%02d-%d".format(chance(x, y + now, 100), chance(y, x + now, 1000)); else -> "%d".format(chance(x + 3, y * 7 + now, 90000) + 1000) }; g.drawText(s, rows.left + (x + 1) * each - 12 * u - paint.measureText(s), rows.top + (y + 1) * line - size * .3f, paint) } } }

    /** The sine waves of the stations before the panels. */
    private fun waves(g: Canvas, beat: Long) { paint.style = Paint.Style.STROKE; paint.strokeWidth = u; paint.color = veil(p.b, .25f); val step = glass.width() / 10; for (i in 1..9) g.drawLine(glass.left + i * step, glass.top, glass.left + i * step, glass.bottom, paint); var y = glass.top + step / 2; while (y < glass.bottom) { g.drawLine(glass.left, y, glass.right, y, paint); y += step }
        val cs = listOf(p.o, p.l, p.b); for (k in 0..2) { val mid = glass.top + glass.height() * (k + 1) / 4; val high = glass.height() * .1f; val path = Path(); for (i in 0..120) { val t = i / 120f; val v = sin(t * PI * (4 + 2 * k) + beat * (.12 + .05 * k)) * (.6 + .4 * sin(t * PI * 2 + beat * .05 * (k + 1))); val px = glass.left + t * glass.width(); val py = mid + (v * high).toFloat(); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
            paint.strokeWidth = 5 * u; paint.color = veil(cs[k], .25f); g.drawPath(path, paint); paint.strokeWidth = 2 * u; paint.color = cs[k]; g.drawPath(path, paint) }; paint.style = Paint.Style.FILL }
}
