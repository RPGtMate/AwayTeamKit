package tricorder

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** The language of the device, where there is a translation: assets/lang. */
object Words {
    val ALL = listOf("de", "es", "fr", "he", "pl", "pt-BR", "ru")
    private var words = emptyMap<String, String>()
    val code get() = when (val l = Locale.getDefault().language) { "pt" -> "pt-BR"; "iw" -> "he"; else -> l }.takeIf { it in ALL } ?: "en"
    fun start(c: Context) { words = if (code == "en") emptyMap() else runCatching { c.assets.open("lang/$code.json").bufferedReader().use { r -> JSONObject(r.readText()).let { j -> j.keys().asSequence().associateWith { j.getString(it) } } } }.getOrDefault(emptyMap()) }
    fun find(s: String) = words[s] ?: s
}
fun t(s: String, vararg a: Any): String = Words.find(s).let { if (a.isEmpty()) it else it.format(*a) }
