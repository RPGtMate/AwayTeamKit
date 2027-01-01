package tricorder

import android.app.Activity
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

/** What this device lets an app do with the lock screen. Since Android 7 it has a wallpaper of its own. Before, it shows that of the home screen, but on Samsung's devices a picture that only Samsung can change; there a page in front of it is the only way. */
fun locks(sdk: Int, maker: String): List<Lock> = when { sdk >= 24 -> listOf(Lock.OFF, Lock.STILL, Lock.MOVING); maker.equals("samsung", true) -> listOf(Lock.OFF, Lock.PAGE); else -> listOf(Lock.OFF, Lock.PAGE, Lock.STILL, Lock.MOVING) }
/** Maker, model and version of Android of this device. */
val device get() = (if (Build.MODEL.startsWith(Build.MANUFACTURER, true)) "" else Build.MANUFACTURER + " ") + "${Build.MODEL}, ANDROID ${Build.VERSION.RELEASE}"

/** Waits for the screen to go off and puts the page in front of the lock screen. Runs on Android 5 and 6 alone, and only while the page is switched on. */
class LockWatch : Service() {
    private val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_SCREEN_OFF || (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).inKeyguardRestrictedInputMode()) show() } }
    override fun onBind(i: Intent?) = null
    override fun onCreate() { super.onCreate(); val set = Settings(this); Words.choice = set.language; Words.start(this); registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) })
        // As a service with a notification Android does not end it; the lowest rank keeps it out of the upper row.
        @Suppress("DEPRECATION") startForeground(1, Notification.Builder(this).setSmallIcon(R.drawable.icon).setPriority(Notification.PRIORITY_MIN).setShowWhen(false).setContentTitle("PADDLauncher").setContentText(t("THE PADD PAGE IS ON")).setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, HomeActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()) }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int { if (!wanted(this)) { stopSelf(); return START_NOT_STICKY }; return START_STICKY }
    override fun onDestroy() { runCatching { unregisterReceiver(screen) }; super.onDestroy() }
    /** Not during a call: the screen goes off at the ear, and the page would cover the call. */
    private fun show() { if (!wanted(this) || (getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode != AudioManager.MODE_NORMAL) return; runCatching { startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) } }
    companion object { fun wanted(c: Context) = SDK_INT < 24 && Settings(c).let { it.lock == Lock.PAGE && !it.broken }
        fun tune(c: Context) { if (SDK_INT < 24) runCatching { val i = Intent(c, LockWatch::class.java); if (wanted(c)) c.startService(i) else c.stopService(i) } } }
}
/** After the device or this app has started anew. */
class LockStart : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) LockWatch.tune(c) } }

/** The panel of the era in front of the lock screen. It opens nothing that is locked: a PIN is asked for by Android as always. */
@Suppress("DEPRECATION") class LockActivity : Activity() {
    private var page: LockPage? = null; private var leaving = false; private val gone = Runnable { finish(); overridePendingTransition(0, 0) }
    /** Android also says "opened" as soon as the screen goes on, if the device has no lock; then the page stays. */
    private var locked = false
    private val news = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { when (i.action) { Intent.ACTION_SCREEN_ON -> locked = guard.inKeyguardRestrictedInputMode(); Intent.ACTION_USER_PRESENT -> if (locked || leaving) gone.run(); else -> page?.invalidate() } } }
    private val guard get() = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    override fun onCreate(saved: Bundle?) { super.onCreate(saved); val set = Settings(this); Words.choice = set.language; Words.start(this); window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        page = runCatching { LockPage(this, set) { open() } }.getOrNull() ?: return finish(); setContentView(page); registerReceiver(news, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_BATTERY_CHANGED) }) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); page?.back() }
    override fun onResume() { super.onResume(); if (!LockWatch.wanted(this)) return gone.run(); leaving = false; page?.removeCallbacks(gone); window.clearFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD); window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED); bars(); page?.run(true) }
    override fun onPause() { page?.run(false); super.onPause() }
    override fun onDestroy() { runCatching { unregisterReceiver(news) }; super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { }
    /** Android's own row goes; its keys below stay, because hiding them brings a hint in front of the page. */
    private fun bars() { window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN) }
    /** Without a PIN Android opens the device together with the page; with one it asks for it now. */
    private fun open() { if (leaving) return; leaving = true; val pin = guard.isKeyguardSecure; window.addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD); if (pin) window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED); page?.postDelayed(gone, if (pin) 400L else 250L) }
}

/** Draws the panel with time, date and battery. A swipe anywhere or a press on the key opens. */
@android.annotation.SuppressLint("ViewConstructor", "ClickableViewAccessibility") class LockPage(private val a: Activity, private val set: Settings, private val open: () -> Unit) : View(a) {
    private var scene: Scene? = null; private var era = set.shown; private var on = false; private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private var x0 = 0f; private var y0 = 0f
    private val step = object : Runnable { override fun run() { removeCallbacks(this); if (!on) return; invalidate(); val rest = (a.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode; if (!rest) postDelayed(this, 250) } }
    init { setBackgroundColor(Color.BLACK); contentDescription = t("UNLOCK"); setOnClickListener { open() } }
    fun run(now: Boolean) { on = now; if (now) { if (era != set.shown) { era = set.shown; scene = null }; back(); step.run() } else removeCallbacks(step) }
    fun back() { translationX = 0f; translationY = 0f }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { scene = null }
    override fun onTouchEvent(e: MotionEvent): Boolean { val dx = e.rawX - x0; val dy = e.rawY - y0; val far = hypot(dx, dy)
        when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY }; MotionEvent.ACTION_MOVE -> { translationX = dx; translationY = dy }
            MotionEvent.ACTION_UP -> if (far > minOf(width, height) * .25f) open() else { back(); if (far < a.dp(12) && scene?.foot?.contains(e.x, e.y) == true) performClick() }; MotionEvent.ACTION_CANCEL -> back() }; return true }
    private fun put(g: Canvas, s: String, r: RectF, size: Float, c: Int, low: Float) { paint.typeface = Faces.of(a, s, true); paint.textSize = size; val k = paint.measureText(s); if (k > r.width()) paint.textSize = size * r.width() / k; paint.color = c; paint.textAlign = Paint.Align.RIGHT; g.drawText(s, r.right, low, paint) }
    override fun onDraw(g: Canvas) { if (width == 0) return; val s = scene ?: Scene(a, width, height, era, true).also { scene = it }; val p = PALETTES.getValue(era); s.draw(g, SystemClock.elapsedRealtime() / 250); val now = Date(); val r = s.clock; val small = r.height() * .2f
        val b = a.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)); val full = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val of = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100; val fed = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val day = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), Locale.getDefault()).format(now).uppercase() + if (full < 0 || of <= 0) "" else "  ·  ${full * 100 / of} %" + if (fed) " +" else ""
        put(g, android.text.format.DateFormat.getTimeFormat(a).format(now).replace(Regex("\\s?[AaPp]\\.?[Mm]\\.?"), ""), r, r.height() * .78f, p.p, r.top + r.height() * .68f); put(g, day, r, small, p.o, r.bottom - small * .15f)
        val f = s.foot; paint.color = p.b; g.drawRoundRect(f, if (p.skin == Skin.LCARS) f.height() / 2 else f.height() / 8, if (p.skin == Skin.LCARS) f.height() / 2 else f.height() / 8, paint); put(g, t("UNLOCK"), RectF(f).apply { inset(f.height() * .5f, 0f) }, f.height() * .5f, Color.BLACK, f.centerY() + f.height() * .2f) }
}
