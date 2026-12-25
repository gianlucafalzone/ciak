package app.ciak

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Il volo di un [Flight] nel disegno: parte da [from] (metri, col soggetto nell'origine) con la camera inclinata di [pitch] e
 * girata di [yaw] gradi. [secs]: quanto durano i pezzi, uno per uno. [aim]: la camera resta puntata sul soggetto (chi vola lo
 * tiene al centro con le levette, o ci pensa il drone). [speed]: metri al secondo con la levetta destra tutta spinta.
 * [legs]: cosa fa il drone quando vola da solo. [start]: dove metterlo, a parole, se non basta quello che si calcola.
 */
class Course(val from: P3, val secs: List<Double>, val pitch: Double = -6.0, val yaw: Double = 0.0, val aim: Boolean = false,
           val speed: Double = 6.0, val who: Who = Who.PERSON, val at: P3 = P3(0.0, 0.0), val legs: List<Leg> = emptyList(),
           val start: String? = null, val plan: Diagram = Diagram.SIDE, val extras: List<Thing> = emptyList(), val zooming: Boolean = false) {
    /** Chi si riprende: una persona ferma, un'auto che va (e il drone con lei), il monumento. */
    enum class Who { PERSON, CAR, MONUMENT }
}

/**
 * Un volo, calcolato: le levette spingono il drone istante per istante, come quello vero, così le mani e l'immagine del disegno
 * vanno insieme per forza. Le levette si spingono e si lasciano piano, in [RAMP] secondi.
 */
class Flown(val flight: Flight) {
    companion object {
        const val RAMP = 0.9
        /** Prima di partire (inquadri, premi REC, conti fino a 3) e dopo (ti fermi, conti, REC), in secondi. */
        const val BEFORE = 2.8
        const val AFTER = 2.6
        /** Quanto corre il drone in su e in giù rispetto ad avanti; quanto gira e quanto si inclina la camera (radianti al secondo). */
        private const val CLIMB = 0.5
        private const val TURN = 1.0
        private const val TILT = 0.7
        private const val STEP = 0.02
        private const val DOWN = -89.7
    }

    private val course = flight.course
    /** I pezzi come vola il drone: quelli delle levette, o quelli che fa da solo. */
    val legs = course.legs.ifEmpty { flight.legs }
    private val ends = legs.indices.map { i -> course.secs.take(i + 1).sum() }
    /** Quanto dura il movimento, in secondi. */
    val seconds = ends.last() + RAMP

    val clock = (BEFORE + seconds + AFTER).let { Clock((it * 1000).toLong(), BEFORE / it, (BEFORE + seconds) / it, even = true) }

    /** Il pezzo di volo al secondo [t]. */
    fun leg(t: Double) = ends.indexOfFirst { t < it }.let { if (it < 0) legs.lastIndex else it }

    /** Le levette al secondo [t]; [fly]: come se le muovesse qualcuno anche quando il drone fa da solo. */
    fun sticks(t: Double, fly: Boolean = false): Sticks {
        val all = if (fly) legs else flight.legs
        // la media di dove sono state nell'ultimo momento: partono, passano dall'una all'altra e tornano al centro piano
        var sum = Sticks()
        for ((i, leg) in all.withIndex()) {
            val from = if (i == 0) 0.0 else ends[i - 1]
            val part = (minOf(t, ends[i]) - maxOf(t - RAMP, from)).coerceAtLeast(0.0) / RAMP
            if (part > 0) sum += (if (fly) leg.fly else leg.sticks) * part
        }
        return sum
    }

    private class State(val at: P3, val yaw: Double, val pitch: Double, val roll: Double, val mm: Double, val road: Double)

    private fun car(y: Double) = Moves.carAt(y)
    private val target: P3 get() = if (course.who == Course.Who.MONUMENT) Moves.monument.at + P3(0.0, 0.0, 7.0) else course.at + P3(0.0, 0.0, 1.0)

    private val states: List<State> by lazy {
        var at = course.from
        var yaw = Math.toRadians(course.yaw)
        var pitch = Math.toRadians(course.pitch)
        var roll = 0.0
        var road = ROAD
        val riding = course.who == Course.Who.CAR
        val reach = (course.from - target).length()
        val out = ArrayList<State>()
        for (i in 0..(seconds / STEP).roundToInt()) {
            val s = sticks(i * STEP, fly = true)
            if (riding) {
                // accanto all'auto, che va alla sua velocità: chi vola fa lo stesso
                val go = if (abs(s.side) > abs(s.ahead)) abs(s.side) else abs(s.ahead)
                if (i > 0) road += go * course.speed * STEP
                val c = car(road)
                val h = c.facing
                at = c.at + P3(cos(h), -sin(h)) * course.from.x + P3(sin(h), cos(h)) * course.from.y + P3(0.0, 0.0, course.from.z)
                val look = Pose.look(at, c.at + P3(0.0, 0.0, 0.8))
                yaw = if (i == 0) look.yaw else yaw + Math.IEEEremainder(look.yaw - yaw, 2 * PI)
                pitch = look.pitch
            } else {
                if (i > 0) {
                    at += P3(sin(yaw), cos(yaw)) * (s.ahead * course.speed * STEP) + P3(cos(yaw), -sin(yaw)) * (s.side * course.speed * STEP) +
                        P3(0.0, 0.0, s.up * course.speed * CLIMB * STEP)
                    yaw += s.turn * TURN * STEP
                    pitch = (pitch + s.tilt * TILT * STEP).coerceIn(Math.toRadians(DOWN), Math.toRadians(20.0))
                    roll += s.roll * TILT * STEP
                }
                if (course.aim) {
                    val d = target - at
                    if (hypot(d.x, d.y) > 0.3) yaw += Math.IEEEremainder(atan2(d.x, d.y) - yaw, 2 * PI)
                    pitch = atan2(d.z, hypot(d.x, d.y)).coerceAtLeast(Math.toRadians(DOWN))
                }
            }
            val mm = if (course.zooming) MM * (at - target).length() / reach else MM
            out.add(State(at, yaw, pitch, roll, mm, road))
        }
        out
    }

    private fun <T> near(s: Double, f: (State, State, Double) -> T): T {
        val x = s.coerceIn(0.0, 1.0) * (states.size - 1)
        val i = x.toInt().coerceAtMost(states.size - 2)
        return f(states[i], states[i + 1], x - i)
    }

    fun pose(s: Double): Pose = near(s) { a, b, k ->
        fun mix(p: Double, q: Double) = p + (q - p) * k
        Pose(a.at + (b.at - a.at) * k, mix(a.yaw, b.yaw), mix(a.pitch, b.pitch), mix(a.roll, b.roll))
    }

    fun mm(s: Double) = near(s) { a, b, k -> a.mm + (b.mm - a.mm) * k }

    private val person = Thing(Thing.Kind.SUBJECT, course.at, 1.75, 0.5)
    fun subject(s: Double): Thing = when (course.who) {
        Course.Who.PERSON -> person
        Course.Who.CAR -> car(near(s) { a, b, k -> a.road + (b.road - a.road) * k })
        Course.Who.MONUMENT -> Moves.monument
    }

    private val timelapse get() = flight.id == "hyper" || flight.id == "hyper-waypoint"

    /** Lo stesso volo come movimento, per disegnarlo. */
    val move: Move = Move("volo-${flight.id}", flight.name, flight.effect, Part.HEIGHT, flight.effect, "", NONE, NONE, emptyList(), emptyList(),
        mm = MM, diagram = course.plan, aperture = 11.0, zoom = if (course.zooming) ::mm else null, clock = clock, flown = true,
        extras = course.extras + if (course.who == Course.Who.CAR) Moves.countryside else emptyList(),
        // l'hyperlapse del drone è fatto di foto col tempo lungo, come quello con la Sony
        photos = if (timelapse) Moves.PHOTOS else 0, exposure = if (timelapse) Moves.PHOTO_EXPOSURE else 0.0, subject = ::subject, pose = ::pose)
}

/** La camera del Mini 5 Pro: 24 mm. */
private const val MM = 24.0
/** Da dove parte l'auto sulla strada di campagna. */
private const val ROAD = -10.0
private val NONE = Way(Level.EASY, emptyList())
