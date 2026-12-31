package tricorder

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale

/** The language of the whole app. What stands printed on the devices stays English, as on the props. */
object Words {
    /** Empty: the language of the phone. */
    val ALL = listOf("" to "AS PHONE", "en" to "ENGLISH", "de" to "DEUTSCH", "es" to "ESPAÑOL", "fr" to "FRANÇAIS", "pl" to "POLSKI", "pt-BR" to "PORTUGUÊS (BRASIL)", "ru" to "РУССКИЙ", "he" to "עברית")
    var choice by mutableStateOf(""); private set
    private var words by mutableStateOf<Map<String, String>>(emptyMap())
    private fun prefs(c: Context) = c.getSharedPreferences("settings", 0)
    fun start(c: Context) { choice = prefs(c).getString("language", "").orEmpty().takeIf { x -> ALL.any { it.first == x } } ?: ""; load(c) }
    /** The language that is shown now. */
    val code get() = choice.ifEmpty { ofPhone(Locale.getDefault().language) }
    fun choose(c: Context, code: String) { choice = code; prefs(c).edit().putString("language", code).apply(); load(c) }
    private fun load(c: Context) {
        words = if (code == "en") emptyMap() else runCatching { parse(c.assets.open("lang/$code.json").bufferedReader().use { it.readText() }) }.getOrDefault(emptyMap())
    }
    fun ofPhone(language: String) = when (language) { "pt" -> "pt-BR"; "iw" -> "he"; else -> language }.takeIf { l -> l.isNotEmpty() && ALL.any { it.first == l } } ?: "en"
    fun parse(text: String): Map<String, String> = JSONObject(text).let { j -> j.keys().asSequence().associateWith { j.getString(it) } }
    fun find(s: String) = words[s] ?: s
}
/** [s] in the chosen language, or as it is. */
fun t(s: String, vararg a: Any): String = Words.find(s).let { if (a.isEmpty()) it else it.format(*a) }
