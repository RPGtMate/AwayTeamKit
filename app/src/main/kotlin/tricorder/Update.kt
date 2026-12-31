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
