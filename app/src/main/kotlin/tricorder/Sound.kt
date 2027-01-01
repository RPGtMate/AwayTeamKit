package tricorder

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Build.VERSION.SDK_INT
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
    private val manager = context.service(AudioManager::class.java)!!
    private val lost = AudioManager.OnAudioFocusChangeListener { if (it < 0) { stop(); onLost() } }
    private val focus: Any? = if (SDK_INT >= 26) AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).setOnAudioFocusChangeListener(lost).build() else null
    @Suppress("DEPRECATION") private fun take() = if (SDK_INT >= 26) manager.requestAudioFocus(focus as AudioFocusRequest) else manager.requestAudioFocus(lost, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
    @Suppress("DEPRECATION") private fun give() { if (SDK_INT >= 26) manager.abandonAudioFocusRequest(focus as AudioFocusRequest) else manager.abandonAudioFocus(lost) }
    private var track: AudioTrack? = null
    val hasOriginal get() = store.mine.isNotEmpty() || store.theirs.isNotEmpty()

    init { pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) { ready += id; if (wanted == id) { wanted = 0; if (!muted) start(id) } } } }

    fun has(cue: String) = hasCue(cue) { file(it) }
    private fun file(cue: String): java.io.File? = if (original) loadedCue(store, cue) else null
    private fun id(cue: String): Int? = loaded[cue] ?: runCatching { file(cue)?.let { pool.load(it.path, 1) } ?: context.assets.openFd(ownCue(cue)).use { pool.load(it, 1) } }.getOrNull()?.also { loaded[cue] = it }
    fun prepare(cues: List<String>) { soon = cues; cues.forEach(::id) }
    private fun start(id: Int) { pool.play(id, 1f, 1f, 1, 0, 1f) }
    fun play(cue: String) { if (muted || !has(cue)) return; val id = id(cue) ?: return; if (id in ready) start(id) else wanted = id }

    fun loop(cue: String) {
        stop(); val bytes = runCatching { file(cue)?.readBytes() }.getOrNull() ?: context.assets.open(ownCue(cue)).use { it.readBytes() }
        // 44 bytes of head, then 16-bit mono at 44.1 kHz: tools/sounds.py and Pcm.cue write nothing else.
        val pcm = ShortArray((bytes.size - 44) / 2); ByteBuffer.wrap(bytes, 44, pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
        if (take() != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        track = AudioTrack(attributes, AudioFormat.Builder().setSampleRate(44100).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            pcm.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
            .apply { write(pcm, 0, pcm.size); setLoopPoints(0, pcm.size, -1); setVolume(if (muted) 0f else 1f); play() }
    }
    fun stop() { track?.run { setVolume(0f); pause(); release() }; if (track != null) give(); track = null }
}
