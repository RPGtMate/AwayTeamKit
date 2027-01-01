package tricorder

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl

/** A program of macOS and what it answers; null if it fails. */
fun ask(vararg c: String, seconds: Long = 60): String? = runCatching { val p = ProcessBuilder(*c).redirectError(ProcessBuilder.Redirect.DISCARD).start(); p.outputStream.close(); val s = p.inputStream.bufferedReader().readText(); if (p.waitFor(seconds, java.util.concurrent.TimeUnit.SECONDS) && p.exitValue() == 0) s.trim() else null }.getOrNull()
/** The file dialogs of macOS. [title] and [name] are given as arguments, never as part of the script. */
object Pick {
    private fun run(script: String, vararg a: String) = ask("/usr/bin/osascript", "-e", "on run argv", "-e", "activate", "-e", "POSIX path of ($script)", "-e", "end run", *a, seconds = 3600)?.takeIf { it.isNotEmpty() }?.let { Uri.fromFile(File(it)) }
    fun file(title: String) = run("choose file with prompt (item 1 of argv)", title)
    fun folder(title: String) = run("choose folder with prompt (item 1 of argv)", title)
    fun save(title: String, name: String) = run("choose file name with prompt (item 1 of argv) default name (item 2 of argv)", title, name)
}

/** WAV here, everything else through the converter of macOS. */
fun decode(context: Context, uri: Uri): Pcm.Clip { val f = uri.file(); Pcm.wav(f.inputStream().use { it.atMost(20_000_000) })?.let { return it }
    val to = File.createTempFile("sound", ".wav", context.cacheDir); try { ask("/usr/bin/afconvert", "-f", "WAVE", "-d", "LEI16", f.path, to.path) ?: error("not a sound"); return Pcm.wav(to.readBytes()) ?: error("not a sound") } finally { to.delete() } }

/** Short cues, and never more than one loop. */
class Sound(private val context: Context, scope: CoroutineScope, say: (Boolean, String) -> Unit, @Suppress("unused") private val onLost: () -> Unit) {
    val store = SoundStore(context, scope, { forget() }, say)
    var muted = false; set(v) { field = v; if (v) { stop(); synchronized(ready) { ready.values.forEach { it.stop() } } } }
    var original = true; set(v) { if (field != v) { field = v; forget() } }
    val hasOriginal get() = store.mine.isNotEmpty() || store.theirs.isNotEmpty()
    private val ready = HashMap<String, Clip>(); private var loop: Clip? = null; private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "sound").apply { isDaemon = true } }
    private fun forget() { worker.execute { synchronized(ready) { ready.values.forEach { it.close() }; ready.clear() } } }
    fun has(cue: String) = hasCue(cue) { file(it) }
    private fun file(cue: String): File? = if (original) loadedCue(store, cue) else null
    private fun clip(cue: String): Clip? = runCatching { val b = file(cue)?.readBytes() ?: context.assets.open(ownCue(cue)).use { it.readBytes() }; val c = Pcm.wav(b)!!
        val x = ByteArray(c.x.size * 2); c.x.forEachIndexed { i, v -> val s = (v * 32767).toInt().coerceIn(-32768, 32767); x[2 * i] = s.toByte(); x[2 * i + 1] = (s shr 8).toByte() }
        AudioSystem.getClip().apply { open(AudioFormat(c.rate.toFloat(), 16, 1, true, false), x, 0, x.size) } }.getOrNull()
    fun prepare(cues: List<String>) = worker.execute { cues.forEach { q -> synchronized(ready) { if (q !in ready) clip(q)?.let { ready[q] = it } } } }
    fun play(cue: String) { if (muted || !has(cue)) return; worker.execute { synchronized(ready) { (ready[cue] ?: clip(cue)?.also { ready[cue] = it })?.run { stop(); framePosition = 0; start() } } } }
    fun loop(cue: String) { stop(); if (muted) return; worker.execute { loop = clip(cue)?.apply { loop(Clip.LOOP_CONTINUOUSLY) } } }
    fun stop() = worker.execute { loop?.run { stop(); close() }; loop = null }
}

/** A Mac has no Health Connect. */
class Health(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") scope: CoroutineScope) {
    val possible = false; val allowed = 0; val readings = emptyList<Reading>(); val day = emptyList<Float>(); val pulse: Int? = null; val recent = mutableStateListOf<Float>(); val sensor: String? = null; val link = ""
    fun refresh() = Unit; fun connect() = Unit; fun disconnect() = Unit; fun forget() = Unit
    fun rows(all: Boolean) = vitals(all, readings, pulse)
    companion object { val WANTED = emptySet<String>() }
}

/** Asks the releases of the project when its window comes to the front. Loads the disk image, compares it with the release and opens it; the user puts the app in its place. */
class Updater(private val app: Context, private val scope: CoroutineScope, private val say: (Boolean, String) -> Unit) {
    private val prefs = app.getSharedPreferences("settings", 0)
    private val due = Due(prefs)
    val pull = false
    val possible = BuildConfig.UPDATES.isNotEmpty()
    var on by mutableStateOf(prefs.getBoolean("updates", true)); private set
    var offer by mutableStateOf<Release?>(null); private set
    var percent by mutableIntStateOf(-1); private set
    fun flip() { on = !on; prefs.edit().putBoolean("updates", on).apply(); if (on) check(true) }
    /** The offer was turned down; now it asks for how long. */
    var leaving by mutableStateOf(false); private set
    fun leave() { if (percent < 0) leaving = true }
    fun later() { offer?.let { due.later(it.version) }; shut() }
    fun skip() { offer?.let { due.skip(it.version) }; shut() }
    private fun shut() { offer = null; leaving = false }
    /** The app comes to the front. */
    fun come() { if (on && offer == null && due.time) check() }
    /** While it asks; for the page that is pulled down. */
    var asking by mutableStateOf(false); private set
    private fun open(url: String) = (URI(url).toURL().openConnection() as HttpURLConnection).apply { connectTimeout = 10000; readTimeout = 20000; setRequestProperty("User-Agent", "app"); if (responseCode == 404) throw java.io.FileNotFoundException(url); if (responseCode != 200) error("HTTP $responseCode") }
    fun check(asked: Boolean = false) { if (possible && (on || asked) && percent < 0 && !asking) { asking = true; scope.launch {
        val got = withContext(Dispatchers.IO) { runCatching { read(open(BuildConfig.UPDATES).inputStream.bufferedReader().use { it.readText() }) } }
        val r = got.getOrNull(); val answered = got.isSuccess || got.exceptionOrNull() is java.io.FileNotFoundException
        asking = false; due.asked()
        if (r != null && newer(r.version, BuildConfig.VERSION_NAME)) { if (asked || due.offers(r.version)) { leaving = false; offer = r } } else if (asked) say(answered, if (answered) "NO NEWER VERSION" else "NO CONNECTION")
    } } }
    private fun read(s: String): Release? { val j = JSONObject(s); val all = j.getJSONArray("assets"); val f = (0 until all.length()).map { all.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".dmg") } ?: return null
        return Release(j.getString("tag_name").removePrefix("v"), newsOf(j), f.getString("browser_download_url"), f.optLong("size"), f.optString("digest").takeIf { it.startsWith("sha256:") }?.substring(7)) }
    fun load() { val r = offer ?: return; if (percent >= 0) return; percent = 0; scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching {
            val file = File(app.cacheDir, "AwayTeamKit-${r.version.filter { it.isDigit() || it == '.' }}.dmg"); val sum = MessageDigest.getInstance("SHA-256"); var n = 0L
            open(r.url).inputStream.use { from -> file.outputStream().use { to -> val b = ByteArray(65536); while (true) { val k = from.read(b); if (k < 0) break; to.write(b, 0, k); sum.update(b, 0, k); n += k; if (r.size > 0) percent = (n * 100 / r.size).toInt().coerceIn(0, 100) } } }
            if (r.sha256 == null || !sum.digest().joinToString("") { "%02x".format(it) }.equals(r.sha256, true)) { file.delete(); error("not the file of the release") }
            ask("/usr/bin/open", file.path) ?: error("cannot be opened")
        }.isSuccess }
        percent = -1; if (ok) offer = null else say(false, "THE UPDATE COULD NOT BE LOADED")
    } }
}
/** Names of the files in resources/font, in place of Android's numbers. */
object R { object font { const val antonio = "antonio"; const val cyrillic = "cyrillic"; const val cyrillic_bold = "cyrillic_bold" } }
/** Android's canvas has this on board. */
fun org.jetbrains.skia.Canvas.drawText(s: String, x: Float, y: Float, p: android.graphics.Paint) = p.draw(this, s, x, y)
/** Folders are plain folders here. */
fun children(context: Context, at: Uri): List<Entry> = at.file().listFiles().orEmpty().map { Entry(it.name, Uri.fromFile(it), it.isDirectory) }
fun nameOf(context: Context, uri: Uri): String? = uri.file().name
