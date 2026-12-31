@file:Suppress("PackageDirectoryMismatch", "unused", "UNUSED_PARAMETER")
package androidx.webkit

import android.webkit.WebView

fun interface ScriptHandler { fun remove() }
object WebViewFeature { const val WEB_MESSAGE_LISTENER = ""; const val DOCUMENT_START_SCRIPT = ""; fun isFeatureSupported(f: String) = true }
class WebMessage(val data: String?)
object WebViewCompat {
    fun addWebMessageListener(v: WebView, name: String, origins: Set<String>, got: (WebView, WebMessage, Any?, Boolean, Any?) -> Unit) { v.host = { s -> got(v, WebMessage(s), null, true, null) } }
    fun addDocumentStartJavaScript(v: WebView, js: String, origins: Set<String>): ScriptHandler { v.starts += js; return ScriptHandler { v.starts -= js } }
}
