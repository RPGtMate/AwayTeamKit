package tricorder

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

enum class View { DEVICE, FULL, PADD }
/** The setup, divided as that of the launcher: there its parts take the place of the keys at the left. */
enum class Part(val title: String, val about: String) { LOOK("LOOK", "LANGUAGE, ERA"), DEVICE("TRICORDER", "MODEL, KIND, SCAN KEY, VIBRATION"), SOUND("SOUNDS", "SOUND SET, COMMUNITY SOUNDS, ALERTS"), HEALTH("HEALTH", "WATCH, RING, HEART RATE"), EXTENSIONS("EXTENSIONS", "INSTALL, UPDATE, REMOVE"), TWIN("PADDLAUNCHER", "WHAT BOTH APPS SHARE"), COPY("BACKUP", "SAVE AND RESTORE YOUR DATA"), UPDATE("UPDATES", "LOOK FOR A NEWER VERSION"), ABOUT("ABOUT", "CREDITS, LICENCES, VERSION") }
enum class Graph { SPECTRUM, TRACE, NUMBERS }

class Model(private val context: Context, val health: Health, scope: kotlinx.coroutines.CoroutineScope, private val tell: (Boolean, String) -> Unit) : SensorEventListener {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val sensors = context.service(SensorManager::class.java)!!
    @Suppress("DEPRECATION") private val vibrator = context.service(Vibrator::class.java)
    val sound: Sound = Sound(context, scope, tell) { interrupt() }
    private val machine: Machine = Machine(::effect)

    var lid by mutableStateOf(Lid.CLOSED); private set
    var view by mutableStateOf(View.DEVICE)
    /** Before 0.14 there were two kinds, kept as "medical". */
    var kind by mutableStateOf(Kind.entries.find { it.name == prefs.getString("kind", "") } ?: if (prefs.getBoolean("medical", false)) Kind.MEDICAL else Kind.SCIENCE); private set
    val medical get() = kind == Kind.MEDICAL
    /** Real sensors, or the made-up scenes marked SIM. */
    var live by mutableStateOf(prefs.getBoolean("live", true)); private set
    val probes = Probe.entries.filter { sensors.getDefaultSensor(it.type) != null }
    /** The owner of the phone lies on the bed: measured values, never invented ones. */
    var own by mutableStateOf(prefs.getBoolean("own", false)); private set
    val owner get() = medical && own && !live && scene == Scene.VITALS
    fun examine(me: Boolean) { stopFirst(); own = me; prefs.edit().putBoolean("own", me).apply(); if (me) { kind(Kind.MEDICAL); scene = Scene.VITALS; health.refresh(); if (lid != Lid.CLOSED) health.connect() } else health.disconnect() }
    var probe by mutableStateOf(probes.firstOrNull()); private set
    var scene by mutableStateOf(Scene.SPECTRUM); private set
    var finding by mutableStateOf(Finding(Scene.SPECTRUM, 580)); private set
    var before by mutableStateOf<List<Float>?>(null); private set
    var graph by mutableStateOf(Graph.TRACE)
    val trace = Trace()
    var beats by mutableIntStateOf(0); private set
    /** Seconds of the running scan. */
    var time by mutableFloatStateOf(0f); private set
    var zero by mutableFloatStateOf(0f); private set
    var smooth by mutableIntStateOf(1); private set
    var zoom by mutableIntStateOf(1); private set
    var ownScale by mutableStateOf(true); private set
    var probeOut by mutableStateOf(false); private set
    var message by mutableStateOf(""); private set
    var mark by mutableStateOf(Mark.entries[prefs.getInt("mark", 1).coerceIn(0, Mark.entries.size - 1)]); private set
    fun take(next: Mark) { stopFirst(); probeOut = false; mark = next; labels = next.classic; prepare(); prefs.edit().putInt("mark", next.ordinal).apply() }
    /** What the keys do instead of what stands on them; the older devices have no prints, so there it is on. */
    var labels by mutableStateOf(mark.classic)
    val desk get() = if (era.console) "CONSOLE" else "PADD"
    val scans = mutableStateListOf<Scan>()

    private inner class Saved(private val key: String, default: Boolean) { var it by mutableStateOf(prefs.getBoolean(key, default)); fun flip() { it = !it; prefs.edit().putBoolean(key, it).apply(); apply() } }
    private val mute0 = Saved("mute", false); private val original0 = Saved("original", true); private val haptic0 = Saved("haptic", true); private val tap0 = Saved("tap", false); private val calm0 = Saved("calm", false)
    val muted get() = mute0.it; val original get() = original0.it; val haptic get() = haptic0.it; val tapToScan get() = tap0.it; val calm get() = calm0.it
    fun flipMute() = mute0.flip(); fun flipOriginal() = original0.flip(); fun flipHaptic() = haptic0.flip(); fun flipTap() = tap0.flip(); fun flipCalm() = calm0.flip()
    var era by mutableStateOf(Era.entries[prefs.getInt("era", 0).coerceIn(0, Era.entries.size - 1)]); private set
    /** The era of the launcher, without a sound of its own. */
    fun adopt(next: Era) { if (borrowed) { prefs.edit().putInt("era", next.ordinal).apply(); return }; if (next != era) { era = next; prefs.edit().putInt("era", next.ordinal).apply(); prepare() } }
    /** The era of a game: only shown, never kept; null brings the own one back. */
    fun borrow(next: Era?) { borrowed = next != null; val to = next ?: Era.entries[prefs.getInt("era", 0).coerceIn(0, Era.entries.size - 1)]; if (to != era) { era = to; prepare() } }
    var borrowed by mutableStateOf(false); private set
    fun choose(next: Era) { era = next; prefs.edit().putInt("era", next.ordinal).apply(); prepare(); sound.play(padd("ok")) }

    private val store = File(context.filesDir, "scans.json")
    private val scale get() = if (smooth == 1) 1f else 1f / smooth
    private var raw = Float.NaN
    private var turn = Random.nextInt()

    init {
        apply(); if (probe == null) live = false; if (medical) live = false; scene = Scene.of(kind).first()
        if (store.exists()) runCatching { scans += scans(store.readText()) }.onFailure { aside(store) }
        prepare(); fresh()
    }
    private fun mine(cue: String) = if (mark.classic) mark.folder + "/" + cue else cue
    private fun prepare() = sound.prepare(listOf("open", "close", "key", "result", "alert").map(::mine) + PADD_CUES.map { padd(it.first) })
    private fun apply() { sound.muted = muted; sound.original = original }

    // --- the machine
    private fun sync() { lid = machine.lid }
    private fun effect(fx: Fx) { when (fx) {
        Fx.OPEN -> { if (owner) { health.refresh(); health.connect() }; sound.play(mine("open")) }
        Fx.CLOSE -> { replay = null; health.disconnect(); probeOut = false; message = ""; sound.play(mine("close")) }
        Fx.LOOP_ON -> sound.loop(mine(if (medical) "medical" else if (live) "scan" else "deep"))
        Fx.LOOP_OFF -> sound.stop()
        Fx.RESULT -> { buzz(35); sound.play(mine(if (!live && finding.alarm) "alert" else "result")) }
        Fx.SENSORS_ON -> { time = 0f; message = ""; raw = Float.NaN; if (owner) { health.refresh(); health.connect() }; if (live) { trace.clear(); probe?.let { sensors.registerListener(this, sensors.getDefaultSensor(it.type), SensorManager.SENSOR_DELAY_GAME) } } else fresh() }
        Fx.SENSORS_OFF -> sensors.unregisterListener(this)
    } }
    fun toggleLid() { machine.toggleLid(); buzz(25); sync() }
    fun settled() { machine.settled(); sync() }
    /** From the closed device it opens first; the next press scans. */
    fun scan() { if (lid == Lid.CLOSED) return toggleLid(); if (lid != Lid.READY && lid != Lid.RESULT) return; replay = null; buzz(15); machine.scan(); sync() }
    fun release() { machine.release(); sync() }
    fun interrupt() { machine.interrupt(); sync() }
    /** Called for each frame of a scan. */
    fun frame(seconds: Float) {
        time += seconds
        if (live && !raw.isNaN()) { val last = trace.last; trace.add(if (last.isNaN()) raw else last + (raw - last) * scale) }
        beats++
    }
    override fun onSensorChanged(e: SensorEvent) { val p = probe ?: return; if (e.sensor.type == p.type) raw = p.value(e.values) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    private fun fresh() { turn = turn * 31 + 17; finding = Finding(scene, abs(turn % 100000)) }
    val canBuzz = vibrator != null
    fun buzz(ms: Long) { if (haptic) vibrator?.buzz(ms) }

    /** 0..1 for the lights at the side. */
    val strength: Float get() {
        if (lid != Lid.SCANNING && lid != Lid.RESULT) return 0f
        val p = probe; if (owner) return (health.pulse ?: health.readings.find { it.name == "HR" }?.value?.substringBefore(' ')?.toIntOrNull() ?: 0) / 200f
        return if (live && p != null) { if (trace.count == 0) 0f else (abs(trace.last - zero) / p.full).coerceIn(0f, 1f) }
        else if (lid == Lid.SCANNING) .55f + .4f * Finding.wave(time * .7f) else finding.peaks.maxOf { it.second }
    }

    // --- keys
    private fun stopFirst() { if (machine.lid == Lid.SCANNING) interrupt(); machine.erase(); sync() }
    fun show(next: Scene) { stopFirst(); live = false; scene = next; before = null; fresh(); graph = if (next == Scene.SPECTRUM) Graph.SPECTRUM else graph; prefs.edit().putBoolean("live", false).apply() }
    fun use(p: Probe) { stopFirst(); live = true; probe = p; trace.clear(); zero = 0f; before = null; if (graph == Graph.SPECTRUM) graph = Graph.TRACE; prefs.edit().putBoolean("live", true).apply() }
    fun kind(next: Kind) { if (next == kind) return; stopFirst(); kind = next; probeOut = false; before = null; prefs.edit().putString("kind", next.name).apply(); scene = Scene.of(next).first(); when (next) { Kind.MEDICAL -> { live = false; fresh() }; Kind.ENGINEERING -> { if (graph == Graph.SPECTRUM) graph = Graph.TRACE; show(scene) }; Kind.SCIENCE -> { fresh(); probe?.let(::use) } } }
    fun step(by: Int) {
        if (live) { if (probes.isNotEmpty()) use(probes[(probes.indexOf(probe) + by).mod(probes.size)]) }
        else Scene.of(kind).let { show(it[(it.indexOf(scene) + by).mod(it.size)]) }
    }
    private fun say(text: String) { message = text }

    /** Which of the four keys beside the screen is on. */
    val chosen get() = if (live) probes.indexOf(probe) else Scene.keys(kind).indexOf(scene)
    /** Which of the three fields is on. */
    val field get() = when { live && probe == Probe.MAGNETIC || !live && scene == Scene.ELEMENT -> "GEO"; live && probe == Probe.PRESSURE || !live && scene == Scene.AIR -> "MET"; !live && scene in setOf(Scene.LIFE, Scene.BIO, Scene.VITALS) -> "BIO"; else -> "" }
    /** A recorded scan on the screen again. */
    var replay by mutableStateOf<Scan?>(null); private set
    private fun play(by: Int) { if (scans.isEmpty()) return say(t("NOTHING RECORDED")); if (lid == Lid.SCANNING) return; val at = replay?.let { scans.indexOf(it) } ?: -1; replay = scans.getOrNull((at + by).coerceIn(-1, scans.size - 1)); message = "" }
    /** Hands a text to another app or device. */
    var send: (String) -> Unit = {}
    private fun text(s: Scan) = (listOf(t(s.title) + (if (s.live) "" else " (" + t("SIMULATION") + ")"), java.text.DateFormat.getDateTimeInstance().format(java.util.Date(s.time))) + s.lines).joinToString("\n")
    private fun pick(n: Int) { if (live) probes.getOrNull(n)?.let(::use) else Scene.keys(kind).getOrNull(n)?.let(::show) }

    fun press(key: String) {
        if (key == "PWR") return toggleLid()
        buzz(12); sound.play(mine("key")); if (key !in setOf("FWD", "RVS", "ID", "INTRSHP", "EMRG")) replay = null
        when (key) {
            "ALPHA" -> pick(0); "BETA" -> pick(1); "GAMMA" -> pick(2); "DELTA" -> pick(3)
            "F1/F2" -> if (medical) step(1) else if (live) show(Scene.of(kind).first()) else probe?.let(::use) ?: say(t("NO SENSORS"))
            "I" -> graph = Graph.entries[(graph.ordinal + 1) % 3].let { if (live && it == Graph.SPECTRUM) Graph.TRACE else it }
            "E" -> { zoom = zoom % 3 + 1; say(t("RANGE %s", 240 / zoom)) }
            "GEO" -> if (live && Probe.MAGNETIC in probes) use(Probe.MAGNETIC) else show(Scene.ELEMENT)
            "MET" -> if (live && Probe.PRESSURE in probes) use(Probe.PRESSURE) else show(Scene.AIR)
            "BIO" -> show(if (medical) Scene.BIO else Scene.LIFE)
            "LIBRARY" -> openPadd("SCANS"); "ACPT" -> openPadd("HOME")
            "INTRSHP" -> (replay ?: scans.firstOrNull())?.let { send(text(it)) } ?: say(t("NOTHING RECORDED"))
            // On board it sends the whole memory to the ship at once.
            "EMRG" -> if (scans.isEmpty()) { sound.play(mine("alert")); say(t("NOTHING RECORDED")) } else { sound.play(mine("alert")); send(scans.joinToString("\n\n") { text(it) }) }
            "FWD" -> play(-1); "RVS" -> play(1)
            "INPUT" -> record()
            "ERASE" -> { stopFirst(); trace.clear(); before = null; zero = 0f; say(t("CLEARED")) }
            "LIBRARY I" -> if (medical) { if (health.allowed > 0 || health.sensor != null) { examine(true); say(t("OWNER")) } else { say(t("PADD, SETUP: CONNECT A WATCH")) } }
                else if (before != null) { before = null; say(t("COMPARE OFF")) } else if (live && trace.count > 1) { before = trace.toList(); say(t("REFERENCE SET")) } else if (!live) { before = List(120) { finding.spectrum(it / 119f, 0f) }; say(t("REFERENCE SET")) } else say(t("SCAN FIRST"))
            "LIBRARY E" -> if (medical) { if (own) examine(false); if (scene != Scene.VITALS) show(Scene.VITALS); stopFirst(); fresh(); say(finding.patient.run { t(name) + "  " + t(species) }) }
                else say(if (lid != Lid.RESULT) t("SCAN FIRST") else if (live) "${t("MIN")} %.1f  ${t("MAX")} %.1f  ${t("AVG")} %.1f %s".format(trace.min, trace.max, trace.mean, probe?.unit) else t("PEAK %s", t(finding.rows[0].name) + " " + t(finding.rows[0].value)))
            "ID" -> labels = !labels
            "PROBE" -> { probeOut = !probeOut; say(t(if (probeOut) "SCANNER IN HAND" else "SCANNER STOWED")) }
            "LEFT" -> step(-1); "RIGHT" -> step(1)
            "RES" -> { smooth = when (smooth) { 1 -> 4; 4 -> 12; else -> 1 }; say(t(when (smooth) { 1 -> "RES HIGH"; 4 -> "RES MEDIUM"; else -> "RES SMOOTH" })) }
            "SCALE" -> { ownScale = !ownScale; say(t(if (ownScale) "SCALE AUTO" else "SCALE FULL")) }
            "ZERO" -> if (live && trace.count > 0) { zero = if (zero == 0f) trace.last else 0f; say(t(if (zero == 0f) "ZERO OFF" else "ZERO SET")) } else say(t("SCAN FIRST"))
            "FULL SCREEN" -> view = View.FULL
        }
    }
    private fun record() {
        if (lid != Lid.RESULT) return say(t("SCAN FIRST"))
        val p = probe
        if (owner) { scans.add(0, Scan(System.currentTimeMillis(), "OWNER", true, health.rows(true).filter { it.value != "--" }.map { "${t(it.name)} ${it.value}" })); save(); return say(t("RECORDED %s", scans.size)) }
        val lines = if (live && p != null) listOf("${t("LAST")} %.2f %s".format(trace.last, p.unit), "${t("MIN")} %.2f".format(trace.min), "${t("MAX")} %.2f".format(trace.max), "${t("AVG")} %.2f".format(trace.mean)) else (if (medical) listOf(t(finding.patient.name)) else emptyList()) + finding.rows.map { "${t(it.name)} ${t(it.value)}" }
        scans.add(0, Scan(System.currentTimeMillis(), if (live && p != null) p.title else finding.scene.title, live, lines)); save(); say(t("RECORDED %s", scans.size))
    }
    fun forget(s: Scan) { scans.remove(s); save() }
    private fun save() { while (scans.size > 500) scans.removeAt(scans.size - 1); replace(store, backup()) }
    fun backup() = text(scans)
    /** How many were not here yet. */
    fun restore(text: String): Int { val new = scans(text).filter { n -> scans.none { it.time == n.time && it.title == n.title } }.distinct(); if (new.isNotEmpty()) { val all = (scans + new).sortedByDescending { it.time }; scans.clear(); scans += all; save() }; return new.size }

    // --- the PADD
    private var at by mutableStateOf("HOME")
    var page get() = at; set(v) { at = v; if (v != "SETUP") part = null }
    /** The open part of the setup; null is their list. */
    var part by mutableStateOf<Part?>(null)
    fun openPadd(at: String) { interrupt(); page = at; view = View.PADD; tone("on") }
    private fun padd(cue: String) = "${era.name.lowercase()}/$cue"
    /** The red alert sounds in its own rhythm until it is stood down. */
    /** Sounds until [silence], if this era has a sound for it; otherwise the colour alone has to do. */
    fun siren(a: Alert): Boolean { val cue = padd(a.cue); if (!sound.has(cue)) return false; sound.loop(cue); return true }
    fun silence() = sound.stop()
    fun tone(cue: String) { sound.play(padd(cue)); if (cue == "key") buzz(10) }

    companion object {
        fun scans(text: String): List<Scan> { val a = JSONArray(text); return List(a.length()) { i -> a.getJSONObject(i).run { Scan(getLong("t"), getString("title"), getBoolean("live"), getJSONArray("lines").let { l -> List(l.length()) { l.getString(it) } }) } } }
        fun text(l: List<Scan>) = JSONArray(l.map { JSONObject().put("t", it.time).put("title", it.title).put("live", it.live).put("lines", JSONArray(it.lines)) }).toString()
        /** What cannot be read is kept beside, never written over. */
        fun aside(f: File) { f.renameTo(File(f.path + ".broken-" + System.currentTimeMillis())) }
        /** A file is either the old or the new one, also when the phone goes off in the middle. */
        fun replace(f: File, text: String) { val t = File(f.path + ".new"); t.writeText(text); check(t.renameTo(f)) }
    }
}
