package tricorder

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun size(n: Long) = if (n >= 1 shl 20) "%.1f MB".format(java.util.Locale.ROOT, n / 1048576f) else "${(n + 1023) / 1024} KB"

/** What can be added to the app: from the store of the project, from a file, and what is in the app but not for everybody. */
@Composable fun ExtensionPage(m: Model, d: Desk) { val l = LocalLook.current; val x = d.extensions
    LaunchedEffect(Unit) { x?.ask() }
    @Composable fun Card(title: String, below: String, text: String, keys: @Composable RowScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).border(1.5.dp, l.b, RoundedCornerShape(if (l.skin == Skin.LCARS) 14.dp else 4.dp)).padding(12.dp)) {
        Say(title, 19.sp, l.a, lines = 2); Say(below, 14.sp, l.title, lines = 2); Say(text, 15.sp, l.text, Modifier.padding(vertical = 5.dp), lines = 9); Row(Modifier.height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), content = keys) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.height(34.dp), verticalAlignment = Alignment.CenterVertically) { Say(t("EXTENSIONS"), 20.sp, l.title, Modifier.weight(1f)); Pill("SETUP", l.b, Modifier.fillMaxHeight()) { m.tone("close"); m.page = "SETUP" } }
        if (x != null) { val all = (x.here.map { it.id } + x.offered.map { it.id }).distinct()
            for (id in all) { val own = x.here.firstOrNull { it.id == id }; val new = x.offered.firstOrNull { it.id == id }; val up = x.update(id); val e = own ?: new!!; val busy = x.busy == id
                key(id) { Card(e.title, if (own == null) t("NOT INSTALLED") + "  ·  " + e.version + (if (e.size > 0) "  ·  " + size(e.size) else "") else t("VERSION %s", own.version) + (if (up != null) "  ·  " + t("VERSION %s IS READY", up.version) else ""), (new ?: e).text) {
                    if (own == null || up != null) Pill(if (busy) "LOADING" else if (own == null) "INSTALL" else "UPDATE", l.title, Modifier.fillMaxHeight()) { m.tone("key"); if (x.busy.isEmpty()) x.get(new!!) }
                    if (own != null) { Pill(if (x.on(id)) "ON" else "OFF", if (x.on(id)) l.title else l.c, Modifier.width(70.dp).fillMaxHeight()) { m.tone("key"); x.flip(id) }; Box(Modifier.fillMaxHeight(), Alignment.Center) { Delete(m) { x.remove(id) } } } } } }
            if (x.busy == "list") Say(t("LOOKING FOR EXTENSIONS"), 16.sp, l.b, Modifier.padding(vertical = 6.dp)) else if (x.failed) Say(t("The list could not be loaded. What is installed works without a connection."), 15.sp, l.b, Modifier.padding(vertical = 6.dp), lines = 4)
            else if (x.asked && all.isEmpty()) Say(t("There are no extensions yet."), 15.sp, l.b, Modifier.padding(vertical = 6.dp), lines = 3) }
        if (d.game.known) Card(t("GAME"), t("PART OF THE APP") + "  ·  " + t("STILL BEING TESTED"), t("Several kits in one game: alerts for all, traits of the scene, the era of the game master.")) { Pill(if (d.game.shown) "ON" else "OFF", if (d.game.shown) l.title else l.c, Modifier.width(70.dp).fillMaxHeight()) { m.tone("key"); d.game.flipShown() } }
        if (x != null) { Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { if (x.possible) Pill("LOOK AGAIN", l.c, Modifier.weight(1f).fillMaxHeight()) { m.tone("key"); x.ask() }; Pill(if (x.busy == "file") "LOADING" else "INSTALL FROM A FILE", l.d, Modifier.weight(1.4f).fillMaxHeight()) { m.tone("key"); d.pickExtension() } }
            Say(t("Only extensions signed by this project are installed. Removing one keeps your characters and notes."), 14.sp, l.b, lines = 5) }
    } }

/** Under CREW: where characters come from, and what became of each. */
@Composable fun ImportPanel(m: Model, d: Desk) { val l = LocalLook.current; val c = d.creator
    fun keep(x: Import, p: Person, also: Boolean = false) { x.state = if (c.people.any { it.code == p.code }) "ALREADY HERE" else { c.keep(p); "ADDED" }; if (!also) m.tone("ok") }
    val old = androidx.compose.ui.platform.LocalContext.current.let { remember { webTooOld(it) } }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(max = 330.dp).border(1.5.dp, l.b, RoundedCornerShape(if (l.skin == Skin.LCARS) 14.dp else 4.dp)).padding(10.dp).verticalScroll(rememberScrollState())) {
        Say(t("Links of the STA creator, files for Foundry VTT and filled PDF sheets. Everything is read on this device."), 15.sp, l.text, lines = 5)
        if (old) Say(t("Importing needs Android System WebView %s or newer. Update it in the app store.", WEB_NEEDED), 15.sp, RED, Modifier.padding(top = 5.dp), lines = 5)
        else Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill("FILES", l.a, Modifier.weight(1f).fillMaxHeight()) { m.tone("key"); d.pickImport() }; Pill("PASTE A LINK", l.d, Modifier.weight(1.3f).fillMaxHeight()) { m.tone("key"); d.pasteImport() } }
        if (d.importsLeft > 0) Say(t("READING") + "  ·  ${d.importsLeft}", 16.sp, l.title)
        for (x in d.imported) Column(Modifier.padding(vertical = 3.dp)) { val p = x.person
            Say(if (p == null) x.file else p.name.ifBlank { t("UNNAMED") }, 17.sp, l.a)
            if (p == null) Say(t(x.error), 14.sp, RED, lines = 3)
            else if (x.made != null && x.state.isEmpty()) { Say(t("It was changed in Foundry after it was made. Which one?"), 14.sp, l.text, lines = 3); Row(Modifier.padding(top = 4.dp).height(34.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill("AS IT IS NOW", l.title, Modifier.fillMaxHeight()) { keep(x, p) }; Pill("AS IT WAS MADE", l.c, Modifier.fillMaxHeight()) { keep(x, x.made) } } }
            else Say(t(x.state), 14.sp, l.title)
            if (x.left.isNotEmpty()) Say(t("The creator has no place for: %s", x.left.joinToString(", ")), 14.sp, l.b, lines = 5) }
    } }
