@file:Suppress("PackageDirectoryMismatch", "unused")
package android.net

import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

class Uri private constructor(private val text: String) {
    private val u = runCatching { URI(text) }.getOrNull()
    val scheme: String? get() = u?.scheme; val host: String? get() = u?.host; val path: String? get() = u?.path; val lastPathSegment get() = path?.trimEnd('/')?.substringAfterLast('/')
    fun getQueryParameter(k: String): String? = u?.rawQuery?.split('&')?.firstOrNull { it.substringBefore('=') == k }?.substringAfter('=', "")?.let { decode(it.replace("+", " ")) }
    fun file() = File(URI(text)); override fun toString() = text
    override fun equals(other: Any?) = other is Uri && other.text == text; override fun hashCode() = text.hashCode()
    class Builder { private var s = ""; private var a = ""; private val q = mutableListOf<String>()
        fun scheme(x: String) = apply { s = x }; fun authority(x: String) = apply { a = x }; fun appendQueryParameter(k: String, v: String) = apply { q += encode(k) + "=" + encode(v) }
        fun build() = parse("$s://$a" + if (q.isEmpty()) "" else "?" + q.joinToString("&")) }
    companion object {
        fun parse(s: String) = Uri(s); fun fromFile(f: File) = Uri(f.toURI().toASCIIString().replaceFirst("file:/", "file:///").replace("file:////", "file:///"))
        fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20"); fun decode(s: String): String = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    }
}
