/* The small part of Android that the shared source uses, on top of plain Java: files, settings, assets, addresses. */
@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER", "unused")
package android.content

import android.content.res.Resources
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Properties

open class Context {
    val filesDir = File(System.getProperty("user.home"), "Library/Application Support/AwayTeamKit").apply { mkdirs() }
    val cacheDir = File(System.getProperty("user.home"), "Library/Caches/AwayTeamKit").apply { mkdirs() }
    val applicationContext get() = this
    val assets = Assets(); val resources = Resources(); val contentResolver = ContentResolver(this)
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = synchronized(open) { open.getOrPut(name) { SharedPreferences(File(filesDir, "$name.properties")) } }
    @JvmName("sensors") fun getSystemService(c: Class<android.hardware.SensorManager>) = android.hardware.SensorManager()
    @JvmName("vibrator") fun getSystemService(c: Class<android.os.Vibrator>): android.os.Vibrator? = null
    fun startActivity(i: Intent) = i.run()
    companion object { const val MODE_PRIVATE = 0; private val open = HashMap<String, SharedPreferences>() }
}
class Assets {
    private fun url(name: String) = Context::class.java.getResource("/assets/$name")
    fun open(name: String): InputStream = url(name)?.openStream() ?: throw java.io.FileNotFoundException(name)
    fun openFd(name: String) = Fd(url(name)?.openConnection()?.contentLengthLong ?: throw java.io.FileNotFoundException(name))
    fun list(dir: String): Array<String>? = open("$dir/.list").bufferedReader().readLines().filter { it.isNotEmpty() }.toTypedArray()
    class Fd(val length: Long) : java.io.Closeable { override fun close() = Unit }
}
/** One file for each name, written at each change. */
class SharedPreferences(private val file: File) {
    private val all = Properties().apply { if (file.exists()) runCatching { file.inputStream().use(::load) } }
    fun getString(k: String, d: String?): String? = all.getProperty(k) ?: d
    fun getBoolean(k: String, d: Boolean) = all.getProperty(k)?.toBooleanStrictOrNull() ?: d
    fun getInt(k: String, d: Int) = all.getProperty(k)?.toIntOrNull() ?: d
    fun getLong(k: String, d: Long) = all.getProperty(k)?.toLongOrNull() ?: d
    fun getStringSet(k: String, d: Set<String>?): Set<String>? = all.getProperty(k)?.split('\n')?.filter { it.isNotEmpty() }?.toSet() ?: d
    fun edit() = Editor()
    inner class Editor {
        private val to = mutableListOf<() -> Unit>()
        private fun put(k: String, v: Any?) = apply { to += { if (v == null) all.remove(k) else all.setProperty(k, "$v") } }
        fun putString(k: String, v: String?) = put(k, v); fun putBoolean(k: String, v: Boolean) = put(k, v); fun putInt(k: String, v: Int) = put(k, v); fun putLong(k: String, v: Long) = put(k, v); fun putStringSet(k: String, v: Set<String>?) = put(k, v?.joinToString("\n"))
        fun remove(k: String) = put(k, null); fun clear() = apply { to += { all.clear() } }
        fun commit(): Boolean { apply(); return true }; fun apply() = synchronized(all) { to.forEach { it() }; val t = File(file.path + ".new"); t.outputStream().use { all.store(it, null) }; t.renameTo(file); Unit }
    }
}
class ContentValues { val map = HashMap<String, Any?>(); fun put(k: String, v: Any?) { map[k] = v } }
class ContentResolver(private val c: Context) {
    fun openInputStream(u: Uri): InputStream? = u.file().inputStream()
    fun openOutputStream(u: Uri, mode: String = "w"): OutputStream? = u.file().outputStream()
    /** Only used for the folder of downloads: a new name when the file is there. */
    fun insert(where: Uri, v: ContentValues): Uri? { val dir = where.file().apply { mkdirs() }; val name = v.map["_display_name"].toString(); val end = name.substringAfterLast('.', ""); val stem = if (end.isEmpty()) name else name.dropLast(end.length + 1)
        return Uri.fromFile((1..999).map { File(dir, (if (it == 1) stem else "$stem ($it)") + if (end.isEmpty()) "" else ".$end") }.first { !it.exists() }) }
    fun update(u: Uri, v: ContentValues, where: String?, args: Array<String>?) = 0
}
/** What another program shall do: open an address or a file; a shared text goes to the clipboard. */
class Intent(val action: String, var data: Uri? = null) {
    val extras = HashMap<String, String?>()
    fun addCategory(c: String) = this; fun addFlags(f: Int) = this; fun setPackage(p: String) = this; fun setType(t: String) = this
    fun setDataAndType(u: Uri, t: String) = apply { data = u }
    fun putExtra(k: String, v: String?) = apply { extras[k] = v }
    internal fun run() {
        val d = data
        if (d != null) { val r = ProcessBuilder("/usr/bin/open", if (d.scheme == "file") d.file().path else d.toString()).redirectErrorStream(true).start(); r.outputStream.close(); if (!r.waitFor(10, java.util.concurrent.TimeUnit.SECONDS) || r.exitValue() != 0) error("nothing opens it") }
        else extras[EXTRA_TEXT]?.let { t -> val p = ProcessBuilder("/usr/bin/pbcopy").apply { environment()["LC_CTYPE"] = "UTF-8" }.start(); p.outputStream.use { it.write(t.toByteArray()) } }
    }
    companion object { const val ACTION_VIEW = "view"; const val ACTION_SEND = "send"; const val EXTRA_TEXT = "text"; const val EXTRA_SUBJECT = "subject"; const val CATEGORY_BROWSABLE = ""; const val FLAG_GRANT_READ_URI_PERMISSION = 0
        fun createChooser(i: Intent, title: String?) = i }
}
