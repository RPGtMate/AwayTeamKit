package tricorder

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    private val fx = mutableListOf<Fx>()
    private val m = Machine { fx += it }
    private fun open() { m.toggleLid(); m.settled(); fx.clear() }

    @Test fun kinds() {
        for (k in Kind.entries) assertEquals(4, Scene.keys(k).size)
        assertEquals(Kind.entries.toList(), generateSequence(Kind.SCIENCE) { it.next() }.take(3).toList())
        for (s in Scene.of(Kind.ENGINEERING)) assertEquals(4, Finding(s, 5).rows.size)
        val core = List(400) { Finding(Scene.CORE, it) }; assertTrue(core.count { it.fault } in 60..140)
        for (f in core) assertEquals(f.fault, f.rows[3].value.substringBefore(' ').toInt() < 50)
        assertTrue(List(99) { Finding(Scene.SPECTRUM, it) }.none { it.fault })
    }
    @Test fun `ten rounds leave no loop and one cue each`() {
        repeat(10) { m.toggleLid(); m.settled(); m.scan(); m.release(); m.toggleLid(); m.settled() }
        assertEquals(Lid.CLOSED, m.lid)
        for (f in Fx.entries) assertEquals(f.name, 10, fx.count { it == f })
    }
    @Test fun `closing during a scan is silent about a result`() { open(); m.scan(); m.toggleLid(); assertEquals(listOf(Fx.SENSORS_ON, Fx.LOOP_ON, Fx.LOOP_OFF, Fx.SENSORS_OFF, Fx.CLOSE), fx) }
    @Test fun `leaving stops everything`() { open(); m.scan(); m.interrupt(); m.release(); assertEquals(listOf(Fx.SENSORS_ON, Fx.LOOP_ON, Fx.LOOP_OFF, Fx.SENSORS_OFF), fx); assertEquals(Lid.READY, m.lid) }
    @Test fun `closed does not scan and a moving lid is left alone`() { m.scan(); assertTrue(fx.isEmpty()); m.toggleLid(); m.toggleLid(); m.scan(); assertEquals(listOf(Fx.OPEN), fx) }

    @Test fun `findings come back and add up`() {
        for (s in Scene.entries) for (seed in 1..40) { assertEquals(Finding(s, seed).rows, Finding(s, seed).rows); assertTrue(Finding(s, seed).rows.isNotEmpty()) }
        assertEquals(1f, Finding(Scene.ELEMENT, 7).rows.map { it.part }.sum(), .001f)
    }
    @Test fun `trace keeps the newest`() { val t = Trace(4); assertTrue(t.last.isNaN()); (1..6).forEach { t.add(it.toFloat()) }; assertEquals(listOf(3f, 4f, 5f, 6f), t.toList()); assertEquals(6f, t.last, 0f); assertEquals(3f, t.min, 0f) }
    @Test fun `stardate`() { assertEquals(41000f, stardate(1987, 1, 365, 0f), .1f); assertEquals(80500f, stardate(2026, 183, 365, .5f), 1f) }

    @Test fun `stardate of the old series`() { assertEquals(1000.5f, stardateOld(java.time.LocalDate.of(1966, 9, 8).toEpochDay(), .5f), .01f); assertTrue(stardateOld(java.time.LocalDate.of(2026, 12, 30).toEpochDay(), 0f) in 1000f..9999.9f) }
    @Test fun `eras and devices stand by year and go round`() {
        assertEquals(listOf("ENT", "SNW", "TOS", "TR560", "TR580", "TR590"), Mark.BY_YEAR.map { it.name }); assertEquals(listOf("ENT", "SNW", "TOS", "TNG", "DS9", "VOY", "FILM"), Era.BY_YEAR.map { it.name })
        assertEquals(Mark.entries.toSet(), generateSequence(Mark.TR580) { it.next() }.take(6).toSet()); assertEquals("TR580", Mark.entries[1].name) // the saved choice of older versions
    }
    @Test fun `sound names`() { assertEquals("tos/key", cueOf("My pack/tos/key.WAV")); assertEquals("tricorder-tos/scan", cueOf("tricorder-tos/scan.mp3")); assertEquals("scan", cueOf("scan.ogg")); assertEquals(null, cueOf("tos/scan.wav")); assertTrue(ofDevice("tricorder-ent/scan")); assertTrue(!ofDevice("ent/key"))
        assertEquals(PADD_CUES.map { "tos/" + it.first }.toSet() - "tos/denied", Community.FILES.keys.filter { it.startsWith("tos/") }.toSet()); assertTrue(Community.FILES.keys.none { it.endsWith("/yellow") }) }
    @Test fun `sources take turns`() {
        val a = "https://trekcore.com/audio/a.mp3"; val b = "https://www.stdimension.org/MediaLib/effects/b.wav"; val c = "https://archive.org/download/SSE_Library_SCIFI/c.mp3"
        assertEquals(emptySet<String>(), Community.gather(mapOf("x" to listOf(a, b), "y" to listOf(b))) { u, q -> if (u == a) emptySet() else q.toSet() }) // gone at the first, there at the second
        assertEquals(setOf("x"), Community.gather(mapOf("x" to listOf(a, b), "y" to listOf(c))) { u, q -> if (u == c) q.toSet() else emptySet() })
        assertNull(Community.gather(mapOf("x" to listOf(a, b), "y" to listOf(c))) { _, _ -> null }) // no connection
        var asked = 0; val many = (1..20).associate { "k$it" to listOf("https://trekcore.com/audio/$it.mp3", b) }
        assertEquals(emptySet<String>(), Community.gather(many) { u, q -> if (u == b) q.toSet() else { asked++; null } }); assertEquals(3, asked) // a silent site is left alone
        assertEquals(listOf(1f, 2f), Community.part("$a#0.1-0.3", Pcm.Clip(10, FloatArray(5) { it.toFloat() })).x.toList()); assertEquals(5, Community.part(a, Pcm.Clip(10, FloatArray(5))).x.size)
    }

    @Test fun `stamp of the sound list`() { val f = Community.FILES; assertEquals(Community.STAMP, Community.stampOf(f.entries.reversed().associate { it.key to it.value })); assertTrue(Community.STAMP != Community.stampOf(f - "scan")); assertTrue(Community.STAMP != Community.stampOf(f + ("scan" to listOf("other.wav")))) }
    @Test fun `computed sounds`() { val at = java.io.File("../shared/assets/sounds/synth"); val all = SPECIAL + DEVICE_CUES.map { it.first } + listOf("padd", "alarm")
        assertEquals(all.map { "$it.wav" }.toSet(), at.walkTopDown().filter { it.isFile }.map { it.relativeTo(at).path }.toSet())
        for (e in listOf("", "ent/", "snw/", "tos/")) { val x = listOf("alarm", if (e.isEmpty()) "alert" else "denied").map { java.io.File(at, "$e$it.wav").readBytes().toList() }; assertEquals(2, x.toSet().size); assertTrue(x[0].size > 44 + 44100 * 2 * 1.4) } } // a red alert is repeated without a gap
    @Test fun `an alert sounds only where the show has a sound`() {
        for (e in Era.entries) { val l = signalsOf(e); assertEquals(l.size, l.map { it.alert }.toSet().size); assertTrue(l.any { it.alert == Alert.RED })
            for (s in l) if (s.alert != Alert.RED) { val cue = e.name.lowercase() + "/" + s.alert.cue; val has = when (s.heard) { Heard.RECORDED -> cue in Community.FILES || SAME[cue] in Community.FILES; Heard.MEASURED -> cue in SPECIAL; Heard.SILENT -> cue !in Community.FILES && cue !in SPECIAL && cue !in SAME }; assertTrue(cue, has) } }
        assertEquals(listOf(Alert.RED), alertsOf(Era.ENT)); assertEquals(listOf(Alert.YELLOW, Alert.RED), alertKeys(Era.VOY, null)); assertEquals(listOf(Alert.BLUE, Alert.RED), alertKeys(Era.VOY, Alert.BLUE)); assertEquals("voy/blue", cueOf("pack/voy/Blue.mp3"))
    }
    @Test fun `links of the workbench`() { val s = spot("/npc/stats", "NpcStats.title", "ru")!!; assertEquals("/npc/stats", s.at); assertNull(s.page); assertEquals(12, spot("#12", "a.b_one", "xx")!!.page); assertEquals("", spot("#12", "a.b", "xx")!!.lang)
        for (at in listOf("//evil.example/x", "https://evil.example", "/a?b", "#x", "", null)) assertNull(spot(at, "a.b", "ru")); assertNull(spot("/npc", "a'b", "ru")); assertNull(spot("/npc", null, "ru")) }
    @Test fun `a siren keeps its rhythm`() { fun secs(n: Double, lead: Double) = Pcm.cue(Pcm.Clip(44100, FloatArray((n * 44100).toInt()) { if (it < lead * 44100) 0f else kotlin.math.sin(it * .09f) * .5f }), "tng/alarm")!!.let { (it.size - 44) / 88200.0 }
        assertEquals(5.77, secs(5.77, .2), .001); assertEquals(1.92, secs(1.0, .1), .001); assertEquals(11.0, secs(20.0, .0), .001) }
    @Test fun `candidates`() { val at = java.io.File(System.getenv("CANDIDATES") ?: return); at.listFiles()!!.filter { it.name.endsWith(".in.wav") }.forEach { f -> val cue = f.name.substringBefore("__").replace('-', '/'); java.io.File(at, f.name.replace(".in.wav", ".out.wav")).writeBytes(Pcm.cue(Pcm.wav(f.readBytes())!!, cue)!!) } }
    @Test fun `markdown blocks`() {
        val b = markdown("---\ntags: x\n---\n# Crew #\ntwo\nlines\n\n- [x] done\n  - sub\n1. one\n> said\n> more\n\n| A | B |\n|---|:-:|\n| 1 | 2 |\n\n***\n```\na | b\n```\nend")
        assertEquals(listOf(Block.Head(1, "Crew"), Block.Para("two lines"), Block.Item(0, "•", "done", true), Block.Item(1, "•", "sub"), Block.Item(0, "1.", "one"), Block.Quote("said\nmore"), Block.Table(listOf(listOf("A", "B"), listOf("1", "2"))), Block.Rule, Block.Code("a | b"), Block.Para("end")), b)
    }
    @Test fun `markdown inside a line`() {
        assertEquals(listOf(Span("a "), Span("b", bold = true), Span(" "), Span("c", italic = true), Span(" snake_case_x "), Span("Док", link = "note:Док"), Span(" "), Span("t", link = "https://e.org/x"), Span(" "), Span("https://e.org", link = "https://e.org")), spans("a **b** *c* snake_case_x [[Док]] [t](https://e.org/x) https://e.org"))
        assertEquals("**", spans("**").joinToString("") { it.text }); assertEquals("", spans("").joinToString("") { it.text })
    }
    @Test fun `never fails on odd texts`() { val r = Random(1); repeat(3000) { val s = List(r.nextInt(40)) { "#*_-|[]()>`\n x1.~!\\".random(r) }.joinToString(""); markdown(s).forEach { b -> if (b is Block.Para) spans(b.text) } } }

    @Test fun `task roll`() {
        val t = Task(listOf(1, 4, 12, 20), 13, 4, 3); assertEquals(5, t.successes); assertEquals(1, t.complications); assertEquals(2, t.momentum)
        assertEquals(2, Task(listOf(1), 9, 0, 1).successes); assertEquals(0, Task(listOf(15, 16), 14, 0, 1).momentum)
        val c = Challenge(listOf(1, 2, 3, 4, 5, 6)); assertEquals(5, c.total); assertEquals(2, c.effects)
    }

    @Test fun rosterKeepsMoreThanTheSite() {
        fun p(n: Int) = Person("P$n", false, "c$n", n.toLong())
        val five = (1..5).map(::p)
        assertEquals((1..6).map(::p), merge(five, five, (2..6).map(::p)))                              // pushed out: stays here
        assertEquals(listOf(p(1), p(3)), merge(listOf(p(1), p(2)), listOf(p(1), p(2)), listOf(p(1), p(3)))) // edited: replaced
        assertEquals((1..5).map(::p) + p(9), merge(five + p(6), listOf(p(2), p(3), p(4), p(5), p(6)), listOf(p(2), p(3), p(4), p(5), p(9))))
    }

    @Test fun heartRateOfASensor() {
        assertEquals(72, pulseOf(byteArrayOf(0, 72))); assertEquals(200, pulseOf(byteArrayOf(16, 200.toByte(), 1, 2))); assertEquals(260, pulseOf(byteArrayOf(1, 4, 1)))
        assertEquals(null, pulseOf(byteArrayOf(0, 0))); assertEquals(null, pulseOf(byteArrayOf(1, 72))); assertEquals(null, pulseOf(byteArrayOf()))
        val now = 1_000_000_000L; assertEquals(listOf("NOW", "5 MIN AGO", "3 H AGO", "2 D AGO"), listOf(20L, 300L, 3 * 3600L, 2 * 86400L).map { age(now - it * 1000, now) })
    }

    @Test fun `languages have the same texts and placeholders`() {
        val files = java.io.File("src/main/assets/lang").listFiles()!!.sortedBy { it.name }; assertEquals(Words.ALL.map { it.first }.filter { it.isNotEmpty() && it != "en" }.sorted(), files.map { it.nameWithoutExtension }.sorted())
        val all = files.map { f -> Regex("^\"(.*?)\": \"(.*)\",?$", RegexOption.MULTILINE).findAll(f.readText()).associate { it.groupValues[1] to it.groupValues[2] } }
        for (one in all) { assertTrue(one.size > 280); assertEquals(all[0].keys, one.keys); for ((k, v) in one) { assertTrue(k, v.isNotBlank()); assertEquals(k, k.split("%s").size, v.split("%s").size) } }
    }
    @Test fun `language of the phone`() { assertEquals("pt-BR", Words.ofPhone("pt")); assertEquals("he", Words.ofPhone("iw")); assertEquals("en", Words.ofPhone("ja")); assertEquals("ru", Words.ofPhone("ru")) }
    @Test fun `label in two lines`() { assertEquals(listOf("SEND", "ALL"), twoLines("SEND ALL")); assertEquals(listOf("SCAN"), twoLines("SCAN")) }

    @Test fun `backup comes back whole, and restoring never replaces anything`() {
        val top = kotlin.io.path.createTempDirectory().toFile(); val from = java.io.File(top, "a/notes").apply { mkdirs() }; val to = java.io.File(top, "b/notes").apply { mkdirs() }
        java.io.File(from, "Журнал.md").writeText("один"); java.io.File(from, "Same.md").writeText("x"); java.io.File(from, "Other.md").writeText("theirs")
        java.io.File(to, "Same.md").writeText("x"); java.io.File(to, "Other.md").writeText("mine")
        val out = java.io.ByteArrayOutputStream()
        Backup.write(out, mapOf("scans.json" to "[5]", "secret.txt" to "?"), mapOf("notes" to from))
        val (lists, added) = Backup.read(out.toByteArray().inputStream(), setOf("scans.json"), mapOf("notes" to to))!!
        assertEquals(mapOf("scans.json" to "[5]"), lists); assertEquals(2, added)
        assertEquals(mapOf("Журнал.md" to "один", "Same.md" to "x", "Other.md" to "mine", "Other (2).md" to "theirs"), to.listFiles()!!.associate { it.name to it.readText() })
        assertEquals(0, Backup.read(out.toByteArray().inputStream(), setOf("scans.json"), mapOf("notes" to to))!!.second)
        assertEquals(null, Backup.read("no zip".byteInputStream(), emptySet(), emptyMap()))
        assertTrue(Backup.place(to, "../../out.md", byteArrayOf(1))); assertEquals(false, java.io.File(top, "out.md").exists()); top.deleteRecursively()
    }
    @Test fun `newer versions`() {
        for ((a, b) in listOf("0.5.0" to "0.4.9", "v0.10.0" to "0.9.0", "1.0" to "0.9.9", "0.5.1" to "0.5")) assertTrue("$a > $b", newer(a, b))
        for ((a, b) in listOf("0.5.0" to "0.5.0", "0.5" to "0.5.0", "0.4.9" to "0.5.0", "beta" to "0.1", "" to "0.1", "0.6-rc1" to "0.5", "99999999999" to "1")) assertEquals("$a > $b", false, newer(a, b))
    }

    private fun wav(rate: Int, channels: Int, bits: Int, seconds: Double, f: (Double) -> Double): ByteArray { val n = (rate * seconds).toInt(); val b = java.nio.ByteBuffer.allocate(44 + n * channels * bits / 8).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * bits / 8).putShort((channels * bits / 8).toShort()).putShort(bits.toShort()).put("data".toByteArray()).putInt(n * channels * bits / 8)
        for (i in 0 until n) repeat(channels) { val v = f(i / rate.toDouble()); if (bits == 8) b.put((128 + v * 127).toInt().toByte()) else b.putShort((v * 32767).toInt().toShort()) }; return b.array() }
    @Test fun `a recording becomes a cue`() {
        for ((rate, channels, bits) in listOf(Triple(22050, 1, 8), Triple(22050, 2, 16), Triple(48000, 1, 16), Triple(44100, 1, 16))) {
            val c = Pcm.wav(wav(rate, channels, bits, 1.0) { .1 * kotlin.math.sin(2 * Math.PI * 1000 * it) })!!; assertEquals(rate, c.rate); assertEquals(rate, c.x.size)
            val out = Pcm.wav(Pcm.cue(c, "key")!!)!!; assertEquals(44100, out.rate); assertEquals(44100.0, out.x.size.toDouble(), 3.0)
            val mid = out.x.slice(10000 until 34100); assertEquals(.16, kotlin.math.sqrt(mid.sumOf { (it * it).toDouble() } / mid.size), .02); assertEquals(1093, mid.zipWithNext().count { (a, b) -> a < 0 && b >= 0 } * 2, 3)
            assertTrue(Pcm.wav(Pcm.cue(c, "scan")!!)!!.x.size < out.x.size)
        }
        assertNull(Pcm.cue(Pcm.Clip(22050, FloatArray(22050)), "key")); assertNull(Pcm.cue(Pcm.Clip(22050, FloatArray(3)), "key"))
        val r = Random(5); repeat(2000) { Pcm.wav(wav(22050, 1, 16, .01) { 0.0 }.also { b -> repeat(4) { b[r.nextInt(b.size)] = r.nextInt().toByte() } }.copyOf(r.nextInt(500))) }
    }
    private fun assertEquals(want: Int, got: Int, by: Int) = assertTrue("$want $got", kotlin.math.abs(want - got) <= by)
    @Test fun `each cue has a recording and a place`() {
        assertEquals(82, Community.FILES.size); assertTrue(Community.FILES.keys.containsAll(Community.BORROWED)); assertEquals(COMMUNITY_LIST.lines().count { " = " in it }, Community.FILES.size); assertTrue(Community.FILES["tos/alarm"] != Community.FILES["tng/alarm"]); for (c in Community.FILES.keys) assertEquals(c, cueOf("pack/$c.WAV"))
        assertEquals("key", cueOf("key.mp3")); assertNull(cueOf("../../etc/passwd")); assertNull(cueOf("tng/scan.wav")); assertNull(cueOf("readme.txt"))
    }
    @Test fun `alert cues are those of the alerts`() = assertEquals(Alert.entries.filter { it != Alert.RED }.map { it.cue to it.title }, ALERT_CUES)
    @Test fun `an open page does not delete what came meanwhile`() { fun p(n: Int) = Person("$n", false, "c$n", n.toLong())
        val g = Given(); val page = g.next(listOf(p(1), p(2))); g.next(listOf(p(1), p(2), p(3)))
        val now = listOf(p(1), p(2), p(4)); assertEquals(listOf(p(1), p(2), p(3), p(4)), merge(listOf(p(1), p(2), p(3)), g.told(page, now), now)); val then = listOf(p(1), p(4)); assertEquals(listOf(p(1), p(3), p(4)), merge(listOf(p(1), p(2), p(3), p(4)), g.told(page, then), then)) }
    @Test fun `what was deleted in the app stays away`() { fun p(n: Int) = Person("$n", false, "c$n", n.toLong())
        assertEquals(listOf(p(2), p(3)), merge(listOf(p(2)), listOf(p(1), p(2)), listOf(p(1), p(2), p(3)))) }
    @Test fun `the way in a link`() { assertEquals(listOf("b", "note"), way("../B/Note#head")); assertEquals(listOf("note"), way("Note")) }
}
