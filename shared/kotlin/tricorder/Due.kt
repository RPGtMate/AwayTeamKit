package tricorder

import android.content.SharedPreferences

/** When the app asks for a newer version by itself, and what it does not offer again. It asks at most every fifteen minutes, which is about one kilobyte each time; a press or a pull always asks. */
class Due(private val p: SharedPreferences, private val now: () -> Long = System::currentTimeMillis) {
    val time get() = past(p.getLong("update.asked", 0), SPAN, now())
    fun asked() = p.edit().putLong("update.asked", now()).apply()
    /** Found, but there was nobody to see it: ask again at the next chance. */
    fun unseen() = p.edit().remove("update.asked").apply()
    fun offers(version: String) = offered(version, p.getString("update.skip", "")!!, p.getString("update.put", "")!!, p.getLong("update.later", 0), now())
    fun later(version: String) = p.edit().putString("update.put", version).putLong("update.later", now()).apply()
    fun skip(version: String) = p.edit().putString("update.skip", version).remove("update.later").apply()
    companion object { const val SPAN = 15 * 60000L; const val LATER = 24 * 3600000L
        /** A clock that was set back counts as past, otherwise it could be silent for years. */
        fun past(since: Long, span: Long, now: Long) = now - since !in 0 until span
        /** A skipped version is silent for good, a newer one is not; "later" is a day for the version [put] off, and a newer one does not wait for it. */
        fun offered(version: String, skipped: String, put: String, later: Long, now: Long) = (skipped.isEmpty() || newer(version, skipped)) && (put.isEmpty() || newer(version, put) || past(later, LATER, now)) }
}
