package app.ciak

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Le luci della città nei disegni dei movimenti: quali finestre sono accese, le stelle e cosa copre una luce. */
object Night {
    /** Di quante finestre su cento la luce è accesa: di notte di più che all'alba e al tramonto. */
    fun share(light: Daylight) = when (light) { Daylight.NIGHT -> 48; Daylight.SUNSET -> 32; Daylight.DAWN -> 22; Daylight.DAY -> 0 }

    /** La finestra [col] del piano [floor] della casa [seed]: 0 spenta, 1 luce calda, 2 luce fredda. Sempre la stessa. */
    fun window(seed: Int, floor: Int, col: Int, light: Daylight): Int {
        var h = seed * 73856093 xor (floor + 3) * 19349663 xor (col + 5) * 83492791
        h = h xor (h ushr 13)
        h *= 0x5bd1e995
        h = h xor (h ushr 15)
        val roll = Math.floorMod(h, 100)
        // chi è acceso all'alba lo è anche al tramonto e di notte
        if (roll >= share(light)) return 0
        return if (Math.floorMod(h ushr 8, 6) == 0) 2 else 1
    }

    /** Le stelle: la direzione (lunga 1) e quanto brillano (0–1). */
    val stars: List<Pair<P3, Double>> by lazy {
        val random = java.util.Random(5)
        List(420) {
            val a = random.nextDouble() * 2 * PI
            val e = Math.toRadians(4.0 + random.nextDouble() * random.nextDouble() * 70)
            P3(sin(a) * cos(e), cos(a) * cos(e), sin(e)) to random.nextDouble()
        }
    }

    /** Il riquadro sullo schermo di una cosa solida, a [depth] metri. */
    class Cover(val left: Double, val top: Double, val right: Double, val bottom: Double, val depth: Double)

    /** La luce in ([x], [y]), a [depth] metri, è dietro a qualcosa? Allora non fa bagliore nell'obiettivo. */
    fun hidden(x: Double, y: Double, depth: Double, covers: List<Cover>) =
        covers.any { it.depth < depth - 0.8 && x > it.left && x < it.right && y > it.top && y < it.bottom }
}
