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
val SPECIAL: Set<String> = (listOf("ent", "snw", "tos").flatMap { e -> PADD_CUES.map { "$e/${it.first}" } } + listOf("ent", "snw", "tos").flatMap { e -> DEVICE_CUES.map { "tricorder-$e/${it.first}" } } + "voy/alarm").toSet()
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
        val name = cue.substringAfterLast('/'); val loops = ofDevice(cue) && name in LOOPS; val siren = name == "alarm"; val seconds = if (loops) 20 else if (siren) 11 else if (!ofDevice(cue)) 3 else 10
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
    /** Cues that no source had when it was last asked. */
    var missing by mutableStateOf(notes.getStringSet("missing", null).orEmpty().toSet()); private set
    /** What to tell the user about the sources, until OK. */
    var notice by mutableStateOf(""); private set
    var checking by mutableIntStateOf(-1); private set
    fun read() { notice = "" }
    /** Community sounds lie here, but were loaded after the list of an older version: asked once for each list. */
    var stale by mutableStateOf(names(site).isNotEmpty() && Community.STAMP != notes.getString("loaded", null) && Community.STAMP != notes.getString("asked", null)); private set
    fun later() { if (percent < 0) { notes.edit().putString("asked", Community.STAMP).apply(); stale = false; checkOnce() } }
    /** From 0 to 100 while it loads, otherwise less than 0. */
    var percent by mutableIntStateOf(-1); private set
    private fun names(d: File): Set<String> = d.walkTopDown().filter { it.extension == "wav" }.map { it.relativeTo(d).path.removeSuffix(".wav") }.toSet()
    private fun refresh() { mine = names(own); theirs = names(site) intersect Community.FILES.keys; changed() }
    private fun put(dir: File, cue: String, bytes: ByteArray) { val f = File(dir, "$cue.wav"); f.parentFile!!.mkdirs(); val t = File(f.path + ".new"); t.writeBytes(bytes); check(t.renameTo(f)) }

    private fun work(job: suspend () -> Pair<Boolean, String>) { if (percent >= 0) return; percent = 0; scope.launch { val r = withContext(Dispatchers.IO) { runCatching { job() }.getOrDefault(false to "CANNOT BE READ") }; percent = -1; refresh(); if (stale && notes.getString("loaded", null) == Community.STAMP) stale = false; say(r.first, r.second) } }

    fun download() = work {
        val none = Community.gather(Community.FILES, { percent = it }) { url, cues ->
            val b = try { fetch(url.substringBefore('#')) } catch (e: Refused) { return@gather emptySet() } catch (e: java.io.IOException) { return@gather null }
            val clip = runCatching { Pcm.wav(b) ?: File(context.cacheDir, "sound.part").let { f -> f.writeBytes(b); try { decode(Uri.fromFile(f)) } finally { f.delete() } } }.getOrNull()?.let { Community.part(url, it) }
            cues.filter { c -> clip != null && Pcm.cue(clip, c)?.let { put(site, c, it) } != null }.toSet()
        } ?: return@work false to "NO CONNECTION"
        site.walkTopDown().filter { it.isFile && it.relativeTo(site).path.removeSuffix(".wav") !in Community.FILES }.toList().forEach { it.delete() }
        remember(none); notes.edit().putString("loaded", Community.STAMP).putInt("checked", BuildConfig.VERSION_CODE).apply()
        val n = Community.FILES.size; none.isEmpty() to if (none.isEmpty()) t("SOUNDS LOADED: %s OF %s", n, n) else t("SOUNDS LOADED: %s OF %s", n - none.size, n) + " · " + t("NOT AVAILABLE") + ": " + none.sorted().joinToString()
    }
    private fun remember(none: Set<String>) { missing = none; notes.edit().putStringSet("missing", none).apply() }
    private class Refused : Exception()
    /** [Refused]: the site is there, the file is not. */
    private fun <T> ask(url: String, method: String, use: (HttpURLConnection) -> T): T { val c = URL(url).openConnection() as HttpURLConnection; try { c.requestMethod = method; c.connectTimeout = 10000; c.readTimeout = 20000; c.setRequestProperty("User-Agent", "app"); val r = c.responseCode
        if (r >= 500) throw java.io.IOException("$r"); if (r != 200 || c.contentType.orEmpty().startsWith("text/")) throw Refused(); return use(c) } finally { c.disconnect() } }
    private fun fetch(url: String): ByteArray = ask(url, "GET") { c -> c.inputStream.use { it.atMost(6_000_000) } }

    /** Once after every update of the app, and only for those who use these sounds: is every recording still to be had? Without a connection it asks at the next start. */
    fun checkOnce() { if (!stale && theirs.isNotEmpty() && notes.getInt("checked", 0) != BuildConfig.VERSION_CODE) check(false) }
    fun check(asked: Boolean) { if (checking >= 0 || percent >= 0) return; checking = 0; scope.launch {
        val bad = mutableSetOf<String>(); var n = 0; val every = Community.FILES.values.flatten().map { it.substringBefore('#') }.distinct(); val dead = mutableMapOf<Source, Int>()
        withContext(Dispatchers.IO) { for (u in every) { val s = Community.site(u)
            if ((dead[s] ?: 0) >= 3) bad += u else try { ask(u, "HEAD") { }; dead[s] = 0 } catch (e: Refused) { bad += u; dead[s] = 0 } catch (e: java.io.IOException) { bad += u; dead[s] = (dead[s] ?: 0) + 1 }
            checking = ++n * 100 / every.size } }
        checking = -1
        if (bad.size == every.size) { if (asked) say(false, "NO CONNECTION"); return@launch }
        notes.edit().putInt("checked", BuildConfig.VERSION_CODE).apply(); val none = Community.FILES.filterValues { l -> l.all { it.substringBefore('#') in bad } }.keys; remember(none)
        val sites = every.groupBy { Community.site(it) }.filterValues { l -> l.all { it in bad } }.keys
        if (bad.isEmpty()) { if (asked) say(true, "ALL SOURCES ARE AVAILABLE") }
        else notice = listOfNotNull(if (sites.isEmpty()) null else t("This site does not answer: %s.", sites.joinToString { it.name }), t("Recordings that are not available: %s.", bad.size),
            if (none.isEmpty()) t("Every sound still has another source.") else t("No source has these sounds: %s. Those already on this phone stay; for the others the app plays its own.", none.sorted().joinToString())).joinToString(" ")
    } }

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
/** Something is missing at the sources: said once. */
@Composable fun SourcesNotice(s: SoundStore) { if (s.notice.isEmpty()) return
    BackHandler { s.read() }
    Question("SOUND SOURCES", s.notice, -1, null) { s.read() } }

/** Where sounds come in: from the site, from a pack, or one by one. */
@Composable fun Sounds(m: Model, d: Desk, close: () -> Unit) { val s = m.sound.store; val white = Color(0xFFE8E4DC)
    BackHandler { close() }
    Column(Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, null) { }.safeDrawingPadding().padding(12.dp)) {
        Say(t("SOUNDS"), 24.sp, PEACH, Modifier.padding(bottom = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (s.percent >= 0) Pill(t("LOADING: %s", "${s.percent} %"), LILAC, Modifier.fillMaxWidth().height(42.dp)) { }
            else Pill("DOWNLOAD COMMUNITY SOUNDS", GREEN, Modifier.fillMaxWidth().height(42.dp)) { s.download() }
            Say(t("Recordings from the series, straight from fan sites and the Internet Archive; thanks to those who keep them. If one site has a sound no longer, the next one is asked. They belong to CBS and Paramount and are neither part of this app nor offered by it."), 14.sp, white, Modifier.padding(vertical = 6.dp), lines = 8)
            Row(Modifier.fillMaxWidth().height(38.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (x in Community.SITES.values) Pill(x.name, LILAC, Modifier.weight(1f).fillMaxHeight()) { close(); d.browsing = true; d.web.open(x.page); m.openPadd("WEB") } }
            Pill(if (s.checking >= 0) t("CHECKING: %s", "${s.checking} %") else "CHECK THE SOURCES", LILAC, Modifier.fillMaxWidth().padding(top = 5.dp).height(38.dp)) { s.check(true) }
            Say(t("YOUR OWN SOUNDS"), 20.sp, PEACH, Modifier.padding(top = 14.dp))
            Say(t("They go before all others and stay on this phone. A pack is a ZIP with files and folders named as in this list."), 14.sp, white, Modifier.padding(vertical = 6.dp), lines = 8)
            Pill("LOAD A PACK", LILAC, Modifier.fillMaxWidth().height(38.dp)) { d.pickSound(null) }
            val era = m.era.name.lowercase()
            for ((title, prefix, cues) in listOf(Triple(t("TRICORDER"), "", DEVICE_CUES)) + (if (m.mark.classic) listOf(Triple(m.mark.full, m.mark.folder + "/", DEVICE_CUES)) else emptyList()) + Triple(t(m.desk) + " · " + t(m.era.title), "$era/", PADD_CUES)) {
                Say(title, 18.sp, PEACH, Modifier.padding(top = 12.dp, bottom = 2.dp), lines = 2)
                for ((name, own) in cues) { val cue = prefix + name; if (cue == "ent/yellow") continue; val label = if (cue == "ent/alarm") Alert.RED.name(m.era) else own // Enterprise has one alert
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(40.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Say(t(label), 16.sp, white); Say(cue + ".wav  ·  " + t(if (cue in s.mine) "YOUR OWN" else if (cue in s.theirs) "COMMUNITY" else "BUILT IN") + (if (cue in s.theirs && cue !in s.mine && cue in Community.BORROWED) "  ·  " + t("BORROWED") else "") + (if (cue in s.missing) "  ·  " + t("NOT AVAILABLE") else ""), 12.sp, LILAC) }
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
