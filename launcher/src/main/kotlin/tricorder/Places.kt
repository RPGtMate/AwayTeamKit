package tricorder

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Kinds of places that are there from the start, each with a look of its own so that the change is seen at once. */
enum class Spot(val title: String, val about: String, val era: Era?, val quiet: Boolean = false) {
    QUARTERS("QUARTERS", "YOUR HOME", null), HEADQUARTERS("HEADQUARTERS", "WORK, OFFICE", Era.VOY, true), ACADEMY("ACADEMY", "SCHOOL, COURSES", Era.FILM, true), STARBASE("STARBASE", "FAMILY, FRIENDS", Era.DS9), HOLODECK("HOLODECK", "SPORT, GAMES, HOBBY", Era.TOS), AWAY("AWAY MISSION", "EVERYWHERE ELSE", Era.SNW) }
class Fix(val lat: Double, val lon: Double, val acc: Float = 0f)
/** One place: how it is recognised, and what is different there. null: as usual. */
class Place(val spot: Spot) { var on = false; var name = ""; val wifi = linkedSetOf<String>(); var fix: Fix? = null; var radius = 200; var era: Era? = spot.era; var sound: Boolean? = if (spot.quiet) false else null; var wall: Boolean? = null; var page: Page? = null; var own = false
    val known get() = spot == Spot.AWAY || wifi.isNotEmpty() || fix != null
    fun json(): JSONObject = JSONObject().put("spot", spot.name).put("on", on).put("name", name).put("wifi", JSONArray(wifi.toList())).put("radius", radius).put("own", own).put("era", era?.name ?: "").put("page", page?.name ?: "").put("sound", flag(sound)).put("wall", flag(wall)).also { j -> fix?.let { j.put("lat", it.lat).put("lon", it.lon) } }
    companion object { private fun flag(b: Boolean?) = if (b == null) 0 else if (b) 1 else 2; private fun flag(n: Int) = when (n) { 1 -> true; 2 -> false; else -> null }
        fun text(l: List<Place>) = JSONArray(l.map { it.json() }).toString()
        fun read(s: String?): List<Place> { val a = runCatching { JSONArray(s) }.getOrNull(); val all = a?.let { (0 until it.length()).mapNotNull { i -> a.optJSONObject(i) } }.orEmpty().associateBy { it.optString("spot") }
            return Spot.entries.map { x -> Place(x).apply { val j = all[x.name] ?: return@apply; on = j.optBoolean("on"); name = j.optString("name").take(40); j.optJSONArray("wifi")?.let { w -> for (i in 0 until w.length()) wifi += w.getString(i) }; radius = j.optInt("radius", 200); own = j.optBoolean("own")
                era = Era.entries.firstOrNull { it.name == j.optString("era") }; page = Page.entries.firstOrNull { it.name == j.optString("page") }; sound = flag(j.optInt("sound")); wall = flag(j.optInt("wall")); if (j.has("lat")) fix = Fix(j.getDouble("lat"), j.getDouble("lon")) } } } } }

fun metres(a: Fix, b: Fix): Double { val k = PI / 180; val s = sin((b.lat - a.lat) * k / 2); val t = sin((b.lon - a.lon) * k / 2); return 2 * 6371000 * asin(sqrt(s * s + cos(a.lat * k) * cos(b.lat * k) * t * t).coerceIn(0.0, 1.0)) }
/** Decides where the device is. A known Wi-Fi counts more than a position. The edge of the place where it is lies further out, so that it does not go to and fro. */
class Finder { private var lost = 0L
    fun where(all: List<Place>, now: Spot?, ssid: String?, fix: Fix?, time: Long): Spot? { val on = all.filter { it.on }; val rest = if (on.any { it.spot == Spot.AWAY }) Spot.AWAY else null
        fun found(s: Spot?): Spot? { lost = 0; return s }
        if (ssid != null) on.firstOrNull { ssid in it.wifi }?.let { return found(it.spot) }
        if (fix != null) { val near = on.filter { it.fix != null }.map { it to metres(it.fix!!, fix) }.filter { (p, m) -> m <= maxOf(p.radius * (if (p.spot == now) 1.5 else 1.0), minOf(fix.acc.toDouble(), 2500.0)) }.minByOrNull { it.second }; if (near != null) return found(near.first.spot)
            // A place that is known only by its Wi-Fi may still be here when that Wi-Fi is gone for a moment.
            if (on.none { it.spot == now && it.fix == null && it.spot != Spot.AWAY }) return found(rest) }
        val p = on.firstOrNull { it.spot == now } ?: return found(rest); if (p.spot == Spot.AWAY) return now; if (fix == null && p.fix != null && p.wifi.isEmpty()) return now
        if (lost == 0L || time < lost) lost = time; return if (time - lost >= GRACE) found(rest) else now }
    companion object { const val GRACE = 150000L } }

/** Minutes after midnight UTC of sunrise and sunset, or null where the sun does not do that today. */
fun sun(at: Fix, dayOfYear: Int): Pair<Double, Double>? { val g = 2 * PI / 365 * (dayOfYear - 1 + .5); val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
    val dec = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g); val lat = at.lat * PI / 180
    val c = cos(90.833 * PI / 180) / (cos(lat) * cos(dec)) - tan(lat) * tan(dec); if (c !in -1.0..1.0) return null; val ha = acos(c) * 180 / PI; return 720 - 4 * (at.lon + ha) - eq to 720 - 4 * (at.lon - ha) - eq }

/** As in AwayTeamKit: the series from 2364 on, and the four figures of the old one. */
fun stardate(year: Int, dayOfYear: Int, daysInYear: Int, part: Float) = 41000f + (year - 1987) * 1000f + (dayOfYear - 1 + part) / daysInYear * 1000f
/** What the upper row shows above the home screen: nothing that stands below it already. [shown]: the readouts there; [place]: the name of the place is known and not written below. */
fun above(shown: List<Readout>, place: Boolean, sun: Boolean): List<Readout> { val free = { l: List<Readout> -> l.first { it !in shown } }; val out = mutableListOf<Readout>()
    out += if (place && Readout.PLACE !in shown) Readout.PLACE else free(listOf(Readout.DAY, Readout.UPTIME, Readout.HEAT, Readout.DATE, Readout.STORAGE) + Readout.entries)
    for (l in listOf(listOf(Readout.LINK, Readout.STORAGE), listOf(Readout.POWER) + (if (sun) listOf(Readout.SUN) else emptyList()) + Readout.MEMORY)) out += (l + listOf(Readout.UPTIME, Readout.HEAT, Readout.STORAGE, Readout.MEMORY, Readout.DAY, Readout.DATE, Readout.POWER) + Readout.entries).first { it !in shown && it !in out }
    return out }
/** In a field of the upper row that shall stay empty. */
const val BLANK = "NONE"
/** The upper row with what was chosen for it: [own] has the name of a readout for each field, [BLANK], or nothing where the app chooses. Null: an empty field. */
fun upper(own: List<String>, shown: List<Readout>, place: Boolean, sun: Boolean): List<Readout?> { val fixed = own.map { n -> Readout.entries.firstOrNull { it.name == n } }; val auto = above(shown + fixed.filterNotNull(), place, sun); return List(3) { if (own[it] == BLANK) null else fixed[it] ?: auto[it] } }
fun stardateOld(day: Long, part: Float) = 1000 + (day + 1211).mod(9000L) + part
