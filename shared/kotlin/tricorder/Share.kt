package tricorder

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/** Lends the community recordings to the other apps of the project. Only an app with the same signature gets the permission, and only names from the list are answered. */
class Share : ContentProvider() {
    private val dir get() = Records(context!!).dir
    override fun onCreate() = true
    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor = MatrixCursor(arrayOf("cue", "stamp")).apply {
        val stamp = context!!.getSharedPreferences("sounds", 0).getString("loaded", null) ?: return@apply; for (c in recordsIn(dir)) if (c in Community.FILES) addRow(arrayOf(c, stamp)) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor { val cue = uri.path.orEmpty().trim('/'); if (mode != "r" || cue !in Community.FILES) throw FileNotFoundException(); return ParcelFileDescriptor.open(File(dir, "$cue.wav"), ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun getType(uri: Uri) = "audio/x-wav"
    override fun insert(uri: Uri, v: ContentValues?) = null
    override fun delete(uri: Uri, w: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, w: String?, a: Array<String>?) = 0
}
object Siblings {
    private val APPS = listOf("org.handscanner.tr580", "org.handscanner.padd")
    /** Copies what a sibling has of the present list into [dir] and names it. */
    fun take(c: Context, dir: File): Set<String> { val got = mutableSetOf<String>()
        for (app in APPS) if (app != c.packageName) runCatching { val at = Uri.parse("content://$app.sounds")
            val cues = c.contentResolver.query(at, null, null, null, null)?.use { q -> generateSequence { if (q.moveToNext()) q.getString(0) to q.getString(1) else null }.toList() }.orEmpty()
            for ((cue, stamp) in cues) if (stamp == Community.STAMP && cue in Community.FILES && cue !in got) runCatching { putRecord(dir, cue, c.contentResolver.openInputStream(Uri.withAppendedPath(at, cue))!!.use { it.atMost(6_000_000) }); got += cue } }
        return got }
}
