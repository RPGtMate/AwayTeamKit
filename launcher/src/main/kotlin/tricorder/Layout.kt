package tricorder

import org.json.JSONArray
import org.json.JSONObject

/** The most favourites; how many are offered depends on the size of the screen. */
const val PINS = 12
/** So many keys fit at the left. */
const val MOST = 10
class Folder(val id: Long, var title: String, val apps: MutableList<String> = mutableListOf())
/** What the user has arranged. An app is named by its activity and the serial number of its profile: "package/activity#0". Labels of the chosen apps go along, so that Home stands at once. */
class Layout(val base: Array<String?> = arrayOfNulls(PINS), val folders: MutableList<Folder> = mutableListOf(), val labels: MutableMap<String, String> = mutableMapOf()) {
    /** Favourites that belong to one place only, by the name of the [Spot]; [where]: the place whose favourites are shown now. */
    val places = mutableMapOf<String, Array<String?>>(); var where: String? = null
    val pins get() = where?.let(places::get) ?: base
    /** The keys at the left: "page:AGENDA", "do:WALL", "folder:3", "app:" and the name of an app. Empty: as the app has them. */
    val keys = mutableListOf<String>()
    /** AwayTeamKit works as a part of this app. */
    var joined = false
    fun side(big: Boolean): List<String> = keys.filter { it.substringAfter(':') != "" && (!it.startsWith("folder:") || folders.any { f -> it == "folder:${f.id}" }) }.ifEmpty { usual(big, joined) }
    /** So many favourites suit this screen. */
    var room = 6
    fun free() = pins.indexOfFirst { it == null }.takeIf { it < room } ?: -1
    fun move(from: Int, to: Int) { if (to in pins.indices && from in pins.indices) { val x = pins[from]; pins[from] = pins[to]; pins[to] = x } }
    fun used() = base.filterNotNull().toSet() + places.values.flatMap { it.filterNotNull() } + folders.flatMap { it.apps } + keys.filter { it.startsWith("app:") }.map { it.drop(4) }
    /** An app that is gone, in every arrangement; [with]: what comes in its place. */
    fun replace(key: String, with: String?) { for (p in listOf(base) + places.values) { val i = p.indexOf(key); if (i >= 0) p[i] = with?.takeIf { it !in p } }; for (f in folders) { val j = f.apps.indexOf(key); if (j >= 0) { f.apps.removeAt(j); if (with != null && with !in f.apps) f.apps.add(j, with) } }
        val k = keys.indexOf("app:$key"); if (k >= 0) { keys.removeAt(k); if (with != null && "app:$with" !in keys) keys.add(k, "app:$with") } }
    /** [own]: only the apps of this profile, for a copy that leaves the device. */
    fun json(own: String? = null): JSONObject { val keep = { k: String -> own == null || k.endsWith("#$own") }
        return JSONObject().put("padd", 1).put("pins", JSONArray(base.map { if (it != null && keep(it)) it else "" }))
            .put("places", JSONObject(places.mapValues { (_, p) -> JSONArray(p.map { if (it != null && keep(it)) it else "" }) } as Map<*, *>)).put("keys", JSONArray(keys.filter { !it.startsWith("app:") || keep(it) }))
            .put("folders", JSONArray(folders.map { f -> JSONObject().put("id", f.id).put("title", f.title).put("apps", JSONArray(f.apps.filter(keep))) }))
            .put("labels", JSONObject(labels.filterKeys { it in used() && keep(it) } as Map<*, *>)) }
    companion object {
        private val KEY = Regex("""[A-Za-z0-9_.]{1,250}/[A-Za-z0-9_.$]{1,250}#\d{1,12}""")
        private val SIDE = Regex("(page|do):[A-Z]{2,12}|folder:\\d{1,18}")
        fun usual(big: Boolean, joined: Boolean = false) = (listOf("page:HOME", "page:APPS", "page:FOLDERS", "page:AGENDA", "page:TASKS", "page:PEOPLE", "page:SYSTEMS") + if (joined) listOf("page:CREW") else emptyList()).let { if (big) it.take(1) + "page:SYSTEMS" + "do:WALL" + it.drop(1).filter { k -> k != "page:SYSTEMS" } else it }
        /** Strict, because it also reads files from outside. [profile]: the serial number that the apps get here. */
        fun read(text: String, profile: String? = null): Layout { require(text.length < 500_000); val j = JSONObject(text); require(j.optInt("padd") == 1); val l = Layout()
            fun key(s: String) = s.takeIf(KEY::matches)?.let { if (profile == null) it else it.substringBeforeLast('#') + "#" + profile }
            fun pins(p: JSONArray, to: Array<String?>) { for (i in 0 until minOf(PINS, p.length())) to[i] = key(p.optString(i)).takeIf { it !in to } }
            pins(j.getJSONArray("pins"), l.base); j.optJSONObject("places")?.let { o -> for (s in Spot.entries) o.optJSONArray(s.name)?.let { a -> l.places[s.name] = arrayOfNulls<String>(PINS).also { pins(a, it) } } }; val ids = HashMap<Long, Long>()
            val f = j.getJSONArray("folders"); for (i in 0 until minOf(60, f.length())) { val o = f.getJSONObject(i); val a = o.getJSONArray("apps"); ids[o.optLong("id", i + 1L)] = i + 1L
                l.folders += Folder(i + 1L, o.getString("title").replace(Regex("\\s+"), " ").trim().take(40).ifEmpty { "—" }, (0 until minOf(500, a.length())).mapNotNull { key(a.optString(it)) }.distinct().toMutableList()) }
            j.optJSONArray("keys")?.let { a -> for (i in 0 until minOf(MOST, a.length())) { val s = a.optString(i); val k = if (s.startsWith("app:")) key(s.drop(4))?.let { "app:$it" } else if (s.startsWith("folder:")) s.drop(7).toLongOrNull()?.let(ids::get)?.let { "folder:$it" } else s.takeIf(SIDE::matches); if (k != null && k !in l.keys) l.keys += k } }
            j.optJSONObject("labels")?.let { o -> for (k in o.keys()) key(k)?.let { l.labels[it] = o.getString(k).take(80) } }
            return l }
    }
}

private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()
/** The whole name first, then beginnings, beginnings of a word, and any other place. */
fun <T> search(all: List<T>, query: String, name: (T) -> String): List<T> { val q = plain(query); if (q.isEmpty()) return all
    fun rank(s: String) = plain(s).let { if (it == q) 0 else if (it.startsWith(q)) 1 else if (Regex("[\\s.\\-_]" + Regex.escape(q)).containsMatchIn(it)) 2 else if (q in it) 3 else 9 }
    return all.map { it to rank(name(it)) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first } }

/** The keys that fit: the first one (HOME) stays on every page, [fit] counts the line with PREV and NEXT too. Returns the keys of page [at], and the number of pages. */
fun pageOf(keys: List<String>, fit: Int, at: Int): Pair<List<String>, Int> { if (keys.size <= fit) return keys to 1; val stay = if (keys[0] == "page:HOME") 1 else 0; val each = maxOf(1, fit - 1 - stay); val parts = keys.drop(stay).chunked(each); return keys.take(stay) + parts[at.coerceIn(0, parts.size - 1)] to parts.size }
