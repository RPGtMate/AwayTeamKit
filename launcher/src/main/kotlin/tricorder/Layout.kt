package tricorder

import org.json.JSONArray
import org.json.JSONObject

const val PINS = 6
class Folder(val id: Long, var title: String, val apps: MutableList<String> = mutableListOf())
/** What the user has arranged. An app is named by its activity and the serial number of its profile: "package/activity#0". Labels of the chosen apps go along, so that Home stands at once. */
class Layout(val pins: Array<String?> = arrayOfNulls(PINS), val folders: MutableList<Folder> = mutableListOf(), val labels: MutableMap<String, String> = mutableMapOf()) {
    fun free() = pins.indexOfFirst { it == null }
    fun move(from: Int, to: Int) { if (to in pins.indices && from in pins.indices) { val x = pins[from]; pins[from] = pins[to]; pins[to] = x } }
    fun used() = pins.filterNotNull().toSet() + folders.flatMap { it.apps }
    /** [own]: only the apps of this profile, for a copy that leaves the device. */
    fun json(own: String? = null): JSONObject { val keep = { k: String -> own == null || k.endsWith("#$own") }
        return JSONObject().put("padd", 1).put("pins", JSONArray(pins.map { if (it != null && keep(it)) it else "" }))
            .put("folders", JSONArray(folders.map { f -> JSONObject().put("id", f.id).put("title", f.title).put("apps", JSONArray(f.apps.filter(keep))) }))
            .put("labels", JSONObject(labels.filterKeys { it in used() && keep(it) } as Map<*, *>)) }
    companion object {
        private val KEY = Regex("""[A-Za-z0-9_.]{1,250}/[A-Za-z0-9_.$]{1,250}#\d{1,12}""")
        /** Strict, because it also reads files from outside. [profile]: the serial number that the apps get here. */
        fun read(text: String, profile: String? = null): Layout { require(text.length < 500_000); val j = JSONObject(text); require(j.optInt("padd") == 1); val l = Layout()
            fun key(s: String) = s.takeIf(KEY::matches)?.let { if (profile == null) it else it.substringBeforeLast('#') + "#" + profile }
            val p = j.getJSONArray("pins"); for (i in 0 until minOf(PINS, p.length())) l.pins[i] = key(p.optString(i)).takeIf { it !in l.pins }
            val f = j.getJSONArray("folders"); for (i in 0 until minOf(60, f.length())) { val o = f.getJSONObject(i); val a = o.getJSONArray("apps")
                l.folders += Folder(i + 1L, o.getString("title").replace(Regex("\\s+"), " ").trim().take(40).ifEmpty { "—" }, (0 until minOf(500, a.length())).mapNotNull { key(a.optString(it)) }.distinct().toMutableList()) }
            j.optJSONObject("labels")?.let { o -> for (k in o.keys()) key(k)?.let { l.labels[it] = o.getString(k).take(80) } }
            return l }
    }
}

private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()
/** The whole name first, then beginnings, beginnings of a word, and any other place. */
fun <T> search(all: List<T>, query: String, name: (T) -> String): List<T> { val q = plain(query); if (q.isEmpty()) return all
    fun rank(s: String) = plain(s).let { if (it == q) 0 else if (it.startsWith(q)) 1 else if (Regex("[\\s.\\-_]" + Regex.escape(q)).containsMatchIn(it)) 2 else if (q in it) 3 else 9 }
    return all.map { it to rank(name(it)) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first } }
