package tricorder

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

class CoreTest {
    @Before fun zone() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))
    private fun cal(vararg l: String) = "BEGIN:VCALENDAR\r\n" + l.joinToString("\r\n") + "\r\nEND:VCALENDAR\r\n"

    @Test fun `an event with a zone, folded and escaped`() { val e = ICal.events(cal("BEGIN:VEVENT", "UID:1", "DTSTART;TZID=America/New_York:20270105T090000", "DURATION:PT1H30M", "SUMMARY:Staff\\, long ti", " tle\\nx", "LOCATION:Deck 1\\; room", "END:VEVENT"), "Work", 5).single()
        assertEquals("Staff, long title\nx", e.title); assertEquals("Deck 1; room", e.place); assertEquals(90 * 60000L, e.to - e.from); assertEquals("20270105T140000Z", ICal.stamp(e.from)); assertFalse(e.day) }
    @Test fun `whole days are days of this device`() { val e = ICal.events(cal("BEGIN:VEVENT", "DTSTART;VALUE=DATE:20270105", "SUMMARY:x", "END:VEVENT"), "", 0).single(); assertTrue(e.day); assertEquals("20270104T230000Z", ICal.stamp(e.from)); assertEquals(86400000L, e.to - e.from) }
    @Test fun `what was called off is not shown`() = assertTrue(ICal.events(cal("BEGIN:VEVENT", "DTSTART:20270105T090000Z", "STATUS:CANCELLED", "SUMMARY:x", "END:VEVENT"), "", 0).isEmpty())
    @Test fun `the alarm in an event does not change it`() = assertEquals("Real", ICal.events(cal("BEGIN:VEVENT", "DTSTART:20270105T090000Z", "BEGIN:VALARM", "SUMMARY:Alarm", "END:VALARM", "SUMMARY:Real", "END:VEVENT"), "", 0).single().title)

    private val todo = cal("BEGIN:VTODO", "UID:7", "DTSTAMP:20260101T000000Z", "SUMMARY:Water the bonsai", "DESCRIPTION:long", " folded", "STATUS:NEEDS-ACTION", "X-OWN;A=\"b:c\":kept", "BEGIN:VALARM", "STATUS:inner", "TRIGGER:-PT5M", "END:VALARM", "END:VTODO")
    @Test fun `marking a task keeps everything else`() { val m = ICal.mark(todo, true, 1798761600000)
        assertTrue(ICal.tasks(m, "", 0, "p", "").single().done); for (l in listOf("DESCRIPTION:long\r\n folded", "X-OWN;A=\"b:c\":kept", "BEGIN:VALARM\r\nSTATUS:inner\r\nTRIGGER:-PT5M\r\nEND:VALARM", "UID:7")) assertTrue(l, l in m); assertEquals(1, Regex("STATUS:COMPLETED").findAll(m).count()); assertEquals(1, Regex("DTSTAMP").findAll(m).count()); assertFalse("NEEDS-ACTION" in m)
        val back = ICal.mark(m, false, 1798761600000); assertFalse(ICal.tasks(back, "", 0, "p", "").single().done); assertFalse("\nCOMPLETED:" in back); assertFalse("PERCENT-COMPLETE:100" in back) }
    @Test fun `single days of a repeating task keep their state`() { val x = cal("BEGIN:VTODO", "UID:7", "SUMMARY:x", "RECURRENCE-ID:20270104T090000Z", "STATUS:COMPLETED", "END:VTODO", "BEGIN:VTODO", "UID:7", "SUMMARY:x", "RRULE:FREQ=DAILY", "STATUS:COMPLETED", "END:VTODO")
        val m = ICal.mark(x, false, 0); assertEquals(1, Regex("STATUS:COMPLETED").findAll(m).count()); assertFalse(ICal.tasks(m, "", 0, "p", "").single().done) }
    @Test fun `tasks of the same name`() { fun k(id: String) = Task(id, "Call", 0, false, false, "", 0, false, 10)
        assertEquals(2, mergeTasks(listOf(k("dav:a"), k("dav:b"))).size); assertEquals(1, mergeTasks(listOf(k("org:1"), k("dav:a"))).size) }
    @Test fun `a day when the clocks change`() { val e = ICal.events(cal("BEGIN:VEVENT", "DTSTART;VALUE=DATE:20270328", "DURATION:P1D", "SUMMARY:x", "END:VEVENT"), "", 0).single(); assertEquals(23 * 3600000L, e.to - e.from) }
    @Test fun `a new task is written and read`() { val s = "Ёлка, свечи; " + "очень ".repeat(20) + "\\ 😀 END:VTODO"; val f = ICal.task("u", s, 0); assertTrue(f.split("\r\n").all { it.toByteArray().size <= 75 }); assertEquals(s, ICal.tasks(f, "", 0, "p", "").single().title); assertEquals("a b", ICal.tasks(ICal.task("u", "a\nb", 0), "", 0, "p", "").single().title) }

    @Test fun `a person`() { val p = ICal.person("BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Beverly C.\r\nitem1.TEL;TYPE=CELL,VOICE:+48 600 000 001\r\nTEL;TYPE=work:tel:22\r\nTEL;TYPE=home:+48600000001\r\nEMAIL;TYPE=HOME:b@example.org\r\nEND:VCARD", "x")!!
        assertEquals("Beverly C.", p.name); assertEquals(listOf("+48 600 000 001" to "cell", "22" to "work"), p.phones); assertEquals(listOf("b@example.org"), p.mails); assertNull(ICal.person("BEGIN:VCARD\r\nEND:VCARD", "")) }
    @Test fun `the same from two sources is one`() { val p = mergePeople(listOf(Person("Ann", listOf("+48600000001" to ""), listOf("A@b.c"), "Nextcloud"), Person("ann", listOf("600 000 001" to "cell"), listOf("a@b.c"), "device"))).single(); assertEquals(1, p.phones.size); assertEquals(1, p.mails.size); assertEquals("Nextcloud + device", p.source)
        fun e(l: String) = Event("Meeting", 5, 9, false, "", "", l, 0)
        assertEquals(1, mergeEvents(listOf(e("a"), e("b"))).size) }

    @Test fun `answers of the server`() { val x = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav" xmlns:x1="http://apple.com/ns/ical/"><d:response><d:href>/remote.php/dav/calendars/a/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
            <d:response><d:href>/remote.php/dav/calendars/a/personal/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/><cal:calendar/></d:resourcetype><d:displayname>Mine</d:displayname><x1:calendar-color>#0082c9ff</x1:calendar-color><cal:supported-calendar-component-set><cal:comp name="VEVENT"/></cal:supported-calendar-component-set><d:current-user-privilege-set><d:privilege><d:read/></d:privilege></d:current-user-privilege-set></d:prop></d:propstat></d:response></d:multistatus>"""
        val c = Dav.collections(x, false).single(); assertEquals("Mine", c.name); assertEquals(0xFF0082C9.toInt(), c.color); assertTrue(c.events); assertFalse(c.tasks); assertFalse(c.writable)
        assertThrows(java.io.IOException::class.java) { Dav.items("<!DOCTYPE a [<!ENTITY b SYSTEM \"file:///etc/passwd\">]><a>&b;</a>", false) } }
    @Test fun `only addresses with encryption`() { assertEquals("https://cloud.example.org/nc", Cloud.address(" cloud.example.org/nc/index.php/apps/files?x=1 ")); assertEquals("https://a.b:8443", Cloud.address("https://a.b:8443/")); assertNull(Cloud.address("")); assertNull(Cloud.address("https://u:p@a.b")); if (!BuildConfig.INSPECT) assertNull(Cloud.address("http://a.b")) }

    @Test fun `the arrangement survives, strangers do not`() { val l = Layout(); l.pins[0] = "a.b/a.b.C#0"; l.pins[4] = "w.x/w.x.Y#10"; l.folders += Folder(1, "House", mutableListOf("c.d/.E#0", "w.x/w.x.Y#10")); l.labels["a.b/a.b.C#0"] = "App"
        val r = Layout.read(l.json().toString()); assertEquals(l.pins.toList(), r.pins.toList()); assertEquals(l.folders[0].apps, r.folders[0].apps); assertEquals("App", r.labels["a.b/a.b.C#0"])
        val out = l.json("0").toString(); assertFalse("w.x" in out); assertEquals("a.b/a.b.C#7", Layout.read(out, "7").pins[0])
        assertNull(Layout.read("""{"padd":1,"pins":["evil; rm",3,"../x/y#0"],"folders":[]}""").pins.firstOrNull { it != null }); assertThrows(Exception::class.java) { Layout.read("{}") } }
    @Test fun `keys and favourites of a place survive, where it is does not get out`() { val l = Layout(); l.folders += Folder(4, "Games", mutableListOf("c.d/.E#0")); l.keys += listOf("page:HOME", "folder:4", "app:a.b/a.b.C#0", "do:WALL", "page:SYSTEMS"); l.places["QUARTERS"] = arrayOfNulls<String>(PINS).also { it[7] = "a.b/a.b.C#0" }
        val r = Layout.read(l.json().toString()); assertEquals(listOf("page:HOME", "folder:1", "app:a.b/a.b.C#0", "do:WALL", "page:SYSTEMS"), r.side(false)); assertEquals("a.b/a.b.C#0", r.places["QUARTERS"]!![7]); r.where = "QUARTERS"; assertEquals("a.b/a.b.C#0", r.pins[7]); r.where = "STARBASE"; assertNull(r.pins[7])
        r.folders.clear(); assertFalse(r.side(false).any { it.startsWith("folder") }); r.replace("a.b/a.b.C#0", null); assertFalse("a.b" in r.json().toString())
        assertTrue(Layout.read("""{"padd":1,"pins":[],"folders":[],"keys":["page:x","do:rm -rf","app:../x","folder:9","page:AGENDA"]}""").keys == listOf("page:AGENDA")); assertTrue("page:CREW" in Layout().apply { joined = true }.side(true)); assertEquals(Layout.usual(true).toSet(), (Layout.usual(false) + "do:WALL").toSet()) }
    @Test fun `as many keys as fit, and all of them reached`() { val k = listOf("page:HOME") + (1..10).map { "part:$it" }; assertEquals(k to 1, pageOf(k, 11, 0)); for (fit in 3..10) { val n = pageOf(k, fit, 0).second; val seen = (0 until n).flatMap { val p = pageOf(k, fit, it).first; assertEquals("page:HOME", p[0]); assertTrue(p.size < fit); p }; assertEquals(k.toSet(), seen.toSet()) }; assertEquals(pageOf(k, 4, 99).first, pageOf(k, 4, pageOf(k, 4, 0).second - 1).first) }
    @Test fun `where it is`() { val all = Place.read(null); fun p(s: Spot) = all.first { it.spot == s }
        val f = Finder(); val home = p(Spot.QUARTERS).apply { on = true; wifi += "ship"; fix = Fix(52.0, 21.0) }; p(Spot.HEADQUARTERS).apply { on = true; fix = Fix(52.1, 21.0) }
        assertEquals(Spot.QUARTERS, f.where(all, null, "ship", null, 0)); assertEquals(Spot.QUARTERS, f.where(all, null, null, Fix(52.001, 21.0, 20f), 0)); assertEquals(Spot.HEADQUARTERS, f.where(all, Spot.QUARTERS, null, Fix(52.1, 21.001, 20f), 0))
        assertNull(f.where(all, null, null, Fix(52.0023, 21.0, 20f), 0)); assertEquals(Spot.QUARTERS, f.where(all, Spot.QUARTERS, null, Fix(52.0023, 21.0, 20f), 0)) // 256 m: outside, but not yet left
        assertNull(f.where(all, Spot.QUARTERS, null, Fix(53.0, 21.0, 20f), 0)); p(Spot.AWAY).on = true; assertEquals(Spot.AWAY, f.where(all, Spot.QUARTERS, null, Fix(53.0, 21.0, 20f), 0))
        assertEquals(Spot.QUARTERS, f.where(all, Spot.QUARTERS, null, null, 1000)); assertEquals(Spot.AWAY, f.where(all, Spot.QUARTERS, null, null, 1000 + Finder.GRACE)); home.on = false; assertEquals(Spot.AWAY, f.where(all, Spot.QUARTERS, "ship", null, 0)) }
    @Test fun `a place is kept`() { val all = Place.read(null); all[0].apply { on = true; name = "Cabin"; wifi += "a \"b\" c"; fix = Fix(1.5, -2.25); era = Era.TOS; sound = false; wall = true; page = Page.AGENDA; own = true; radius = 500 }; val r = Place.read(Place.text(all)); assertEquals(all.map { it.json().toString() }, r.map { it.json().toString() }); assertEquals(Spot.entries.size, Place.read("nonsense").size); assertFalse(Place.read(null).any { it.on }) }
    @Test fun `upper row repeats nothing`() { val usual = listOf(Readout.POWER, Readout.LINK, Readout.ALARM, Readout.STARDATE)
        assertEquals(listOf(Readout.DAY, Readout.STORAGE, Readout.MEMORY), above(usual, false, false)); assertEquals(listOf(Readout.PLACE, Readout.STORAGE, Readout.SUN), above(usual, true, true))
        assertEquals(listOf(Readout.DAY, Readout.LINK, Readout.POWER), above(listOf(Readout.ALARM, Readout.DATE, Readout.LIGHT, Readout.AIR), false, false))
        val all = Readout.entries; for (i in all.indices) for (j in i + 1 until all.size) for (k in j + 1 until all.size) for (l in k + 1 until all.size) for (f in listOf(false, true)) { val s = listOf(all[i], all[j], all[k], all[l]); val o = above(s, f, f); assertEquals(3, o.toSet().size); assertTrue(o.none { it in s }) } }
    @Test fun `sun and stardate`() { val (up, down) = sun(Fix(52.23, 21.01), 172)!!; assertEquals(2 * 60 + 14.0, up, 5.0); assertEquals(19 * 60 + 1.0, down, 5.0); assertNull(sun(Fix(78.2, 15.6), 172)); assertEquals(81000.0, stardate(2027, 1, 365, 0f).toDouble(), 1.0) }
    @Test fun `the upper row shows what was chosen`() { val low = listOf(Readout.POWER, Readout.LINK, Readout.ALARM, Readout.STARDATE); val none = listOf("", "", ""); assertEquals(above(low, false, false), upper(none, low, false, false))
        assertEquals(listOf(Readout.POWER, null, Readout.MEMORY), upper(listOf("POWER", BLANK, ""), low, false, false)); assertEquals(listOf(Readout.UPTIME, Readout.DAY, Readout.STORAGE), upper(listOf("", "DAY", "STORAGE"), low, false, false))
        val all = Readout.entries; for (x in all) for (y in all) if (x != y) for (i in 0..2) { val own = MutableList(3) { "" }; own[i] = x.name; own[(i + 1) % 3] = y.name; val o = upper(own, listOf(Readout.DAY, Readout.UPTIME, Readout.HEAT, Readout.DATE), true, true); assertEquals(3, o.toSet().size) } }
    @Test fun `only known settings come from the other app`() { assertTrue(Joint.check("era", "TOS")); assertTrue(Joint.check("language", "pt-BR")); assertTrue(Joint.check("share.era", "0")); for ((k, v) in listOf("era" to "XYZ", "language" to "../../x", "light" to "55", "joined" to "yes", "layout" to "{}")) assertFalse(k, Joint.check(k, v)); for (e in Era.entries) assertTrue(e in PALETTES) }
    @Test fun `when a new version is offered`() { val h = 3600000L; val now = 1000 * h; assertTrue(Due.offered("0.3.0", "", "", 0, now)); assertFalse(Due.offered("0.3.0", "0.3.0", "", 0, now)); assertTrue(Due.offered("0.3.1", "0.3.0", "", 0, now))
        assertFalse(Due.offered("0.3.0", "", "0.3.0", now - 23 * h, now)); assertTrue(Due.offered("0.3.0", "", "0.3.0", now - 24 * h, now)); assertTrue(Due.offered("0.3.1", "", "0.3.0", now - h, now))
        assertFalse(Due.past(now - 14 * 60000, Due.SPAN, now)); assertTrue(Due.past(now - 15 * 60000, Due.SPAN, now)); assertTrue(Due.past(now + h, Due.SPAN, now)) } // the clock was set back
    @Test fun `search order`() = assertEquals(listOf("Mail", "Mailbox", "K-9 Mail", "Gmail", "Émail"), search(listOf("Gmail", "K-9 Mail", "Émail", "Mailbox", "Camera", "Mail"), "mail") { it })

    @Test fun `every text has a translation with the same places`() { val used = java.io.File("src/main/kotlin").walk().filter { it.extension == "kt" }.flatMap { TEXT.findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet() + Page.entries.map { it.title } + PALETTES.keys.map { it.title }
        java.io.File("build").mkdirs(); java.io.File("build/texts.txt").writeText((used + EXTRA).sorted().joinToString("\n")); for (l in Words.ALL) { val f = java.io.File("src/main/assets/lang/$l.json"); if (!f.exists()) continue; val j = org.json.JSONObject(f.readText()); for (u in used + EXTRA) { assertTrue("$l: $u", j.optString(u).isNotBlank()); assertEquals("$l: $u", u.split("%s").size, j.getString(u).split("%s").size) } } }
    private val TEXT = Regex("""\bt\("((?:[^"\\]|\\.)+)"""")
    /** Chosen by a condition inside t(…). */
    private val EXTRA by lazy { java.io.File("src/main/kotlin").walk().filter { it.extension == "kt" }.flatMap { Regex("""\bt\(if \([^"]*\) "([^"]+)" else "([^"]+)"""").findAll(it.readText()).flatMap { m -> m.groupValues.drop(1) } }.toSet() + Regex(""""([A-Z][A-Z0-9 ,.;:'…-]{2,})"""").let { r -> listOf("Setup", "Places", "Status", "Catalog").flatMap { f -> r.findAll(java.io.File("src/main/kotlin/tricorder/$f.kt").readText().replace(Regex("APP_.*"), "")).map { it.groupValues[1] } } }.toSet() - NAMES }
    /** In capitals, but names of something, not texts. */
    private val NAMES = setOf("DEPRECATION", "AWAYTEAMKIT", "WI-FI", "BLUETOOTH", "TASKS.ORG", "OPENTASKS", "NEXTCLOUD", "WALL_", "DEVICE", "CREW", "READ", "MUSIC", "GALLERY", "MESSAGING", "EMAIL", "CALENDAR", "CALCULATOR", "SEARCH", "LINK", "KIT", "EEE ", "WI-FI ")
}
