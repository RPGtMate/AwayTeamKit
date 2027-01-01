package tricorder

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DAY = 86400000L
/** Steps of the knob that darkens the monitor. */
const val LIGHTS = 5
/** The whole panel: the frame, the column of keys, and the page inside. */
@SuppressLint("ViewConstructor") class Deck(private val a: HomeActivity) : FrameLayout(a) {
    private val d = a::dp; private var w = 0; private var h = 0; var wide = false; private set; private var turn = 0; private var turned = emptyList<String>(); private var chosen: String? = null; private var side = 0; private var roof = 0; private var signs: List<Say> = emptyList()
    private var time: Say? = null; private var date: Say? = null; private var facts: List<Say> = emptyList(); private var names: List<Say> = emptyList(); private var inside: FrameLayout? = null; private var count: Say? = null
    private var list: Rows? = null; private var home: LinearLayout? = null; private var query = ""; private val p get() = a.look
    init { layoutDirection = LAYOUT_DIRECTION_LTR; setBackgroundColor(Color.BLACK) }
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(c, l, t, r, b); val nw = r - l - paddingLeft - paddingRight; val nh = b - t - paddingTop - paddingBottom - roof
        // The keyboard, also that of a question above the panel, only makes the page smaller; the frame is not built again for it. A new window size comes with a change of the configuration.
        if (nw > 0 && (nw != w || nh > h || nh < h - d(8) && nh > h - d(100))) post { build() } }

    private fun key(b: Board, s: String, c: Int, y: Int, k: Int, on: Boolean = false, press: () -> Unit) = b.at(Key(a, s, if (wide) 18f else 15f, if (on) Color.WHITE else c, press = press), d(if (wide) 10 else 6), y, side, k).also { it.isSelected = on }
    /** One of the keys that the user has arranged; held, it can be changed. */
    private fun side(b: Board, k: String, c: Int, y: Int, high: Int) = key(b, a.keyName(k), c, y, high, a.keyOn(k)) { a.beep("key"); a.keyPress(k) }.also { it.setOnLongClickListener { a.beep("open"); a.keyMenu(k); true } }
    /** The view: by the screen, or as the user wants it. For the view of a tablet on a small screen everything gets smaller, down to what can still be read. */
    private fun measure() { val f = a.set.frame; zoom = a.set.size / 100f; if (f == Frame.TABLET) { val k = minOf(w / (600f * a.unit), h / (400f * a.unit)); if (k < 1) zoom = maxOf(zoom * k, .55f) }; wide = f != Frame.PHONE && w >= d(if (f == Frame.TABLET) 500 else 600) - 1 && h >= d(if (f == Frame.TABLET) 330 else 400) - 1
        val lines = (h / d(58)).coerceAtLeast(1); a.layout.room = if (wide) if (lines >= 11) 12 else if (w >= d(900)) 9 else 8 else if (lines >= 13) 8 else 6 }
    /** What stands at the left: the keys of the user, or in a subsection its parts, with HOME always first. */
    private fun keys(): List<String> = when { a.page == Page.SETUP -> listOf("page:HOME", "page:SYSTEMS") + Section.entries.map { "part:${it.name}" }; a.folder != null -> listOf("page:HOME", "page:FOLDERS") + a.layout.folders.map { "folder:${it.id}" }; else -> a.side }
    /** Puts as many of [keys] as fit between [from] and [room] below it, and PREV and NEXT under them when there are more. Returns where it ends. */
    private fun column(b: Board, keys: List<String>, from: Int, room: Int, x: Int, wide1: Int, c: Int, one: (Int, String, Int, Int) -> Unit): Int { if (keys.isEmpty()) return from; val g = d(4); val fit = maxOf(3, room / (d(if (wide) 39 else 42) + g)); val n = pageOf(keys, fit, 0).second
        // Another key was chosen: turn to where it is.
        val on = keys.firstOrNull(a::keyOn); if (on != chosen || keys != turned) { if (keys != turned) turn = 0; chosen = on; turned = keys; if (on != null && on !in pageOf(keys, fit, turn).first) turn = (0 until n).first { on in pageOf(keys, fit, it).first } }; turn = turn.coerceIn(0, n - 1)
        val some = pageOf(keys, fit, turn).first; val each = (if (n > 1) room / fit else minOf(room / some.size, d(150))) - g; some.forEachIndexed { i, k -> one(keys.indexOf(k), k, from + i * (each + g), each) }; if (n == 1) return from + some.size * (each + g)
        val y = from + (fit - 1) * (each + g); val half = (wide1 - g) / 2; for (i in 0..1) { val can = if (i == 0) turn > 0 else turn < n - 1; b.at(Key(a, if (i == 0) "◀" else "▶", 16f, if (can) c else p.dim) { if (can) { a.beep("key"); turn += if (i == 0) -1 else 1; build() } else a.beep("denied") }.apply { contentDescription = t(if (i == 0) "PREV" else "NEXT PAGE"); gravity = Gravity.CENTER; setPadding(0, 0, 0, 0) }, x + i * (half + g), y, half, each) }
        return from + fit * (each + g) }
    /** The camera in the screen, if it is at the upper edge. */
    private fun hole(): android.graphics.Rect? = if (android.os.Build.VERSION.SDK_INT < 28) null else rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top <= 0 && it.width() < width * .8f }
    /** The upper row in the look of the era, at both sides of the camera: time or stardate, network, battery. */
    private fun roof(hole: android.graphics.Rect?) { val b = Board(a); addView(b, LayoutParams(-1, roof).apply { gravity = Gravity.TOP }); val s = p.skin; val g = d(4); val e = d(12); val high = minOf(roof - d(4), d(26)); val y = (roof - high) / 2; if (s != Skin.LCARS) b.at(View(a).apply { background = Plate(s, a.unit) }, d(6), d(1), w - d(12), roof - d(2))
        val l = (hole?.left ?: (w / 2)) - paddingLeft - g; val r = (hole?.right ?: (w / 2)) - paddingLeft + g; val both = when { l - e < d(90) -> r to w - e; w - e - r < d(90) -> e to l; else -> null } // the camera may sit in a corner
        fun sign(i: Int, x: Int, wide: Int, c: Int = listOf(p.l, p.b, p.o)[i]) = b.at(Key(a, "", 14f, if (s == Skin.LCARS) c else Color.BLACK, s == Skin.LCARS, press = { a.beep("key"); if (a.page == Page.HOME) a.top(i) else a.show(Page.SYSTEMS) }).apply { gravity = Gravity.CENTER; setPadding(d(8), 0, d(8), 0); if (s != Skin.LCARS) { background = null; setTextColor(c) } }, x, y, wide, high)
        // On a phone an empty third field leaves its room to the others; on a tablet the parts are equal at home.
        val home = a.page == Page.HOME; val two = home && !wide && above()[2] == null; val from = both?.first ?: e; val to = both?.second ?: (w - e)
        signs = if (both != null || home && hole == null) { val n = if (two) 2 else 3; val k = (to - from - (n - 1) * g) / n; List(n) { sign(it, from + it * (k + g), k) } } else { val k = w - e - r; val k1 = if (two) k + g else if (home && wide) k / 2 else (k * .58f).toInt(); listOf(sign(0, e, l - e), sign(1, r, k1 - g)) + if (two) emptyList() else listOf(sign(2, r + k1, k - k1)) } }
    fun above() = upper(a.set.tops)
    fun build() { w = width - paddingLeft - paddingRight; val hole = hole(); roof = if (a.set.roof) maxOf(hole?.bottom ?: 0, a.resources.displayMetrics.density.times(28).toInt()) - paddingTop else 0; h = height - paddingTop - paddingBottom - roof; if (w <= 0 || h <= 0) return; removeAllViews(); measure(); signs = emptyList(); if (roof > 0) roof(hole); val short = !wide && h < d(400)
        time = null; date = null; facts = emptyList(); names = emptyList(); count = null; list = null; home = null; val b = Board(a); addView(b, LayoutParams(-1, -1).apply { topMargin = roof }); val keys = keys()
        if (p.skin != Skin.LCARS) return console(b, keys, short)
        side = if (wide) (w * .117f).toInt().coerceIn(d(96), d(170)) else d(if (short) 96 else 82); val cs = listOf(p.o, p.b, p.p, p.l, p.s, p.y)
        val e = d(if (wide) 10 else 6); val g = d(4); val right = w - e; val x = e + side + d(if (wide) 20 else 12)
        val top: Int; val bottom: Int
        if (wide && a.page == Page.HOME) { // the panel of the pictures: two corners back to back, the clock above them
            val bar = d(17); val half = (h * .3f).toInt().coerceIn(d(150), d(236)); val k = (half - d(70)) / 2; val el = minOf(e + side + (w * .26f).toInt(), right); val rest = keys.filter { it != "page:HOME" }.ifEmpty { listOf("page:SYSTEMS") }
            side(b, rest[0], p.b, e, k); rest.getOrNull(1)?.let { side(b, it, p.s, e + k + g, k - d(6)) } ?: b.at(View(a).apply { setBackgroundColor(p.s) }, e, e + k + g, side, k - d(6))
            val y1 = e + 2 * k + 2 * g - d(6); b.at(Elbow(a, side, bar, p.l, false), e, y1, el - e, half - y1); b.bar(el + g, half - bar, right, bar, d(130) to p.l, d(40) to p.o, 0 to p.r)
            val y2 = half + d(6); val eh = d(66); b.at(Elbow(a, side, bar, p.o, true), e, y2, el - e, eh); b.bar(el + g, y2, right, bar, d(74) to p.p, 0 to p.o)
            val low = rest.drop(2); val from = y2 + eh + g; val end = column(b, low, from, h - e - from - d(24), e, side, p.y) { i, q, y, high -> side(b, q, listOf(p.b, p.p, p.l, p.s, p.y)[i % 5], y, high) }
            b.at(View(a).apply { setBackgroundColor(p.o) }, e, end, side, h - e - end)
            val clockTop = d(42); val clockHigh = half - bar - clockTop - d(6); time = b.at(clock(clockHigh / a.unit * .8f, (w * .34f).toInt() - d(14)), x, clockTop, (w * .34f).toInt(), clockHigh); date = b.at(day(24f), x, e, (w * .4f).toInt(), d(30))
            val fx = x + (w * .335f).toInt(); val fh = ((half - bar - e - d(8)) / 4).coerceAtMost(d(30)); val vx = fx + d(118)
            names = List(4) { i -> b.at(Say(a, "", 16f, p.s), fx, e + i * fh, d(112), fh).also { v -> v.setOnClickListener { a.beep("key"); a.readout(i) } } }; facts = List(4) { i -> b.at(Say(a, "", 16f, p.p), vx, e + i * fh, d(150), fh).also { v -> v.setOnClickListener { a.beep("key"); a.readout(i) } } }
            val tx = vx + d(156); if (right - tx > d(110)) { b.at(Say(a, t("ACCESS %s", Calendar.getInstance()[Calendar.YEAR] % 100), 34f, p.o, true).apply { least = .5f; gravity = Gravity.END }, tx, e, right - tx, d(42)); b.at(Say(a, a.here?.let(a::nameOf) ?: t("PERSONAL ACCESS DISPLAY DEVICE"), 15f, p.l, lines = 2).apply { gravity = Gravity.END or Gravity.TOP }, tx, e + d(46), right - tx, d(40)) }
            top = y2 + bar + d(8); bottom = h - e
        } else { val bar = d(if (wide) 24 else 16); val eh = if (short) d(34) else if (wide) d(if (h < d(640)) 62 else 80) else (h * .09f).toInt().coerceIn(d(48), d(76)); val el = minOf(e + side + (w * .32f).toInt(), right - d(60))
            b.at(Elbow(a, side, bar, p.l, true), e, e, el - e, eh); b.bar(el + g, e, right, bar, d(if (wide) 70 else 36) to p.o, 0 to p.l); val bh = if (short) d(34) else if (wide) d(if (h < d(640)) 62 else 90) else (h * .1f).toInt().coerceIn(d(48), d(90)); b.at(Elbow(a, side, bar, p.o, false), e, h - e - bh, el - e, bh); b.bar(el + g, h - e - bar, right, bar, d(if (wide) 110 else 42) to p.p, 0 to p.b)
            val from = e + eh + g; val letters = wide && a.page in setOf(Page.APPS, Page.PEOPLE); val room = h - e - bh - from - (if (letters) d(150) else 0)
            val end = column(b, keys, from, room, e, side, p.y) { i, q, y, high -> side(b, q, cs[i % 6], y, high) }; if (!letters && end < h - e - bh - g) b.at(View(a).apply { setBackgroundColor(p.l) }, e, end, side, h - e - bh - g - end)
            if (letters) { val y = h - e - bh - d(150); listOf("A–F" to 'A', "G–M" to 'G', "N–S" to 'N', "T–Z" to 'T').forEachIndexed { i, (s, c) -> key(b, s, if (i % 2 == 0) p.s else p.l, y + i * d(37), d(33)) { a.beep("key"); list?.go(c) }.gravity = Gravity.END or Gravity.CENTER_VERTICAL } }
            val y = e + bar + d(6); bottom = h - e - bar - d(8)
            if (a.page == Page.HOME) { val two = short || h < d(600); val ch = d(if (two) 46 else 78); time = b.at(clock(if (two) 36f else 66f, right - x).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, x, y, right - x, ch); date = b.at(day(20f).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, x, y + ch, right - x, d(26)); top = y + ch + d(32) }
            else { count = b.at(Say(a, "", if (wide) 34f else 26f, p.o, true).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; least = .5f }, x, y, right - x, d(if (wide) 44 else 34)); top = y + d(if (wide) 50 else 40) } }
        // From the top down to the lower bar; with the keyboard open this part shrinks.
        inside = FrameLayout(a).also { b.addView(it, LayoutParams(right - x, -1).apply { gravity = Gravity.TOP or Gravity.LEFT; leftMargin = x; topMargin = top; bottomMargin = h - bottom }) }
        page(); tick() }

    /** The frame of the three eras before the panels: lamps above, keys at the side, a monitor, knobs and rockers below. */
    private fun console(b: Board, keys: List<String>, short: Boolean) { val s = p.skin; val dp = a.unit; val e = d(6); val g = d(5); val topHigh = d(if (short) 34 else 54); val low = if (short) 0 else d(80); side = d(if (wide) 132 else 96); val cs = listOf(p.b, p.l, p.r, p.o)
        b.at(FrameLayout(a).apply { background = Plate(s, dp, 2); addView(Lamps(a, s), LayoutParams(-1, d(if (short) 14 else 28), Gravity.CENTER_VERTICAL).apply { leftMargin = d(12); rightMargin = d(if (wide) 260 else 170) }) }, e, e, w - 2 * e, topHigh)
        count = b.at(Say(a, "", if (short) 19f else 25f, p.y, true).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; least = .5f }, w - e - d(if (wide) 250 else 160), e, d(if (wide) 238 else 150), topHigh - d(3))
        val y = e + topHigh + g; val end = h - e - if (low > 0) low + g else 0; b.at(View(a).apply { background = Plate(s, dp) }, e, y, side, end - y); 
        column(b, keys, y + g, end - y - g, e + g, side - 2 * g, p.y) { i, k, ky, high -> val on = a.keyOn(k); val c = cs[i % 4]; val press = { a.beep("key"); a.keyPress(k) }; val hold = { _: View -> a.beep("open"); a.keyMenu(k); true }
            // TOS: a jewel with its printed name beside it; the others carry the name on the key.
            if (s == Skin.TOS) b.at(LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; addView(View(a).apply { background = Cap(if (on) mix(c, Color.WHITE, .35f) else c, s, dp, on) }, lay(d(22), d(24))); addView(Say(a, a.keyName(k), if (wide) 18f else 15f, if (on) Color.WHITE else p.p, true, 2).apply { least = .7f }, lay(0, -1, 1f, left = d(6))); isFocusable = true; isSelected = on; contentDescription = a.keyName(k)
                background = android.graphics.drawable.StateListDrawable().apply { for (x in listOf(android.R.attr.state_pressed, android.R.attr.state_focused)) addState(intArrayOf(x), android.graphics.drawable.ColorDrawable(0xFF3A4660.toInt())) }; setOnClickListener { press() }; setOnLongClickListener(hold) }, e + g, ky, side - 2 * g, high)
            else b.at(Key(a, a.keyName(k), if (wide) 18f else 15f, if (on) Color.WHITE else c, press = press).apply { isSelected = on; setOnLongClickListener(hold); maxLines = 2; setPadding(d(4), d(2), d(4), d(2)) }, e + g, ky, side - 2 * g, high) }
        val x = e + side + g; val rim = d(if (s == Skin.TOS) 9 else 7); val round = (if (s == Skin.TOS) 16 else if (s == Skin.SNW) 10 else 2) * dp
        val glass = FrameLayout(a).apply { setBackgroundColor(p.back); clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, round) } }
        // With the keyboard open the monitor shrinks and the lower plate goes out of sight.
        b.addView(FrameLayout(a).apply { background = Bezel(s, dp); setPadding(rim, rim, rim, rim); addView(glass, LayoutParams(-1, -1)) }, LayoutParams(w - e - x, -1).apply { gravity = Gravity.TOP or Gravity.LEFT; leftMargin = x; topMargin = y; bottomMargin = h - end })
        var at = d(8); val room = w - e - x - 2 * rim - d(20)
        if (a.page == Page.HOME) { val two = short || h < d(600); val ch = d(if (two) 46 else if (wide) 84 else 72); val cw = if (wide) room / 2 else room
            time = clock(if (two) 36f else if (wide) 72f else 62f, cw).also { glass.addView(it, LayoutParams(cw, ch).apply { leftMargin = d(10); topMargin = at }) }; date = day(20f).also { glass.addView(it, LayoutParams(cw, d(26)).apply { leftMargin = d(10); topMargin = at + ch }) }
            if (wide) { val fh = (ch + d(26)) / 4; names = List(4) { i -> Say(a, "", 15f, p.s).also { v -> v.setOnClickListener { a.beep("key"); a.readout(i) }; glass.addView(v, LayoutParams(room / 4 - d(6), fh).apply { leftMargin = d(10) + cw; topMargin = at + i * fh }) } }; facts = List(4) { i -> Say(a, "", 15f, p.p).also { v -> v.setOnClickListener { a.beep("key"); a.readout(i) }; glass.addView(v, LayoutParams(room / 4, fh).apply { leftMargin = d(10) + cw + room / 4; topMargin = at + i * fh }) } } }
            at += ch + d(32) }
        inside = FrameLayout(a).also { glass.addView(it, LayoutParams(-1, -1).apply { leftMargin = d(10); rightMargin = d(10); topMargin = at; bottomMargin = d(8) }) }
        val dark = (LIGHTS - 1 - a.set.light) * .13f; if (dark > 0) glass.addView(View(a).apply { setBackgroundColor(Color.BLACK); alpha = dark }, LayoutParams(-1, -1))
        if (low > 0) { val by = end + g; b.at(View(a).apply { background = Plate(s, dp, 1) }, e, by, w - 2 * e, low); val pages = keys.filter { it.startsWith("page:") }.ifEmpty { listOf("page:HOME", "page:SYSTEMS") }; val now = pages.indexOfFirst(a::keyOn)
            fun knob(n: String, kx: Int, steps: Int, on: Int, turn: (Int) -> Unit) { b.at(Knob(a, t(n), p, s, steps, on) { a.beep("key"); turn(it) }, kx, by + d(6), d(56), d(50)); b.at(Say(a, t(n), 12f, p.s).apply { gravity = Gravity.CENTER; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, kx, by + d(57), d(56), d(16)) }
            knob("PAGE", e + d(8), pages.size, now) { a.keyPress(pages[(now + it).mod(pages.size)]) }; knob("LIGHT", e + d(70), LIGHTS, a.set.light) { a.set.light = (a.set.light + it).mod(LIGHTS); a.tell(); build() }
            val rx = e + d(136); val each2 = minOf(w - e - d(8) - rx, d(460)); val rh = (low - d(20)) / 2; val rw = (each2 - g) / 2
            fun rocker(n: String, c: Int, on: Boolean, i: Int, press: () -> Unit) = b.at(Key(a, n, 15f, c) { a.beep("key"); press() }.apply { if (s == Skin.TOS && !on) setTextColor(0xFFF1E9DA.toInt()); if (s == Skin.TOS && !on) background = android.graphics.drawable.StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), Cap(Color.WHITE, s, dp)); addState(intArrayOf(android.R.attr.state_focused), Cap(c, s, dp)); addState(intArrayOf(), Cap(c, s, dp, false)) } else if (on) background = Cap(Color.WHITE, s, dp); setPadding(d(4), 0, d(4), 0); isSelected = on }, rx + i % 2 * (rw + g), by + d(8) + i / 2 * (rh + g), rw, rh)
            val quick = listOf("do:WALL", "do:SEARCH") + (if (a.status.hasTorch) "do:TORCH" else "do:VOLUME") + (if (a.kit) "do:KIT" else "do:LINK"); quick.forEachIndexed { i, k -> rocker(a.keyName(k), listOf(p.r, p.b, p.o, p.l)[i], a.keyOn(k), i) { a.keyPress(k) } } }
        page(); tick() }

    /** As large as [size], but so that the widest time fits into [room]: 20:00 needs more than 11:11, and the size shall not change with the minutes. */
    private fun clock(size: Float, room: Int): Say { val m = android.graphics.Paint().apply { typeface = Faces.of(a, "0", true); textSize = 100f }; val wide = ('0'..'9').maxOf { m.measureText("$it") } * 4 + m.measureText(":"); val scale = resources.configuration.fontScale.coerceIn(1f, 1.25f)
        return Say(a, "", minOf(size / scale, (room - d(4)) * 100f / wide / a.unit / scale), p.p, true).apply { least = .5f; setOnClickListener { a.beep("key"); a.go(Intent(AlarmClock.ACTION_SHOW_ALARMS)) } } }
    private fun day(size: Float) = Say(a, "", size, p.o, true).apply { setOnClickListener { a.beep("key"); a.show(Page.AGENDA) } }
    fun tick() { val now = Date(); if (signs.isNotEmpty()) { if (a.page == Page.HOME) above().forEachIndexed { i, r -> signs.getOrNull(i)?.put(when (r) { null -> ""; Readout.LINK -> a.status.net(); Readout.TIME, Readout.POWER, Readout.PLACE, Readout.DATE -> a.status.value(r); else -> t(r.title) + " " + a.status.value(r) }) }
            else { signs[0].put(android.text.format.DateFormat.getTimeFormat(a).format(now)); signs[1].put(a.status.net()); signs[2].put(a.status.value(Readout.POWER)) } }; time?.put(android.text.format.DateFormat.getTimeFormat(a).format(now).replace(Regex("\\s?[AaPp]\\.?[Mm]\\.?"), "")); // The date stands only once: with it among the readouts, the large line has the stardate.
        date?.put(if (Readout.DATE in a.readouts) t("STARDATE") + " " + a.status.value(Readout.STARDATE) else SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), if (wide) "EEEEdMMMM" else "EEEdMMMM"), Locale.getDefault()).format(now).replace(",", ""))
        val r = a.readouts; names.forEachIndexed { i, v -> v.put(t(r[i].title)) }; facts.forEachIndexed { i, v -> v.put(if (names.isEmpty()) t(r[i].title) + "  " + a.status.value(r[i]) else a.status.value(r[i])) }
        if (a.page == Page.SYSTEMS) list?.put(a.systems()) }

    private fun page() { val f = inside ?: return; f.removeAllViews(); list = null; home = null
        if (a.page == Page.HOME) { val all = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }; home = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }; all.addView(ScrollView(a).apply { addView(home); isVerticalScrollBarEnabled = false }, all.lay(-1, 0, 1f))
            val foot = LinearLayout(a); val size = if (wide) 22f else 18f; val high = d(if (wide) 52 else 46)
            foot.addView(Key(a, t("SEARCH APPS"), size, if (wide) p.y else p.r, true) { a.beep("key"); a.show(Page.APPS); seek() }, foot.lay(0, high, 1.9f)); if (wide) foot.addView(Key(a, t("ALL APPS"), size, p.r, true) { a.beep("key"); a.show(Page.APPS) }, foot.lay(0, high, 1f, left = d(10))); all.addView(foot, all.lay(-1, -2, top = d(6)))
            if (!wide) { facts = List(4) { i -> Say(a, "", 14f, p.s).apply { least = .7f; setOnClickListener { a.beep("key"); a.readout(i) } } }; for (r in 0..1) { val line = LinearLayout(a); for (c in 0..1) line.addView(facts[r * 2 + c], line.lay(0, d(24), 1f, left = if (c == 0) 0 else d(8))); all.addView(line, all.lay(-1, -2, top = d(if (r == 0) 6 else 0))) } }; f.addView(all) }
        else { val all = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            if (a.page == Page.APPS || a.page == Page.PEOPLE) { val i = input(a, p, t("SEARCH")); if (a.page == Page.APPS) i.setText(query) else i.setText(find); i.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable) { if (a.page == Page.APPS) query = s.toString() else find = s.toString(); fill() }; override fun beforeTextChanged(s: CharSequence, x: Int, y: Int, z: Int) {}; override fun onTextChanged(s: CharSequence, x: Int, y: Int, z: Int) {} })
                all.addView(i, all.lay(-1, d(46)).apply { bottomMargin = d(8) }) }
            list = Rows(a).apply { if (a.page == Page.SETUP && BuildConfig.UPDATES.isNotEmpty()) pull = { a.update(true) }; columns = if (a.page == Page.AGENDA || w - side < d(700)) 1 else if (w - side < d(1150) || a.page == Page.SETUP) 2 else 3 }; all.addView(list, all.lay(-1, 0, 1f)); f.addView(all) }
        fill() }
    /** The list shows whether the search for a newer version still runs. */
    fun pulled() { list?.invalidate() }
    private var find = ""
    fun seek() = post { fun first(v: View): View? = if (v is android.widget.EditText) v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { first(g.getChildAt(it)) } }
        inside?.let(::first)?.let { it.requestFocus(); (a.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(it, 0) } }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); query = "" }

    /** Puts the present state into the page that stands. */
    fun fill() { val f = a.folder; count?.put(when { a.page == Page.HOME -> a.here?.let(a::nameOf) ?: t("CONSOLE"); f != null -> f.title; a.page == Page.SETUP && a.part != null -> t(a.part!!.title); a.page == Page.APPS -> t("APPS") + "  " + a.catalog.all.size; a.page == Page.PEOPLE -> t("CONTACTS") + "  " + a.people.size; else -> t(a.page.title) })
        when (a.page) { Page.HOME -> favourites(); Page.APPS -> list?.put(apps()); Page.FOLDERS -> list?.put(if (f == null) folders() else inFolder(f)); Page.AGENDA -> list?.put(agenda()); Page.TASKS -> list?.put(tasks()); Page.PEOPLE -> list?.put(people()); Page.SYSTEMS -> list?.put(a.systems()); Page.CREW -> list?.put(a.crew()); Page.SETUP -> list?.put(a.setup()) } }

    private fun favourites() { val v = home ?: return; v.removeAllViews(); val l = a.layout; val cols = if (wide) if (w >= d(900)) 3 else 2 else 1; val high = d(if (wide) 50 else 44); val gap = d(if (wide) 8 else 6)
        fun head(s: String) = v.addView(Say(a, s, 20f, p.o, true), v.lay(-1, -2, top = d(6)).apply { bottomMargin = d(6) })
        fun rows(n: Int, cols: Int, one: (Int) -> View) { for (r in 0 until (n + cols - 1) / cols) { val row = LinearLayout(a); for (c in 0 until cols) { val i = r * cols + c; row.addView(if (i < n) one(i) else View(a), row.lay(0, high, 1f, left = if (c == 0) 0 else gap)) }; v.addView(row, v.lay(-1, -2).apply { bottomMargin = gap }) } }
        val pins = l.pins.withIndex().filter { it.value != null }
        if (wide) head(t("FAVOURITES")); if (pins.isEmpty()) v.addView(Key(a, t("CHOOSE FAVOURITES"), if (wide) 22f else 18f, p.o, true) { a.beep("key"); a.show(Page.APPS); a.say(t("HOLD AN APP TO MAKE IT A FAVOURITE")) }, v.lay(-1, high))
        else rows(pins.size, cols) { n -> val (i, k) = pins[n]; val gone = a.catalog.ready && a.catalog[k!!] == null; val key = Key(a, a.name(k!!), if (wide) 22f else 18f, if (gone) p.dim else p.pills[i % 6], true) { a.open(k) }; key.setOnLongClickListener { a.beep("open"); a.menu(k); true }; if (gone) key.setTextColor(0xFF9988AA.toInt())
            val e = a.catalog[k]; if (e == null || !a.set.icons) key else FrameLayout(a).apply { addView(key, LayoutParams(-1, -1)); addView(android.widget.ImageView(a).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; a.catalog.icon(e, d(32)) { setImageBitmap(it) } }, LayoutParams(d(32), d(32), Gravity.CENTER_VERTICAL or Gravity.LEFT).apply { leftMargin = d(12) }) } }
        if (l.folders.isNotEmpty()) { if (wide) head(t("FOLDERS")); val some = l.folders.take(if (wide) cols * 2 else if (h >= d(700)) 6 else 4); rows(some.size, if (wide) cols else 2) { i -> val f = some[i]; val c = listOf(p.l, p.b, p.p)[i % 3]; val open = { a.beep("open"); a.enter(f) }
            LinearLayout(a).apply { if (wide) addView(Key(a, "", 16f, c, left = true, right = false, press = open).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; isFocusable = false }, lay(d(24), -1)); addView(Key(a, f.title, if (wide) 21f else 17f, c, left = !wide, right = false, press = open).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, lay(0, -1, 1f, left = if (wide) d(4) else 0)); addView(Key(a, f.apps.size.toString(), 16f, c, left = false, right = true, press = open).apply { gravity = Gravity.CENTER; setPadding(0, 0, d(5), 0) }, lay(d(34), -1, left = d(4))) } } }
        val now = System.currentTimeMillis(); val next = a.events.filter { it.to > now }.take(if (h >= d(900)) 5 else if (wide || h >= d(700)) 3 else 2); val due = a.tasks.filter { it.due in 1 until tomorrow(now) && it.id !in a.ticked }
        if (next.isNotEmpty() || due.isNotEmpty()) { head(t("NEXT")); for (e in next) v.addView(small(whenOf(e, true) + "   " + e.title, if (e.color != 0) e.color else p.b) { a.show(Page.AGENDA) }, v.lay(-1, d(36))); if (due.isNotEmpty()) v.addView(small(t("TASKS DUE: %s", due.size) + "   " + due[0].title, p.r) { a.show(Page.TASKS) }, v.lay(-1, d(36))) } }
    private fun small(s: String, c: Int, press: () -> Unit) = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; addView(View(a).apply { background = a.shape(c or 0xFF000000.toInt(), 999f, 0f) }, lay(d(16), d(26))); addView(Say(a, s, 18f, p.p), lay(0, -2, 1f, left = d(8))); isFocusable = true; setOnClickListener { a.beep("key"); press() } }

    private fun row(e: Entry, i: Int, press: (() -> Unit)? = null, end: String = "", endPress: (() -> Unit)? = null) = Row(e.label, if (e.work) t("WORK") else "", listOf(p.o, p.l, p.b, p.p)[i % 4], icon = e, end = end, endPress = endPress, hold = { a.menu(e.key) }, press = press ?: { a.open(e.key) })
    private fun apps(): List<Row> { if (!a.catalog.ready) return listOf(Row(t("READING…"), head = true)); val f = search(a.catalog.all, query) { it.label }; if (f.isEmpty()) return listOf(Row(t("NOTHING FOUND"), head = true))
        return f.mapIndexed { i, e -> row(e, i, end = if (e.key in a.layout.pins) t("HOME") else "", endPress = { a.menu(e.key) }) } }
    private fun folders(): List<Row> = listOf(Row(t("GROUPS OF APPS"), t("A FOLDER HOLDS APPS THAT BELONG TOGETHER, FOR EXAMPLE GAMES OR MUSIC. IT CHANGES NOTHING IN THE APPS THEMSELVES, AND IT IS NO FOLDER OF FILES."), p.s)) + a.layout.folders.mapIndexed { i, f -> Row(f.title, f.apps.take(4).joinToString { a.name(it) }, p.pills[i % 6], end = f.apps.size.toString(), hold = { a.folderMenu(f) }) { a.beep("open"); a.enter(f) } } + Row(t("NEW FOLDER"), color = p.y, end = "+", endPress = { a.newFolder() }) { a.newFolder() } + Row(t("SORT MY APPS"), t("SUGGESTS FOLDERS BY WHAT THE APPS ARE FOR"), p.l) { a.sortApps() }
    private fun inFolder(f: Folder): List<Row> = f.apps.mapIndexed { i, k -> a.catalog[k]?.let { row(it, i) } ?: Row(a.name(k), if (a.catalog.ready) t("NOT AVAILABLE NOW") else "", dim = true, hold = { a.menu(k) }) { a.lost(k) } } + Row(t("ADD OR REMOVE APPS"), color = p.y) { a.fillFolder(f) } + Row(t("FOLDER…"), color = p.r) { a.folderMenu(f) }

    private fun midnight(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun tomorrow(t: Long) = midnight(midnight(t) + DAY * 3 / 2) // a day may have 23 or 25 hours
    private fun pattern(s: String) = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), s), Locale.getDefault())
    private fun clockOf(t: Long) = android.text.format.DateFormat.getTimeFormat(a).format(Date(t))
    private fun dayName(d: Long): String { val n = Math.round((midnight(d) - midnight(System.currentTimeMillis())) / DAY.toDouble()); return when (n) { 0L -> t("TODAY"); 1L -> t("TOMORROW"); -1L -> t("YESTERDAY"); else -> pattern("EEEEdMMMM").format(Date(d)) } }
    private fun whenOf(e: Event, short: Boolean): String { val day = midnight(maxOf(e.from, midnight(System.currentTimeMillis()))); val now = day == midnight(System.currentTimeMillis()); return (if (short && !now) pattern("EEEd").format(Date(day)) + " " else "") + if (e.day || e.from < day && e.to >= tomorrow(day)) (if (short && !now) "" else t("ALL DAY")) else if (e.from < day) "– " + clockOf(e.to) else clockOf(e.from) }
    /** Hours, or the days when it goes over more than one. */
    private fun span(e: Event): String { val last = midnight(if (e.to > e.from) e.to - 1 else e.to); val f = pattern("dMMM"); return if (last > midnight(e.from) && (e.day || e.to - e.from > DAY)) f.format(Date(e.from)) + " – " + f.format(Date(last)) else if (e.day) t("ALL DAY") else clockOf(e.from) + " – " + clockOf(e.to) }
    private fun state(): List<Row> = (if (a.loading) listOf(Row(t("READING…"), head = true)) else emptyList()) + (if (a.trouble.isNotEmpty() && a.cloud.on) listOf(Row(a.trouble, a.kept?.let { t("SHOWN AS OF %s", pattern("dMMM").format(Date(it.at)) + " " + clockOf(it.at)) }.orEmpty(), p.r) { a.load(true) }) else emptyList())
    /** What this page could still show, and where that comes from. */
    private fun sources(permission: String, name: String): List<Row> = (if (!a.local.may(permission)) listOf(Row(name, t("GOOGLE AND ALL OTHER ACCOUNTS THAT THIS DEVICE SYNCS"), p.s, end = t("ALLOW"), endPress = { a.ask(permission) { } }) { a.ask(permission) { } }) else emptyList()) + (if (!a.cloud.on) listOf(Row("NEXTCLOUD", t("DIRECTLY FROM YOUR SERVER, WITHOUT ANOTHER APP"), p.s, end = t("CONNECT"), endPress = { a.connect() }) { a.connect() }) else emptyList())
    private fun agenda(): List<Row> { val out = mutableListOf<Row>(); out += state(); var last = 0L; val today = midnight(System.currentTimeMillis())
        for (e in a.events) { val day = midnight(maxOf(e.from, today)); if (day != last) { out += Row(dayName(day), head = true); last = day }
            out += Row(e.title, listOf(span(e), e.place, e.list).filter { it.isNotEmpty() }.joinToString("  ·  "), if (e.color != 0) e.color or 0xFF000000.toInt() else p.b) { a.event(e, dayName(e.from)) } }
        if (a.events.isEmpty() && !a.loading && (a.cloud.on || a.local.may(Local.CALENDAR))) out += Row(t("NOTHING IN THE NEXT 60 DAYS"), head = true)
        out += Row(t("NEW ENTRY"), t("OPENS THE CALENDAR APP OF THIS DEVICE"), p.y, end = "+") { a.go(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)) }; return out + again() + sources(Local.CALENDAR, t("CALENDARS OF THIS DEVICE")) }
    private fun again() = if (a.cloud.on) listOf(Row(t("READ AGAIN"), a.kept?.let { t("LAST READ %s", dayName(it.at) + " " + clockOf(it.at)) }.orEmpty(), p.l) { a.load(true) }) else emptyList()
    private fun tasks(): List<Row> { val out = mutableListOf<Row>(); out += state(); val now = System.currentTimeMillis()
        if (a.cloud.on && a.kept?.lists?.isNotEmpty() == true || a.local.canAdd()) out += Row(t("NEW TASK"), color = p.y, end = "+", endPress = { a.newTask() }) { a.newTask() }
        for ((i, x) in a.tasks.withIndex()) { val done = x.id in a.ticked; val late = x.due > 0 && x.due < if (x.day) midnight(now) else now
            out += Row(x.title, listOf(if (x.due == 0L) "" else (if (late) t("OVERDUE") + ": " else "") + dayName(x.due) + if (x.day) "" else " " + clockOf(x.due), x.list, if (x.repeats) t("REPEATS") else "").filter { it.isNotEmpty() }.joinToString("  ·  "), if (late) p.r else if (x.color != 0) x.color or 0xFF000000.toInt() else p.pills[i % 6], dim = done, end = if (x.repeats) "" else t(if (done) "REOPEN" else "DONE"), endColor = if (done) p.l else p.o, endPress = { a.mark(x, !done) }) }
        if (a.tasks.isEmpty() && !a.loading) out += Row(t("NO OPEN TASKS"), head = true)
        val l = a.local; if (l.has(Local.TASKS_ORG) && !l.may(Local.ORG[0])) out += Row("TASKS.ORG", t("ITS LISTS, WITH GOOGLE TASKS IF THAT APP SYNCS THEM"), p.s, end = t("ALLOW")) { a.ask(*Local.ORG) { } }; if (l.has(Local.OPEN_TASKS) && !l.may(Local.OPEN[0])) out += Row("OPENTASKS", color = p.s, end = t("ALLOW")) { a.ask(*Local.OPEN) { } }
        if (!a.cloud.on) out += Row("NEXTCLOUD", t("DIRECTLY FROM YOUR SERVER, WITHOUT ANOTHER APP"), p.s, end = t("CONNECT"), endPress = { a.connect() }) { a.connect() }
        if (!l.has(Local.TASKS_ORG)) out += Row("GOOGLE TASKS", t("GOOGLE GIVES THEM TO NO OTHER APP. INSTALL TASKS.ORG (ANDROID 8 OR NEWER) AND ADD YOUR GOOGLE ACCOUNT THERE: ITS TASKS THEN APPEAR HERE."), p.s); return out + again() }
    private fun people(): List<Row> { val f = search(a.people, find) { it.name }; return state() + (if (f.isEmpty() && find.isNotBlank()) listOf(Row(t("NOTHING FOUND"), head = true)) else emptyList()) + f.mapIndexed { i, x -> Row(x.name, x.phones.firstOrNull()?.first ?: x.mails.firstOrNull().orEmpty(), p.pills[i % 6]) { a.person(x) } } + sources(Local.CONTACTS, t("CONTACTS OF THIS DEVICE")) + if (find.isBlank()) again() else emptyList() }
}
