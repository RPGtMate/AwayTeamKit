package tricorder

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Measured by the phone. Everything else in the app is made up and marked SIM. */
enum class Probe(val type: Int, val title: String, val short: String, val unit: String, val full: Float) {
    MAGNETIC(2, "MAGNETIC FIELD", "MAG", "µT", 120f),
    LIGHT(5, "LIGHT", "LUX", "lx", 1000f),
    PRESSURE(6, "AIR PRESSURE", "BARO", "hPa", 1100f),
    MOTION(10, "ACCELERATION", "ACC", "m/s²", 20f),
    ROTATION(4, "ROTATION", "GYRO", "rad/s", 8f);

    fun value(v: FloatArray) = if (v.size >= 3 && this != LIGHT && this != PRESSURE) sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) else v[0]
}

/** What the device is made for. The engineering kind has the case of the science one: no source shows another. */
enum class Kind { SCIENCE, MEDICAL, ENGINEERING; fun next() = entries[(ordinal + 1) % entries.size] }

/** [key]: has one of the four keys beside the screen. */
enum class Scene(val title: String, val kind: Kind, val key: Boolean = true) {
    SPECTRUM("SPEC ANALYSIS", Kind.SCIENCE), ELEMENT("ELEMENT", Kind.SCIENCE), ISOTOPE("ISOTOPE", Kind.SCIENCE), COMPOUND("COMPOUND", Kind.SCIENCE), LIFE("LIFE SIGNS", Kind.SCIENCE, false), ENERGY("ENERGY FIELD", Kind.SCIENCE, false), AIR("ATMOSPHERE", Kind.SCIENCE, false),
    VITALS("BIOFUNCTIONS", Kind.MEDICAL), BIO("BIO SCAN", Kind.MEDICAL), CHEM("CHEM ANALYSIS", Kind.MEDICAL), TISSUE("TISSUE SCAN", Kind.MEDICAL),
    CORE("WARP CORE", Kind.ENGINEERING), GRID("POWER GRID", Kind.ENGINEERING), HULL("STRUCTURE", Kind.ENGINEERING), SUBSPACE("SUBSPACE FIELD", Kind.ENGINEERING), RADIATION("RADIATION", Kind.ENGINEERING, false), CIRCUITS("CIRCUITS", Kind.ENGINEERING, false);

    companion object { fun of(k: Kind) = entries.filter { it.kind == k }; fun keys(k: Kind) = of(k).filter { it.key } }
}

data class Row(val name: String, val value: String, val part: Float = -1f)

/** One made-up finding. The same seed always gives the same one, so a result stands still and a saved one comes back. */
class Finding(val scene: Scene, val seed: Int) {
    private val r = Random(seed)
    val peaks = List(6) { Triple(0.08f + 0.84f * r.nextFloat(), 0.25f + 0.75f * r.nextFloat(), 0.006f + 0.014f * r.nextFloat()) }
    private val noise = FloatArray(160) { r.nextFloat() }
    val patient = PATIENTS[abs(seed) % PATIENTS.size]
    /** Something in the machine is broken: about one scan in four. */
    val fault = scene in setOf(Scene.CORE, Scene.GRID, Scene.HULL, Scene.CIRCUITS) && Random(seed * 7 + 3).nextInt(4) == 0
    val rows: List<Row> = when (scene) {
        Scene.SPECTRUM -> peaks.maxBy { it.second }.let { listOf(Row("RNG", "%.1f nm".format(380 + 400 * it.first)), Row("PK", "%.1f".format(it.second * 240)), Row("BW", "%.1f nm".format(it.third * 1000)), Row("INT", "%.3f".format(it.second))) }
        Scene.ELEMENT -> parts(listOf("TRITANIUM", "DURANIUM", "SILICON", "IRON", "CARBON", "DILITHIUM", "TITANIUM", "OXYGEN"), 4)
        Scene.ISOTOPE -> parts(listOf("U-238", "C-14", "K-40", "DEUTERIUM", "TRITIUM", "I-131", "TH-232"), 4)
        Scene.COMPOUND -> parts(listOf("TRICYANATE", "KELBONITE", "SILICATE", "TRITANIUM OXIDE", "CORTENUM", "POLYDURANIDE", "WATER"), 4)
        Scene.LIFE -> r.nextInt(0, 5).let { listOf(Row("HUMANOID", "$it"), Row("ANIMAL", "${r.nextInt(0, 9)}"), Row("RANGE", "${r.nextInt(8, 90)} m"), Row("BRG", "%03d".format(r.nextInt(360)))) }
        Scene.ENERGY -> listOf(Row("FREQ", "%.2f GHz".format(1 + 20 * r.nextFloat())), Row("FLUX", "%.1f".format(90 * r.nextFloat())), Row("PHASE", "%.1f°".format(360 * r.nextFloat())), Row("DECAY", "%.2f/s".format(r.nextFloat())))
        // Class M: near our own air, with a little of something else.
        Scene.AIR -> { val o = 18 + 5 * r.nextFloat(); val ar = .5f + r.nextFloat(); val x = if (r.nextInt(3) == 0) 1 + 4 * r.nextFloat() else .02f + .1f * r.nextFloat(); fun row(n: String, v: Float) = Row(n, "%.2f %%".format(v), v / 100)
            listOf(row("NITROGEN", 100 - o - ar - x), row("OXYGEN", o), row("ARGON", ar), row(listOf("CO₂", "METHANE", "AMMONIA", "THERON").random(r), x)) }
        Scene.VITALS -> patient.run { listOf(Row("HR", "$pulse bpm"), Row("BP", pressure), Row("RESP", "$breath /min"), Row("SpO2", "$oxygen %"), Row("TEMP", "$heat °C")) }
        Scene.BIO -> listOf(Row("SPECIES", patient.species), Row("CONDITION", patient.state), Row("NEURAL", "${r.nextInt(70, 100)} %", .7f + .3f * r.nextFloat()), Row("CELLULAR", "${r.nextInt(70, 100)} %", .7f + .3f * r.nextFloat()))
        Scene.CHEM -> parts(listOf("ADRENALINE", "CORDRAZINE", "GLUCOSE", "HISTAMINE", "TRIOX", "CORTISOL"), 4)
        Scene.TISSUE -> listOf(Row("DERMAL", patient.tissue), Row("OSSEOUS", "INTACT"), Row("VASCULAR", "${r.nextInt(80, 100)} %", .8f + .2f * r.nextFloat()), Row("SCAR", if (r.nextBoolean()) "NONE" else "OLD"))
        Scene.CORE -> share(if (fault) 31 else 94, 5).let { c -> listOf(Row("PLASMA", "%.2f MK".format(2 + .6f * r.nextFloat())), Row("PRESSURE", "${r.nextInt(71, 74)} MPa"), Row("DILITHIUM", "${r.nextInt(88, 100)} %"), Row("CONTAINMENT", "$c %")) }
        Scene.GRID -> listOf(Row("LOAD", "${r.nextInt(40, 90)} %"), Row("FLOW", "${r.nextInt(300, 900)} MW"), Row("LOSS", if (fault) "${r.nextInt(12, 40)} %" else "0.${r.nextInt(1, 9)} %"), Row("STATE", if (fault) "PLASMA LEAK" else "NO FAULT"))
        Scene.HULL -> listOf(Row("MATERIAL", listOf("TRITANIUM", "DURANIUM").random(r)), Row("INTEGRITY", "${share(if (fault) 55 else 94, 5)} %"), Row("STRESS", "${if (fault) r.nextInt(700, 950) else r.nextInt(80, 300)} MPa"), Row("CRACKS", if (fault) "${r.nextInt(1, 5)}" else "0"))
        Scene.SUBSPACE -> listOf(Row("FIELD", "${r.nextInt(20, 900)} mC"), Row("FREQ", "%.2f GHz".format(1 + 20 * r.nextFloat())), Row("FLUX", "%.1f".format(90 * r.nextFloat())), Row("PHASE", "%.1f°".format(360 * r.nextFloat())))
        Scene.RADIATION -> listOf(Row("DOSE", "%.2f µSv/h".format(.05f + 2 * r.nextFloat()))) + parts(listOf("GAMMA", "DELTA", "THETA"), 3)
        Scene.CIRCUITS -> List(4) { share(if (fault && it == seed.and(3)) 12 else 82, 18) }.zip(listOf("RELAYS", "SIGNAL", "INSULATION", "COOLING")) { v, n -> Row(n, "$v %", v / 100f) }
    }
    /** For the life-signs scene and an empty room. */
    val nothing = scene == Scene.LIFE && rows[0].value == "0"

    /** Worth a warning. */
    val alarm get() = nothing || fault

    private fun share(from: Int, span: Int) = from + r.nextInt(span)
    private fun parts(from: List<String>, n: Int): List<Row> {
        val names = from.shuffled(r).take(n); val w = names.map { 0.1f + r.nextFloat().pow(2) }.sortedDescending(); val sum = w.sum()
        return names.zip(w) { a, b -> Row(a, "%.1f %%".format(100 * b / sum), b / sum) }
    }
    /** 0..1 at [x] of 0..1; [t] makes it alive during a scan. */
    fun spectrum(x: Float, t: Float): Float {
        var y = 0.05f + 0.07f * noise[(x * 159).toInt().coerceIn(0, 159)]
        for ((at, h, w) in peaks) { val d = (x - at) / w; y += h * (0.8f * exp(-d * d / 2) + 0.2f * exp(-abs(d) / 5)) * (1 + 0.12f * sin(t * 9 + at * 40)) }
        return y.coerceIn(0f, 1f)
    }
    companion object {
        /** One beat of a heart trace, [x] in beats. */
        fun beat(x: Float): Float {
            val p = x - kotlin.math.floor(x)
            fun g(at: Float, w: Float, h: Float): Float = h * exp(-((p - at) / w).pow(2))
            return g(.2f, .035f, .12f) - g(.36f, .012f, .18f) + g(.4f, .014f, 1f) - g(.44f, .014f, .3f) + g(.65f, .05f, .22f)
        }
        fun wave(x: Float) = sin(2 * PI.toFloat() * x)
    }
}

data class Patient(val name: String, val species: String, val state: String, val pulse: Int, val pressure: String, val breath: Int, val oxygen: Int, val heat: Float, val tissue: String)
val PATIENTS = listOf(
    Patient("TEST PATIENT 1", "HUMAN", "NORMAL", 72, "118 / 76", 16, 98, 36.7f, "INTACT"),
    Patient("TEST PATIENT 2", "VULCAN", "NORMAL", 242, "80 / 40", 14, 99, 32.8f, "INTACT"),
    Patient("TEST PATIENT 3", "KLINGON", "WOUNDED", 118, "164 / 98", 24, 91, 37.9f, "LACERATION"),
    Patient("TEST PATIENT 4", "BAJORAN", "FEVER", 104, "126 / 82", 21, 96, 39.4f, "INTACT"),
    Patient("TEST PATIENT 5", "ANDORIAN", "SHOCK", 138, "82 / 50", 28, 88, 34.1f, "BURN")
)

/** The last values of a live scan. */
class Trace(private val size: Int = 240) {
    private val v = FloatArray(size); private var n = 0
    val count get() = minOf(n, size)
    val last get() = if (n == 0) Float.NaN else v[(n - 1) % size]
    val min get() = if (n == 0) 0f else (0 until count).minOf { get(it) }
    val max get() = if (n == 0) 0f else (0 until count).maxOf { get(it) }
    val mean get() = if (n == 0) 0f else (0 until count).sumOf { get(it).toDouble() }.toFloat() / count
    /** 0 is the oldest. */
    operator fun get(i: Int) = v[(n - count + i) % size]
    fun add(x: Float) { v[n % size] = x; n++ }
    fun clear() { n = 0 }
    fun toList() = List(count) { get(it) }
}

/** A saved scan. */
data class Scan(val time: Long, val title: String, val live: Boolean, val lines: List<String>, val note: String = "")

/** The usual count of the 24th century for a real moment: 2364 (year one of TNG) is 41000, and 1987 was its first year on air. */
fun stardate(year: Int, dayOfYear: Int, daysInYear: Int, partOfDay: Float): Float = 41000f + (year - 1987) * 1000f + (dayOfYear - 1 + partOfDay) / daysInYear * 1000f
/** Four figures and one for the time of day, one more each day, as the writers of the old series were told; counted from its first evening on air. */
fun stardateOld(day: Long, part: Float): Float = 1000 + (day + 1211).mod(9000L) + part
/** Days since 1970 by the clock on the wall. */
fun epochDay(c: java.util.Calendar): Long = (c.timeInMillis + c[java.util.Calendar.ZONE_OFFSET] + c[java.util.Calendar.DST_OFFSET]).floorDiv(86_400_000L)
