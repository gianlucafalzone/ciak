package app.ciak

import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Un punto della scena dei disegni, in metri: x a destra, y in avanti, z in alto. */
data class P3(val x: Double, val y: Double, val z: Double = 0.0) {
    operator fun plus(o: P3) = P3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: P3) = P3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = P3(x * k, y * k, z * k)
    fun dot(o: P3) = x * o.x + y * o.y + z * o.z
    fun length() = sqrt(dot(this))
}

/**
 * Dove sta la fotocamera e dove guarda: [yaw] da +y verso +x, [pitch] positivo in su, [roll] la rotazione attorno
 * all'obiettivo, in senso orario vista da dietro (radianti). Il roll non cambia dove cadono le cose: gira l'immagine.
 */
data class Pose(val at: P3, val yaw: Double, val pitch: Double = 0.0, val roll: Double = 0.0) {
    val right get() = P3(cos(yaw), -sin(yaw), 0.0)
    val forward get() = P3(sin(yaw) * cos(pitch), cos(yaw) * cos(pitch), sin(pitch))
    val up get() = P3(-sin(yaw) * sin(pitch), -cos(yaw) * sin(pitch), cos(pitch))

    companion object {
        /** Da [from], guardando [to]. */
        fun look(from: P3, to: P3, roll: Double = 0.0): Pose {
            val d = to - from
            return Pose(from, atan2(d.x, d.y), atan2(d.z, hypot(d.x, d.y)), roll)
        }
    }
}

/**
 * Una cosa della scena: in piedi su [at], alta [height] e larga [width]; una persona guarda verso [facing] (come lo yaw).
 * Un'auto e un autobus ([doors]: con le porte aperte) vanno verso [facing], la pensilina di una fermata guarda la strada. Una strada è una [road], lunga [height]. Un animale ([PET]) sotto i 40 cm è un gatto, se no un cane; fermo è seduto. Un albero è un [tree], una casa è in stile [house].
 * [tone]: quale, fra quelli uguali (il colore di un'auto o di un cespuglio, chi è un passante: 0 non lo è).
 */
data class Thing(val kind: Kind, val at: P3, val height: Double, val width: Double, val facing: Double = PI, val walking: Boolean = false,
                 val tree: Tree = Tree.OAK, val house: House = House.FLATS, val tone: Int = 0, val road: Road? = null, val doors: Boolean = false) {
    enum class Kind { SUBJECT, PERSON, PET, TREE, COLUMN, POLE, BUSH, PLANT, HOUSE, MONUMENT, WALL, MOUNTAIN, CLOUD, CAR, BUS, STOP, ROAD }

    /**
     * I tipi di albero: [wide] quanto è larga la chioma rispetto a un albero qualsiasi, [from] da che parte dell'altezza
     * comincia, [trunk] quanto è grosso il tronco (parti dell'altezza).
     */
    enum class Tree(val wide: Double, val from: Double, val trunk: Double) {
        /** Quercia o tiglio: larga e tonda. */
        OAK(1.1, 0.38, 0.05),
        /** Pino domestico: l'ombrello in cima a un tronco lungo. */
        PINE(1.35, 0.66, 0.04),
        /** Cipresso: stretto e scuro, fin quasi a terra. */
        CYPRESS(0.42, 0.05, 0.02),
        /** Pioppo: alto e stretto. */
        POPLAR(0.62, 0.17, 0.03),
        /** Betulla: leggera, col tronco bianco. */
        BIRCH(0.85, 0.34, 0.024),
        /** Abete: a punta, a piani. */
        FIR(0.95, 0.08, 0.03),
    }

    /** Gli stili delle case, tutte moderne: [eave] a che parte dell'altezza finiscono i muri, [deep] quanto sono profonde rispetto alla larghezza. */
    enum class House(val eave: Double, val deep: Double) {
        /** Il palazzo coi negozi al piano terra: vetrine, tende e insegne; sopra gli appartamenti coi balconi di vetro. */
        SHOPS(0.94, 0.8),
        /** La palazzina: intonaco chiaro, finestre larghe, balconi di vetro, tetto piano. */
        FLATS(0.94, 0.8),
        /** La casa con l'attico arretrato e il terrazzo davanti. */
        ATTIC(0.72, 0.8),
    }
}

/** Un ciuffo d'erba o una macchia del prato: [size] in metri, [tone] da 0 a 1 per il colore. */
data class Tuft(val at: P3, val size: Double, val tone: Double, val patch: Boolean)

/** Cosa vede la Sony: la prospettiva di un obiettivo [mm] su pieno formato (36 mm di larghezza). */
object Sight {
    /** Più vicino di così è dietro l'obiettivo. */
    const val NEAR = 0.08

    /** Da dove arriva la luce: il sole basso, dietro a sinistra di chi riprende verso nord. */
    val SUN = P3(-0.45, -0.75, 0.5).let { it * (1 / it.length()) }

    fun hfov(mm: Double) = 2 * atan(18.0 / mm)

    /** L'angolo in verticale, col 16:9. */
    fun vfov(mm: Double) = 2 * atan(tan(hfov(mm) / 2) * 9 / 16)

    fun focal(mm: Double, width: Double) = width / 2 / tan(hfov(mm) / 2)

    /** Nelle coordinate della fotocamera: x a destra, y in su, z davanti (la distanza). */
    fun local(pose: Pose, p: P3): P3 {
        val d = p - pose.at
        return P3(d.dot(pose.right), d.dot(pose.up), d.dot(pose.forward))
    }

    /** Dove cade [p] su un'immagine [w] × [h] (x da sinistra, y dall'alto, poi la distanza); null se è dietro. */
    fun project(pose: Pose, p: P3, mm: Double, w: Double, h: Double): DoubleArray? {
        val c = local(pose, p)
        if (c.z < NEAR) return null
        val f = focal(mm, w)
        return doubleArrayOf(w / 2 + f * c.x / c.z, h / 2 - f * c.y / c.z, c.z)
    }

    /** La riga dove finisce il terreno. */
    fun horizon(pose: Pose, mm: Double, w: Double, h: Double) = h / 2 + focal(mm, w) * tan(pose.pitch)

    /**
     * Quanto è sfocato, in pixel su un'immagine larga [w], quello che sta a [distance] metri quando il fuoco è a [focus]
     * con l'obiettivo [mm] a f/[aperture]: il diametro del cerchio di confusione, come su un sensore di 36 mm.
     */
    fun blur(mm: Double, aperture: Double, focus: Double, distance: Double, w: Double): Double {
        val f = mm / 1000
        if (distance <= f || focus <= f) return 0.0
        val circle = f * f / aperture * abs(distance - focus) / (distance * (focus - f))
        return circle / 0.036 * w
    }

    /** Quanto si perde nella foschia (0 niente, 1 tutto) a [distance] metri. */
    fun haze(distance: Double) = (1 - kotlin.math.exp(-distance / 260)).coerceIn(0.0, 0.85)
}

/** Quanto è difficile, col gimbal o a mano. */
enum class Level(val label: String) { EASY("facile"), MEDIUM("media"), HARD("difficile") }

/** Come si fa, col gimbal o a mano. */
class Way(val level: Level, val steps: List<String>)

/**
 * Il tempo di un disegno: dura [cycle] millesimi; il movimento va da [from] a [to] (parti del giro), prima e dopo sta fermo.
 * [even]: il tempo scorre uguale, perché partenza e arrivo piano sono già nel percorso (i voli del drone).
 */
class Clock(val cycle: Long = 5600L, val from: Double = 0.14, val to: Double = 0.80, private val even: Boolean = false) {
    /** Dove è arrivato il movimento a [t] (0–1 del giro): fermo all'inizio, parte e arriva piano, poi resta fermo. */
    fun progress(t: Double): Double {
        val x = ((t - from) / (to - from)).coerceIn(0.0, 1.0)
        return if (even) x else x * x * (3 - 2 * x)
    }

    /** Il punto del giro dove il movimento è a [s]: per ripartire da dove lo si era fermato. */
    fun cycleAt(s: Double): Double {
        var lo = from
        var hi = to
        repeat(40) {
            val mid = (lo + hi) / 2
            if (progress(mid) < s) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    /** Quanto movimento passa al secondo al punto [t] del giro. */
    fun rate(t: Double) = if (endless) 1000.0 / cycle else (progress(t + 0.002) - progress(t - 0.002)) / 0.004 / (cycle / 1000.0)

    /** Va sempre, senza fermarsi né all'inizio né alla fine: la velocità è la stessa anche lì. */
    private val endless get() = even && from <= 0.0 && to >= 1.0
}

/** Le parti della sezione, come si dividono i movimenti al cinema. */
enum class Part(val title: String, val subtitle: String) {
    ROTATE("Panoramiche", "La camera gira su sé stessa e non si sposta"),
    TRAVEL("Carrellate", "La camera si sposta: avanti, indietro, di lato, attorno"),
    HEIGHT("Verticali e aerei", "Su e giù: braccio, gru, drone"),
    STYLE("A mano, gimbal e rig", "Come la porti, o su cosa la monti, cambia la sensazione"),
    OPTICAL("Ottici", "Cambia la focale, non il posto"),
}

/** Il disegno sopra: dall'alto, di lato (per l'altezza) o da dietro la camera (per la rotazione sull'asse). */
enum class Diagram { TOP, SIDE, BACK }

/**
 * Un movimento di ripresa: cosa è, come si fa col gimbal e a mano, cosa mettere sulla Sony e cosa evitare. Il disegno
 * è una scena vera in piccolo: [pose] dice dove sta la Sony e [subject] dove sta il soggetto, da 0 (partenza) a 1
 * (arrivo). [aperture] il diaframma per la sfocatura; [blur] il mosso delle rotazioni velocissime; [zoom] la focale che
 * cambia (altrimenti resta [mm]); [shake] quanto trema a mano. [also] gli altri nomi con cui si trova; [english] come cercarlo su YouTube, se il nome è italiano; [crowd] le cose
 * che si muovono oltre al soggetto.
 */
class Move(
    val id: String,
    val name: String,
    val italian: String,
    val part: Part,
    val short: String,
    val why: String,
    val gimbal: Way,
    val hand: Way,
    val sony: List<String>,
    val mistakes: List<String>,
    val mm: Double,
    val diagram: Diagram = Diagram.TOP,
    val aperture: Double = 4.0,
    val blur: Boolean = false,
    val zoom: ((Double) -> Double)? = null,
    val shake: Double = 1.0,
    val also: List<String> = emptyList(),
    val english: String? = null,
    val extras: List<Thing> = emptyList(),
    val crowd: (Double) -> List<Thing> = { emptyList() },
    val clock: Clock = Clock(),
    /** Fatto di foto scattate una per volta (l'iperlapse): quante sono; 0 per un video normale. */
    val photos: Int = 0,
    /** Il tempo di scatto di ogni foto, in secondi: chi si muove mentre l'otturatore è aperto viene mosso. */
    val exposure: Double = 0.0,
    /** Un volo della guida al drone ([Flown]): la camera è quella del drone. */
    val flown: Boolean = false,
    val subject: (Double) -> Thing,
    val pose: (Double) -> Pose,
) {
    fun way(gimbal: Boolean) = if (gimbal) this.gimbal else hand
    /** Come si fa col gimbal, a mano o col drone; null se col drone non si fa. */
    fun way(rig: Rig): Way? = when (rig) { Rig.GIMBAL -> gimbal; Rig.HAND -> hand; Rig.DRONE -> drone }
    val drone: Way? get() = MoveNotes.drone[id]
    val notes: Notes? get() = MoveNotes.notes[id]
    /** Per cosa va bene: una persona ferma o che si muove, una cosa, un mezzo, un posto. */
    val subjects: Set<Subject> get() = MoveNotes.subjects[id].orEmpty()
    /** Si fa davvero solo col drone. */
    val needsDrone: Boolean get() = id in MoveNotes.droneOnly
    fun mmAt(s: Double) = zoom?.invoke(s) ?: mm
    fun things(s: Double): List<Thing> = subject(s).let { Moves.world + extras + crowd(s) + if (it === Moves.monument) emptyList() else listOf(it) }
}

/** I movimenti: il catalogo, diviso in [Part]. */
object Moves {
    private fun smooth(t: Double): Double {
        val x = t.coerceIn(0.0, 1.0)
        return x * x * (3 - 2 * x)
    }

    private fun lerp(a: Double, b: Double, s: Double) = a + (b - a) * s
    private fun lerp(a: P3, b: P3, s: Double) = a + (b - a) * s
    private fun moving(s: Double) = s > 0.0 && s < 1.0
    /** Come parte e si ferma un braccio robotico: velocità e accelerazione crescono e calano senza nessuno strappo. */
    private fun glide(t: Double): Double {
        val x = t.coerceIn(0.0, 1.0)
        return x * x * x * (10 + x * (6 * x - 15))
    }

    /**
     * Chi porta la Snorricam: cammina svelto (1,7 m/s) senza fermarsi mai, per otto cicli di due passi giusti, così quando
     * il disegno ricomincia le gambe non saltano.
     */
    private fun snorriWalker(s: Double): Thing {
        // a metà strada fa un giro intero su sé stesso; la camera, legata al corpo, gira con lui
        val turn = 2 * PI * smooth((s - SNORRI_SPIN) / (1 - 2 * SNORRI_SPIN))
        val who = Thing(Thing.Kind.SUBJECT, P3(0.0, SNORRI_FROM), 1.75, 0.5, facing = turn, walking = true)
        return who.copy(at = P3(0.0, SNORRI_FROM + 8 * People.stride(who) * s))
    }
    private const val SNORRI_FROM = -4.0
    /** La parte del giro in cui va dritto, prima e dopo aver girato su sé stesso. */
    private const val SNORRI_SPIN = 0.14
    /** Il punto del passo da cui parte chi cammina ([People.Gaits]). */
    private const val SNORRI_FIRST = 0.28
    /** Quanto è davanti al viso la camera, sul rig: vicina, a meno di un braccio. */
    private const val SNORRI_AHEAD = 0.77
    /** Quanto sta sotto il punto che guarda: sta sul petto e riprende il viso un po' dal basso. */
    private const val SNORRI_BELOW = 0.21
    private fun standing(x: Double = 0.0, y: Double = 0.0, facing: Double = PI) = Thing(Thing.Kind.SUBJECT, P3(x, y), 1.75, 0.5, facing)

    /** Un numero a caso, ma sempre lo stesso: la scena è uguale ogni volta. */
    private class Dice(private var seed: Long) {
        fun next(): Double {
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            return ((seed ushr 33) and 0x7FFFFFFF) / 2147483647.0
        }
    }

    /** Vicino alla camera solo alberi stretti o con la chioma alta: all'altezza degli occhi non coprono il soggetto. */
    private val near = listOf(Thing.Tree.OAK, Thing.Tree.CYPRESS, Thing.Tree.PINE, Thing.Tree.BIRCH)

    /** Il monumento: un arco di trionfo in fondo, davanti alla camera, con la sua piazza. */
    val monument = Thing(Thing.Kind.MONUMENT, P3(0.0, 44.0), 15.0, 14.0, PI)

    /** Davanti al monumento e attorno la vista è libera. */
    private fun open(p: P3) = abs(p.x) < 11 && p.y > 10 && p.y < 58

    /** Da 0 a 1, piano, mentre [v] va da [a] a [b]. */
    private fun ramp(v: Double, a: Double, b: Double) = smooth((v - a) / (b - a))

    /**
     * Il paese vero non è a squadra: questo piega le strade, e con loro le case, i marciapiedi, i lampioni e i viali che le
     * seguono. Si disegna tutto dritto e poi si passa di qui: i lati di destra e di sinistra serpeggiano di qua e di là, quelli
     * davanti e dietro avanti e indietro. In mezzo al prato, dove si riprende, non cambia niente.
     */
    private fun bend(p: P3): P3 {
        val y = (p.y + 32) / 57 * PI
        val sway = if (y < 0 || y > PI) 0.0 else if (p.x < 0) 2.5 * sin(2 * y) + 0.5 * sin(3 * y) else -2.1 * sin(2 * y) + 0.8 * sin(3 * y)
        val x = p.x / 28 * PI
        // fuori dal giro la strada continua con la stessa piega, a curve più larghe
        val wave = if (abs(p.x) <= 28) sin(x) else -sign(p.x) * 1.6 * sin((abs(p.x) - 28) * PI / 28 / 1.6)
        val swell = if (p.y > -3.5) 4.0 * wave else -2.6 * wave
        return P3(p.x + sway * ramp(abs(p.x), 9.0, 24.0), p.y + swell * ramp(abs(p.y + 3.5), 12.0, 26.0), p.z)
    }

    /** Una cosa accanto alla strada, spostata e girata come lei. */
    private fun bend(at: P3, facing: Double): Pair<P3, Double> {
        val along = P3(cos(facing), -sin(facing)) * 0.5
        val d = bend(at + along) - bend(at - along)
        return bend(at) to atan2(-d.y, d.x)
    }

    /** Un giro attorno alla scena, un rettangolo con gli angoli tondi largo due volte [hx] e alto due volte [hy], ancora da piegare. */
    private fun ring(hx: Double, hy: Double, r: Double): List<P3> = (0 until 4).flatMap { i ->
        val h = PI / 2 * (i + 1)
        val along = (if (i % 2 == 0) hx else hy) - r
        val out = (if (i % 2 == 0) hy else hx) - r
        fun ahead(a: Double) = P3(sin(a), cos(a))
        fun side(a: Double) = P3(-cos(a), sin(a))
        val center = P3(0.0, -3.5) + side(h) * out
        val n = (4 * along).roundToInt()
        (0 until n).map { center + side(h) * r + ahead(h) * (-along + 2 * along * it / n) } +
            (0 until 20).map { center + ahead(h) * along + side(h + PI / 40 * it) * r }
    }

    /**
     * Le strade: un giro attorno al prato, con le case dal lato di fuori, e una strada che lo collega a quella delle riprese in
     * auto. Sui marciapiedi e sul sentiero di ghiaia del prato camminano i passanti ([passers]), sulle strade girano le auto e
     * gli autobus, con le loro fermate ([STOPS]).
     */
    private const val STREET = 6.4
    private val street = Track(ring(28.0, 28.5, 8.0).map { bend(it) }, closed = true)
    /** Il sentiero l'hanno fatto i passi: segue un po' la strada e un po' va per conto suo. */
    val footpath = Track(ring(12.5, 17.0, 8.0).let { ring ->
        ring.mapIndexed { i, p ->
            val a = 2 * PI * i / ring.size
            val out = 0.75 * sin(5 * a + 0.6) + 0.3 * sin(9 * a + 2)
            bend(p) + P3(p.x, p.y + 3.5).let { it * (out / it.length()) }
        }
    }, closed = true)
    private val west = Track((0..186).map { bend(P3(-113.0 + it * 0.5, 25.0)) })
    private val east = Track((0..98).map { bend(P3(20.0 + it * 0.5, 25.0)) })
    private val sidewalks = listOf(footpath, street.offset(4.0), street.offset(-4.0))
    private val lanes = listOf(street.offset(1.6), street.offset(-1.6))

    const val BUS_LENGTH = 9.0
    const val BUS_WIDTH = 2.5
    /** Dove si ferma l'autobus, in metri lungo il giro: due posti, sui tratti dritti e lontani dalle strisce. */
    private val halts = listOf(P3(-13.0, 25.0), P3(14.0, -32.0)).map { street.near(bend(it)) }
    /** Le fermate dipinte sulla strada: dove, e da che lato (ognuno dei due sensi ha la sua). */
    private val bays = halts.flatMap { listOf(it to 1.0, it to -1.0) }
    /** Le pensiline, in fondo al marciapiede, con l'apertura verso la strada. */
    val STOPS: List<Thing> = bays.map { (d, side) ->
        val (at, h) = street.at(d, side = side * 4.85)
        Thing(Thing.Kind.STOP, at, 2.5, 3.2, h - side * PI / 2)
    }
    /** Il giro dell'autobus di ogni corsia: la seconda va al contrario. */
    private val routes = lanes.mapIndexed { i, lane ->
        Route(lane.length, halts.map { val d = lane.near(street.at(it).first); if (i == 1) lane.length - d else d })
    }

    /** Un albero o un cespuglio qui starebbe per strada, sul marciapiede o sul sentiero? */
    private fun busy(p: P3, margin: Double = 0.0) = footpath.distance(p) < 1.5 + margin || listOf(street, west, east).any { it.distance(p) < 5.4 + margin }

    private fun road(track: Track, width: Double, kind: Road.Kind, seed: Int, quiet: ClosedFloatingPointRange<Double> = 0.0..track.length, crossings: List<Double> = emptyList(),
                     bays: List<Pair<Double, Double>> = emptyList()) =
        track.at(track.length / 2).let { (at, facing) -> Thing(Thing.Kind.ROAD, at, track.length, width, facing, road = Road(track, width, kind, seed, quiet, crossings, bays)) }

    /** Quanto sono alti i lampioni del parco e della piazza. */
    const val PARK_LAMP = 3.4

    /** Intorno a tutto: montagne e nuvole lontane, il monumento, alberi, un paese. Lontano, così non intralcia. */
    val world: List<Thing> = buildList {
        for (k in 0 until 9) {
            val a = Math.toRadians(k * 40.0 + 12)
            val d = 230.0 + (k * 37 % 5) * 12
            add(Thing(Thing.Kind.MOUNTAIN, P3(d * sin(a), d * cos(a)), 38.0 + (k * 29 % 4) * 9, 170.0))
        }
        for (k in 0 until 10) {
            val a = Math.toRadians(k * 36.0 + 8 + (k * 7 % 5) * 3)
            val d = 430.0 + (k * 3 % 4) * 45
            val wide = 230.0 + (k * 5 % 4) * 65
            add(Thing(Thing.Kind.CLOUD, P3(d * sin(a), d * cos(a), 78.0 + (k * 17 % 5) * 24), wide * 0.36, wide, tone = k))
        }
        // le strade: prima quella che esce verso est e ovest, poi il giro e il sentiero
        add(road(west, STREET, Road.Kind.STREET, 1, 0.0..west.length - 20))
        add(road(east, STREET, Road.Kind.STREET, 2, 20.0..east.length - 5))
        add(road(street, STREET, Road.Kind.STREET, 3, crossings = listOf(street.near(P3(0.0, 25.0)), street.near(P3(0.0, -32.0))), bays = bays))
        addAll(STOPS)
        add(road(footpath, 2.4, Road.Kind.PATH, 4))
        for (k in 0 until 16) {
            val a = Math.toRadians(k * 22.5 + (k * 53 % 9))
            val d = 13.0 + (k * 7 % 5) * 2.2
            val at = P3(d * sin(a), d * cos(a))
            if (!open(at) && !busy(at)) add(tree(at.x, at.y, 5.6 + (k * 3 % 4) * 1.0, 2.8 + (k % 3) * 0.5, Thing.Tree.entries[k * 5 % 6]))
        }
        add(monument)
        // le case lungo le strade, con la facciata sulla strada
        val sides = listOf(-34.0, -24.5, -15.0, -5.5, 4.0, 13.0)
        for ((k, y) in sides.withIndex()) for (side in listOf(-1.0, 1.0)) {
            // lì la strada che esce verso est gira e passa vicino
            if (side > 0 && y > 10) continue
            val n = k * 2 + if (side > 0) 1 else 0
            add(row(P3(side * 34.6, y), -side * PI / 2, 4.6 + n * 5 % 4 * 0.5, 7.2 + n * 3 % 3 * 0.6, n))
        }
        for ((k, x) in listOf(-28.0, -18.5, 18.5, 28.0).withIndex()) add(row(P3(x, 31.6), PI, 5.0 + k % 2 * 0.8, 7.8, k + 1))
        for (k in -3..3) add(row(P3(k * 9.6, -38.6), 0.0, 4.8 + (k + 3) * 5 % 4 * 0.5, 7.4 + (k + 3) % 3 * 0.6, k + 5))
        // la seconda fila, per le riprese dall'alto
        for ((k, p) in listOf(P3(-50.0, -20.0), P3(-51.0, 2.0), P3(-48.0, 38.0), P3(49.0, -26.0), P3(51.0, -4.0), P3(47.0, 39.0), P3(-20.0, -54.0), P3(16.0, -55.0)).withIndex())
            add(bend(p).let { house(it.x, it.y, 5.4 + k % 3 * 0.8, 8.0 + k % 2, Thing.House.entries[k % 3]) })
        // altre case in prima fila, ai lati del monumento, e più indietro palazzine e palazzi alti dove c'è posto
        for ((k, x) in listOf(-10.0, 10.0).withIndex()) add(row(P3(x, 31.6), PI, 4.8 + k * 0.6, 6.0, k * 2))
        for (k in 0 until 120) {
            // tre giri, sempre più alti
            val tier = k / 40
            val a = Math.toRadians(k % 40 * 9.0 + tier * 4.0 + 3)
            val d = listOf(52.0, 92.0, 108.0)[tier] + k * 7 % 5 * 1.5
            val p = P3(d * sin(a), d * cos(a) - 3.5)
            val w = 8.0 + k % 3
            // non sulla strada di campagna, davanti al monumento o addosso alle altre
            if (p.x in 55.0..88.0 || abs(p.x) < 16 && p.y > 0 && p.y < 62 || tier == 0 && busy(p, w * 0.75)) continue
            if (listOf(west, east).any { it.distance(p) < 5.4 + w }) continue
            if (any { it.kind == Thing.Kind.HOUSE && (it.at - p).length() < (it.width + w) / 2 + 2.5 }) continue
            if (any { it.kind == Thing.Kind.TREE && (it.at - p).length() < w * 0.75 }) continue
            add(house(p.x, p.y, listOf(5.6, 7.6, 9.2)[tier] + k * 3 % 4 * 0.7, w, Thing.House.entries[(k * 2 + tier) % 3]))
        }
        // il viale alberato attorno al prato, e gli alberi fuori dal paese
        for (k in -3..3) for (side in listOf(-1.0, 1.0)) add(bend(P3(side * 21.4, k * 7.0 - 4)).let { tree(it.x, it.y, 6.4 + (k + 3) % 3 * 0.7, 3.2, if (k % 2 == 0) Thing.Tree.OAK else Thing.Tree.BIRCH) })
        for (x in listOf(-17.0, -10.0, 10.0, 17.0)) add(bend(P3(x, -25.6)).let { tree(it.x, it.y, 6.6, 3.2, Thing.Tree.OAK) })
        for (k in 0 until 14) {
            val a = Math.toRadians(k * 25.7 + 11)
            val d = 62.0 + (k * 11 % 6) * 4
            val at = P3(d * sin(a), d * cos(a))
            if (at.x < 57 && !busy(at, 1.6)) add(tree(at.x, at.y, 7.4 + (k % 4) * 1.1, 3.8 + (k % 2) * 0.7, Thing.Tree.entries[(k * 5 + 2) % 6]))
        }
        // i lampioni sul marciapiede di fuori
        for (y in listOf(-26.0, -12.0, 2.0, 16.0)) for (side in listOf(-1.0, 1.0)) add(Thing(Thing.Kind.POLE, bend(P3(side * 31.7, y)), 4.6, 0.13))
        for (x in listOf(-22.0, -9.0, 9.0, 22.0)) for (y in listOf(28.7, -35.7)) add(Thing(Thing.Kind.POLE, bend(P3(x, y)), 4.6, 0.13))
        // i lampioni del parco, più bassi, sul bordo di fuori del sentiero, e quelli della piazza ai lati del monumento
        for (k in 0 until 9) {
            val (p, facing) = footpath.at((k + 0.35) * footpath.length / 9)
            val side = P3(cos(facing), -sin(facing))
            val out = if (side.dot(p - P3(0.0, -3.5)) > 0) 1.0 else -1.0
            val at = p + side * (out * 1.75)
            // davanti al monumento il viale resta libero
            if (abs(at.x) > 4.5 && STOPS.none { (it.at - at).length() < 2.6 } && none { it.kind == Thing.Kind.TREE && (it.at - at).length() < 1.5 }) add(Thing(Thing.Kind.POLE, at, PARK_LAMP, 0.1))
        }
        for (x in listOf(-9.6, 9.6)) for (y in listOf(36.0, 43.0)) add(Thing(Thing.Kind.POLE, P3(x, y), PARK_LAMP, 0.1))
        // i cespugli: siepi e aiuole fiorite lungo il sentiero e il viale
        val hedge = street.offset(6.6)
        for (k in 0 until 64) {
            val (p, facing) = (if (k < 40) footpath else hedge).at(k * 2.95 + 1)
            val out = if (k < 40) (if (k % 5 < 3) 1.9 else -1.9) else 0.0
            val at = p + P3(-cos(facing), sin(facing)) * out
            if (STOPS.any { (it.at - at).length() < 2.6 }) continue
            if (abs(at.x) < 4 || footpath.distance(at) < 1.8 || street.distance(at) < 6 || k % 7 == 3 || any { (it.kind == Thing.Kind.TREE || it.kind == Thing.Kind.POLE) && (it.at - at).length() < 1.2 }) continue
            add(Thing(Thing.Kind.BUSH, at, 0.6 + k * 3 % 4 * 0.14, 1.1 + k * 5 % 4 * 0.25, tone = k * 7 % 5))
        }
    }

    /** Una casa in fila: [front] è il punto in mezzo alla facciata, che guarda verso [facing]. */
    private fun row(front: P3, facing: Double, h: Double, w: Double, n: Int): Thing {
        // in centro i negozi sono i più
        val kind = listOf(Thing.House.SHOPS, Thing.House.SHOPS, Thing.House.FLATS, Thing.House.SHOPS, Thing.House.ATTIC)[Math.floorMod(n, 5)]
        val (at, turned) = bend(front, facing)
        return house(0.0, 0.0, h, w, kind).copy(at = at - P3(sin(turned), cos(turned)) * (w / 2 * kind.deep), facing = turned)
    }

    /** Il sentiero è occupato: c'è in mezzo una casa della scena, o ci passano la camera (bassa) o il soggetto. */
    private fun crossed(move: Move) = crossings.getOrPut(move.id) {
        move.extras.any { it.kind == Thing.Kind.HOUSE } || (0..40).any { i ->
            val at = move.pose(i / 40.0).at
            at.z < 2.4 && footpath.distance(at) < 3.5 || footpath.distance(move.subject(i / 40.0).at) < 2
        }
    }
    private val crossings = HashMap<String, Boolean>()

    /** Quante foto fa l'iperlapse, e quanti secondi di quello che si muove passano fra una e l'altra. */
    const val PHOTOS = 72
    const val PHOTO_GAP = 2.5
    /** Il tempo di scatto dell'iperlapse, col filtro ND davanti, e in quanti istanti si disegna il mosso. */
    const val PHOTO_EXPOSURE = 1.0
    const val PHOTO_SAMPLES = 12

    /** Gli istanti di una foto scattata a [time]: uno solo se il movimento non ha un tempo lungo. */
    fun instants(move: Move, time: Double): List<Double> =
        if (move.exposure <= 0) listOf(time) else List(PHOTO_SAMPLES) { time + move.exposure * it / (PHOTO_SAMPLES - 1) }

    /** Quale foto si vede a [s] del movimento, da 0 a [photos]: fra una e l'altra non si muove niente. */
    fun photo(s: Double, photos: Int = PHOTOS) = (s.coerceIn(0.0, 1.0) * photos + 1e-6).toInt()

    /** Il punto del movimento dove è stata scattata la foto che si vede a [s]. */
    private fun shot(s: Double) = photo(s).toDouble() / PHOTOS

    /**
     * Chi passeggia nel viale dell'iperlapse: ai due lati, fuori dalla strada della camera, e davanti al monumento di
     * traverso, dove il mosso si vede meglio. Il percorso e quanti sono.
     */
    private val strollers by lazy {
        fun loop(x0: Double, x1: Double, y0: Double, y1: Double) = Track(listOf(P3(x0, y0), P3(x0, y1), P3(x1, y1), P3(x1, y0)), closed = true)
        listOf(loop(-3.4, -2.9, -7.0, 18.0) to 5, loop(2.9, 3.4, -7.0, 18.0) to 5, loop(-9.0, 9.0, 19.6, 20.6) to 9)
    }

    /** Chi passa a [time] secondi, col suo passo: gira sui marciapiedi e, se è libero, sul sentiero. */
    fun passers(move: Move, time: Double): List<Pair<Thing, People.Gait>> = buildList {
        if (move.id == "hyperlapse") for ((i, stroller) in strollers.withIndex()) {
            val (loop, n) = stroller
            for (k in 0 until n) {
                val walked = time * (1.2 + (k * 7 % 5) * 0.07) + loop.length * (k + 0.3 * (k * 3 % 4) / 4) / n
                val (at, facing) = loop.at(walked, back = k % 2 == 1)
                val who = Thing(Thing.Kind.PERSON, at, listOf(1.66, 1.8, 1.76)[(k + i) % 3], 0.5, facing, walking = true, tone = 1 + (k + i) % 3)
                val stride = People.stride(who)
                add(who to People.Gait(1.0, false, stride, walked / stride))
            }
        }
        val crossed = crossed(move)
        for ((i, loop) in sidewalks.withIndex()) {
            if (i == 0 && crossed) continue
            val n = listOf(8, 18, 15)[i]
            for (k in 0 until n) {
                val speed = 1.2 + (k * 7 % 5) * 0.07
                val walked = time * speed + loop.length * (k + 0.3 * (k * 3 % 4) / 4) / n
                val (at, facing) = loop.at(walked, back = k % 2 == 1)
                // ognuno tiene la sua destra
                val aside = P3(cos(facing), -sin(facing)) * (0.35 + 0.2 * (k % 3) / 3)
                val height = listOf(1.66, 1.8, 1.76)[(k + i) % 3]
                val who = Thing(Thing.Kind.PERSON, at + aside, height, 0.5, facing, walking = true, tone = 1 + (k + i) % 3)
                val stride = People.stride(who)
                add(who to People.Gait(1.0, false, stride, walked / stride))
            }
        }
    }

    /**
     * Chi aspetta l'autobus: sotto ogni pensilina e accanto alla palina, rivolto alla strada, qualcuno un po' girato. Sono
     * fermi: l'immagine è quella del passo coi piedi vicini.
     */
    val waiting: List<Pair<Thing, People.Gait>> by lazy {
        // di lato e in avanti rispetto alla pensilina (metri), e quanto è girato
        val spots = listOf(Triple(-1.0, 0.3, 0.2), Triple(-0.3, 0.45, -0.4), Triple(0.9, 0.25, 0.7), Triple(2.4, 0.3, -1.1))
        STOPS.flatMapIndexed { i, stop ->
            val front = P3(sin(stop.facing), cos(stop.facing))
            val side = P3(cos(stop.facing), -sin(stop.facing))
            // non tutte le fermate hanno la stessa gente
            spots.filterIndexed { k, _ -> (i + k) % 4 != 1 }.mapIndexed { k, (u, v, turn) ->
                val who = Thing(Thing.Kind.PERSON, stop.at + side * u + front * v, listOf(1.66, 1.8, 1.76)[(i + k) % 3], 0.5, stop.facing + turn, tone = 1 + (i + k) % 3)
                who to People.Gait(1.0, false, People.stride(who), STANDING)
            }
        }
    }
    /** Il punto del passo coi piedi più vicini: per chi sta fermo. */
    private const val STANDING = 20.2 / People.WALK

    private fun dog(at: P3, facing: Double, tone: Int, walking: Boolean) = Thing(Thing.Kind.PET, at, 0.5 + tone % 3 * 0.09, 0.8, facing, walking, tone = tone)
    private fun cat(at: P3, facing: Double, tone: Int) = Thing(Thing.Kind.PET, at, 0.3, 0.45, facing, tone = tone)

    /** Cani e gatti che stanno nel parco, sul prato dentro il sentiero. */
    private val resting by lazy {
        listOf(dog(P3(-7.0, 5.5), 2.1, 0, false), cat(P3(6.0, 6.5), 3.7, 1), dog(P3(7.5, -8.0), -0.8, 2, false),
            cat(P3(-6.0, -8.5), 0.7, 2), dog(P3(-4.0, 11.5), 2.9, 4, false), dog(P3(8.5, 2.0), -1.9, 3, false))
    }
    private val quiet = HashMap<String, List<Thing>>()

    /** Quelli del parco che qui non danno fastidio: lontani da camera e soggetto, e mai in mezzo. */
    private fun park(move: Move) = quiet.getOrPut(move.id) {
        resting.filter { pet ->
            (0..40).all { i ->
                val from = move.pose(i / 40.0).at
                val to = move.subject(i / 40.0).at
                val d = to - from
                val k = (((pet.at.x - from.x) * d.x + (pet.at.y - from.y) * d.y) / (d.x * d.x + d.y * d.y).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                hypot(from.x + d.x * k - pet.at.x, from.y + d.y * k - pet.at.y) > 2.5
            }
        }
    }

    /**
     * Gli animali a [time] secondi: quelli fermi nel parco e qualche cane a spasso accanto a chi cammina [walkers] sul
     * sentiero e sul marciapiede. Nelle foto col tempo lungo solo quelli fermi.
     */
    fun pets(move: Move, time: Double): List<Thing> = park(move) + if (move.photos > 0) emptyList() else
        passers(move, time).filterIndexed { i, _ -> i % 7 == 3 }.mapIndexed { k, (owner, _) ->
            val front = P3(sin(owner.facing), cos(owner.facing))
            val side = P3(cos(owner.facing), -sin(owner.facing))
            dog(owner.at + side * 0.5 + front * 0.45, owner.facing, k % 5, true)
        }

    /**
     * Il traffico a [time] secondi: in ogni corsia, sulla sua destra, un autobus con le sue fermate e dietro quattro auto, che
     * rifanno la sua strada in ritardo: quando si ferma si mettono in coda e non gli vanno mai addosso.
     */
    fun traffic(move: Move, time: Double): List<Thing> = lanes.flatMapIndexed { i, loop ->
        val route = routes[i]
        val back = i == 1
        val t = time + i * 11.0
        // l'autobus sta con le ruote davanti e dietro sulla corsia, così in curva non sbanda in fuori
        val d = route.at(t)
        val rear = loop.at(d - 2.8, back).first
        val front = loop.at(d + 2.8, back).first
        val bus = Thing(Thing.Kind.BUS, (rear + front) * 0.5, 3.0, BUS_WIDTH, atan2(front.x - rear.x, front.y - rear.y), tone = i, doors = route.waiting(t))
        listOf(bus) + (1..4).map { k ->
            val (at, facing) = loop.at(route.at(t - k * 2.5) - 8.5 - (k - 1) * 7.0, back)
            Thing(Thing.Kind.CAR, at, 1.45, 1.8, facing, tone = 1 + (k * 2 + i) % 5)
        }
    }

    /** Il prato: ciuffi fitti vicino al centro, più radi lontano, e qualche macchia più scura o più chiara. */
    val ground: List<Tuft> = buildList {
        val dice = Dice(7)
        repeat(900) {
            val r = 16 * sqrt(dice.next())
            val a = dice.next() * 2 * PI
            val tuft = Tuft(P3(r * sin(a), r * cos(a)), 0.08 + dice.next() * 0.1, dice.next(), false)
            // sulla ghiaia niente erba
            if (footpath.distance(tuft.at) > 1.3) add(tuft)
        }
        // lungo i bordi del sentiero l'erba è più fitta e un po' lo invade
        for (i in 0 until (footpath.length * 3).toInt()) {
            val side = (if (i % 2 == 0) 1 else -1) * (1.08 + 0.3 * dice.next())
            add(Tuft(footpath.at((i + dice.next()) / 3, side = side).first, 0.07 + dice.next() * 0.1, dice.next(), false))
        }
        repeat(70) {
            val r = 45 * sqrt(dice.next())
            val a = dice.next() * 2 * PI
            add(Tuft(P3(r * sin(a), r * cos(a)), 0.8 + dice.next() * 2.2, dice.next(), true))
        }
    }

    /** Un numero dalla posizione: gli alberi e le case vicini sono diversi, ma sempre gli stessi. */
    private fun pick(x: Double, y: Double, n: Int) = Math.floorMod((x * 10).roundToInt() * 7 + (y * 10).roundToInt() * 3, n)

    /** Un albero alto [h]; [w] è la larghezza di uno qualsiasi, poi ogni tipo ha la sua. */
    private fun tree(x: Double, y: Double, h: Double = 4.2, w: Double = 2.2, kind: Thing.Tree = near[pick(x, y, 4)]) =
        Thing(Thing.Kind.TREE, P3(x, y), h, w * kind.wide, tree = kind)

    /** Una casa con la facciata verso il centro della scena; [h] è l'altezza di una casa bassa, poi ogni stile ha la sua. */
    private fun house(x: Double, y: Double, h: Double, w: Double, kind: Thing.House = Thing.House.entries[pick(x, y, 3)]) =
        Thing(Thing.Kind.HOUSE, P3(x, y), h * if (kind == Thing.House.ATTIC) 1.45 else 1.7, w, atan2(-x, -y), house = kind)

    private val TRADES = listOf("BAR", "PANE", "FIORI", "LIBRI", "FARMACIA", "GELATI", "MODA", "PIZZA", "FRUTTA", "OTTICA")

    /** Le insegne dei due negozi al piano terra di [t]: sempre le stesse per la stessa casa, e diverse fra loro. */
    fun shops(t: Thing): List<String> {
        if (t.kind != Thing.Kind.HOUSE || t.house != Thing.House.SHOPS) return emptyList()
        val first = pick(t.at.x, t.at.y, TRADES.size)
        return listOf(TRADES[first], TRADES[(first + 3) % TRADES.size])
    }
    private val TAGS = listOf("CIAK!", "AMA", "PACE", "LUNA", "SOGNA", "CIAO", "VIVA IL CINEMA", "TI AMO", "ZERO", "RESTA")
    /** Quanti sono i disegni dei murales. */
    const val MURALS = 4

    /** Il murale di una casa (quale, da 0 a [MURALS] - 1), o null: una palazzina su tre ce l'ha. */
    fun mural(t: Thing): Int? = if (t.kind != Thing.Kind.HOUSE || t.house == Thing.House.SHOPS || art(t, 3) != 0) null else art(t, MURALS * 3) / 3

    /** La scritta sul muro di una casa o di un pezzo di muro, o null. */
    fun tag(t: Thing): String? = when (t.kind) {
        Thing.Kind.HOUSE -> if (mural(t) != null || art(t, 5) > 2) null else TAGS[art(t, TAGS.size)]
        // i muri sono fatti a pezzi stretti: solo parole corte, ogni tanto
        Thing.Kind.WALL -> if (art(t, 6) == 0) listOf("AMA", "CIAO", "LUNA")[art(t, 3)] else null
        else -> null
    }

    /** Un numero dalla posizione, per quello che è dipinto sui muri: diverso da quello che sceglie la casa. */
    private fun art(t: Thing, n: Int) = Math.floorMod((t.at.x * 13).roundToInt() * 31 + (t.at.y * 17).roundToInt() * 11, 997) % n

    private val square = listOf(tree(-3.2, 2.5), tree(3.6, 3.4, 5.0, 2.6), tree(-5.6, -1.6), tree(5.4, -4.2, 3.8, 2.0))
    /** Il viale di cipressi con la ghiaia in mezzo: dritto dove si cammina, poi piega. Dove passa il sentiero si apre e finisce. */
    private fun lane(y: Double) = if (y > 5) 0.02 * (y - 5) * (y - 5) else if (y < -4) -0.03 * (y + 4) * (y + 4) else 0.0
    private val avenue = (-3..5).flatMap { listOf(it * 3.0 to -2.6, it * 3.0 + 1.5 to 2.6) }.map { (y, x) -> tree(x + lane(y), y, 5.0, 1.9, Thing.Tree.CYPRESS) }
        .filter { footpath.distance(it.at) > 1.6 } +
        road(Track((-48..80).map { P3(lane(it / 4.0), it / 4.0) }.let { all -> all.take(1 + all.indices.first { all[it].y > 5 && footpath.distance(all[it]) < 0.4 }) }), 2.6, Road.Kind.PATH, 5)
    /** Il viale dell'iperlapse: dritto fino al monumento, coi cipressi ai due lati tutti alla stessa distanza. */
    private val boulevard by lazy {
        (-2..3).flatMap { k -> listOf(-4.0, 4.0).map { x -> tree(x, k * 6.0 - 1, 5.0, 1.9, Thing.Tree.CYPRESS) } }
            .filter { footpath.distance(it.at) > 1.6 } + road(Track((-72..78).map { P3(0.0, it / 4.0) }), 2.6, Road.Kind.PATH, 5)
    }
    private const val DUTCH = 0.35

    /** Un'auto che va verso [facing]. */
    private fun car(at: P3, facing: Double = 0.0) = Thing(Thing.Kind.CAR, at, 1.45, 1.8, facing)

    /** La strada per le riprese in auto, lontana dal paese: di campagna, a curve larghe, con alberi, cespugli e pali ai lati. */
    private val country = Track((0..320).map { P3(70 + 4.2 * sin((it - 140.0) / 24) + 1.6 * sin((it - 140.0) / 13 + 1), it - 140.0) })
    /** Il punto della strada di campagna a [y], [side] metri a destra del centro, e la sua direzione. */
    private fun drive(y: Double, side: Double = 0.0) = country.at(y + 140, side = side)
    private const val LANE = 1.75
    private val road = listOf(road(country, 7.0, Road.Kind.COUNTRY, 6)) +
        (-7..11).flatMap {
            val (a, b, c, d) = listOf(it * 9.0 + 2 to 8.0, it * 9.0 + 6.5 to -8.0, it * 9.0 + 1.5 to -6.0, it * 9.0 + 6 to 6.4).map { (y, side) -> drive(y, side).first }
            listOf(tree(a.x, a.y, 4.6 + (it + 7) % 3 * 0.7, 2.6, Thing.Tree.PINE), tree(b.x, b.y, 5.4 + (it + 7) % 2 * 0.8, 2.4, Thing.Tree.POPLAR),
                Thing(Thing.Kind.BUSH, c, 0.8, 1.7, tone = it + 7), Thing(Thing.Kind.BUSH, d, 0.7, 1.4, tone = it + 9))
        }.filter { east.distance(it.at) > 5.2 || country.at(country.near(it.at)).first.x < it.at.x } +
        (-4..7).map { Thing(Thing.Kind.POLE, drive(it * 15.0, 4.6).first, 2.8, 0.14) }

    /** L'auto dei voli del drone, a [y] sulla strada di campagna [countryside]. */
    fun carAt(y: Double) = drive(y, LANE).let { (at, h) -> car(at, h) }
    val countryside: List<Thing> get() = road

    /** La Sony su un'auto che è a [y]: [side] e [ahead] metri da lei, alta [up], e guarda [far] metri più avanti. */
    private fun riding(y: Double, side: Double, ahead: Double, up: Double, far: P3, roll: Double): Pose {
        val (at, h) = drive(y, LANE)
        fun p(x: Double, v: Double, z: Double) = at + P3(cos(h) * x + sin(h) * v, -sin(h) * x + cos(h) * v, z)
        return Pose.look(p(side, ahead, up), p(far.x, far.y, far.z), roll)
    }

    /** Il volo del drone FPV: a zig-zag fra gli alberi, alto in mezzo. */
    private fun fpvAt(s: Double) = P3(3.5 * sin(2 * PI * s), lerp(-26.0, -3.0, s), 1.3 + 2.4 * sin(PI * s))

    /** Il muro con la porta del pass-through. */
    private val doorway = (1..8).flatMap { listOf(Thing(Thing.Kind.WALL, P3(0.3 + it * 0.6, -1.5), 2.6, 0.62, PI), Thing(Thing.Kind.WALL, P3(-0.3 - it * 0.6, -1.5), 2.6, 0.62, PI)) } +
        listOf(-0.3, 0.3).map { Thing(Thing.Kind.WALL, P3(it, -1.5, 2.15), 0.45, 0.62, PI) }

    val ALL: List<Move> = listOf(
        // ---- panoramiche

        Move("pan", "Panoramica", "Orizzontale o obliqua: la camera gira, tu no", Part.ROTATE,
            "Giri la camera su sé stessa senza spostarti.",
            "Verso destra o sinistra esplori un posto o colleghi due cose in campo; in diagonale (obliqua) aggiunge tensione. " +
                "Serve anche per seguire qualcosa che si muove, o per mostrare un posto troppo grande per un'inquadratura sola.",
            Way(Level.EASY, listOf(
                "Modalità PF: la panoramica la fa il gimbal mentre giri l'impugnatura, liscia.",
                "Oppure con la levetta, per una velocità sempre uguale.",
                "Per il tilt: modalità PTF, o levetta in su e in giù.")),
            Way(Level.EASY, listOf(
                "Piedi fermi alla larghezza delle spalle, puntati verso dove finisci.",
                "Ruota il busto dalle anche, non le braccia: le braccia restano ferme col corpo.",
                "Tieni l'inquadratura ferma qualche secondo all'inizio e alla fine, e in mezzo ruota a velocità costante.",
                "Per il tilt piega il busto, coi gomiti stretti.")),
            listOf("Obiettivo: qualsiasi; col grandangolo la panoramica è più tranquilla.",
                "Tempo: 1/50 a 25p. Se la panoramica è veloce, a 25p le cose sottili «scattano»: rallenta.",
                "Fuoco: fisso, sul punto dove finisci."),
            listOf("Andare avanti e indietro senza meta: decidi prima dove finisci.",
                "Cominciare o finire di scatto.",
                "Panoramiche troppo veloci a 25p: l'immagine scatta."),
            24.0, english = "pan shot", also = listOf("Pan"),
            extras = listOf(house(-6.5, 7.0, 4.6, 5.5), tree(-3.6, 4.2), tree(-1.0, 8.5, 5.0, 2.6), tree(5.5, 7.5)),
            subject = { standing(2.4, 5.2) },
            pose = { s -> Pose(P3(0.0, -1.0, 1.55), lerp(-0.85, atan2(2.4, 6.2), s), -0.02) }),

        Move("tilt", "Panoramica verticale", "Tilt: dal basso in alto o al contrario", Part.ROTATE,
            "La camera resta ferma e si inclina: sale o scende.",
            "Salendo si rivela un personaggio dai piedi al viso, o l'altezza di un albero, di un palazzo, di una montagna. " +
                "Scendendo si passa dal cielo alla scena.",
            Way(Level.EASY, listOf(
                "Modalità PTF, o la levetta in su e in giù: il tilt viene costante.",
                "Gimbal fermo davanti a te, gomiti appoggiati al corpo.",
                "Fermati qualche secondo all'inizio e alla fine.")),
            Way(Level.EASY, listOf(
                "Piedi fermi, gomiti stretti.",
                "Inclina piegando il busto o i polsi, senza abbassarti.",
                "Se hai un treppiede con la testa fluida, è il suo movimento.")),
            listOf("Obiettivo: 24–50 mm.",
                "Fuoco: sul punto dove arrivi.",
                "Salendo verso il cielo l'immagine si scurisce: scegli l'esposizione per dove finisci."),
            listOf("Fermarsi su un cielo vuoto.",
                "Inclinare e intanto girare: diventa obliqua senza volerlo."),
            28.0, english = "tilt shot", diagram = Diagram.SIDE, also = listOf("Tilt"),
            extras = listOf(tree(0.4, 3.0, 9.0, 3.6), tree(-4.0, 6.0), tree(4.2, 7.0)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, -4.0, 1.5), lerp(P3(0.0, 0.0, 0.1), P3(0.3, 3.0, 7.2), s)) }),

        Move("whip", "Whip pan", "Panoramica a schiaffo, a frusta", Part.ROTATE,
            "Giri la camera di colpo: l'immagine si strappa e diventa uno stacco.",
            "La rotazione è così veloce che tutto diventa mosso. Serve per passare da una scena all'altra con energia: finisci " +
                "una ripresa con un whip e cominci la successiva con un whip nella stessa direzione, poi in montaggio le unisci nel mosso.",
            Way(Level.MEDIUM, listOf(
                "Modalità PF o FPV con la risposta più veloce; alcuni gimbal hanno la modalità «sport».",
                "Ruota con decisione e fermati netto: il gimbal tende ad ammorbidire la fine.",
                "Se la fine «rimbalza», tagliala in montaggio.")),
            Way(Level.EASY, listOf(
                "Piedi fermi, ruota il busto di scatto dalle anche.",
                "Fermati deciso sull'altro soggetto: inizio e fine devono essere puliti.",
                "Gira le due riprese nella stessa direzione e alla stessa velocità, così si attaccano.",
                "Provalo due o tre volte: il primo esce quasi sempre storto.")),
            listOf("Tempo: 1/50 a 25p va bene; per più mosso 1/25.",
                "Fuoco fisso: nel mosso l'AF non serve, e alla fine potrebbe cercare.",
                "Con le lenti manuali: già a fuoco sul secondo soggetto, o diaframma chiuso."),
            listOf("Rotazione lenta: diventa una panoramica, non uno stacco.",
                "Le due riprese girate in direzioni diverse: lo stacco non torna."),
            24.0, blur = true,
            extras = listOf(Thing(Thing.Kind.PERSON, P3(2.8, 3.2), 1.7, 0.5, PI), tree(-4.5, 5.0), tree(0.4, 9.0, 5.0, 2.6), tree(5.6, 6.5)),
            subject = { standing(-2.4, 3.6) },
            pose = { s ->
                val from = Pose.look(P3(0.0, -0.5, 1.55), P3(-2.4, 3.6, 1.4))
                val to = Pose.look(P3(0.0, -0.5, 1.55), P3(2.8, 3.2, 1.4))
                val q = smooth((s - 0.42) / 0.16)
                Pose(from.at, lerp(from.yaw, to.yaw, q), lerp(from.pitch, to.pitch, q))
            }),

        Move("whip-tilt", "Whip tilt", "Panoramica verticale a schiaffo", Part.ROTATE,
            "Alzi o abbassi la camera di colpo: un tilt così veloce che diventa uno stacco.",
            "Come il whip pan, ma in verticale: dal soggetto alla cima di un albero, da una finestra alla strada. Il mosso " +
                "nasconde il passaggio, e in montaggio lo attacchi a una ripresa che comincia con lo stesso mosso.",
            Way(Level.MEDIUM, listOf(
                "Modalità PTF o FPV, con la risposta più veloce.",
                "Inclina di scatto, o spingi la levetta fino in fondo.",
                "Fermati netto: se la fine rimbalza, tagliala in montaggio.")),
            Way(Level.EASY, listOf(
                "Gomiti stretti, inclina la camera di scatto piegando i polsi.",
                "Parti e finisci fermo, pulito.",
                "Provalo più volte: per attaccarlo a un'altra ripresa serve la stessa velocità.")),
            listOf("Tempo: 1/50 a 25p; per più mosso 1/25.",
                "Fuoco fisso: nel mosso l'AF non serve.",
                "Salendo verso il cielo l'immagine si scurisce: scegli l'esposizione di dove arrivi."),
            listOf("Inclinare piano: diventa un tilt normale.",
                "Girare anche di lato: il mosso va storto."),
            24.0, diagram = Diagram.SIDE, blur = true,
            extras = listOf(tree(0.6, 2.6, 8.5, 3.4), tree(-4.0, 6.0), tree(4.2, 7.0)),
            subject = { standing() },
            pose = { s ->
                val from = Pose.look(P3(0.0, -4.0, 1.5), P3(0.0, 0.0, 1.3))
                val to = Pose.look(P3(0.0, -4.0, 1.5), P3(0.6, 2.6, 7.6))
                val q = smooth((s - 0.42) / 0.16)
                Pose(from.at, lerp(from.yaw, to.yaw, q), lerp(from.pitch, to.pitch, q))
            }),

        Move("dutch", "Dutch angle", "Panoramica obliqua: inquadratura olandese", Part.ROTATE,
            "Inclini la camera di lato: l'orizzonte storto mette a disagio.",
            "Le linee che dovrebbero essere dritte pendono, e chi guarda sente che qualcosa non va: tensione, confusione, un " +
                "sogno. Usala poco, nei momenti giusti.",
            Way(Level.MEDIUM, listOf(
                "Molti gimbal tengono l'orizzonte dritto da soli: inclina l'asse del roll dall'app o con la rotella, se lo permette.",
                "Se non si può, falla a mano: è un'inquadratura ferma, va bene anche senza gimbal.")),
            Way(Level.EASY, listOf(
                "Tieni la camera inclinata di 10–25°, sempre uguale per tutta la ripresa.",
                "Gira i polsi, non il corpo, e tieni i gomiti stretti.",
                "Scegli il lato, verso destra o verso sinistra, e tienilo uguale in tutta la scena.")),
            listOf("Obiettivo: 24–35 mm; il grandangolo esagera l'effetto.",
                "La livella digitale (tasto DISP) aiuta a tenere sempre lo stesso angolo.",
                "Fuoco: normale, AF-C o manuale."),
            listOf("Inclinare poco (2–3°): sembra un errore, non una scelta.",
                "Usarla in tutta la scena: stanca."),
            35.0, diagram = Diagram.BACK,
            extras = listOf(Thing(Thing.Kind.COLUMN, P3(-2.2, 1.6), 3.4, 0.45), Thing(Thing.Kind.COLUMN, P3(2.2, 1.6), 3.4, 0.45),
                house(0.5, 9.0, 5.0, 7.0)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, -3.4, 1.5), P3(0.0, 0.0, 1.45), lerp(0.0, DUTCH, s)) }),

        Move("vortex", "Vortex", "Panoramica a 360°: un giro intero sull'asse", Part.ROTATE,
            "La camera fa un giro completo su sé stessa, di solito guardando in su.",
            "Alberi, palazzi o persone attorno girano come in un vortice: è immersivo. È d'effetto per aprire o chiudere una " +
                "sequenza, o come passaggio.",
            Way(Level.EASY, listOf(
                "Serve la modalità a 360°: DJI «3D Roll 360», Zhiyun «Vortex». Non tutti i gimbal ce l'hanno.",
                "Punta in su, verso alberi, palazzi o il soggetto visto dal basso.",
                "Gira con la rotella o la levetta, a velocità costante.")),
            Way(Level.HARD, listOf(
                "A mano il giro intero non viene bene: passa la camera da una mano all'altra per mezzo giro.",
                "Sdraiati e punta in su: la rotazione è più facile e il corpo non entra nell'inquadratura.")),
            listOf("Obiettivo: 14–20 mm, il più largo che hai.",
                "Il cavo USB di Ciak e la cinghia si attorcigliano: staccali.",
                "Fuoco: f/5.6–f/8 e manuale, o AF-C sul soggetto."),
            listOf("Velocità che cambia durante il giro.",
                "Cielo vuoto: senza niente attorno, il giro non si vede."),
            16.0, diagram = Diagram.BACK, aperture = 5.6, also = listOf("Camera roll", "Barrel roll"),
            extras = listOf(0.0, 60.0, 120.0, 240.0, 300.0).map { val a = Math.toRadians(it); tree(3.3 * sin(a), 3.3 * cos(a), 7.0 + (it / 60 % 2), 2.6) },
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, -1.4, 0.5), P3(0.0, 0.0, 1.9), lerp(0.0, 2 * PI, s)) }),

        // ---- carrellate

        Move("push-in", "Push-in", "Carrellata in avanti: avvicinarsi", Part.TRAVEL,
            "Avanzi verso il soggetto: cresce la tensione.",
            "Avvicinandoti piano entri in contatto con la situazione: il soggetto riempie l'inquadratura e chi guarda si " +
                "concentra su di lui. Serve per un momento importante, una rivelazione, o per chiudere su un viso.",
            Way(Level.EASY, listOf(
                "Modalità PF (segue solo la rotazione): l'orizzonte resta dritto.",
                "Impugnatura a due mani, gomiti vicini al corpo.",
                "Cammina in avanti col passo «ninja»: ginocchia piegate, prima il tallone poi la punta.",
                "Parti da fermo e fermati piano: il movimento comincia e finisce dolce.")),
            Way(Level.MEDIUM, listOf(
                "Tieni la Sony con due mani e la cinghia tesa contro il collo.",
                "Gomiti stretti al petto, ginocchia piegate, passi corti.",
                "SteadyShot «Attivo» e un grandangolo: si vede meno il tremolio.",
                "Meglio pochi passi lenti che tanti veloci.")),
            listOf("Obiettivo: 24–35 mm.",
                "Fuoco: AF-C col riconoscimento del volto, così segue la distanza che cambia.",
                "Con le lenti manuali: fuoco alla distanza d'arrivo e diaframma a f/5.6–f/8.",
                "Tempo: il doppio dei fotogrammi (1/50 a 25p)."),
            listOf("Andare veloci: il push-in funziona lento.",
                "Arrivare troppo vicino col grandangolo: il viso si deforma.",
                "Fermarsi di colpo."),
            35.0, aperture = 2.8, extras = square, also = listOf("Dolly in"),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-7.0, -2.0, s), 1.55), P3(0.0, 0.0, 1.45)) }),

        Move("pull-out", "Pull-out", "Carrellata indietro: allontanarsi", Part.TRAVEL,
            "Arretri dal soggetto: la scena si apre.",
            "È un distacco morbido, un abbandono progressivo: mostri dove si trova il soggetto e lo fai sembrare più piccolo, " +
                "a volte solo. È un modo classico per chiudere una scena o un video.",
            Way(Level.EASY, listOf(
                "Modalità PF.",
                "Cammina all'indietro a passi corti: guarda il percorso prima di partire, o fatti guidare da qualcuno.",
                "Tieni il soggetto al centro e lascia entrare l'ambiente ai lati.",
                "Rallenta alla fine e tieni l'inquadratura qualche secondo.")),
            Way(Level.MEDIUM, listOf(
                "Cinghia tesa, gomiti stretti.",
                "Passi all'indietro corti, strisciando i piedi.",
                "Grandangolo e SteadyShot «Attivo».",
                "Se il terreno è irregolare, un passo in meno.")),
            listOf("Obiettivo: 16–24 mm, per far entrare tanto ambiente.",
                "Fuoco: AF-C sul soggetto; con le lenti manuali f/8 e fuoco a 3–4 m.",
                "Tempo: 1/50 a 25p."),
            listOf("Inciampare: controlla il percorso prima.",
                "Allontanarsi da un posto che non racconta niente: l'ambiente deve dire qualcosa."),
            24.0, extras = square, also = listOf("Dolly out"),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-1.8, -8.5, s), 1.55), P3(0.0, 0.0, 1.35)) }),

        Move("track", "Carrellata a mano", "Track shot: vicino a un muro o al soggetto", Part.TRAVEL,
            "Avanzi di poco, vicino a un muro o al soggetto: sembra di essere lì.",
            "Un piccolo movimento molto vicino a una superficie (un muro, una siepe, una ringhiera) la fa scorrere veloce e dà " +
                "la sensazione di esserci dentro. Basta un metro.",
            Way(Level.EASY, listOf(
                "Modalità PF o Lock.",
                "Passo «ninja», lento.",
                "Col gimbal puoi stare ancora più vicino al muro.")),
            Way(Level.EASY, listOf(
                "Pochi passi lenti, camera bassa e cinghia tesa.",
                "Stai vicino al muro, a mezzo metro: è lui che dà il movimento.",
                "Grandangolo e SteadyShot «Attivo».",
                "Fermati sul soggetto e resta lì qualche secondo.")),
            listOf("Obiettivo: 20–28 mm.",
                "Fuoco: AF-C sul soggetto; il muro vicino resta un po' sfocato.",
                "50p per rallentare e rendere tutto più morbido (in 4K 50p la A7 IV ritaglia in Super 35)."),
            listOf("Toccare il muro con l'obiettivo o col gimbal.",
                "Muoversi troppo: è un movimento piccolo."),
            28.0, english = "handheld track shot", aperture = 2.8,
            extras = (-4..14).map { Thing(Thing.Kind.WALL, P3(-0.9, it * 0.5), 2.4, 0.56, PI / 2) } + listOf(tree(2.6, 6.0), tree(-3.5, 9.0)),
            subject = { standing(0.25, 2.4) },
            pose = { s -> Pose.look(P3(0.15, lerp(-1.2, 0.6, s), 1.5), P3(0.25, 2.4, 1.4)) }),

        Move("spin", "Spin", "Rotazione sull'asse mentre avanzi", Part.STYLE,
            "Avanzi ruotando la camera attorno all'obiettivo.",
            "L'immagine gira mentre ti avvicini: è energico, un po' vertiginoso. Spesso è un passaggio: finisci girando in un " +
                "senso e la ripresa dopo comincia girando nello stesso senso.",
            Way(Level.EASY, listOf(
                "Se il gimbal ha la modalità a 360° (DJI «3D Roll 360», Zhiyun «Vortex»), gira l'asse con la levetta o la rotella.",
                "Intanto avanza col passo «ninja».",
                "Senza quella modalità, fallo a mano: è corto.")),
            Way(Level.MEDIUM, listOf(
                "Tieni la camera con due mani davanti al petto.",
                "Ruotala attorno all'obiettivo passandola da una mano all'altra: un quarto o mezzo giro.",
                "Intanto fai un passo avanti, lento.",
                "Grandangolo: il centro gira, il resto si capisce.")),
            listOf("Obiettivo: 16–24 mm.",
                "Soggetto al centro: è il punto che non si muove.",
                "Fuoco: col grandangolo a f/5.6 resta a fuoco quasi tutto.",
                "Il cavo USB di Ciak si attorciglia: staccalo."),
            listOf("Soggetto fuori centro: gira via dall'inquadratura.",
                "Rotazione a scatti: meglio poca ma continua."),
            20.0, english = "spin shot camera", diagram = Diagram.BACK, extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-3.4, -2.2, s), 1.55), P3(0.0, 0.0, 1.45), lerp(0.0, PI, s)) }),

        Move("reveal", "Reveal", "Svelamento, con una quinta in primo piano", Part.TRAVEL,
            "Parti nascosto da qualcosa in primo piano e scopri il soggetto.",
            "Un albero, una colonna o uno stipite riempiono l'inquadratura, poi ti sposti e il soggetto appare: crea attesa e " +
                "sorpresa.",
            Way(Level.EASY, listOf(
                "Modalità Lock: l'inquadratura non gira mentre ti sposti.",
                "Mettiti molto vicino alla cosa in primo piano, a mezzo metro.",
                "Spostati di lato piano finché il soggetto è libero, poi fermati.",
                "Si fa anche dal basso in alto, da dietro un muretto.")),
            Way(Level.EASY, listOf(
                "Sono pochi passi: va bene anche a mano.",
                "Cinghia tesa, passo laterale lento.",
                "Ancora meglio appoggiandoti a un muro o a una ringhiera.")),
            listOf("Obiettivo: 24–35 mm.",
                "Fuoco sul soggetto, non sulla cosa davanti: tocca il soggetto prima di partire, o fuoco manuale.",
                "Con le lenti manuali: fuoco già sul soggetto; la cosa davanti sarà sfocata, ed è giusto."),
            listOf("Il fuoco che va sulla colonna.",
                "La cosa in primo piano troppo lontana: non copre e non si nota."),
            35.0, aperture = 2.8,
            extras = listOf(Thing(Thing.Kind.COLUMN, P3(-0.3, -3.25), 3.4, 0.6), tree(-3.0, 2.0), tree(3.2, 3.0, 4.8, 2.4)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(lerp(-0.55, 1.5, s), -4.1, 1.5), P3(0.0, 0.0, 1.4)) }),

        Move("tracking", "Tracking", "Carrellata laterale, anche a passo di granchio", Part.TRAVEL,
            "Ti muovi di fianco al soggetto, parallelo a lui.",
            "Accompagni l'azione senza avvicinarti: davanti passano pali e persone, dietro scorre lo sfondo, e lo spazio sembra " +
                "vivo. Perfetto nei posti stretti o affollati.",
            Way(Level.EASY, listOf(
                "Modalità Lock, o PF lenta: la camera resta girata verso il soggetto.",
                "Cammina di lato col passo incrociato (crab walk), il busto girato verso il soggetto.",
                "Alla sua velocità: deve restare sempre nello stesso punto dell'inquadratura.",
                "Sfrutta le cose che passano davanti: danno ritmo.")),
            Way(Level.MEDIUM, listOf(
                "Passo incrociato, ginocchia piegate, cinghia tesa.",
                "Grandangolo e SteadyShot «Attivo».",
                "Se il soggetto è fermo basta mezzo metro: è quasi uno slider.")),
            listOf("Obiettivo: 35–50 mm, per far scorrere lo sfondo.",
                "Fuoco: le cose davanti possono rubarlo: area «Tracking» sul soggetto.",
                "Tempo: 1/50 a 25p; un po' di mosso su quello che passa è naturale."),
            listOf("Ruotare invece di spostarsi.",
                "Avvicinarsi e allontanarsi mentre si va di lato."),
            35.0, aperture = 2.8, also = listOf("Tracking shot", "Carrellata laterale"),
            extras = (-4..4).map { Thing(Thing.Kind.POLE, P3(it * 2.4 - 0.3, -1.5), 2.7, 0.14) } +
                (-5..5).map { tree(it * 3.0, 5.5, 4.0 + (it + 5) % 3 * 0.7, 2.2) },
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(lerp(-2.0, 2.0, s), 0.0), 1.75, 0.5, facing = PI / 2, walking = moving(s)) },
            pose = { s -> val x = lerp(-2.0, 2.0, s); Pose.look(P3(x, -3.2, 1.5), P3(x, 0.0, 1.3)) }),

        Move("follow", "Follow", "Carrellata a seguire, alle spalle", Part.TRAVEL,
            "Cammini dietro al soggetto, sempre alla stessa distanza.",
            "Chi guarda va dove va il soggetto e scopre il posto insieme a lui: conta il contesto dell'azione. Funziona in un " +
                "vicolo, su un sentiero, su per le scale, in mezzo alla gente.",
            Way(Level.EASY, listOf(
                "Modalità PF; con salite e scale PTF, che segue anche l'inclinazione.",
                "Stai a 2–3 metri e cammina al suo passo.",
                "Ginocchia piegate: il gimbal toglie le rotazioni, non il su e giù dei passi.",
                "Chiedi al soggetto di camminare un po' più piano del solito.")),
            Way(Level.MEDIUM, listOf(
                "Grandangolo e SteadyShot «Attivo».",
                "Passo «ninja» e cinghia tesa.",
                "Riprendi a 50p e rallenta in montaggio: i passi si notano meno.")),
            listOf("Obiettivo: 24–28 mm.",
                "Fuoco: da dietro il volto non si vede: area «Tracking» sul soggetto.",
                "50p per rallentare (in 4K 50p la A7 IV ritaglia in Super 35: il 24 mm diventa come un 36)."),
            listOf("Distanza che cambia: tienila sempre uguale.",
                "Il soggetto che si gira a guardare la camera."),
            28.0, extras = avenue, also = listOf("Follow shot", "Steadicam", "Gimbal shot"),
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(0.0, 4.0, s)), 1.75, 0.5, facing = 0.0, walking = moving(s)) },
            pose = { s -> val y = lerp(0.0, 4.0, s); Pose.look(P3(0.0, y - 2.6, 1.6), P3(0.0, y, 1.3)) }),

        Move("lead", "Lead", "Carrellata a precedere, all'indietro", Part.TRAVEL,
            "Cammini all'indietro davanti al soggetto che avanza.",
            "Si vede il viso mentre cammina, e l'attenzione resta su di lui; dietro, il posto da cui arriva. È la ripresa dei " +
                "dialoghi camminando.",
            Way(Level.MEDIUM, listOf(
                "Modalità PF, gimbal basso all'altezza del petto.",
                "Cammini all'indietro: fatti guidare da qualcuno con una mano sulla spalla.",
                "È il soggetto che regola il passo su di te, non il contrario.",
                "Tieni la stessa distanza: così il soggetto sembra fermo e il posto scorre.")),
            Way(Level.HARD, listOf(
                "Camminare all'indietro senza tremare è difficile: grandangolo e SteadyShot «Attivo».",
                "Passi corti, strisciando i piedi.",
                "Inquadra un po' più largo e stringi in montaggio.")),
            listOf("Obiettivo: 24–35 mm.",
                "Fuoco: AF-C col riconoscimento del volto e degli occhi.",
                "Con le lenti manuali: fuoco a una distanza fissa (2 m) e f/5.6, e tieni sempre quella."),
            listOf("Guardare lo schermo invece della strada: prima controlla il percorso.",
                "Il soggetto che accelera."),
            35.0, aperture = 2.8, extras = avenue,
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(4.0, 0.0, s)), 1.75, 0.5, facing = PI, walking = moving(s)) },
            pose = { s -> val y = lerp(4.0, 0.0, s); Pose.look(P3(0.0, y - 2.4, 1.55), P3(0.0, y, 1.4)) }),

        Move("orbit", "Orbit", "Carrellata circolare: orbita fino a 360°", Part.TRAVEL,
            "Giri attorno al soggetto, sempre puntato su di lui.",
            "Lo sfondo gira dietro il soggetto, che resta al centro: lo isola, gli dà tre dimensioni e lo carica di peso " +
                "drammatico. Va bene per un momento forte, un ritratto, un oggetto.",
            Way(Level.EASY, listOf(
                "Modalità PF; se il gimbal sa seguire il soggetto da solo, usalo.",
                "Stai sempre alla stessa distanza, 2–3 metri.",
                "Cammina di lato in cerchio, col busto girato verso il soggetto.",
                "Spesso basta un quarto o mezzo giro: il 360° intero è lungo e difficile.")),
            Way(Level.HARD, listOf(
                "A mano si fa un quarto o mezzo giro, non il giro intero.",
                "Grandangolo vicino al soggetto, SteadyShot «Attivo», passo incrociato.",
                "Tieni il soggetto al centro ruotando il busto, non le braccia.")),
            listOf("Obiettivo: 24–35 mm.",
                "Fuoco: AF-C col volto; con le lenti manuali la distanza non cambia: mettila una volta e basta.",
                "Girando passi dal controluce alla luce piena: scegli un'ora con luce morbida, o un'esposizione di mezzo."),
            listOf("La distanza che cambia durante il giro.",
                "Il soggetto che esce dal centro.",
                "Uno sfondo vuoto: senza niente dietro il giro non si nota."),
            24.0, aperture = 2.8, also = listOf("Orbita a 360°", "360° shot"),
            extras = listOf(30.0, 100.0, 170.0, 235.0, 300.0).map { val a = Math.toRadians(it); tree(7.0 * sin(a), 7.0 * cos(a), 4.4, 2.0) },
            subject = { standing() },
            pose = { s -> val a = lerp(0.0, 2 * PI, s); Pose.look(P3(2.8 * sin(a), -2.8 * cos(a), 1.55), P3(0.0, 0.0, 1.4)) }),

        Move("arc", "Arc shot", "Carrellata ad arco: un pezzo di giro", Part.TRAVEL,
            "Ti sposti su un arco attorno al soggetto, per un quarto di giro o poco più.",
            "È un'orbita corta e lenta: il punto di vista cambia, lo sfondo scivola dietro e il soggetto resta al centro. In un " +
                "dialogo passa da sopra la spalla dell'altro al profilo; dà vita a una scena ferma senza distrarre.",
            Way(Level.EASY, listOf(
                "Modalità PF: ruoti mentre cammini di lato.",
                "Stessa distanza dal soggetto per tutto l'arco: immagina una corda tesa fra voi.",
                "Passo incrociato, lento, col busto verso il soggetto.")),
            Way(Level.MEDIUM, listOf(
                "Pochi passi di lato, ginocchia piegate, cinghia tesa.",
                "Ruota il busto per tenere il soggetto al centro.",
                "Grandangolo e SteadyShot «Attivo».")),
            listOf("Obiettivo: 35–50 mm.",
                "Fuoco: AF-C col volto; la distanza non cambia, va bene anche il manuale.",
                "Girando cambia la luce: guarda che il viso non finisca in controluce."),
            listOf("Avvicinarsi o allontanarsi lungo l'arco.",
                "Un arco veloce: deve quasi non notarsi."),
            35.0, aperture = 2.8,
            extras = listOf(Thing(Thing.Kind.PERSON, P3(0.45, -1.3), 1.72, 0.5, 0.0), tree(-3.5, 4.0), tree(3.8, 5.5, 5.0, 2.4), house(-2.0, 11.0, 5.0, 7.0)),
            subject = { standing() },
            pose = { s -> val a = lerp(-0.12, 1.25, s); Pose.look(P3(3.0 * sin(a), -3.0 * cos(a), 1.6), P3(0.0, 0.0, 1.5)) }),

        Move("crane", "Boom", "Dolly, jib, gru: su e giù, finto drone", Part.HEIGHT,
            "Sali dal basso verso l'alto inclinando la camera in giù.",
            "Salendo la scena si apre e il soggetto si vede dall'alto, come con una gru o un drone. Con un grandangolo sembra " +
                "una ripresa aerea. Al contrario, scendendo, la figura si rivela. Al cinema si fa col braccio (dolly o jib, piccolo) " +
                "o con la gru (grande).",
            Way(Level.MEDIUM, listOf(
                "Parti col gimbal basso, vicino a terra: impugnatura capovolta (modalità «torcia», se c'è).",
                "Alza piano le braccia sopra la testa mentre inclini la camera in giù (PTF, o con la levetta).",
                "Un'asta sotto il gimbal fa salire di più.",
                "Parti da dietro un cespuglio o un muretto: sembra ancora di più un drone.")),
            Way(Level.MEDIUM, listOf(
                "Parti accovacciato, la camera con due mani.",
                "Alzati piano e solleva le braccia, inclinando la camera in giù.",
                "Grandangolo e SteadyShot «Attivo».",
                "Meglio corta e pulita che alta e mossa.")),
            listOf("Obiettivo: 16–20 mm, il più largo che hai.",
                "Fuoco: col grandangolo a f/5.6–f/8 è a fuoco quasi tutto, va bene anche il manuale.",
                "50p per rallentare: la salita sembra più lenta e grande."),
            listOf("Salire senza inclinare: alla fine si vede solo cielo.",
                "Le braccia che tremano in cima: fermati prima di essere stanco."),
            16.0, english = "boom crane shot", diagram = Diagram.SIDE, aperture = 5.6, also = listOf("Crane up", "Jib shot"),
            extras = listOf(Thing(Thing.Kind.BUSH, P3(0.0, -2.5), 0.75, 1.6), tree(-2.8, 1.5), tree(3.0, 2.6, 5.0, 2.4)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-3.3, -4.3, s), lerp(0.35, 2.7, s)), P3(0.0, 0.0, lerp(1.35, 0.5, s))) }),

        Move("crane-down", "Crane down", "Gru in discesa", Part.HEIGHT,
            "Scendi dall'alto fino all'altezza degli occhi del soggetto.",
            "Si parte dalla vista d'insieme e si arriva al personaggio: è un modo classico di aprire una scena e di portare chi " +
                "guarda dentro la storia.",
            Way(Level.MEDIUM, listOf(
                "Parti con le braccia in alto (meglio con un'asta), gimbal capovolto in modalità «torcia» se serve.",
                "Scendi piano e intanto alza la camera (PTF o levetta) finché guarda dritto.",
                "Arriva all'altezza degli occhi e fermati.")),
            Way(Level.MEDIUM, listOf(
                "Braccia sopra la testa, schermo girato in giù.",
                "Abbassa le braccia piano, piegando anche le ginocchia.",
                "Grandangolo e SteadyShot «Attivo».")),
            listOf("Obiettivo: 16–24 mm.",
                "Fuoco: col grandangolo a f/5.6 è a fuoco quasi tutto; oppure AF-C col volto.",
                "50p per rallentare."),
            listOf("Arrivare giù con la camera ancora inclinata.",
                "Partire troppo in alto con le braccia: tremano."),
            20.0, diagram = Diagram.SIDE, aperture = 5.6, extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-5.0, -3.0, s), lerp(4.6, 1.55, s)), P3(0.0, 0.0, lerp(0.3, 1.5, s))) }),

        Move("crane-over", "Crane over", "Gru che scavalca un ostacolo", Part.HEIGHT,
            "Sali sopra un muro o una siepe e scopri cosa c'è dietro.",
            "Il muro nasconde, poi la camera lo scavalca e la scena appare: è uno svelamento dall'alto, con l'attesa e la " +
                "sorpresa.",
            Way(Level.MEDIUM, listOf(
                "Parti vicino al muro, con la camera all'altezza del muro o poco sotto.",
                "Alza le braccia (meglio con un'asta) e inclina in giù mentre sali.",
                "Modalità PTF, o la levetta per inclinare.")),
            Way(Level.MEDIUM, listOf(
                "Parti accovacciato dietro un muretto o una siepe bassa.",
                "Alzati piano e solleva la camera, inclinandola un po' in giù.",
                "SteadyShot «Attivo».")),
            listOf("Obiettivo: 16–24 mm.",
                "Fuoco: sul soggetto oltre il muro: area «Tracking», o fuoco manuale già lì.",
                "Oltre il muro può esserci più luce: un'esposizione di mezzo."),
            listOf("Un muro troppo alto per le tue braccia.",
                "Il fuoco che resta sul muro."),
            20.0, diagram = Diagram.SIDE,
            extras = (-5..5).map { Thing(Thing.Kind.WALL, P3(it * 0.6, -1.6), 1.8, 0.62, PI) } + listOf(tree(-3.0, 3.5), tree(3.2, 4.5, 5.0, 2.4)),
            subject = { standing(0.0, 2.2) },
            pose = { s -> Pose.look(P3(0.0, lerp(-2.7, -2.2, s), lerp(1.0, 3.7, s)), P3(0.0, 2.2, lerp(1.3, 0.9, s))) }),

        Move("pedestal", "Pedestal", "La camera sale dritta, senza inclinarsi", Part.HEIGHT,
            "La camera sale o scende in verticale e continua a guardare dritto.",
            "Cambia l'altezza ma non lo sguardo: le cose entrano ed escono dal basso e dall'alto dell'inquadratura. Serve per " +
                "passare dalle mani al viso, o per scoprire qualcosa sopra una siepe o un tavolo.",
            Way(Level.EASY, listOf(
                "Modalità Lock: la camera resta dritta mentre sali.",
                "Alza le braccia piano, oppure piega e distendi le ginocchia.",
                "Al cinema è la colonna del carrello (il «pedestal») che sale.")),
            Way(Level.MEDIUM, listOf(
                "Gomiti stretti, sali distendendo le gambe, non le braccia.",
                "Ancora meglio: un treppiede con la colonna centrale a manovella.",
                "SteadyShot «Attivo».")),
            listOf("Obiettivo: 24–50 mm.",
                "La livella digitale aiuta a tenerla dritta.",
                "Fuoco: AF-C sul soggetto."),
            listOf("Inclinare mentre sali: diventa un boom.",
                "Salire a scatti."),
            35.0, diagram = Diagram.SIDE, aperture = 2.8,
            extras = (-3..3).map { Thing(Thing.Kind.BUSH, P3(it * 0.75, -1.2), 1.15, 0.95) } + listOf(tree(-3.0, 3.0), tree(3.4, 4.0, 5.0, 2.4)),
            subject = { standing() },
            pose = { s -> Pose(P3(0.0, -4.2, lerp(0.75, 2.0, s)), 0.0, 0.0) }),

        Move("slide", "Slide", "Laterale, parallelo al soggetto", Part.TRAVEL,
            "Scorri di lato senza ruotare la camera: il soggetto attraversa l'inquadratura.",
            "Come su un binario: la camera guarda sempre dritta e si sposta, e quello che è vicino scorre più veloce di quello " +
                "lontano. Elegante per presentare un soggetto fermo, un tavolo, un oggetto.",
            Way(Level.EASY, listOf(
                "Modalità Lock: la camera guarda sempre nella stessa direzione.",
                "Passo laterale incrociato, lento e costante.",
                "Un metro o due bastano.")),
            Way(Level.MEDIUM, listOf(
                "Passo laterale con le ginocchia piegate, camera contro il corpo.",
                "Ancora meglio: appoggiala su un tavolo o un muretto e falla scivolare.",
                "SteadyShot «Attivo».")),
            listOf("Obiettivo: 35–50 mm.",
                "Fuoco: sul soggetto, AF-C o manuale (la distanza cambia poco).",
                "Tempo: 1/50 a 25p."),
            listOf("Ruotare mentre ci si sposta: allora è una parallasse.",
                "Fermarsi a metà con uno scatto."),
            35.0, aperture = 2.8, also = listOf("Slider shot", "Truck shot"),
            extras = listOf(Thing(Thing.Kind.BUSH, P3(-0.9, -1.7), 0.9, 0.9), Thing(Thing.Kind.BUSH, P3(1.6, -1.4), 0.8, 0.8)) +
                (-4..4).map { tree(it * 3.0, 6.5, 4.2 + (it + 4) % 2 * 0.8, 2.3) },
            subject = { standing() },
            pose = { s -> Pose(P3(lerp(-1.6, 1.6, s), -3.2, 1.5), 0.0, -0.02) }),

        Move("push-tilt", "Push-in e tilt", "Avanzare inclinando la camera", Part.TRAVEL,
            "Avanzi e intanto alzi la camera: dai piedi al viso.",
            "Due movimenti insieme: il soggetto si scopre un po' alla volta mentre ti avvicini. Si usa per presentare una " +
                "persona, un edificio alto, un albero. Al contrario, inclinando in giù, si scopre il terreno o un dettaglio.",
            Way(Level.EASY, listOf(
                "Modalità PTF, o PF tenendo la levetta per il tilt.",
                "Parti inquadrando i piedi o il terreno davanti.",
                "Avanza piano e alza la camera insieme, con la stessa calma.",
                "Arriva sul viso e fermati.")),
            Way(Level.MEDIUM, listOf(
                "Gomiti stretti, inclina la camera coi polsi mentre avanzi.",
                "Pochi passi; grandangolo e SteadyShot «Attivo».")),
            listOf("Obiettivo: 24–35 mm.",
                "Fuoco: area «Tracking» sul soggetto; il volto arriva alla fine.",
                "Tempo: 1/50 a 25p."),
            listOf("Alzare troppo presto: il viso arriva prima della fine del movimento.",
                "Avanzare a scatti mentre si pensa al tilt."),
            24.0, diagram = Diagram.SIDE, aperture = 2.8, extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-6.0, -2.2, s), 1.5), P3(0.0, 0.0, lerp(0.1, 1.6, s))) }),

        Move("parallax", "Parallax", "Parallasse, la profondità", Part.TRAVEL,
            "Ti sposti di lato tenendo il soggetto al centro: davanti e dietro scorrono.",
            "Le cose vicine corrono, il soggetto resta fermo e lo sfondo va dall'altra parte: si vede la profondità, come in 3D. " +
                "Basta poco movimento.",
            Way(Level.EASY, listOf(
                "Modalità PF: mentre ti sposti di lato ruoti per tenere il soggetto al centro.",
                "Metti qualcosa vicino all'obiettivo: foglie, erba alta, una ringhiera.",
                "Spostati di uno o due metri, lento e costante.")),
            Way(Level.MEDIUM, listOf(
                "Spostamento corto, 50 cm–1 m, come uno slider.",
                "Gomiti appoggiati, o il corpo che ruota sui piedi fermi.",
                "Riprendi a 50p e rallenta.")),
            listOf("Obiettivo: 35–85 mm: più è lungo, più lo sfondo si stacca.",
                "Diaframma aperto (f/2–f/2.8) per sfocare il primo piano.",
                "Fuoco: AF-C sul soggetto, o manuale."),
            listOf("Niente in primo piano: senza, la parallasse non si vede.",
                "Andare veloci: il primo piano diventa una macchia."),
            50.0, english = "parallax shot camera", aperture = 2.0, also = listOf("Parallax shot"),
            extras = (-5..5).map { Thing(Thing.Kind.PLANT, P3(it * 0.9, -2.5), 0.8 + (it + 5) % 3 * 0.1, 0.45) } +
                (-4..4).map { tree(it * 3.0, 7.0, 4.2 + (it + 4) % 2 * 0.8, 2.3) },
            subject = { standing() },
            pose = { s -> Pose.look(P3(lerp(-1.8, 1.8, s), -3.6, 1.05), P3(0.0, 0.0, 1.35)) }),

        Move("car", "Camera car", "Dall'auto, col gimbal dal finestrino", Part.TRAVEL,
            "La camera è su un'auto e corre accanto a chi si muove.",
            "La velocità vera: lo sfondo vola via, e chi corre, va in bici o a cavallo resta nell'inquadratura. Al cinema la " +
                "camera è montata sull'auto; tu puoi riprendere dal finestrino col gimbal.",
            Way(Level.MEDIUM, listOf(
                "Dal sedile del passeggero, mai da chi guida: gimbal fuori dal finestrino, braccia appoggiate.",
                "Modalità Lock o PF lenta: il gimbal toglie le scosse della strada.",
                "L'auto alla stessa velocità del soggetto, su una strada liscia e senza traffico.",
                "Tieni forte il gimbal e mettigli una cinghia: il vento lo spinge.")),
            Way(Level.HARD, listOf(
                "A mano dal finestrino trema molto: SteadyShot «Attivo» e grandangolo.",
                "Appoggia le braccia al finestrino, non la camera.")),
            listOf("Obiettivo: 24–35 mm.",
                "Tempo: 1/50 a 25p: lo sfondo mosso dà la velocità.",
                "Fuoco: area «Tracking» sul soggetto."),
            listOf("Riprendere mentre si guida.",
                "Una strada con le buche: il gimbal non le toglie tutte.",
                "La camera fuori dal finestrino senza cinghia."),
            28.0, english = "camera car tracking shot", aperture = 2.8,
            extras = (-8..8).map { tree(6.0, it * 4.0, 4.6 + (it + 8) % 3 * 0.6, 2.6) } + (-5..5).map { Thing(Thing.Kind.POLE, P3(-1.7, it * 6.0 + 1), 2.6, 0.14) },
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(-12.0, 12.0, s)), 1.75, 0.5, facing = 0.0, walking = moving(s)) },
            pose = { s -> val y = lerp(-12.0, 12.0, s); Pose.look(P3(-3.4, y, 1.4), P3(0.0, y, 1.25)) }),

        Move("double-dolly", "Double dolly", "Il soggetto scivola insieme alla camera", Part.TRAVEL,
            "Soggetto e camera si muovono insieme, tutti e due su un carrello: lui sembra galleggiare.",
            "Il soggetto non cammina ma avanza: il mondo gli scorre attorno e lui resta sospeso, fermo nell'inquadratura. È lo " +
                "stile di Spike Lee: sogno, smarrimento, un momento fuori dal tempo.",
            Way(Level.MEDIUM, listOf(
                "Al cinema il soggetto sta su un carrello; tu puoi usare uno skate, un monopattino, una sedia con le ruote.",
                "Tu davanti, all'indietro alla stessa velocità, col gimbal in modalità PF (o seduto su un altro mezzo con le ruote).",
                "Inquadra dalla vita in su: il mezzo sotto non si deve vedere.")),
            Way(Level.HARD, listOf(
                "A mano, camminando all'indietro, i tuoi passi si vedono: siediti su qualcosa con le ruote e fatti spingere.",
                "Grandangolo e SteadyShot «Attivo».")),
            listOf("Obiettivo: 35–50 mm.",
                "Fuoco: AF-C col volto; la distanza resta uguale.",
                "Tempo: 1/50 a 25p."),
            listOf("Il soggetto che si muove o dondola: deve stare fermo, come una statua.",
                "Camera e soggetto a velocità diverse."),
            35.0, aperture = 2.8, extras = avenue,
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(4.5, 0.5, s)), 1.75, 0.5, facing = PI) },
            pose = { s -> val y = lerp(4.5, 0.5, s); Pose.look(P3(0.0, y - 2.3, 1.55), P3(0.0, y, 1.5)) }),

        Move("walk-talk", "Walk and talk", "Due persone parlano camminando", Part.TRAVEL,
            "Due persone camminano e parlano; la camera le precede all'indietro.",
            "Il dialogo prende ritmo e intanto si vede il posto: la storia va avanti senza un momento fermo. È tipico delle serie " +
                "(«West Wing»): tante informazioni, tanta energia.",
            Way(Level.MEDIUM, listOf(
                "Modalità PF, gimbal all'altezza del petto, all'indietro davanti a loro.",
                "Qualcuno ti guida con una mano sulla spalla.",
                "Tieni sempre la stessa distanza: sono loro a regolare il passo su di te.",
                "Inquadrali tutti e due, dalla vita in su.")),
            Way(Level.HARD, listOf(
                "Camminare all'indietro senza tremare è difficile: grandangolo e SteadyShot «Attivo».",
                "Passi corti, strisciando i piedi.",
                "Inquadra un po' più largo e stringi in montaggio.")),
            listOf("Obiettivo: 24–35 mm.",
                "Fuoco: AF-C col volto; con due persone f/4–f/5.6, così sono a fuoco tutte e due.",
                "Audio: il microfono sulla camera prende anche i tuoi passi: meglio due microfoni lavalier."),
            listOf("Le due persone a distanze diverse dalla camera: una è sfocata.",
                "Il percorso non provato: si inciampa a metà battuta."),
            28.0, extras = avenue,
            crowd = { s -> listOf(Thing(Thing.Kind.PERSON, P3(0.42, lerp(4.5, 0.5, s) + 0.1), 1.82, 0.5, PI, walking = moving(s))) },
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(-0.4, lerp(4.5, 0.5, s)), 1.7, 0.5, facing = PI, walking = moving(s)) },
            pose = { s -> val y = lerp(4.5, 0.5, s); Pose.look(P3(0.0, y - 2.9, 1.55), P3(0.0, y, 1.45)) }),

        Move("pass-through", "Pass-through", "Attraverso una porta, una finestra, un passaggio", Part.TRAVEL,
            "La camera passa attraverso un'apertura: una porta, una finestra, un cancello.",
            "Da fuori a dentro (o al contrario) in una ripresa sola: unisce due spazi e porta chi guarda dentro la scena. Col " +
                "drone si passa anche fra i rami o sotto un ponte.",
            Way(Level.MEDIUM, listOf(
                "Modalità Lock o PF, gimbal basso e in avanti.",
                "Avanza dritto e costante: l'apertura deve passare al centro.",
                "Prova prima senza riprendere: braccia e gimbal devono passare.",
                "Per una finestra: passi il gimbal a qualcuno dall'altra parte.")),
            Way(Level.MEDIUM, listOf(
                "Pochi passi lenti, camera davanti al petto.",
                "Grandangolo: l'apertura sembra più grande e il passaggio più fluido.",
                "SteadyShot «Attivo».")),
            listOf("Obiettivo: 16–24 mm.",
                "Fuori e dentro la luce è diversa: S-Log3 o HLG, e un'esposizione di mezzo.",
                "Fuoco: AF-C sul soggetto; con le lenti manuali f/8 e fuoco a 3 m."),
            listOf("Toccare lo stipite.",
                "Rallentare proprio nel passaggio: è il momento che deve scorrere."),
            20.0, aperture = 5.6,
            extras = doorway + listOf(tree(-2.8, 2.0), tree(3.0, 3.5, 5.0, 2.4), house(0.8, 11.0, 5.5, 7.0)),
            subject = { standing(0.0, 2.5) },
            pose = { s -> Pose.look(P3(0.0, lerp(-6.0, 0.4, s), 1.45), P3(0.0, 2.5, 1.35)) }),

        Move("car-mount", "Car mount", "La camera fissata all'auto", Part.TRAVEL,
            "La camera è fissata alla carrozzeria e viaggia con l'auto.",
            "L'auto resta ferma nell'inquadratura e la strada vola via: si sente la velocità come chi è a bordo. Si monta sul " +
                "cofano, sulla fiancata, o dentro verso chi guida.",
            Way(Level.MEDIUM, listOf(
                "Qui il gimbal non serve: la camera deve muoversi con l'auto. Serve un supporto a ventosa robusto, meglio tre.",
                "Se monti il gimbal sull'auto, modalità Lock: toglie le vibrazioni piccole.",
                "Sempre una cinghia di sicurezza in più.",
                "Prova piano in un parcheggio, prima di andare in strada.")),
            Way(Level.MEDIUM, listOf(
                "Il modo più semplice: dentro, la camera fissata al poggiatesta o appoggiata al cruscotto, verso chi guida.",
                "Mai fuori dal finestrino tenuta a mano, a velocità alta.",
                "Riprende chi non guida.")),
            listOf("Obiettivo: 16–24 mm.",
                "SteadyShot «Attivo» contro le vibrazioni.",
                "Tempo: 1/50 a 25p, la strada mossa dà la velocità; di giorno serve un filtro ND.",
                "Fuoco: manuale, fisso sull'auto o su chi guida."),
            listOf("Ventose su superfici sporche o curve: si staccano.",
                "Riprendere mentre si guida.",
                "Strade aperte senza permessi: meglio una strada privata o chiusa."),
            20.0, aperture = 5.6, extras = road,
            subject = { s -> drive(lerp(-40.0, 45.0, s), LANE).let { (at, h) -> car(at, h) } },
            pose = { s ->
                riding(lerp(-40.0, 45.0, s), 1.45, -1.8, 1.2, P3(0.1, 12.0, 0.65), 0.004 * sin(s * 700))
            }),

        Move("chase-car", "Chase car", "Un'auto ne insegue un'altra", Part.TRAVEL,
            "Da un'auto riprendi un'altra auto che corre davanti.",
            "L'inseguimento: l'auto davanti resta al centro, la strada scorre ai lati e sotto. Dà velocità e tensione; al cinema " +
                "la camera sta su un braccio montato su un'auto apposta.",
            Way(Level.MEDIUM, listOf(
                "Dal sedile del passeggero, o dal bagagliaio aperto di un'auto davanti (per riprendere chi segue).",
                "Modalità Lock o PF lenta, braccia appoggiate, cinghia al gimbal.",
                "Le due auto alla stessa velocità, su una strada chiusa o senza traffico.")),
            Way(Level.HARD, listOf(
                "A mano trema: braccia appoggiate, SteadyShot «Attivo».",
                "Riprese corte, a bassa velocità.")),
            listOf("Obiettivo: 24–50 mm: col tele l'auto davanti sembra più vicina.",
                "Tempo: 1/50 a 25p, e un filtro ND di giorno.",
                "Fuoco: area «Tracking» sull'auto."),
            listOf("Chi guida che si distrae per la ripresa.",
                "Velocità alte su strade aperte: si fa solo in sicurezza e coi permessi."),
            35.0, extras = road,
            crowd = { s -> listOf(drive(lerp(90.0, -70.0, s), -LANE).let { (at, h) -> car(at, h + PI) }) },
            subject = { s -> drive(lerp(-45.0, 55.0, s), LANE).let { (at, h) -> car(at, h) } },
            pose = { s ->
                val y = lerp(-45.0, 55.0, s)
                // anche chi insegue segue la curva
                Pose.look(drive(y - 9.5, LANE - 0.4).first + P3(0.0, 0.0, 1.7), drive(y + 2.0, LANE).first + P3(0.0, 0.0, 0.9), 0.003 * sin(s * 640))
            }),

        // ---- verticali e aerei

        Move("low", "Low mode", "Under-slung: rasoterra", Part.HEIGHT,
            "Avanzi con la camera a un palmo da terra.",
            "Il terreno corre sotto l'obiettivo e il soggetto, visto dal basso, sembra più grande e importante. Dà energia anche " +
                "a una camminata normale.",
            Way(Level.EASY, listOf(
                "Impugnatura capovolta (modalità «torcia» o under-slung), la camera a 20–30 cm da terra.",
                "Modalità PF o Lock, con la camera un po' inclinata in su.",
                "Cammina in avanti col passo «ninja»; le braccia tese aiutano.")),
            Way(Level.MEDIUM, listOf(
                "Camera bassa con due mani, braccia tese.",
                "Avanza lento, piegato sulle ginocchia.",
                "SteadyShot «Attivo» e grandangolo.")),
            listOf("Obiettivo: 16–24 mm.",
                "Lo schermo girato in su, o il video dal vivo su Ciak.",
                "Fuoco: AF-C sul soggetto; con le lenti manuali f/8 e fuoco a 2–3 m."),
            listOf("Toccare terra: un colpo e la ripresa è da buttare.",
                "La camera dritta in avanti: inclinala un po' in su, se no si vede solo terreno."),
            20.0, english = "gimbal low mode shot", diagram = Diagram.SIDE,
            extras = listOf(-6.0, -4.2, -2.4).flatMap { listOf(Thing(Thing.Kind.BUSH, P3(-1.1, it), 0.35, 0.5), Thing(Thing.Kind.BUSH, P3(1.1, it + 0.9), 0.3, 0.45)) } +
                listOf(tree(-3.0, 2.5), tree(2.8, 3.5, 5.0, 2.4)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-7.5, -2.3, s), 0.22), P3(0.0, 0.0, 1.2)) }),

        Move("high", "High mode", "Camera in alto, sopra la testa", Part.HEIGHT,
            "Tieni il gimbal alto, sopra la testa: passi sopra la gente e gli ostacoli.",
            "Da più in alto del solito si vede oltre la folla, una siepe o un tavolo, e la scena si capisce meglio. È anche un " +
                "buon inizio per un finto drone.",
            Way(Level.MEDIUM, listOf(
                "Braccia in alto, gimbal dritto o capovolto (modalità «torcia») per avere la camera più su.",
                "Un'asta di prolunga aggiunge un metro.",
                "Modalità PF, camera un po' inclinata in giù.",
                "Guarda lo schermo girato in giù, o il video dal vivo su Ciak.")),
            Way(Level.HARD, listOf(
                "Braccia tese sopra la testa, schermo girato in giù.",
                "Le braccia si stancano presto: riprese corte.",
                "Grandangolo e SteadyShot «Attivo».")),
            listOf("Obiettivo: 16–24 mm.",
                "Fuoco: col grandangolo a f/5.6–f/8 è a fuoco quasi tutto.",
                "Lo schermo della A7 IV si apre di lato e si gira: lo vedi anche da sotto."),
            listOf("Camera dritta in avanti: inclinala in giù, se no vedi solo le teste davanti.",
                "Braccia stanche che tremano: fermati prima."),
            20.0, english = "gimbal high mode shot", diagram = Diagram.SIDE, aperture = 5.6,
            extras = listOf(P3(-0.7, -2.3) to 1.72, P3(0.6, -2.0) to 1.8, P3(-0.2, -1.5) to 1.66, P3(1.2, -1.2) to 1.85, P3(-1.3, -1.0) to 1.7)
                .map { (at, h) -> Thing(Thing.Kind.PERSON, at, h, 0.5, 0.0) } + square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-7.0, -3.4, s), 2.6), P3(0.0, 0.0, 1.0)) }),

        Move("drone", "Aerea", "Col drone: la scala del posto", Part.HEIGHT,
            "Dall'alto, col drone: si vede il posto intero.",
            "Una ripresa aerea apre la scala geografica: il soggetto diventa piccolo nel paesaggio e si capisce dove siamo. " +
                "È l'apertura classica (establishing shot) e dà un respiro epico.",
            Way(Level.HARD, listOf(
                "Col gimbal non si fa: serve il drone (lo trovi in «Col drone»).",
                "Il più vicino è il Boom con un'asta, o una panoramica da un punto alto.")),
            Way(Level.HARD, listOf(
                "A mano non si fa: il modo più vicino è salire in un punto alto e fare una panoramica.")),
            listOf("Questa la fa il drone, non la Sony.",
                "Per montarle insieme: stessi fotogrammi (25p o 50p) e un profilo simile (S-Log3 con un log, o HLG)."),
            listOf("Volare sopra le persone.",
                "Muoversi veloce: dall'alto ogni movimento si nota, vai piano."),
            24.0, english = "aerial drone shot", diagram = Diagram.SIDE, aperture = 2.8, also = listOf("Ripresa aerea", "Aerial shot"),
            extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-24.0, -14.0, s), lerp(5.0, 24.0, s)), P3(0.0, lerp(4.0, 10.0, s), 0.0)) }),

        Move("aerial-pullback", "Aerial pullback", "Il drone si allontana e sale", Part.HEIGHT,
            "Dal soggetto, il drone vola all'indietro e sale: il posto si apre attorno.",
            "Il soggetto diventa sempre più piccolo nel paesaggio: solitudine, la fine di una storia, o semplicemente «ecco " +
                "dove siamo». È un finale classico.",
            Way(Level.HARD, listOf(
                "Col gimbal non si fa: serve il drone (lo trovi in «Col drone»).",
                "Il più vicino è un pull-out a piedi, partendo un po' in alto.")),
            Way(Level.HARD, listOf(
                "A mano non si fa: un pull-out col grandangolo è la cosa più vicina.")),
            listOf("Questa la fa il drone, non la Sony.",
                "Per montarle insieme: stessi fotogrammi (25p o 50p) e un profilo simile."),
            listOf("Partire troppo vicino alla persona: le eliche sono pericolose.",
                "Ostacoli dietro: il drone vola all'indietro, controlla prima."),
            24.0, diagram = Diagram.SIDE, aperture = 5.6, extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-2.6, -46.0, s), lerp(2.2, 36.0, s)), P3(0.0, 0.0, 1.2)) }),

        Move("fpv", "FPV", "Il drone da corsa che vola fra le cose", Part.HEIGHT,
            "Un drone piccolo e veloce, guidato con gli occhiali, vola basso fra alberi, persone e aperture.",
            "Un volo unico e continuo, vicino alle cose, con curve inclinate e tuffi: energia pura. Si usa per presentare un " +
                "posto, una gara, un evento, o per entrare in un edificio senza stacchi.",
            Way(Level.HARD, listOf(
                "Col gimbal non si fa: serve un drone FPV (lo trovi in «Col drone»).",
                "La cosa più vicina: correre col gimbal in modalità FPV, che segue anche le inclinazioni.")),
            Way(Level.HARD, listOf(
                "A mano non si fa.",
                "Puoi imitarne un pezzo correndo col grandangolo e inclinando la camera nelle curve.")),
            listOf("La A7 IV è troppo pesante per un FPV piccolo: di solito si usa una camera leggera, tipo action cam.",
                "Per montarle insieme: stessi fotogrammi e un profilo simile."),
            listOf("Volare vicino alle persone senza esperienza e senza protezioni.",
                "Curve a scatti: il volo deve essere continuo."),
            16.0, aperture = 5.6,
            extras = listOf(tree(-3.9, -12.0, 5.0, 2.4, Thing.Tree.BIRCH), tree(-0.6, -12.6, 4.6, 2.2, Thing.Tree.OAK), tree(4.6, -19.0, kind = Thing.Tree.PINE), tree(1.0, -21.5, kind = Thing.Tree.OAK), tree(-3.0, 3.0), tree(3.4, 4.0, 5.0, 2.4)),
            subject = { standing() },
            pose = { s ->
                val p = fpvAt(s)
                val d = fpvAt(s + 0.01) - fpvAt(s - 0.01)
                val ahead = fpvAt(s + 0.02) - p
                val behind = p - fpvAt(s - 0.02)
                val turn = atan2(ahead.x, ahead.y) - atan2(behind.x, behind.y)
                val look = Pose.look(p, P3(0.0, 0.0, 1.4))
                val k = smooth((s - 0.7) / 0.3)
                Pose(p, lerp(atan2(d.x, d.y), look.yaw, k), lerp(atan2(d.z, hypot(d.x, d.y)) * 0.5 - 0.1, look.pitch, k),
                    (turn * 3.0).coerceIn(-0.6, 0.6) * (1 - k))
            }),

        Move("earth-zoom", "Earth zoom", "Dal cielo fino al soggetto", Part.HEIGHT,
            "Da altissimo si scende in un colpo solo fino al soggetto.",
            "Collega la scala più grande (il mondo, la città) a una persona sola: «fra tutti, proprio lui». È quasi sempre un " +
                "effetto digitale, con le immagini dei satelliti all'inizio e una ripresa col drone alla fine.",
            Way(Level.HARD, listOf(
                "Col gimbal non si fa: si monta in post-produzione, con l'ultima parte girata col drone (vedi «Col drone»).",
                "Il più vicino: dall'alto di una scala o di un balcone, scendendo sul soggetto.")),
            Way(Level.HARD, listOf(
                "A mano si gira solo il pezzo finale: dall'alto di una scala o di un balcone, scendendo sul soggetto.")),
            listOf("È un effetto: la Sony gira al massimo la parte finale.",
                "Gira in 4K: puoi ritagliare per unire meglio i pezzi."),
            listOf("Pezzi con luce e colori diversi: lo stacco si vede.",
                "Velocità costante: l'effetto vuole la discesa veloce in alto e lenta alla fine."),
            24.0, diagram = Diagram.SIDE, aperture = 8.0, extras = square,
            subject = { standing() },
            pose = { s ->
                val z = 200.0 * Math.pow(1.6 / 200.0, s)
                val down = lerp(1.52, 0.06, smooth((s - 0.5) / 0.5))
                Pose(P3(0.0, -(z - 1.4) / tan(down), z), 0.0, -down)
            }),

        Move("falling", "Falling camera", "La camera cade", Part.HEIGHT,
            "La camera cade, o sembra cadere, girando su sé stessa.",
            "È lo sguardo di qualcosa o qualcuno che precipita: shock, perdita di controllo, la fine di qualcosa. Spesso finisce " +
                "a terra, ferma, guardando in su.",
            Way(Level.MEDIUM, listOf(
                "Non far cadere la Sony: si finge. Abbassa il gimbal di colpo verso terra e intanto ruota l'asse (modalità FPV).",
                "Finisci appoggiato a terra, inquadrando in su.",
                "Il resto lo fa il montaggio: il mosso, l'accelerazione, il colpo finale col suono.")),
            Way(Level.MEDIUM, listOf(
                "Tieni la camera con due mani e abbassala veloce verso terra, ruotandola.",
                "Per una caduta vera: una camera piccola ed economica, protetta, su un materasso.")),
            listOf("Obiettivo: 16–24 mm.",
                "Tempo: 1/50 o più lento, per il mosso.",
                "Il cavo USB di Ciak: staccalo."),
            listOf("Una caduta vera con la Sony.",
                "Un movimento lento: deve sembrare la gravità, sempre più veloce."),
            20.0, diagram = Diagram.SIDE, blur = true, extras = square,
            subject = { standing(0.0, 1.1) },
            pose = { s ->
                val q = s * s
                Pose.look(P3(0.0, -0.4, lerp(3.0, 0.2, q)), lerp(P3(0.0, 2.2, 0.0), P3(0.0, 1.1, 1.6), q), lerp(0.0, 1.2, q) + 0.25 * sin(q * PI * 3))
            }),

        // ---- camera a mano e gimbal

        Move("static", "Fisso", "Piano fisso: la camera non si muove", Part.STYLE,
            "La camera sta ferma: si muovono solo le cose nell'inquadratura.",
            "Il movimento lo fanno le persone, e chi guarda osserva senza essere guidato: calma, attenzione ai dettagli, a volte " +
                "tensione. È la ripresa più usata: senza dei buoni fissi, anche i movimenti perdono forza.",
            Way(Level.EASY, listOf(
                "Il gimbal non serve; se lo usi, modalità Lock e appoggialo da qualche parte.",
                "Meglio un treppiede: anche il gimbal in mano si muove un po'.")),
            Way(Level.MEDIUM, listOf(
                "Treppiede, o la camera appoggiata a un muretto o a un tavolo.",
                "A mano: SteadyShot «Attivo», gomiti contro il corpo, respiro lento.",
                "Fai entrare e uscire il soggetto dall'inquadratura.")),
            listOf("Sul treppiede: SteadyShot spento, se no può muovere un po' l'immagine.",
                "Fuoco: AF-C sul soggetto che si muove, o manuale dove passa.",
                "Componi con la griglia: nel fisso conta tutta l'inquadratura."),
            listOf("Un fisso che si muove appena: o fermo davvero, o un movimento deciso.",
                "Lasciarlo lungo senza che succeda niente."),
            35.0, english = "static shot", aperture = 2.8, also = listOf("Piano fisso", "Static shot"), extras = square,
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(lerp(-2.0, 2.0, s), 1.0), 1.75, 0.5, facing = PI / 2, walking = moving(s)) },
            pose = { _ -> Pose.look(P3(0.0, -4.5, 1.5), P3(0.0, 1.0, 1.2)) }),

        Move("shoulder", "A spalla", "Camera a mano: urgenza e realismo", Part.STYLE,
            "La camera in mano o sulla spalla, che si muove col tuo corpo.",
            "Il tremolio è voluto: dà urgenza, realismo, nervosismo, come in un documentario o in una scena d'azione. Chi " +
                "guarda si sente lì, dentro la scena.",
            Way(Level.MEDIUM, listOf(
                "Il gimbal rende tutto fluido e galleggiante, come una steadicam: è l'opposto, un'altra sensazione.",
                "Per l'effetto a mano spegnilo, o usa la modalità FPV con la risposta più veloce.")),
            Way(Level.EASY, listOf(
                "Tieni la camera vicino al corpo, una mano sotto l'obiettivo.",
                "Segui l'azione col corpo, non solo con le braccia.",
                "Ginocchia piegate e respiro lento: il tremolio deve essere vivo, non caotico.",
                "SteadyShot «Standard» per tenerne un po', «Attivo» per meno.")),
            listOf("Obiettivo: 24–35 mm: col grandangolo il tremolio si sente meno.",
                "SteadyShot: «Standard» o «Attivo».",
                "Fuoco: AF-C col volto e il riconoscimento del soggetto."),
            listOf("Tremare troppo: chi guarda si stanca, o gli viene la nausea.",
                "Usarla dove la scena è calma: non c'entra."),
            28.0, english = "handheld camera shot", aperture = 2.8, shake = 2.6, also = listOf("Camera a mano", "Handheld"), extras = square,
            subject = { s -> Thing(Thing.Kind.SUBJECT, lerp(P3(-0.6, 0.0), P3(2.2, 2.6), s), 1.75, 0.5, facing = atan2(2.8, 2.6), walking = moving(s)) },
            pose = { s -> val at = lerp(P3(-0.6, 0.0), P3(2.2, 2.6), s); Pose.look(at + P3(-1.6, -1.6, 1.55), at + P3(0.0, 0.0, 1.35)) }),

        Move("floating", "Camera fluttuante", "Floating camera: come in un sogno", Part.STYLE,
            "La camera galleggia: sale e scende piano, ondeggia un po', senza una direzione precisa.",
            "Non è lo sguardo di qualcuno: è sospesa, come in un sogno, in un ricordo, o come un fantasma. Rende un momento " +
                "irreale o poetico.",
            Way(Level.EASY, listOf(
                "Il gimbal è perfetto: modalità PF, o FPV lenta.",
                "Cammina piano, alza e abbassa le braccia dolcemente.",
                "Se il gimbal lo permette (FPV), lascia che l'orizzonte ondeggi un po'.",
                "Niente scatti: tutto lento.")),
            Way(Level.HARD, listOf(
                "A mano è difficile: il tremolio rompe la sensazione.",
                "Grandangolo, SteadyShot «Attivo», e 50p da rallentare in montaggio.")),
            listOf("Obiettivo: 24–35 mm.",
                "50p, o 100p in Full HD, da rallentare: più è lento, più galleggia.",
                "Fuoco: AF-C."),
            listOf("Una direzione precisa: diventa una carrellata.",
                "Velocità che cambia di colpo."),
            28.0, english = "floating camera shot", aperture = 2.0, extras = square,
            subject = { standing() },
            pose = { s ->
                val at = P3(1.4 * sin(PI * s) - 0.4, lerp(-6.0, -2.6, s), 1.45 + 0.4 * sin(2 * PI * s * 0.8))
                Pose.look(at, P3(0.25 * sin(PI * s), 0.0, 1.45), 0.07 * sin(2 * PI * s * 1.3))
            }),

        Move("snorricam", "Snorricam", "La camera legata al corpo dell'attore", Part.STYLE,
            "La camera è fissata al corpo del soggetto, vicina al viso e un po' più in basso: lui cammina veloce, gira su sé stesso " +
                "e resta fermo nel quadro, mentre il mondo gli ruota attorno e sobbalza a ogni passo.",
            "Il soggetto non si muove nell'inquadratura, mentre tutto dietro dondola e scorre: smarrimento, panico, ubriachezza. " +
                "È famosa in «Requiem for a Dream» e «Mean Streets».",
            Way(Level.MEDIUM, listOf(
                "Si imita col gimbal: il soggetto lo tiene lui, col braccio teso verso di sé, come un selfie (modalità Lock).",
                "Grandangolo vicino al viso, un po' sotto il mento e puntato in su; lui cammina in avanti a passo svelto, deciso: è il passo che fa l'effetto.",
                "A metà fagli fare un giro intero su sé stesso, senza muovere il braccio: il mondo gli ruota attorno e il sole entra nell'inquadratura.")),
            Way(Level.MEDIUM, listOf(
                "Il rig vero è un'imbracatura col braccio che porta la camera davanti al viso; ne esistono di economiche.",
                "Più semplice: il soggetto tiene la Sony con due mani, braccia tese, puntata verso di sé, e cammina svelto.",
                "Tienila un po' sotto il viso, che guarda leggermente in su.",
                "Lo schermo girato in avanti, per vedersi.",
                "Mentre cammina può girare su sé stesso: la camera gira con lui. Scegli il posto perché, girando, il sole entri nel quadro.")),
            listOf("Obiettivo: 16–20 mm, vicino al viso.",
                "La Sony pesa: sul corpo serve un supporto solido, o una camera più leggera.",
                "Fuoco: AF-C col volto, o manuale a 60–80 cm."),
            listOf("La camera che si muove rispetto al viso: deve essere rigida.",
                "Camminare piano: lo sfondo non scorre e sembra un ritratto fermo.",
                "Usarla a lungo: stanca."),
            20.0, extras = avenue, clock = Clock(6800L, 0.0, 1.0, even = true),
            subject = { s -> snorriWalker(s) },
            // la camera va col busto: segue il su e giù del corpo, così il viso resta fermo, e a ogni passo sobbalza
            // attorno a lui, così è lo sfondo a saltare
            pose = { s ->
                val who = snorriWalker(s)
                val step = 2 * PI * (SNORRI_FIRST + (who.at.y - SNORRI_FROM) / People.stride(who))
                val bob = 0.021 * People.scale(who) * cos(2 * step - 4 * PI * 0.31)
                val aim = P3(0.0, who.at.y, 1.48 + bob)
                // di lato meno di un grado: la persona si vede sempre di fronte, anche mentre gira
                val side = who.facing + 0.015 * sin(step)
                Pose.look(P3(SNORRI_AHEAD * sin(side), who.at.y + SNORRI_AHEAD * cos(side), aim.z - SNORRI_BELOW + 0.045 * cos(2 * step)),
                    aim, 0.025 * sin(step))
            }),

        Move("robot-arm", "Braccio robotico", "Robotic arm: velocissimo e preciso", Part.STYLE,
            "Un braccio robotico muove la camera velocissima e la ferma al millimetro.",
            "Movimenti impossibili a mano: un giro rapido attorno al soggetto che si ferma di colpo, ripetibile identico. È lo " +
                "stile delle pubblicità di cibo, prodotti e sport, spesso al rallentatore.",
            Way(Level.HARD, listOf(
                "Il braccio robotico è da studio. Col gimbal ne imiti un pezzo: un movimento corto e veloce (FPV o «sport»), poi fermo netto.",
                "Ripetilo più volte: in montaggio scegli il migliore.",
                "Giralo a 100p e rallentalo.")),
            Way(Level.HARD, listOf(
                "A mano un movimento veloce e preciso non viene: meglio uno slider motorizzato.")),
            listOf("100p o 120p per il rallentatore (in 4K la A7 IV ritaglia).",
                "Tempo: almeno 1/200, per avere tutto nitido.",
                "Fuoco: manuale sul soggetto: il movimento è troppo veloce per l'AF."),
            listOf("Movimento veloce senza rallentatore: si vede solo mosso.",
                "Ostacoli sul percorso: prova sempre a vuoto."),
            24.0, english = "robotic arm camera shot", extras = square, clock = Clock(from = 0.14, to = 0.72, even = true),
            subject = { standing() },
            pose = { s ->
                val q = glide(s)
                val a = lerp(-1.0, 1.7, q)
                val r = lerp(1.3, 1.7, q)
                Pose.look(P3(r * sin(a), -r * cos(a), lerp(0.55, 2.0, q)), P3(0.0, 0.0, 1.35))
            }),

        Move("turntable", "Turntable", "Il soggetto gira, la camera no", Part.STYLE,
            "Il soggetto sta su una pedana che gira; la camera è ferma.",
            "Si vede il soggetto da tutti i lati senza muovere la camera: perfetto per i prodotti. Con una persona diventa " +
                "strano e ipnotico, perché lo sfondo resta fermo.",
            Way(Level.EASY, listOf(
                "Il gimbal non serve: camera ferma, sul treppiede.",
                "La pedana: una girevole per prodotti, o un piatto da torta per gli oggetti piccoli.",
                "Velocità lenta e costante: meglio motorizzata.")),
            Way(Level.EASY, listOf(
                "Camera sul treppiede o appoggiata.",
                "Una persona può girare piano su sé stessa a piccoli passi, o su una sedia girevole spinta da qualcuno.")),
            listOf("Obiettivo: 35–85 mm.",
                "Fuoco: manuale, la distanza non cambia.",
                "Luce: girando ogni lato prende una luce diversa; illumina in modo uniforme."),
            listOf("Il soggetto non al centro della pedana: oscilla.",
                "Una pedana che gira a scatti."),
            50.0, aperture = 2.8, extras = square,
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, 0.0), 1.75, 0.5, facing = PI + 2 * PI * s) },
            pose = { _ -> Pose.look(P3(0.0, -3.4, 1.45), P3(0.0, 0.0, 1.2)) }),

        Move("hyperlapse", "Iperlapse", "Hyperlapse: il time-lapse in movimento", Part.STYLE,
            "Una foto ogni passo, poi tutte di seguito: il tempo corre, la camera vola e chi si muove lascia la scia.",
            "Le persone sfrecciano, le nuvole corrono, e la camera attraversa un posto in pochi secondi. Racconta una città, un " +
                "viaggio, un evento lungo.",
            Way(Level.EASY, listOf(
                "Molti gimbal hanno la modalità Hyperlapse o Motionlapse: la fanno da soli, scattando mentre ti sposti.",
                "Altrimenti: scegli un punto da inquadrare sempre, fai un passo (30–50 cm), scatta, e così via.",
                "Servono tante foto: 25 foto fanno un secondo.",
                "Fra una foto e l'altra 2–3 secondi se si muovono persone e auto, anche 5 se riprendi il cielo.")),
            Way(Level.MEDIUM, listOf(
                "Treppiede: spostalo di un passo alla volta, sempre puntato sullo stesso punto, e scatta.",
                "Tieni il punto sempre allo stesso posto della griglia.",
                "Poi si stabilizza in montaggio.")),
            listOf("Foto, non video: tutto in manuale (diaframma, tempo, ISO, bilanciamento del bianco) e fuoco manuale.",
                "Tempo di 1 secondo con un filtro ND davanti: persone e auto vengono mosse, ed è quello che dà la velocità.",
                "Al sole: ISO 100, f/11–f/16 e un ND64 o ND128. Con le nuvole o al tramonto ne basta uno più chiaro.",
                "Intervallo di 2–3 secondi per persone e auto, fino a 5 per le nuvole.",
                "Per il time-lapse da fermo la A7 IV ha la funzione di scatto a intervalli."),
            listOf("Il punto di riferimento che si sposta: tutto balla.",
                "Esposizione automatica: l'immagine sfarfalla."),
            24.0, english = "hyperlapse", aperture = 11.0, extras = boulevard, photos = PHOTOS, exposure = PHOTO_EXPOSURE,
            clock = Clock(8000L, 0.08, 0.92, even = true),
            crowd = { s ->
                (0 until 3).map { k -> Thing(Thing.Kind.CLOUD, P3(lerp(-620.0, 620.0, (shot(s) * 1.5 + k / 3.0) % 1.0), 440.0, 100.0 + k * 25), 90.0, 250.0, tone = k) }
            },
            // il monumento è il punto da tenere: a ogni foto sta esattamente al centro, e da una all'altra ci si avvicina di un passo
            subject = { monument },
            pose = { s -> Pose.look(P3(0.0, lerp(-13.0, 17.0, shot(s)), 1.6), monument.at + P3(0.0, 0.0, 7.0)) }),

        // ---- ottici

        Move("zoom", "Zoom", "Carrello ottico: cambia la focale, la camera sta ferma", Part.OPTICAL,
            "Stringi o allarghi con lo zoom, senza muoverti.",
            "Il soggetto si avvicina ma la prospettiva non cambia: lo sfondo cresce insieme a lui, e lo spazio si comprime. Con " +
                "la carrellata invece lo sfondo resta lontano. Si usa per un dettaglio improvviso, o per un sapore anni '70.",
            Way(Level.EASY, listOf(
                "Serve un obiettivo zoom; bilancia il gimbal a metà zoom, perché l'obiettivo si allunga.",
                "Alcuni gimbal comandano lo zoom della Sony dal cavo, anche lo «Zoom immagine chiara».",
                "Con la ghiera a mano: piano e costante.")),
            Way(Level.EASY, listOf(
                "Meglio appoggiati o sul treppiede: lo zoom ingrandisce anche il tremolio.",
                "Gira la ghiera piano e costante.",
                "Coi fissi la Sony ha lo «Zoom immagine chiara», fino a circa 2×.")),
            listOf("Obiettivo: uno zoom, come un 24–70 o un 70–200.",
                "Fuoco: AF-C; alcuni zoom fotografici perdono il fuoco mentre zoomano.",
                "Esposizione: certi zoom scuriscono un po' alla focale lunga."),
            listOf("Zoom avanti e indietro di continuo: stanca.",
                "Zoom a scatti con la ghiera."),
            24.0, english = "slow zoom shot", aperture = 4.0, zoom = { s -> lerp(24.0, 85.0, s) }, also = listOf("Slow zoom in", "Slow zoom out"),
            extras = square + listOf(house(1.5, 14.0, 5.5, 7.0)),
            subject = { standing() },
            pose = { _ -> Pose.look(P3(0.0, -6.5, 1.55), P3(0.0, 0.0, 1.45)) }),

        Move("crash-zoom", "Crash zoom", "Zoom velocissimo, a schiaffo", Part.OPTICAL,
            "Uno zoom in avanti velocissimo, di colpo, sul soggetto.",
            "Uno schiaffo visivo: sottolinea una reazione, una battuta, un dettaglio. È tipico dei film di arti marziali, degli " +
                "spaghetti western e delle commedie.",
            Way(Level.MEDIUM, listOf(
                "Serve uno zoom: gira la ghiera di scatto, o comanda lo zoom dal gimbal alla velocità massima.",
                "Fermati netto sul soggetto.",
                "Più facile: fallo in montaggio, ingrandendo di colpo un'immagine 4K.")),
            Way(Level.EASY, listOf(
                "Mano sinistra sulla ghiera dello zoom: girala di scatto.",
                "Camera appoggiata o sul treppiede: lo zoom ingrandisce anche il tremolio.")),
            listOf("Obiettivo: uno zoom con la ghiera corta, come un 24–70 o un 24–105.",
                "Fuoco: mettilo sul soggetto alla focale lunga, poi allarga e parti.",
                "Tempo: 1/50 a 25p: il mosso nello zoom aiuta."),
            listOf("Uno zoom lento: è un altro effetto.",
                "Arrivare sfocati."),
            24.0, blur = true, zoom = { s -> lerp(24.0, 105.0, smooth((s - 0.42) / 0.14)) },
            extras = square + listOf(house(1.5, 14.0, 5.5, 7.0)),
            subject = { standing() },
            pose = { _ -> Pose.look(P3(0.0, -7.0, 1.55), P3(0.0, 0.0, 1.55)) }),

        Move("dolly-zoom", "Dolly zoom", "Effetto Vertigo: carrellata e zoom al contrario", Part.OPTICAL,
            "Ti allontani e intanto zoomi: il soggetto resta uguale, lo sfondo si deforma.",
            "Il soggetto non cambia grandezza, ma lo sfondo gli si stringe addosso (o si apre, al contrario): vertigine, shock, " +
                "una rivelazione. È famoso da «La donna che visse due volte» (Vertigo) di Hitchcock.",
            Way(Level.MEDIUM, listOf(
                "Serve uno zoom, e un gimbal che lo comandi o qualcuno alla ghiera.",
                "Indietro piano mentre lo zoom stringe: il soggetto deve restare sempre della stessa grandezza.",
                "Aiutati con la griglia: la testa resta sulla stessa linea.",
                "Si fa anche al contrario: avanti, con lo zoom che allarga.")),
            Way(Level.HARD, listOf(
                "A mano, muoversi e zoomare insieme è difficilissimo.",
                "Meglio la camera su un carrello o un tavolino con le ruote, e una persona allo zoom.",
                "Il trucco: carrellata col grandangolo e lo zoom lo fai dopo, ritagliando in montaggio (meglio in 4K).")),
            listOf("Obiettivo: uno zoom, come un 24–70: da 24 a 70 mm ti allontani di circa tre volte la distanza.",
                "Fuoco: AF-C sul soggetto, che si allontana.",
                "Lo «Zoom immagine chiara» della A7 IV aiuta coi fissi."),
            listOf("Il soggetto che cambia grandezza: zoom e passi non vanno insieme.",
                "Uno sfondo troppo vicino o vuoto: l'effetto non si vede."),
            24.0, aperture = 4.0, zoom = { s -> lerp(24.0, 70.0, s) }, also = listOf("Effetto Vertigo", "Vertigo shot"),
            extras = avenue.filter { it.at.y > 2 } + listOf(house(0.0, 13.0, 5.5, 8.0)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, -2.2 * lerp(24.0, 70.0, s) / 24.0, 1.55), P3(0.0, 0.0, 1.5)) }),

        Move("eye", "Zoom nell'occhio", "Zoom into the eye: dentro lo sguardo", Part.OPTICAL,
            "Ti avvicini e zoomi fino a riempire l'inquadratura con un occhio.",
            "Si entra nella testa del personaggio: un ricordo, un pensiero, un passaggio verso un'altra scena. Spesso l'ultima " +
                "parte, dentro la pupilla, è un effetto digitale.",
            Way(Level.MEDIUM, listOf(
                "Push-in lento verso il viso, mentre lo zoom stringe.",
                "L'ultima parte col macro: un primissimo piano dell'occhio, da attaccare in montaggio.",
                "Il soggetto deve stare fermissimo.")),
            Way(Level.MEDIUM, listOf(
                "Camera sul treppiede col tele, zoom lento verso l'occhio.",
                "Poi il dettaglio con un obiettivo macro, da vicinissimo.",
                "Unisci i pezzi in montaggio, magari con una dissolvenza.")),
            listOf("Obiettivo: un tele (70–200) per il viso e un macro (90 mm) per l'occhio.",
                "Fuoco: AF-C col riconoscimento dell'occhio della A7 IV.",
                "Da vicino la profondità di campo è di pochi millimetri: f/5.6–f/8."),
            listOf("Fuoco sulle ciglia invece che sull'occhio.",
                "Luce piatta: un riflesso nell'occhio (una luce davanti) lo rende vivo."),
            35.0, english = "zoom into eye shot", aperture = 5.6, zoom = { s -> 35.0 * Math.pow(300.0 / 35.0, s) }, extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-4.5, -0.9, s), People.EYE.z), People.EYE) }),
    )

    fun byId(id: String?) = ALL.firstOrNull { it.id == id }
    fun byName(name: String?) = ALL.firstOrNull { it.name == name }

    /**
     * I movimenti cercati scrivendo: nel nome, nella riga in italiano e negli altri nomi. Maiuscole, accenti e trattini non
     * contano, bastano pezzi di parola e devono esserci tutti; prima quelli che li hanno nel nome.
     */
    fun search(query: String): List<Move> {
        val words = plain(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        fun has(text: String) = plain(text).let { t -> words.all { it in t } }
        return ALL.filter { m -> has((listOf(m.name, m.italian) + m.also + listOfNotNull(m.english)).joinToString(" ")) }
            .sortedBy { if (has(it.name)) 0 else 1 }
    }

    private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        .lowercase().replace(Regex("[^a-z0-9]+"), " ")
}
