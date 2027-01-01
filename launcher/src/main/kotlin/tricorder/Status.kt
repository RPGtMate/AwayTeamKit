package tricorder

import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.telephony.TelephonyManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What the frame can show around the page. Four of them are chosen by the user. */
enum class Readout(val title: String) { POWER("POWER CELL"), LINK("SUBSPACE LINK"), ALARM("NEXT ALARM"), STARDATE("STARDATE"), TIME("TIME"), DATE("DATE"), PLACE("LOCATION"), SUN("SUNRISE, SUNSET"), POSITION("POSITION"), HEAT("CELL TEMPERATURE"), MEMORY("MEMORY FREE"), STORAGE("STORAGE FREE"), CARRIER("MOBILE NETWORK"), LIGHT("LIGHT"), AIR("AIR PRESSURE"), UPTIME("RUNNING FOR"), DAY("DAY OF YEAR")
    ; /** Only to be had with the position. */ val located get() = this == SUN || this == POSITION }

/** Reads the state of the device. Nothing of it is stored or leaves the device. */
@Suppress("DEPRECATION") class Status(private val a: HomeActivity) : SensorEventListener, LocationListener {
    companion object { const val FINE = android.Manifest.permission.ACCESS_FINE_LOCATION; const val COARSE = android.Manifest.permission.ACCESS_COARSE_LOCATION }
    private fun <T> service(n: String) = a.applicationContext.getSystemService(n) as? T
    private val sensors = service<SensorManager>(Context.SENSOR_SERVICE); private val places = service<LocationManager>(Context.LOCATION_SERVICE); private val wifi = service<WifiManager>(Context.WIFI_SERVICE); private val camera = service<CameraManager>(Context.CAMERA_SERVICE)
    private var light = Float.NaN; private var air = Float.NaN; private var heard = false
    private fun sensor(r: Readout) = sensors?.getDefaultSensor(if (r == Readout.LIGHT) Sensor.TYPE_LIGHT else Sensor.TYPE_PRESSURE)
    fun has(r: Readout) = when (r) { Readout.LIGHT, Readout.AIR -> sensor(r) != null; Readout.CARRIER -> service<TelephonyManager>(Context.TELEPHONY_SERVICE)?.let { it.phoneType != TelephonyManager.PHONE_TYPE_NONE } == true; else -> true }

    // --- sensors: only while the panel is seen and something shows them
    fun listen(on: Boolean) { if (on == heard) return; heard = on; if (on) for (r in listOf(Readout.LIGHT, Readout.AIR)) sensor(r)?.let { sensors?.registerListener(this, it, 1_000_000) } else sensors?.unregisterListener(this) }
    override fun onSensorChanged(e: SensorEvent) { if (e.sensor.type == Sensor.TYPE_LIGHT) light = e.values[0] else air = e.values[0] }
    override fun onAccuracyChanged(s: Sensor?, n: Int) = Unit

    // --- position
    var fix: Location? = null; private set
    val may get() = a.local.may(FINE) || a.local.may(COARSE)
    val switchedOn get() = places != null && runCatching { if (SDK_INT >= 28) places!!.isLocationEnabled else Settings.Secure.getInt(a.contentResolver, Settings.Secure.LOCATION_MODE) != 0 }.getOrDefault(false)
    private fun age(l: Location) = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000
    /** Not older than [limit]. */
    fun near(limit: Long = 15 * 60000): Fix? = fix?.takeIf { age(it) < limit }?.let { Fix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else 1000f) }
    private var waiting: ((Location?) -> Unit)? = null; private var tried = -1L
    private val giveUp = Runnable { end(fix?.takeIf { age(it) < 2 * 60000 }) }
    private fun end(l: Location?) { val w = waiting; stop(); w?.invoke(l) }
    /** Takes what other apps have already found, and looks itself only when that is old. */
    @android.annotation.SuppressLint("MissingPermission") fun locate(fresh: Boolean = false, then: ((Location?) -> Unit)? = null) { val places = this.places; if (!may || places == null || !switchedOn) { then?.invoke(null); return }
        runCatching { places.getProviders(true).mapNotNull { places.getLastKnownLocation(it) }.minByOrNull(::age) }.getOrNull()?.let { l -> if (fix.let { it == null || age(l) < age(it) }) fix = l }
        if (!fresh && (near(5 * 60000) != null || tried >= 0 && SystemClock.elapsedRealtime() - tried < 5 * 60000)) { then?.invoke(fix); return }; tried = SystemClock.elapsedRealtime(); if (then != null) waiting = then
        var n = 0; val fine = a.local.may(FINE); for (p in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)) if ((fine || p == LocationManager.NETWORK_PROVIDER || SDK_INT >= 31) && p in places.allProviders && places.isProviderEnabled(p)) runCatching { places.requestLocationUpdates(p, 1000, 0f, this, a.mainLooper); n++ }
        a.main.removeCallbacks(giveUp); a.main.postDelayed(giveUp, if (n == 0) 0 else if (fresh) 25000 else 20000) }
    /** Who waited for a position waits no longer: the next one may be that of another place. */
    fun stop() { waiting = null; a.main.removeCallbacks(giveUp); runCatching { places?.removeUpdates(this) } }
    override fun onLocationChanged(l: Location) { fix = l; if (!l.hasAccuracy() || l.accuracy < 150) end(l); a.moved() }
    @Deprecated("") override fun onStatusChanged(p: String?, n: Int, b: Bundle?) = Unit; override fun onProviderEnabled(p: String) = Unit; override fun onProviderDisabled(p: String) = Unit

    // --- network
    /** The name of the Wi-Fi; Android gives it only with the permission for the position. */
    fun ssid(): String? = if (kind() != 1) null else runCatching { wifi?.connectionInfo?.ssid?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" && it != "0x" } }.getOrNull()
    private fun kind(): Int? { val c = service<ConnectivityManager>(Context.CONNECTIVITY_SERVICE)!!
        // Through a VPN the connection below it is still named.
        if (SDK_INT < 23) return c.activeNetworkInfo?.takeIf { it.isConnected }?.type
        val k = c.getNetworkCapabilities(c.activeNetwork) ?: return null; return if (k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) 1 else if (k.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) 0 else 9 }
    /** In a word, for the upper row. */
    fun net() = when (kind()) { null -> t("OFFLINE"); 1 -> "WI-FI"; 0 -> t("MOBILE"); else -> t("ONLINE") }
    private fun link() = when (kind()) { null -> t("OFFLINE"); 1 -> (ssid() ?: "WI-FI") + (runCatching { wifi?.connectionInfo?.rssi }.getOrNull()?.takeIf { it > -127 }?.let { "  " + WifiManager.calculateSignalLevel(it, 5) * 25 + " %" } ?: ""); 0 -> t("MOBILE"); else -> t("ONLINE") }

    private fun battery() = a.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    private fun clock(t: Long) = android.text.format.DateFormat.getTimeFormat(a).format(Date(t))
    private fun size(b: Long) = t("%s GB", "%.1f".format(b / 1e9))
    fun value(r: Readout): String = when (r) {
        Readout.POWER -> battery().let { i -> val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val s = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100; if (l < 0 || s <= 0) "—" else "${l * 100 / s} %" + if (i!!.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) " +" else "" }
        Readout.HEAT -> battery()?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it != 0 }?.let { "%.1f °C".format(it / 10f) } ?: "—"
        Readout.LINK -> link()
        Readout.ALARM -> service<AlarmManager>(Context.ALARM_SERVICE)?.nextAlarmClock?.triggerTime?.let { (if (it - System.currentTimeMillis() > 86400000L) SimpleDateFormat("EEE ", Locale.getDefault()).format(Date(it)) else "") + clock(it) } ?: t("NONE")
        Readout.STARDATE -> { val c = Calendar.getInstance(); val part = (c[Calendar.HOUR_OF_DAY] * 3600 + c[Calendar.MINUTE] * 60) / 86400f
            "%.1f".format(Locale.ROOT, if (a.era.console) stardateOld((c.timeInMillis + c.timeZone.getOffset(c.timeInMillis)) / 86400000, part) else stardate(c[Calendar.YEAR], c[Calendar.DAY_OF_YEAR], c.getActualMaximum(Calendar.DAY_OF_YEAR), part)) }
        Readout.TIME -> clock(System.currentTimeMillis())
        Readout.DATE -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(Date())
        Readout.PLACE -> a.here?.let(a::nameOf) ?: t("UNKNOWN SECTOR")
        Readout.SUN -> near(DAY)?.let { f -> val c = Calendar.getInstance(); val s = sun(f, c[Calendar.DAY_OF_YEAR]) ?: return@let "—"; val noon = (c.timeInMillis + c.timeZone.getOffset(c.timeInMillis)) / DAY * DAY; clock(noon + (s.first * 60000).toLong()) + " – " + clock(noon + (s.second * 60000).toLong()) } ?: missing()
        Readout.POSITION -> near(DAY)?.let { "%.3f  %.3f".format(Locale.ROOT, it.lat, it.lon) } ?: missing()
        Readout.MEMORY -> size(ActivityManager.MemoryInfo().also { service<ActivityManager>(Context.ACTIVITY_SERVICE)!!.getMemoryInfo(it) }.availMem)
        Readout.STORAGE -> runCatching { size(StatFs(Environment.getDataDirectory().path).availableBytes) }.getOrDefault("—")
        Readout.CARRIER -> service<TelephonyManager>(Context.TELEPHONY_SERVICE)?.networkOperatorName?.takeIf { it.isNotBlank() } ?: t("NONE")
        Readout.LIGHT -> if (light.isNaN()) "—" else "%.0f lx".format(light); Readout.AIR -> if (air.isNaN()) "—" else "%.0f hPa".format(air)
        Readout.UPTIME -> (SystemClock.elapsedRealtime() / 60000).let { m -> if (m >= 1440) t("%s D", m / 1440) + " " + t("%s H", m / 60 % 24) else t("%s H", m / 60) + " " + t("%s MIN", m % 60) }
        Readout.DAY -> Calendar.getInstance()[Calendar.DAY_OF_YEAR].toString() }
    private val DAY = 86400000L
    private fun missing() = t(if (!may) "NOT ALLOWED" else if (!switchedOn) "SWITCHED OFF" else "SEARCHING…")
    /** The page of the device that belongs to it. */
    fun page(r: Readout): Intent? = when (r) { Readout.POWER, Readout.HEAT -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY); Readout.LINK -> Intent(Settings.ACTION_WIFI_SETTINGS); Readout.ALARM, Readout.TIME -> Intent(AlarmClock.ACTION_SHOW_ALARMS); Readout.STORAGE -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS); Readout.CARRIER -> Intent(Settings.ACTION_WIRELESS_SETTINGS); Readout.LIGHT -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
        Readout.POSITION, Readout.SUN -> near(DAY)?.let { Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:${it.lat},${it.lon}")) } ?: Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS); else -> null }

    // --- the lamp of the camera
    private val lamp by lazy { if (SDK_INT < 23) null else runCatching { camera?.cameraIdList?.firstOrNull { camera.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrNull() }
    val hasTorch get() = lamp != null; var torch = false; private set
    fun torch(on: Boolean): Boolean = SDK_INT >= 23 && lamp != null && runCatching { camera!!.setTorchMode(lamp!!, on); torch = on; if (seen == null) seen = LampWatch { if (torch != it) { torch = it; a.rebuild() } }.also { w -> camera.registerTorchCallback(w.on(lamp!!), a.main) } }.isSuccess
    /** Another app may put the lamp out, or on. */
    private var seen: LampWatch? = null
    fun close() { if (SDK_INT >= 23) seen?.let { camera?.unregisterTorchCallback(it.back!!) } }
}
@android.annotation.TargetApi(23) private class LampWatch(private val told: (Boolean) -> Unit) { var back: CameraManager.TorchCallback? = null
    fun on(lamp: String) = object : CameraManager.TorchCallback() { override fun onTorchModeChanged(id: String, on: Boolean) { if (id == lamp) told(on) }; override fun onTorchModeUnavailable(id: String) { if (id == lamp) told(false) } }.also { back = it } }
