package tricorder

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "v1.10.0" is newer than "1.9": compared number by number. A version that cannot be read is never newer. */
fun newer(there: String, here: String): Boolean {
    fun parts(s: String): List<Int>? = Regex("""^v?(\d+(?:\.\d+)*)$""").find(s.trim())?.groupValues?.get(1)?.split('.')?.map { it.toIntOrNull() ?: return null }
    val a = parts(there) ?: return false; val b = parts(here) ?: return false
    for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
    return false
}

class Release(val version: String, val notes: String, val url: String, val size: Long, val sha256: String?)

/** What was fixed and what is new, in the language of the app where the release has it, otherwise in English. */
fun newsOf(j: org.json.JSONObject): String = (j.optJSONObject("bodies")?.optString(Words.code).orEmpty().ifBlank { j.optString("body") }).trim()

/** The question, over whatever is shown. */
@Composable fun UpdateOffer(u: Updater) { val r = u.offer ?: return
    androidx.activity.compose.BackHandler { u.later() }
    Question(t("VERSION %s IS READY", r.version), r.notes, u.percent, { u.later() }) { u.load() }
}
@Composable fun Question(title: String, text: String, percent: Int, later: (() -> Unit)?, yes: () -> Unit) { val none = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.72f)).clickable(none, null) { }.safeDrawingPadding().padding(22.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).background(Color.Black, RoundedCornerShape(18.dp)).border(2.dp, PEACH, RoundedCornerShape(18.dp)).padding(18.dp)) {
            Say(t(title), 24.sp, PEACH, lines = 2)
            if (text.isNotEmpty()) Column(Modifier.padding(top = 8.dp).heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { Say(t(text), 15.sp, Color(0xFFE8E4DC), lines = 60) }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(42.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (later == null) Pill("OK", GREEN, Modifier.fillMaxWidth().fillMaxHeight()) { yes() }
                else if (percent < 0) { Pill("LATER", LILAC, Modifier.weight(1f).fillMaxHeight()) { later() }; Pill("UPDATE", GREEN, Modifier.weight(1f).fillMaxHeight()) { yes() } }
                else Pill(t("LOADING: %s", "$percent %"), LILAC, Modifier.fillMaxWidth().fillMaxHeight()) { }
            }
        }
    }
}
