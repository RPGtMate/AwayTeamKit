package tricorder

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/** One measured value of the owner of the phone and when it was measured. */
data class Reading(val name: String, val value: String, val at: Instant)

fun age(at: Instant, now: Instant): String { val m = Duration.between(at, now).toMinutes(); return when { m < 1 -> t("NOW"); m < 60 -> t("%s MIN AGO", m); m < 48 * 60 -> t("%s H AGO", m / 60); else -> t("%s D AGO", m / 1440) } }
/** The "heart rate measurement" of Bluetooth: the first bit says whether the number has one byte or two. */
fun pulseOf(b: ByteArray): Int? = when { b.size < 2 -> null; b[0].toInt() and 1 == 0 -> b[1].toInt() and 255; b.size < 3 -> null; else -> (b[1].toInt() and 255) or ((b[2].toInt() and 255) shl 8) }?.takeIf { it in 20..300 }

/** Reads what watches and rings have left in Health Connect, and a heart rate sensor over Bluetooth. It only reads, and nothing leaves the phone. */
class Health(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("health", 0)
    val available get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    private val client by lazy { HealthConnectClient.getOrCreate(context) }
    var allowed by mutableStateOf(0); private set
    val readings = mutableStateListOf<Reading>()
    /** The heart rate of the last 24 hours. */
    var day by mutableStateOf<List<Float>>(emptyList()); private set
    private var job: Job? = null

    fun refresh() {
        if (!available) return; job?.cancel()
        job = scope.launch {
            val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet()); allowed = granted.count { it in WANTED }
            val out = mutableListOf<Reading>(); val now = Instant.now()
            suspend fun <T : Record> last(type: KClass<T>, days: Long = 29, make: (T) -> Reading?) { if (HealthPermission.getReadPermission(type) in granted) runCatching { client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(now.minus(Duration.ofDays(days)), now), ascendingOrder = false, pageSize = 1)).records.firstOrNull()?.let(make) }.getOrNull()?.let { out += it } }
            last(HeartRateRecord::class) { r -> r.samples.maxByOrNull { it.time }?.let { Reading("HR", "${it.beatsPerMinute} bpm", it.time) } }
            last(BloodPressureRecord::class) { Reading("BP", "${it.systolic.inMillimetersOfMercury.roundToInt()} / ${it.diastolic.inMillimetersOfMercury.roundToInt()}", it.time) }
            last(RespiratoryRateRecord::class) { Reading("RESP", "%.0f /min".format(it.rate), it.time) }
            last(OxygenSaturationRecord::class) { Reading("SpO2", "%.0f %%".format(it.percentage.value), it.time) }
            last(BodyTemperatureRecord::class) { Reading("TEMP", "%.1f °C".format(it.temperature.inCelsius), it.time) }
            last(HeartRateVariabilityRmssdRecord::class) { Reading("HRV", "%.0f ms".format(it.heartRateVariabilityMillis), it.time) }
            last(RestingHeartRateRecord::class) { Reading("REST HR", "${it.beatsPerMinute} bpm", it.time) }
            last(SleepSessionRecord::class) { val d = Duration.between(it.startTime, it.endTime); Reading("SLEEP", "%d:%02d h".format(d.toHours(), d.toMinutes() % 60), it.endTime) }
            if (HealthPermission.getReadPermission(StepsRecord::class) in granted) runCatching { client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant(), now)))[StepsRecord.COUNT_TOTAL] }.getOrNull()?.let { out += Reading("STEPS", "$it", now) }
            val pulses = if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) runCatching { client.readRecords(ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(now.minus(Duration.ofDays(1)), now), ascendingOrder = false, pageSize = 1000)).records.flatMap { it.samples }.sortedBy { it.time } }.getOrDefault(emptyList()) else emptyList()
            day = pulses.chunked((pulses.size / 200).coerceAtLeast(1)) { c -> c.map { it.beatsPerMinute }.average().toFloat() }
            readings.clear(); readings.addAll(out)
        }
    }

    // --- the heart rate sensor
    /** The heart rate right now, or null. */
    var pulse by mutableStateOf<Int?>(null); private set
    val recent = mutableStateListOf<Float>()
    var sensor by mutableStateOf(prefs.getString("name", null)); private set
    var link by mutableStateOf(""); private set
    private val main = Handler(Looper.getMainLooper())
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
    private var gatt: BluetoothGatt? = null
    private var search: ScanCallback? = null
    val mayConnect get() = BLUETOOTH.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    @SuppressLint("MissingPermission") fun find() {
        disconnect(); val scanner = adapter?.takeIf { mayConnect }?.bluetoothLeScanner; if (scanner == null) { link = "BLUETOOTH IS OFF"; return }; link = "SEARCHING"
        val s = object : ScanCallback() { override fun onScanResult(type: Int, r: ScanResult) { main.post { if (search === this) { stopSearch(); val name = r.scanRecord?.deviceName ?: runCatching { r.device.name }.getOrNull() ?: "HEART RATE SENSOR"; prefs.edit().putString("address", r.device.address).putString("name", name).apply(); sensor = name; connect() } } } }
        search = s; scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(HEART)).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), s)
        main.postDelayed({ if (search === s) { stopSearch(); link = "NOTHING FOUND" } }, 20_000)
    }
    @SuppressLint("MissingPermission") private fun stopSearch() { search?.let { s -> runCatching { adapter?.bluetoothLeScanner?.stopScan(s) } }; search = null }
    @SuppressLint("MissingPermission") fun connect() {
        val address = prefs.getString("address", null) ?: return; if (gatt != null || !mayConnect) return; val a = adapter ?: run { link = "BLUETOOTH IS OFF"; return }; link = "CONNECTING"
        gatt = a.getRemoteDevice(address).connectGatt(context, true, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) { if (state == BluetoothProfile.STATE_CONNECTED) g.discoverServices() else main.post { if (gatt === g) { pulse = null; link = "CONNECTING" } } }
            @Suppress("DEPRECATION") override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { val c = g.getService(HEART)?.getCharacteristic(MEASURE) ?: return; g.setCharacteristicNotification(c, true); c.getDescriptor(NOTIFY)?.let { it.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(it) } }
            @Deprecated("up to Android 12") @Suppress("DEPRECATION") override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { if (Build.VERSION.SDK_INT < 33) take(g, c.value ?: return) }
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = take(g, value)
        }, BluetoothDevice.TRANSPORT_LE)
    }
    private fun take(g: BluetoothGatt, value: ByteArray) { val v = pulseOf(value) ?: return; main.post { if (gatt === g) { pulse = v; link = "CONNECTED"; recent += v.toFloat(); if (recent.size > 180) recent.removeAt(0) } } }
    @SuppressLint("MissingPermission") fun disconnect() { stopSearch(); gatt?.let { runCatching { it.disconnect(); it.close() } }; gatt = null; pulse = null; recent.clear(); link = "" }
    fun forget() { disconnect(); sensor = null; prefs.edit().clear().apply() }

    /** For the display: always the same names, and "--" for what nobody has measured. */
    fun rows(all: Boolean): List<Row> {
        val now = Instant.now(); val live = pulse
        return (if (all) NAMES else NAMES.take(5)).map { n -> if (n == "HR" && live != null) Row(n, "$live bpm  " + t("LIVE")) else readings.find { it.name == n }.let { Row(n, if (it == null) "--" else it.value + "  " + (if (n == "STEPS") t("TODAY") else age(it.at, now))) } }
    }
    companion object {
        val NAMES = listOf("HR", "BP", "RESP", "SpO2", "TEMP", "HRV", "REST HR", "SLEEP", "STEPS")
        val WANTED = setOf(HeartRateRecord::class, BloodPressureRecord::class, RespiratoryRateRecord::class, OxygenSaturationRecord::class, BodyTemperatureRecord::class, HeartRateVariabilityRmssdRecord::class, RestingHeartRateRecord::class, SleepSessionRecord::class, StepsRecord::class).map { HealthPermission.getReadPermission(it) }.toSet()
        val BLUETOOTH = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        private val HEART = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb"); private val MEASURE = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb"); private val NOTIFY = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
