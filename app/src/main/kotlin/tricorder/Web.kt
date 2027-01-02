package tricorder

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.webkit.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import org.tukaani.xz.XZInputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream

const val CREATOR_SOURCE = "https://github.com/bcholmes/StarTrek2d20"
const val STA_ONLINE = "https://sta.bcholmes.org"
/** Answered by the app itself from its own files; never goes to the network. */
const val STA_OFFLINE = "https://appassets.androidplatform.net"

/** One web page area. [creator]: the character creator, with its saved characters and files handed over to the app. */
@SuppressLint("SetJavaScriptEnabled")
class Web(private val activity: Activity, private val pick: (ValueCallback<Array<Uri>>, Intent) -> Unit, private val creator: Creator? = null, private val outside: (String) -> Unit = {}) {
    var url by mutableStateOf(""); private set
    var title by mutableStateOf(""); private set
    var progress by mutableStateOf(100); private set
    var problem by mutableStateOf(""); private set
    var canBack by mutableStateOf(false); private set
    /** A new one takes its place when its page has died: a dead one never shows anything again. */
    var view by mutableStateOf(make()); private set
    private var died = 0L

    private fun make(): WebView { val view = WebView(activity)
        if (BuildConfig.INSPECT) WebView.setWebContentsDebuggingEnabled(true)
        view.setBackgroundColor(0xFF000000.toInt())
        view.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; builtInZoomControls = true; displayZoomControls = false; useWideViewPort = true; loadWithOverviewMode = true; allowFileAccess = false; allowContentAccess = false; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; setGeolocationEnabled(false) }
        view.webViewClient = object : Client({ at, text -> if (at.trimEnd('/') == url.trimEnd('/')) problem = text }) {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = if (creator != null && r.url.host == Uri.parse(STA_OFFLINE).host) creator.serve(r.url.path ?: "/") else null
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme != "https" && u.scheme != "http") { runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)) }; return true }
                // The creator keeps to its own pages; other links go to the browser of the PADD.
                if (creator != null && r.isForMainFrame && u.host != Uri.parse(STA_OFFLINE).host && u.host != Uri.parse(STA_ONLINE).host) { outside(u.toString()); return true }
                return false
            }
            override fun onPageStarted(v: WebView, u: String, i: android.graphics.Bitmap?) { url = u; problem = "" }
            override fun doUpdateVisitedHistory(v: WebView, u: String, again: Boolean) { url = u; canBack = v.canGoBack() }
            override fun onPageFinished(v: WebView, u: String) { title = v.title.orEmpty(); canBack = v.canGoBack(); creator?.ready(v) }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) problem = e.words }
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { renew(v); return true }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) { progress = p }
            override fun onReceivedTitle(v: WebView, t: String?) { title = t.orEmpty() }
            override fun onShowFileChooser(v: WebView, done: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { pick(done, p.createIntent()); return true }
        }
        creator?.attach(view)
        return view
    }
    private fun renew(dead: WebView) {
        if (dead !== view) return
        val last = url; val now = android.os.SystemClock.elapsedRealtime(); val again = died != 0L && now - died < 30_000; died = now
        creator?.detach(dead); view = make(); (dead.parent as? android.view.ViewGroup)?.removeView(dead); dead.destroy()
        progress = 100; canBack = false; url = last
        // A page that dies again at once is not opened a third time by itself.
        if (again || last.isEmpty()) problem = t("The page stopped working. Press RELOAD.") else load(last)
    }
    private fun load(u: String) { problem = ""; view.settings.allowFileAccess = u.startsWith("file:"); view.loadUrl(u) }
    fun reload() { if (view.url == null) { if (url.isNotEmpty()) load(url) } else view.reload() }
    fun open(address: String) { val u = address(address); if (u.isEmpty()) return; view.settings.allowFileAccess = false; url = u; view.loadUrl(u) }
    /** A page kept earlier with [keep]. */
    fun openKept(f: File) { view.settings.allowFileAccess = true; view.loadUrl(Uri.fromFile(f).toString()) }
    fun keep(dir: File, done: (Boolean) -> Unit) { dir.mkdirs(); val name = title.ifBlank { Uri.parse(url).host ?: "page" }.replace(Regex("""[^\p{L}\p{N} ._-]"""), " ").trim().take(60).ifEmpty { "page" }; view.saveWebArchive(File(dir, "$name.$KEPT").path, false) { done(it != null) } }
    companion object {
        /** An address, or else words to look for. */
        fun address(typed: String): String { val t = typed.trim(); return when { t.isEmpty() -> ""; t.startsWith("https://") || t.startsWith("http://") -> t; ' ' !in t && Regex("""^[\p{L}\p{N}-]+(\.[\p{L}\p{N}-]+)+([/?#:].*)?$""").matches(t) -> "https://$t"; else -> "https://duckduckgo.com/?q=" + Uri.encode(t) } }
    }
}

/** All languages of the creator (its src/i18n/config.ts); empty: the main language of the app. */
val TONGUES = listOf("" to "AS IN SETUP", "en" to "ENGLISH", "en-US" to "ENGLISH (US)", "de" to "DEUTSCH", "es" to "ESPAÑOL", "fr" to "FRANÇAIS", "pl" to "POLSKI", "pt-BR" to "PORTUGUÊS (BRASIL)", "ru" to "РУССКИЙ")

data class Person(val name: String, val ship: Boolean, val code: String, val hash: Long)

/** The site keeps its last five only; here all stay. [before]: the list that the site had; [now]: the one that it has just written. */
fun merge(all: List<Person>, before: List<Person>, now: List<Person>): List<Person> {
    val gone = before.filter { b -> now.none { it.hash == b.hash } }
    // An edited character takes the place of the old one. The oldest of five that is gone was only pushed out.
    val replaced = gone.filterNot { before.size >= SITE_KEEPS && it.hash == before.first().hash }.map { it.hash }.toSet()
    return all.filter { it.hash !in replaced } + now.filter { n -> before.none { it.hash == n.hash } && all.none { it.hash == n.hash || it.code == n.code } } // known before and not in the store: deleted here
}
const val SITE_KEEPS = 5
/** What each opened page knows. A page that is open does not see what was added to or deleted from the store meanwhile, so its next list must be compared with its own last one. */
class Given { private val lists = LinkedHashMap<Int, List<Person>>(); private var n = 0
    /** The number for pages that start with this list. */
    fun next(l: List<Person>): Int { lists[++n] = l; if (lists.size > 40) lists.remove(lists.keys.first()); return n }
    /** The page [doc] has written [now]; returns what it had before. */
    fun told(doc: Int, now: List<Person>): List<Person> { val before = lists.remove(doc).orEmpty(); lists[doc] = now; return before } }

/** The link of a sheet carries all of it: packed JSON. */
fun person(code: String): Person? = runCatching {
    val bytes = @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT).decode(code.replace('+', '-').replace('/', '_').trimEnd('=')); val text = java.util.zip.InflaterInputStream(bytes.inputStream()).use { i -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(8192); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); require(o.size() <= 4_000_000) }; o.toByteArray() }.toString(Charsets.UTF_8); val j = JSONObject(text)
    Person(j.optString("name"), j.optString("stereotype") in setOf("starship", "simple", "soloStarship"), code, code.hashCode().toLong())
}.getOrNull()

/** The translation workbench for the texts of the creator, an app of its own. */
const val WORKBENCH = "it.pitron.sta.workbench"
/** Where an entry of the spreadsheet is shown: awayteamkit://creator?at=/talents&key=…&lang=ru, or at=#12 for a page of the workflow. */
class Spot(val at: String, val page: Int?, val key: String, val lang: String)
fun spot(at: String?, key: String?, lang: String?): Spot? { if (key == null || !Regex("""[\w.\- ]{1,200}""").matches(key)) return null; val l = lang.orEmpty().takeIf { c -> TONGUES.any { it.first == c } } ?: ""
    if (at != null && Regex("""#\d{1,3}""").matches(at)) return Spot("/", at.drop(1).toInt(), key, l); return if (at != null && Regex("""/[A-Za-z/]{0,60}""").matches(at) && "//" !in at) Spot(at, null, key, l) else null }

/** BC Holmes' character creator (ISC licence), from the app or from its site. Both see the same list of characters, which lies in [store]. */
class Creator(private val activity: Activity, private val told: (String) -> Unit) {
    private val store = File(activity.filesDir, "crew.json")
    private val packed = "sta.tar.xz"
    private val home = File(activity.filesDir, "sta")
    val people = mutableStateListOf<Person>()
    val hasOffline = runCatching { activity.assets.openFd(packed).close() }.isSuccess
    private var script: ScriptHandler? = null
    private val origins = setOf(STA_ONLINE, STA_OFFLINE)

    private val prefs = activity.getSharedPreferences("padd", 0)
    var language by mutableStateOf(prefs.getString("tongue", "").orEmpty().takeIf { c -> TONGUES.any { it.first == c } } ?: ""); private set
    /** What the creator gets: its own choice, or the main language, or English if it does not have that one. Empty: it asks the phone. */
    private val spoken get() = language.ifEmpty { Words.choice.let { c -> if (c.isEmpty() || TONGUES.any { it.first == c }) c else "en" } }
    /** For what is read from a file: the same language, never empty. */
    val tongueNow get() = spoken.ifEmpty { Words.code }.let { c -> if (TONGUES.any { it.first == c }) c else "en" }
    /** The main language has changed. A character that is being made is left alone. */
    fun follow() { if (language.isEmpty()) views.forEach { v -> seed(v); unfinished(v) { busy -> if (!busy && v.url != null) v.reload() } } }
    /** Pages opened from now on have it. */
    fun speak(code: String) { if (TONGUES.none { it.first == code }) return; language = code; prefs.edit().putString("tongue", code).apply(); views.forEach(::seed) }
    /** Whether the page loses something when it opens anew. The address stays "/" while a character is made, but only then has the path above the page links. */
    fun unfinished(view: WebView, tell: (Boolean) -> Unit) = view.evaluateJavascript("!location.pathname.startsWith('/view') && !!document.querySelector('.breadcrumb a')") { tell(it != "false") }

    init { read() }
    private fun list(text: String): List<Person> { val a = JSONObject(text).getJSONArray("records"); return List(a.length()) { a.getJSONObject(it).run { Person(optString("name"), getString("type") == "Starship", getString("marshalled"), optLong("hash")) } } }
    private fun text(l: List<Person>) = JSONObject().put("records", JSONArray(l.map { JSONObject().put("type", if (it.ship) "Starship" else "Character").put("name", it.name).put("marshalled", it.code).put("hash", it.hash) })).toString()
    private fun read() { if (store.exists()) runCatching { people.addAll(list(store.readText())) }.onFailure { Model.aside(store) } }
    fun backup() = text(people)
    /** How many were not here yet. */
    fun restore(text: String): Int { val new = list(text).filter { p -> people.none { it.code == p.code } }.distinctBy { it.code }; if (new.isNotEmpty()) set(people + new); return new.size }
    private fun set(l: List<Person>) { Model.replace(store, text(l)); people.clear(); people.addAll(l); views.forEach(::seed) }
    private val given = Given()
    private val views = mutableListOf<WebView>()
    /** The sheet at this address, if it is not in the list. */
    fun shown(url: String): Person? { val code = Uri.parse(url).takeIf { it.path?.startsWith("/view") == true }?.getQueryParameter("s") ?: return null; return if (people.any { it.code == code }) null else person(code) }
    fun keep(p: Person) = set(people + p)
    fun delete(p: Person) = set(people - p)

    fun attach(view: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        WebViewCompat.addWebMessageListener(view, "paddHost", origins) { _, message, _, main, _ -> if (main) runCatching { receive(view, JSONObject(message.data!!)) }.onFailure { told("NOT SAVED") } }
        views += view; seed(view)
    }
    /** Marks each entry of the translation spreadsheet in the pages, for the translation workbench (translator.js). */
    var translating by mutableStateOf(prefs.getBoolean("translating", false)); private set
    fun translate(on: Boolean) { translating = on; prefs.edit().putBoolean("translating", on).apply(); views.forEach { v -> if (on) mark(v) else v.evaluateJavascript("window.staKeys && staKeys.off()", null) } }
    private fun asset(name: String) = activity.assets.open(name).use { it.readBytes().toString(Charsets.UTF_8) }
    /** The texts of the page's language, and the English ones, which stand for what is not translated yet. */
    private fun index(code: String) = (listOf("en") + code).distinct().mapNotNull { c -> runCatching { asset("keys/$c.json") }.getOrNull() }.joinToString(",", "[", "]")
    private fun script(view: WebView, call: (String) -> String) = view.evaluateJavascript("localStorage.getItem('settings.language')") { l -> val code = l.trim('"').takeIf { c -> TONGUES.any { it.first == c } } ?: "en"
        tongue = code; view.evaluateJavascript(asset("translator.js") + ";" + call(index(code)), null) }
    private var tongue = "en"
    private fun ours(view: WebView) = view.url.orEmpty().let { u -> origins.any { u == it || u.startsWith("$it/") } }
    private fun mark(view: WebView) { if (ours(view)) script(view) { "staKeys.on($it)" } }
    /** An entry that the workbench wants to see: its page, or the number of a page without an address, and its key. */
    private var wanted: Spot? = null
    fun seek(s: Spot) { wanted = s }
    /** A page has come up. */
    fun ready(view: WebView) { if (!ours(view)) return; if (translating) mark(view)
        val s = wanted ?: return; wanted = null; script(view) { "staKeys.load($it);staKeys.show(${JSONObject.quote(s.key)},${s.page ?: -1})" } }
    fun detach(view: WebView) { if (views.remove(view)) script = null }
    private fun seed(view: WebView) {
        val l = people.takeLast(SITE_KEEPS); val list = JSONObject.quote(text(l)); val doc = given.next(l)
        script?.remove(); script = WebViewCompat.addDocumentStartJavaScript(view, HOOK.replace("__DOC__", "$doc").replace("__LANG__", JSONObject.quote(spoken)).replace("__LIST__", list.replace("\u2028", " ").replace("\u2029", " ")), origins)
    }
    private fun receive(view: WebView, m: JSONObject) {
        when (m.getString("kind")) {
            "crew" -> { val now = list(m.getString("text")); set(merge(people, given.told(m.getInt("doc"), now), now)) }
            "language" -> { speak(m.getString("text")); if (translating) mark(view) }
            "entry" -> if (translating) { val i = Intent(Intent.ACTION_VIEW, Uri.Builder().scheme("staworkbench").authority("entry").appendQueryParameter("key", m.getString("key")).appendQueryParameter("lang", if (tongue == "en") "" else tongue).build()).setPackage(WORKBENCH); runCatching { activity.startActivity(i) }.onFailure { told("NOT FOUND: THE WORKBENCH") } }
            "nopage" -> told("NOT SHOWN: THIS PAGE NEEDS A CHARACTER THAT IS BEING MADE"); "notext" -> told("NOT SEEN: THE TEXT APPEARS HERE ONLY AFTER A CHOICE")
            "file" -> save(m.getString("name"), m.getString("type"), Base64.decode(m.getString("data"), Base64.DEFAULT))
        }
    }
    /** Older phones ask before the first file; then goes on. */
    var askRight: (() -> Unit) -> Unit = { it() }
    private fun save(name: String, type: String, bytes: ByteArray) {
        val mime = type.substringBefore(';').ifEmpty { "application/octet-stream" }; val end = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        val clean = name.replace(Regex("""[^\p{L}\p{N} ._-]"""), "_").take(80).ifEmpty { "sheet" }.let { if (end != null && !it.endsWith(".$end")) "$it.$end" else it }
        if (!maySave(activity)) { askRight { if (maySave(activity)) runCatching { save(name, type, bytes) }.onFailure { told("NOT SAVED") } else told("NOT SAVED") }; return }
        val uri = toDownloads(activity, clean, mime, bytes)
        told(t("SAVED TO DOWNLOADS: %s", clean))
        if (mime == "application/pdf") runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
    }

    /** Unpacks the creator once for each version of the app. Not on the main thread. */
    fun unpack(): Boolean = runCatching {
        val mark = File(home, ".version"); val size = activity.assets.openFd(packed).use { it.length }.toString() + "/" + BuildConfig.VERSION_CODE
        if (mark.takeIf { it.exists() }?.readText() == size) return true
        val fresh = File(activity.filesDir, "sta.new"); fresh.deleteRecursively(); fresh.mkdirs()
        activity.assets.open(packed).buffered(1 shl 16).use { untar(XZInputStream(it), fresh) }
        File(fresh, ".version").writeText(size); home.deleteRecursively(); fresh.renameTo(home)
    }.getOrDefault(false)

    fun serve(path: String): WebResourceResponse {
        if (path.startsWith("/api")) return WebResourceResponse("application/json", "utf-8", 503, "Offline", emptyMap(), ByteArrayInputStream("{}".toByteArray()))
        val f = File(home, path.trimStart('/')).canonicalFile
        val found = f.takeIf { it.isFile && it.path.startsWith(home.canonicalPath + File.separator) }
        // Pages of the creator exist only inside its script: all begin with the same file.
        val file = found ?: if (path.substringAfterLast('/').contains('.')) return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0))) else File(home, "index.html")
        val type = when (file.extension.lowercase()) { "html" -> "text/html"; "js" -> "text/javascript"; "css" -> "text/css"; "json" -> "application/json"; "svg" -> "image/svg+xml"; "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "ico" -> "image/x-icon"; "pdf" -> "application/pdf"; "ttf" -> "font/ttf"; "woff" -> "font/woff"; "woff2" -> "font/woff2"; else -> "application/octet-stream" }
        return runCatching { WebResourceResponse(type, if (type.startsWith("text")) "utf-8" else null, file.inputStream()) }.getOrElse { WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0))) }
    }
    companion object {
        /** Runs before the page: gives it the saved characters, tells the app of each change, and turns its downloads into files. */
        private val HOOK = """(() => { if (window.top !== window) return
            // Web views before 98, the last ones for Android 5 and 6, do not have it yet.
            if (!window.structuredClone) window.structuredClone = v => v === undefined ? v : JSON.parse(JSON.stringify(v))
            const K = 'constructs.records', L = 'settings.language', doc = __DOC__, lang = __LANG__, list = __LIST__, set = Storage.prototype.setItem; let first = null
            if (lang) set.call(localStorage, L, lang); else localStorage.removeItem(L)
            if (list !== null) set.call(localStorage, K, list)
            Storage.prototype.setItem = function (k, v) { set.call(this, k, v); if (this === localStorage && k === K) paddHost.postMessage(JSON.stringify({ kind: 'crew', doc, text: String(v) }))
                // The page writes the language that it has found when it starts; a later one was chosen in it.
                if (this === localStorage && k === L) { if (first === null) first = String(v); else if (String(v) !== first) paddHost.postMessage(JSON.stringify({ kind: 'language', text: first = String(v) })) } }
            const save = async (data, name, type) => {
                const blob = data instanceof Blob ? data : typeof data === 'string' && data.startsWith('data:') ? await (await fetch(data)).blob() : new Blob([data], { type })
                const r = new FileReader(); r.onload = () => paddHost.postMessage(JSON.stringify({ kind: 'file', name: name || 'sheet', type: type || blob.type, data: r.result.split(',')[1] || '' })); r.readAsDataURL(blob)
            }
            Object.defineProperty(window, 'download', { get: () => save, set() {}, configurable: false })
        })()""".trimIndent()
    }
}

/** Only plain files and folders, only below [into]. */
fun untar(input: InputStream, into: File) {
    val head = ByteArray(512); val root = into.canonicalPath + File.separator; val buffer = ByteArray(1 shl 16)
    fun fill(b: ByteArray, n: Int) { var at = 0; while (at < n) { val k = input.read(b, at, n - at); if (k < 0) throw EOFException(); at += k } }
    fun word(from: Int, n: Int) = String(head, from, n, Charsets.UTF_8).substringBefore('\u0000')
    while (true) {
        fill(head, 512); if (head.all { it == 0.toByte() }) return
        val name = listOf(word(345, 155), word(0, 100)).filter { it.isNotEmpty() }.joinToString("/"); var left = word(124, 12).trim().toLong(8); val f = File(into, name).canonicalFile
        require((f.path + File.separator).startsWith(root)) { "outside: $name" }
        val gap = ((512 - left % 512) % 512).toInt()
        when (head[156].toInt().toChar()) {
            '5' -> f.mkdirs()
            '0', '\u0000' -> { f.parentFile!!.mkdirs(); f.outputStream().use { out -> while (left > 0) { val n = minOf(left, buffer.size.toLong()).toInt(); fill(buffer, n); out.write(buffer, 0, n); left -= n } }; fill(buffer, gap) }
            else -> error("kind of entry: $name")
        }
    }
}
