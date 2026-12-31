/* A web view with the face of Android's, so that Web.kt is the same on both. The page itself is WebKit's; Pages.kt puts it on the screen. */
@file:Suppress("PackageDirectoryMismatch", "unused", "UNUSED_PARAMETER")
package android.webkit

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import java.io.InputStream

fun interface ValueCallback<T> { fun onReceiveValue(v: T?) }
class WebSettings { var javaScriptEnabled = true; var domStorageEnabled = true; var builtInZoomControls = true; var displayZoomControls = false; var useWideViewPort = true; var loadWithOverviewMode = true; var allowFileAccess = false; var allowContentAccess = false; var mixedContentMode = 0; fun setGeolocationEnabled(b: Boolean) = Unit
    companion object { const val MIXED_CONTENT_NEVER_ALLOW = 1 } }
class WebResourceRequest(val url: Uri, val isForMainFrame: Boolean)
class WebResourceError(val description: CharSequence)
class RenderProcessGoneDetail
class WebResourceResponse(val mimeType: String, val encoding: String?, val statusCode: Int, val reason: String, val headers: Map<String, String>, val data: InputStream) { constructor(type: String, encoding: String?, data: InputStream) : this(type, encoding, 200, "OK", emptyMap(), data) }
open class WebViewClient {
    open fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = null
    open fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = false
    open fun onPageStarted(v: WebView, u: String, i: Bitmap?) = Unit
    open fun doUpdateVisitedHistory(v: WebView, u: String, again: Boolean) = Unit
    open fun onPageFinished(v: WebView, u: String) = Unit
    open fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) = Unit
    open fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail) = false
}
open class WebChromeClient { open fun onProgressChanged(v: WebView, p: Int) = Unit; open fun onReceivedTitle(v: WebView, t: String?) = Unit; open fun onShowFileChooser(v: WebView, done: ValueCallback<Array<Uri>>, p: FileChooserParams) = false
    class FileChooserParams { fun createIntent() = Intent("") } }
class MimeTypeMap { fun getExtensionFromMimeType(m: String) = mapOf("application/pdf" to "pdf", "application/json" to "json", "text/plain" to "txt", "text/csv" to "csv", "image/png" to "png", "image/jpeg" to "jpg", "image/svg+xml" to "svg", "application/xml" to "xml", "text/xml" to "xml", "application/zip" to "zip")[m]
    companion object { private val one = MimeTypeMap(); fun getSingleton() = one } }

/** What the page on the screen can do. */
interface Engine { fun load(u: String); fun run(js: String, done: (String) -> Unit); fun back(); fun reload(); fun stop() }
class WebView(context: Context) {
    val settings = WebSettings(); var webViewClient = WebViewClient(); var webChromeClient = WebChromeClient()
    var url: String? = null; internal set
    var title: String? = null; internal set
    internal var backwards = false
    val parent: Any? = null
    /** Runs before each page of the creator. */ internal val starts = mutableListOf<String>(); internal var host: ((String) -> Unit)? = null
    internal var first: String? = null; internal var engine: Engine? = null; set(v) { field = v; if (v != null) first?.let { first = null; v.load(it) } }
    fun loadUrl(u: String) { val e = engine; if (e != null) e.load(u) else { first = u; opened?.invoke(this) } }
    fun evaluateJavascript(js: String, done: ((String) -> Unit)?) { val e = engine; if (e == null) done?.invoke("null") else e.run(js) { done?.invoke(it) } }
    fun canGoBack() = backwards; fun goBack() { engine?.back() }; fun reload() { engine?.reload() }; fun stopLoading() { engine?.stop() }
    fun setBackgroundColor(c: Int) = Unit; fun onPause() = Unit; fun onResume() = Unit; fun destroy() = Unit
    fun saveWebArchive(path: String, auto: Boolean, done: (String?) -> Unit) = evaluateJavascript(SNAPSHOT) { s -> val html = s.let { if (it.startsWith("\"")) org.json.JSONArray("[$it]").getString(0) else it }
        done(if (html.length < 20) null else runCatching { java.io.File(path).writeText(html); path }.getOrNull()) }
    companion object { internal var opened: ((WebView) -> Unit)? = null; fun setWebContentsDebuggingEnabled(b: Boolean) = Unit
        /** The page as it stands, without its scripts; pictures and styles still come from the net. */
        private const val SNAPSHOT = "(() => { const d = document.documentElement.cloneNode(true); d.querySelectorAll('script').forEach(x => x.remove()); const b = document.createElement('base'); b.href = location.href; d.querySelector('head')?.prepend(b); const m = document.createElement('meta'); m.setAttribute('charset', 'utf-8'); d.querySelector('head')?.prepend(m); return '<!doctype html>' + d.outerHTML })()" }
}
