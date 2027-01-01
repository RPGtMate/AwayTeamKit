package tricorder

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A page that asks for a newer version when it is pulled down at its upper end. Without [u] it is the page alone. */
@Composable fun Pulled(u: Updater?, tone: () -> Unit, page: @Composable () -> Unit) { if (u == null) return page(); val l = LocalLook.current
    val far = with(LocalDensity.current) { 64.dp.toPx() }; var pull by remember { mutableFloatStateOf(0f) }; val click by rememberUpdatedState(tone)
    val hand = remember(u, far) { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (pull <= 0 || available.y >= 0) return Offset.Zero; val back = maxOf(available.y, -pull); pull += back; return Offset(0f, back) }
        // Half the way of the finger, so that it feels like a spring. A page that runs out by itself does not ask.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (source != NestedScrollSource.UserInput || available.y <= 0 || u.asking) return Offset.Zero; val was = pull; pull = (pull + available.y / 2).coerceAtMost(far * 1.4f); if (was < far && pull >= far) click(); return Offset(0f, available.y) }
        override suspend fun onPreFling(available: Velocity): Velocity { if (pull <= 0) return Velocity.Zero; if (pull >= far) u.check(true); animate(pull, 0f) { v, _ -> pull = v }; return available } } }
    Column(Modifier.nestedScroll(hand)) { val room = if (u.asking) 34.dp else with(LocalDensity.current) { pull.toDp() }
        if (room > 0.dp) Box(Modifier.fillMaxWidth().height(room), Alignment.Center) { if (room > 16.dp) Say(t(if (u.asking) "CHECKING…" else if (pull >= far) "RELEASE TO CHECK FOR UPDATES" else "PULL TO CHECK FOR UPDATES"), 16.sp, if (pull >= far || u.asking) l.title else l.b) }
        Box(Modifier.weight(1f)) { page() } } }
