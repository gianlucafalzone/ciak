package app.ciak

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Le persone vere dei disegni dei movimenti: immagini fatte prima in Blender con una persona di MakeHuman (CC0), ferma,
 * mentre cammina e mentre corre (gli script sono in tools/persona). Non da tutti i lati alla stessa distanza, ma lungo i
 * percorsi che la camera fa davvero nei movimenti ([needed]): così sono fittissime dove servono. In assets/persona ci
 * sono più gruppi, uno per grandezza ([Tier]), più «f» e «e», il viso e l'occhio da vicinissimo. Per ogni gruppo un
 * indice (<gruppo>.txt) e le immagini ritagliate attorno alla persona.
 *
 * Qui niente Android: leggere l'indice e scegliere l'immagine giusta, così si prova nei test.
 */
object People {
    /** Quante immagini fa un ciclo di due passi: abbastanza perché il passo scorra come in un film, senza scatti. */
    const val WALK = 36
    const val RUN = 24

    /** Ogni quanti gradi c'è un'immagine lungo i percorsi della camera: attorno alla persona e in altezza. */
    const val AZ_STEP = 2
    const val EL_STEP = 3

    /** Gli occhi della persona di Blender sono a questa altezza (m): la si scala perché stiano dove li cercano i movimenti. */
    const val MODEL_EYE = 1.7107

    /** Dove i movimenti cercano gli occhi di una persona alta 1,75 m, ferma e girata verso -y. */
    val EYE = P3(0.029, -0.142, 1.613)

    /** Un gruppo di immagini: di chi ([main] il soggetto, se no le altre persone) e fino a quanti pixel per metro basta. */
    enum class Tier(val group: String, val main: Boolean, val upTo: Double) {
        FAR("m", true, 334.0), CLOSE("l", true, 667.0), CLOSEST("n", true, 1e9), OTHERS("c", false, 167.0), OTHERS_CLOSE("d", false, 1e9)
    }

    /**
     * Un'immagine: la [pose], l'elevazione [el] e il lato [az] della camera (gradi, 0 di fronte, 90 alla sua sinistra);
     * il ritaglio ([x], [y], [w], [h]) nell'immagine intera, dove cade lì il punto per terra sotto la persona ([ax], [ay])
     * e quanti pixel fa un metro ([pxPerM]).
     */
    class Sprite(val group: String, val pose: String, val el: Int, val az: Int, val x: Int, val y: Int, val w: Int, val h: Int,
                 val ax: Float, val ay: Float, val pxPerM: Double) {
        val file get() = "persona/$group/${pose}_e${el}_a$az.webp"
    }

    /** Le immagini di una persona, per posa. */
    class Group(val sprites: Map<String, List<Sprite>>) {
        val all get() = sprites.values.flatten()
    }

    /** Dagli indici dei gruppi di una persona (uno o più) a tutte le sue immagini. */
    fun parse(vararg texts: String): Group? {
        val all = ArrayList<Sprite>()
        for (text in texts) {
            var name = ""
            var pxPerM = 0.0
            for (line in text.lines()) {
                val p = line.trim().split(" ")
                if (p.size == 6 && p[0] == "SET") {
                    name = p[1]
                    pxPerM = p[4].toDouble()
                } else if (p.size == 9) all += Sprite(name, p[0], p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(),
                    p[5].toInt(), p[6].toInt(), p[7].toFloat(), p[8].toFloat(), pxPerM)
            }
        }
        return if (all.isEmpty()) null else Group(all.groupBy { it.pose })
    }

    /**
     * La posa: ferma, o il passo della camminata o della corsa a [phase] (0–1, un ciclo di due passi). Partendo e
     * arrivando il passo è più corto: «walk07x3» è la camminata al 30%, «walk07» quella piena.
     */
    fun pose(amount: Double, running: Boolean, phase: Double): String {
        val level = Math.round(amount * 10).toInt().coerceIn(0, 10)
        if (level == 0) return "stand"
        val frames = if (running) RUN else WALK
        val i = (floor((phase - floor(phase)) * frames).toInt()).coerceIn(0, frames - 1)
        return (if (running) "run" else "walk") + i.toString().padStart(2, '0') + (if (level < 10) "x$level" else "")
    }

    /** Quanto è alta la persona dei disegni rispetto a quella di Blender. */
    fun scale(t: Thing) = t.height / 1.75 * EYE.z / MODEL_EYE

    /**
     * Da che lato (gradi, 0 di fronte, 90 alla sua sinistra) e da quanto in alto la camera in [from] guarda [t]: verso il
     * punto del corpo all'altezza della camera, perché da vicino al viso conta il viso, non i piedi.
     */
    fun seen(from: P3, t: Thing): Pair<Double, Double> {
        val k = scale(t)
        val d = from - t.at
        val az = Math.toDegrees(atan2(-d.dot(P3(cos(t.facing), -sin(t.facing))), d.dot(P3(sin(t.facing), cos(t.facing)))))
        val aim = d.z.coerceIn(0.4 * k, MODEL_EYE * k)
        return az to Math.toDegrees(atan2(d.z - aim, hypot(d.x, d.y)))
    }

    /** Quanto sono lontane, in gradi, l'immagine [s] e la vista da [el] e [az]: dall'alto girare attorno conta meno. */
    fun distance(s: Sprite, el: Double, az: Double): Double {
        val turn = abs(((s.az - az) % 360 + 540) % 360 - 180)
        return hypot(turn * cos(Math.toRadians(min(abs(el), 80.0))), s.el - el)
    }

    /** Le immagini di [pose]; se il gruppo non ce l'ha, quelle del passo pieno o della persona ferma. */
    private fun views(group: Group, pose: String): List<Sprite> =
        (group.sprites[pose] ?: group.sprites[pose.substringBefore('x')] ?: group.sprites["stand"]).orEmpty()

    /**
     * L'immagine più vicina a come la camera vede la persona. Una sola: due sfumate insieme fanno vedere braccia e gambe
     * doppie, perché da due lati diversi non cadono negli stessi punti.
     */
    fun nearest(group: Group, pose: String, el: Double, az: Double): Sprite? = views(group, pose).minByOrNull { distance(it, el, az) }

    /** Le [n] immagini accanto a [s] (lo stesso gruppo e la stessa posa), la più vicina prima. */
    fun around(group: Group, s: Sprite, n: Int): List<Sprite> =
        (views(group, s.pose) - s).sortedBy { distance(it, s.el.toDouble(), s.az.toDouble()) }.take(n)

    /** Come cammina una persona adesso: quanto (0 ferma, 1 il passo pieno), se corre, e quanti metri fa ogni due passi. */
    class Gait(val amount: Double, val running: Boolean, val stride: Double, private val steps: Double? = null) {
        /** Il punto del ciclo dei passi: segue la strada fatta (o [steps], per chi gira gli angoli), così i piedi non scivolano. */
        fun phase(t: Thing) = steps ?: t.at.dot(P3(sin(t.facing), cos(t.facing))) / stride
        fun pose(t: Thing) = pose(amount, running, phase(t))
    }

    /** Il passo di chi si muove in [move]: il soggetto (-1) e le persone di [Move.crowd], per posto nell'elenco. */
    class Gaits(private val move: Move) {
        private fun walker(i: Int, s: Double): Thing? = if (i < 0) move.subject(s) else move.crowd(s).getOrNull(i)

        private fun walked(i: Int, a: Double, b: Double): Double {
            val from = walker(i, a) ?: return 0.0
            val to = walker(i, b) ?: return 0.0
            return (to.at - from.at).length()
        }

        /** La velocità più alta di ognuno (m/s): decide se cammina o corre, e la lunghezza del passo. */
        private val tops: Map<Int, Double> by lazy {
            (listOf(-1) + move.crowd(0.0).indices).associateWith { i -> (0 until 50).maxOf { walked(i, it / 50.0, (it + 1) / 50.0) * 50 }.coerceAtMost(15.0) * FASTEST }
        }

        /** Il passo di ognuno a [s]: dalla velocità vera, che sale alla partenza e scende all'arrivo. */
        fun at(s: Double): Map<Thing, Gait> {
            val rate = rate(Moves.cycleAt(s))
            val result = HashMap<Thing, Gait>()
            for ((i, top) in tops) {
                val who = walker(i, s) ?: continue
                val running = top > 3.4
                val a = (s - 0.004).coerceAtLeast(0.0)
                val b = (s + 0.004).coerceAtMost(1.0)
                val amount = if (who.walking) (walked(i, a, b) / (b - a) * rate / (if (running) 4.0 else 1.4)).coerceIn(0.0, 1.0) else 0.0
                val stride = (if (running) (top * 0.42).coerceIn(2.0, 3.2) else (top * 0.65).coerceIn(1.25, 1.7)) * who.height / 1.75
                result[who] = Gait(amount, running, stride)
            }
            return result
        }
    }

    /** Quanto movimento passa al secondo al punto [t] del giro (0–1). */
    fun rate(t: Double) = (Moves.progress(t + 0.002) - Moves.progress(t - 0.002)) / 0.004 / (Moves.CYCLE / 1000.0)

    private val FASTEST by lazy { (0 until 1000).maxOf { rate(it / 1000.0) } }

    /** Una vista della persona: la posa, da quanto in alto e da che lato. */
    data class View(val pose: String, val el: Int, val az: Int)

    /**
     * Le immagini che servono ai movimenti, per gruppo: seguendo la camera di ognuno, le pose e i lati come li vede
     * davvero su un disegno largo mille pixel. Da qui le fa Blender (tools/persona); un test controlla che ci siano tutte.
     */
    fun needed(): Map<Tier, Set<View>> {
        val sizes = HashMap<Pair<Boolean, View>, Double>()
        val w = 1000.0
        for (move in Moves.ALL) {
            val gaits = Gaits(move)
            for (i in 0..2000) {
                val s = i / 2000.0
                val pose = move.pose(s)
                val now = gaits.at(s)
                for (t in move.things(s)) {
                    if (t.kind != Thing.Kind.SUBJECT && t.kind != Thing.Kind.PERSON) continue
                    val k = scale(t)
                    val points = listOf(0.0, 0.9, 1.75).mapNotNull { Sight.project(pose, t.at + P3(0.0, 0.0, it * k), move.mmAt(s), w, w * 9 / 16) }
                    // mai nell'inquadratura (con un margine largo, per il tremolio e il rollio)
                    if (points.none { abs(it[0] - w / 2) < w * 0.8 && abs(it[1] - w * 9 / 32) < w * 0.8 }) continue
                    val size = Sight.focal(move.mmAt(s), w) / points.minOf { it[2] } * k
                    // chi si vede piccolo cambia meno da un lato all'altro
                    val coarse = if (size < 100) 3 else 1
                    val (az, el) = seen(pose.at, t)
                    val view = View((now[t] ?: Gait(0.0, false, 1.4)).pose(t), near(el, EL_STEP * coarse), Math.floorMod(near(az, AZ_STEP * coarse), 360))
                    sizes.merge((t.kind == Thing.Kind.SUBJECT) to view, size, ::maxOf)
                }
            }
        }
        return sizes.entries.groupBy({ (key, size) -> Tier.entries.first { it.main == key.first && size <= it.upTo } }, { it.key.second }).mapValues { it.value.toSet() }
    }

    /** I passanti: una donna e due uomini, un gruppo di immagini per ognuno ([Thing.tone] dice quale, da 1). */
    val PASSERS = listOf("p", "q", "v")

    /**
     * Le immagini di un passante. Gira tutto attorno alla scena, quindi si vede da ogni lato, ma sempre piccolo e lontano:
     * una ogni 20° attorno e ogni 30° in altezza, 18 per ciclo di due passi da terra e 9 dall'alto.
     */
    fun passerViews(): Set<View> = listOf(0 to 2, 30 to 4, 60 to 4).flatMap { (el, step) ->
        (0 until WALK step step).flatMap { i -> (0 until 360 step 20).map { View("walk" + i.toString().padStart(2, '0'), el, it) } }
    }.toSet()

    /** L'immagine di un passante [t] visto da [from], fra quelle di [group]. */
    fun passer(group: Group, from: P3, t: Thing, gait: Gait): Sprite? {
        val (az, el) = seen(from, t)
        val step = if (el < 15) 2 else 4
        val i = (floor((gait.phase(t) - floor(gait.phase(t))) * WALK).toInt()).coerceIn(0, WALK - 1) / step * step
        return nearest(group, "walk" + i.toString().padStart(2, '0'), el, az)
    }

    private fun near(v: Double, step: Int) = (Math.round(v / step) * step).toInt()

    /**
     * Dove cade nell'immagine ritagliata [s] (pixel, x da sinistra e y dall'alto) il punto [p] della persona di Blender
     * (metri: x alla sua destra, y davanti a lei, z in alto, i piedi in 0). Le immagini sono
     * fatte con la camera ortografica dal lato [Sprite.az] e dall'alto di [Sprite.el]: a destra nell'immagine va verso
     * la sinistra della persona quando la camera le sta davanti.
     */
    fun at(s: Sprite, p: P3): DoubleArray =
        doubleArrayOf(s.ax + p.dot(across(s)) * s.pxPerM - s.x, s.ay - p.dot(upward(s)) * s.pxPerM - s.y)

    /** Verso destra nell'immagine [s], come punto della persona (orizzontale, lungo 1). */
    fun across(s: Sprite): P3 {
        val a = Math.toRadians(s.az.toDouble())
        return P3(-cos(a), -sin(a), 0.0)
    }

    /** Verso l'alto nell'immagine [s], come punto della persona (lungo 1): dall'alto a piombo è orizzontale. */
    fun upward(s: Sprite): P3 {
        val a = Math.toRadians(s.az.toDouble())
        val e = Math.toRadians(minOf(s.el.toDouble(), 89.9))
        return P3(sin(a) * sin(e), -cos(a) * sin(e), cos(e))
    }
}
