package tricorder

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/** The cues of one era: community recordings where they lie on this device, otherwise the computed ones that belong to the app. */
class Beeps(private val context: Context) {
    val records = Records(context); var on = true; /** From 0 to 1, beside the volume of the device. */ var loud = 1f
    private val pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val loaded = HashMap<String, Int>(); private val ready = HashSet<Int>(); private var wanted = 0; private var era = Era.TNG
    init { pool.setOnLoadCompleteListener { _, id, s -> if (s == 0) { ready += id; if (wanted == id) { wanted = 0; if (on) pool.play(id, loud, loud, 1, 0, 1f) } } } }
    val theirs get() = recordsIn(records.dir).count { it in Community.FILES }
    private fun id(cue: String): Int? { val c = era.name.lowercase() + "/" + cue; return loaded[c] ?: runCatching { java.io.File(records.dir, "$c.wav").takeIf { it.exists() && c in Community.FILES }?.let { pool.load(it.path, 1) } ?: context.assets.openFd(ownCue(c)).use { pool.load(it, 1) } }.getOrNull()?.also { loaded[c] = it } }
    /** After another era was chosen, or other recordings have come. */
    fun use(e: Era) { era = e; loaded.values.forEach(pool::unload); loaded.clear(); ready.clear(); wanted = 0; if (on) for (c in listOf("key", "open", "close", "ok", "denied")) id(c) }
    fun play(cue: String) { if (!on) return; val i = id(cue) ?: return; if (i in ready) pool.play(i, loud, loud, 1, 0, 1f) else wanted = i }
    fun close() = pool.release()
}
