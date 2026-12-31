package tricorder

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build.VERSION.SDK_INT
import android.os.Environment
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.webkit.WebResourceError
import android.webkit.WebView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.webkit.WebViewCompat
import java.io.File

// Everything that is done in another way on older phones, from Android 5.1 on. The Mac version has a file of the same name.

fun <T : Any> Context.service(c: Class<T>): T? = ContextCompat.getSystemService(this, c)

@Suppress("DEPRECATION") fun Vibrator.buzz(ms: Long) { if (SDK_INT >= 26) vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) else vibrate(ms) }

/** Before Android 8 a font has one weight only: the bold one is a file of its own. */
fun deviceFace(c: Context): Typeface = if (SDK_INT >= 28) Typeface.create(c.resources.getFont(R.font.antonio), 600, false) else ResourcesCompat.getFont(c, R.font.antonio_bold)!!
fun cyrillicFace(c: Context): Typeface = ResourcesCompat.getFont(c, R.font.cyrillic_bold)!!
fun printFace(): Typeface = if (SDK_INT >= 28) Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 600, false) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
@OptIn(ExperimentalTextApi::class) fun paddFonts(): List<Font> = if (SDK_INT < 26) listOf(Font(R.font.antonio, FontWeight.Normal), Font(R.font.antonio_bold, FontWeight.Bold))
    else listOf(400, 700).map { Font(R.font.antonio, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) }

val WebResourceError.words: String get() = if (SDK_INT >= 23) description.toString() else t("The page cannot be opened.")

/** The creator needs a web view of 2021 or later. Android 5 to 9 get it from the store, not with the system. */
const val WEB_NEEDED = 93
fun webTooOld(c: Context): Boolean = (WebViewCompat.getCurrentWebViewPackage(c)?.versionName?.substringBefore('.')?.toIntOrNull() ?: return SDK_INT < 24) < WEB_NEEDED

/** Before Android 10 a file for the public folder needs a permission. */
fun maySave(a: Activity): Boolean = SDK_INT >= 29 || ContextCompat.checkSelfPermission(a, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
/** Puts a file into the downloads of the phone and gives an address that other apps may open. */
fun toDownloads(c: Context, name: String, mime: String, bytes: ByteArray): Uri {
    if (SDK_INT >= 29) { val r = c.contentResolver; val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, mime); put(MediaStore.Downloads.IS_PENDING, 1) }) ?: error("no place")
        r.openOutputStream(uri)!!.use { it.write(bytes) }; r.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null); return uri }
    @Suppress("DEPRECATION") val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
    val end = name.substringAfterLast('.', ""); val stem = name.removeSuffix(".$end"); val f = generateSequence(1) { it + 1 }.map { File(dir, (if (it == 1) stem else "$stem ($it)") + if (end.isEmpty()) "" else ".$end") }.first { !it.exists() }
    f.writeBytes(bytes); android.media.MediaScannerConnection.scanFile(c, arrayOf(f.path), arrayOf(mime), null)
    return FileProvider.getUriForFile(c, c.packageName + ".files", f)
}
