package tricorder

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Plain WAV here, everything else through the decoders of Android. */
fun decode(context: Context, uri: Uri): Pcm.Clip {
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
