package tricorder

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.foundation.text.input.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** The colours of the panels: warm in The Next Generation, bluer later, the station and the films have their own. */
class Look(val a: Color, val b: Color, val c: Color, val d: Color, val title: Color, val text: Color, val skin: Skin = Skin.LCARS, val back: Color = Color.Black) { fun on(o: Look) = Look(a, b, c, d, title, text, o.skin, o.back) }
val LOOKS = mapOf(
    Era.TNG to Look(Color(0xFFFF9C42), Color(0xFFCC99CC), Color(0xFFF2B58A), Color(0xFF9C9CFF), Color(0xFFFF9C42), Color(0xFFFFD9A8)),
    Era.DS9 to Look(Color(0xFFD9A441), Color(0xFF7FA69B), Color(0xFFC46A3C), Color(0xFF8FB8C9), Color(0xFFE8BD63), Color(0xFFE9DDBB)),
    Era.VOY to Look(Color(0xFF7E9DF0), Color(0xFFB9A3E3), Color(0xFFF1B65A), Color(0xFF6FC3D8), Color(0xFFAEC3FF), Color(0xFFDCE4FF)),
    Era.FILM to Look(Color(0xFF5C93C4), Color(0xFF9DBAD1), Color(0xFF39597F), Color(0xFFB7C8D6), Color(0xFF9CD0F5), Color(0xFFD5E6F2)),
    // Enterprise: blue, yellow and red keys on grey. Strange New Worlds: amber and cyan on black glass. The old series: jewels in all colours.
    Era.ENT to Look(Color(0xFF7EC3F2), Color(0xFFF3D36B), Color(0xFFF08A72), Color(0xFFBFD3E6), Color(0xFFD9ECFF), Color(0xFFE6EEF5), Skin.NX, Color(0xFF0A1030)),
    Era.SNW to Look(Color(0xFFF4A94A), Color(0xFF5CD3E4), Color(0xFFE2574A), Color(0xFFD9DEE1), Color(0xFFFFC777), Color(0xFFF3E9DA), Skin.SNW, Color(0xFF05080B)),
    Era.TOS to Look(Color(0xFFFFC43A), Color(0xFFFF7A3C), Color(0xFF5FCF74), Color(0xFF5AAEFF), Color(0xFFFFE08A), Color(0xFFEFE9DC), Skin.TOS, Color(0xFF0B1016))
)
private val ANTONIO = FontFamily(paddFonts())
/** Roboto Flex, narrow and as tall as Antonio: `tools/cyrillic_font.py`. */
private val CYRILLIC = FontFamily(Font(R.font.cyrillic, FontWeight.Normal), Font(R.font.cyrillic_bold, FontWeight.Bold))
/** For all other letters. */
private val NARROW = FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL))
/** Antonio has Latin letters only. */
private fun face(s: String) = if (latin(s)) ANTONIO else if (cyrillic(s)) CYRILLIC else NARROW

/** The state of the other app, PADDLauncher, on this device; [shares]: the settings that both follow. */
data class Twin(val here: Boolean, val joined: Boolean, val shares: Set<String>)
const val PROJECT = "https://github.com/RPGtMate/AwayTeamKit"
/** What the PADD keeps while it is out of sight. */
class Desk(val web: Web, val crew: Web, val creator: Creator, val notes: Notes, val folder: Folder, val pickFile: () -> Unit, val pickFolder: () -> Unit, val askHealth: () -> Unit, val askSensor: () -> Unit, val backUp: () -> Unit, val restore: () -> Unit, context: android.content.Context) {
    val prefs = context.getSharedPreferences("padd", 0); val pages = File(context.filesDir, "pages")
    /** null where nothing can be installed, as on a Mac. */
    var extensions: Extensions? = null; var pickExtension: () -> Unit = { }; var pickImport: () -> Unit = { }; var pasteImport: () -> Unit = { }; var importing by mutableStateOf(false); val imported = mutableStateListOf<Import>(); var importsLeft by mutableIntStateOf(0)
    var updater: Updater? = null; var legal by mutableStateOf(false); var page by mutableStateOf<String?>(null)
    var sounds by mutableStateOf(false); var pickSound: (String?) -> Unit = { }
    /** The translation workbench is on this device. */
    var workbench by mutableStateOf(false); /** What it wants to see. */ var ask by mutableStateOf<Spot?>(null)
    /** null where there is no such app, as on a Mac. */
    var twin by mutableStateOf<Twin?>(null); var join: (Boolean) -> Unit = { }; var part: () -> Unit = { }; var share: (String) -> Unit = { }; var leave: () -> Unit = { }
    /** The upper row of the launcher, when it has one of its own. */
    var roof by mutableStateOf<(@Composable (Look) -> Unit)?>(null)
    /** Opened from the launcher; going back leads there again. */
    var guest by mutableStateOf(false)
    var status by mutableStateOf(""); var wide by mutableStateOf(false); var light by mutableIntStateOf(prefs.getInt("light", LIGHTS - 1)); private set; var alert by mutableStateOf<Alert?>(null)
    private var web1 by mutableStateOf(false); private var crew1 by mutableStateOf(false); private val narrow = context.resources.configuration.smallestScreenWidthDp < 600
    /** On a phone a page gets the whole width. */
    var browsing: Boolean get() = web1; set(v) { if (v != web1 && narrow) wide = v; web1 = v }
    var creating: Boolean get() = crew1; set(v) { if (v != crew1 && narrow) wide = v; crew1 = v }
    var note by mutableStateOf<File?>(null); var game = Game(); var startGame: (Boolean) -> Unit = { }; var findGame: () -> Unit = { }; var nearName: () -> String? = { null }; var beSeen: () -> Unit = { }; var flipWay: (Way) -> Unit = { game.flip(it) }
    /** In a game the alert is that of all; otherwise only of this kit. */
    fun call(a: Alert?) { if (game.role == Role.GM || game.role == Role.PLAYER) game.alert(a) else alert = a }
    var reading by mutableStateOf<Pair<String, String>?>(null)
    var tree by mutableStateOf(prefs.getString("tree", null)?.let(Uri::parse)); val path = mutableStateListOf<Entry>()
    val marks = mutableStateListOf<Pair<String, String>>().apply { val s = prefs.getString("marks", null); if (s == null) addAll(listOf("STA CHARACTER CREATOR" to STA_ONLINE, "MEMORY ALPHA" to "https://memory-alpha.fandom.com", "CONTINUING MISSION" to "https://continuingmissionsta.com")) else s.lines().filter { '\t' in it }.forEach { add(it.substringBefore('\t') to it.substringAfter('\t')) } }
    /** The era of a game belongs to those who lead it. */
    fun choose(m: Model, e: Era) { if (game.role == Role.PLAYER && game.leads) game.era(e) else if (game.role == Role.PLAYER || game.role == Role.LOST) { m.tone("denied"); status = "THE GAME MASTER SETS THE ERA" } else m.choose(e) }
    fun dim(to: Int) { light = to; prefs.edit().putInt("light", to).apply() }
    /** The screen does not go dark by itself. */
    var awake by mutableStateOf(prefs.getBoolean("awake", true)); private set
    fun flipAwake() { awake = !awake; prefs.edit().putBoolean("awake", awake).apply(); status = if (awake) "THE SCREEN STAYS ON" else "THE SCREEN MAY SLEEP" }
    /** null where an app cannot switch the screen on, as on a Mac. */
    var mayWake: (() -> Boolean)? = null; var allowWake: () -> Unit = { }; /** To another app, without ending the game. */ var hide: () -> Unit = { }
    fun saveMarks() = prefs.edit().putString("marks", marks.joinToString("\n") { it.first.replace(Regex("\\s+"), " ") + "\t" + it.second }).apply()
    fun widen() { if (narrow) wide = true }
    fun useTree(u: Uri) { tree = u; path.clear(); prefs.edit().putString("tree", u.toString()).apply() }
}

val PAGES = listOf("HOME", "WEB", "READER", "NOTES", "CREW", "GAME", "DICE", "SCANS", "SETUP")
/** Joined with the launcher, HOME is its first page, and the one of the PADD comes after it. */
private const val LEAVE = "LAUNCHER"
private const val PART = "part:"
fun partsOf(m: Model, d: Desk) = Part.entries.filter { when (it) { Part.HEALTH -> m.health.possible; Part.EXTENSIONS -> d.extensions != null || d.game.known; Part.TWIN -> d.twin != null; Part.UPDATE -> d.updater?.possible == true; else -> true } }
/** The key at the left that is on. */
fun place(m: Model) = when { m.page == "EXTENSIONS" -> PART + Part.EXTENSIONS.name; m.page == "SETUP" && m.part != null -> PART + m.part!!.name; else -> m.page }
fun heading(m: Model) = t(m.part?.title ?: m.page)
fun title(d: Desk, p: String) = t(if (p.startsWith(PART)) Part.valueOf(p.drop(PART.length)).title else if (d.twin?.joined != true) p else when (p) { LEAVE -> "HOME"; "HOME" -> "PADD"; else -> p })

/** The sound of an alert, on the PADD and, when a game calls it, on the tricorder too. */
@Composable fun Siren(m: Model, d: Desk) { LaunchedEffect(m.era) { if (d.alert != null && d.alert !in alertsOf(m.era)) d.alert = null }
    val loud = !d.game.on || d.game.loud; DisposableEffect(d.alert, m.era, loud) { val sounds = loud && d.alert?.let(m::siren) ?: false; onDispose { if (sounds) m.silence() } } }

@Composable fun Padd(m: Model, d: Desk) {
    val joined = d.twin?.joined == true; val panel = PANELS[m.era]?.takeIf { joined }?.map { Color(it) } // the colours of the launcher: orange, lilac, blue, sand, red, light blue, yellow
    val plain = panel?.let { f -> Look(f[0], f[1], f[2], f[5], f[0], f[3]) } ?: LOOKS.getValue(m.era); val look = d.alert?.look?.on(plain) ?: plain
    Siren(m, d)
    LaunchedEffect(d.status) { if (d.status.isNotEmpty()) { delay(6000); d.status = "" } }
    val pages = (if (d.twin?.joined == true) listOf(LEAVE) + PAGES else PAGES).filter { it != "GAME" || d.game.possible }.let { if (m.page == "SETUP" || m.page == "EXTENSIONS") listOf("HOME") + partsOf(m, d).map { x -> PART + x.name } else it }
    fun go(p: String) { m.tone("open"); if (p == LEAVE) d.leave() else if (p.startsWith(PART)) open(m, Part.valueOf(p.drop(PART.length))) else { m.part = null; m.page = p } }
    // Coming back to a page that is still open.
    LaunchedEffect(m.page) { if (m.page == "WEB" && d.browsing || m.page == "CREW" && d.creating) d.widen() }
    BackHandler {
        when {
            m.page == "WEB" && d.browsing -> if (d.web.canBack) d.web.view.goBack() else { d.web.view.stopLoading(); d.browsing = false }
            m.page == "CREW" && d.creating -> if (d.crew.canBack) d.crew.view.goBack() else d.creating = false
            d.wide -> d.wide = false
            m.page == "NOTES" && d.note != null -> d.note = null
            m.page == "READER" && d.reading != null -> d.reading = null
            m.page == "READER" && d.path.isNotEmpty() -> d.path.removeAt(d.path.size - 1)
            d.guest -> { m.tone("off"); d.leave() }
            m.page == "EXTENSIONS" -> m.page = "SETUP"
            m.page == "SETUP" && m.part != null -> m.part = null
            m.page != "HOME" -> m.page = "HOME"
            d.twin?.joined == true -> { m.tone("off"); d.leave() }
            else -> { m.tone("off"); m.view = View.DEVICE }
        }
    }
    CompositionLocalProvider(LocalLook provides look) {
        Column(Modifier.fillMaxSize().background(if (look.skin == Skin.LCARS) Color.Black else mix(look.skin.hull, Color.Black, .45f)).pulse(d.alert, m.calm).then(if (d.roof == null) Modifier.safeDrawingPadding() else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))).imePadding()) {
            d.roof?.invoke(look); Column(Modifier.weight(1f).fillMaxWidth().padding(6.dp)) {
            val page: @Composable (Modifier) -> Unit = { mod -> Box(mod.clipToBounds0()) { Page(m, d, ::go) } }
            Above(m, d)
            if (d.wide) { page(Modifier.weight(1f).fillMaxWidth()); Row(Modifier.height(34.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { Pill("PANELS", look.a, Modifier.width(110.dp).fillMaxHeight()) { m.tone("key"); d.wide = false }; Awake(m, d, Modifier.fillMaxHeight()); Bar(look.b, Modifier.weight(1f)) } }
            else if (look.skin != Skin.LCARS) Console(m, d, look, pages, ::go, page)
            else {
                val rail = if (joined) 82.dp else 92.dp; val frame = panel.takeIf { d.alert == null }; val elbow = if (joined && androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp > 480) 72.dp else 58.dp; val tall = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp > 480
                Elbow(frame?.get(1) ?: look.a, rail, true, Modifier.fillMaxWidth().height(elbow)) { Awake(m, d, Modifier.align(Alignment.BottomStart).padding(start = rail + 10.dp).height(30.dp)); Say((if (m.page == "HOME") "PADD" else heading(m)) + "  " + number(m.page), 25.sp, look.title, Modifier.align(Alignment.BottomEnd).padding(end = 4.dp)) }
                Row(Modifier.weight(1f).padding(vertical = 5.dp)) {
                    Column(Modifier.width(rail).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        pages.forEachIndexed { i, p -> Box(Modifier.fillMaxWidth().weight(1f).background(if (place(m) == p) Color.White else frame?.let { f -> f[listOf(0, 2, 3, 1, 5, 6)[i % 6]] } ?: listOf(look.b, look.c, look.d, look.a)[i % 4]).button(title(d, p)) { go(p) }.padding(horizontal = 7.dp), if (tall) Alignment.BottomEnd else Alignment.CenterEnd) { val w = title(d, p); Say(w, (if (w.length > 11) 11 else if (tall) 15 else 13).sp, Color.Black, bold = true) } }
                        Box(Modifier.fillMaxWidth().weight(.7f).background(frame?.get(1) ?: look.c))
                    }
                    page(Modifier.weight(1f).fillMaxHeight().padding(start = 10.dp, top = 2.dp, end = 2.dp))
                }
                Elbow(frame?.get(0) ?: look.c, rail, false, Modifier.fillMaxWidth().height(elbow)) {
                    Row(Modifier.align(Alignment.TopEnd).padding(start = rail + 10.dp).widthIn(max = 420.dp).height(32.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Pill("WIDE", look.b, Modifier.weight(.7f).fillMaxHeight()) { m.tone("key"); d.wide = true }
                        alertKeys(m.era, d.alert).forEach { a -> val on = d.alert == a; Pill(if (on) "STAND DOWN" else a.name(m.era), if (on) Color.White else a.color, Modifier.weight(1f).fillMaxHeight()) { d.call(if (on) null else a) } }
                        Pill("TRICORDER", look.d, Modifier.weight(1f).fillMaxHeight()) { m.tone("off"); m.view = View.DEVICE }
                    }
                }
            }
            if (d.status.isNotEmpty()) Say(t(d.status), 14.sp, look.title, Modifier.padding(4.dp))
            }
        }
    }
}
private fun number(p: String) = "%02d-%04d".format(PAGES.indexOf(p) + 40, (p.hashCode() and 0xffff) % 9000 + 1000)
private fun Modifier.clipToBounds0() = clip(RoundedCornerShape(2.dp))
val LocalLook = staticCompositionLocalOf { LOOKS.getValue(Era.TNG) }

@Composable private fun Page(m: Model, d: Desk, go: (String) -> Unit) = when (m.page) {
    "WEB" -> WebPage(m, d); "READER" -> Reader(m, d); "NOTES" -> NotesPage(m, d); "CREW" -> Crew(m, d); "DICE" -> DicePage(m); "SCANS" -> Scans(m, d); "SETUP" -> Setup(m, d); "ALERTS" -> AlertPage(m, d); "EXTENSIONS" -> ExtensionPage(m, d); "GAME" -> GamePage(m, d); else -> Home(m, d, go)
}

// --- parts
private fun Modifier.button(name: String, press: () -> Unit) = semantics { contentDescription = name }.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = press)
@Composable fun Say(s: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, bold: Boolean = false, lines: Int = 1) =
    BasicText(s, modifier, TextStyle(color, size, if (bold) FontWeight.Bold else FontWeight.Normal, fontFamily = face(s), textDirection = androidx.compose.ui.text.style.TextDirection.Content), overflow = TextOverflow.Ellipsis, maxLines = lines)
/** A small lamp with its name: lit, the screen stays on. */
@Composable fun Awake(m: Model, d: Desk, modifier: Modifier = Modifier) { if (d.mayWake == null) return; val l = LocalLook.current; val on = d.awake; val w = t("KEEP AWAKE")
    Row(modifier.clip(RoundedCornerShape(if (l.skin == Skin.LCARS) 50 else 15)).background(if (on) l.title else Color.Black.copy(.45f)).border(1.5.dp, if (on) l.title else l.c, RoundedCornerShape(if (l.skin == Skin.LCARS) 50 else 15)).button(w) { m.tone("key"); d.flipAwake() }.semantics { this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = on }.padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(11.dp)) { if (on) drawCircle(Color.Black) else drawCircle(l.c, size.minDimension / 2 - 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) }; Say(w, 13.sp, if (on) Color.Black else l.c, bold = true) } }
@Composable fun Pill(s: String, color: Color, modifier: Modifier = Modifier, press: () -> Unit) { val w = t(s); val skin = LocalLook.current.skin; Box((if (skin == Skin.LCARS) modifier.clip(RoundedCornerShape(50)).background(color) else modifier.drawBehind { cap(color, skin) }).button(w, press).padding(horizontal = 9.dp), Alignment.Center) {
    Fit(w, Color.Black) } }
/** A name with its site, opened in the phone's own browser. */
@Composable fun Site(m: Model, name: String, site: String) { val l = LocalLook.current; val out = androidx.compose.ui.platform.LocalUriHandler.current
    Column(Modifier.fillMaxWidth().button("$name: $site") { m.tone("open"); runCatching { out.openUri(site) }.onFailure { m.tone("denied") } }.padding(vertical = 7.dp)) {
        Say(name, 16.sp, l.text, lines = 2); BasicText(site.removePrefix("https://").removePrefix("www."), style = TextStyle(l.title, 14.sp, fontFamily = face("a"), textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline), overflow = TextOverflow.Ellipsis, maxLines = 2) } }
/** Whose work is in the app or was of help, each with its own site; the same list stands in the README. */
val CREDITS = listOf("STA character creator: BC Holmes, Christoffer Lundberg" to CREATOR_SOURCE, "STA character creator, online" to STA_ONLINE, "BC Holmes" to "https://bcholmes.org",
    "TrekCore" to "https://trekcore.com/audio/", "Internet Archive" to "https://archive.org/details/SSE_Library_SCIFI", "Star Trek Dimension" to "https://www.stdimension.org/int/index.htm", "Memory Alpha" to "https://memory-alpha.fandom.com", "STA IMPORT: pdf.js, Mozilla, Apache 2.0" to "https://github.com/mozilla/pdf.js", "Antonio, SIL OFL" to "https://github.com/googlefonts/antonioFont", "Roboto Flex, SIL OFL" to "https://github.com/TypeNetwork/Roboto-Flex",
    "Star Trek Adventures: Modiphius" to "https://modiphius.net", "Star Trek" to "https://www.startrek.com", "AwayTeamKit: RPGtMate" to "https://github.com/RPGtMate/AwayTeamKit")
/** A longer word gets smaller letters. */
@Composable fun Fit(w: String, color: Color) = BasicText(w, style = TextStyle(color, 15.sp, FontWeight.Bold, fontFamily = face(w)), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(8.sp, 15.sp, .5.sp))
fun Modifier.key(name: String, press: () -> Unit) = button(name, press)
@Composable private fun Bar(color: Color, modifier: Modifier) = Box(modifier.fillMaxHeight().background(color))
/** The corner that joins the bar with the row of panels. */
@Composable private fun Elbow(color: Color, rail: Dp, top: Boolean, modifier: Modifier, content: @Composable BoxScope.() -> Unit) = Box(modifier.drawBehind {
    val w = rail.toPx(); val bar = 16.dp.toPx(); val out = 34.dp.toPx(); val inner = 18.dp.toPx(); val h = size.height; val p = Path()
    p.moveTo(0f, h); p.lineTo(0f, out); p.quadraticTo(0f, 0f, out, 0f); p.lineTo(size.width, 0f); p.lineTo(size.width, bar); p.lineTo(w + inner, bar); p.quadraticTo(w, bar, w, bar + inner); p.lineTo(w, h); p.close()
    if (top) drawPath(p, color) else drawContext.transform.let { it.scale(1f, -1f, Offset(0f, h / 2)); drawPath(p, color); it.scale(1f, -1f, Offset(0f, h / 2)) }
}, content = content)
@Composable private fun Line(label: String, value: String, modifier: Modifier = Modifier) { val l = LocalLook.current; Row(modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) { Say(t(label), 16.sp, l.a); Say(value, 16.sp, l.text) } }
/** One entry of a list: a coloured cap, the name and what can be done. */
@Composable fun Item(name: String, below: String, color: Color, press: () -> Unit, own: Boolean = false, end: (@Composable () -> Unit)? = null) { val l = LocalLook.current; val title = if (own) name else t(name); val sub = t(below)
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).heightIn(min = 46.dp).height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).fillMaxHeight().button(title, press), verticalAlignment = Alignment.CenterVertically) { Box(if (l.skin == Skin.LCARS) Modifier.width(14.dp).fillMaxHeight().clip(RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp)).background(color) else Modifier.width(18.dp).height(28.dp).drawBehind { cap(color, l.skin) }); Column(Modifier.padding(start = 9.dp)) { Say(title, 17.sp, l.text); if (sub.isNotEmpty()) Say(sub, 13.sp, l.b, lines = 2) } }
        end?.invoke()
    } }
/** A key that opens a list; the chosen one is marked. */
@Composable private fun Choice(m: Model, name: String, all: List<Pair<String, String>>, now: String, note: String, modifier: Modifier, opened: () -> Unit, pick: (String) -> Unit) { val l = LocalLook.current; var open by remember { mutableStateOf(false) }
    Box(modifier) { Pill(t(name) + ": " + t(all.firstOrNull { it.first == now }?.second ?: now) + " ▾", l.d, Modifier.fillMaxHeight()) { m.tone("key"); opened(); open = true }
        if (open) Popup(Alignment.TopStart, onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
            Column(Modifier.width(230.dp).background(Color.Black, RoundedCornerShape(12.dp)).border(1.5.dp, l.b, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (note.isNotEmpty()) Say(t(note), 15.sp, l.title, lines = 4)
                for ((code, title) in all) Pill(title, if (code == now) l.title else l.c, Modifier.fillMaxWidth().height(38.dp)) { open = false; pick(code) }
            } } } }
/** The first tap asks, the second one does it. */
@Composable fun Delete(m: Model, done: () -> Unit) { var sure by remember { mutableStateOf(false) }; LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }; Pill(if (sure) "SURE?" else "DELETE", if (sure) Color(0xFFE0342C) else LocalLook.current.c, Modifier.height(32.dp).padding(start = 6.dp)) { if (sure) { m.tone("close"); done() } else { m.tone("denied"); sure = true } } }
@Composable fun Field(state: TextFieldState, hint: String, modifier: Modifier, one: Boolean = true, go: (() -> Unit)? = null, text: Boolean = false) { val l = LocalLook.current
    BasicTextField(state, modifier.border(1.5.dp, l.b, RoundedCornerShape(if (one && l.skin == Skin.LCARS) 50 else 4)).padding(horizontal = 12.dp, vertical = 8.dp).semantics { contentDescription = t(hint) }, textStyle = TextStyle(l.text, 17.sp), cursorBrush = SolidColor(l.a), lineLimits = if (one) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
        keyboardOptions = KeyboardOptions(imeAction = if (text) ImeAction.Done else if (go != null) ImeAction.Go else ImeAction.Default, keyboardType = if (go != null && !text) KeyboardType.Uri else KeyboardType.Text), onKeyboardAction = go?.let { g -> KeyboardActionHandler { g() } },
        decorator = TextFieldDecorator { inner -> Box { if (state.text.isEmpty()) Say(t(hint), 16.sp, l.b.copy(.6f)); inner() } }) }

// --- pages
@Composable private fun Home(m: Model, d: Desk, go: (String) -> Unit) { val l = LocalLook.current
    var now by remember { mutableStateOf(Calendar.getInstance()) }; LaunchedEffect(Unit) { while (true) { now = Calendar.getInstance(); delay(1000) } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        val hour = now[Calendar.HOUR_OF_DAY]; val minute = now[Calendar.MINUTE]; val second = now[Calendar.SECOND]; val part = (hour * 3600 + minute * 60 + second) / 86400f
        // Enterprise used the calendar of Earth; the old series and the years before it had four figures.
        if (m.era == Era.ENT) { Say(t("DATE"), 15.sp, l.b); Say(java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(now.time), 34.sp, l.title) }
        else { Say(t("STARDATE"), 15.sp, l.b); Say("%.1f".format(java.util.Locale.ROOT, if (m.era.console) stardateOld(epochDay(now), part) else stardate(now[Calendar.YEAR], now[Calendar.DAY_OF_YEAR], now.getActualMaximum(Calendar.DAY_OF_YEAR), part)), 44.sp, l.title) }
        Line("SHIP TIME", "%02d:%02d:%02d".format(hour, minute, second)); Line("ERA", t(m.era.title)); Line("NOTES", "${d.notes.all().size}"); Line("CREW AND SHIPS", "${d.creator.people.size}"); Line("RECORDED SCANS", "${m.scans.size}")
        Spacer(Modifier.height(12.dp))
        for ((i, x) in listOf("NEW NOTE" to "NOTES", "CREW MANIFEST" to "CREW", "OPEN A DOCUMENT" to "READER", "SUBSPACE NETWORK" to "WEB", "ALERTS" to "ALERTS").withIndex()) Item(x.first, "", listOf(l.a, l.b, l.c, l.d)[i % 4], { if (x.second == "NOTES") d.note = d.notes.create(); go(x.second) })
    } }


@Composable private fun WebPage(m: Model, d: Desk) { val l = LocalLook.current; val w = d.web; val field = rememberTextFieldState(); var kept by remember { mutableIntStateOf(0) }
    LaunchedEffect(w.url) { field.setTextAndPlaceCursorAtEnd(if (w.url.startsWith("file")) t("SAVED PAGE") else w.url) }
    fun open(u: String) { m.tone("busy"); d.browsing = true; w.open(u) }
    Column { Row(Modifier.height(40.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { Field(field, "ADDRESS OR SEARCH", Modifier.weight(1f).fillMaxHeight(), go = { open(field.text.toString()) }); Pill("GO", l.a, Modifier.width(46.dp).fillMaxHeight()) { open(field.text.toString()) } }
        if (d.browsing) {
            Row(Modifier.padding(vertical = 5.dp).height(32.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Pill("BACK", l.d, Modifier.fillMaxHeight()) { m.tone("key"); if (w.canBack) w.view.goBack() else d.browsing = false }
                Pill("RELOAD", l.d, Modifier.fillMaxHeight()) { m.tone("key"); w.reload() }
                val at = d.marks.indexOfFirst { it.second == w.url }
                Pill(if (at < 0) "MARK" else "UNMARK", l.b, Modifier.fillMaxHeight()) { m.tone("ok"); if (at < 0) d.marks.add(w.title.ifBlank { w.url } to w.url) else d.marks.removeAt(at); d.saveMarks() }
                Pill("KEEP OFFLINE", l.c, Modifier.fillMaxHeight()) { w.keep(d.pages) { ok -> m.tone(if (ok) "ok" else "denied"); d.status = if (ok) "PAGE KEPT FOR OFFLINE" else "PAGE COULD NOT BE KEPT" } }
                Pill("LIST", l.a, Modifier.fillMaxHeight()) { m.tone("close"); d.browsing = false }
            }
            Box(Modifier.fillMaxWidth().height(3.dp)) { Box(Modifier.fillMaxWidth(w.progress / 100f).fillMaxHeight().background(if (w.progress < 100) l.a else Color.Transparent)) }
            if (w.problem.isNotEmpty()) Say(w.problem, 15.sp, RED, lines = 3)
            Hold(w, Modifier.weight(1f).fillMaxWidth())
        } else Column(Modifier.padding(top = 12.dp).verticalScroll(rememberScrollState())) { kept
            d.marks.toList().forEach { x -> key(x) { Item(x.first, x.second.removePrefix("https://"), l.a, { open(x.second) }, own = true) { Delete(m) { d.marks.remove(x); d.saveMarks() } } } }
            val saved = d.pages.listFiles().orEmpty().sortedBy { it.name }; if (saved.isNotEmpty()) Say(t("KEPT OFFLINE"), 16.sp, l.b, Modifier.padding(vertical = 8.dp))
            saved.forEach { f -> key(f) { Item(f.nameWithoutExtension, "${f.length() / 1024} KB", l.c, { m.tone("open"); d.browsing = true; w.openKept(f) }, own = true) { Delete(m) { f.delete(); kept++ } } } }
        } } }

@Composable private fun Reader(m: Model, d: Desk) { val l = LocalLook.current; val open = d.reading; var find by remember { mutableStateOf<String?>(null) }; val scope = rememberCoroutineScope()
    if (open != null) { LaunchedEffect(find) { val f = find ?: return@LaunchedEffect; val t = d.tree; val e = if (t != null) withContext(Dispatchers.IO) { d.folder.find(t, f)?.let { it.name to (d.folder.read(it.uri) ?: "") } } else null; find = null; if (e != null) { m.tone("open"); d.reading = e } else { m.tone("denied"); d.status = t("NOT FOUND: %s", f) } }
        Column { Row(Modifier.height(32.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Pill("LIST", l.a, Modifier.fillMaxHeight()) { m.tone("close"); d.reading = null }; Pill("COPY TO NOTES", l.b, Modifier.fillMaxHeight()) { m.tone("ok"); d.notes.rename(d.notes.create(open.second), open.first.substringBeforeLast('.')); d.status = "COPIED TO NOTES" }; Say(open.first, 16.sp, l.b, Modifier.weight(1f)) }
            Document(open.second, Modifier.weight(1f).padding(top = 8.dp)) { u -> if (u.startsWith("note:")) find = u.drop(5) else if (u.startsWith("http")) { m.tone("open"); d.browsing = true; d.web.open(u); m.page = "WEB" } else if (!u.startsWith("#")) find = Uri.decode(u).substringBefore('#').let { x -> x.dropLast(x.substringAfterLast('/').let { n -> if ('.' in n) n.length - n.lastIndexOf('.') else 0 }) } } } }
    else Column { Row(Modifier.height(36.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { Pill("OPEN FILE", l.a, Modifier.fillMaxHeight()) { m.tone("key"); d.pickFile() }; Pill("CHOOSE FOLDER", l.b, Modifier.fillMaxHeight()) { m.tone("key"); d.pickFolder() } }
        val tree = d.tree; val here = d.path.lastOrNull()?.uri ?: tree
        if (here == null) Say(t("Markdown and text files, one at a time or a whole folder, such as an Obsidian vault."), 17.sp, l.text, Modifier.padding(top = 14.dp), lines = 6)
        else { val list by produceState<List<Entry>?>(null, here) { value = null; value = withContext(Dispatchers.IO) { d.folder.list(here) } }
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { if (d.path.isNotEmpty()) Pill("UP", l.d, Modifier.height(30.dp).padding(end = 8.dp)) { m.tone("key"); d.path.removeAt(d.path.size - 1) }; Say(d.path.joinToString(" / ") { it.name }.ifEmpty { t("FOLDER") }, 16.sp, l.b) }
            val shown = list; if (shown == null) Say(t("READING"), 18.sp, l.a) else if (shown.isEmpty()) Say(t("NO MARKDOWN OR TEXT FILES HERE"), 16.sp, l.text, lines = 2)
            else LazyColumn(Modifier.weight(1f)) { items(shown, { it.uri.toString() }) { e -> Item(e.name.let { if (e.folder) it else it.substringBeforeLast('.') }, if (e.folder) "FOLDER" else "", if (e.folder) l.b else l.a, { m.tone("key"); if (e.folder) d.path.add(e) else scope.launch { val t = withContext(Dispatchers.IO) { d.folder.read(e.uri) }; if (t != null) d.reading = e.name to t else { m.tone("denied"); d.status = "CANNOT BE READ" } } }, own = true) } } } } }

@Composable fun Document(source: String, modifier: Modifier = Modifier, link: (String) -> Unit) { val l = LocalLook.current; val blocks = remember(source) { markdown(source) }; val now by rememberUpdatedState(link)
    fun rich(s: String, color: Color = l.text) = buildAnnotatedString { for (x in spans(s)) { val st = SpanStyle(if (x.link != null) l.d else if (x.bold) l.title else if (x.code) l.c else color, fontWeight = if (x.bold) FontWeight.Bold else null, fontStyle = if (x.italic) FontStyle.Italic else null, fontFamily = if (x.code) FontFamily.Monospace else null)
        if (x.link != null) withLink(LinkAnnotation.Clickable(x.link, TextLinkStyles(st)) { now(x.link) }) { append(x.text) } else withStyle(st) { append(x.text) } } }
    val body = TextStyle(l.text, 17.sp, lineHeight = 24.sp)
    SelectionContainer(modifier) { LazyColumn(Modifier.fillMaxSize()) { items(blocks) { b -> when (b) {
        is Block.Head -> Row(Modifier.padding(top = 12.dp, bottom = 6.dp).height(IntrinsicSize.Min)) { if (b.level <= 2) Box(Modifier.width(10.dp).fillMaxHeight().background(listOf(l.a, l.b)[b.level - 1])); val t = spans(b.text).joinToString("") { it.text }; Say(t, listOf(29, 24, 21, 19, 18, 18)[b.level - 1].sp, l.title, Modifier.padding(start = if (b.level <= 2) 9.dp else 0.dp), lines = 5) }
        is Block.Para -> BasicText(rich(b.text), Modifier.padding(bottom = 10.dp), body)
        is Block.Item -> Row(Modifier.padding(start = (b.depth * 16).dp, bottom = 5.dp)) { BasicText(if (b.done == null) b.mark else if (b.done) "■" else "□", Modifier.widthIn(min = 20.dp).padding(end = 6.dp), body.copy(l.a)); BasicText(rich(b.text), style = body) }
        is Block.Quote -> Row(Modifier.padding(bottom = 10.dp).height(IntrinsicSize.Min)) { Box(Modifier.width(4.dp).fillMaxHeight().background(l.c)); BasicText(rich(b.text, l.b), Modifier.padding(start = 10.dp), body) }
        is Block.Code -> BasicText(b.text, Modifier.fillMaxWidth().padding(bottom = 10.dp).background(Color(0xFF16161C)).horizontalScroll(rememberScrollState()).padding(10.dp), body.copy(l.c, 14.sp, fontFamily = FontFamily.Monospace, lineHeight = 19.sp))
        is Block.Table -> Column(Modifier.padding(bottom = 12.dp).horizontalScroll(rememberScrollState())) { b.rows.forEachIndexed { i, r -> Row(Modifier.height(IntrinsicSize.Min)) { for (k in b.rows[0].indices) BasicText(rich(r.getOrElse(k) { "" }, if (i == 0) Color.Black else l.text), Modifier.width(128.dp).fillMaxHeight().background(if (i == 0) l.b else if (i % 2 == 0) Color(0xFF14141A) else Color.Black).padding(6.dp), body.copy(fontSize = 15.sp, lineHeight = 20.sp)) } } }
        Block.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(3.dp).background(l.b))
    } } } } }

@Composable private fun NotesPage(m: Model, d: Desk) { val l = LocalLook.current; val context = androidx.compose.ui.platform.LocalContext.current; var n by remember { mutableIntStateOf(0) }; val f = d.note
    if (f == null) Column { Pill("NEW NOTE", l.a, Modifier.height(36.dp)) { m.tone("ok"); d.note = d.notes.create() }
        val all = remember(n) { d.notes.all() }; LazyColumn(Modifier.padding(top = 10.dp)) { items(all, { it.name }) { x -> Item(x.nameWithoutExtension, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(x.lastModified())), l.b, { m.tone("open"); d.note = x }, own = true) { Delete(m) { x.delete(); n++ } } } } }
    else key(f) { val text = remember { TextFieldState(f.readText()) }; val name = remember { TextFieldState(f.nameWithoutExtension) }; var edit by remember { mutableStateOf(text.text.isEmpty()) }
        // Written half a second after the last letter, and when the note is left.
        LaunchedEffect(text) { snapshotFlow { text.text.toString() }.collect { t -> delay(500); if (f.exists() && t != f.readText()) Model.replace(f, t) } }
        DisposableEffect(Unit) { onDispose { if (f.exists()) { if (text.text.toString() != f.readText()) Model.replace(f, text.text.toString()); val to = d.notes.rename(f, name.text.toString()); if (d.note == f) d.note = to } } }
        fun leave() { if (text.text.toString() != f.readText()) Model.replace(f, text.text.toString()); d.notes.rename(f, name.text.toString()); m.tone("close"); d.note = null }
        BackHandler { leave() }
        Column { Row(Modifier.height(40.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { Pill("LIST", l.a, Modifier.fillMaxHeight()) { leave() }; Field(name, "TITLE", Modifier.weight(1f).fillMaxHeight()) }
            Row(Modifier.padding(vertical = 6.dp).height(32.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { Pill(if (edit) "VIEW" else "EDIT", l.d, Modifier.fillMaxHeight()) { m.tone("key"); edit = !edit }
                Pill("SHARE", l.b, Modifier.fillMaxHeight()) { m.tone("key"); context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name.text.toString()).putExtra(Intent.EXTRA_TEXT, text.text.toString()), null)) } }
            if (edit) Field(text, "LOG ENTRY", Modifier.weight(1f).fillMaxWidth(), one = false) else Document(text.text.toString(), Modifier.weight(1f)) { u -> if (u.startsWith("http")) { d.browsing = true; d.web.open(u); m.page = "WEB" } else if (u.startsWith("note:")) { val to = d.notes.all().find { it.nameWithoutExtension.equals(u.drop(5), true) }; if (to != null) d.note = to else m.tone("denied") } } } } }

@Composable private fun Crew(m: Model, d: Desk) { val l = LocalLook.current; val c = d.creator; var work by remember { mutableStateOf<String?>(null) }; var online by remember { mutableStateOf(d.prefs.getBoolean("online", !c.hasOffline)) }; var lost by remember { mutableStateOf(false) }
    LaunchedEffect(work) { val at = work ?: return@LaunchedEffect; val ok = online || withContext(Dispatchers.IO) { c.unpack() }; work = null; if (ok) { d.creating = true; d.crew.open((if (online) STA_ONLINE else STA_OFFLINE) + at) } else { m.tone("denied"); d.status = "THE CREATOR COULD NOT BE UNPACKED" } }
    // The workbench asks for a page: always the offline creator, and never over a character that is being made.
    LaunchedEffect(d.ask) { val s = d.ask ?: return@LaunchedEffect; d.ask = null
        fun open() { if (s.lang.isNotEmpty() && s.lang != c.language) c.speak(s.lang); c.seek(s); online = false; work = s.at }
        if (d.creating) c.unfinished(d.crew.view) { busy -> if (busy) { m.tone("denied"); d.status = "NOT OPENED: A CHARACTER IS BEING MADE. PRESS ROSTER FIRST." } else open() } else open() }
    Column { Row(Modifier.height(34.dp).then(if (d.creating) Modifier.horizontalScroll(rememberScrollState()) else Modifier), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (d.creating) { Pill("ROSTER", l.a, Modifier.fillMaxHeight()) { m.tone("close"); d.creating = false }; Pill("BACK", l.d, Modifier.fillMaxHeight()) { m.tone("key"); d.crew.view.goBack() }
            if (d.crew.problem.isNotEmpty()) Pill("RELOAD", l.c, Modifier.fillMaxHeight()) { m.tone("key"); d.crew.reload() }
            val sheet = remember(d.crew.url, c.people.size) { c.shown(d.crew.url) }; if (sheet != null) Pill("KEEP", l.c, Modifier.fillMaxHeight()) { c.keep(sheet); m.tone("ok"); d.status = t("KEPT: %s", sheet.name.ifBlank { t("UNNAMED") }) } } else Pill("CREATE", l.a, Modifier.fillMaxHeight()) { m.tone("busy"); work = "/" }
        if (!d.creating && d.extensions?.on("sta-import") == true) Pill("IMPORT", if (d.importing) l.title else l.d, Modifier.fillMaxHeight()) { m.tone(if (d.importing) "close" else "open"); d.importing = !d.importing }
        if (d.workbench) Pill("文A", if (c.translating) l.title else l.c, Modifier.width(48.dp).fillMaxHeight().semantics { contentDescription = t("TRANSLATOR MODE") }) { m.tone(if (c.translating) "close" else "open"); c.translate(!c.translating); d.status = if (c.translating) "TRANSLATOR MODE: PRESS THE GREEN SIGN AT A TEXT" else "TRANSLATOR MODE IS OFF" }
        if (c.hasOffline) Pill(if (online) "SITE" else "OFFLINE", l.b, Modifier.fillMaxHeight()) { m.tone("key"); online = !online; d.prefs.edit().putBoolean("online", online).apply(); if (d.creating) work = "/" }
        Choice(m, "LANGUAGE", TONGUES, c.language, if (lost) "The character that you are making is not finished and will be lost." else "", Modifier.fillMaxHeight().then(if (d.creating) Modifier else Modifier.weight(1f, false)), { lost = false; if (d.creating) c.unfinished(d.crew.view) { lost = it } }) { m.tone("ok"); if (it != c.language) { c.speak(it); if (d.creating) d.crew.reload() } } }
        val old = androidx.compose.ui.platform.LocalContext.current.let { remember(d.creating) { webTooOld(it) } }; if (old) Say(t("The character creator needs Android System WebView %s or newer. Update it in the app store.", WEB_NEEDED), 15.sp, l.b, Modifier.padding(top = 8.dp), lines = 5)
        if (work != null) Say(t(if (online) "CONNECTING" else "PREPARING THE CREATOR"), 18.sp, l.title, Modifier.padding(top = 12.dp))
        if (d.creating) { if (d.crew.problem.isNotEmpty()) Say(d.crew.problem, 15.sp, RED, lines = 3); Hold(d.crew, Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) }
        else { if (d.importing && d.extensions?.on("sta-import") == true) ImportPanel(m, d)
            if (c.people.isEmpty()) Say(t("Characters and ships that you make or look at in the creator are listed here."), 17.sp, l.text, Modifier.padding(top = 14.dp), lines = 5)
            LazyColumn(Modifier.weight(1f).padding(top = 10.dp)) { items(c.people) { p -> key(p) { Item(p.name.ifBlank { t("UNNAMED") }, if (p.ship) "STARSHIP" else "CHARACTER", if (p.ship) l.d else l.c, { m.tone("busy"); work = "/view?s=" + Uri.encode(p.code) }, own = true) { Delete(m) { c.delete(p) } } } } }
            Site(m, CREDITS[0].first, CREDITS[0].second)
        } } }

@Composable private fun DicePage(m: Model) { val l = LocalLook.current; val v = remember { mutableStateMapOf("ATTRIBUTE" to 9, "DISCIPLINE" to 3, "DIFFICULTY" to 1, "DICE" to 2, "CHALLENGE DICE" to 4) }; var focus by remember { mutableStateOf(false) }; var task by remember { mutableStateOf<Task?>(null) }; var dmg by remember { mutableStateOf<Challenge?>(null) }
    @Composable fun Count(k: String, r: IntRange) = Row(Modifier.padding(vertical = 3.dp).height(36.dp), verticalAlignment = Alignment.CenterVertically) { Say(t(k), 17.sp, l.a, Modifier.weight(1f)); Pill("−", l.b, Modifier.width(44.dp).fillMaxHeight()) { m.tone("key"); v[k] = (v[k]!! - 1).coerceIn(r) }; Box(Modifier.width(46.dp), Alignment.Center) { Say("${v[k]}", 22.sp, l.text) }; Pill("+", l.b, Modifier.width(44.dp).fillMaxHeight()) { m.tone("key"); v[k] = (v[k]!! + 1).coerceIn(r) } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Say(t("TASK"), 20.sp, l.title); Count("ATTRIBUTE", 1..15); Count("DISCIPLINE", 0..8); Count("DIFFICULTY", 0..5); Count("DICE", 1..5)
        Row(Modifier.padding(top = 6.dp).height(40.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill(if (focus) "FOCUS ON" else "FOCUS OFF", if (focus) l.title else l.c, Modifier.fillMaxHeight()) { m.tone("key"); focus = !focus }; Pill("ROLL", l.a, Modifier.weight(1f).fillMaxHeight()) { val t = rollTask(v["DICE"]!!, v["ATTRIBUTE"]!!, v["DISCIPLINE"]!!, focus, v["DIFFICULTY"]!!); task = t; m.tone(if (t.passed) "ok" else "denied") } }
        task?.let { x -> Say(x.dice.joinToString("  "), 34.sp, l.text, Modifier.padding(top = 8.dp)); Say(t(if (x.passed) "SUCCESS" else "FAILURE"), 24.sp, if (x.passed) GREEN else RED); Line("SUCCESSES", "${x.successes} / ${x.difficulty}"); Line("MOMENTUM", "${x.momentum}"); Line("COMPLICATIONS", "${x.complications}") }
        Say(t("CHALLENGE DICE, 1ST EDITION"), 20.sp, l.title, Modifier.padding(top = 16.dp)); Count("CHALLENGE DICE", 1..12); Pill("ROLL DAMAGE", l.a, Modifier.fillMaxWidth().height(40.dp)) { dmg = rollChallenge(v["CHALLENGE DICE"]!!); m.tone("ok") }
        dmg?.let { c -> Say(c.faces.joinToString("  ") { when (it) { 1 -> "1"; 2 -> "2"; 5, 6 -> "1★"; else -> "·" } }, 28.sp, l.text, Modifier.padding(top = 8.dp), lines = 2); Line("DAMAGE", "${c.total}"); Line("EFFECTS", "${c.effects}") }
    } }

@Composable private fun Scans(m: Model, d: Desk) { val l = LocalLook.current; if (m.scans.isEmpty()) Say(t("Scan with the tricorder, then press RECORD."), 17.sp, l.text, lines = 3)
    else LazyColumn { items(m.scans.toList(), { it.time }) { s -> val at = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(s.time)); Column(Modifier.padding(bottom = 12.dp)) {
        Item(t(s.title) + if (s.live) "" else "  ·  " + t("SIMULATION"), at, if (s.live) l.d else l.c, { }, own = true) { Pill("NOTE", l.b, Modifier.height(32.dp)) { m.tone("ok"); d.notes.rename(d.notes.create("# ${t(s.title)}\n\n$at" + (if (s.live) "" else ", **${t("SIMULATION")}**") + "\n\n" + s.lines.joinToString("\n") { "- $it" } + "\n"), t(s.title) + " " + at.replace(Regex("[^0-9]+"), "-").trim('-')); d.status = "COPIED TO NOTES" }; Delete(m) { m.forget(s) } }
        s.lines.forEach { Say(it, 15.sp, l.text, Modifier.padding(start = 23.dp)) } } } } }

@Composable private fun Setup(m: Model, d: Desk) { val l = LocalLook.current; val context = androidx.compose.ui.platform.LocalContext.current
    @Composable fun Switch(name: String, on: Boolean, yes: String = "ON", no: String = "OFF", flip: () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(38.dp), verticalAlignment = Alignment.CenterVertically) { Say(t(name), 17.sp, l.a, Modifier.weight(1f)); Pill(if (on) yes else no, if (on) l.title else l.c, Modifier.width(96.dp).fillMaxHeight()) { flip(); m.tone("key") } }
    Pulled(d.updater?.takeIf { it.possible && it.pull }, { m.tone("key") }) { key(m.part) { Column(Modifier.verticalScroll(rememberScrollState())) { when (m.part) {
        null, Part.EXTENSIONS -> partsOf(m, d).forEachIndexed { i, x -> Item(x.title, x.about, listOf(l.a, l.b, l.c, l.d)[i % 4], { m.tone("open"); open(m, x) }) }
        Part.LOOK -> {
            Say(t("MAIN LANGUAGE"), 18.sp, l.title); Choice(m, "LANGUAGE", Words.ALL, Words.choice, "", Modifier.padding(vertical = 5.dp).height(38.dp), { }) { m.tone("ok"); if (it != Words.choice) { Words.choose(context, it); d.creator.follow() } }
            Say(t("The character creator uses it too, unless another one is chosen under CREW."), 14.sp, l.b, Modifier.padding(bottom = 10.dp), lines = 4)
            Say(t("ERA: COLOURS AND SOUNDS"), 18.sp, l.title); for (e in Era.BY_YEAR) Item(e.title, if (m.era == e) "ACTIVE" else "", LOOKS.getValue(e).a, { d.choose(m, e) })
        }
        Part.DEVICE -> {
            Say(t("KIND"), 18.sp, l.title); Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (k in Kind.entries) Pill(k.name, if (m.kind == k) l.title else l.c, Modifier.weight(1f).fillMaxHeight()) { m.tone("ok"); m.kind(k) } }
            Say(t("MODEL"), 18.sp, l.title, Modifier.padding(top = 8.dp)); for (k in Mark.BY_YEAR) Item(k.full, (if (m.mark == k) t("ACTIVE") + "  ·  " else "") + t(k.seen), if (m.mark == k) l.title else l.c, { m.tone("ok"); m.take(k) }, own = true)
            if (m.canBuzz) Switch("VIBRATION", m.haptic) { m.flipHaptic() }; Switch("SCAN KEY", m.tapToScan, "TAP", "HOLD") { m.flipTap() }; Switch("LESS MOVEMENT", m.calm) { m.flipCalm() }
        }
        Part.SOUND -> {
            Switch("SOUND", !m.muted) { m.flipMute() }; if (m.sound.hasOriginal) Switch("SOUND SET", m.original, "LOADED", "SYNTH") { m.flipOriginal() }
            Pill("LOAD SOUNDS", l.d, Modifier.fillMaxWidth().padding(vertical = 5.dp).height(38.dp)) { m.tone("key"); d.sounds = true }
            Pill("ALERTS", l.d, Modifier.fillMaxWidth().padding(top = 8.dp).height(38.dp)) { m.tone("open"); m.page = "ALERTS" }
        }
        Part.HEALTH -> {
            val h = m.health; LaunchedEffect(Unit) { h.refresh() }
            Say(t("OWNER'S HEALTH DATA"), 18.sp, l.title)
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(38.dp), verticalAlignment = Alignment.CenterVertically) { Say(t("WATCH, RING, SCALE"), 17.sp, l.a, Modifier.weight(1f)); Pill(if (h.allowed > 0) t("%s OF %s", h.allowed, Health.WANTED.size) else "CONNECT", if (h.allowed > 0) l.title else l.c, Modifier.width(96.dp).fillMaxHeight()) { m.tone("key"); d.askHealth() } }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(38.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Say(t("LIVE HEART RATE"), 17.sp, l.a); val s = t(h.link).ifEmpty { h.sensor ?: "" }; if (s.isNotEmpty()) Say(s, 13.sp, l.b) }; Pill(if (h.sensor != null) "FORGET" else "SEARCH", l.c, Modifier.width(96.dp).fillMaxHeight()) { m.tone("key"); if (h.sensor != null) h.forget() else d.askSensor() } }
            if (h.allowed > 0 || h.sensor != null) Switch("PATIENT", m.own, "OWNER", "INVENTED") { m.examine(!m.own) }
            Say(t("Reads heart rate, blood pressure, oxygen, breathing, temperature, sleep and steps that other apps keep in Health Connect, and a Bluetooth heart rate strap or watch. Only read, only on this phone. Not a medical device."), 14.sp, l.b, Modifier.padding(top = 4.dp), lines = 9)
        }
        Part.TWIN -> d.twin?.let { w -> // one place: how to get the other app, or, once it is here, how the two work together
            if (!w.here) { Say(t("To have a Home screen in the look of a PADD, install PADDLauncher:"), 14.sp, l.b, lines = 4); Site(m, "PADDLauncher", PROJECT) }
            else if (!w.joined) { Say(t("Both apps can work as one: the same settings, and no visible change from one to the other. Whose settings shall both have?"), 14.sp, l.b, lines = 6)
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill("THESE", l.c, Modifier.weight(1f).fillMaxHeight()) { m.tone("key"); d.join(false) }; Pill("THOSE OF THE LAUNCHER", l.d, Modifier.weight(1.6f).fillMaxHeight()) { m.tone("key"); d.join(true) } } }
            else { Switch("ONE WITH THE LAUNCHER", true) { d.part() }; for ((k, n) in listOf("era" to "THE SAME ERA", "sound" to "THE SAME SOUND SWITCH", "language" to "THE SAME LANGUAGE", "light" to "THE SAME BRIGHTNESS")) Switch(n, k in w.shares) { d.share(k) } } }
        Part.COPY -> {
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill("BACK UP", l.c, Modifier.weight(1f).fillMaxHeight()) { m.tone("key"); d.backUp() }; Pill("RESTORE", l.d, Modifier.weight(1f).fillMaxHeight()) { m.tone("key"); d.restore() } }
            Say(t("Notes, recorded scans, kept pages, bookmarks and characters in one file. Restoring only adds what is missing here; nothing is deleted or replaced."), 14.sp, l.b, lines = 6)
        }
        Part.UPDATE -> d.updater?.takeIf { it.possible }?.let { u -> Switch("CHECK AUTOMATICALLY", u.on) { u.flip() }
            Pill("CHECK NOW", l.d, Modifier.fillMaxWidth().padding(vertical = 5.dp).height(38.dp)) { m.tone("key"); u.check(true) }
            Say(t("Asks GitHub whether there is a newer version when you open the app. Nothing is loaded before you agree."), 14.sp, l.b, lines = 5) }
        Part.ABOUT -> {
            Say("AwayTeamKit", 24.sp, l.text); Say(t("CREATED BY %s", "RPGtMate"), 18.sp, l.text); Say(t("An unofficial tricorder and PADD, made by a fan for fans and for the game table."), 15.sp, l.text, Modifier.padding(bottom = 6.dp), lines = 4)
            Say(t("LIVE readings come from the sensors of this phone. SIM and SIMULATION are invented for play: never a measurement and never medical advice."), 15.sp, l.text, lines = 8)
            Say(t("STA character creator by BC Holmes and Christoffer Lundberg, ISC licence. Fonts Antonio and Roboto Flex, SIL Open Font License. Not connected with the owners of Star Trek."), 14.sp, l.b, Modifier.padding(top = 8.dp), lines = 8)
            for ((name, site) in CREDITS) Site(m, name, site)
            Say("STAR TREK and related marks are trademarks of CBS Studios Inc.", 14.sp, l.b, lines = 2)
            Pill("LICENCES", l.d, Modifier.fillMaxWidth().padding(top = 8.dp).height(38.dp)) { m.tone("key"); d.page = null; d.legal = true }
            Say(t("VERSION %s", BuildConfig.VERSION_NAME) + "  ·  © 2026 RPGtMate", 14.sp, l.b, Modifier.clickable(null, null) { if (d.game.press()) { m.tone("ok"); d.status = if (d.game.shown) "GAME PAGE ON" else "GAME PAGE OFF" } }.padding(vertical = 8.dp))
        }
    } } } } }
/** The extensions have a page of their own. */
private fun open(m: Model, p: Part) { if (p == Part.EXTENSIONS) m.page = "EXTENSIONS" else { m.page = "SETUP"; m.part = p } }
