package tricorder

import android.content.Context
import android.os.Build.VERSION.SDK_INT
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.xml.parsers.DocumentBuilderFactory

class Entrance(val login: String, val endpoint: String, val token: String)
class Collection(val path: String, val name: String, val color: Int, val events: Boolean, val tasks: Boolean, val writable: Boolean)
/** One file on the server: where it lies, its version, its text. */
class Item(val path: String, val tag: String, val data: String)

/** What WebDAV answers. No document type is accepted, so nothing from outside can be drawn in. */
object Dav {
    private const val D = "DAV:"; private const val C = "urn:ietf:params:xml:ns:caldav"; private const val A = "urn:ietf:params:xml:ns:carddav"; private const val I = "http://apple.com/ns/ical/"
    private fun Element.under(ns: String, n: String): List<Element> = getElementsByTagNameNS(ns, n).let { l -> (0 until l.length).map { l.item(it) as Element } }
    private fun responses(xml: String): List<Element> { if ("<!DOCTYPE" in xml || "<!ENTITY" in xml) throw IOException("document type"); return DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(xml.byteInputStream()).documentElement.under(D, "response") }
    private fun Element.first(ns: String, n: String) = under(ns, n).firstOrNull()?.textContent?.trim().orEmpty()
    fun color(s: String): Int = Regex("#([0-9a-fA-F]{6})").find(s)?.let { (0xFF000000 or it.groupValues[1].toLong(16)).toInt() } ?: 0
    fun collections(xml: String, books: Boolean): List<Collection> = responses(xml).mapNotNull { r ->
        if (r.under(if (books) A else C, if (books) "addressbook" else "calendar").isEmpty()) return@mapNotNull null
        val kinds = r.under(C, "comp").map { it.getAttribute("name").uppercase() }; val may = r.under(D, "privilege").flatMap { p -> (0 until p.childNodes.length).mapNotNull { (p.childNodes.item(it) as? Element)?.localName } }
        val path = r.first(D, "href"); Collection(path, r.first(D, "displayname").ifEmpty { path.trimEnd('/').substringAfterLast('/') }, color(r.first(I, "calendar-color")), "VEVENT" in kinds || kinds.isEmpty(), "VTODO" in kinds || kinds.isEmpty(), "write" in may || "write-content" in may || "all" in may) }
    fun items(xml: String, books: Boolean) = responses(xml).mapNotNull { r -> val d = r.first(if (books) A else C, if (books) "address-data" else "calendar-data"); if (d.isEmpty()) null else Item(r.first(D, "href"), r.first(D, "getetag"), d) }
    const val LIST = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:" xmlns:c="$C" xmlns:i="$I"><d:prop><d:resourcetype/><d:displayname/><i:calendar-color/><c:supported-calendar-component-set/><d:current-user-privilege-set/></d:prop></d:propfind>"""
    /** The server unrolls what repeats. */
    fun events(from: Long, to: Long) = """<?xml version="1.0"?><c:calendar-query xmlns:d="DAV:" xmlns:c="$C"><d:prop><d:getetag/><c:calendar-data><c:expand start="${ICal.stamp(from)}" end="${ICal.stamp(to)}"/></c:calendar-data></d:prop><c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VEVENT"><c:time-range start="${ICal.stamp(from)}" end="${ICal.stamp(to)}"/></c:comp-filter></c:comp-filter></c:filter></c:calendar-query>"""
    const val TASKS = """<?xml version="1.0"?><c:calendar-query xmlns:d="DAV:" xmlns:c="$C"><d:prop><d:getetag/><c:calendar-data/></d:prop><c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VTODO"><c:prop-filter name="COMPLETED"><c:is-not-defined/></c:prop-filter></c:comp-filter></c:comp-filter></c:filter></c:calendar-query>"""
    /** Without the pictures, which would be most of it. */
    const val PEOPLE = """<?xml version="1.0"?><a:addressbook-query xmlns:d="DAV:" xmlns:a="$A"><d:prop><d:getetag/><a:address-data><a:prop name="VERSION"/><a:prop name="FN"/><a:prop name="ORG"/><a:prop name="TEL"/><a:prop name="EMAIL"/></a:address-data></d:prop><a:filter/></a:addressbook-query>"""
}

/** A Nextcloud, over its own protocols and with a password that the server made only for this app. Everything here is for a background thread. */
class Cloud(private val context: Context) {
    class Denied : IOException("denied")
    class Clash : IOException("changed on the server")
    private val prefs = context.getSharedPreferences("cloud", 0); private val store = File(context.filesDir, "cloud.json")
    private val http by lazy { val (f, m) = Trust.factory(context); OkHttpClient.Builder().sslSocketFactory(f, m).connectTimeout(12, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).followSslRedirects(false).build() }
    val server get() = prefs.getString("server", "").orEmpty(); private val user get() = prefs.getString("user", "").orEmpty()
    val on get() = server.isNotEmpty()

    companion object { private const val AGENT = "PADDLauncher"; private val XML = "application/xml; charset=utf-8".toMediaType(); private val CAL = "text/calendar; charset=utf-8".toMediaType()
        /** What was typed, as an address: always encrypted, without what follows the folder of the cloud. */
        fun address(s: String): String? { val x = s.trim().removeSuffix("/").substringBefore("/index.php").substringBefore("/remote.php"); val u = (if ("://" in x) x else "https://$x").toHttpUrlOrNull() ?: return null
            return if (x.isEmpty() || !u.isHttps && !BuildConfig.INSPECT || u.username.isNotEmpty()) null else u.newBuilder().query(null).fragment(null).build().toString().trimEnd('/') } }

    private fun <T> send(r: Request.Builder, ok: IntRange = 200..299, use: (String) -> T): T = http.newCall(r.header("User-Agent", AGENT).build()).execute().use { a ->
        if (a.code == 401 || a.code == 403) throw Denied(); if (a.code == 412) throw Clash(); if (a.code !in ok) throw IOException("HTTP ${a.code}")
        val s = a.body!!.source(); s.request(15_000_000L + 1); if (s.buffer.size > 15_000_000) throw IOException("too large"); use(s.readUtf8()) }

    /** Nextcloud's own way in: the user confirms in a browser, here or on another device, and no password is typed into this app. */
    fun knock(server: String): Entrance = send(Request.Builder().url("$server/index.php/login/v2").post(ByteArray(0).toRequestBody())) { JSONObject(it).let { j -> val p = j.getJSONObject("poll"); val e = Entrance(j.getString("login"), p.getString("endpoint"), p.getString("token"))
        val host = server.toHttpUrlOrNull()!!; for (a in listOf(e.login, e.endpoint)) { val u = a.toHttpUrlOrNull(); if (u == null || u.host != host.host || host.isHttps && !u.isHttps) throw IOException("another host") }; e } }
    /** True once the user has agreed. */
    fun answered(e: Entrance): Boolean = try { send(Request.Builder().url(e.endpoint).post(okhttp3.FormBody.Builder().add("token", e.token).build())) { JSONObject(it).let { j -> enter(address(j.getString("server")) ?: throw IOException("address"), j.getString("loginName"), j.getString("appPassword")) }; true } } catch (x: IOException) { if (x.message == "HTTP 404") false else throw x }
    /** Tries name and password before it keeps them. */
    fun enter(server: String, name: String, word: String) { val id = send(Request.Builder().url("$server/ocs/v2.php/cloud/user?format=json").header("OCS-APIRequest", "true").header("Authorization", Credentials.basic(name, word, Charsets.UTF_8))) { JSONObject(it).getJSONObject("ocs").getJSONObject("data").getString("id") }
        // A normal password is changed into one that the server makes only for this app; a 403 means that it was such a one already.
        val own = try { send(Request.Builder().url("$server/ocs/v2.php/core/getapppassword?format=json").header("OCS-APIRequest", "true").header("Authorization", Credentials.basic(name, word, Charsets.UTF_8))) { JSONObject(it).getJSONObject("ocs").getJSONObject("data").getString("apppassword") } } catch (e: Denied) { word }
        prefs.edit().putString("server", server).putString("name", name).putString("user", id).putString("word", Vault.close(own)).commit() }
    fun leave() { runCatching { send(auth("$server/ocs/v2.php/core/apppassword").header("OCS-APIRequest", "true").delete()) { } }; synchronized(this) { prefs.edit().clear().commit(); store.delete() } }

    private fun auth(url: String): Request.Builder { val u = url.toHttpUrlOrNull() ?: throw IOException("address"); val own = server.toHttpUrlOrNull()!!; if (u.host != own.host || u.port != own.port || u.scheme != own.scheme) throw IOException("another host")
        return Request.Builder().url(u).header("Authorization", Credentials.basic(prefs.getString("name", "")!!, try { Vault.open(prefs.getString("word", "")!!) } catch (e: Exception) { throw Denied() }, Charsets.UTF_8)) }
    /** [path] is what the server itself has named, from its root. */
    private fun at(path: String): String = server.toHttpUrlOrNull()!!.resolve(path)?.toString() ?: throw IOException("address")
    private fun home(kind: String): String { val u: HttpUrl.Builder = server.toHttpUrlOrNull()!!.newBuilder().addPathSegments("remote.php/dav/$kind").addPathSegment(user).addPathSegment(""); return u.build().toString() }
    private fun dav(method: String, url: String, body: String) = send(auth(url).header("Depth", "1").method(method, body.toRequestBody(XML))) { it }

    /** Reads everything anew and keeps it for the time without a connection. One list that fails does not take the others along, and keeps what it had. */
    fun load(now: Long, days: Int) { val whose = prefs.getString("word", "")
        val lists = Dav.collections(dav("PROPFIND", home("calendars"), Dav.LIST), false); val books = Dav.collections(dav("PROPFIND", home("addressbooks/users"), Dav.LIST), true)
        val from = now - 86400000L; val to = now + days * 86400000L; val events = JSONArray(); val tasks = JSONArray(); val people = JSONArray(); val where = JSONArray(); val failed = JSONArray()
        val old = runCatching { JSONObject(store.readText()) }.getOrNull(); fun again(n: String, from: String, to: JSONArray) { val a = old?.optJSONArray(n) ?: return; for (i in 0 until a.length()) a.optJSONObject(i)?.takeIf { it.optString("from") == from }?.let(to::put) }
        for (c in lists) { fun part(n: String, to: JSONArray, what: () -> Unit) = try { what() } catch (e: Denied) { throw e } catch (e: Exception) { failed.put(c.name); again(n, c.path, to) }
            if (c.events) part("events", events) { for (i in Dav.items(dav("REPORT", at(c.path), Dav.events(from, to)), false)) events.put(JSONObject().put("from", c.path).put("list", c.name).put("color", c.color).put("data", i.data)) }
            if (c.tasks) { if (c.writable) where.put(JSONObject().put("path", c.path).put("name", c.name)); part("tasks", tasks) { for (i in Dav.items(dav("REPORT", at(c.path), Dav.TASKS), false)) tasks.put(JSONObject().put("from", c.path).put("list", c.name).put("color", c.color).put("data", i.data).put("path", i.path).put("tag", i.tag)) } } }
        for (b in books) try { for (i in Dav.items(dav("REPORT", at(b.path), Dav.PEOPLE), true)) people.put(JSONObject().put("from", b.path).put("data", i.data)) } catch (e: Denied) { throw e } catch (e: Exception) { failed.put(b.name); again("people", b.path, people) }
        val t = File(store.path + ".new"); t.writeText(JSONObject().put("at", now).put("events", events).put("tasks", tasks).put("people", people).put("where", where).put("failed", failed).toString()); synchronized(this) { if (prefs.getString("word", "") != whose) t.delete() else if (!t.renameTo(store)) throw IOException("storage") }
    }
    class Kept(val at: Long, val events: List<Event>, val tasks: List<Task>, val people: List<Person>, val lists: List<Pair<String, String>>, val failed: List<String>)
    fun kept(): Kept? = runCatching { val j = JSONObject(store.readText())
        fun each(n: String): List<JSONObject> { val a = j.getJSONArray(n); return (0 until a.length()).map { a.getJSONObject(it) } }
        val p = j.getJSONArray("people"); val f = j.getJSONArray("failed")
        Kept(j.getLong("at"), each("events").flatMap { ICal.events(it.getString("data"), it.getString("list"), it.getInt("color")) }, each("tasks").flatMap { ICal.tasks(it.getString("data"), it.getString("list"), it.getInt("color"), it.getString("path"), it.getString("tag")) },
            (0 until p.length()).mapNotNull { ICal.person(p.optJSONObject(it)?.getString("data") ?: p.getString(it), "Nextcloud") }, each("where").map { it.getString("path") to it.getString("name") }, (0 until f.length()).map { f.getString(it) }) }.getOrNull()

    /** Takes the newest file, changes only the state of the task, and writes only if nobody else was faster. */
    fun mark(path: String, done: Boolean) { val (old, tag) = http.newCall(auth(at(path)).header("User-Agent", AGENT).build()).execute().use { a -> if (a.code == 401) throw Denied(); if (!a.isSuccessful) throw IOException("HTTP ${a.code}"); a.body!!.string() to (a.header("ETag") ?: throw IOException("no version")) }
        send(auth(at(path)).header("If-Match", tag).put(ICal.mark(old, done, System.currentTimeMillis()).toRequestBody(CAL))) { } }
    fun add(list: String, title: String) { val id = UUID.randomUUID().toString(); send(auth(at(list).trimEnd('/') + "/$id.ics").header("If-None-Match", "*").put(ICal.task(id, title, System.currentTimeMillis()).toRequestBody(CAL))) { } }
}

/** Closes the password with a key that never leaves the device. Android 5 has no such key for texts: there the private storage of the app is all the protection. */
object Vault {
    private fun key(): SecretKey { val s = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (s.getKey("cloud", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("cloud", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey() }
    fun close(s: String): String { if (SDK_INT < 23) return "0" + s; val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }; return "1" + Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP) }
    fun open(s: String): String { if (!s.startsWith("1")) return s.drop(1); val b = Base64.decode(s.drop(1), Base64.NO_WRAP); return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }.doFinal(b, 12, b.size - 12).decodeToString() }
}
