package tricorder

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build.VERSION.SDK_INT
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private fun net(c: Context): String { val m = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    @Suppress("DEPRECATION") val k = if (SDK_INT < 23) m.activeNetworkInfo?.takeIf { it.isConnected }?.type else m.getNetworkCapabilities(m.activeNetwork)?.let { if (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) 1 else if (it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) 0 else 9 }
    return when (k) { null -> t("OFFLINE"); 1 -> "WI-FI"; 0 -> t("MOBILE"); else -> t("ONLINE") } }
private fun power(c: Context): String { val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)); val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val s = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100; return if (l < 0 || s <= 0) "—" else "${l * 100 / s} %" + if (i!!.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) " +" else "" }

/** The upper row of PADDLauncher, at the same place and in the same colours, for the time that both apps work as one: time, network, battery at both sides of the camera. */
@Composable fun Roof(look: Look) { val c = LocalContext.current; val view = LocalView.current; val px = LocalDensity.current; var tick by remember { mutableIntStateOf(0) }; LaunchedEffect(Unit) { while (true) { delay(5000); tick++ } }
    val hole = if (SDK_INT < 28) null else view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top <= 0 && it.width() < view.width * .8f }; val high = with(px) { maxOf((hole?.bottom ?: 0).toDp(), 28.dp) }; val lcars = look.skin == Skin.LCARS
    val texts = remember(tick, Words.choice) { listOf(android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date()), net(c), power(c)) }; val colours = if (lcars) listOf(look.b, look.c, look.a) else listOf(look.b, look.d, look.a)
    BoxWithConstraints(Modifier.fillMaxWidth().height(high)) { if (!lcars) Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 1.dp).drawBehind { plate(look.skin) }); val e = 12.dp; val w = maxWidth; val g = 4.dp
        val l = (if (hole == null) w / 2 else with(px) { hole.left.toDp() }) - g; val r = (if (hole == null) w / 2 else with(px) { hole.right.toDp() }) + g
        @Composable fun sign(i: Int, x: Dp, wide: Dp) = Box(Modifier.align(Alignment.CenterStart).offset(x = x).width(wide).height(minOf(high - 4.dp, 26.dp)).then(if (lcars) Modifier.clip(RoundedCornerShape(50)).background(colours[i]) else Modifier).padding(horizontal = 8.dp), Alignment.Center) { Fit(texts[i], if (lcars) Color.Black else colours[i]) }
        val both = if (l - e < 90.dp) r to w - e else if (w - e - r < 90.dp) e to l else null
        if (both != null) { val k = (both.second - both.first - g * 2) / 3; for (i in 0..2) sign(i, both.first + (k + g) * i, k) } else { val k = w - e - r; sign(0, e, l - e); sign(1, r, k * .58f - g); sign(2, r + k * .58f, k * .42f) } } }
