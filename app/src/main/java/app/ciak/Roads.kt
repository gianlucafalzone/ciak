package app.ciak

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Una linea curva per terra che passa da dei punti, misurata in metri: chi la segue va sempre alla stessa velocità, anche in
 * curva. Se è [closed] gira in tondo e non finisce mai: chi la percorre non compare e non sparisce.
 */
class Track(raw: List<P3>, val closed: Boolean = false) {
    private val n: Int
    private val xs: DoubleArray
    private val ys: DoubleArray
    /** La direzione in ogni punto, senza salti da un giro all'altro. */
    private val turns: DoubleArray
    val length: Double
    private val step: Double

    init {
        val pts = if (closed) raw + raw.first() else raw
        val far = DoubleArray(pts.size)
        for (i in 1 until pts.size) far[i] = far[i - 1] + hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        length = far.last()
        n = (length / STEP).roundToInt().coerceAtLeast(2)
        step = length / n
        xs = DoubleArray(n + 1)
        ys = DoubleArray(n + 1)
        var k = 0
        for (i in 0..n) {
            val d = i * step
            while (k < pts.size - 2 && far[k + 1] < d) k++
            val t = ((d - far[k]) / (far[k + 1] - far[k]).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
            xs[i] = pts[k].x + (pts[k + 1].x - pts[k].x) * t
            ys[i] = pts[k].y + (pts[k + 1].y - pts[k].y) * t
        }
        turns = DoubleArray(n + 1)
        for (i in 0..n) {
            val a = if (closed) Math.floorMod(i - 1, n) else (i - 1).coerceAtLeast(0)
            val b = if (closed) Math.floorMod(i + 1, n) else (i + 1).coerceAtMost(n)
            val h = atan2(xs[b] - xs[a], ys[b] - ys[a])
            turns[i] = if (i == 0) h else turns[i - 1] + Math.IEEEremainder(h - turns[i - 1], 2 * PI)
        }
    }

    /** Dove si è dopo [d] metri, [side] metri più a destra, e verso dove si va; [back] nell'altro senso. */
    fun at(d: Double, back: Boolean = false, side: Double = 0.0): Pair<P3, Double> {
        val from = if (back) -d else d
        val along = (if (closed) from - floor(from / length) * length else from.coerceIn(0.0, length)) / step
        val i = along.toInt().coerceIn(0, n - 1)
        val t = along - i
        val h = turns[i] + (turns[i + 1] - turns[i]) * t + if (back) PI else 0.0
        // prima dell'inizio e dopo la fine va dritta
        val over = if (closed) 0.0 else from - from.coerceIn(0.0, length)
        return P3(xs[i] + (xs[i + 1] - xs[i]) * t + cos(h) * side + sin(h) * over, ys[i] + (ys[i + 1] - ys[i]) * t - sin(h) * side + cos(h) * over) to h
    }

    /** Dopo quanti metri si passa più vicino a [p]. */
    fun near(p: P3): Double {
        var best = 0.0
        var least = Double.MAX_VALUE
        for (i in 0 until n) {
            val dx = xs[i + 1] - xs[i]
            val dy = ys[i + 1] - ys[i]
            val t = (((p.x - xs[i]) * dx + (p.y - ys[i]) * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-12)).coerceIn(0.0, 1.0)
            val gap = hypot(xs[i] + dx * t - p.x, ys[i] + dy * t - p.y)
            if (gap < least) {
                least = gap
                best = (i + t) * step
            }
        }
        return best
    }

    /** Quanto è lontano [p]. */
    fun distance(p: P3): Double = at(near(p)).first.let { hypot(it.x - p.x, it.y - p.y) }

    /** Una linea che corre sempre [side] metri più a destra: una corsia, un marciapiede. */
    fun offset(side: Double) = Track((0 until n + if (closed) 0 else 1).map { at(it * step, side = side).first }, closed)

    private companion object {
        const val STEP = 0.5
    }
}

/**
 * Una strada o un sentiero lungo [track], larga [width]: non è mai perfetta. Ha i bordi irregolari, le toppe, le crepe, i
 * tombini e le macchie ([flaws]), sempre negli stessi posti. All'inizio e alla fine, per [quiet] metri, niente righe: lì si
 * unisce a un'altra. [bays] sono le fermate dell'autobus: dopo quanti metri e da che lato (1 destra, -1 sinistra).
 */
class Road(val track: Track, val width: Double, val kind: Kind, private val seed: Int, val quiet: ClosedFloatingPointRange<Double> = 0.0..track.length,
           val crossings: List<Double> = emptyList(), val bays: List<Pair<Double, Double>> = emptyList()) {
    enum class Kind { PATH, STREET, COUNTRY }

    /** Una fascia per terra: i punti del bordo sinistro e del destro, x e y uno dopo l'altro. */
    class Band(val left: DoubleArray, val right: DoubleArray)

    private val bands = HashMap<String, Band>()

    /** La fascia da [from] a [to] metri a destra del centro, coi bordi che sbandano di [rough] metri. */
    fun band(from: Double, to: Double, rough: Double = 0.0): Band = bands.getOrPut("$from $to $rough") {
        val every = if (rough > 0.0) 0.4 else 1.0
        val count = (track.length / every).roundToInt()
        fun edge(side: Double, n: Int): DoubleArray {
            val xy = DoubleArray((count + if (track.closed) 0 else 1) * 2)
            for (i in 0 until xy.size / 2) {
                val d = track.length * i / count
                val p = track.at(d, side = side + rough * wobble(d, n)).first
                xy[i * 2] = p.x
                xy[i * 2 + 1] = p.y
            }
            return xy
        }
        Band(edge(from, 1), edge(to, 2))
    }

    /** Un numero fra -1 e 1 che cambia piano lungo la strada: onde larghe più altre piccole. Sulle strade chiuse si ricongiunge. */
    private fun wobble(d: Double, n: Int): Double {
        fun wave(size: Double, k: Int): Double {
            val cells = (track.length / size).roundToInt().coerceAtLeast(1)
            val x = d / track.length * cells
            val i = floor(x).toInt()
            val t = (x - i).let { it * it * (3 - 2 * it) }
            val a = chance(i % cells, k)
            val b = chance((i + 1) % cells, k)
            return (a + (b - a) * t) * 2 - 1
        }
        return 0.6 * wave(2.6, n * 10) + 0.4 * wave(0.9, n * 10 + 1)
    }

    /** Un numero a caso fra 0 e 1, ma sempre lo stesso. */
    private fun chance(i: Int, k: Int): Double {
        var x = (seed * 73856093L) xor (i * 19349663L) xor (k * 83492791L)
        x = (x xor (x ushr 13)) * 1274126177L
        x = x xor (x ushr 16)
        return (x and 0xFFFFFF) / 16777215.0
    }

    /** Un difetto per terra: attorno a [at], un contorno (o una linea, le crepe) di punti x e y; [tone] da 0 a 1 per il colore. */
    class Flaw(val kind: Type, val at: P3, val points: List<P3>, val tone: Double) {
        enum class Type { STAIN, PATCH, CRACK, COVER, DRAIN }
    }

    /** Toppe di asfalto più nuovo, crepe, macchie, e in paese tombini e caditoie. Sui sentieri solo macchie: le pozze asciutte. */
    val flaws: List<Flaw> by lazy {
        buildList {
            val half = width / 2
            val every = when (kind) { Kind.PATH -> 2.2; Kind.STREET -> 4.6; Kind.COUNTRY -> 4.0 }
            for (i in 0 until (track.length / every).toInt()) {
                fun c(k: Int) = chance(i, k)
                val d = (i + 0.8 * c(40)) * every
                fun on(along: Double, side: Double) = track.at(d + along, side = side).first
                fun blob(side: Double, long: Double, wide: Double, k: Int) = List(12) { j ->
                    val a = j * PI / 6
                    val r = 0.75 + 0.5 * c(k + j)
                    on(cos(a) * long * r, (side + sin(a) * wide * r).coerceIn(-half + 0.1, half - 0.1))
                }
                val side = (c(41) - 0.5) * (width - 1.2)
                val dice = c(42)
                if (kind == Kind.PATH) {
                    add(Flaw(Flaw.Type.STAIN, on(0.0, side), blob(side, 0.4 + c(43), 0.2 + 0.4 * c(44), 50), c(45)))
                    continue
                }
                when {
                    dice < 0.3 -> {
                        // lo scavo richiuso: un rettangolo un po' storto, ogni tanto da un lato all'altro della strada
                        val across = c(43) < 0.3
                        val long = if (across) 0.35 + 0.3 * c(44) else 0.7 + 1.8 * c(44)
                        val a = if (across) -half + 0.05 else (side - 0.4 - 0.5 * c(46)).coerceAtLeast(-half + 0.05)
                        val b = if (across) half - 0.05 else (side + 0.4 + 0.5 * c(47)).coerceAtMost(half - 0.05)
                        fun j(k: Int) = (c(k) - 0.5) * 0.16
                        add(Flaw(Flaw.Type.PATCH, on(0.0, (a + b) / 2), listOf(on(-long + j(60), a), on(-long + j(61), b), on(long + j(62), b), on(long + j(63), a)), c(45)))
                    }
                    dice < 0.75 -> {
                        // una crepa: va avanti a scatti, di traverso o per il lungo, a volte con un ramo
                        val along = c(43) < 0.55
                        var u = side
                        var v = 0.0
                        val line = ArrayList<P3>()
                        for (j in 0..(8 + (c(44) * 10).toInt())) {
                            line += on(v, u.coerceIn(-half + 0.05, half - 0.05))
                            val go = 0.18 + 0.2 * c(70 + j)
                            val slip = (c(90 + j) - 0.5) * 0.36
                            if (along) { v += go; u += slip } else { u += go * if (side > 0) -1 else 1; v += slip }
                        }
                        add(Flaw(Flaw.Type.CRACK, line[line.size / 2], line, c(45)))
                        val from = line[line.size / 2]
                        if (c(46) < 0.5) add(Flaw(Flaw.Type.CRACK, from, listOf(from, from + P3(0.25 * (c(47) - 0.5), 0.3 * (c(48) - 0.5)), from + P3(0.9 * (c(47) - 0.5), 0.9 * (c(48) - 0.5))), c(45)))
                    }
                    else -> add(Flaw(Flaw.Type.STAIN, on(0.0, side), blob(side, 0.3 + 0.9 * c(43), 0.2 + 0.5 * c(44), 50), c(45)))
                }
                if (kind == Kind.STREET && i % 5 == 2) {
                    val o = (c(49) - 0.5) * 2.4
                    add(Flaw(Flaw.Type.COVER, on(1.6, o), List(14) { j -> on(1.6 + 0.34 * cos(j * PI / 7), o + 0.34 * sin(j * PI / 7)) }, c(45)))
                }
                if (kind == Kind.STREET && i % 4 == 1) for (s in listOf(-1.0, 1.0)) {
                    val o = s * (half - 0.28)
                    add(Flaw(Flaw.Type.DRAIN, on(0.4, o), listOf(on(0.1, o - 0.2), on(0.1, o + 0.2), on(0.7, o + 0.2), on(0.7, o - 0.2)), c(45)))
                }
            }
        }.sortedBy { it.kind }
    }

    /** I pezzi di riga dipinta dopo ogni [every] metri, lunghi [long]: come quelle vere, qualcuno è consumato e più corto. */
    fun dashes(every: Double, long: Double): List<ClosedFloatingPointRange<Double>> = buildList {
        for (i in 0 until (track.length / every).toInt()) {
            val from = i * every + 0.25 * chance(i, 30)
            val to = from + long * (1 - 0.35 * chance(i, 31) * chance(i, 32))
            if (from < quiet.start || to > quiet.endInclusive || crossings.any { abs((from + to) / 2 - it) < 4.5 }) continue
            add(from..to)
        }
    }
    val lines: List<ClosedFloatingPointRange<Double>> by lazy { dashes(6.0, 3.0) }
}
