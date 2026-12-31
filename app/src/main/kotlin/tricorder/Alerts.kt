package tricorder

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun look(a: Long, b: Long, c: Long, d: Long, title: Long, text: Long) = Look(Color(a), Color(b), Color(c), Color(d), Color(title), Color(text))
/** What a ship can call. [cue]: the name of its sound, if the era has a confirmed one ([Signal.sound]). */
enum class Alert(val title: String, val cue: String, val color: Color, val look: Look, val about: String) {
    YELLOW("YELLOW ALERT", "yellow", Color(0xFFFFD42A), look(0xFFFFD42A, 0xFFD9A900, 0xFFFFE47A, 0xFFB38600, 0xFFFFDF55, 0xFFFFF3C4), "Trouble is possible: be ready. Shields go up or are made ready, the weapons stay off, work goes on."),
    RED("RED ALERT", "alarm", Color(0xFFE0342C), look(0xFFE0342C, 0xFFB02018, 0xFFF26B5E, 0xFF8E1712, 0xFFFF5A4D, 0xFFFFC9C3), "The highest alert: battle, boarding, a failing reactor, self-destruct. Everybody goes to their station, shields and weapons are ready."),
    BLUE("BLUE ALERT", "blue", Color(0xFF3F8CFF), look(0xFF3F8CFF, 0xFF2563C4, 0xFF86B7FF, 0xFF1C4A94, 0xFF6BA6FF, 0xFFD3E4FF), "For unusual manoeuvres and conditions. What it means depends on the ship."),
    GREY("GREY MODE", "grey", Color(0xFFA7B0B8), look(0xFFA7B0B8, 0xFF7C868F, 0xFFC9D0D6, 0xFF5E6870, 0xFFBCC5CC, 0xFFE3E8EC), "The ship saves energy: only what is needed keeps running, the rest is switched off."),
    INTRUDER("INTRUDER ALERT", "intruder", Color(0xFFFF7A1F), look(0xFFFF7A1F, 0xFFC85A10, 0xFFFFA869, 0xFF97430A, 0xFFFF9447, 0xFFFFE0C9), "Somebody is aboard who should not be. Security teams go out and decks are closed off.")
}
/** Where the sound of an alert comes from. */
enum class Heard(val title: String) { RECORDED("RECORDING OF THE SHOW, ONCE LOADED"), MEASURED("REBUILT AFTER THE SHOW"), SILENT("NO CONFIRMED SOUND: COLOUR ONLY") }
/** One alert in one era. [sound]: only what was found in a scene of that era, by comparing recordings with clips of the scenes; otherwise the colour alone. */
class Signal(val alert: Alert, val heard: Heard, val note: String)

private val SIGNALS: Map<Era, List<Signal>> = mapOf(
    // Nobody in Enterprise ever calls a red or a yellow alert: that crew has one, the tactical alert (from "Singularity" on).
    Era.ENT to listOf(Signal(Alert.RED, Heard.MEASURED, "Set up by Lieutenant Reed in 2152, before there were colours: the hull plating is polarized, the weapons get power, everybody goes to their station.")),
    Era.SNW to listOf(Signal(Alert.YELLOW, Heard.SILENT, ""), Signal(Alert.RED, Heard.RECORDED, "A rising siren like that of the original series.")),
    Era.TOS to listOf(Signal(Alert.YELLOW, Heard.RECORDED, "The same siren as at red alert sounds, only the lights differ."), Signal(Alert.RED, Heard.RECORDED, "")),
    Era.TNG to listOf(Signal(Alert.YELLOW, Heard.SILENT, "Silent: on the first voyage the captain has “that damn noise” shut off and goes to yellow alert."), Signal(Alert.RED, Heard.RECORDED, ""), Signal(Alert.BLUE, Heard.SILENT, "In 2367 the environmental systems seem to fail and part of the ship is cleared.")),
    Era.DS9 to listOf(Signal(Alert.YELLOW, Heard.SILENT, "The station and the Defiant go to yellow alert without a sound."), Signal(Alert.RED, Heard.RECORDED, ""), Signal(Alert.BLUE, Heard.SILENT, "The Defiant turns blue while she cloaks.")),
    Era.VOY to listOf(Signal(Alert.YELLOW, Heard.SILENT, "Voyager goes to yellow alert without a sound."), Signal(Alert.RED, Heard.RECORDED, ""), Signal(Alert.BLUE, Heard.RECORDED, "Voyager lands or takes off: everybody reports to code blue stations."), Signal(Alert.GREY, Heard.SILENT, "On Voyager when the deuterium runs out, and to hide from inspectors."), Signal(Alert.INTRUDER, Heard.RECORDED, "")),
    Era.FILM to listOf(Signal(Alert.YELLOW, Heard.MEASURED, "In “The Wrath of Khan” a tone climbs again and again."), Signal(Alert.RED, Heard.RECORDED, ""), Signal(Alert.BLUE, Heard.SILENT, "Blue light on the bridge: docking in 2285, emergency power in 2287."), Signal(Alert.INTRUDER, Heard.RECORDED, "The alarm of the Enterprise-E."))
)
fun signalsOf(era: Era): List<Signal> = SIGNALS.getValue(era)
fun alertsOf(era: Era): List<Alert> = signalsOf(era).map { it.alert }
/** The two keys at the edge of the PADD: yellow and red, or the one that is on. */
fun alertKeys(era: Era, on: Alert?): List<Alert> = alertsOf(era).filter { it == Alert.YELLOW || it == Alert.RED }.let { k -> if (on == null || on in k) k else listOf(on) + k.drop(1) }
fun Alert.name(era: Era) = if (era == Era.ENT) "TACTICAL ALERT" else title
/** Cues of alerts that a show has a sound for; red has its own in every era. */
val ALERT_CUES: List<Pair<String, String>> = Alert.entries.filter { it != Alert.RED }.map { it.cue to it.title }

/** The colour swells and fades until the alert ends. It is drawn over everything, so nothing has to be laid out anew. */
@Composable fun Modifier.pulse(alert: Alert?, calm: Boolean): Modifier { if (alert == null) return this
    val beat = rememberInfiniteTransition(label = "alert").animateFloat(0f, 1f, infiniteRepeatable(tween(if (calm) 2600 else 950, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "alert"); val top = if (calm) .12f else .34f
    return drawWithContent { drawContent(); drawRect(alert.color, alpha = beat.value * top) } }

private val OTHERS = listOf(
    "BLACK ALERT" to "On Discovery and Glenn: the spore drive is about to jump.",
    "CONDITION GREEN" to "All is well. But when Kirk said it as a prisoner in 2268, it was the agreed word for trouble.",
    "DOUBLE RED ALERT" to "Called once, in 2266, when an overloading phaser was hidden on the Enterprise.",
    "BATTLE STATIONS" to "The order to man weapons and shields, mostly together with red alert.",
    "ABANDON SHIP" to "Everybody goes to the escape pods. The Defiant has an alarm of its own for it.")
/** What each alert means, with a key to try it. */
@Composable fun AlertPage(m: Model, d: Desk) { val l = LocalLook.current
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Say(t("ALERTS") + "  ·  " + t(m.era.title), 18.sp, l.title, lines = 2)
        for (s in signalsOf(m.era)) { val a = s.alert; val on = d.alert == a
            Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(40.dp)) { Pill(if (on) "STAND DOWN" else a.name(m.era), if (on) Color.White else a.color, Modifier.fillMaxWidth().fillMaxHeight()) { d.alert = if (on) null else a } }
            Say(if (m.era == Era.ENT) t(s.note) else t(a.about) + if (s.note.isEmpty()) "" else " " + t(s.note), 16.sp, l.text, Modifier.padding(top = 5.dp), lines = 12)
            Say(t(s.heard.title), 13.sp, l.b, Modifier.padding(top = 2.dp), lines = 2) }
        Say(t("OTHER CALLS"), 18.sp, l.title, Modifier.padding(top = 18.dp))
        for ((name, about) in OTHERS) { Say(t(name), 16.sp, l.a, Modifier.padding(top = 8.dp)); Say(t(about), 16.sp, l.text, lines = 8) }
        Say(t("Put together from the episodes and films, and with the help of:"), 14.sp, l.b, Modifier.padding(top = 16.dp), lines = 3)
        for ((name, url) in ALERT_SOURCES) Item(name, url.removePrefix("https://"), l.c, { d.browsing = true; d.web.open(url); m.openPadd("WEB") }, own = true)
    } }
val ALERT_SOURCES = listOf("TREK CENTRAL" to "https://youtu.be/FcJDRgMW2V0", "CERTIFIABLY INGAME" to "https://youtu.be/nRL5lvD8K-k", "JOHN DIMARCO: YELLOW ALERT!" to "https://youtu.be/5H0UTPkUk-U")
