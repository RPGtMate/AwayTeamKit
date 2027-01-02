package tricorder

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Above every page while a game runs: who called the alert, and the traits of the world and the scene. A press leads to where they are changed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Above(m: Model, d: Desk, modifier: Modifier = Modifier) { val g = d.game; if (!g.on) return; val table = g.table ?: return; val l = LocalLook.current
    val alert = d.alert; if (alert == null && table.traits.isEmpty() && g.role != Role.LOST) return
    FlowRow(modifier.fillMaxWidth().heightIn(max = 92.dp).verticalScroll(rememberScrollState()).clickable { if (m.view == View.PADD) { m.tone("open"); m.page = "GAME" } else m.openPadd("GAME") }.padding(vertical = 3.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(4.dp)) {
        @Composable fun sign(s: String, back: Color?, edge: Color) = Box(Modifier.clip(RoundedCornerShape(if (l.skin == Skin.LCARS) 50 else 15)).then(if (back != null) Modifier.background(back) else Modifier.background(Color.Black.copy(.45f))).border(1.5.dp, edge, RoundedCornerShape(if (l.skin == Skin.LCARS) 50 else 15)).padding(horizontal = 10.dp, vertical = 3.dp)) { Say(s, 14.sp, if (back != null) Color.Black else l.text, lines = 2) }
        if (g.role == Role.LOST) sign(t("CONNECTION LOST"), Color.White, Color.White)
        if (alert != null && table.by.isNotEmpty()) sign(t(alert.name(m.era)) + "  ·  " + table.by, alert.color, alert.color)
        for ((scene, some) in table.traits.sortedBy { it.scene }.groupBy { it.scene }) { Say(t(if (scene) "SCENE" else "WORLD"), 12.sp, if (scene) l.b else l.d, Modifier.padding(vertical = 5.dp)); for (x in some) sign(x.text, if (x.scene) null else l.d, if (x.scene) l.b else l.d) }
    } }

/** Starting or joining a game; after that the settings of the game for those who lead, or the page of a player. */
@Composable fun GamePage(m: Model, d: Desk) { val l = LocalLook.current; val g = d.game; val table = g.table; val scroll = rememberScrollState(); LaunchedEffect(g.role) { scroll.scrollTo(0) }
    val high = Modifier.fillMaxHeight()
    @Composable fun head(s: String) = Say(t(s), 18.sp, l.title, Modifier.padding(top = 12.dp, bottom = 2.dp))
    @Composable fun hint(s: String) = Say(t(s), 14.sp, l.b, Modifier.padding(vertical = 3.dp), lines = 6)
    @Composable fun line(name: String, value: String, color: Color = l.c, wide: Int = 104, press: () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) { Say(name, 17.sp, l.a, Modifier.weight(1f), lines = 2); Pill(value, color, Modifier.width(wide.dp).then(high)) { m.tone("key"); press() } }
    @Composable fun flip(name: String, on: Boolean, press: () -> Unit) = line(t(name), if (on) "ON" else "OFF", if (on) l.title else l.c, press = press)
    @Composable fun key(s: String, color: Color, press: () -> Unit) = Pill(s, color, Modifier.fillMaxWidth().padding(vertical = 5.dp).height(46.dp)) { m.tone("key"); press() }
    /** Two presses for what cannot be taken back. */
    @Composable fun sure(s: String, press: () -> Unit) { var ask by remember { mutableStateOf(false) }; LaunchedEffect(ask) { if (ask) { kotlinx.coroutines.delay(4000); ask = false } }; key(if (ask) "SURE?" else s, if (ask) Alert.RED.color else l.c) { if (ask) press() else ask = true } }
    @Composable fun sureSmall(s: String, modifier: Modifier, press: () -> Unit) { var ask by remember { mutableStateOf(false) }; LaunchedEffect(ask) { if (ask) { kotlinx.coroutines.delay(4000); ask = false } }; Pill(if (ask) "SURE?" else s, if (ask) Alert.RED.color else l.c, modifier) { if (ask) { m.tone("close"); press() } else { m.tone("key"); ask = true } } }
    /** A name that can be written anew. */
    @Composable fun named(label: String, now: String, most: Int = 24, to: (String) -> Unit) { var open by remember { mutableStateOf(false) }; if (!open) line(now, "CHANGE") { open = true } else { val s = remember { TextFieldState(now) }; val done = { to(clean(s.text.toString(), most)); open = false }
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(42.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Field(s, label, Modifier.weight(1f), go = done, text = true); Pill("SAVE", l.a, Modifier.width(84.dp).then(high)) { m.tone("ok"); done() } } } }
    @Composable fun ways() { for (w in Way.entries) flip(w.title, w in g.ways) { d.flipWay(w) } }

    @Composable fun traits() { head("TRAITS OF THE SCENE AND THE WORLD"); var open by remember { mutableStateOf<String?>(null) }; val all = table?.traits ?: emptyList()
        if (all.isEmpty()) hint("None yet. Everybody may add some; they stand above every page.")
        for (x in all.sortedBy { it.scene }) { Item(x.text, if (x.scene) "SCENE" else "WORLD", if (x.scene) l.b else l.d, { m.tone("key"); open = if (open == x.id) null else x.id }, own = true)
            if (open == x.id) { val s = remember(x.id) { TextFieldState(x.text) }; Field(s, "TRAIT", Modifier.fillMaxWidth(), go = { if (s.text.isNotBlank()) { g.trait(s.text.toString(), x.scene, x.id); open = null } }, text = true)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(40.dp), Arrangement.spacedBy(6.dp)) { Pill("SAVE", l.a, Modifier.weight(1f).then(high)) { if (s.text.isBlank()) m.tone("denied") else { m.tone("ok"); g.trait(s.text.toString(), x.scene, x.id); open = null } }; Pill(if (x.scene) "TO WORLD" else "TO SCENE", l.d, Modifier.weight(1.2f).then(high)) { if (s.text.isBlank()) m.tone("denied") else { m.tone("key"); g.trait(s.text.toString(), !x.scene, x.id); open = null } }; sureSmall("DELETE", Modifier.weight(1f).then(high)) { g.trait("", x.scene, x.id); open = null } } } }
        val s = remember { TextFieldState() }; fun add(scene: Boolean) { if (s.text.isBlank()) m.tone("denied") else { m.tone("ok"); g.trait(s.text.toString(), scene); s.clearText() } }
        Field(s, "NEW TRAIT", Modifier.fillMaxWidth().padding(top = 4.dp), go = { add(true) }, text = true)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(40.dp), Arrangement.spacedBy(6.dp)) { Pill("ADD TO SCENE", l.b, Modifier.weight(1f).then(high)) { add(true) }; Pill("ADD TO WORLD", l.d, Modifier.weight(1f).then(high)) { add(false) } }
        if (g.leads && all.any { it.scene }) sure("NEW SCENE: CLEAR ITS TRAITS") { g.newScene() } }
    @Composable fun crew() { head("IN THIS GAME"); var open by remember { mutableStateOf<String?>(null) }; val gm = g.rank == Rank.GM
        for (p in table?.people ?: emptyList()) { val mine = p.id == g.id; val may = !mine && p.rank != Rank.GM && (gm || g.leads && p.rank == Rank.PLAYER)
            Item(p.name + if (mine) "  ·  " + t("YOU") else "", listOfNotNull(t(p.rank.title), if (!p.here) t("DISCONNECTED") else p.way?.let { t(it.title) }).joinToString("  ·  "), if (!p.here) l.c else if (p.rank == Rank.PLAYER) l.b else l.title, { if (may) { m.tone("key"); open = if (open == p.id) null else p.id } }, own = true, end = if (may) ({ Say(if (open == p.id) "▲" else "▼", 14.sp, l.b, Modifier.padding(horizontal = 8.dp)) }) else null)
            if (may && open == p.id) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).height(40.dp), Arrangement.spacedBy(6.dp)) { if (gm) Pill(if (p.rank == Rank.SECOND) "END CO-GM" else "MAKE CO-GM", l.d, Modifier.weight(1.4f).then(high)) { m.tone("ok"); g.second(p); open = null }; sureSmall("REMOVE", Modifier.weight(1f).then(high)) { g.remove(p); open = null } } } }
    @Composable fun asks() { for (a in table?.asks ?: emptyList()) { head("WANTS TO JOIN"); Row(verticalAlignment = Alignment.CenterVertically) { Say(a.name, 20.sp, l.text, Modifier.weight(1f)); Say(a.code, 28.sp, l.title) }; hint("Check that both devices show the same four digits.")
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(46.dp), Arrangement.spacedBy(6.dp)) { Pill("ACCEPT", l.a, Modifier.weight(1f).then(high)) { m.tone("ok"); g.answer(a, true) }; Pill("DECLINE", l.c, Modifier.weight(1f).then(high)) { m.tone("close"); g.answer(a, false) } } } }
    /** What somebody who wants to join needs now. */
    @Composable fun joining() { head("JOINING"); flip("NEW PLAYERS MAY JOIN", table?.open == true) { g.flipOpen() }
        if (g.role == Role.GM && table?.open == true) { if (g.address.isNotEmpty()) hint(t("Address in this Wi-Fi: %s", g.address)); if (Way.BLUETOOTH in g.ways) { line(t("VISIBLE BY BLUETOOTH"), "5 MIN", l.b) { d.beSeen() }; d.nearName()?.let { hint(t("Bluetooth name of this device: %s", it)) } } } }

    Column(Modifier.fillMaxSize().verticalScroll(scroll)) { if (g.note.isNotEmpty()) Say(t(g.note), 16.sp, Alert.YELLOW.color, Modifier.padding(bottom = 6.dp), lines = 3)
        when (g.role) {
        Role.NONE -> { Say(t("One kit starts a game and leads it. The others find it nearby and join."), 16.sp, l.text, lines = 5)
            key("START A GAME", l.a) { d.startGame(false) }; g.old?.let { o -> Pill(t("CONTINUE %s", o), l.b, Modifier.fillMaxWidth().padding(vertical = 5.dp).height(46.dp)) { m.tone("key"); d.startGame(true) } }; key("FIND A GAME", l.d) { d.findGame() }
            head("YOUR NAME"); named("YOUR NAME", g.me) { g.rename(it) }
            head("CONNECT BY"); ways() }
        Role.FINDING -> { Say(t("LOOKING FOR GAMES"), 18.sp, l.title); val (games, devices) = g.found.partition { it.game != null }
            for (f in games) Item(f.name, f.way.title, l.a, { m.tone("open"); g.join(f.id) }, own = true)
            if (Way.BLUETOOTH in g.ways) { head("BLUETOOTH DEVICES"); hint("Press the device of the game master. Its Bluetooth name stands on its GAME page."); for (f in devices) Item(f.name, f.way.title, l.b, { m.tone("open"); g.join(f.id) }, own = true) }
            if (Way.WIFI in g.ways) { head("BY ADDRESS"); val s = remember { TextFieldState() }; val go = { if (s.text.isBlank()) m.tone("denied") else { m.tone("open"); g.join(s.text.toString().trim()) } }; Row(Modifier.fillMaxWidth().height(42.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Field(s, "192.0.2.20", Modifier.weight(1f), go = go); Pill("JOIN", l.a, Modifier.width(84.dp).then(high), go) }
                hint("If a game in the same Wi-Fi is not found: its address stands on the page of the game master.") }
            key("BACK", l.c) { g.leave() } }
        Role.JOINING -> { Say(t(if (g.code.isEmpty()) "CONNECTING" else "WAITING FOR THE GAME MASTER"), 18.sp, l.title); if (g.code.isNotEmpty()) { Say(g.code, 54.sp, l.text, Modifier.fillMaxWidth().padding(vertical = 16.dp).wrapContentWidth(Alignment.CenterHorizontally)); hint("The game master sees the same four digits and lets you in.") }; key("CANCEL", l.c) { g.leave() } }
        else -> { Say(table?.name ?: "", 22.sp, l.title, lines = 2); hint(if (g.rank == Rank.GM) "YOU LEAD THIS GAME" else if (g.rank == Rank.SECOND) "YOU ARE CO-GM" else "YOU ARE A PLAYER")
            if (g.role == Role.LOST) { Say(t(if (g.trying) "CONNECTION LOST, TRYING TO COME BACK" else "CONNECTION LOST"), 18.sp, l.text, lines = 2); if (g.trying) key("STOP TRYING", l.c) { g.giveUp() } else { key("RECONNECT", l.a) { g.again() }; key("LEAVE THE GAME", l.c) { g.leave() } } }
            else { if (g.leads) { asks(); joining() }; traits(); crew()
                if (g.leads) { head("ERA FOR ALL"); key(m.era.title, l.d) { m.page = "SETUP"; m.part = Part.LOOK } }
                if (g.role == Role.GM) { head("NAME OF THE GAME"); named("NAME OF THE GAME", table?.name ?: "", 30) { g.title(it) }; head("CONNECT BY"); ways() }
                head("ON THIS DEVICE"); flip("ALERT SOUND", g.loud) { g.flipLoud() }; d.mayWake?.let { may -> flip("ALERTS WAKE THIS DEVICE", g.wakes) { g.flipWakes() }; if (g.wakes && !may()) { hint("Android must allow it once, or the screen stays dark."); key("ALLOW SCREEN WAKING", l.b) { d.allowWake() } } }; named("YOUR NAME", g.me) { g.rename(it) }
                if (g.role == Role.PLAYER) { if (!g.leads) hint("The game master sets the era. Your own comes back when you leave."); sure("LEAVE THE GAME") { g.leave() } } else sure("END THE GAME FOR ALL") { g.leave() } } }
    } } }
