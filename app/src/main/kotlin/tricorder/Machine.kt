package tricorder

enum class Lid { CLOSED, OPENING, READY, SCANNING, RESULT, CLOSING }
enum class Fx { OPEN, CLOSE, LOOP_ON, LOOP_OFF, RESULT, SENSORS_ON, SENSORS_OFF }

/** What the device may do next. It knows nothing of Android; [run] does what it says. */
class Machine(private val run: (Fx) -> Unit) {
    var lid = Lid.CLOSED
        private set

    fun toggleLid() = when (lid) {
        Lid.CLOSED -> to(Lid.OPENING, Fx.OPEN)
        Lid.OPENING, Lid.CLOSING -> Unit
        Lid.SCANNING -> to(Lid.CLOSING, Fx.LOOP_OFF, Fx.SENSORS_OFF, Fx.CLOSE)
        Lid.READY, Lid.RESULT -> to(Lid.CLOSING, Fx.CLOSE)
    }
    /** The movement of the lid is over. */
    fun settled() = when (lid) {
        Lid.OPENING -> to(Lid.READY)
        Lid.CLOSING -> to(Lid.CLOSED)
        else -> Unit
    }
    fun scan() = when (lid) {
        Lid.READY, Lid.RESULT -> to(Lid.SCANNING, Fx.SENSORS_ON, Fx.LOOP_ON)
        else -> Unit
    }
    fun release() { if (lid == Lid.SCANNING) to(Lid.RESULT, Fx.LOOP_OFF, Fx.SENSORS_OFF, Fx.RESULT) }
    /** The app is left, another device is chosen or another app needs the sound: silent, without a result. */
    fun interrupt() { if (lid == Lid.SCANNING) to(Lid.READY, Fx.LOOP_OFF, Fx.SENSORS_OFF) }
    fun erase() { if (lid == Lid.RESULT) to(Lid.READY) }

    private fun to(next: Lid, vararg fx: Fx) { lid = next; fx.forEach(run) }
}
