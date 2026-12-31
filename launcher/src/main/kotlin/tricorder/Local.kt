package tricorder

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build.VERSION.SDK_INT
import android.provider.CalendarContract
import android.provider.ContactsContract
import java.util.Calendar
import java.util.TimeZone

/** What other apps keep on this device: the calendars and contacts of all accounts that Android itself syncs (Google; Nextcloud through DAVx5), and the tasks of Tasks.org, which also syncs Google Tasks, or OpenTasks. */
class Local(private val context: Context) {
    companion object { const val TASKS_ORG = "org.tasks.api"; const val OPEN_TASKS = "org.dmfs.tasks"
        const val CALENDAR = android.Manifest.permission.READ_CALENDAR; const val CONTACTS = android.Manifest.permission.READ_CONTACTS
        val ORG = arrayOf("org.tasks.permission.READ_TASKS", "org.tasks.permission.WRITE_TASKS"); val OPEN = arrayOf("org.dmfs.permission.READ_TASKS", "org.dmfs.permission.WRITE_TASKS") }
    fun may(p: String) = context.checkPermission(p, android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED
    @Suppress("DEPRECATION") fun has(authority: String) = context.packageManager.resolveContentProvider(authority, 0) != null
    private fun <T> read(u: Uri, columns: Array<String>, where: String? = null, order: String? = null, row: (Cursor) -> T?): List<T> = runCatching { context.contentResolver.query(u, columns, where, null, order)?.use { c -> generateSequence { if (c.moveToNext()) listOfNotNull(row(c)) else null }.flatten().toList() } }.getOrNull().orEmpty()

    /** Whole days are kept in UTC and shown as days of this device. */
    private fun midnight(utc: Long): Long { val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }; return Calendar.getInstance().apply { clear(); set(u[Calendar.YEAR], u[Calendar.MONTH], u[Calendar.DATE]) }.timeInMillis }
    fun events(from: Long, to: Long): List<Event> { if (!may(CALENDAR)) return emptyList(); val i = CalendarContract.Instances.CONTENT_URI.buildUpon().let { ContentUris.appendId(it, from - 86400000L); ContentUris.appendId(it, to); it.build() }
        return read(i, arrayOf("event_id", "title", "begin", "end", "allDay", "eventLocation", "calendar_displayName", "displayColor", "description"), "visible = 1 AND eventStatus IS NOT 2") { c -> val day = c.getInt(4) == 1
            Event(c.getString(1)?.trim().orEmpty().ifEmpty { "—" }, c.getLong(2).let { if (day) midnight(it) else it }, c.getLong(3).let { if (day) midnight(it) else it }, day, c.getString(5)?.trim().orEmpty(), c.getString(8)?.trim().orEmpty(), c.getString(6).orEmpty(), c.getInt(7), c.getLong(0)) }.filter { it.to > from && it.from < to } }
    fun people(): List<Person> { if (!may(CONTACTS)) return emptyList(); class P(val name: String) { val phones = mutableListOf<Pair<String, String>>(); val mails = mutableListOf<String>() }; val all = LinkedHashMap<Long, P>()
        read(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf("contact_id", "display_name", "data1", "data2")) { c -> val n = c.getString(1); val p = c.getString(2); if (n != null && p != null) all.getOrPut(c.getLong(0)) { P(n) }.phones += p to when (c.getInt(3)) { 1 -> "home"; 2 -> "cell"; 3 -> "work"; 4, 5 -> "fax"; else -> "" } }
        read(ContactsContract.CommonDataKinds.Email.CONTENT_URI, arrayOf("contact_id", "display_name", "data1")) { c -> val n = c.getString(1); val m = c.getString(2); if (n != null && m != null) all.getOrPut(c.getLong(0)) { P(n) }.mails += m }
        return all.values.map { p -> Person(p.name, p.phones.distinctBy { digits(it.first) }, p.mails.distinct(), t("THIS DEVICE")) } }

    private fun org(p: String) = Uri.parse("content://$TASKS_ORG/v0/$p"); private fun open(p: String) = Uri.parse("content://$OPEN_TASKS/$p")
    fun tasks(): List<Task> { val out = mutableListOf<Task>()
        if (has(TASKS_ORG) && may(ORG[0])) { val lists = read(org("lists"), arrayOf("_id", "title")) { c -> c.getLong(0) to c.getString(1).orEmpty() }.toMap()
            out += read(org("tasks"), arrayOf("_id", "title", "due_date", "due_all_day", "completed_at", "list_id", "priority", "recurrence")) { c -> Task("org:" + c.getLong(0), c.getString(1).orEmpty().ifEmpty { "—" }, c.getLong(2), c.getInt(3) == 1, c.getLong(4) > 0, lists[c.getLong(5)] ?: "Tasks.org", 0, false, when (c.getString(6)) { "high" -> 1; "medium" -> 5; "low" -> 9; else -> 10 }) } }
        if (has(OPEN_TASKS) && may(OPEN[0])) out += read(open("tasks"), arrayOf("_id", "title", "due", "is_allday", "status", "list_name", "rrule", "priority"), "status < 2") { c -> val day = c.getInt(3) == 1; val due = c.getLong(2)
            Task("open:" + c.getLong(0), c.getString(1).orEmpty().ifEmpty { "—" }, if (day && due > 0) midnight(due) else due, day, false, c.getString(5) ?: "OpenTasks", 0, !c.getString(6).isNullOrEmpty(), c.getInt(7).takeIf { it > 0 } ?: 10) }
        return out }
    fun mark(id: String, done: Boolean): Boolean = runCatching { val n = id.substringAfter(':').toLong(); val now = System.currentTimeMillis()
        if (id.startsWith("org:")) context.contentResolver.update(ContentUris.withAppendedId(org("tasks"), n), ContentValues().apply { put("completed_at", if (done) now else 0L) }, null, null)
        else context.contentResolver.update(ContentUris.withAppendedId(open("tasks"), n), ContentValues().apply { put("status", if (done) 2 else 0); if (done) put("completed", now) else putNull("completed") }, null, null) }.getOrDefault(0) > 0
    fun canAdd() = has(TASKS_ORG) && may(ORG[1])
    fun add(title: String) = runCatching { context.contentResolver.insert(org("tasks"), ContentValues().apply { put("title", title) }) }.getOrNull() != null
}
