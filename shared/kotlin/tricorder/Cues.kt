package tricorder

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** The order is that of the saved choice; the lists show them by [year]. */
enum class Era(val title: String, val year: Int = 2364) { TNG("THE NEXT GENERATION"), DS9("DEEP SPACE NINE"), VOY("VOYAGER"), FILM("TNG FILMS"), ENT("ENTERPRISE", 2151), SNW("STRANGE NEW WORLDS", 2259), TOS("THE ORIGINAL SERIES", 2266);
    /** Before the panels of the 24th century: a console with keys and knobs. */
    val console get() = year < 2300
    companion object { val BY_YEAR by lazy { entries.sortedBy { it.year } } }
}

/** What each cue is called in the list, for the device and for the PADD of one era. */
val DEVICE_CUES = listOf("open" to "LID OPENS", "close" to "LID CLOSES", "key" to "KEY", "result" to "RESULT", "alert" to "WARNING", "scan" to "SCAN, LIVE", "deep" to "SCAN, SIMULATED", "medical" to "SCAN, MEDICAL")
val PADD_CUES = listOf("key" to "KEY", "open" to "PAGE OPENS", "close" to "PAGE CLOSES", "on" to "PADD ON", "off" to "PADD OFF", "ok" to "DONE", "denied" to "REFUSED", "busy" to "WORKING", "alarm" to "RED ALERT")
/** Cues of alerts that a show has a sound for; red has its own in every era (Alert in the kit, held together by a test). */
val ALERT_CUES = listOf("yellow" to "YELLOW ALERT", "blue" to "BLUE ALERT", "grey" to "GREY MODE", "intruder" to "INTRUDER ALERT")
private val ALERT_NAMES = ALERT_CUES.map { it.first }.toSet()
val QUIET: Set<String> = ALERT_NAMES
/** One sound for two alerts. */
val SAME = mapOf("tos/yellow" to "tos/alarm")
/** The sounds of a device, for all of them or in the folder of one: "scan", "tricorder-tos/scan". */
fun ofDevice(cue: String) = '/' !in cue || cue.startsWith("tricorder-")
/** Eras and devices with computed sounds of their own, made by tools/sounds.py. */
val SPECIAL: Set<String> = (listOf("ent", "snw", "tos").flatMap { e -> PADD_CUES.map { "$e/${it.first}" } } + listOf("ent", "snw", "tos").flatMap { e -> DEVICE_CUES.map { "tricorder-$e/${it.first}" } } + "voy/alarm" + "film/yellow").toSet()
/** Alerts besides the red one sound only where a show has a sound for it, or the user has chosen one. */
fun hasCue(cue: String, file: (String) -> File?) = cue.substringAfter('/') !in QUIET || cue in SPECIAL || cue in SAME || file(cue) != null
/** The sound that the app made itself: of the era or device, else the common one. */
fun ownCue(cue: String): String { if (cue in SPECIAL) return "sounds/synth/$cue.wav"; SAME[cue]?.let { return ownCue(it) }
    val plain = when (cue.substringAfter('/')) { "ok" -> "result"; "denied" -> "alert"; "alarm" -> "alarm"; "on" -> "open"; "off" -> "close"; "busy" -> "padd"; else -> if (!ofDevice(cue) && !cue.endsWith("open") && !cue.endsWith("close")) "padd" else cue.substringAfter('/') }
    return "sounds/synth/$plain.wav" }
private val LOOPS = setOf("scan", "deep", "medical")

/** A place with recordings. The app holds only the addresses, none of the recordings. */
class Source(val name: String, val files: String, val page: String)
object Community {
    /** By the letter in CommunityList.kt. The author of Star Trek Dimension asks for credit with a link. */
    val SITES = mapOf('T' to Source("TrekCore", "https://trekcore.com/audio/", "https://trekcore.com/audio/"), 'D' to Source("Star Trek Dimension", "https://www.stdimension.org/MediaLib/effects/", "https://www.stdimension.org/int/index.htm"),
        'A' to Source("Internet Archive", "https://archive.org/download/SSE_Library_SCIFI/", "https://archive.org/details/SSE_Library_SCIFI"))
    fun read(list: String): Map<String, List<String>> = list.lines().map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() }.associate { l -> l.substringBefore('=').trim().removePrefix("~") to l.substringAfter('=').split(',').map { it.trim() }.map { s -> SITES.getValue(s[0]).files + s.drop(2).replace(" ", "%20") } }
    /** Cue to addresses, the best first; the others are used when it is not there. */
    val FILES: Map<String, List<String>> = read(COMMUNITY_LIST)
    /** From a neighbouring era: the list says so. */
    val BORROWED: Set<String> = COMMUNITY_LIST.lines().filter { it.startsWith("~") }.map { it.drop(1).substringBefore('=').trim() }.toSet()
    /** The part of a recording that an address asks for with #from-to. */
    fun part(url: String, c: Pcm.Clip): Pcm.Clip { val a = url.substringAfter('#', "").split('-').mapNotNull { it.toDoubleOrNull() }; if (a.size != 2) return c; val i = (a[0] * c.rate).toInt().coerceIn(0, c.x.size); return Pcm.Clip(c.rate, c.x.copyOfRange(i, (a[1] * c.rate).toInt().coerceIn(i, c.x.size))) }
    fun site(url: String) = SITES.values.first { url.startsWith(it.files) }
    /** Another list has another stamp. */
    val STAMP: String = stampOf(FILES)
    fun stampOf(files: Map<String, List<String>>) = files.entries.map { it.key + "=" + it.value.joinToString(",") }.sorted().joinToString("\n").hashCode().toString(16)

    /** Tries the sources of every cue in turn. [take] gets an address and the cues that wait for it, and answers which of them it could serve; null: the site did not answer at all, and after three times it is left alone. Returns the cues that nobody has, or null without any connection. */
    fun gather(files: Map<String, List<String>>, step: (Int) -> Unit = { }, take: (String, List<String>) -> Set<String>?): Set<String>? {
        val left = files.toMutableMap(); val missing = mutableSetOf<String>(); val silent = mutableMapOf<Source, Int>(); var answered = false
        while (left.isNotEmpty()) {
            val url = left.values.first().first(); val cues = left.filterValues { it.first() == url }.keys.toList(); val at = site(url)
            val served = if ((silent[at] ?: 0) >= 3) emptySet() else take(url, cues).also { if (it == null) silent[at] = (silent[at] ?: 0) + 1 else { silent[at] = 0; answered = true } } ?: emptySet()
            for (c in cues) if (c in served) left.remove(c) else { val rest = left.getValue(c).drop(1); if (rest.isEmpty()) { left.remove(c); missing += c } else left[c] = rest }
            step((files.size - left.size) * 100 / files.size)
        }
        return if (answered) missing else null
    }
}

/** The arithmetic of tools/sounds.py: any recording becomes 44.1 kHz, mono, equally loud, without clicks. */
object Pcm {
    const val RATE = 44100
    class Clip(val rate: Int, val x: FloatArray)

    /** Plain WAV of 8 or 16 bits; null for anything else. */
    fun wav(b: ByteArray): Clip? {
        fun tag(i: Int) = String(b, i, 4, Charsets.ISO_8859_1)
        if (b.size < 44 || tag(0) != "RIFF" || tag(8) != "WAVE") return null
        val d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); var at = 12; var channels = 0; var rate = 0; var bits = 0
        while (at + 8 <= b.size) {
            val size = d.getInt(at + 4); val from = at + 8
            if (size < 0) return null
            when (tag(at)) {
                "fmt " -> { if (size < 16 || from + 16 > b.size || d.getShort(from).toInt() != 1) return null; channels = d.getShort(from + 2).toInt(); rate = d.getInt(from + 4); bits = d.getShort(from + 14).toInt() }
                "data" -> { if (channels !in 1..8 || rate !in 4000..192000 || bits != 8 && bits != 16) return null
                    val step = channels * bits / 8; val n = min(size, b.size - from) / step
                    return Clip(rate, FloatArray(n) { i -> var s = 0f; for (c in 0 until channels) s += if (bits == 8) ((b[from + i * step + c].toInt() and 255) - 128) / 128f else d.getShort(from + i * step + c * 2) / 32768f; s / channels }) }
            }
            val next = from.toLong() + size + (size and 1); if (next > b.size) return null; at = next.toInt()
        }
        return null
    }
    /** To 44.1 kHz with a short windowed sinc. */
    fun resample(c: Clip): FloatArray {
        if (c.rate == RATE) return c.x; val step = c.rate.toDouble() / RATE; val cut = min(1.0, 1 / step); val wide = 8 / cut
        return FloatArray((c.x.size / step).toInt()) { i -> val p = i * step; var s = 0.0; for (k in max(0, ceil(p - wide).toInt())..min(c.x.size - 1, floor(p + wide).toInt())) { val u = (p - k); val v = PI * u * cut; s += c.x[k] * cut * (if (abs(v) < 1e-9) 1.0 else sin(v) / v) * (0.5 + 0.5 * cos(PI * u / wide)) }; s.toFloat() }
    }
    /** A red alert repeats without a gap of its own; a single call is filled up with silence to the 1.92 s of the original and the next generation. */
    private const val SIREN = RATE * 192 / 100
    /** Second order high pass at 80 Hz: small speakers only rattle below it. */
    private fun highpass(x: FloatArray) { val w = 2 * PI * 80 / RATE; val a = sin(w) / sqrt(2.0); val c = cos(w); val n = 1 + a; val b0 = (1 + c) / 2 / n; val a1 = -2 * c / n; val a2 = (1 - a) / n
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0; for (i in x.indices) { val v = x[i].toDouble(); val y = b0 * (v - 2 * x1 + x2) - a1 * y1 - a2 * y2; x2 = x1; x1 = v; y2 = y1; y1 = y; x[i] = y.toFloat() } }
    private fun level(x: FloatArray, rms: Double) { val floor = .05f * x.maxOf { abs(it) }; var s = 0.0; var n = 0; for (v in x) if (abs(v) > floor) { s += v * v; n++ }; val gain = rms / sqrt(s / n) / .9; for (i in x.indices) x[i] = (.9 * tanh(x[i] * gain)).toFloat() }
    private fun edges(x: FloatArray) { val n = min(RATE / 250, x.size / 2); for (i in 0 until n) { x[i] *= i / n.toFloat(); x[x.size - 1 - i] *= i / n.toFloat() } }
    /** The end is blended into the start, so the seam is not heard. */
    private fun loop(x: FloatArray): FloatArray { val n = min(RATE * 120 / 1000, x.size / 3); val y = x.copyOf(x.size - n); for (i in 0 until n) { val a = i / n.toFloat(); y[i] = x[i] * sqrt(a) + x[x.size - n + i] * sqrt(1 - a) }; return y }

    /** Ready to be stored for [cue]; null if there is nothing to hear. */
    fun cue(c: Clip, cue: String): ByteArray? {
        val name = cue.substringAfterLast('/'); val loops = ofDevice(cue) && name in LOOPS; val siren = name == "alarm" || name in QUIET; val seconds = if (loops) 20 else if (siren) 11 else if (!ofDevice(cue)) 3 else 10
        var x = resample(Clip(c.rate, if (c.x.size > c.rate * seconds) c.x.copyOf(c.rate * seconds) else c.x)); if (x.size < RATE / 50) return null
        highpass(x); val top = x.maxOf { abs(it) }; if (top < .001f) return null
        val from = x.indexOfFirst { abs(it) > .02f * top } - RATE / 200; if (from > 0) x = if (siren) x.copyOfRange(from, x.size) + x.copyOf(from) else x.copyOfRange(from, x.size) // a siren keeps its length, which is its rhythm
        if (siren && x.size < SIREN) x = x.copyOf(SIREN); if (x.size < RATE / 50) return null // a key must sound at once
        level(x, if (loops) .14 else if (!ofDevice(cue)) .12 else .16); if (loops) x = loop(x) else edges(x)
        val b = ByteBuffer.allocate(44 + x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(x.size * 2)
        for (v in x) b.putShort((v.coerceIn(-1f, 1f) * 32000).toInt().toShort()); return b.array()
    }
}

fun InputStream.atMost(limit: Int): ByteArray { val to = ByteArrayOutputStream(); val b = ByteArray(16384); while (true) { val n = read(b); if (n < 0) return to.toByteArray(); if (to.size() + n > limit) error("too large"); to.write(b, 0, n) } }
