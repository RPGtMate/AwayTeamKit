package tricorder

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Keeps the connection of a game while the screen is off or another app is used, and wakes the device for what happens there. */
class Watch : Service() {
    private var cpu: PowerManager.WakeLock? = null; private var wifi: WifiManager.WifiLock? = null
    override fun onBind(i: Intent?): IBinder? = null
    @SuppressLint("WakelockTimeout") @Suppress("DEPRECATION")
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val name = i?.getStringExtra("name").orEmpty(); val n = NotificationCompat.Builder(this, QUIET).setSmallIcon(R.drawable.note).setContentTitle(t("Game is running")).setContentText(if (name.isEmpty()) "" else t("%s is connected. Alerts can wake this device.", name)).setOngoing(true).setContentIntent(open(this)).setPriority(NotificationCompat.PRIORITY_LOW).build()
        // Android may refuse it in the background; the game then lives only as long as Android lets it.
        if (runCatching { ServiceCompat.startForeground(this, RUNNING, n, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0) }.isFailure || game == null) { stopSelf(); return START_NOT_STICKY }
        if (cpu == null) cpu = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "awayteamkit:game").apply { setReferenceCounted(false); acquire() }
        if (wifi == null) wifi = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "awayteamkit:game").apply { setReferenceCounted(false); runCatching { acquire() } }
        return START_NOT_STICKY
    }
    override fun onDestroy() { cpu?.let { if (it.isHeld) it.release() }; wifi?.let { if (it.isHeld) runCatching { it.release() } }; super.onDestroy() }

    companion object {
        private const val QUIET = "game"; private const val LOUD = "alerts"; private const val MUTE = "alerts-mute"; private const val RUNNING = 1; private const val CALL = 2
        internal var model: Model? = null; internal var desk: Desk? = null; private val game get() = desk?.game
        /** What the sleeping device has missed; the newest last. */
        internal val news = mutableStateListOf<String>()
        /** The page over the lock is being looked at. */
        internal var seen = false
        /** The newest of these pages; an older one that ends must not silence it. */
        internal var page: CallActivity? = null
        private var told: String? = null
        private fun manager(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        internal fun open(c: Context): PendingIntent = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java).putExtra(Joint.PAGE, "GAME"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        /** Started and stopped with the game. Only from the front may it be started. */
        fun follow(c: Context, g: Game) { val name = if (g.on || g.role == Role.JOINING) g.table?.name ?: "" else null; if (name == told) return; told = name
            if (name == null) { c.stopService(Intent(c, Watch::class.java)); rest(c); return }; channels(c); runCatching { ContextCompat.startForegroundService(c, Intent(c, Watch::class.java).putExtra("name", name)) }.onFailure { told = null } }
        private fun channels(c: Context) { if (Build.VERSION.SDK_INT < 26) return; val m = manager(c)
            m.createNotificationChannel(NotificationChannel(QUIET, t("Game"), NotificationManager.IMPORTANCE_LOW)); m.createNotificationChannel(NotificationChannel(LOUD, t("Game alerts"), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
            m.createNotificationChannel(NotificationChannel(MUTE, t("Game alerts without sound"), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); setSound(null, null); lockscreenVisibility = Notification.VISIBILITY_PUBLIC }) }
        /** May Android show something over the lock and switch the screen on? */
        fun may(c: Context) = androidx.core.app.NotificationManagerCompat.from(c).areNotificationsEnabled() && (Build.VERSION.SDK_INT < 34 || manager(c).canUseFullScreenIntent())
        fun allow(c: Context) { val app = Uri.parse("package:" + c.packageName); val i = if (!androidx.core.app.NotificationManagerCompat.from(c).areNotificationsEnabled()) (if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName) else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) else if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app) else return; runCatching { c.startActivity(i) } }
        fun missing(c: Context) = if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()

        /** Something happened while nobody looks at the app. */
        @Suppress("DEPRECATION") fun wake(c: Context, what: String, alert: Boolean, loud: Boolean) { if (!alert) { news += what; while (news.size > 5) news.removeAt(0) }; if (seen) return; channels(c)
            val page = PendingIntent.getActivity(c, 2, Intent(c, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE); val m = manager(c); m.cancel(CALL)
            runCatching { m.notify(CALL, NotificationCompat.Builder(c, if (loud) LOUD else MUTE).setSmallIcon(R.drawable.note).setContentTitle(what).setContentText(game?.table?.name).setContentIntent(open(c)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setDefaults(if (loud) NotificationCompat.DEFAULT_ALL else NotificationCompat.DEFAULT_VIBRATE).setFullScreenIntent(page, true).build()) }
            val p = c.getSystemService(Context.POWER_SERVICE) as PowerManager; val dark = !p.isInteractive || (c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
            // Up to Android 9 a page may be opened directly. The lock page of PADDLauncher comes up together with the screen: once more, above it, and anew, because Android 5 leaves an open one below.
            if (dark && Build.VERSION.SDK_INT < 29) for (ms in longArrayOf(900, 2200)) android.os.Handler(c.mainLooper).postDelayed({ if (!seen && (news.isNotEmpty() || game?.table?.alert?.isNotEmpty() == true)) runCatching { c.startActivity(Intent(c, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) } }, ms)
            if (!p.isInteractive) runCatching { p.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "awayteamkit:call").acquire(8000) } }
        /** Somebody looks at the app now, or the game is over. */
        fun rest(c: Context) { news.clear(); manager(c).cancel(CALL) }
        fun calm(c: Context) = manager(c).cancel(CALL)
    }
}

/** Over the lock of the device: only the alert and what is new. Everything else of the app stays behind the lock. */
class CallActivity : ComponentActivity() {
    private var done by mutableStateOf(false)
    @Suppress("DEPRECATION") override fun onCreate(saved: Bundle?) { super.onCreate(saved)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) } else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        Watch.page = this; val m = Watch.model; val d = Watch.desk; if (m == null || d == null) { finish(); return }
        setContent { val g = d.game; val alert = g.table?.alert?.takeIf { g.on && it.isNotEmpty() }?.let { a -> Alert.entries.firstOrNull { it.name == a } }; val plain = LOOKS.getValue(m.era); val look = alert?.look?.on(plain) ?: plain
            LaunchedEffect(alert, g.on, Watch.news.size) { if (alert == null && Watch.news.isEmpty() || !g.on && Watch.news.isEmpty()) finish() }
            // An alert keeps the screen on; news lets it sleep again.
            LaunchedEffect(alert) { if (alert != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            if (!done) DisposableEffect(alert, m.era, g.loud) { val sounds = g.loud && alert?.let(m::siren) ?: false; onDispose { if (sounds && Watch.page === this@CallActivity) m.silence() } }
            CompositionLocalProvider(LocalLook provides look) { Column(Modifier.fillMaxSize().background(Color.Black).pulse(alert, m.calm).systemBarsPadding().padding(20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Say(g.table?.name ?: "", 18.sp, look.title); Spacer(Modifier.weight(1f))
                if (alert != null) { Say(t(alert.name(m.era)), 44.sp, alert.color, lines = 2); g.table?.by?.takeIf { it.isNotEmpty() }?.let { Say(it, 22.sp, look.text) } }
                for (s in Watch.news) Say(s, 22.sp, look.text, lines = 3)
                Spacer(Modifier.weight(1f)); val key = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(54.dp)
                if (alert != null) Pill("STAND DOWN", Color.White, key) { d.call(null); if (Watch.news.isEmpty()) leave() }
                Pill("OPEN", look.a, key) { enter() }
                Pill("CLOSE", look.c, key) { leave() } } } } }
    /** The app itself only opens after the device is unlocked. */
    private fun enter() { val go = { leave(); startActivity(Intent(this, MainActivity::class.java).putExtra(Joint.PAGE, "GAME")) }; val k = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT >= 26 && k.isKeyguardLocked) k.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() { go() } }) else go() }
    private fun leave() { done = true; Watch.rest(this); finish() }
    override fun onResume() { super.onResume(); Watch.seen = true; Watch.calm(this) }
    override fun onPause() { if (Watch.page === this) Watch.seen = false; super.onPause() }
    override fun onDestroy() { super.onDestroy(); if (Watch.page === this) Watch.page = null }
}
