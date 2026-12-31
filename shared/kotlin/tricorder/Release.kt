package tricorder

/** "v1.10.0" is newer than "1.9": compared number by number. A version that cannot be read is never newer. */
fun newer(there: String, here: String): Boolean {
    fun parts(s: String): List<Int>? = Regex("""^v?(\d+(?:\.\d+)*)$""").find(s.trim())?.groupValues?.get(1)?.split('.')?.map { it.toIntOrNull() ?: return null }
    val a = parts(there) ?: return false; val b = parts(here) ?: return false
    for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
    return false
}

class Release(val version: String, val notes: String, val url: String, val size: Long, val sha256: String?)

/** What was fixed and what is new, in the language of the app where the release has it, otherwise in English. */
fun newsOf(j: org.json.JSONObject): String = (j.optJSONObject("bodies")?.optString(Words.code).orEmpty().ifBlank { j.optString("body") }).trim()
