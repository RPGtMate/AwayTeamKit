package tricorder

import kotlin.random.Random

/** A task in Star Trek Adventures: each d20 at or under attribute + discipline is a success, at or under the focus range counts twice, 20 is a complication. */
data class Task(val dice: List<Int>, val target: Int, val focus: Int, val difficulty: Int) {
    val successes = dice.sumOf { (if (it == 1 || (focus > 0 && it <= focus)) 2 else if (it <= target) 1 else 0).toInt() }
    val complications = dice.count { it == 20 }
    val passed = successes >= difficulty
    val momentum = if (passed) successes - difficulty else 0
}
fun rollTask(count: Int, attribute: Int, discipline: Int, focus: Boolean, difficulty: Int, r: Random = Random) =
    Task(List(count) { r.nextInt(1, 21) }, attribute + discipline, if (focus) discipline else 0, difficulty)

/** Challenge dice of the first edition: 1, 2, nothing, nothing, 1 with an effect, 1 with an effect. */
data class Challenge(val faces: List<Int>) { val total = faces.sumOf { when (it) { 2 -> 2; 1, 5, 6 -> 1; else -> 0 }.toInt() }; val effects = faces.count { it >= 5 } }
fun rollChallenge(count: Int, r: Random = Random) = Challenge(List(count) { r.nextInt(1, 7) })
