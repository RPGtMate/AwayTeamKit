package tricorder

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build.VERSION.SDK_INT
import android.os.Handler
import android.os.Looper
import android.webkit.SslErrorHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Collections
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/** Android knows the first root of Let's Encrypt from 7.1.1 on and the second from 14 on; much of the web, GitHub too, stands on them. Before that the app brings them along (res/raw/roots.pem, from letsencrypt.org). Everything else is checked as strictly as ever. */
object Trust {
    private val old = SDK_INT < 34
    @Volatile private var made: Pair<SSLSocketFactory, X509TrustManager>? = null
    private fun manager(store: KeyStore?) = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }.trustManagers.filterIsInstance<X509TrustManager>().first()
    /** For a client that brings its own way to connect. */
    @Synchronized fun factory(c: Context): Pair<SSLSocketFactory, X509TrustManager> = made ?: run {
        val roots = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        c.resources.openRawResource(R.raw.roots).use { CertificateFactory.getInstance("X.509").generateCertificates(it) }.forEachIndexed { i, x -> roots.setCertificateEntry("root$i", x) }
        val system = manager(null); val own = manager(roots)
        @SuppressLint("CustomX509TrustManager") val both = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = system.checkClientTrusted(chain, type)
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) { try { system.checkServerTrusted(chain, type) } catch (_: CertificateException) { own.checkServerTrusted(chain, type) } }
            override fun getAcceptedIssuers() = system.acceptedIssuers + own.acceptedIssuers
        }
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(both), null) }.socketFactory.let { it to both }.also { made = it }
    }
    fun open(c: Context, url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).also { if (old && it is HttpsURLConnection) it.sslSocketFactory = factory(c).first }

    private val good: MutableSet<Pair<String, X509Certificate>> = Collections.synchronizedSet(HashSet())
    private val main = Handler(Looper.getMainLooper())
    private fun leaf(s: SslCertificate): X509Certificate? = SslCertificate.saveState(s)?.getByteArray("x509-certificate")?.let { b -> CertificateFactory.getInstance("X.509").generateCertificate(b.inputStream()) as X509Certificate }
    /** The web view does not know the root. The app asks the same host itself, with all checks of chain and name; only if it proves to be the very same certificate does the page go on. */
    fun judge(v: WebView, h: SslErrorHandler, e: SslError, failed: (String) -> Unit) {
        val host = runCatching { URL(e.url).takeIf { it.protocol == "https" } }.getOrNull(); val shown = runCatching { leaf(e.certificate) }.getOrNull()
        if (!old || host == null || shown == null || e.primaryError != SslError.SSL_UNTRUSTED) { h.cancel(); failed(e.url.orEmpty()); return }
        val name = host.host + ":" + host.port; if ((name to shown) in good) { h.proceed(); return }
        val c = v.context.applicationContext
        thread(name = "certificate") {
            val same = runCatching { val s = open(c, "https://" + host.authority + "/") as HttpsURLConnection; try { s.requestMethod = "HEAD"; s.connectTimeout = 10000; s.readTimeout = 10000; s.instanceFollowRedirects = false; s.connect(); (s.serverCertificates.first() as X509Certificate) == shown } finally { s.disconnect() } }.getOrDefault(false)
            if (same) good += name to shown; main.post { if (same) h.proceed() else { h.cancel(); failed(e.url) } }
        }
    }
}

/** The web view's own answers, with the roots above on older phones. */
open class Client(private val failed: (String, String) -> Unit) : WebViewClient() {
    @SuppressLint("WebViewClientOnReceivedSslError") override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) = Trust.judge(v, h, e) { failed(it, t("The page cannot be opened.")) }
    /** Android 5 tells of a page that failed only here. */
    @Deprecated("before Android 6") override fun onReceivedError(v: WebView, code: Int, text: String?, address: String?) { if (SDK_INT < 23) failed(address.orEmpty(), text.orEmpty()) }
}
