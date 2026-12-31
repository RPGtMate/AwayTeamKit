package tricorder

/** One measured value of the owner of the phone and when it was measured, in milliseconds since 1970. */
data class Reading(val name: String, val value: String, val at: Long)

fun age(at: Long, now: Long): String { val m = (now - at) / 60_000; return when { m < 1 -> t("NOW"); m < 60 -> t("%s MIN AGO", m); m < 48 * 60 -> t("%s H AGO", m / 60); else -> t("%s D AGO", m / 1440) } }
/** The "heart rate measurement" of Bluetooth: the first bit says whether the number has one byte or two. */
fun pulseOf(b: ByteArray): Int? = when { b.size < 2 -> null; b[0].toInt() and 1 == 0 -> b[1].toInt() and 255; b.size < 3 -> null; else -> (b[1].toInt() and 255) or ((b[2].toInt() and 255) shl 8) }?.takeIf { it in 20..300 }

val VITALS = listOf("HR", "BP", "RESP", "SpO2", "TEMP", "HRV", "REST HR", "SLEEP", "STEPS")
/** For the display: always the same names, and "--" for what nobody has measured. */
fun vitals(all: Boolean, readings: List<Reading>, live: Int?): List<Row> { val now = System.currentTimeMillis()
    return (if (all) VITALS else VITALS.take(5)).map { n -> if (n == "HR" && live != null) Row(n, "$live bpm  " + t("LIVE")) else readings.find { it.name == n }.let { Row(n, if (it == null) "--" else it.value + "  " + (if (n == "STEPS") t("TODAY") else age(it.at, now))) } }
}
