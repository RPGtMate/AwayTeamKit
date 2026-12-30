package tricorder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val PRIVACY = "0 Privacy.txt"
/** Notices and full licence texts of everything in the app, from assets/legal. Legal texts are not translated. */
@Composable fun Legal(first: String?, close: () -> Unit) { val assets = LocalContext.current.assets; var open by remember(first) { mutableStateOf(first) }
    val all = remember { assets.list("legal").orEmpty().sorted() }; val back = { if (open != null) open = null else close() }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, null) { }.safeDrawingPadding().padding(12.dp)) {
        Say(open?.name() ?: t("LICENCES"), 24.sp, PEACH, Modifier.padding(bottom = 8.dp), lines = 2)
        val o = open
        if (o == null) LazyColumn(Modifier.weight(1f)) { items(all) { f -> Pill(f.name(), LILAC, Modifier.fillMaxWidth().padding(vertical = 4.dp).height(42.dp)) { open = f } } }
        else { val text = remember(o) { assets.open("legal/$o").bufferedReader().readText().split(Regex("\n\\s*\n")).filter { it.isNotBlank() } }
            LazyColumn(Modifier.weight(1f)) { items(text) { Say(it.trim('\n'), 14.sp, Color(0xFFE8E4DC), Modifier.padding(bottom = 10.dp), lines = 200) } } }
        Pill("BACK", PEACH, Modifier.fillMaxWidth().padding(top = 8.dp).height(42.dp)) { back() }
    }
}
private fun String.name() = substringAfter(' ').removeSuffix(".txt")
