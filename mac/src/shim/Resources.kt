@file:Suppress("PackageDirectoryMismatch", "unused")
package android.content.res

import android.graphics.Typeface

class Configuration { @Volatile var smallestScreenWidthDp = 900; @Volatile var screenHeightDp = 900 }
class Resources { val configuration = Configuration(); fun getFont(id: String): Typeface = Typeface.ofFile(id) }
