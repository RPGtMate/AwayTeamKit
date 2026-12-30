package tricorder

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.math.*

/** What each cue is called in the list, for the device and for the PADD of one era. */
val DEVICE_CUES = listOf("open" to "LID OPENS", "close" to "LID CLOSES", "key" to "KEY", "result" to "RESULT", "alert" to "WARNING", "scan" to "SCAN, LIVE", "deep" to "SCAN, SIMULATED", "medical" to "SCAN, MEDICAL")
val PADD_CUES = listOf("key" to "KEY", "open" to "PAGE OPENS", "close" to "PAGE CLOSES", "on" to "PADD ON", "off" to "PADD OFF", "ok" to "DONE", "denied" to "REFUSED", "busy" to "WORKING", "alarm" to "RED ALERT", "yellow" to "YELLOW ALERT")
/** The sounds of a device, for all of them or in the folder of one: "scan", "tricorder-tos/scan". */
fun ofDevice(cue: String) = '/' !in cue || cue.startsWith("tricorder-")
/** Eras and devices with computed sounds of their own, made by tools/sounds.py. */
val SPECIAL: Set<String> = (listOf("ent", "snw", "tos").flatMap { e -> PADD_CUES.map { "$e/${it.first}" } } + listOf("ent", "snw", "tos").flatMap { e -> DEVICE_CUES.map { "tricorder-$e/${it.first}" } }).toSet()
private val LOOPS = setOf("scan", "deep", "medical")

/** Star Trek Dimension, a fan site: its author asks for credit with a link. The app holds only the addresses, none of the recordings. */
object Community {
    const val SITE = "https://www.stdimension.org/MediaLib/"
    private const val T = "effects/technology/federation/"; private const val F = "effects/computer/federation/"; private const val C = "effects/computer/cardassian/"
    private fun era(name: String, from: String, vararg files: String) = PADD_CUES.map { it.first }.zip(files.toList()) { cue, f -> "$name/$cue" to (if (f[0] == '+') F + f.drop(1) else if (f[0] == '*') T + f.drop(1) else from + f) }
    /** Cue to file. Screens of the station Deep Space Nine are Cardassian. */
    val FILES: Map<String, String> = (listOf("open" to T + "tricopen", "key" to T + "deskviewer1", "result" to T + "deskviewer2", "alert" to T + "tricdeath", "scan" to T + "tricscan1", "deep" to T + "tricscan2", "medical" to T + "medicalscan") +
        era("tng", F, "keyok1", "scrdisplay1", "scrclose1", "scrshow", "scrhide", "inputok1", "keydenied", "scrsearch", "alarm1", "alarm6") +
        era("ds9", C, "keyok", "scrdisplay2", "scroff", "scrdisplay1", "scroff", "inputok1", "keydenied", "processing", "+alarm1", "+alarm6") +
        era("voy", F, "keyok3", "scrdisplay1", "scrclose1", "voiceinput3", "scrhide", "inputok2", "keydenied", "scrsearch", "alarm2", "alarm6") +
        era("film", F, "keyok5", "scrdisplay2", "scrclose2", "keyok4", "scrclose2", "keyok4", "inputfailed1", "scrsearch", "alarm2", "alarm6") +
        // The site has nothing of Enterprise; Strange New Worlds, the same ship a few years earlier, borrows the keys of the old series.
        listOf("tos", "snw").flatMap { era(it, F, "keypress1", "keypress3", "keypress4", "*mainscr1", "keypress6", "keypress5", "keypress7", "compaccess", "alarm1", "alarm6") }.filter { !it.first.endsWith("/yellow") } +
        // No tricorder of that time on the site: the sensor panels of the same bridge. A yellow alert is missing too, the app plays its own.
        listOf("tos", "snw").flatMap { listOf("tricorder-$it/key" to F + "keypress1", "tricorder-$it/result" to F + "keypress5", "tricorder-$it/scan" to T + "sensorviewer", "tricorder-$it/deep" to T + "astrogator") }).toMap().mapValues { it.value + ".wav" }
    /** Another list has another stamp. */
    val STAMP: String = stampOf(FILES)
    fun stampOf(files: Map<String, String>) = files.entries.map { it.key + "=" + it.value }.sorted().joinToString("\n").hashCode().toString(16)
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
    /** Second order high pass at 80 Hz: small speakers only rattle below it. */
    private fun highpass(x: FloatArray) { val w = 2 * PI * 80 / RATE; val a = sin(w) / sqrt(2.0); val c = cos(w); val n = 1 + a; val b0 = (1 + c) / 2 / n; val a1 = -2 * c / n; val a2 = (1 - a) / n
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0; for (i in x.indices) { val v = x[i].toDouble(); val y = b0 * (v - 2 * x1 + x2) - a1 * y1 - a2 * y2; x2 = x1; x1 = v; y2 = y1; y1 = y; x[i] = y.toFloat() } }
    private fun level(x: FloatArray, rms: Double) { val floor = .05f * x.maxOf { abs(it) }; var s = 0.0; var n = 0; for (v in x) if (abs(v) > floor) { s += v * v; n++ }; val gain = rms / sqrt(s / n) / .9; for (i in x.indices) x[i] = (.9 * tanh(x[i] * gain)).toFloat() }
    private fun edges(x: FloatArray) { val n = min(RATE / 250, x.size / 2); for (i in 0 until n) { x[i] *= i / n.toFloat(); x[x.size - 1 - i] *= i / n.toFloat() } }
    /** The end is blended into the start, so the seam is not heard. */
    private fun loop(x: FloatArray): FloatArray { val n = min(RATE * 120 / 1000, x.size / 3); val y = x.copyOf(x.size - n); for (i in 0 until n) { val a = i / n.toFloat(); y[i] = x[i] * sqrt(a) + x[x.size - n + i] * sqrt(1 - a) }; return y }

    /** Ready to be stored for [cue]; null if there is nothing to hear. */
    fun cue(c: Clip, cue: String): ByteArray? {
        val name = cue.substringAfterLast('/'); val loops = ofDevice(cue) && name in LOOPS; val seconds = if (loops) 20 else if (!ofDevice(cue)) 3 else 10
        var x = resample(Clip(c.rate, if (c.x.size > c.rate * seconds) c.x.copyOf(c.rate * seconds) else c.x)); if (x.size < RATE / 50) return null
        highpass(x); if (x.maxOf { abs(it) } < .001f) return null
        level(x, if (loops) .14 else if (!ofDevice(cue)) .12 else .16); if (loops) x = loop(x) else edges(x)
        val b = ByteBuffer.allocate(44 + x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(x.size * 2)
        for (v in x) b.putShort((v.coerceIn(-1f, 1f) * 32000).toInt().toShort()); return b.array()
    }
}

fun InputStream.atMost(limit: Int): ByteArray { val to = ByteArrayOutputStream(); val b = ByteArray(16384); while (true) { val n = read(b); if (n < 0) return to.toByteArray(); if (to.size() + n > limit) error("too large"); to.write(b, 0, n) } }

/** The cue of a file in a pack: "tng/key.wav", "key.mp3", with or without folders above. */
fun cueOf(path: String): String? { val p = path.replace('\\', '/').lowercase().substringBeforeLast('.').split('/'); val name = p.last(); val era = p.getOrNull(p.size - 2)
    return if (Era.entries.any { it.name.lowercase() == era }) "$era/$name".takeIf { PADD_CUES.any { it.first == name } } else if (Mark.entries.any { it.classic && it.folder == era }) "$era/$name".takeIf { DEVICE_CUES.any { it.first == name } } else name.takeIf { DEVICE_CUES.any { it.first == name } } }

/** Sounds that came from outside: the owner's own files first, then those of the community. Both lie only in the storage of the app. */
class SoundStore(private val context: Context, private val scope: CoroutineScope, private val changed: () -> Unit, private val say: (Boolean, String) -> Unit) {
    private val own = File(context.filesDir, "sounds/own"); private val site = File(context.filesDir, "sounds/community")
    var mine by mutableStateOf(names(own)); private set
    /** Without what an older version of the app loaded for another purpose. */
    var theirs by mutableStateOf(names(site) intersect Community.FILES.keys); private set
    private val notes = context.getSharedPreferences("sounds", 0)
    /** Community sounds lie here, but were loaded after the list of an older version: asked once for each list. */
    var stale by mutableStateOf(names(site).isNotEmpty() && Community.STAMP != notes.getString("loaded", null) && Community.STAMP != notes.getString("asked", null)); private set
    fun later() { if (percent < 0) { notes.edit().putString("asked", Community.STAMP).apply(); stale = false } }
    /** From 0 to 100 while it loads, otherwise less than 0. */
    var percent by mutableIntStateOf(-1); private set
    private fun names(d: File): Set<String> = d.walkTopDown().filter { it.extension == "wav" }.map { it.relativeTo(d).path.removeSuffix(".wav") }.toSet()
    private fun refresh() { mine = names(own); theirs = names(site) intersect Community.FILES.keys; changed() }
    private fun put(dir: File, cue: String, bytes: ByteArray) { val f = File(dir, "$cue.wav"); f.parentFile!!.mkdirs(); val t = File(f.path + ".new"); t.writeBytes(bytes); check(t.renameTo(f)) }

    private fun work(job: suspend () -> Pair<Boolean, String>) { if (percent >= 0) return; percent = 0; scope.launch { val r = withContext(Dispatchers.IO) { runCatching { job() }.getOrDefault(false to "CANNOT BE READ") }; percent = -1; refresh(); if (stale) later(); say(r.first, r.second) } }

    fun download() = work {
        val files = Community.FILES.entries.groupBy({ it.value }, { it.key }); var n = 0; var got = 0
        for ((path, cues) in files) {
            val clip = runCatching { fetch(Community.SITE + path) }.getOrNull()?.let { Pcm.wav(it) }
            if (clip != null) { var ok = true; for (c in cues) { val b = Pcm.cue(clip, c); if (b == null) ok = false else put(site, c, b) }; if (ok) got++ }
            else if (n == 2 && got == 0) return@work false to "NO CONNECTION"
            percent = ++n * 100 / files.size
        }
        if (got == files.size) { site.walkTopDown().filter { it.isFile && it.relativeTo(site).path.removeSuffix(".wav") !in Community.FILES }.toList().forEach { it.delete() }; notes.edit().putString("loaded", Community.STAMP).apply() }
        (got == files.size) to t("SOUNDS LOADED: %s OF %s", got, files.size)
    }
    private fun fetch(url: String): ByteArray { val c = URL(url).openConnection() as HttpURLConnection; try { c.connectTimeout = 10000; c.readTimeout = 20000; c.setRequestProperty("User-Agent", "app"); check(c.responseCode == 200); return c.inputStream.use { it.atMost(3_000_000) } } finally { c.disconnect() } }

    fun choose(cue: String, uri: Uri) = work { val b = Pcm.cue(decode(uri), cue); if (b == null) false to "CANNOT BE READ" else { put(own, cue, b); true to "SOUND SAVED" } }
    /** A ZIP whose files are named like the cues. */
    fun pack(uri: Uri) = work {
        var got = 0; val temp = File(context.cacheDir, "sound.part")
        ZipInputStream(context.contentResolver.openInputStream(uri)!!.buffered()).use { z -> var e = z.nextEntry; var seen = 0
            while (e != null && seen++ < 500) { val cue = if (e.isDirectory || "__MACOSX" in e.name) null else cueOf(e.name)
                if (cue != null) runCatching { temp.writeBytes(z.atMost(20_000_000)); Pcm.cue(decode(Uri.fromFile(temp)), cue)?.let { put(own, cue, it); got++ } }
                e = z.nextEntry } }
        temp.delete(); (got > 0) to if (got > 0) t("SOUNDS ADDED: %s", got) else "NO SOUNDS WITH KNOWN NAMES"
    }
    fun remove(cue: String) { if (percent < 0) { File(own, "$cue.wav").delete(); refresh() } }
    fun clear() { if (percent < 0) { own.deleteRecursively(); site.deleteRecursively(); refresh() } }

    /** Plain WAV here, everything else through the decoders of Android. */
    private fun decode(uri: Uri): Pcm.Clip {
        runCatching { context.contentResolver.openInputStream(uri)!!.use { Pcm.wav(it.atMost(20_000_000)) } }.getOrNull()?.let { return it }
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, uri, null); val i = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            val f = ex.getTrackFormat(i); ex.selectTrack(i); f.setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
            val c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!); codec = c; c.configure(f, null, null, 0); c.start()
            var rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); var channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); val info = MediaCodec.BufferInfo(); val out = ByteArrayOutputStream(); var fed = false; val until = System.nanoTime() + 30_000_000_000
            while (System.nanoTime() < until) {
                if (!fed) { val k = c.dequeueInputBuffer(5000); if (k >= 0) { val n = ex.readSampleData(c.getInputBuffer(k)!!, 0); if (n < 0) { c.queueInputBuffer(k, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { c.queueInputBuffer(k, 0, n, ex.sampleTime, 0); ex.advance() } } }
                val k = c.dequeueOutputBuffer(info, 5000)
                if (k == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { rate = c.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = c.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
                else if (k >= 0) { val b = ByteArray(info.size); c.getOutputBuffer(k)!!.apply { position(info.offset); get(b) }; out.write(b); c.releaseOutputBuffer(k, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || out.size() > rate * channels * 2 * 20) break }
            }
            val s = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            return Pcm.Clip(rate, FloatArray(s.limit() / channels) { n -> var v = 0f; for (q in 0 until channels) v += s.get(n * channels + q) / 32768f; v / channels })
        } finally { runCatching { codec?.stop() }; codec?.release(); ex.release() }
    }
    fun file(cue: String): File? = File(own, "$cue.wav").takeIf { cue in mine } ?: File(site, "$cue.wav").takeIf { cue in theirs }
}

/** Asked at the first start of a version with another list, over whatever is shown. */
@Composable fun SoundsOffer(s: SoundStore) { if (!s.stale) return
    BackHandler { s.later() }
    Question("NEW COMMUNITY SOUNDS", "This version of the app uses a changed list of recordings. Load them from the fan site now? Your own sounds stay as they are.", s.percent, { s.later() }) { s.download() } }

/** Where sounds come in: from the site, from a pack, or one by one. */
@Composable fun Sounds(m: Model, d: Desk, close: () -> Unit) { val s = m.sound.store; val white = Color(0xFFE8E4DC)
    BackHandler { close() }
    Column(Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, null) { }.safeDrawingPadding().padding(12.dp)) {
        Say(t("SOUNDS"), 24.sp, PEACH, Modifier.padding(bottom = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (s.percent >= 0) Pill(t("LOADING: %s", "${s.percent} %"), LILAC, Modifier.fillMaxWidth().height(42.dp)) { }
            else Pill("DOWNLOAD COMMUNITY SOUNDS", GREEN, Modifier.fillMaxWidth().height(42.dp)) { s.download() }
            Say(t("Recordings from the series, straight from Star Trek Dimension, a fan site; thanks to its author. They belong to CBS and Paramount and are neither part of this app nor offered by it."), 14.sp, white, Modifier.padding(vertical = 6.dp), lines = 8)
            Pill("OPEN THE SITE", LILAC, Modifier.fillMaxWidth().height(38.dp)) { close(); d.browsing = true; d.web.open("https://www.stdimension.org/int/index.htm"); m.openPadd("WEB") }
            Say(t("YOUR OWN SOUNDS"), 20.sp, PEACH, Modifier.padding(top = 14.dp))
            Say(t("They go before all others and stay on this phone. A pack is a ZIP with files and folders named as in this list."), 14.sp, white, Modifier.padding(vertical = 6.dp), lines = 8)
            Pill("LOAD A PACK", LILAC, Modifier.fillMaxWidth().height(38.dp)) { d.pickSound(null) }
            val era = m.era.name.lowercase()
            for ((title, prefix, cues) in listOf(Triple(t("TRICORDER"), "", DEVICE_CUES)) + (if (m.mark.classic) listOf(Triple(m.mark.full, m.mark.folder + "/", DEVICE_CUES)) else emptyList()) + Triple(t(m.desk) + " · " + t(m.era.title), "$era/", PADD_CUES)) {
                Say(title, 18.sp, PEACH, Modifier.padding(top = 12.dp, bottom = 2.dp), lines = 2)
                for ((name, label) in cues) { val cue = prefix + name
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(40.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Say(t(label), 16.sp, white); Say(cue + ".wav  ·  " + t(if (cue in s.mine) "YOUR OWN" else if (cue in s.theirs) "COMMUNITY" else "BUILT IN"), 12.sp, LILAC) }
                        Pill("PLAY", LILAC, Modifier.width(74.dp).fillMaxHeight()) { m.sound.play(cue) }
                        if (cue in s.mine) Pill("REMOVE", PEACH, Modifier.width(86.dp).fillMaxHeight()) { s.remove(cue) } else Pill("CHOOSE", GREEN, Modifier.width(86.dp).fillMaxHeight()) { d.pickSound(cue) }
                    } }
            }
            if (s.mine.isNotEmpty() || s.theirs.isNotEmpty()) { var sure by remember { mutableStateOf(false) }; Pill(if (sure) "SURE?" else "DELETE ALL LOADED SOUNDS", PEACH, Modifier.fillMaxWidth().padding(top = 12.dp).height(38.dp)) { if (sure) s.clear(); sure = !sure } }
        }
        if (d.status.isNotEmpty()) Say(t(d.status), 16.sp, GREEN, Modifier.padding(top = 6.dp), lines = 2)
        Pill("BACK", PEACH, Modifier.fillMaxWidth().padding(top = 8.dp).height(42.dp)) { close() }
    }
}
