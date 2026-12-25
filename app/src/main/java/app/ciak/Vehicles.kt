package app.ciak

import kotlin.math.floor

/** La forma di un'auto, in metri: l'abitacolo sta fra [baseFront] e [baseBack], il tetto fra [roofFront] e [roofBack] ad altezza [top]. */
enum class CarShape(val baseFront: Double, val baseBack: Double, val roofFront: Double, val roofBack: Double, val top: Double) {
    SEDAN(1.05, -1.6, 0.3, -0.85, 1.45),
    HATCHBACK(1.05, -2.02, 0.3, -1.65, 1.48),
    SUV(1.1, -2.08, 0.45, -1.92, 1.6);

    companion object {
        /** L'auto delle riprese ([tone] 0) è la berlina; le altre cambiano. */
        fun of(tone: Int) = entries[Math.floorMod(tone, entries.size)]
    }
}

/**
 * Il cammino di un autobus lungo un giro di [length] metri, con le fermate a [stops] metri dall'inizio: frena, sta fermo
 * [DWELL] secondi, riparte piano. Non torna mai indietro, così chi lo segue in ritardo ([at] di prima) si mette in coda dietro di lui.
 */
class Route(val length: Double, stops: List<Double>) {
    private val stops = stops.map { it - floor(it / length) * length }.sorted()
    private val gaps = this.stops.indices.map { i ->
        val next = this.stops[(i + 1) % this.stops.size]
        (next - this.stops[i]).let { if (it <= 0) it + length else it }
    }
    /** Quanto ci mette un giro intero, fermate comprese. */
    val period = gaps.sumOf { DWELL + 2 * RAMP + (it - 2 * BRAKE) / SPEED }

    init {
        require(gaps.all { it >= 2 * BRAKE }) { "fermate troppo vicine" }
    }

    /** I metri fatti a [time] secondi: a 0 è fermo alla prima fermata. */
    fun at(time: Double): Double {
        val laps = floor(time / period)
        var t = time - laps * period
        for ((i, gap) in gaps.withIndex()) {
            val from = stops[i] + laps * length
            if (t < DWELL) return from
            t -= DWELL
            if (t < RAMP) return from + BRAKE * (t / RAMP) * (t / RAMP)
            t -= RAMP
            val cruise = (gap - 2 * BRAKE) / SPEED
            if (t < cruise) return from + BRAKE + SPEED * t
            t -= cruise
            if (t < RAMP) return from + gap - BRAKE * (1 - t / RAMP) * (1 - t / RAMP)
            t -= RAMP
        }
        return stops[0] + (laps + 1) * length
    }

    /** A [time] è fermo a una fermata, con le porte aperte? */
    fun waiting(time: Double): Boolean {
        var t = time - floor(time / period) * period
        for (gap in gaps) {
            if (t < DWELL) return t > 0.6 && t < DWELL - 0.6
            t -= DWELL + 2 * RAMP + (gap - 2 * BRAKE) / SPEED
        }
        return false
    }

    companion object {
        const val SPEED = 7.0
        const val DWELL = 6.0
        /** In quanti metri si ferma e riparte, e in quanti secondi. */
        const val BRAKE = 10.0
        const val RAMP = 2 * BRAKE / SPEED
    }
}
