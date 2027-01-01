package tricorder

import android.content.SharedPreferences

/** When the app asks for a newer version by itself, and what it does not offer again. An answer is good for six hours, without one it tries again after half an hour; a press or a pull always asks. */
class Due(private val p: SharedPreferences, private val now: () -> Long = System::currentTimeMillis) {
    val time get() = past(p.getLong("update.asked", 0), if (p.getBoolean("update.answered", false)) ANSWER else RETRY, now())
    fun asked(answered: Boolean) = p.edit().putLong("update.asked", now()).putBoolean("update.answered", answered).apply()
    /** Found, but there was nobody to see it: ask again at the next chance. */
    fun unseen() = p.edit().remove("update.asked").apply()
    fun offers(version: String) = offered(version, p.getString("update.skip", "")!!, p.getLong("update.later", 0), now())
    fun later() = p.edit().putLong("update.later", now()).apply()
    fun skip(version: String) = p.edit().putString("update.skip", version).remove("update.later").apply()
    companion object { const val ANSWER = 6 * 3600000L; const val RETRY = 30 * 60000L; const val LATER = 24 * 3600000L
        /** A clock that was set back counts as past, otherwise it could be silent for years. */
        fun past(since: Long, span: Long, now: Long) = now - since !in 0 until span
        /** A skipped version is silent for good, a newer one is not; "later" is a day for all of them. */
        fun offered(version: String, skipped: String, later: Long, now: Long) = (skipped.isEmpty() || newer(version, skipped)) && past(later, LATER, now) }
}
