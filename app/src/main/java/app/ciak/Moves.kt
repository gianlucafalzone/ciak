package app.ciak

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/** Un punto della scena dei disegni, in metri: x a destra, y in avanti, z in alto. */
data class P3(val x: Double, val y: Double, val z: Double = 0.0) {
    operator fun plus(o: P3) = P3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: P3) = P3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = P3(x * k, y * k, z * k)
    fun dot(o: P3) = x * o.x + y * o.y + z * o.z
}

/** Dove sta la fotocamera e dove guarda: [yaw] da +y verso +x, [pitch] positivo in su (radianti). */
data class Pose(val at: P3, val yaw: Double, val pitch: Double = 0.0) {
    val right get() = P3(cos(yaw), -sin(yaw), 0.0)
    val forward get() = P3(sin(yaw) * cos(pitch), cos(yaw) * cos(pitch), sin(pitch))
    val up get() = P3(-sin(yaw) * sin(pitch), -cos(yaw) * sin(pitch), cos(pitch))

    companion object {
        /** Da [from], guardando [to]. */
        fun look(from: P3, to: P3): Pose {
            val d = to - from
            return Pose(from, atan2(d.x, d.y), atan2(d.z, hypot(d.x, d.y)))
        }
    }
}

/** Una cosa della scena: in piedi su [at], alta [height] e larga [width]; una persona guarda verso [facing] (come lo yaw). */
data class Thing(val kind: Kind, val at: P3, val height: Double, val width: Double, val facing: Double = PI, val walking: Boolean = false) {
    enum class Kind { SUBJECT, PERSON, TREE, COLUMN, POLE, BUSH, PLANT, HOUSE, MOUNTAIN }
}

/** Cosa vede la Sony: la prospettiva di un obiettivo [mm] su pieno formato (36 mm di larghezza). */
object Sight {
    /** Più vicino di così è dietro l'obiettivo. */
    const val NEAR = 0.08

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
}

/** Quanto è difficile, col gimbal o a mano. */
enum class Level(val label: String) { EASY("facile"), MEDIUM("media"), HARD("difficile") }

/** Come si fa, col gimbal o a mano. */
class Way(val level: Level, val steps: List<String>)

/** Le parti della sezione. */
enum class Part(val title: String, val subtitle: String) {
    AHEAD("Avanti e indietro", "Verso il soggetto, via da lui, dietro o davanti"),
    SIDE("Di lato e attorno", "Accompagnare l'azione e girarle intorno"),
    DEPTH("Profondità", "Qualcosa in primo piano per dare spessore"),
    HEIGHT("In alto e in basso", "Gru, finto drone e rasoterra"),
}

/**
 * Un movimento di ripresa: cosa è, come si fa col gimbal e a mano, cosa mettere sulla Sony e cosa evitare. Il disegno
 * è una scena vera in piccolo: [pose] dice dove sta la Sony e [subject] dove sta il soggetto, da 0 (partenza) a 1 (arrivo).
 * [side]: il disegno di lato invece che dall'alto, per i movimenti in altezza.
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
    val side: Boolean = false,
    val extras: List<Thing> = emptyList(),
    val subject: (Double) -> Thing,
    val pose: (Double) -> Pose,
) {
    fun way(gimbal: Boolean) = if (gimbal) this.gimbal else hand
    fun things(s: Double): List<Thing> = Moves.world + extras + subject(s)
}

/** I movimenti: il catalogo, diviso in [Part]. */
object Moves {
    /** Un giro del disegno, in millesimi: fermo, il movimento, fermo all'arrivo. */
    const val CYCLE = 5600L
    private const val FROM = 0.14
    private const val TO = 0.80

    /** Dove è arrivato il movimento a [t] (0–1 del giro): fermo all'inizio, parte e arriva piano, poi resta fermo. */
    fun progress(t: Double): Double {
        val x = ((t - FROM) / (TO - FROM)).coerceIn(0.0, 1.0)
        return x * x * (3 - 2 * x)
    }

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

    private fun lerp(a: Double, b: Double, s: Double) = a + (b - a) * s
    private fun moving(s: Double) = s > 0.0 && s < 1.0
    private fun standing(x: Double = 0.0, y: Double = 0.0) = Thing(Thing.Kind.SUBJECT, P3(x, y), 1.75, 0.5)
    private fun chest(t: Thing, z: Double = 1.35) = P3(t.at.x, t.at.y, z)

    /** Intorno a tutto: montagne lontane, alberi, qualche casa. Lontano, così non intralcia. */
    val world: List<Thing> = buildList {
        for (k in 0 until 9) {
            val a = Math.toRadians(k * 40.0 + 12)
            val d = 230.0 + (k * 37 % 5) * 12
            add(Thing(Thing.Kind.MOUNTAIN, P3(d * sin(a), d * cos(a)), 38.0 + (k * 29 % 4) * 9, 170.0))
        }
        for (k in 0 until 16) {
            val a = Math.toRadians(k * 22.5 + (k * 53 % 9))
            val d = 13.0 + (k * 7 % 5) * 2.2
            add(Thing(Thing.Kind.TREE, P3(d * sin(a), d * cos(a)), 4.5 + (k * 3 % 4) * 0.8, 2.6 + (k % 3) * 0.5))
        }
        add(Thing(Thing.Kind.HOUSE, P3(-17.0, 24.0), 5.5, 7.0))
        add(Thing(Thing.Kind.HOUSE, P3(21.0, 28.0), 6.5, 8.0))
        add(Thing(Thing.Kind.HOUSE, P3(-26.0, -14.0), 5.0, 7.0))
    }

    private fun tree(x: Double, y: Double, h: Double = 4.2, w: Double = 2.2) = Thing(Thing.Kind.TREE, P3(x, y), h, w)
    private val square = listOf(tree(-3.2, 2.5), tree(3.6, 3.4, 5.0, 2.6), tree(-5.6, -1.6), tree(5.4, -4.2, 3.8, 2.0))
    private val avenue = (-3..5).flatMap { listOf(tree(-2.6, it * 3.0, 4.6, 1.8), tree(2.6, it * 3.0 + 1.5, 4.6, 1.8)) }

    val ALL: List<Move> = listOf(
        Move("push-in", "Push-in", "Avvicinarsi al soggetto", Part.AHEAD,
            "Avanzi verso il soggetto: cresce la tensione.",
            "Avvicinandoti piano il soggetto riempie l'inquadratura e chi guarda si concentra su di lui. Serve per un momento " +
                "importante, una rivelazione, o per chiudere su un viso.",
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
            35.0, extras = square,
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-7.0, -2.0, s), 1.55), P3(0.0, 0.0, 1.45)) }),

        Move("pull-out", "Pull-out", "Allontanarsi dal soggetto", Part.AHEAD,
            "Arretri dal soggetto: la scena si apre.",
            "Allontanandoti mostri dove si trova il soggetto, e lo fai sembrare più piccolo, a volte solo. È un modo classico " +
                "per chiudere una scena o un video.",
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

        Move("follow", "Follow", "Seguire alle spalle", Part.AHEAD,
            "Cammini dietro al soggetto, sempre alla stessa distanza.",
            "Chi guarda va dove va il soggetto e scopre il posto insieme a lui. Funziona in un vicolo, su un sentiero, in mezzo " +
                "alla gente.",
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

        Move("lead", "Lead", "Precedere, camminando all'indietro", Part.AHEAD,
            "Cammini all'indietro davanti al soggetto che avanza.",
            "Si vede il viso mentre cammina e, dietro di lui, il posto da cui arriva. È la ripresa dei dialoghi camminando.",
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
            35.0, extras = avenue,
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(0.0, lerp(5.0, -1.0, s)), 1.75, 0.5, facing = PI, walking = moving(s)) },
            pose = { s -> val y = lerp(5.0, -1.0, s); Pose.look(P3(0.0, y - 2.4, 1.55), P3(0.0, y, 1.4)) }),

        Move("tracking", "Tracking", "Carrellata laterale", Part.SIDE,
            "Ti muovi di fianco al soggetto, parallelo a lui.",
            "Accompagni l'azione senza avvicinarti: davanti passano pali e persone, dietro scorre lo sfondo, e lo spazio sembra " +
                "vivo. Perfetto nei posti stretti o affollati.",
            Way(Level.EASY, listOf(
                "Modalità Lock, o PF lenta: la camera resta girata verso il soggetto.",
                "Cammina di lato col passo incrociato, il busto girato verso il soggetto.",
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
            35.0,
            extras = (-4..4).map { Thing(Thing.Kind.POLE, P3(it * 2.4 - 0.3, -1.5), 2.7, 0.14) } +
                (-5..5).map { tree(it * 3.0, 5.5, 4.0 + (it + 5) % 3 * 0.7, 2.2) },
            subject = { s -> Thing(Thing.Kind.SUBJECT, P3(lerp(-3.5, 3.5, s), 0.0), 1.75, 0.5, facing = PI / 2, walking = moving(s)) },
            pose = { s -> val x = lerp(-3.5, 3.5, s); Pose.look(P3(x, -3.2, 1.5), P3(x, 0.0, 1.3)) }),

        Move("orbit", "Orbit", "Girare attorno, fino a 360°", Part.SIDE,
            "Giri attorno al soggetto, sempre puntato su di lui.",
            "Lo sfondo gira dietro il soggetto, che resta al centro: lo isola e gli dà tre dimensioni. Va bene per un momento " +
                "forte, un ritratto, un oggetto.",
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
            24.0,
            extras = listOf(30.0, 100.0, 170.0, 235.0, 300.0).map { val a = Math.toRadians(it); tree(7.0 * sin(a), 7.0 * cos(a), 4.4, 2.0) },
            subject = { standing() },
            pose = { s -> val a = lerp(0.0, 2 * PI, s); Pose.look(P3(2.8 * sin(a), -2.8 * cos(a), 1.55), P3(0.0, 0.0, 1.4)) }),

        Move("reveal", "Reveal", "Scoprire il soggetto", Part.DEPTH,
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
            35.0,
            extras = listOf(Thing(Thing.Kind.COLUMN, P3(-0.3, -3.25), 3.4, 0.6), tree(-3.0, 2.0), tree(3.2, 3.0, 4.8, 2.4)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(lerp(-0.55, 1.5, s), -4.1, 1.5), P3(0.0, 0.0, 1.4)) }),

        Move("parallax", "Parallax", "Parallasse, la profondità", Part.DEPTH,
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
            50.0,
            extras = (-5..5).map { Thing(Thing.Kind.PLANT, P3(it * 0.9, -2.5), 0.8 + (it + 5) % 3 * 0.1, 0.45) } +
                (-4..4).map { tree(it * 3.0, 7.0, 4.2 + (it + 4) % 2 * 0.8, 2.3) },
            subject = { standing() },
            pose = { s -> Pose.look(P3(lerp(-1.8, 1.8, s), -3.6, 1.05), P3(0.0, 0.0, 1.35)) }),

        Move("crane", "Crane", "Gru o finto drone", Part.HEIGHT,
            "Sali dal basso verso l'alto inclinando la camera in giù.",
            "Salendo la scena si apre e il soggetto si vede dall'alto, come con una gru o un drone. Con un grandangolo sembra " +
                "una ripresa aerea.",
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
            16.0, side = true,
            extras = listOf(Thing(Thing.Kind.BUSH, P3(0.0, -2.5), 0.75, 1.6), tree(-2.8, 1.5), tree(3.0, 2.6, 5.0, 2.4)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-3.3, -4.3, s), lerp(0.35, 2.7, s)), P3(0.0, 0.0, lerp(1.35, 0.5, s))) }),

        Move("low", "Low mode", "Rasoterra", Part.HEIGHT,
            "Avanzi con la camera a un palmo da terra.",
            "Il terreno corre sotto l'obiettivo e il soggetto, visto dal basso, sembra più grande e importante. Dà energia anche " +
                "a una camminata normale.",
            Way(Level.EASY, listOf(
                "Impugnatura capovolta (modalità «torcia»), la camera a 20–30 cm da terra.",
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
            20.0, side = true,
            extras = listOf(-6.0, -4.2, -2.4).flatMap { listOf(Thing(Thing.Kind.BUSH, P3(-1.1, it), 0.35, 0.5), Thing(Thing.Kind.BUSH, P3(1.1, it + 0.9), 0.3, 0.45)) } +
                listOf(tree(-3.0, 2.5), tree(2.8, 3.5, 5.0, 2.4)),
            subject = { standing() },
            pose = { s -> Pose.look(P3(0.0, lerp(-7.5, -2.3, s), 0.22), P3(0.0, 0.0, 1.2)) }),
    )

    fun byId(id: String?) = ALL.firstOrNull { it.id == id }
    fun byName(name: String?) = ALL.firstOrNull { it.name == name }
}
