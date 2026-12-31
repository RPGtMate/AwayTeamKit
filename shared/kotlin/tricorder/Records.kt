package tricorder

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection

/** The cues whose files lie in [d]. */
fun recordsIn(d: File): Set<String> = d.walkTopDown().filter { it.extension == "wav" }.map { it.relativeTo(d).path.removeSuffix(".wav") }.toSet()
fun putRecord(dir: File, cue: String, bytes: ByteArray) { val f = File(dir, "$cue.wav"); f.parentFile!!.mkdirs(); val t = File(f.path + ".new"); t.writeBytes(bytes); check(t.renameTo(f)) }
/** The site is there, the file is not. */
class Refused : Exception()

/** The community recordings that lie in the storage of this app: loaded from the sites, or taken over from another app of the project. Without any state of a screen; for a background thread. */
class Records(private val context: Context) {
    val dir = File(context.filesDir, "sounds/community"); private val notes = context.getSharedPreferences("sounds", 0)
    private val current get() = notes.getString("loaded", null) == Community.STAMP
    fun <T> ask(url: String, method: String, use: (HttpURLConnection) -> T): T { val c = Trust.open(context, url); try { c.requestMethod = method; c.connectTimeout = 10000; c.readTimeout = 20000; c.setRequestProperty("User-Agent", "app"); val r = c.responseCode
        if (r >= 500) throw IOException("$r"); if (r != 200 || c.contentType.orEmpty().startsWith("text/")) throw Refused(); return use(c) } finally { c.disconnect() } }

    /** The cues that no source had, or null without a connection. What a sibling has is not loaded again. [auto]: only what is still missing here. */
    fun download(auto: Boolean, step: (Int) -> Unit): Set<String>? {
        val taken = if (current) emptySet() else Siblings.take(context, dir)
        val want = Community.FILES - taken - (if (auto && current) recordsIn(dir) else emptySet())
        val none = if (want.isEmpty()) emptySet() else Community.gather(want, step) { url, cues ->
            val b = try { ask(url.substringBefore('#'), "GET") { c -> c.inputStream.use { it.atMost(6_000_000) } } } catch (e: Refused) { return@gather emptySet() } catch (e: IOException) { return@gather null }
            val clip = runCatching { Pcm.wav(b) ?: File(context.cacheDir, "sound.part").let { f -> f.writeBytes(b); try { decode(context, Uri.fromFile(f)) } finally { f.delete() } } }.getOrNull()?.let { Community.part(url, it) }
            cues.filter { c -> clip != null && Pcm.cue(clip, c)?.let { putRecord(dir, c, it) } != null }.toSet()
        } ?: return null
        done(none); return none
    }
    private fun done(none: Set<String>) { dir.walkTopDown().filter { it.isFile && it.relativeTo(dir).path.removeSuffix(".wav") !in Community.FILES }.toList().forEach { it.delete() }
        notes.edit().putString("loaded", Community.STAMP).putStringSet("missing", none).putBoolean("apart", false).commit() }
    val loaded get() = notes.getString("loaded", null) != null
    /** Loaded once, but the list has changed since. */
    val old get() = loaded && !current
    /** At a start: true if recordings of a sibling came in. Not after the user has deleted them here. */
    fun meet(): Boolean { if (current || notes.getBoolean("apart", false)) return false; val got = Siblings.take(context, dir); if (got.isEmpty()) return false; done(Community.FILES.keys - got); return true }
    fun clear() { dir.deleteRecursively(); notes.edit().remove("loaded").putBoolean("apart", true).commit() }
}
