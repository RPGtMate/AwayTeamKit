package tricorder

import android.net.Uri
import android.webkit.Engine
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.nucleusframework.webview.jsbridge.*
import dev.nucleusframework.webview.web.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import kotlin.math.roundToInt

const val KEPT = "html"
/** Work for the thread of the screen, from any other one. */
object Screen { internal val jobs = Channel<() -> Unit>(Channel.UNLIMITED); fun post(job: () -> Unit) { jobs.trySend(job) } }

/** Gives the packed creator to the page, from this Mac to this Mac only. Each call back from a page needs the word that only its own pages carry. */
class Loopback(private val web: () -> WebView) {
    private val word = java.util.UUID.randomUUID().toString()
    private val server = HttpServer.create().apply { val here = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)); runCatching { bind(InetSocketAddress(here, 47265), 0) }.onFailure { bind(InetSocketAddress(here, 0), 0) }
        executor = Executors.newFixedThreadPool(4) { Thread(it, "creator").apply { isDaemon = true } }; createContext("/") { x -> x.use { runCatching { answer(it) }.onFailure { _ -> runCatching { x.sendResponseHeaders(500, -1) } } } }; start() }
    val origin = "http://127.0.0.1:${server.address.port}"
    private fun answer(x: HttpExchange) {
        // Another name for this address would be a page from outside that has found the way here.
        if (x.requestHeaders.getFirst("Host") != origin.removePrefix("http://")) return x.sendResponseHeaders(403, -1)
        val path = x.requestURI.path
        if (path == "/__padd/$word" && x.requestMethod == "POST") { val s = x.requestBody.readNBytes(64 shl 20).toString(Charsets.UTF_8); Screen.post { web().host?.invoke(s) }; return x.sendResponseHeaders(204, -1) }
        if (path.startsWith("/__padd") || x.requestMethod != "GET") return x.sendResponseHeaders(404, -1)
        val r = web().webViewClient.shouldInterceptRequest(web(), WebResourceRequest(Uri.parse(STA_OFFLINE + x.requestURI.rawPath), true)) ?: return x.sendResponseHeaders(404, -1)
        var body = r.data.use { it.readBytes() }
        if (r.mimeType == "text/html") { val s = body.toString(Charsets.UTF_8); val at = s.indexOf("<head>").let { if (it < 0) 0 else it + 6 }
            val host = "window.paddHost = { postMessage(s) { const x = new XMLHttpRequest(); x.open('POST', '/__padd/$word', false); x.send(s) } };"
            body = (s.substring(0, at) + "<script>" + (host + web().starts.joinToString("\n")).replace("</", "<\\/") + "</script>" + s.substring(at)).toByteArray() }
        x.responseHeaders.apply { set("Content-Type", r.mimeType + if (r.encoding != null) "; charset=" + r.encoding else ""); set("Cache-Control", "no-store"); set("X-Content-Type-Options", "nosniff"); set("X-Frame-Options", "SAMEORIGIN") }
        x.sendResponseHeaders(r.statusCode, if (body.isEmpty()) -1 else body.size.toLong()); if (body.isNotEmpty()) x.responseBody.write(body)
    }
}

/** Where a page is to be seen; it lives on, out of sight, while another panel is open. */
private val places = mutableStateMapOf<WebView, Rect>()
private val live = mutableStateListOf<WebView>()
@Composable fun Hold(web: Web, modifier: Modifier) { val v = web.view; DisposableEffect(v) { onDispose { places.remove(v) } }; Box(modifier.onGloballyPositioned { places[v] = it.boundsInRoot() }) }

/** Lies over the whole window and shows the pages in their places. */
@Composable fun Pages(home: Loopback) {
    DisposableEffect(Unit) { WebView.opened = { if (it !in live) live += it }; onDispose { WebView.opened = null } }
    for (v in live) key(v) { Page(v, home) }
}
@Composable private fun Page(v: WebView, home: Loopback) { val r = places[v]; val d = LocalDensity.current
    fun out(u: String) = if (u.startsWith(STA_OFFLINE)) home.origin + u.removePrefix(STA_OFFLINE) else u
    fun back(u: String) = if (u == home.origin || u.startsWith(home.origin + "/")) STA_OFFLINE + u.removePrefix(home.origin) else u
    val state = rememberWebViewState(remember { v.first?.let(::out) ?: "about:blank" }.also { v.first = null }); val go = rememberWebViewNavigator(); val bridge = rememberWebViewJsBridge(go)
    DisposableEffect(Unit) {
        bridge.register(object : IJsMessageHandler { override fun methodName() = "padd"; override fun handle(message: JsMessage, navigator: WebViewNavigator?, callback: (String) -> Unit) { if (v.url.orEmpty().startsWith("$STA_ONLINE/")) Screen.post { v.host?.invoke(message.params) } } })
        v.engine = object : Engine { override fun load(u: String) = go.loadUrl(out(u)); override fun run(js: String, done: (String) -> Unit) = go.evaluateJavaScript(js, done); override fun back() = go.navigateBack(); override fun reload() = go.reload(); override fun stop() = go.stopLoading() }
        onDispose { v.engine = null }
    }
    val loading = state.loadingState; val at = state.lastLoadedUrl
    LaunchedEffect(at, go.canGoBack) { v.backwards = go.canGoBack; val u = back(at ?: return@LaunchedEffect); if (u == "about:blank") return@LaunchedEffect
        // Only its own steps can be stopped before; a link in the page is taken back.
        if (u != v.url && v.webViewClient.shouldOverrideUrlLoading(v, WebResourceRequest(Uri.parse(u), true))) { go.navigateBack(); return@LaunchedEffect }
        if (u != v.url) { v.url = u; v.webViewClient.onPageStarted(v, u, null) }; v.webViewClient.doUpdateVisitedHistory(v, u, false) }
    LaunchedEffect(loading, at) { v.webChromeClient.onProgressChanged(v, when (loading) { is LoadingState.Loading -> (loading.progress * 100).toInt().coerceIn(5, 99); is LoadingState.Finished -> 100; else -> 5 })
        if (loading is LoadingState.Finished && at != null && at != "about:blank") { v.title = state.pageTitle; val u = back(at)
            // The site is not ours to change before it starts: the characters are put in, and it starts once more.
            if (v.starts.isNotEmpty() && u.startsWith("$STA_ONLINE/")) go.evaluateJavaScript("(() => { if (window.paddHost) return; window.paddHost = { postMessage(s) { kmpJsBridge.callNative('padd', s) } }; const again = !sessionStorage.getItem('padd'); sessionStorage.setItem('padd', '1');\n" + v.starts.joinToString("\n") + "\n; if (again) location.reload() })()")
            v.webViewClient.onPageFinished(v, u) } }
    LaunchedEffect(state.pageTitle) { state.pageTitle?.let { v.title = it; v.webChromeClient.onReceivedTitle(v, it) } }
    LaunchedEffect(state.errorsForCurrentRequest.size) { state.errorsForCurrentRequest.lastOrNull { it.isFromMainFrame }?.let { v.webViewClient.onReceivedError(v, WebResourceRequest(Uri.parse(v.url ?: ""), true), WebResourceError(it.description)) } }
    WebView(state, with(d) { if (r == null) Modifier.offset { IntOffset(-4000, 0) }.size(900.dp0(), 700.dp0()) else Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }.size(r.width.toDp(), r.height.toDp()) }, navigator = go, webViewJsBridge = bridge)
}
private fun Int.dp0() = androidx.compose.ui.unit.Dp(toFloat())
