package app.ciak

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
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

/** Una cosa della scena: in piedi su [at], alta [height] e larga [width]; una persona guarda verso [facing] (come lo yaw). */
data class Thing(val kind: Kind, val at: P3, val height: Double, val width: Double, val facing: Double = PI, val walking: Boolean = false) {
    enum class Kind { SUBJECT, PERSON, TREE, COLUMN, POLE, BUSH, PLANT, HOUSE, WALL, MOUNTAIN, CLOUD }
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

/** Le parti della sezione, come si dividono i movimenti al cinema. */
enum class Part(val title: String, val subtitle: String) {
    ROTATE("Panoramiche", "La camera gira su sé stessa e non si sposta"),
    TRAVEL("Carrellate", "La camera si sposta: avanti, indietro, di lato, attorno"),
    HEIGHT("Verticali e aerei", "Su e giù: braccio, gru, drone"),
    STYLE("Camera a mano e gimbal", "Il modo di portarla cambia la sensazione"),
    OPTICAL("Ottici", "Cambia la focale, non il posto"),
}

/** Il disegno sopra: dall'alto, di lato (per l'altezza) o da dietro la camera (per la rotazione sull'asse). */
enum class Diagram { TOP, SIDE, BACK }

/**
 * Un movimento di ripresa: cosa è, come si fa col gimbal e a mano, cosa mettere sulla Sony e cosa evitare. Il disegno
 * è una scena vera in piccolo: [pose] dice dove sta la Sony e [subject] dove sta il soggetto, da 0 (partenza) a 1
 * (arrivo). [aperture] il diaframma per la sfocatura; [blur] il mosso delle rotazioni velocissime; [zoom] la focale che
 * cambia (altrimenti resta [mm]); [shake] quanto trema a mano.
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
    val extras: List<Thing> = emptyList(),
    val subject: (Double) -> Thing,
    val pose: (Double) -> Pose,
) {
    fun way(gimbal: Boolean) = if (gimbal) this.gimbal else hand
    fun mmAt(s: Double) = zoom?.invoke(s) ?: mm
    fun things(s: Double): List<Thing> = Moves.world + extras + subject(s)
}

/** I movimenti: il catalogo, diviso in [Part]. */
object Moves {
    /** Un giro del disegno, in millesimi: fermo, il movimento, fermo all'arrivo. */
    const val CYCLE = 5600L
    private const val FROM = 0.14
    private const val TO = 0.80

    /** Dove è arrivato il movimento a [t] (0–1 del giro): fermo all'inizio, parte e arriva piano, poi resta fermo. */
    fun progress(t: Double): Double = smooth((t - FROM) / (TO - FROM))

    /** Il punto del giro dove il movimento è a [s]: per ripartire da dove lo si era fermato. */
    fun cycleAt(s: Double): Double {
        var lo = FROM
        var hi = TO
        repeat(40) {
            val mid = (lo + hi) / 2
            if (progress(mid) < s) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    private fun smooth(t: Double): Double {
        val x = t.coerceIn(0.0, 1.0)
        return x * x * (3 - 2 * x)
    }

    private fun lerp(a: Double, b: Double, s: Double) = a + (b - a) * s
    private fun lerp(a: P3, b: P3, s: Double) = a + (b - a) * s
    private fun moving(s: Double) = s > 0.0 && s < 1.0
    private fun standing(x: Double = 0.0, y: Double = 0.0, facing: Double = PI) = Thing(Thing.Kind.SUBJECT, P3(x, y), 1.75, 0.5, facing)

    /** Un numero a caso, ma sempre lo stesso: la scena è uguale ogni volta. */
    private class Dice(private var seed: Long) {
        fun next(): Double {
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            return ((seed ushr 33) and 0x7FFFFFFF) / 2147483647.0
        }
    }

    /** Intorno a tutto: montagne e nuvole lontane, alberi, qualche casa. Lontano, così non intralcia. */
    val world: List<Thing> = buildList {
        for (k in 0 until 9) {
            val a = Math.toRadians(k * 40.0 + 12)
            val d = 230.0 + (k * 37 % 5) * 12
            add(Thing(Thing.Kind.MOUNTAIN, P3(d * sin(a), d * cos(a)), 38.0 + (k * 29 % 4) * 9, 170.0))
        }
        for (k in 0 until 7) {
            val a = Math.toRadians(k * 51.0 + 20)
            val d = 420.0 + (k % 3) * 60
            add(Thing(Thing.Kind.CLOUD, P3(d * sin(a), d * cos(a), 110.0 + (k * 17 % 5) * 18), 26.0, 120.0 + (k % 4) * 30))
        }
        for (k in 0 until 16) {
            val a = Math.toRadians(k * 22.5 + (k * 53 % 9))
            val d = 13.0 + (k * 7 % 5) * 2.2
            add(Thing(Thing.Kind.TREE, P3(d * sin(a), d * cos(a)), 4.5 + (k * 3 % 4) * 0.8, 2.6 + (k % 3) * 0.5))
        }
        add(house(-17.0, 24.0, 5.5, 7.0))
        add(house(21.0, 28.0, 6.5, 8.0))
        add(house(-26.0, -14.0, 5.0, 7.0))
        // il paese, per le riprese dall'alto
        for (k in 0 until 14) {
            val a = Math.toRadians(k * 25.7 + 8)
            val d = 34.0 + (k * 13 % 7) * 2.5
            add(house(d * sin(a), d * cos(a), 5.0 + (k % 3), 6.0 + (k * 5 % 4)))
        }
        for (k in 0 until 18) {
            val a = Math.toRadians(k * 20.0 + 11)
            val d = 26.0 + (k * 11 % 6) * 4
            add(Thing(Thing.Kind.TREE, P3(d * sin(a), d * cos(a)), 5.0 + (k % 4) * 0.7, 3.0 + (k % 2) * 0.6))
        }
    }

    /** Il prato: ciuffi fitti vicino al centro, più radi lontano, e qualche macchia più scura o più chiara. */
    val ground: List<Tuft> = buildList {
        val dice = Dice(7)
        repeat(900) {
            val r = 16 * sqrt(dice.next())
            val a = dice.next() * 2 * PI
            add(Tuft(P3(r * sin(a), r * cos(a)), 0.08 + dice.next() * 0.1, dice.next(), false))
        }
        repeat(70) {
            val r = 45 * sqrt(dice.next())
            val a = dice.next() * 2 * PI
            add(Tuft(P3(r * sin(a), r * cos(a)), 0.8 + dice.next() * 2.2, dice.next(), true))
        }
    }

    private fun tree(x: Double, y: Double, h: Double = 4.2, w: Double = 2.2) = Thing(Thing.Kind.TREE, P3(x, y), h, w)

    /** Una casa con la facciata verso il centro della scena. */
    private fun house(x: Double, y: Double, h: Double, w: Double) = Thing(Thing.Kind.HOUSE, P3(x, y), h, w, atan2(-x, -y))
    private val square = listOf(tree(-3.2, 2.5), tree(3.6, 3.4, 5.0, 2.6), tree(-5.6, -1.6), tree(5.4, -4.2, 3.8, 2.0))
    private val avenue = (-3..5).flatMap { listOf(tree(-2.6, it * 3.0, 4.6, 1.8), tree(2.6, it * 3.0 + 1.5, 4.6, 1.8)) }
    private const val DUTCH = 0.35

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
            24.0,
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
            28.0, diagram = Diagram.SIDE,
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
            16.0, diagram = Diagram.BACK, aperture = 5.6,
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
            35.0, aperture = 2.8, extras = square,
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
            24.0, extras = square,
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
            28.0, aperture = 2.8,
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
            20.0, diagram = Diagram.BACK, extras = square,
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
            35.0, aperture = 2.8,
            extras = (-4..4).map { Thing(Thing.Kind.POLE, P3(it * 2.4 - 0.3, -1.5), 2.7, 0.14) } +
                (-5..5).map { tree(it * 3.0, 5.5, 4.0 + (it + 5) % 3 * 0.7, 2.2) },
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(lerp(-3.5, 3.5, s), 0.0), 1.75, 0.5, facing = PI / 2, walking = moving(s)) },
            pose = { s -> val x = lerp(-3.5, 3.5, s); Pose.look(P3(x, -3.2, 1.5), P3(x, 0.0, 1.3)) }),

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
            28.0, extras = avenue,
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(0.0, 7.0, s)), 1.75, 0.5, facing = 0.0, walking = moving(s)) },
            pose = { s -> val y = lerp(0.0, 7.0, s); Pose.look(P3(0.0, y - 2.6, 1.6), P3(0.0, y, 1.3)) }),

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
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(5.0, -1.0, s)), 1.75, 0.5, facing = PI, walking = moving(s)) },
            pose = { s -> val y = lerp(5.0, -1.0, s); Pose.look(P3(0.0, y - 2.4, 1.55), P3(0.0, y, 1.4)) }),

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
            24.0, aperture = 2.8,
            extras = listOf(30.0, 100.0, 170.0, 235.0, 300.0).map { val a = Math.toRadians(it); tree(7.0 * sin(a), 7.0 * cos(a), 4.4, 2.0) },
            subject = { standing() },
            pose = { s -> val a = lerp(0.0, 2 * PI, s); Pose.look(P3(2.8 * sin(a), -2.8 * cos(a), 1.55), P3(0.0, 0.0, 1.4)) }),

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
            16.0, diagram = Diagram.SIDE, aperture = 5.6,
            extras = listOf(Thing(Thing.Kind.BUSH, P3(0.0, -2.5), 0.75, 1.6), tree(-2.8, 1.5), tree(3.0, 2.6, 5.0, 2.4)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-3.3, -4.3, s), lerp(0.35, 2.7, s)), P3(0.0, 0.0, lerp(1.35, 0.5, s))) }),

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
            35.0, aperture = 2.8,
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
            50.0, aperture = 2.0,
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
            28.0, aperture = 2.8,
            extras = (-8..8).map { tree(6.0, it * 4.0, 4.6 + (it + 8) % 3 * 0.6, 2.6) } + (-5..5).map { Thing(Thing.Kind.POLE, P3(-1.7, it * 6.0 + 1), 2.6, 0.14) },
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(-12.0, 12.0, s)), 1.75, 0.5, facing = 0.0, walking = moving(s)) },
            pose = { s -> val y = lerp(-12.0, 12.0, s); Pose.look(P3(-3.4, y, 1.4), P3(0.0, y, 1.25)) }),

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
            20.0, diagram = Diagram.SIDE,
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
            20.0, diagram = Diagram.SIDE, aperture = 5.6,
            extras = listOf(P3(-0.7, -2.3) to 1.72, P3(0.6, -2.0) to 1.8, P3(-0.2, -1.5) to 1.66, P3(1.2, -1.2) to 1.85, P3(-1.3, -1.0) to 1.7)
                .map { (at, h) -> Thing(Thing.Kind.PERSON, at, h, 0.5, 0.0) } + square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-7.0, -3.4, s), 2.6), P3(0.0, 0.0, 1.0)) }),

        Move("drone", "Aerea", "Col drone: la scala del posto", Part.HEIGHT,
            "Dall'alto, col drone: si vede il posto intero.",
            "Una ripresa aerea apre la scala geografica: il soggetto diventa piccolo nel paesaggio e si capisce dove siamo. " +
                "È l'apertura classica (establishing shot) e dà un respiro epico.",
            Way(Level.HARD, listOf(
                "Col gimbal non si fa: serve un drone. Il più vicino è il Boom con un'asta.",
                "Col drone: sali piano e avanza insieme, inclinando la camera in giù.",
                "Prima di volare guarda le regole: in Italia la registrazione su D-Flight e, sopra i 250 g, l'attestato A1/A3.")),
            Way(Level.HARD, listOf(
                "A mano non si fa: il modo più vicino è salire in un punto alto e fare una panoramica.")),
            listOf("Questa la fa il drone, non la Sony.",
                "Per montarle insieme: stessi fotogrammi (25p o 50p) e un profilo simile (S-Log3 con un log, o HLG)."),
            listOf("Volare sopra le persone.",
                "Muoversi veloce: dall'alto ogni movimento si nota, vai piano."),
            24.0, diagram = Diagram.SIDE, aperture = 2.8,
            extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-24.0, -14.0, s), lerp(5.0, 24.0, s)), P3(0.0, lerp(4.0, 10.0, s), 0.0)) }),

        // ---- camera a mano e gimbal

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
            28.0, aperture = 2.8, shake = 2.6, extras = square,
            subject = { s -> Thing(Thing.Kind.SUBJECT, lerp(P3(-0.6, 0.0), P3(2.2, 2.6), s), 1.75, 0.5, facing = atan2(2.8, 2.6), walking = moving(s)) },
            pose = { s -> val at = lerp(P3(-0.6, 0.0), P3(2.2, 2.6), s); Pose.look(at + P3(-1.6, -1.6, 1.55), at + P3(0.0, 0.0, 1.35)) }),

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
            24.0, aperture = 4.0, zoom = { s -> lerp(24.0, 85.0, s) },
            extras = square + listOf(house(1.5, 14.0, 5.5, 7.0)),
            subject = { standing() },
            pose = { _ -> Pose.look(P3(0.0, -6.5, 1.55), P3(0.0, 0.0, 1.45)) }),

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
            24.0, aperture = 4.0, zoom = { s -> lerp(24.0, 70.0, s) },
            extras = avenue.filter { it.at.y > 2 } + listOf(house(0.0, 13.0, 5.5, 8.0)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, -2.2 * lerp(24.0, 70.0, s) / 24.0, 1.55), P3(0.0, 0.0, 1.5)) }),
    )

    fun byId(id: String?) = ALL.firstOrNull { it.id == id }
    fun byName(name: String?) = ALL.firstOrNull { it.name == name }
}
