package tricorder

import org.junit.Assert.*
import org.junit.Test
import kotlin.concurrent.thread

/** Several kits on an invented radio, one step after another. */
private class Air { val all = mutableMapOf<String, Set1>(); val todo = ArrayDeque<() -> Unit>(); var n = 0; val later = mutableListOf<() -> Unit>()
    fun run() { var i = 0; while (todo.isNotEmpty()) { todo.removeFirst()(); check(i++ < 5000) } }
    fun tick() { val l = later.toList(); later.clear(); l.forEach { it() }; run() }
    inner class Set1(val name: String) : Radio { override var ear: Radio.Ear? = null; val lines = mutableMapOf<String, Pair<Set1, String>>(); var hosting = false; var down = false; val got = mutableListOf<String>()
        init { all[name] = this }
        override fun host(game: String, name: String, ways: Set<Way>) { hosting = true }
        override fun search(ways: Set<Way>) { }
        override fun rest() { }
        override fun connect(id: String) { val h = all[id]; if (h == null || !h.hosting || h.down || down) { todo += { ear?.closed(id) }; return }; val a = "in-${n++}"; val bond = byteArrayOf(n.toByte()); lines[id] = h to a; h.lines[a] = this to id; todo += { h.ear?.opened(a, "4701", bond, true, Way.WIFI) }; todo += { ear?.opened(id, "4701", bond, false, Way.WIFI) } }
        override fun send(peer: String, text: String) { val (o, back) = lines[peer] ?: return; todo += { if (back in o.lines) { o.got += text; o.ear?.message(back, text) } } }
        override fun drop(peer: String) { todo += { cut(peer) } }
        fun cut(peer: String) { val (o, back) = lines.remove(peer) ?: return; o.lines.remove(back); ear?.closed(peer); o.ear?.closed(back) }
        override fun close() { hosting = false; lines.keys.toList().forEach(::drop) } }
    fun kit(name: String, keep: MutableMap<String, String> = mutableMapOf()): Pair<Game, Set1> { val s = Set1(name); keep["me"] = name; val g = Game(s, keep::get, { k, v -> if (v == null) keep.remove(k) else keep[k] = v }) { _, w -> later += w }; return g to s }
}

class GameTest {
    private val air = Air(); private val gmKeep = mutableMapOf<String, String>(); private val gm = air.kit("GM", gmKeep).first
    private fun Game.sees() = table!!
    private fun join(name: String, yes: Boolean = true, keep: MutableMap<String, String> = mutableMapOf()): Pair<Game, Air.Set1> { val k = air.kit(name, keep); k.first.find(); k.first.join("GM"); air.run(); gm.sees().asks.firstOrNull { it.name == name }?.let { gm.answer(it, yes); air.run() }; return k }

    @Test fun `anybody calls an alert and anybody ends it`() { gm.start("TNG"); val (a, _) = join("A"); val (b, _) = join("B"); assertEquals(Role.PLAYER, a.role)
        b.alert(Alert.RED); air.run(); for (g in listOf(gm, a, b)) { assertEquals("RED", g.sees().alert); assertEquals("B", g.sees().by) }
        val (c, _) = join("C"); assertEquals("RED", c.sees().alert); a.alert(null); air.run(); for (g in listOf(gm, a, b, c)) assertEquals("", g.sees().alert) }
    @Test fun `nobody gets in, or sees anything, without the game master`() { gm.start("TNG"); val (a, radio) = air.kit("A"); a.find(); a.join("GM"); air.run(); assertEquals(Role.JOINING, a.role); assertEquals("4701", a.code); assertTrue(radio.got.none { "table" in it })
        radio.send("GM", "{\"k\":\"alert\",\"to\":\"RED\"}"); air.run(); assertEquals("", gm.sees().alert); gm.answer(gm.sees().asks.single(), false); air.run(); assertEquals(Role.NONE, a.role); assertEquals("THE GAME MASTER DECLINED", a.note); assertEquals(1, gm.sees().people.size); a.start("TNG"); assertEquals("", a.note) }
    @Test fun `era follows the game master and an alert it does not have`() { gm.start("TNG"); val (a, _) = join("A"); var shown: Table? = null; a.show = { shown = it }; gm.alert(Alert.YELLOW); gm.led("ENT"); air.run(); assertEquals("ENT", shown!!.era); assertEquals("RED", shown!!.alert); gm.led("TOS"); gm.alert(Alert.BLUE); air.run(); assertEquals("", a.sees().alert); gm.leave(); air.run(); assertNull(shown); assertEquals(Role.NONE, a.role) }
    @Test fun `a player cannot do what only leading people may`() { gm.start("TNG"); val (a, _) = join("A"); val (b, _) = join("B"); a.era(Era.VOY); a.flipOpen(); a.trait("FOG", true); a.newScene(); a.remove(a.sees().people.first { it.name == "B" }); a.second(a.sees().people.first { it.name == "A" }); a.title("MINE"); air.run()
        assertEquals("TNG", gm.sees().era); assertTrue(gm.sees().open); assertEquals(1, gm.sees().traits.size); assertEquals(Role.PLAYER, b.role); assertFalse(a.leads); assertNotEquals("MINE", gm.sees().name) }
    @Test fun `co-gm leads, but not over the game master`() { gm.start("TNG"); val (a, _) = join("A"); gm.second(gm.sees().people.first { it.name == "A" }); air.run(); assertTrue(a.leads); a.era(Era.VOY); air.run(); assertEquals("VOY", gm.sees().era)
        val (b, rb) = air.kit("B"); b.find(); b.join("GM"); air.run(); assertEquals("B", a.sees().asks.single().name); a.answer(a.sees().asks.single(), true); air.run(); assertEquals(Role.PLAYER, b.role)
        val (c, _) = air.kit("C"); c.find(); c.join("GM"); air.run(); assertTrue(rb.got.none { "4701" in it }); a.remove(a.sees().people.first { it.rank == Rank.GM }); a.remove(a.sees().people.first { it.name == "B" }); air.run(); assertEquals(Role.NONE, b.role); assertEquals(Role.GM, gm.role) }
    @Test fun `traits belong to all`() { gm.start("TNG"); val (a, _) = join("A"); val (b, _) = join("B"); a.trait(" FOG ", true); b.trait("WAR", false); air.run(); val fog = b.sees().traits.first { it.scene }; assertEquals("FOG", fog.text); b.trait("THICK FOG", true, fog.id); air.run(); assertEquals("THICK FOG", a.sees().traits.first { it.scene }.text); gm.newScene(); air.run(); assertEquals(listOf("WAR"), a.sees().traits.map { it.text }); a.trait("", false, a.sees().traits[0].id); air.run(); assertTrue(gm.sees().traits.isEmpty()); repeat(30) { gm.trait("T$it", true) }; assertEquals(24, gm.sees().traits.size) }
    @Test fun `comes back alone after a lost connection, with the state of then`() { gm.start("TNG"); val (a, ra) = join("A"); ra.down = true; ra.cut("GM"); air.run(); assertEquals(Role.LOST, a.role); assertFalse(gm.sees().people.first { it.name == "A" }.here); gm.alert(Alert.RED); air.tick(); assertEquals(Role.LOST, a.role); ra.down = false; air.tick(); assertEquals(Role.PLAYER, a.role); assertEquals("RED", a.sees().alert); assertEquals(2, gm.sees().people.size); assertTrue(gm.sees().asks.isEmpty()) }
    @Test fun `giving up, then again or leaving`() { gm.start("TNG"); val (a, ra) = join("A"); ra.down = true; ra.cut("GM"); air.run(); a.giveUp(); assertEquals(Role.LOST, a.role); assertFalse(a.trying); ra.down = false; a.again(); air.run(); assertEquals(Role.PLAYER, a.role); a.leave(); air.run(); assertEquals(Role.NONE, a.role); assertEquals(1, gm.sees().people.size) }
    @Test fun `a game goes on after a restart, and another kit cannot pretend`() { gm.start("TNG"); val keep = mutableMapOf<String, String>(); join("A", keep = keep); gm.trait("WAR", false); air.run()
        val gm2 = air.kit("GM", gmKeep).first; gm2.start("VOY", true); assertEquals("WAR", gm2.sees().traits.single().text); val a = air.kit("A", keep).first; a.find(); a.join("GM"); air.run(); assertEquals(Role.PLAYER, a.role); assertEquals("VOY", a.sees().era)
        val b = air.kit("A", mutableMapOf("id" to keep["id"]!!, *keep.keys.filter { it.startsWith("pass:") }.map { it to "00" }.toTypedArray())).first; b.find(); b.join("GM"); air.run(); assertEquals(Role.JOINING, b.role); assertEquals(1, gm2.sees().asks.size); assertEquals(Role.PLAYER, a.role) }
    @Test fun `closed game and nonsense`() { gm.start("TNG"); gm.flipOpen(); val (a, ra) = air.kit("A"); a.find(); a.join("GM"); air.run(); assertEquals("NO NEW PLAYERS AT THE MOMENT", a.note); gm.flipOpen(); a.find(); a.join("GM"); air.run(); gm.answer(gm.sees().asks.single(), true); air.run()
        for (s in listOf("", "{", "[]", "{\"k\":\"trait\"}", "{\"k\":\"alert\",\"to\":\"PINK\"}", "{\"k\":\"rank\",\"to\":\"x\"}")) ra.send("GM", s); air.run(); assertEquals("", gm.sees().alert); repeat(60) { ra.send("GM", "{\"k\":\"alert\",\"to\":\"${if (it % 2 == 0) "RED" else ""}\"}") }; air.run(); assertEquals(Role.GM, gm.role) }
    @Test fun `switched off, the game keeps its switch after a restart`() { val keep = mutableMapOf("shown" to "1"); val kit = { air.kit("Z", keep).first }; val a = kit(); assertTrue(a.known); a.flipShown(); val b = kit(); assertFalse(b.shown); assertTrue(b.known); b.flipShown(); assertTrue(kit().shown) }
    @Test fun `the page is hidden until the seventh press`() { val keep = mutableMapOf<String, String>(); val (a, _) = air.kit("A", keep); assertFalse(a.possible); repeat(6) { assertFalse(a.press(1000L + it)) }; assertFalse(a.press(9000)); repeat(5) { a.press(9001L + it) }; assertFalse(a.possible); assertTrue(a.press(9100)); assertTrue(a.possible); assertTrue(air.kit("A", keep).first.possible)
        a.start("TNG"); repeat(7) { a.press(20000L + it) }; assertFalse(a.possible); assertEquals(Role.NONE, a.role); assertFalse(Game().press()) }
    @Test fun `two who close the game at once do not open it again, and long names stay whole`() { gm.start("TNG"); gm.title("A GAME WITH A LONGER NAME 12345"); val (a, _) = join("A"); gm.second(gm.sees().people.first { it.name == "A" }); air.run(); assertEquals(gm.sees().name, a.sees().name); assertTrue(a.sees().name.length > 24); a.flipOpen(); gm.flipOpen(); air.run(); assertFalse(gm.sees().open); assertFalse(a.sees().open); a.flipOpen(); air.run(); assertTrue(gm.sees().open) }
    @Test fun `who left one game is not already in the next`() { gm.start("TNG"); val (a, _) = join("A"); a.leave(); a.find(); a.join("X"); a.opened("X", "1", ByteArray(1), false, Way.WIFI); a.message("X", Table("g", "n", "TNG", "", "", true, emptyList(), emptyList(), emptyList()).json(false).toString()); assertEquals(Role.JOINING, a.role) }
    @Test fun `names`() { assertEquals("A B", clean(" A\nB\u202e ")); assertEquals(24, clean("x".repeat(99)).length) }

    @Test fun `the line is encrypted, both see the same digits, and a changed byte ends it`() { val door = java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()); val x = java.net.Socket(door.inetAddress, door.localPort); val y = door.accept(); val seen = java.io.ByteArrayOutputStream(); val ao = object : java.io.FilterOutputStream(x.getOutputStream()) { var spoil = false; override fun write(b: ByteArray, o: Int, n: Int) { seen.write(b, o, n); val c = b.copyOfRange(o, o + n); if (spoil && n > 8) c[n - 1] = (c[n - 1] + 1).toByte(); out.write(c) } }; 
        var b: SecureChannel? = null; val t = thread { b = SecureChannel(y.getInputStream(), y.getOutputStream(), false) }; val a = SecureChannel(x.getInputStream(), ao, true); t.join(5000); assertEquals(a.code, b!!.code); assertArrayEquals(a.bond, b!!.bond); assertTrue(Regex("\\d{4}").matches(a.code))
        a.send(1, "RED ALERT".toByteArray()); assertEquals("RED ALERT", String(b!!.receive().drop(1).toByteArray())); assertFalse(String(seen.toByteArray(), Charsets.ISO_8859_1).contains("RED ALERT")); ao.spoil = true; a.send(1, "RED ALERT".toByteArray()); assertThrows(java.io.IOException::class.java) { b!!.receive() } }
    @Test fun onlyWhatIsNewWakesADevice() { fun table(alert: String = "", traits: List<Trait> = emptyList(), asks: List<Ask> = emptyList(), game: String = "g") = Table(game, "NAME", "TNG", alert, "BY", true, emptyList(), traits, asks)
        val one = Trait("1", true, "Dark"); val ask = Ask("p", "TARG", "1234")
        assertTrue(news(null, table(traits = listOf(one))).none); assertEquals("RED", news(null, table("RED")).alert)
        assertEquals("RED", news(table(), table("RED")).alert); assertTrue(news(table("RED"), table("RED")).none); assertTrue(news(table("RED"), table()).none); assertEquals("YELLOW", news(table("RED"), table("YELLOW")).alert)
        assertEquals(listOf("Dark"), news(table(), table(traits = listOf(one))).traits); assertEquals(listOf("Cold"), news(table(traits = listOf(one)), table(traits = listOf(Trait("1", true, "Cold")))).traits)
        assertTrue("moving or taking away is no news", news(table(traits = listOf(one)), table(traits = listOf(Trait("1", false, "Dark")))).none); assertTrue(news(table(traits = listOf(one)), table()).none)
        assertEquals(listOf("TARG"), news(table(), table(asks = listOf(ask))).asks); assertTrue(news(table(asks = listOf(ask)), table(asks = listOf(ask))).none); assertTrue("another game", news(table(game = "other"), table(traits = listOf(one))).none) }
}
