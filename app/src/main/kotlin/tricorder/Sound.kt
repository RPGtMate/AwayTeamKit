package tricorder

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import kotlinx.coroutines.CoroutineScope
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Short cues through SoundPool, and never more than one loop. A cue that the chosen set lacks comes from the computed one. */
class Sound(private val context: Context, scope: CoroutineScope, say: (Boolean, String) -> Unit, private val onLost: () -> Unit) {
    /** What was loaded into the app; [prepare] has the cues that are wanted soon. */
    val store = SoundStore(context, scope, { forget(); prepare(soon) }, say); private var soon: List<String> = emptyList()
    var muted = false; set(v) { field = v; if (v) track?.setVolume(0f) else track?.setVolume(1f) }
    var original = true; set(v) { if (field != v) { field = v; forget() } }
    private fun forget() { loaded.values.forEach(pool::unload); loaded.clear(); ready.clear(); wanted = 0 }
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attributes).build()
    private val loaded = HashMap<String, Int>(); private val ready = HashSet<Int>(); private var wanted = 0
    private val manager = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) { stop(); onLost() } }.build()
    private var track: AudioTrack? = null
    val hasOriginal get() = store.mine.isNotEmpty() || store.theirs.isNotEmpty()

    init { pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) { ready += id; if (wanted == id) { wanted = 0; start(id) } } } }

    /** The one the app made itself: of the era or device, else the common one. */
    private fun own(cue: String): String { if (cue in SPECIAL) return "sounds/synth/$cue.wav"
        val plain = when (cue.substringAfter('/')) { "ok" -> "result"; "denied" -> "alert"; "alarm" -> "alarm"; "yellow" -> "yellow"; "on" -> "open"; "off" -> "close"; "busy" -> "padd"; else -> if (!ofDevice(cue) && !cue.endsWith("open") && !cue.endsWith("close")) "padd" else cue.substringAfter('/') }
        return "sounds/synth/$plain.wav"
    }
    /** An older device takes only the user's own common files, never a recording of a later one. */
    private fun file(cue: String) = if (original) store.file(cue) ?: (if (ofDevice(cue) && cue.substringAfter('/') in store.mine) store.file(cue.substringAfter('/')) else null) else null
    private fun id(cue: String): Int? = loaded[cue] ?: runCatching { file(cue)?.let { pool.load(it.path, 1) } ?: context.assets.openFd(own(cue)).use { pool.load(it, 1) } }.getOrNull()?.also { loaded[cue] = it }
    fun prepare(cues: List<String>) { soon = cues; cues.forEach(::id) }
    private fun start(id: Int) { pool.play(id, 1f, 1f, 1, 0, 1f) }
    fun play(cue: String) { if (muted) return; val id = id(cue) ?: return; if (id in ready) start(id) else wanted = id }

    fun loop(cue: String) {
        stop(); val bytes = runCatching { file(cue)?.readBytes() }.getOrNull() ?: context.assets.open(own(cue)).use { it.readBytes() }
        // 44 bytes of head, then 16-bit mono at 44.1 kHz: tools/sounds.py and Pcm.cue write nothing else.
        val pcm = ShortArray((bytes.size - 44) / 2); ByteBuffer.wrap(bytes, 44, pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
        if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        track = AudioTrack.Builder().setAudioAttributes(attributes).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(44100).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).build()
            .apply { write(pcm, 0, pcm.size); setLoopPoints(0, pcm.size, -1); setVolume(if (muted) 0f else 1f); play() }
    }
    fun stop() { track?.run { setVolume(0f); pause(); release() }; if (track != null) manager.abandonAudioFocusRequest(focus); track = null }
}
