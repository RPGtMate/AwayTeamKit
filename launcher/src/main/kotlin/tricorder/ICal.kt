package tricorder

import java.util.Calendar
import java.util.TimeZone

/** One line of an iCalendar or vCard file. */
class Prop(val name: String, val params: Map<String, String>, val raw: String) { val text get() = Regex("""\\(.)""").replace(raw) { if (it.groupValues[1].lowercase() == "n") "\n" else it.groupValues[1] } }
class Part(val name: String) { val props = mutableListOf<Prop>(); val parts = mutableListOf<Part>(); operator fun get(n: String) = props.firstOrNull { it.name == n }
    fun all(n: String): List<Part> = parts.flatMap { (if (it.name == n) listOf(it) else emptyList()) + it.all(n) } }
/** In milliseconds; a whole day begins at the midnight of this device. */
class Moment(val at: Long, val day: Boolean, val zone: TimeZone = TimeZone.getDefault())

object ICal {
    fun lines(s: String) = s.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").split('\n').filter { it.isNotBlank() }
    fun prop(l: String): Prop? { var quoted = false; var end = -1; val cuts = mutableListOf<Int>()
        for (i in l.indices) { val c = l[i]; if (c == '"') quoted = !quoted else if (!quoted && c == ';') cuts += i else if (!quoted && c == ':') { end = i; break } }
        if (end < 1) return null; val bits = (listOf(-1) + cuts + end).zipWithNext { a, b -> l.substring(a + 1, b) }
        return Prop(bits[0].substringAfterLast('.').uppercase(), bits.drop(1).associate { it.substringBefore('=').uppercase() to it.substringAfter('=', "").trim('"') }, l.substring(end + 1)) }
    fun read(s: String): Part { val root = Part(""); val open = ArrayDeque(listOf(root))
        for (l in lines(s)) { val p = prop(l) ?: continue
            when (p.name) { "BEGIN" -> Part(p.raw.trim().uppercase()).let { open.last().parts += it; open.addLast(it) }; "END" -> if (open.size > 1) open.removeLast(); else -> open.last().props += p } }
        return root }
    fun moment(p: Prop?): Moment? { val v = p?.raw?.trim() ?: return null; val m = Regex("""(\d{4})(\d\d)(\d\d)(?:T(\d\d)(\d\d)(\d\d)(Z?))?""").matchEntire(v) ?: return null; val g = m.groupValues; val day = g[4].isEmpty()
        val zone = if (g[7] == "Z") TimeZone.getTimeZone("UTC") else p.params["TZID"]?.takeIf { !day }?.let { id -> TimeZone.getTimeZone(id).takeIf { it.id != "GMT" || id == "GMT" } } ?: TimeZone.getDefault()
        return Moment(Calendar.getInstance(zone).apply { clear(); set(g[1].toInt(), g[2].toInt() - 1, g[3].toInt(), g[4].toIntOrNull() ?: 0, g[5].toIntOrNull() ?: 0, g[6].toIntOrNull() ?: 0) }.timeInMillis, day, zone) }
    /** "P1DT2H" after [from]. Days go by the calendar: when the clocks change, one has 23 or 25 hours. */
    fun after(from: Moment, s: String): Long { val m = Regex("""([+-]?)P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?""").matchEntire(s.trim()) ?: return from.at; fun n(i: Int) = m.groupValues[i].toLongOrNull() ?: 0
        return Calendar.getInstance(from.zone).apply { timeInMillis = from.at; add(Calendar.DATE, (n(2) * 7 + n(3)).coerceAtMost(36600).toInt()) }.timeInMillis + ((n(4) * 60 + n(5)) * 60 + n(6)) * 1000 }
    private fun nextDay(t: Long) = Calendar.getInstance().apply { timeInMillis = t; add(Calendar.DATE, 1) }.timeInMillis

    fun events(s: String, list: String, color: Int): List<Event> = read(s).all("VEVENT").mapNotNull { e -> val a = moment(e["DTSTART"]) ?: return@mapNotNull null; if (e["STATUS"]?.raw == "CANCELLED") return@mapNotNull null
        val z = moment(e["DTEND"])?.at ?: e["DURATION"]?.let { after(a, it.raw) } ?: if (a.day) nextDay(a.at) else a.at
        Event(e["SUMMARY"]?.text?.trim().orEmpty().ifEmpty { "—" }, a.at, maxOf(z, a.at), a.day, e["LOCATION"]?.text?.trim().orEmpty(), e["DESCRIPTION"]?.text?.trim().orEmpty(), list, color) }
    fun tasks(s: String, list: String, color: Int, path: String, tag: String): List<Task> = read(s).all("VTODO").filter { it["RECURRENCE-ID"] == null }.map { v -> val due = moment(v["DUE"])
        Task("dav:$path", v["SUMMARY"]?.text?.trim().orEmpty().ifEmpty { "—" }, due?.at ?: 0, due?.day ?: false, v["STATUS"]?.raw in setOf("COMPLETED", "CANCELLED") || v["COMPLETED"] != null || v["PERCENT-COMPLETE"]?.raw?.trim() == "100", list, color, v["RRULE"] != null, v["PRIORITY"]?.raw?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 10, tag) }
    fun person(s: String, source: String): Person? { val c = read(s).all("VCARD").firstOrNull() ?: return null
        fun kind(p: Prop) = (p.params["TYPE"] ?: p.params.keys.joinToString(",")).lowercase().split(',').firstOrNull { it in setOf("cell", "home", "work", "fax") }.orEmpty()
        val name = c["FN"]?.text?.trim().orEmpty().ifEmpty { c["ORG"]?.text?.replace(';', ' ')?.trim().orEmpty() }; if (name.isEmpty()) return null
        return Person(name, c.props.filter { it.name == "TEL" }.map { it.text.removePrefix("tel:").trim() to kind(it) }.filter { it.first.isNotEmpty() }.distinctBy { digits(it.first) }, c.props.filter { it.name == "EMAIL" }.map { it.text.trim() }.filter { '@' in it }.distinct(), source) }

    fun stamp(t: Long): String { val c = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = t }; return "%04d%02d%02dT%02d%02d%02dZ".format(java.util.Locale.ROOT, c[Calendar.YEAR], c[Calendar.MONTH] + 1, c[Calendar.DATE], c[Calendar.HOUR_OF_DAY], c[Calendar.MINUTE], c[Calendar.SECOND]) }
    private val STATE = setOf("STATUS", "PERCENT-COMPLETE", "COMPLETED", "LAST-MODIFIED", "DTSTAMP")
    /** The same file with its task done or open again; every other line stays as it is, and so do single days of a repeating task. */
    fun mark(s: String, done: Boolean, now: Long): String { val out = StringBuilder(); var depth = 0; var skip = false; var n = 0; val single = read(s).all("VTODO").map { it["RECURRENCE-ID"] != null }
        for (l in s.replace("\r\n", "\n").split('\n')) {
            if (l.startsWith(" ") || l.startsWith("\t")) { if (!skip) out.append(l).append("\r\n"); continue }
            val u = l.trim().uppercase(); skip = false
            if (u == "BEGIN:VTODO") { depth = if (single.getOrElse(n++) { false }) 0 else 1; out.append(l).append("\r\n"); continue }
            if (depth == 1 && u == "END:VTODO") { val n = stamp(now); out.append("DTSTAMP:$n\r\nLAST-MODIFIED:$n\r\n" + if (done) "STATUS:COMPLETED\r\nPERCENT-COMPLETE:100\r\nCOMPLETED:$n\r\n" else "STATUS:NEEDS-ACTION\r\nPERCENT-COMPLETE:0\r\n"); depth = 0 }
            else if (depth > 0 && u.startsWith("BEGIN:")) depth++ else if (depth > 1 && u.startsWith("END:")) depth--
            else if (depth == 1 && prop(l)?.name in STATE) { skip = true; continue }
            if (l.isNotEmpty()) out.append(l).append("\r\n") }
        return out.toString() }
    fun task(uid: String, title: String, now: Long): String { val safe = title.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(Regex("\\s+"), " ").trim(); val n = stamp(now)
        return "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//RPGtMate//PADDLauncher//EN\r\nBEGIN:VTODO\r\nUID:$uid\r\nDTSTAMP:$n\r\nCREATED:$n\r\nLAST-MODIFIED:$n\r\n${fold("SUMMARY:$safe")}\r\nSTATUS:NEEDS-ACTION\r\nEND:VTODO\r\nEND:VCALENDAR\r\n" }
    /** No line is longer than 75 bytes, and no letter is cut in two. */
    fun fold(l: String): String { val out = StringBuilder(); var n = 0; var i = 0; while (i < l.length) { val k = Character.charCount(l.codePointAt(i)); val c = l.substring(i, i + k); val b = c.toByteArray().size; if (n + b > 73) { out.append("\r\n "); n = 1 }; out.append(c); n += b; i += k }; return out.toString() }
}
fun digits(s: String) = s.filter { it.isDigit() || it == '+' }

class Event(val title: String, val from: Long, val to: Long, val day: Boolean, val place: String, val about: String, val list: String, val color: Int, val id: Long = 0)
/** [id] says where it lives: "dav:path", "org:12" (Tasks.org), "open:12" (OpenTasks). [rank]: 1 is the most urgent, 10 none. */
class Task(val id: String, val title: String, val due: Long, val day: Boolean, val done: Boolean, val list: String, val color: Int, val repeats: Boolean, val rank: Int, val tag: String = "")
class Person(val name: String, val phones: List<Pair<String, String>>, val mails: List<String>, val source: String)

/** The same meeting in two sources is shown once. */
fun mergeEvents(a: List<Event>) = a.sortedWith(compareBy({ it.from }, { !it.day }, { it.title })).distinctBy { Triple(it.title.lowercase(), it.from, it.to) }
/** The same task from two sources is shown once; two of the same name in one source are two. */
fun mergeTasks(a: List<Task>) = a.filter { !it.done }.groupBy { it.title.lowercase() to it.due }.values.flatMap { g -> g.groupBy { it.id.substringBefore(':') }.values.maxBy { it.size } }.sortedWith(compareBy({ if (it.due == 0L) Long.MAX_VALUE else it.due }, { it.rank }, { it.title }))
/** One entry for each name; numbers and addresses come together. */
fun mergePeople(a: List<Person>): List<Person> { val sort = java.text.Collator.getInstance()
    return a.groupBy { it.name.lowercase() }.values.map { g -> Person(g[0].name, g.flatMap { it.phones }.distinctBy { digits(it.first).takeLast(9) }, g.flatMap { it.mails }.distinctBy { it.lowercase() }, g.map { it.source }.distinct().joinToString(" + ")) }.sortedWith { x, y -> sort.compare(x.name, y.name) } }
