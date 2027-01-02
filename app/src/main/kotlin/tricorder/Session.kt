package tricorder

import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

enum class Role { NONE, FINDING, JOINING, GM, PLAYER, LOST }
enum class Way(val title: String) { WIFI("WI-FI"), BLUETOOTH("BLUETOOTH") }
enum class Rank(val title: String) { GM("GAME MASTER"), SECOND("CO-GM"), PLAYER("PLAYER") }
class Mate(val id: String, val name: String, val rank: Rank, val here: Boolean, val way: Way?)
/** A trait of the scene, or of the whole world. */
class Trait(val id: String, val scene: Boolean, val text: String)
class Ask(val id: String, val name: String, val code: String)
/** [game] is known for Wi-Fi; a Bluetooth device only tells its own name. */
class Found(val id: String, val name: String, val game: String?, val way: Way)

/** What everybody in the game sees; [asks] go only to those who may answer them. */
class Table(val game: String, val name: String, val era: String, val alert: String, val by: String, val open: Boolean, val people: List<Mate>, val traits: List<Trait>, val asks: List<Ask>) {
    fun json(answers: Boolean) = JSONObject().put("k", "table").put("game", game).put("name", name).put("era", era).put("alert", alert).put("by", by).put("open", open)
        .put("people", JSONArray(people.map { JSONObject().put("id", it.id).put("name", it.name).put("rank", it.rank.name).put("here", it.here).put("way", it.way?.name ?: "") }))
        .put("traits", JSONArray(traits.map { JSONObject().put("id", it.id).put("scene", it.scene).put("text", it.text) }))
        .put("asks", JSONArray(if (answers) asks.map { JSONObject().put("id", it.id).put("name", it.name).put("code", it.code) } else emptyList<JSONObject>()))
    companion object {
        fun of(j: JSONObject) = Table(j.getString("game"), clean(j.getString("name"), 30), j.getString("era"), j.getString("alert"), clean(j.getString("by")), j.getBoolean("open"),
            j.getJSONArray("people").each { Mate(it.getString("id"), clean(it.getString("name")), Rank.entries.first { r -> r.name == it.getString("rank") }, it.getBoolean("here"), Way.entries.firstOrNull { w -> w.name == it.getString("way") }) },
            j.getJSONArray("traits").each { Trait(it.getString("id"), it.getBoolean("scene"), clean(it.getString("text"), 60)) }, j.getJSONArray("asks").each { Ask(it.getString("id"), clean(it.getString("name")), it.getString("code")) })
    }
}
private fun <T> JSONArray.each(make: (JSONObject) -> T) = (0 until length()).map { make(getJSONObject(it)) }
/** What is new for a kit that nobody looks at: an alert, somebody who wants to join, traits. The first is the alert, if there is one. */
class News(val alert: String, val by: String, val asks: List<String>, val traits: List<String>) { val none get() = alert.isEmpty() && asks.isEmpty() && traits.isEmpty() }
fun news(old: Table?, now: Table): News { val before = old?.takeIf { it.game == now.game }; return News(now.alert.takeIf { it != (before?.alert ?: "") } ?: "", now.by,
    now.asks.filter { a -> before?.asks?.none { it.id == a.id } ?: true }.map { it.name }, if (before == null) emptyList() else now.traits.filter { x -> before.traits.none { it.id == x.id && it.text == x.text } }.map { it.text }) }
fun clean(s: String, most: Int = 24) = s.replace(Regex("[\\p{Cntrl}\\p{Cf}]"), " ").trim().let { if (it.length > most) it.substring(0, it.offsetByCodePoints(0, it.codePointCount(0, most))).trim() else it }

/** The connections. Everything is called and answered on the main thread; what is sent is encrypted below this line. */
interface Radio {
    interface Ear { fun found(f: Found); fun gone(id: String); fun address(s: String); fun trouble(s: String); fun opened(peer: String, code: String, bond: ByteArray, incoming: Boolean, way: Way); fun message(peer: String, text: String); fun closed(peer: String) }
    var ear: Ear?
    fun host(game: String, name: String, ways: Set<Way>)
    fun search(ways: Set<Way>)
    fun rest()
    fun connect(id: String)
    fun send(peer: String, text: String)
    /** What was sent before still goes out. */
    fun drop(peer: String)
    fun close()
}

/**
 * One game. The kit of the GM decides: the others send wishes, it checks them and sends everybody the whole table.
 * Nothing is kept for somebody who is away; who comes back gets the table as it is then.
 */
class Game(private val radio: Radio? = null, private val load: (String) -> String? = { null }, private val save: (String, String?) -> Unit = { _, _ -> }, private val later: (Long, () -> Unit) -> Unit = { _, _ -> }) : Radio.Ear {
    private class Seat(val id: String, var name: String, var rank: Rank, var pass: String, var peer: String? = null, var way: Way? = null)
    private class Guest(val code: String, val bond: ByteArray, val way: Way, var id: String = "", var name: String = "")
    /** Not finished: its switch is only there, among the extensions, after seven presses on the version in SETUP. */
    var shown by mutableStateOf(load("shown") == "1"); private set
    var known by mutableStateOf(shown || load("known") == "1"); private set
    fun flipShown() { shown = !shown; save("shown", if (shown) "1" else null); save("known", if (known) "1" else null); if (!shown && role != Role.NONE) leave() }
    val possible get() = radio != null && shown
    private var presses = 0; private var pressed = 0L
    /** True when this press was the seventh in a row and has brought the game with its switch, or taken both away. */
    fun press(now: Long = System.nanoTime() / 1_000_000): Boolean { if (radio == null) return false; presses = if (now - pressed > 3000) 1 else presses + 1; pressed = now; if (presses < 7) return false; presses = 0; known = !known; save("known", if (known) "1" else null); if (shown != known) flipShown(); return true }
    var role by mutableStateOf(Role.NONE); private set
    var table by mutableStateOf<Table?>(null); private set
    val found = mutableStateListOf<Found>()
    var code by mutableStateOf(""); private set
    var address by mutableStateOf(""); private set
    /** What went wrong, for the page to show. */
    var note by mutableStateOf("")
    var me by mutableStateOf(load("me") ?: funny()); private set
    var ways by mutableStateOf((load("ways") ?: "WIFI,BLUETOOTH").split(',').mapNotNull { w -> Way.entries.firstOrNull { it.name == w } }.toSet()); private set
    var loud by mutableStateOf(load("loud") != "0"); private set
    var old by mutableStateOf(load("host")?.let { runCatching { JSONObject(it).getString("name") }.getOrNull() }); private set
    /** Era and alert for this kit; null: the game is over here. */
    var show: (Table?) -> Unit = { }
    val id = load("id") ?: secret(8).also { save("id", it) }
    val on get() = role == Role.GM || role == Role.PLAYER || role == Role.LOST
    val rank get() = table?.people?.firstOrNull { it.id == id }?.rank ?: Rank.PLAYER
    val leads get() = on && rank != Rank.PLAYER

    private var game = ""; private var title = ""; private var era = ""; private var alert = ""; private var by = ""; private var open = true
    private val seats = LinkedHashMap<String, Seat>(); private val traits = mutableListOf<Trait>(); private val guests = LinkedHashMap<String, Guest>(); private val pace = HashMap<String, MutableList<Long>>()
    private var peer: String? = null; private var target = ""; private var round = 0
    init { radio?.ear = this; if (load("me") == null) save("me", me) }

    fun flip(w: Way) { val to = if (w in ways) ways - w else ways + w; if (to.isEmpty()) return; ways = to; save("ways", to.joinToString(",") { it.name }); if (role == Role.GM) radio?.host(game, title, ways) else if (role == Role.FINDING) find() }
    fun flipLoud() { loud = !loud; save("loud", if (loud) "1" else "0") }
    /** Alerts and news switch the screen on. */
    var wakes by mutableStateOf(load("wakes") != "0"); private set
    fun flipWakes() { wakes = !wakes; save("wakes", if (wakes) "1" else "0") }
    fun rename(to: String) { val n = clean(to); if (n.isEmpty()) return; me = n; save("me", n); if (on) ask("name") { put("text", n) } }

    // --- leading
    fun start(eraNow: String, again: Boolean = false) {
        quiet(); note = ""; seats.clear(); traits.clear(); guests.clear(); game = secret(4); title = clean(load("title") ?: "", 30).ifEmpty { GAMES.random() }; alert = ""; by = ""; open = true; era = eraNow; seats[id] = Seat(id, me, Rank.GM, "")
        if (again) load("host")?.let { s -> runCatching { val j = JSONObject(s); game = j.getString("game"); title = clean(j.getString("name"), 30); traits += j.getJSONArray("traits").each { Trait(it.getString("id"), it.getBoolean("scene"), clean(it.getString("text"), 60)) }
            j.getJSONArray("seats").each { Seat(it.getString("id"), clean(it.getString("name")), Rank.entries.first { r -> r.name == it.getString("rank") }, it.getString("pass")) }.forEach { if (it.id != id) seats[it.id] = it } } }
        role = Role.GM; radio?.host(game, title, ways); tell()
    }
    /** The era of the kit that leads was changed. */
    fun led(to: String) { if (role == Role.GM && to != era) { era = to; tell() } }
    private fun tell() {
        // An alert that this era does not have: a red one stands for a yellow one, as in Enterprise, otherwise it ends.
        Era.entries.firstOrNull { it.name == era }?.let { e -> val has = alertsOf(e).map { it.name }; if (alert.isNotEmpty() && alert !in has) alert = if (alert == "YELLOW" && "RED" in has) "RED" else "" }
        val t = Table(game, title, era, alert, by, open, seats.values.map { Mate(it.id, it.name, it.rank, it.id == id || it.peer != null, it.way) }, traits.toList(), guests.entries.filter { it.value.id.isNotEmpty() }.map { Ask(it.key, it.value.name, it.value.code) })
        val all = t.json(true).toString(); val some = t.json(false).toString()
        for (s in seats.values) s.peer?.let { radio?.send(it, if (s.rank == Rank.PLAYER) some else all) }
        save("host", JSONObject().put("game", game).put("name", title).put("traits", t.json(false).getJSONArray("traits")).put("seats", JSONArray(seats.values.map { JSONObject().put("id", it.id).put("name", it.name).put("rank", it.rank.name).put("pass", it.pass) })).toString()); old = title
        table = t; show(t)
    }
    /** One wish of somebody in the game, or of the GM. What is not allowed is not done. */
    private fun act(who: Seat, j: JSONObject) { val leads = who.rank != Rank.PLAYER; val to = j.optString("to"); val text = j.optString("text")
        when (j.optString("k")) {
            "alert" -> { if (to.isNotEmpty() && Alert.entries.none { it.name == to }) return; if (to == alert) return; alert = to; by = if (to.isEmpty()) "" else who.name }
            "name" -> who.name = clean(text).ifEmpty { return }
            "trait" -> { val s = clean(text, 60); val at = traits.indexOfFirst { it.id == to }
                if (to.isEmpty()) { if (s.isEmpty() || traits.size >= 24) return; traits += Trait(secret(4), j.optBoolean("scene", true), s) } else if (at < 0) return else if (s.isEmpty()) traits.removeAt(at) else traits[at] = Trait(to, j.optBoolean("scene", traits[at].scene), s) }
            "scene" -> { if (!leads || !traits.removeAll { it.scene }) return }
            "era" -> { if (!leads || Era.entries.none { it.name == to }) return; era = to }
            "open" -> { if (!leads) return; val now = if (to.isEmpty()) !open else to == "1"; if (now == open) return; open = now; if (!open) guests.keys.toList().forEach { refuse(it, "closed") } }
            "yes" -> { if (!leads) return; val g = guests[to]?.takeIf { it.id.isNotEmpty() } ?: return; seats[g.id]?.peer?.let { if (it != to) radio?.drop(it) }; guests.remove(to)
                val s = Seat(g.id, g.name, Rank.PLAYER, secret(16), to, g.way); seats[g.id] = s; radio?.send(to, JSONObject().put("k", "in").put("pass", s.pass).put("game", game).toString()) }
            "no" -> { if (!leads || to !in guests) return; refuse(to, "declined") }
            "rank" -> { if (who.rank != Rank.GM) return; val s = seats[to]?.takeIf { it.rank != Rank.GM } ?: return; s.rank = if (s.rank == Rank.PLAYER) Rank.SECOND else Rank.PLAYER }
            "out" -> { if (!leads) return; val s = seats[to] ?: return; if (s.rank == Rank.GM || s.rank == Rank.SECOND && who.rank != Rank.GM) return; seats.remove(to); s.peer?.let { refuse(it, "removed") } }
            "title" -> { if (who.rank != Rank.GM) return; title = clean(text, 30).ifEmpty { return }; save("title", title); radio?.host(game, title, ways) }
            "bye" -> { if (who.rank == Rank.GM) return; seats.remove(who.id); who.peer?.let { radio?.drop(it) } }
            else -> return
        }; tell() }
    private fun refuse(to: String, why: String) { guests.remove(to); radio?.send(to, JSONObject().put("k", "no").put("why", why).toString()); radio?.drop(to) }
    /** More than twenty wishes in two seconds are no longer a person. */
    private fun rushed(p: String): Boolean { val now = System.nanoTime() / 1_000_000; val l = pace.getOrPut(p) { mutableListOf() }; l.removeAll { now - it > 2000 }; l += now; return l.size > 20 }

    // --- wishes, from the page
    private fun ask(k: String, more: JSONObject.() -> Unit = { }) { val j = JSONObject().put("k", k).apply(more); if (role == Role.GM) seats[id]?.let { act(it, j) } else if (role == Role.PLAYER) peer?.let { radio?.send(it, j.toString()) } }
    fun alert(a: Alert?) = ask("alert") { put("to", a?.name ?: "") }
    fun era(e: Era) = ask("era") { put("to", e.name) }
    fun trait(text: String, scene: Boolean, which: String = "") = ask("trait") { put("to", which); put("text", text); put("scene", scene) }
    fun newScene() = ask("scene")
    /** Says what it shall be: two who press at the same moment do not undo each other. */
    fun flipOpen() = ask("open") { put("to", if (table?.open == true) "0" else "1") }
    fun answer(a: Ask, yes: Boolean) = ask(if (yes) "yes" else "no") { put("to", a.id) }
    fun second(p: Mate) = ask("rank") { put("to", p.id) }
    fun remove(p: Mate) = ask("out") { put("to", p.id) }
    fun title(s: String) = ask("title") { put("text", s) }

    // --- joining
    fun find() { quiet(); found.clear(); note = ""; role = Role.FINDING; radio?.search(ways) }
    fun join(to: String) { if (role != Role.FINDING) return; note = ""; code = ""; target = to; role = Role.JOINING; radio?.connect(to) }
    /** For ending, leaving, and giving up a search. */
    fun leave() { val was = role; val p = peer
        if (was == Role.GM) { for (s in seats.values) s.peer?.let { radio?.send(it, "{\"k\":\"end\"}"); radio?.drop(it) }; guests.keys.toList().forEach { refuse(it, "closed") } } else if (was == Role.PLAYER && p != null) radio?.send(p, "{\"k\":\"bye\"}")
        if (was == Role.PLAYER || was == Role.LOST) save("pass:$game", null); over("") }
    private fun quiet() { round++; peer = null; welcome = false; trying = false; radio?.close() }
    private fun over(why: String) { val was = on; quiet(); seats.clear(); guests.clear(); found.clear(); code = ""; address = ""; table = null; role = Role.NONE; note = why; if (was) show(null) }
    /** Tries for half a minute to come back, then the person decides. */
    fun again() { if (role != Role.LOST && role != Role.PLAYER) return; role = Role.LOST; trying = true; val r = ++round; val until = System.nanoTime() + 30_000_000_000; radio?.search(ways)
        fun step() { if (r != round || role != Role.LOST) return; if (System.nanoTime() > until) { giveUp(); return }; if (peer == null) { radio?.connect(target) }; later(4000) { step() } }; step() }
    var trying by mutableStateOf(false); private set
    fun giveUp() { if (role != Role.LOST) return; round++; trying = false; peer?.let { radio?.drop(it) }; peer = null; radio?.rest(); show(null) }

    // --- from the radio
    override fun found(f: Found) { found.removeAll { it.id == f.id || f.game != null && it.game == f.game }; found += f; if (role == Role.LOST && f.game == game) target = f.id }
    override fun gone(id: String) { found.removeAll { it.id == id } }
    override fun address(s: String) { address = s }
    override fun trouble(s: String) { note = s }
    override fun opened(peer: String, code: String, bond: ByteArray, incoming: Boolean, way: Way) {
        if (incoming) { if (role != Role.GM || guests.size >= 6) radio?.drop(peer) else guests[peer] = Guest(code, bond, way); return }
        if (role != Role.JOINING && role != Role.LOST || this.peer != null) { radio?.drop(peer); return }
        this.peer = peer; this.code = code; this.bond = bond; radio?.send(peer, JSONObject().put("k", "hello").put("v", VERSION).put("id", id).put("name", me).toString())
    }
    private var bond = ByteArray(0)
    override fun message(peer: String, text: String) { if (text.length > 24_000) { radio?.drop(peer); return }; runCatching { hear(peer, JSONObject(text)) } }
    private fun hear(p: String, j: JSONObject) { val k = j.getString("k")
        if (role == Role.GM) { if (rushed(p)) { radio?.drop(p); return }
            seats.values.firstOrNull { it.peer == p }?.let { act(it, j); return }; val g = guests[p] ?: return
            if (k == "hello" && g.id.isEmpty()) { if (j.getInt("v") != VERSION) { refuse(p, "version"); return }; val who = j.getString("id").take(40); if (who == id || who.isEmpty()) { refuse(p, "declined"); return }; g.name = clean(j.getString("name")).ifEmpty { "?" }
                // Somebody who was here proves it with the pass from last time, without sending it. The others wait for an answer.
                if (seats[who]?.pass.isNullOrEmpty()) wait(p, g, who) else { g.id = ""; coming[p] = who; radio?.send(p, JSONObject().put("k", "prove").put("game", game).toString()) } }
            else if (k == "proof" && g.id.isEmpty()) { val who = coming.remove(p) ?: return; val s = seats[who]; if (s != null && java.security.MessageDigest.isEqual(j.getString("is").toByteArray(), proof(s.pass, g.bond).toByteArray())) { s.peer?.let { radio?.drop(it) }; guests.remove(p); s.peer = p; s.way = g.way; s.name = g.name; radio?.send(p, JSONObject().put("k", "in").put("pass", s.pass).put("game", game).toString()); tell() } else wait(p, g, who) }
            return }
        if (p != peer) return
        when (k) {
            "prove" -> radio?.send(p, JSONObject().put("k", "proof").put("is", proof(load("pass:" + j.getString("game")) ?: "", bond)).toString())
            "in" -> { game = j.getString("game"); save("pass:$game", j.getString("pass")); welcome = true }
            "table" -> if (welcome) { val t = Table.of(j); role = Role.PLAYER; trying = false; note = ""; table = t; code = ""; radio?.rest(); show(t) }
            "no" -> { val why = j.getString("why"); val known = REFUSED[why] ?: "THE GAME CANNOT BE JOINED"; if (why == "removed") save("pass:$game", null); over(known) }
            "end" -> over("THE GAME HAS ENDED")
        } }
    private var welcome = false; private val coming = HashMap<String, String>()
    private fun wait(p: String, g: Guest, who: String) { if (!open) { refuse(p, "closed"); return }; guests.entries.firstOrNull { it.value.id == who }?.let { refuse(it.key, "declined") }; g.id = who; tell() }
    override fun closed(peer: String) {
        if (role == Role.GM) { coming.remove(peer); pace.remove(peer); val g = guests.remove(peer); val s = seats.values.firstOrNull { it.peer == peer }; s?.peer = null; if (s != null || g != null && g.id.isNotEmpty()) tell(); return }
        if (peer != this.peer && !(this.peer == null && peer == target)) return
        this.peer = null; if (role != Role.PLAYER) welcome = false
        when (role) { Role.PLAYER -> { welcome = false; again() }; Role.JOINING -> { role = Role.FINDING; code = ""; note = "NO ANSWER FROM THERE" }; else -> { } }
    }
    companion object {
        const val VERSION = 1
        val REFUSED = mapOf("declined" to "THE GAME MASTER DECLINED", "closed" to "NO NEW PLAYERS AT THE MOMENT", "version" to "THE TWO KITS HAVE DIFFERENT VERSIONS: UPDATE BOTH", "removed" to "YOU WERE TAKEN OUT OF THE GAME")
        private val random = SecureRandom()
        fun secret(bytes: Int) = ByteArray(bytes).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        fun proof(pass: String, bond: ByteArray) = if (pass.isEmpty()) "-" else javax.crypto.Mac.getInstance("HmacSHA256").run { init(javax.crypto.spec.SecretKeySpec(pass.toByteArray(), "HmacSHA256")); doFinal(bond) }.joinToString("") { "%02x".format(it) }
        /** In every language the same: names, not words. */
        fun funny() = listOf("SLEEPY", "GRUMPY", "BRAVE", "LOST", "HUNGRY", "TINY", "SECRET", "DIZZY", "NOISY", "POLITE").random() + " " + listOf("TRIBBLE", "HORTA", "SEHLAT", "TARG", "GORN", "MUGATO", "TEAPOT", "REDSHIRT", "PICKLE", "GAGH").random()
        val GAMES = listOf("KOBAYASHI EVENING", "DEEP SPACE KITCHEN", "SHORE LEAVE", "TEN FORWARD", "THE LONG WATCH", "RISA OR BUST")
    }
}
