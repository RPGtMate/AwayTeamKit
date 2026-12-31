package tricorder

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.graphics.Typeface
import android.hardware.SensorManager
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.webkit.WebResourceError
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

// What the Android app does in another way on older phones (its Old.kt); a Mac has one way only.

@JvmName("sensors") fun Context.service(c: Class<SensorManager>): SensorManager? = getSystemService(c)
@JvmName("vibrator") fun Context.service(c: Class<Vibrator>): Vibrator? = getSystemService(c)
fun Vibrator.buzz(ms: Long) = vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))

fun deviceFace(c: Context): Typeface = Typeface.create(c.resources.getFont(R.font.antonio), 600, false)
fun cyrillicFace(c: Context): Typeface = c.resources.getFont(R.font.cyrillic_bold)
fun printFace(): Typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 600, false)
@OptIn(ExperimentalTextApi::class) fun paddFonts(): List<Font> = listOf(400, 700).map { Font(R.font.antonio, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) }

val WebResourceError.words: String get() = description.toString()
const val WEB_NEEDED = 0
@Suppress("UNUSED_PARAMETER") fun webTooOld(c: Context) = false

@Suppress("UNUSED_PARAMETER") fun maySave(a: Activity) = true
fun toDownloads(c: Context, name: String, mime: String, bytes: ByteArray): Uri {
    val r = c.contentResolver; val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, mime); put(MediaStore.Downloads.IS_PENDING, 1) }) ?: error("no place")
    r.openOutputStream(uri)!!.use { it.write(bytes) }; r.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null); return uri
}

object Trust { @Suppress("UNUSED_PARAMETER") fun open(c: Context, url: String) = java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection }
@Suppress("UNUSED_PARAMETER") open class Client(failed: (String, String) -> Unit) : android.webkit.WebViewClient()
/** There is no second app on the Mac. */
@Suppress("UNUSED_PARAMETER") object Siblings { fun take(c: Context, dir: java.io.File): Set<String> = emptySet() }
