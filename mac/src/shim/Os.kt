@file:Suppress("PackageDirectoryMismatch", "unused", "UNUSED_PARAMETER")
package android.os

class VibrationEffect { companion object { const val DEFAULT_AMPLITUDE = -1; fun createOneShot(ms: Long, a: Int) = VibrationEffect() } }
class Vibrator { fun vibrate(e: VibrationEffect) = Unit }
object SystemClock { fun elapsedRealtime() = System.nanoTime() / 1_000_000 }
