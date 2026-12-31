@file:Suppress("PackageDirectoryMismatch")
package androidx.activity.compose

import androidx.compose.runtime.*

private val keys = mutableStateListOf<() -> Unit>()
/** The Escape key does what "back" does on a phone; the last one that came up answers. */
@Composable fun BackHandler(enabled: Boolean = true, back: () -> Unit) { val now by rememberUpdatedState(back); if (enabled) DisposableEffect(Unit) { val k = { now() }; keys += k; onDispose { keys -= k } } }
fun goBack(): Boolean { (keys.lastOrNull() ?: return false)(); return true }
