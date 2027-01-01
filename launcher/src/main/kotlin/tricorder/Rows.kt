package tricorder

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView

/** One line of a list: a cap in colour, a text with a smaller one, and a key at the end. Without a [press] and with [head] it is a heading. */
class Row(val text: String, val sub: String = "", val color: Int = 0, val head: Boolean = false, val end: String = "", val endColor: Int = 0, val dim: Boolean = false, val icon: Entry? = null, val hold: (() -> Unit)? = null, val endPress: (() -> Unit)? = null, val press: (() -> Unit)? = null)

@SuppressLint("ViewConstructor") class Rows(private val a: HomeActivity) : ListView(a) {
    /** Beside each other where there is room; a heading goes over the whole width. */
    private var lines: List<List<Row>> = emptyList(); var columns = 1
    private val own = object : BaseAdapter() {
        override fun getCount() = lines.size; override fun getItem(i: Int) = lines[i]; override fun getItemId(i: Int) = i.toLong(); override fun areAllItemsEnabled() = false; override fun isEnabled(i: Int) = false
        override fun getView(i: Int, old: View?, parent: ViewGroup): View = lines[i].let { l -> if (columns == 1 || l[0].head) line(l[0]) else LinearLayout(a).apply { for (c in 0 until columns) addView(l.getOrNull(c)?.let(::line) ?: View(a), lay(0, -2, 1f, left = if (c == 0) 0 else a.dp(14))) } } }
    init { divider = null; dividerHeight = 0; selector = ColorDrawable(0); isVerticalScrollBarEnabled = true; itemsCanFocus = true; cacheColorHint = 0; adapter = own }
    fun put(l: List<Row>) { val out = ArrayList<List<Row>>(); var row = ArrayList<Row>(); for (r in l) { if (r.head || row.size == columns) { if (row.isNotEmpty()) out += row; row = ArrayList() }; if (r.head) out += listOf(r) else row += r }; if (row.isNotEmpty()) out += row; lines = out; own.notifyDataSetChanged() }
    /** Done when the list is pulled down at its upper end; null: it cannot be pulled. */
    var pull: (() -> Unit)? = null; private var from = -1f; private var way = 0f; private val far = a.dp(64).toFloat(); private val ink = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val top get() = firstVisiblePosition == 0 && (getChildAt(0)?.top ?: 0) >= paddingTop
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean { if (pull != null && !a.asking) when (e.actionMasked) {
        android.view.MotionEvent.ACTION_DOWN -> from = if (top) e.y else -1f
        // Half the way of the finger, so that it feels like a spring.
        android.view.MotionEvent.ACTION_MOVE -> { if (!top) from = -1f else if (from < 0) from = e.y; val was = way; way = if (from < 0) 0f else ((e.y - from) / 2 - a.dp(8)).coerceIn(0f, far * 1.4f); if (was < far && way >= far) a.beep("key"); if (was != way) invalidate() }
        android.view.MotionEvent.ACTION_UP -> { val go = way >= far; rest(); if (go) pull?.invoke() }
        android.view.MotionEvent.ACTION_CANCEL, android.view.MotionEvent.ACTION_POINTER_DOWN -> rest() }; return super.dispatchTouchEvent(e) }
    private fun rest() { from = -1f; way = 0f; invalidate() }
    override fun dispatchDraw(g: android.graphics.Canvas) { val down = if (pull == null) 0f else if (a.asking) a.dp(34).toFloat() else way; if (down <= 0) return super.dispatchDraw(g)
        if (down > a.dp(16)) { val s = t(if (a.asking) "CHECKING…" else if (way >= far) "RELEASE TO CHECK FOR UPDATES" else "PULL TO CHECK FOR UPDATES"); ink.typeface = Faces.of(a, s, true); ink.textSize = a.dp(17).toFloat(); ink.color = if (a.asking || way >= far) a.look.o else a.look.s; ink.textAlign = android.graphics.Paint.Align.CENTER; g.drawText(s, width / 2f, down / 2 + ink.textSize * .36f, ink) }
        g.save(); g.translate(0f, down); super.dispatchDraw(g); g.restore() }
    init { overScrollMode = OVER_SCROLL_NEVER }
    /** To the first name with one of these letters. */
    fun go(from: Char) { val sort = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }; val i = lines.indexOfFirst { l -> l.any { !it.head && sort.compare(it.text.take(1), from.toString()) >= 0 } }; if (i >= 0) setSelection(i) }
    private fun line(r: Row): View { val c = a; val p = a.look
        if (r.head) return Say(c, r.text, 20f, p.o, true, 3).apply { setPadding(0, c.dp(12), 0, c.dp(5)) }
        val box = LinearLayout(c).apply { setPadding(0, 0, 0, c.dp(5)); minimumHeight = c.dp(49); gravity = Gravity.CENTER_VERTICAL }
        box.addView(View(c).apply { background = c.shape(if (r.dim) p.dim else r.color, 999f, 0f) }, box.lay(c.dp(22), c.dp(44)))
        val mid = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(c.dp(9), c.dp(2), c.dp(6), c.dp(2)); minimumHeight = c.dp(44)
            addView(Say(c, r.text, 21f, if (r.dim) 0xFF9988AA.toInt() else p.p, lines = 2)); if (r.sub.isNotEmpty()) addView(Say(c, r.sub, 14f, p.s, lines = 6), lay(-2, -2, top = c.dp(3)))
            if (r.press != null) { isFocusable = true; background = android.graphics.drawable.StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(0xFF333344.toInt())); addState(intArrayOf(android.R.attr.state_focused), ColorDrawable(0xFF333344.toInt())) }; setOnClickListener { a.beep("key"); r.press.invoke() } }
            if (r.hold != null) setOnLongClickListener { a.beep("open"); r.hold.invoke(); true } }
        if (r.icon != null && a.set.icons) box.addView(ImageView(c).apply { a.catalog.icon(r.icon, c.dp(34)) { setImageBitmap(it) } }, box.lay(c.dp(34), c.dp(34), left = c.dp(8)))
        box.addView(mid, box.lay(0, -2, 1f))
        if (r.end.isNotEmpty()) box.addView(Key(c, r.end, 15f, if (r.endColor == 0) p.y else r.endColor, true, press = (r.endPress ?: r.press)?.let { e -> { a.beep("key"); e() } }).apply { gravity = Gravity.CENTER; setPadding(c.dp(12), 0, c.dp(12), 0); minWidth = c.dp(64) }, box.lay(-2, c.dp(44)).apply { rightMargin = c.dp(2) })
        return box }
}

/** Questions in the look of the panel. */
@SuppressLint("ViewConstructor") class Panel(private val a: Activity, private val p: Palette, title: String, about: String = "") : Dialog(a, android.R.style.Theme_Black_NoTitleBar) {
    /** The own upper row stays as it is while a question is open. */
    override fun onStart() { super.onStart(); (a as? HomeActivity)?.let { h -> if (h.wall || h.set.roof) window?.let(h::bars) } }
    private val list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }; private var n = 0; var field: EditText? = null
    init { requestWindowFeature(Window.FEATURE_NO_TITLE); window?.apply { setBackgroundDrawable(ColorDrawable(0xCC000000.toInt())); clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN); setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
        val d = a::dp; val frame = LinearLayout(a).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR; background = GradientDrawable().apply { setColor(p.back); setStroke(d(3), if (p.skin == Skin.LCARS) p.o else mix(p.skin.hull, Color.WHITE, .45f)); cornerRadius = d(if (p.skin == Skin.LCARS) 26 else 8).toFloat() }; orientation = LinearLayout.VERTICAL; setPadding(d(18), d(16), d(18), d(16)) }
        frame.addView(Say(a, title, 26f, p.o, true, 3)); if (about.isNotEmpty()) frame.addView(ScrollView(a).apply { addView(Say(a, about, 17f, p.p, lines = 200, upper = false).apply { setLineSpacing(0f, 1.15f) }) }, frame.lay(-1, -2, if (about.length > 300) 1f else 0f, top = d(10)))
        frame.addView(ScrollView(a).apply { addView(list) }, frame.lay(-1, -2, if (about.length > 300) 0f else 1f, top = d(12)))
        val out = Board(a); val m = a.resources.displayMetrics; val w = minOf(m.widthPixels - d(24), maxOf(d(520), (m.widthPixels * .5f).toInt()).coerceAtMost((560 * m.density).toInt())); out.addView(frame, android.widget.FrameLayout.LayoutParams(w, -2, Gravity.CENTER).apply { topMargin = d(12); bottomMargin = d(12) }); out.fitsSystemWindows = true; out.setOnClickListener { cancel() }; frame.isClickable = true; setContentView(out) }
    /** A line to type in. */
    fun ask(hint: String, text: String = "", secret: Boolean = false, web: Boolean = false): EditText = input(a, p, hint).also { it.setText(text); if (web) it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; if (secret) it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; list.addView(it, list.lay(-1, a.dp(50), top = a.dp(6))); val at = list.childCount; it.setOnEditorActionListener { _, n, k -> if ((n == EditorInfo.IME_ACTION_DONE || k?.action == android.view.KeyEvent.ACTION_DOWN) && list.getChildAt(at) is Key) { list.getChildAt(at).performClick(); true } else false }; if (field == null) field = it }
    fun key(s: String, color: Int = p.pills[n % p.pills.size], stay: Boolean = false, press: () -> Unit = {}): Panel { n++; list.addView(Key(a, s, 19f, color, true) { (a as? HomeActivity)?.beep("key"); if (!stay) dismiss(); press() }.apply { maxLines = 2 }, list.lay(-1, -2, top = a.dp(7)).apply { }); list.getChildAt(list.childCount - 1).minimumHeight = a.dp(48); return this }
    /** A bar to draw: [set] gives back what it has become. */
    fun level(name: String, color: Int, max: Int, at: Int, least: Int = 0, set: (Int) -> Int): Panel { val head = Say(a, "", 17f, p.p); val say = { k: Int -> head.put("$name   $k / $max") }; say(at); list.addView(head, list.lay(-1, -2, top = a.dp(12)))
        list.addView(Level(a, color, p.skin, max, at, least) { k -> set(k).also(say) }.apply { contentDescription = name }, list.lay(-1, a.dp(44), top = a.dp(4))); return this }
    override fun dismiss() { field?.let { a.quiet(it) }; super.dismiss() }
    fun shut(s: String = t("CLOSE")) = key(s, p.r).also { show() }
}
/** As many pieces as there are steps, lit up to the one that is set. Keys and screen readers work as with every bar of Android. */
@SuppressLint("ViewConstructor", "AppCompatCustomView") class Level(c: android.content.Context, private val color: Int, private val skin: Skin, max: Int, at: Int, private val least: Int, private val put: (Int) -> Int) : android.widget.SeekBar(c) { private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    init { this.max = max; progress = at; background = null; setPadding(0, 0, 0, 0); layoutDirection = View.LAYOUT_DIRECTION_LTR; thumb = null; progressDrawable = null; splitTrack = false
        setOnSeekBarChangeListener(object : OnSeekBarChangeListener { override fun onProgressChanged(b: android.widget.SeekBar, k: Int, user: Boolean) { if (user) { val now = put(maxOf(k, least)); if (now != k) progress = now }; invalidate() }; override fun onStartTrackingTouch(b: android.widget.SeekBar) {}; override fun onStopTrackingTouch(b: android.widget.SeekBar) {} }) }
    override fun onDraw(g: android.graphics.Canvas) { val u = context.unit; val n = max; val gap = if (n > 20) 2 * u else 3 * u; val k = (width - (n - 1) * gap) / n; val r = if (skin == Skin.LCARS) 0f else 2 * u; val top = 6 * u; val low = height - 6 * u
        for (i in 0 until n) { paint.color = if (i < progress) color else mix(color, Color.BLACK, .78f); val x = i * (k + gap); g.drawRoundRect(x, top, x + k, low, r, r, paint) }
        if (isFocused) { paint.color = Color.WHITE; g.drawRect(0f, height - 3 * u, width.toFloat(), height.toFloat(), paint) } } }
/** Closes the keyboard. */
fun Activity.quiet(v: View) { (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0) }
fun input(a: Activity, p: Palette, hintText: String) = EditText(a).apply { typeface = Faces.of(a, hintText, false); setTextColor(p.p); setHintTextColor(p.s); hint = hintText; setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, a.dp(19).toFloat()); setSingleLine(); imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_FULLSCREEN; inputType = InputType.TYPE_CLASS_TEXT
    background = GradientDrawable().apply { setStroke(a.dp(3), p.s); cornerRadius = if (p.skin == Skin.LCARS) 999f else a.dp(5).toFloat() }; setPadding(a.dp(20), 0, a.dp(20), 0) }
