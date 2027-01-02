package tricorder

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.zip.ZipInputStream

/** What an extension may expect of the app. A newer extension that needs more has a higher number and is refused. */
const val EXTENSION_API = 1
/** Only extensions signed with the key of this project are taken, from the store as well as from a file: what runs in the app is not for everybody to add. */
private const val PUBLISHER = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEnj+8x4Y6BDTarjofaqPJewdcL6o6958j4KFaPSmduBT+eCITca3GXZRJo8G8K61yBwb7XSXh18Py0Id5w1BSsA=="
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) private fun bytes(s: String) = kotlin.io.encoding.Base64.decode(s.trim())
fun publisher(key: String = PUBLISHER): PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes(key)))

/** An extension, here or in the store. [size]: how much there is to load. */
class Extension(val id: String, val version: String, val api: Int, private val titles: Map<String, String>, private val texts: Map<String, String>, val url: String = "", val size: Long = 0) {
    private fun Map<String, String>.now() = this[Words.code] ?: this["en"] ?: id
    val title get() = titles.now(); val text get() = texts.now()
    companion object {
        val ID = Regex("[a-z][a-z0-9-]{1,40}"); private val NUMBER = Regex("""\d{1,4}(\.\d{1,4}){0,3}""")
        private fun map(j: JSONObject) = j.keys().asSequence().associateWith { j.getString(it).take(600) }
        fun of(j: JSONObject): Extension { val id = j.getString("id"); val v = j.getString("version"); require(ID.matches(id) && NUMBER.matches(v)) { "name" }; return Extension(id, v, j.getInt("api"), map(j.getJSONObject("title")), map(j.getJSONObject("text")), j.optString("url"), j.optLong("size")) }
    }
}
class NotTaken(val why: String) : Exception(why)

/** Unpacks an extension into the empty folder [into], if the signature is right and each file is the one that was signed. */
fun unpack(from: InputStream, into: File, key: PublicKey = publisher()): Extension {
    val limit = 64 shl 20; val got = HashMap<String, ByteArray>(); var all = 0
    try { ZipInputStream(from.buffered()).use { z -> while (true) { val e = z.nextEntry ?: break; if (e.isDirectory) continue
        if (!Regex("""[A-Za-z0-9_-][A-Za-z0-9._-]{0,80}(/[A-Za-z0-9_-][A-Za-z0-9._-]{0,80}){0,4}""").matches(e.name) || e.name in got || got.size > 2000) throw NotTaken("THIS IS NOT AN EXTENSION")
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16); while (true) { val n = z.read(b); if (n < 0) break; all += n; if (all > limit) throw NotTaken("THIS IS NOT AN EXTENSION"); out.write(b, 0, n) }; got[e.name] = out.toByteArray() } } } catch (e: java.util.zip.ZipException) { throw NotTaken("THIS IS NOT AN EXTENSION") }
    val said = got.remove("extension.json") ?: throw NotTaken("THIS IS NOT AN EXTENSION"); val sign = got.remove("signature") ?: throw NotTaken("THE SIGNATURE IS WRONG")
    if (!runCatching { Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(said); verify(bytes(String(sign, Charsets.US_ASCII))) } }.getOrDefault(false)) throw NotTaken("THE SIGNATURE IS WRONG")
    val j = JSONObject(String(said, Charsets.UTF_8)); val x = Extension.of(j); if (x.api > EXTENSION_API) throw NotTaken("IT NEEDS A NEWER VERSION OF THE APP")
    val files = j.getJSONObject("files"); if (files.keys().asSequence().toSet() != got.keys) throw NotTaken("THE SIGNATURE IS WRONG")
    for ((name, data) in got) if (!MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }.equals(files.getString(name), true)) throw NotTaken("THE SIGNATURE IS WRONG")
    into.mkdirs(); for ((name, data) in got) File(into, name).apply { parentFile!!.mkdirs(); writeBytes(data) }; File(into, "extension.json").writeBytes(said); return x
}

/** The extensions of this device and those that the project offers. [from]: the address of the list, empty without one. */
class Extensions(private val home: File, private val prefs: SharedPreferences, private val from: String, private val scope: CoroutineScope, private val load: (String) -> InputStream, private val told: (Boolean, String) -> Unit) {
    val here = mutableStateListOf<Extension>(); val offered = mutableStateListOf<Extension>(); var off by mutableStateOf(prefs.getStringSet("extensions.off", emptySet())!!.toSet()); private set
    /** What is being done now: the id of an extension, "list", "file" or nothing. */
    var busy by mutableStateOf(""); private set
    var asked by mutableStateOf(false); private set; var failed by mutableStateOf(false); private set
    val possible = from.isNotEmpty()
    init { read() }
    private fun read() { here.clear(); home.listFiles().orEmpty().sortedBy { it.name }.forEach { f -> if (f.name.endsWith(".new") || f.name.endsWith(".old")) { if (f.name.endsWith(".old") && !File(home, f.name.removeSuffix(".old")).exists()) f.renameTo(File(home, f.name.removeSuffix(".old"))) else f.deleteRecursively() } }
        home.listFiles().orEmpty().sortedBy { it.name }.forEach { f -> runCatching { Extension.of(JSONObject(File(f, "extension.json").readText())).takeIf { it.id == f.name && it.api <= EXTENSION_API }?.let(here::add) } } }
    fun on(id: String) = id !in off && here.any { it.id == id }
    fun dir(id: String) = File(home, id)
    fun flip(id: String) { off = if (id in off) off - id else off + id; prefs.edit().putStringSet("extensions.off", off).apply() }
    fun update(id: String) = offered.firstOrNull { o -> o.id == id && here.any { it.id == id && newer(o.version, it.version) } }
    private fun work(what: String, job: suspend () -> Unit) { if (busy.isNotEmpty()) return; busy = what; scope.launch { try { job() } finally { busy = "" } } }
    fun ask() { if (possible) work("list") { val l = withContext(Dispatchers.IO) { runCatching { val a = JSONObject(load(from).use { i -> val b = i.readBytes(); require(b.size < 1_000_000); String(b, Charsets.UTF_8) }).getJSONArray("extensions"); (0 until a.length()).mapNotNull { i -> runCatching { Extension.of(a.getJSONObject(i)) }.getOrNull() }.filter { it.api <= EXTENSION_API } } }; asked = true; failed = l.isFailure; l.getOrNull()?.let { offered.clear(); offered.addAll(it) } } }
    fun get(x: Extension) = work(x.id) { take(x.id) { load(x.url) } }
    fun take(open: () -> InputStream) = work("file") { take(null, open) }
    private suspend fun take(id: String?, open: () -> InputStream) { val done = withContext(Dispatchers.IO) { runCatching { home.mkdirs(); val fresh = File(home, "x.new"); fresh.deleteRecursively()
            try { val x = open().use { unpack(it, fresh) }; if (id != null && x.id != id) throw NotTaken("THIS IS NOT AN EXTENSION"); val to = dir(x.id); val old = File(home, x.id + ".old"); old.deleteRecursively(); if (to.exists() && !to.renameTo(old)) error("old"); if (!fresh.renameTo(to)) { old.renameTo(to); error("new") }; old.deleteRecursively(); x } finally { fresh.deleteRecursively() } } }
        val x = done.getOrNull(); if (x == null) { val e = done.exceptionOrNull(); told(false, if (e is NotTaken) e.why else if (id != null) "NOT LOADED: NO CONNECTION" else "CANNOT BE READ") } else { read(); if (x.id in off) flip(x.id); changed(x.id); told(true, t("INSTALLED: %s", x.title)) } }
    fun remove(id: String) { if (busy.isNotEmpty()) return; changed(id); dir(id).deleteRecursively(); read(); if (id in off) flip(id) }
    /** Its files are other ones now. */
    var changed: (String) -> Unit = { }
}

/** A character that the importer has read. [made]: how the creator had made it, if it has been changed in Foundry since. [left]: what the creator has no place for. */
class Import(val file: String, val person: Person?, val made: Person? = null, val left: List<String> = emptyList(), val error: String = "") { var state by mutableStateOf("") }
fun imports(file: String, answer: JSONObject): List<Import> { val l = answer.optJSONArray("list") ?: return listOf(Import(file, null, error = when (answer.optString("error")) { "ship" -> "A SHIP CAN ONLY BE READ FROM ITS LINK"; "page" -> "THE IMPORTER DID NOT ANSWER"; else -> "THIS IS NO CHARACTER OF THE CREATOR OR OF FOUNDRY" }))
    return (0 until l.length()).map { i -> val j = l.getJSONObject(i); val p = person(j.getString("code")); Import(file, p, j.optString("made").takeIf { it.isNotEmpty() }?.let(::person), j.optJSONArray("left")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(), if (p == null) "CANNOT BE READ" else "") } }
