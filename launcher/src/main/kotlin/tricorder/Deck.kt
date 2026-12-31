package tricorder

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build.VERSION.SDK_INT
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
/** The whole panel: the frame, the column of keys, and the page inside. */
@SuppressLint("ViewConstructor") class Deck(private val a: HomeActivity) : FrameLayout(a) {
    private val d = a::dp; private var w = 0; private var h = 0; private var wide = false; private var side = 0
    private var time: Say? = null; private var date: Say? = null; private var facts: List<Say> = emptyList(); private var inside: FrameLayout? = null; private var count: Say? = null
    private var list: Rows? = null; private var home: LinearLayout? = null; private var query = ""; private val p get() = a.look
    init { layoutDirection = LAYOUT_DIRECTION_LTR; setBackgroundColor(Color.BLACK) }
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(c, l, t, r, b); val nw = r - l - paddingLeft - paddingRight; val nh = b - t - paddingTop - paddingBottom
        // The keyboard, also that of a question above the panel, only makes the page smaller; the frame is not built again for it. A new window size comes with a change of the configuration.
        if (nw > 0 && (nw != w || nh > h || nh < h - d(8) && nh > h - d(100))) post { build() } }

    private fun key(b: Board, s: String, c: Int, y: Int, k: Int, on: Boolean = false, press: () -> Unit) = b.at(Key(a, s, if (wide) 18f else 15f, if (on) Color.WHITE else c, press = press), d(if (wide) 10 else 6), y, side, k).also { it.isSelected = on }
    fun build() { w = width - paddingLeft - paddingRight; h = height - paddingTop - paddingBottom; if (w <= 0 || h <= 0) return; removeAllViews(); wide = w >= d(600) && h >= d(400); val short = !wide && h < d(400)
        side = if (wide) (w * .117f).toInt().coerceIn(d(96), d(170)) else d(if (short) 96 else 82); val b = Board(a); addView(b, LayoutParams(-1, -1)); time = null; date = null; facts = emptyList(); count = null; list = null; home = null
        val e = d(if (wide) 10 else 6); val g = d(4); val right = w - e; val x = e + side + d(if (wide) 20 else 12); val pages = Page.entries.toList(); val cs = listOf(p.o, p.b, p.p, p.l, p.s, p.y, p.o)
        val top: Int; val bottom: Int
        if (wide && a.page == Page.HOME) { // the panel of the pictures: two corners back to back, the clock above them
            val bar = d(17); val half = (h * .3f).toInt().coerceIn(d(150), d(236)); val k = (half - d(70)) / 2; val el = minOf(e + side + (w * .26f).toInt(), right)
            key(b, t("SETUP"), p.b, e, k) { a.beep("key"); a.show(Page.SETUP) }; key(b, t(if (a.wall) "WALL: ON" else "WALL"), if (a.wall) Color.WHITE else p.s, e + k + g, k - d(6)) { a.beep("key"); a.wall(!a.wall); build() }
            val y1 = e + 2 * k + 2 * g - d(6); b.at(Elbow(a, side, bar, p.l, false), e, y1, el - e, half - y1); b.bar(el + g, half - bar, right, bar, d(130) to p.l, d(40) to p.o, 0 to p.r)
            val y2 = half + d(6); val eh = d(66); b.at(Elbow(a, side, bar, p.o, true), e, y2, el - e, eh); b.bar(el + g, y2, right, bar, d(74) to p.p, 0 to p.o)
            val rest = pages.filter { it != Page.HOME && it != Page.SETUP }; val from = y2 + eh + g; val each = ((h - e - from) - d(24)) / rest.size - g; rest.forEachIndexed { i, q -> key(b, t(q.title), listOf(p.b, p.p, p.l, p.s, p.y)[i], from + i * (each + g), each) { a.beep("key"); a.show(q) } }
            val end = from + rest.size * (each + g); b.at(View(a).apply { setBackgroundColor(p.o) }, e, end, side, h - e - end)
            val clockTop = d(42); val clockHigh = half - bar - clockTop - d(6); time = b.at(clock(clockHigh / resources.displayMetrics.density * .8f, (w * .34f).toInt()), x, clockTop, (w * .34f).toInt(), clockHigh); date = b.at(day(24f), x, e, (w * .4f).toInt(), d(30))
            val fx = x + (w * .335f).toInt(); val names = listOf("POWER CELL", "SUBSPACE LINK", "MEMORY FREE", "DAY OF YEAR"); val fh = ((half - bar - e - d(8)) / 4).coerceAtMost(d(30)); val vx = fx + d(118)
            facts = names.mapIndexed { i, n -> b.at(Say(a, t(n), 16f, p.s), fx, e + i * fh, d(112), fh); b.at(Say(a, "", 16f, p.s), vx, e + i * fh, d(130), fh) }
            val tx = vx + d(136); if (right - tx > d(110)) { b.at(Say(a, t("ACCESS %s", Calendar.getInstance()[Calendar.YEAR] % 100), 34f, p.o, true).apply { gravity = Gravity.END }, tx, e, right - tx, d(42)); b.at(Say(a, t("PERSONAL ACCESS DISPLAY DEVICE"), 15f, p.l, lines = 2).apply { gravity = Gravity.END or Gravity.TOP }, tx, e + d(46), right - tx, d(40)) }
            top = y2 + bar + d(8); bottom = h - e
        } else { val bar = d(if (wide) 24 else 16); val eh = if (short) d(34) else if (wide) d(80) else (h * .09f).toInt().coerceIn(d(48), d(76)); val el = minOf(e + side + (w * .32f).toInt(), right - d(60))
            b.at(Elbow(a, side, bar, p.l, true), e, e, el - e, eh); b.bar(el + g, e, right, bar, d(if (wide) 70 else 36) to p.o, 0 to p.l); val bh = if (short) d(34) else if (wide) d(90) else (h * .1f).toInt().coerceIn(d(48), d(90)); b.at(Elbow(a, side, bar, p.o, false), e, h - e - bh, el - e, bh); b.bar(el + g, h - e - bar, right, bar, d(if (wide) 110 else 42) to p.p, 0 to p.b)
            val from = e + eh + g; val letters = wide && a.page in setOf(Page.APPS, Page.PEOPLE); val room = h - e - bh - from - (if (letters) d(150) else 0); val each = room / pages.size - g
            pages.forEachIndexed { i, q -> key(b, t(q.title), cs[i], from + i * (each + g), each, q == a.page && a.folder == null) { a.beep("key"); a.show(q) } }
            if (letters) { val y = from + pages.size * (each + g); listOf("A–F" to 'A', "G–M" to 'G', "N–S" to 'N', "T–Z" to 'T').forEachIndexed { i, (s, c) -> key(b, s, if (i % 2 == 0) p.s else p.l, y + i * d(37), d(33)) { a.beep("key"); list?.go(c) }.gravity = Gravity.END or Gravity.CENTER_VERTICAL } }
            val y = e + bar + d(6); bottom = h - e - bar - d(8)
            if (a.page == Page.HOME) { val two = short || h < d(600); val ch = d(if (two) 46 else 78); time = b.at(clock(if (two) 36f else 66f, right - x).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, x, y, right - x, ch); date = b.at(day(20f).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, x, y + ch, right - x, d(26)); top = y + ch + d(32) }
            else { count = b.at(Say(a, "", if (wide) 34f else 26f, p.o, true).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, x, y, right - x, d(if (wide) 44 else 34)); top = y + d(if (wide) 50 else 40) } }
        // From the top down to the lower bar; with the keyboard open this part shrinks.
        inside = FrameLayout(a).also { b.addView(it, LayoutParams(right - x, -1).apply { gravity = Gravity.TOP or Gravity.LEFT; leftMargin = x; topMargin = top; bottomMargin = h - bottom }) }
        page(); tick() }

    /** [room]: "00:00" is about twice as wide as its size, and large letters of the device must not cut it. */
    private fun clock(size: Float, room: Int) = Say(a, "", minOf(size, room / resources.displayMetrics.density / 2.1f) / resources.configuration.fontScale.coerceIn(1f, 1.25f), p.p, true).apply { setOnClickListener { a.beep("key"); a.go(Intent(AlarmClock.ACTION_SHOW_ALARMS)) } }
    private fun day(size: Float) = Say(a, "", size, p.o, true).apply { setOnClickListener { a.beep("key"); a.show(Page.AGENDA) } }
    fun tick() { val now = Date(); time?.put(android.text.format.DateFormat.getTimeFormat(a).format(now).replace(Regex("\\s?[AaPp]\\.?[Mm]\\.?"), "")); date?.put(SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), if (wide) "EEEEdMMMM" else "EEEdMMMM"), Locale.getDefault()).format(now).replace(",", ""))
        val power = power(); val net = net(); val m = ActivityManager.MemoryInfo().also { (a.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
        if (facts.size == 4) { facts[0].put(power); facts[1].put(net); facts[2].put(t("%s GB", "%.1f".format(m.availMem / 1e9))); facts[3].put(Calendar.getInstance()[Calendar.DAY_OF_YEAR].toString()) } else facts.firstOrNull()?.put(t("POWER CELL") + " " + power + "  ·  " + net) }
    private fun power(): String { val i = a.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return "—"; val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100); return if (l < 0 || s <= 0) "—" else "${l * 100 / s} %" + if (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) " +" else "" }
    @Suppress("DEPRECATION") private fun net(): String { val c = a.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val k = if (SDK_INT >= 23) c.getNetworkCapabilities(c.activeNetwork)?.let { if (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) 1 else if (it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) 0 else 9 } else c.activeNetworkInfo?.takeIf { it.isConnected }?.type
        return when (k) { null -> t("OFFLINE"); 1 -> "WI-FI"; 0 -> t("MOBILE"); else -> t("ONLINE") } }

    private fun page() { val f = inside ?: return; f.removeAllViews(); list = null; home = null
        if (a.page == Page.HOME) { val all = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }; home = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }; all.addView(ScrollView(a).apply { addView(home); isVerticalScrollBarEnabled = false }, all.lay(-1, 0, 1f))
            val foot = LinearLayout(a); val size = if (wide) 22f else 18f; val high = d(if (wide) 52 else 46)
            foot.addView(Key(a, t("SEARCH APPS"), size, if (wide) p.y else p.r, true) { a.beep("key"); a.show(Page.APPS); seek() }, foot.lay(0, high, 1.9f)); if (wide) foot.addView(Key(a, t("ALL APPS"), size, p.r, true) { a.beep("key"); a.show(Page.APPS) }, foot.lay(0, high, 1f, left = d(10))); all.addView(foot, all.lay(-1, -2, top = d(6)))
            if (!wide) { val s = Say(a, "", 14f, p.s).apply { gravity = Gravity.END }; facts = listOf(s); all.addView(s, all.lay(-1, -2, top = d(6))) }; f.addView(all) }
        else { val all = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            if (a.page == Page.APPS || a.page == Page.PEOPLE) { val i = input(a, p, t("SEARCH")); if (a.page == Page.APPS) i.setText(query) else i.setText(find); i.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable) { if (a.page == Page.APPS) query = s.toString() else find = s.toString(); fill() }; override fun beforeTextChanged(s: CharSequence, x: Int, y: Int, z: Int) {}; override fun onTextChanged(s: CharSequence, x: Int, y: Int, z: Int) {} })
                all.addView(i, all.lay(-1, d(46)).apply { bottomMargin = d(8) }) }
            list = Rows(a); all.addView(list, all.lay(-1, 0, 1f)); f.addView(all) }
        fill() }
    private var find = ""
    private fun seek() = post { fun first(v: View): View? = if (v is android.widget.EditText) v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { first(g.getChildAt(it)) } }
        inside?.let(::first)?.let { it.requestFocus(); (a.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(it, 0) } }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); query = "" }

    /** Puts the present state into the page that stands. */
    fun fill() { val f = a.folder; count?.put(when { f != null -> f.title; a.page == Page.APPS -> t("APPS") + "  " + a.catalog.all.size; a.page == Page.PEOPLE -> t("CONTACTS") + "  " + a.people.size; else -> t(a.page.title) })
        when (a.page) { Page.HOME -> favourites(); Page.APPS -> list?.put(apps()); Page.FOLDERS -> list?.put(if (f == null) folders() else inFolder(f)); Page.AGENDA -> list?.put(agenda()); Page.TASKS -> list?.put(tasks()); Page.PEOPLE -> list?.put(people()); Page.SETUP -> list?.put(a.setup()) } }

    private fun favourites() { val v = home ?: return; v.removeAllViews(); val l = a.layout; val cols = if (wide) if (w >= d(900)) 3 else 2 else 1; val high = d(if (wide) 50 else 44); val gap = d(if (wide) 8 else 6)
        fun head(s: String) = v.addView(Say(a, s, 20f, p.o, true), v.lay(-1, -2, top = d(6)).apply { bottomMargin = d(6) })
        fun rows(n: Int, cols: Int, one: (Int) -> View) { for (r in 0 until (n + cols - 1) / cols) { val row = LinearLayout(a); for (c in 0 until cols) { val i = r * cols + c; row.addView(if (i < n) one(i) else View(a), row.lay(0, high, 1f, left = if (c == 0) 0 else gap)) }; v.addView(row, v.lay(-1, -2).apply { bottomMargin = gap }) } }
        val pins = l.pins.withIndex().filter { it.value != null }
        if (wide) head(t("FAVOURITES")); if (pins.isEmpty()) v.addView(Key(a, t("CHOOSE FAVOURITES"), if (wide) 22f else 18f, p.o, true) { a.beep("key"); a.show(Page.APPS); a.say(t("HOLD AN APP TO MAKE IT A FAVOURITE")) }, v.lay(-1, high))
        else rows(pins.size, cols) { n -> val (i, k) = pins[n]; val gone = a.catalog.ready && a.catalog[k!!] == null; val key = Key(a, a.name(k!!), if (wide) 22f else 18f, if (gone) p.dim else p.pills[i % 6], true) { a.open(k) }; key.setOnLongClickListener { a.beep("open"); a.menu(k); true }; if (gone) key.setTextColor(0xFF9988AA.toInt())
            val e = a.catalog[k]; if (e == null || !a.set.icons) key else FrameLayout(a).apply { addView(key, LayoutParams(-1, -1)); addView(android.widget.ImageView(a).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; a.catalog.icon(e, d(32)) { setImageBitmap(it) } }, LayoutParams(d(32), d(32), Gravity.CENTER_VERTICAL or Gravity.LEFT).apply { leftMargin = d(12) }) } }
        if (l.folders.isNotEmpty()) { if (wide) head(t("FOLDERS")); val some = l.folders.take(if (wide) cols * 2 else 4); rows(some.size, if (wide) cols else 2) { i -> val f = some[i]; val c = listOf(p.l, p.b, p.p)[i % 3]; val open = { a.beep("open"); a.page = Page.FOLDERS; a.folder = f; build() }
            LinearLayout(a).apply { if (wide) addView(Key(a, "", 16f, c, left = true, right = false, press = open).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; isFocusable = false }, lay(d(24), -1)); addView(Key(a, f.title, if (wide) 21f else 17f, c, left = !wide, right = false, press = open).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, lay(0, -1, 1f, left = if (wide) d(4) else 0)); addView(Key(a, f.apps.size.toString(), 16f, c, left = false, right = true, press = open).apply { gravity = Gravity.CENTER; setPadding(0, 0, d(5), 0) }, lay(d(34), -1, left = d(4))) } } }
        val now = System.currentTimeMillis(); val next = a.events.filter { it.to > now }.take(if (wide) 3 else 2); val due = a.tasks.filter { it.due in 1 until midnight(now) + DAY && it.id !in a.ticked }
        if (next.isNotEmpty() || due.isNotEmpty()) { head(t("NEXT")); for (e in next) v.addView(small(whenOf(e, true) + "   " + e.title, if (e.color != 0) e.color else p.b) { a.show(Page.AGENDA) }, v.lay(-1, d(36))); if (due.isNotEmpty()) v.addView(small(t("TASKS DUE: %s", due.size) + "   " + due[0].title, p.r) { a.show(Page.TASKS) }, v.lay(-1, d(36))) } }
    private fun small(s: String, c: Int, press: () -> Unit) = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; addView(View(a).apply { background = shape(c or 0xFF000000.toInt(), 999f, 0f) }, lay(d(16), d(26))); addView(Say(a, s, 18f, p.p), lay(0, -2, 1f, left = d(8))); isFocusable = true; setOnClickListener { a.beep("key"); press() } }

    private fun row(e: Entry, i: Int, press: (() -> Unit)? = null, end: String = "", endPress: (() -> Unit)? = null) = Row(e.label, if (e.work) t("WORK") else "", listOf(p.o, p.l, p.b, p.p)[i % 4], icon = e, end = end, endPress = endPress, hold = { a.menu(e.key) }, press = press ?: { a.open(e.key) })
    private fun apps(): List<Row> { if (!a.catalog.ready) return listOf(Row(t("READING…"), head = true)); val f = search(a.catalog.all, query) { it.label }; if (f.isEmpty()) return listOf(Row(t("NOTHING FOUND"), head = true))
        return f.mapIndexed { i, e -> row(e, i, end = if (e.key in a.layout.pins) t("HOME") else "", endPress = { a.menu(e.key) }) } }
    private fun folders(): List<Row> = a.layout.folders.mapIndexed { i, f -> Row(f.title, f.apps.take(4).joinToString { a.name(it) }, p.pills[i % 6], end = f.apps.size.toString(), hold = { a.folderMenu(f) }) { a.folder = f; a.beep("open"); fill() } } + Row(t("NEW FOLDER"), color = p.y, end = "+", endPress = { a.newFolder() }) { a.newFolder() }
    private fun inFolder(f: Folder): List<Row> = f.apps.mapIndexed { i, k -> a.catalog[k]?.let { row(it, i) } ?: Row(a.name(k), if (a.catalog.ready) t("NOT AVAILABLE NOW") else "", dim = true, hold = { a.menu(k) }) { a.lost(k) } } + Row(t("ADD OR REMOVE APPS"), color = p.y) { a.fillFolder(f) } + Row(t("FOLDER…"), color = p.r) { a.folderMenu(f) }

    private fun midnight(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun pattern(s: String) = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), s), Locale.getDefault())
    private fun clockOf(t: Long) = android.text.format.DateFormat.getTimeFormat(a).format(Date(t))
    private fun dayName(d: Long): String { val n = Math.round((midnight(d) - midnight(System.currentTimeMillis())) / DAY.toDouble()); return when (n) { 0L -> t("TODAY"); 1L -> t("TOMORROW"); -1L -> t("YESTERDAY"); else -> pattern("EEEEdMMMM").format(Date(d)) } }
    private fun whenOf(e: Event, short: Boolean): String { val day = midnight(maxOf(e.from, midnight(System.currentTimeMillis()))); val now = day == midnight(System.currentTimeMillis()); return (if (short && !now) pattern("EEEd").format(Date(day)) + " " else "") + if (e.day || e.from < day) (if (short && !now) "" else t("ALL DAY")) else clockOf(e.from) }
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
