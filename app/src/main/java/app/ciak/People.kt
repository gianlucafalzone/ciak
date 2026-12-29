package app.ciak

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Le persone vere dei disegni dei movimenti: immagini fatte prima in Blender con una persona di MakeHuman (CC0), ferma,
 * mentre cammina e mentre corre (gli script sono in tools/persona). Non da tutti i lati alla stessa distanza, ma lungo i
 * percorsi che la camera fa davvero nei movimenti ([needed]): così sono fittissime dove servono. In assets/persona ci
 * sono più gruppi, uno per grandezza ([Tier]), più «f» e «e», il viso e l'occhio da vicinissimo. Il soggetto può essere
 * l'uomo o la donna coi capelli lunghi ([Model]): lei ha gli stessi gruppi con una «w» davanti. Per ogni gruppo un
 * indice (<gruppo>.txt) e le immagini ritagliate attorno alla persona.
 *
 * Qui niente Android: leggere l'indice e scegliere l'immagine giusta, così si prova nei test.
 */
object People {
    /** Quante immagini fa un ciclo di due passi: più di quante ne mostra lo schermo, così il passo scorre senza scatti. */
    const val WALK = 72
    const val RUN = 24

    /** In quanti gradini cresce il passo, da fermo a pieno: la camminata più fitta. */
    const val WALK_LEVELS = 20
    const val RUN_LEVELS = 10

    /** Quanti metri fa la persona di Blender in un ciclo di due passi pieni (tools/persona/gait.py): i passanti, e tutti gli altri. */
    private val STRIDES = listOf(1.325, 1.501, 1.501)
    private const val STRIDE = 1.501

    /** Quanti metri fa [t] in un ciclo di due passi pieni: proprio quelli delle immagini, così il piede a terra non scivola. */
    fun stride(t: Thing) = (if (t.tone > 0) STRIDES[t.tone - 1] else STRIDE) * scale(t)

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
     * Il battito di ciglia nello zoom nell'occhio: in quanti gradini scende la palpebra (le immagini «blink1»…«blink10»,
     * tools/persona/battito.py), a che punto del giro comincia (la camera è già ferma sull'occhio) e quanto dura.
     */
    const val BLINK_STEPS = 10
    const val BLINK_AT = 0.85
    const val BLINK_MS = 430.0

    /**
     * Quanto è chiusa la palpebra (0 aperta, [BLINK_STEPS] chiusa) a [ms] dall'inizio del battito: come quello vero, chiude
     * in fretta, resta chiusa un attimo e riapre più piano.
     */
    fun blink(ms: Double): Int {
        val closed = when {
            ms <= 0 || ms >= BLINK_MS -> 0.0
            ms < 130 -> (ms / 130).let { it * it * (3 - 2 * it) }
            ms < 180 -> 1.0
            else -> ((BLINK_MS - ms) / (BLINK_MS - 180)).let { it * it }
        }
        return Math.round(closed * BLINK_STEPS).toInt()
    }

    /**
     * Chi fa il soggetto. La donna di Blender ha gli occhi alla stessa altezza e fa passi lunghi uguali: le viste che
     * servono sono le stesse, e i suoi gruppi hanno il nome con [prefix] davanti.
     */
    enum class Model(val label: String, val prefix: String) {
        MAN("Uomo", ""), WOMAN("Donna", "w");

        /** Il gruppo di immagini di [tier]: solo il soggetto cambia, le altre persone restano quelle. */
        fun group(tier: Tier) = if (tier.main) prefix + tier.group else tier.group

        /** Il viso e l'occhio da vicinissimo. */
        val details get() = listOf(prefix + "f", prefix + "e")

        /** L'indice dei pezzi della palpebra che scende, da disegnare sopra l'occhio. */
        val lids get() = prefix + "e_blink"

        /**
         * La figura intera di fronte presa dalla stessa foto del viso e dell'occhio, o null se non c'è: la donna la usa
         * nei movimenti che la vedono sempre di fronte ([frontal]), così avvicinandosi è sempre la stessa persona.
         */
        val portrait get() = if (this == WOMAN) "wr" else null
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
     * arrivando il passo è più corto: «walk07x3» è la camminata a 3 ventesimi, «walk07» quella piena.
     */
    fun pose(amount: Double, running: Boolean, phase: Double): String {
        val levels = if (running) RUN_LEVELS else WALK_LEVELS
        val level = Math.round(amount * levels).toInt().coerceIn(0, levels)
        if (level == 0) return "stand"
        val frames = if (running) RUN else WALK
        val i = (floor((phase - floor(phase)) * frames).toInt()).coerceIn(0, frames - 1)
        return (if (running) "run" else "walk") + i.toString().padStart(2, '0') + (if (level < levels) "x$level" else "")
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

    /** La camera di [move] vede il soggetto sempre fermo, di fronte e ad altezza occhi: non serve nessun altro lato. */
    fun frontal(move: Move): Boolean = (0..100).all { i ->
        val t = move.subject(i / 100.0)
        val (az, el) = seen(move.pose(i / 100.0).at, t)
        !t.walking && abs(az) < AZ_STEP / 2.0 && abs(el) < EL_STEP / 2.0
    }

    /** Quanto sono lontane, in gradi, l'immagine [s] e la vista da [el] e [az]: dall'alto girare attorno conta meno. */
    fun distance(s: Sprite, el: Double, az: Double): Double {
        val turn = abs(((s.az - az) % 360 + 540) % 360 - 180)
        return hypot(turn * cos(Math.toRadians(min(abs(el), 80.0))), s.el - el)
    }

    /** Le immagini di [pose]; se il gruppo non ce l'ha, quelle del passo più simile o della persona ferma. */
    private fun views(group: Group, pose: String): List<Sprite> =
        (group.sprites[pose] ?: similar(pose).firstNotNullOfOrNull { group.sprites[it] } ?: group.sprites["stand"]).orEmpty()

    /** Le pose accanto a [pose], la più simile prima: un gradino di ampiezza o un'immagine del ciclo in più o in meno; poi il passo pieno. */
    fun similar(pose: String): List<String> {
        if (pose == "stand") return emptyList()
        val name = pose.take(if (pose.startsWith("run")) 3 else 4)
        val frames = if (name == "run") RUN else WALK
        val levels = if (name == "run") RUN_LEVELS else WALK_LEVELS
        val frame = pose.drop(name.length).substringBefore('x').toInt()
        val level = pose.substringAfter('x', "$levels").toInt()
        val near = listOf(0 to -1, 0 to 1, -1 to 0, 1 to 0, -1 to -1, -1 to 1, 1 to -1, 1 to 1, 0 to -2, 0 to 2, -2 to 0, 2 to 0)
        return near.filter { (_, l) -> level + l in 1..levels }.map { (f, l) ->
            name + Math.floorMod(frame + f, frames).toString().padStart(2, '0') + (if (level + l < levels) "x${level + l}" else "")
        } + pose.substringBefore('x')
    }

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
        /** Il punto del ciclo dei passi: segue la strada fatta (o [steps], per chi gira gli angoli e per chi parte e arriva), così i piedi non scivolano. */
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

        private val fastest by lazy { (0 until 1000).maxOf { move.clock.rate(it / 1000.0) } }

        /** La velocità più alta di ognuno (m/s): decide se cammina o corre, e la lunghezza del passo. */
        private val tops: Map<Int, Double> by lazy {
            (listOf(-1) + move.crowd(0.0).indices).associateWith { i -> (0 until 50).maxOf { walked(i, it / 50.0, (it + 1) / 50.0) * 50 }.coerceAtMost(15.0) * fastest }
        }

        /** Quanto è ampio il passo di chi cammina a [speed] m/s: andando più piano si accorcia e insieme rallenta, come fa chiunque. */
        private fun reach(speed: Double) = sqrt((speed / FULL).coerceIn(0.0, 1.0))

        /** Quanto va veloce ognuno a [s], nel tempo vero (m/s). */
        private fun speed(i: Int, s: Double): Double {
            val a = (s - 0.004).coerceAtLeast(0.0)
            val b = (s + 0.004).coerceAtMost(1.0)
            return walked(i, a, b) / (b - a) * move.clock.let { it.rate(it.cycleAt(s)) }
        }

        /**
         * I passi fatti da chi cammina, a ogni centesimo di [STEPS]: la strada divisa per il passo di quel momento, che
         * alla partenza e all'arrivo è corto. Così il piede a terra resta fermo anche lì. Si parte con le gambe vicine.
         */
        private val steps: Map<Int, DoubleArray> by lazy {
            tops.filterValues { it <= RUNNING }.mapValues { (i, _) ->
                val done = DoubleArray(STEPS + 1)
                done[0] = 0.28
                for (n in 0 until STEPS) {
                    val stride = walker(i, 0.0)?.let { stride(it) } ?: STRIDE
                    done[n + 1] = done[n] + walked(i, n / STEPS.toDouble(), (n + 1) / STEPS.toDouble()) / (stride * reach(speed(i, (n + 0.5) / STEPS)).coerceAtLeast(0.05))
                }
                done
            }
        }

        private fun stepsAt(i: Int, s: Double): Double? {
            val done = steps[i] ?: return null
            val x = s.coerceIn(0.0, 1.0) * STEPS
            val n = x.toInt().coerceAtMost(STEPS - 1)
            return done[n] + (done[n + 1] - done[n]) * (x - n)
        }

        /** Il passo di ognuno a [s]: dalla velocità vera, che sale alla partenza e scende all'arrivo. */
        fun at(s: Double): Map<Thing, Gait> {
            val result = HashMap<Thing, Gait>()
            for ((i, top) in tops) {
                val who = walker(i, s) ?: continue
                val running = top > RUNNING
                val amount = if (!who.walking) 0.0 else speed(i, s).let { if (running) (it / 4.0).coerceIn(0.0, 1.0) else reach(it) }
                result[who] = if (running) Gait(amount, true, (top * 0.42).coerceIn(2.0, 3.2) * who.height / 1.75)
                    else Gait(amount, false, stride(who), stepsAt(i, s))
            }
            return result
        }
    }

    /** Più veloce di così (m/s) si corre; e la velocità a cui il passo della camminata è pieno. */
    private const val RUNNING = 3.4
    private const val FULL = 1.3
    private const val STEPS = 500

    /** Una vista della persona: la posa, da quanto in alto e da che lato. */
    data class View(val pose: String, val el: Int, val az: Int)

    /**
     * Le immagini che servono ai movimenti, per gruppo: seguendo la camera di ognuno, le pose e i lati come li vede
     * davvero su un disegno largo mille pixel. Da qui le fa Blender (tools/persona); un test controlla che ci siano tutte.
     */
    fun needed(): Map<Tier, Set<View>> {
        val sizes = HashMap<Pair<Boolean, View>, Double>()
        val w = 1000.0
        for (move in Moves.ALL + Flights.moves) {
            val gaits = Gaits(move)
            for (i in 0..5000) {
                val s = i / 5000.0
                val pose = move.pose(s)
                val now = gaits.at(s)
                for (t in move.things(s)) {
                    if (t.kind != Thing.Kind.SUBJECT && t.kind != Thing.Kind.PERSON) continue
                    val k = scale(t)
                    val points = listOf(0.0, 0.9, 1.75).mapNotNull { Sight.project(pose, t.at + P3(0.0, 0.0, it * k), move.mmAt(s), w, w * 9 / 16) }
                    // mai nell'inquadratura (con un margine largo, per il tremolio e il rollio)
                    if (points.none { abs(it[0] - w / 2) < w * 0.8 && abs(it[1] - w * 9 / 32) < w * 0.8 }) continue
                    // sulla Snorricam la vita è vicina ma sta in basso, quasi fuori: conta quanto è grande il viso
                    val depth = if (move.id != "snorricam") points.minOf { it[2] }
                        else Sight.local(pose, t.at + P3(0.0, 0.0, 1.6 * k)).z
                    val size = Sight.focal(move.mmAt(s), w) / depth * k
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
     * una ogni 20° attorno e ogni 30° in altezza, 36 per ciclo di due passi da terra, 18 e 9 dall'alto.
     */
    fun passerViews(): Set<View> = listOf(0 to 2, 30 to 4, 60 to 8).flatMap { (el, step) ->
        (0 until WALK step step).flatMap { i -> (0 until 360 step 20).map { View("walk" + i.toString().padStart(2, '0'), el, it) } }
    }.toSet()

    /** L'immagine di un passante [t] visto da [from], fra quelle di [group]. */
    fun passer(group: Group, from: P3, t: Thing, gait: Gait): Sprite? {
        val (az, el) = seen(from, t)
        val step = if (el < 15) 2 else if (el < 45) 4 else 8
        val i = (floor((gait.phase(t) - floor(gait.phase(t))) * WALK).toInt()).coerceIn(0, WALK - 1) / step * step
        return nearest(group, "walk" + i.toString().padStart(2, '0'), el, az)
    }

    /**
     * Stendendo un'immagine su tre punti (in basso, in alto e di fianco al punto di mezzo dell'asse) la trasformazione porta
     * il mezzo dell'immagine a metà fra [bottom] e [top]; guardando molto in su o in giù, però, la camera vede quel punto
     * altrove ([middle]). Il punto di fianco va spostato della stessa differenza, se no la persona viene storta.
     */
    fun level(bottom: Pair<Float, Float>, top: Pair<Float, Float>, side: Pair<Float, Float>, middle: Pair<Float, Float>): Pair<Float, Float> =
        side.first + (bottom.first + top.first) / 2 - middle.first to side.second + (bottom.second + top.second) / 2 - middle.second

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

    /**
     * Il vento sui capelli (corti) della donna: di quanto si sposta nell'immagine (metri, a destra e in giù) il punto
     * che sta a [du] metri a destra e [dv] metri sotto la cima della testa, al secondo [time]. [face] è di quanto il viso
     * sta a destra della cima (di profilo) e [seen] quanto lo si vede (1 di fronte o di lato, 0 da dietro): il viso non si
     * muove. [push] è dove soffia il vento sull'immagine, da -1 (a sinistra) a 1, e anche quanto è forte. La cima si muove
     * appena, le punte di più; dalle spalle in giù niente.
     */
    fun breeze(du: Double, dv: Double, face: Double, seen: Double, push: Double, time: Double): Pair<Double, Double> {
        val high = smooth(-0.03, 0.02, dv) * (1 - smooth(HAIR_END - 0.06, HAIR_END, dv))
        val wide = 1 - smooth(0.17, 0.22, abs(du))
        val skin = smooth(1.0, 1.4, hypot((du - face) / 0.108, (dv - 0.18) / 0.12))
        val weight = high * wide * (1 - seen * (1 - skin)) * (0.3 + 0.7 * smooth(0.02, 0.15, dv))
        if (weight <= 0.0) return 0.0 to 0.0
        val wave = sin(time * 9.0 - dv * 40 + du * 18)
        val flutter = sin(time * 14.0 - dv * 25 - du * 55)
        val strength = abs(push).coerceAtMost(1.0)
        val x = weight * HAIR_SWAY * (push.coerceIn(-1.0, 1.0) * (0.75 + 0.25 * wave) + 0.25 * flutter * (0.4 + 0.6 * strength))
        val y = -weight * HAIR_SWAY * (0.35 * strength + 0.25 * wave * (0.4 + 0.6 * strength))
        return x to y
    }

    /** Quanto si spostano al massimo le punte dei capelli (m), e fin dove arrivano sotto la cima della testa. */
    const val HAIR_SWAY = 0.03
    const val HAIR_END = 0.31

    private fun smooth(from: Double, to: Double, v: Double): Double {
        val t = ((v - from) / (to - from)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }
}
