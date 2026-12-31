@file:Suppress("PackageDirectoryMismatch", "unused")
package androidx.compose.ui.text.font

import androidx.compose.ui.text.platform.Typeface

fun Font(id: String, weight: FontWeight, style: FontStyle = FontStyle.Normal, variationSettings: FontVariation.Settings = FontVariation.Settings(weight, style)): Font =
    androidx.compose.ui.text.platform.Font("$id-${weight.weight}", android.graphics.Typeface::class.java.getResourceAsStream("/font/$id.ttf")!!.readBytes(), weight, style, variationSettings)
fun FontFamily(t: android.graphics.Typeface): FontFamily = FontFamily(Typeface(t.skia))
