package tricorder

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/** The cues of the PADD of one era. */
fun paddCues(era: Era) = PADD_CUES + alertsOf(era).filter { it != Alert.RED }.map { it.cue to it.title }
/** The loaded one. An older device takes only the user's own common files, never a recording of a later one. */
fun loadedCue(store: SoundStore, cue: String): File? = store.file(cue) ?: if (ofDevice(cue) && cue.substringAfter('/') in store.mine) store.file(cue.substringAfter('/')) else SAME[cue]?.let(store::file)
/** The cue of a file in a pack: "tng/key.wav", "key.mp3", with or without folders above. */
fun cueOf(path: String): String? { val p = path.replace('\\', '/').lowercase().substringBeforeLast('.').split('/'); val name = p.last(); val era = p.getOrNull(p.size - 2)
    return if (Era.entries.any { it.name.lowercase() == era }) "$era/$name".takeIf { (PADD_CUES + ALERT_CUES).any { it.first == name } } else if (Mark.entries.any { it.classic && it.folder == era }) "$era/$name".takeIf { DEVICE_CUES.any { it.first == name } } else name.takeIf { DEVICE_CUES.any { it.first == name } } }

/** Sounds that came from outside: the owner's own files first, then those of the community. Both lie only in the storage of the app. */
class SoundStore(private val context: Context, private val scope: CoroutineScope, private val changed: () -> Unit, private val say: (Boolean, String) -> Unit) {
    private val own = File(context.filesDir, "sounds/own"); private val records = Records(context); private val site = records.dir
    var mine by mutableStateOf(names(own)); private set
    /** Without what an older version of the app loaded for another purpose. */
    var theirs by mutableStateOf(names(site) intersect Community.FILES.keys); private set
    private val notes = context.getSharedPreferences("sounds", 0)
    /** Cues that no source had when it was last asked. */
    var missing by mutableStateOf(notes.getStringSet("missing", null).orEmpty().toSet()); private set
    /** What to tell the user about the sources, until OK. */
    var notice by mutableStateOf(""); private set
    var checking by mutableIntStateOf(-1); private set
    fun read() { notice = "" }
    /** Community sounds lie here, but were loaded after the list of an older version: asked once for each list. */
    var stale by mutableStateOf(names(site).isNotEmpty() && Community.STAMP != notes.getString("loaded", null) && Community.STAMP != notes.getString("asked", null)); private set
    fun later() { if (percent < 0) { notes.edit().putString("asked", Community.STAMP).apply(); stale = false; checkOnce() } }
    /** From 0 to 100 while it loads, otherwise less than 0. */
    var percent by mutableIntStateOf(-1); private set
    private fun names(d: File) = recordsIn(d)
    private fun refresh() { mine = names(own); theirs = names(site) intersect Community.FILES.keys; changed() }

    private fun work(job: suspend () -> Pair<Boolean, String>) { if (percent >= 0) return; percent = 0; scope.launch { val r = withContext(Dispatchers.IO) { runCatching { job() }.getOrDefault(false to "CANNOT BE READ") }; percent = -1; refresh(); if (stale && notes.getString("loaded", null) == Community.STAMP) stale = false; say(r.first, r.second) } }

    fun download() = work {
        val none = records.download(auto = false) { percent = it } ?: return@work false to "NO CONNECTION"
        remember(none); notes.edit().putInt("checked", BuildConfig.VERSION_CODE).apply()
        val n = Community.FILES.size; none.isEmpty() to if (none.isEmpty()) t("SOUNDS LOADED: %s OF %s", n, n) else t("SOUNDS LOADED: %s OF %s", n - none.size, n) + " · " + t("NOT AVAILABLE") + ": " + none.sorted().joinToString()
    }
    private fun remember(none: Set<String>) { missing = none; notes.edit().putStringSet("missing", none).apply() }
    /** Once after every update of the app, and only for those who use these sounds: is every recording still to be had? Without a connection it asks at the next start. */
    fun checkOnce() { if (!stale && theirs.isNotEmpty() && notes.getInt("checked", 0) != BuildConfig.VERSION_CODE) check(false) }
    fun check(asked: Boolean) { if (checking >= 0 || percent >= 0) return; checking = 0; scope.launch {
        val bad = mutableSetOf<String>(); var n = 0; val every = Community.FILES.values.flatten().map { it.substringBefore('#') }.distinct(); val dead = mutableMapOf<Source, Int>()
        withContext(Dispatchers.IO) { for (u in every) { val s = Community.site(u)
            if ((dead[s] ?: 0) >= 3) bad += u else try { records.ask(u, "HEAD") { }; dead[s] = 0 } catch (e: Refused) { bad += u; dead[s] = 0 } catch (e: java.io.IOException) { bad += u; dead[s] = (dead[s] ?: 0) + 1 }
            checking = ++n * 100 / every.size } }
        checking = -1
        if (bad.size == every.size) { if (asked) say(false, "NO CONNECTION"); return@launch }
        notes.edit().putInt("checked", BuildConfig.VERSION_CODE).apply(); val none = Community.FILES.filterValues { l -> l.all { it.substringBefore('#') in bad } }.keys; remember(none)
        val sites = every.groupBy { Community.site(it) }.filterValues { l -> l.all { it in bad } }.keys
        if (bad.isEmpty()) { if (asked) say(true, "ALL SOURCES ARE AVAILABLE") }
        else notice = listOfNotNull(if (sites.isEmpty()) null else t("This site does not answer: %s.", sites.joinToString { it.name }), t("Recordings that are not available: %s.", bad.size),
            if (none.isEmpty()) t("Every sound still has another source.") else t("No source has these sounds: %s. Those already on this phone stay; for the others the app plays its own.", none.sorted().joinToString())).joinToString(" ")
    } }

    fun choose(cue: String, uri: Uri) = work { val b = Pcm.cue(decode(uri), cue); if (b == null) false to "CANNOT BE READ" else { putRecord(own, cue, b); true to "SOUND SAVED" } }
    /** A ZIP whose files are named like the cues. */
    fun pack(uri: Uri) = work {
        var got = 0; val temp = File(context.cacheDir, "sound.part")
        ZipInputStream(context.contentResolver.openInputStream(uri)!!.buffered()).use { z -> var e = z.nextEntry; var seen = 0
            while (e != null && seen++ < 500) { val cue = if (e.isDirectory || "__MACOSX" in e.name) null else cueOf(e.name)
                if (cue != null) runCatching { temp.writeBytes(z.atMost(20_000_000)); Pcm.cue(decode(Uri.fromFile(temp)), cue)?.let { putRecord(own, cue, it); got++ } }
                e = z.nextEntry } }
        temp.delete(); (got > 0) to if (got > 0) t("SOUNDS ADDED: %s", got) else "NO SOUNDS WITH KNOWN NAMES"
    }
    /** What another app of the project has loaded is used here as well, without loading it again. */
    fun meet() { if (percent < 0) scope.launch { if (withContext(Dispatchers.IO) { runCatching { records.meet() }.getOrDefault(false) }) { missing = notes.getStringSet("missing", null).orEmpty().toSet(); stale = false; refresh() } } }
    fun remove(cue: String) { if (percent < 0) { File(own, "$cue.wav").delete(); refresh() } }
    fun clear() { if (percent < 0) { own.deleteRecursively(); records.clear(); refresh() } }

    private fun decode(uri: Uri) = decode(context, uri)
    fun file(cue: String): File? = File(own, "$cue.wav").takeIf { cue in mine } ?: File(site, "$cue.wav").takeIf { cue in theirs }
}

/** Asked at the first start of a version with another list, over whatever is shown. */
@Composable fun SoundsOffer(s: SoundStore) { if (!s.stale) return
    BackHandler { s.later() }
    Question("NEW COMMUNITY SOUNDS", "This version of the app uses a changed list of recordings. Load them from the fan site now? Your own sounds stay as they are.", s.percent, { s.later() }) { s.download() } }
/** Something is missing at the sources: said once. */
@Composable fun SourcesNotice(s: SoundStore) { if (s.notice.isEmpty()) return
    BackHandler { s.read() }
    Question("SOUND SOURCES", s.notice, -1, null) { s.read() } }

/** Where sounds come in: from the site, from a pack, or one by one. */
@Composable fun Sounds(m: Model, d: Desk, close: () -> Unit) { val s = m.sound.store; val white = Color(0xFFE8E4DC)
    BackHandler { close() }
    Column(Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, null) { }.safeDrawingPadding().padding(12.dp)) {
        Say(t("SOUNDS"), 24.sp, PEACH, Modifier.padding(bottom = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (s.percent >= 0) Pill(t("LOADING: %s", "${s.percent} %"), LILAC, Modifier.fillMaxWidth().height(42.dp)) { }
            else Pill("DOWNLOAD COMMUNITY SOUNDS", GREEN, Modifier.fillMaxWidth().height(42.dp)) { s.download() }
            Say(t("Recordings from the series, straight from fan sites and the Internet Archive; thanks to those who keep them. If one site has a sound no longer, the next one is asked. They belong to CBS and Paramount and are neither part of this app nor offered by it."), 14.sp, white, Modifier.padding(vertical = 6.dp), lines = 8)
            Row(Modifier.fillMaxWidth().height(38.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (x in Community.SITES.values) Pill(x.name, LILAC, Modifier.weight(1f).fillMaxHeight()) { close(); d.browsing = true; d.web.open(x.page); m.openPadd("WEB") } }
            Pill(if (s.checking >= 0) t("CHECKING: %s", "${s.checking} %") else "CHECK THE SOURCES", LILAC, Modifier.fillMaxWidth().padding(top = 5.dp).height(38.dp)) { s.check(true) }
            Say(t("YOUR OWN SOUNDS"), 20.sp, PEACH, Modifier.padding(top = 14.dp))
            Say(t("They go before all others and stay on this phone. A pack is a ZIP with files and folders named as in this list."), 14.sp, white, Modifier.padding(vertical = 6.dp), lines = 8)
            Pill("LOAD A PACK", LILAC, Modifier.fillMaxWidth().height(38.dp)) { d.pickSound(null) }
            val era = m.era.name.lowercase()
            for ((title, prefix, cues) in listOf(Triple(t("TRICORDER"), "", DEVICE_CUES)) + (if (m.mark.classic) listOf(Triple(m.mark.full, m.mark.folder + "/", DEVICE_CUES)) else emptyList()) + Triple(t(m.desk) + " · " + t(m.era.title), "$era/", paddCues(m.era))) {
                Say(title, 18.sp, PEACH, Modifier.padding(top = 12.dp, bottom = 2.dp), lines = 2)
                for ((name, own) in cues) { val cue = prefix + name; val label = if (cue == "ent/alarm") Alert.RED.name(m.era) else own // Enterprise has one alert
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(40.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Say(t(label), 16.sp, white); Say(cue + ".wav  ·  " + t(if (cue in s.mine) "YOUR OWN" else if (cue in s.theirs) "COMMUNITY" else if (m.sound.has(cue)) "BUILT IN" else "COLOUR ONLY") + (if (cue in s.theirs && cue !in s.mine && cue in Community.BORROWED) "  ·  " + t("BORROWED") else "") + (if (cue in s.missing) "  ·  " + t("NOT AVAILABLE") else ""), 12.sp, LILAC) }
                        Pill("PLAY", LILAC, Modifier.width(74.dp).fillMaxHeight()) { m.sound.play(cue) }
                        if (cue in s.mine) Pill("REMOVE", PEACH, Modifier.width(86.dp).fillMaxHeight()) { s.remove(cue) } else Pill("CHOOSE", GREEN, Modifier.width(86.dp).fillMaxHeight()) { d.pickSound(cue) }
                    } }
            }
            if (s.mine.isNotEmpty() || s.theirs.isNotEmpty()) { var sure by remember { mutableStateOf(false) }; Pill(if (sure) "SURE?" else "DELETE ALL LOADED SOUNDS", PEACH, Modifier.fillMaxWidth().padding(top = 12.dp).height(38.dp)) { if (sure) s.clear(); sure = !sure } }
        }
        if (d.status.isNotEmpty()) Say(t(d.status), 16.sp, GREEN, Modifier.padding(top = 6.dp), lines = 2)
        Pill("BACK", PEACH, Modifier.fillMaxWidth().padding(top = 8.dp).height(42.dp)) { close() }
    }
}
