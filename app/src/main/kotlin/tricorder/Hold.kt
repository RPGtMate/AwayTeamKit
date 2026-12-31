package tricorder

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView

@Composable fun Hold(web: Web, modifier: Modifier) = key(web.view) { AndroidView({ (web.view.parent as? ViewGroup)?.removeView(web.view); web.view.layoutParams = ViewGroup.LayoutParams(-1, -1); web.view }, modifier.clipToBounds()) } // An empty page would paint over the keys around it. With "wrap content" the heights in per cent of a page are 0.
/** The kind of file for a page that is kept. */
const val KEPT = "mht"
