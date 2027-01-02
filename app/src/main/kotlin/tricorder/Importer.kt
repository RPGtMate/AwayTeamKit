package tricorder

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

/** The extension that reads characters. It works in a page of its own, out of sight, which has its own files and nothing else: no network, no files of the device, no other page. */
const val IMPORTER = "sta-import"
private const val AT = "https://extension.invalid"
class Importer(private val activity: Activity, private val dir: () -> File) {
    private var view: WebView? = null; private var page: JavaScriptReplyProxy? = null; private val main = Handler(Looper.getMainLooper())
    private class Job(val n: Int, val bytes: ByteArray, val language: String, val done: (JSONObject) -> Unit)
    private val jobs = ArrayDeque<Job>(); private var now: Job? = null; private var count = 0
    private val late = Runnable { fail() }
    fun read(bytes: ByteArray, language: String, done: (JSONObject) -> Unit) { jobs += Job(++count, bytes, language, done); next() }
    private fun next() { if (now != null) return; val j = jobs.removeFirstOrNull(); if (j == null) { main.postDelayed(rest, 60_000); return }; main.removeCallbacks(rest); now = j; main.postDelayed(late, 45_000)
        if (view == null && !open()) return fail(); page?.let { send(it, j) } }
    private val rest = Runnable { close() }
    private fun send(to: JavaScriptReplyProxy, j: Job) { @SuppressLint("RequiresFeature") val x = to.postMessage(JSONObject().put("n", j.n).put("lang", j.language).put("data", Base64.encodeToString(j.bytes, Base64.NO_WRAP)).toString()) }
    private fun end(o: JSONObject) { val j = now ?: return; now = null; main.removeCallbacks(late); j.done(o); next() }
    private fun fail() { close(); end(JSONObject().put("error", "page")) }
    /** Its files have changed, or nobody needs it. */
    fun close() { main.removeCallbacks(rest); view?.destroy(); view = null; page = null }
    private fun deny() = WebResourceResponse("text/plain", "utf-8", 403, "No", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    @SuppressLint("SetJavaScriptEnabled") private fun open(): Boolean { if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return false
        val home = dir().canonicalFile; val v = runCatching { WebView(activity) }.getOrNull() ?: return false; view = v
        v.settings.apply { javaScriptEnabled = true; allowFileAccess = false; allowContentAccess = false; domStorageEnabled = false; setGeolocationEnabled(false) }
        v.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(w: WebView, r: WebResourceRequest): WebResourceResponse { if (r.url.scheme != "https" || "https://" + r.url.host != AT) return deny()
                val f = File(home, r.url.path.orEmpty().trimStart('/')).canonicalFile; if (!f.isFile || !f.path.startsWith(home.path + File.separator)) return deny()
                val type = when (f.extension) { "html" -> "text/html"; "js" -> "text/javascript"; "json" -> "application/json"; else -> "application/octet-stream" }
                return WebResourceResponse(type, "utf-8", 200, "OK", mapOf("Content-Security-Policy" to "default-src 'none'; script-src 'self'; connect-src 'none'"), f.inputStream()) }
            override fun shouldOverrideUrlLoading(w: WebView, r: WebResourceRequest) = true
            override fun onRenderProcessGone(w: WebView, d: RenderProcessGoneDetail): Boolean { if (w === view) main.post { fail() }; return true } }
        WebViewCompat.addWebMessageListener(v, "extension", setOf(AT)) { _, m, _, top, back -> if (top) { val o = runCatching { JSONObject(m.data!!) }.getOrNull() ?: return@addWebMessageListener
            if (o.optBoolean("ready")) { page = back; now?.let { send(back, it) } } else if (o.optInt("n") == now?.n) end(o) } }
        v.loadUrl("$AT/index.html"); return true }
}
