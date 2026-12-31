@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")
package android.util

object Base64 { const val DEFAULT = 0; fun decode(s: String, flags: Int): ByteArray = java.util.Base64.getMimeDecoder().decode(s) }
