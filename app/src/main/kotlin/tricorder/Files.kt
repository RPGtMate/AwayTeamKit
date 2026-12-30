package tricorder

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Own notes: Markdown files in the app. */
class Notes(context: Context) {
    val dir = File(context.filesDir, "notes").apply { mkdirs() }
    fun all(): List<File> = dir.listFiles { f -> f.extension == "md" }.orEmpty().sortedByDescending { it.lastModified() }
    fun create(text: String = ""): File { var n = all().size + 1; while (File(dir, "Note $n.md").exists()) n++; return File(dir, "Note $n.md").apply { writeText(text) } }
    fun rename(f: File, name: String): File { val clean = name.replace(Regex("""[/\\:*?"<>|\n]"""), " ").trim().take(80); val to = File(dir, "$clean.md"); return if (clean.isEmpty() || to == f || to.exists() || !f.renameTo(to)) f else to }
}

data class Entry(val name: String, val uri: Uri, val folder: Boolean)
private val READABLE = setOf("md", "markdown", "txt", "text")
/** Folders of the phone, a memory card or a cloud app, opened through the system's own picker. */
class Folder(private val context: Context) {
    private fun query(tree: Uri, id: String): List<Entry> {
        val out = mutableListOf<Entry>(); val c = DocumentsContract.Document.COLUMN_DOCUMENT_ID; val n = DocumentsContract.Document.COLUMN_DISPLAY_NAME; val t = DocumentsContract.Document.COLUMN_MIME_TYPE
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), arrayOf(c, n, t), null, null, null)?.use { while (it.moveToNext()) { val name = it.getString(1) ?: continue; val dir = it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR; if (!name.startsWith(".") && (dir || name.substringAfterLast('.', "").lowercase() in READABLE)) out += Entry(name, DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)), dir) } }
        return out.sortedWith(compareBy({ !it.folder }, { it.name.lowercase() }))
    }
    fun list(at: Uri): List<Entry> = runCatching { query(at, if (DocumentsContract.isDocumentUri(context, at)) DocumentsContract.getDocumentId(at) else DocumentsContract.getTreeDocumentId(at)) }.getOrDefault(emptyList())
    /** For [[links]] between notes. */
    fun find(tree: Uri, name: String): Entry? { val want = name.substringBefore('#').substringAfterLast('/').trim().lowercase(); val todo = ArrayDeque(listOf(tree)); var seen = 0; while (todo.isNotEmpty() && seen++ < 400) for (e in list(todo.removeFirst())) { if (e.folder) todo += e.uri else if (e.name.substringBeforeLast('.').lowercase() == want) return e }; return null }
    fun read(uri: Uri): String? = runCatching { context.contentResolver.openInputStream(uri)!!.use { i -> val b = ByteArray(4_000_000); var n = 0; while (n < b.size) { val k = i.read(b, n, b.size - n); if (k < 0) break; n += k }; String(b, 0, n, Charsets.UTF_8).removePrefix("\uFEFF") } }.getOrNull()
    fun name(uri: Uri): String = runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use { it.moveToFirst(); it.getString(0) } }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "FILE"
}

/** Everything that is the owner's, in one zip file. [lists]: small texts by name; [dirs]: folders of files by name. */
object Backup {
    private const val MARK = "tricorder.txt"
    private const val MAX_FILE = 64L shl 20; private const val MAX_ALL = 512L shl 20; private const val MAX_COUNT = 20_000
    fun write(out: OutputStream, lists: Map<String, String>, dirs: Map<String, File>) = ZipOutputStream(out.buffered()).use { z ->
        fun put(name: String, write: () -> Unit) { z.putNextEntry(ZipEntry(name)); write(); z.closeEntry() }
        put(MARK) { z.write("1".toByteArray()) }
        lists.forEach { (name, text) -> put(name) { z.write(text.toByteArray()) } }
        dirs.forEach { (name, dir) -> dir.listFiles().orEmpty().filter { it.isFile }.forEach { f -> put("$name/${f.name}") { f.inputStream().use { it.copyTo(z) } } } }
    }
    /** The lists for the caller, and how many files were new. Files go into [dirs] at once. Null: it is something else. */
    fun read(input: InputStream, names: Set<String>, dirs: Map<String, File>): Pair<Map<String, String>, Int>? = ZipInputStream(input.buffered()).use { z ->
        if (z.nextEntry?.name != MARK) return null
        val lists = mutableMapOf<String, String>(); var added = 0; var all = 0L; var count = 0
        while (true) {
            val e = z.nextEntry ?: break; if (e.isDirectory) continue
            val b = java.io.ByteArrayOutputStream(); val part = ByteArray(1 shl 16)
            while (true) { val n = z.read(part); if (n < 0) break; b.write(part, 0, n); all += n; require(b.size() <= MAX_FILE && all <= MAX_ALL) { "too big" } }
            require(++count <= MAX_COUNT) { "too many" }
            val dir = dirs[e.name.substringBefore('/', "")]
            if (e.name in names) lists[e.name] = b.toString("UTF-8") else if (dir != null && place(dir, e.name.substringAfter('/'), b.toByteArray())) added++
        }
        lists to added
    }
    /** Never over another file: the same name with other contents gets a number. */
    fun place(dir: File, name: String, bytes: ByteArray): Boolean {
        val clean = name.replace(Regex("""[/\\:*?"<>|\p{Cntrl}]"""), " ").trim().trimStart('.').takeLast(120).ifEmpty { return false }
        dir.mkdirs(); val end = clean.substringAfterLast('.', ""); val stem = if (end.isEmpty()) clean else clean.dropLast(end.length + 1)
        for (n in 1..999) { val f = File(dir, (if (n == 1) stem else "$stem ($n)") + if (end.isEmpty()) "" else ".$end"); if (!f.exists()) { f.writeBytes(bytes); return true }; if (f.length() == bytes.size.toLong() && f.readBytes().contentEquals(bytes)) return false }
        return false
    }
}
