package app.ciak

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Come stanno i comandi del radiocomando DJI nella modalità 2, quella di fabbrica: da -1 a 1, 0 al centro. Levetta sinistra:
 * [up] su e giù, [turn] gira a destra (+) o a sinistra. Levetta destra: [ahead] avanti e indietro, [side] a destra (+) o a
 * sinistra. Rotella sinistra: [tilt] la camera in su (+) o in giù. Rotella destra: [zoom], o [roll] tenendo premuto C1.
 */
data class Sticks(val up: Double = 0.0, val turn: Double = 0.0, val ahead: Double = 0.0, val side: Double = 0.0,
                  val tilt: Double = 0.0, val zoom: Double = 0.0, val roll: Double = 0.0) {

    operator fun plus(o: Sticks) = Sticks(up + o.up, turn + o.turn, ahead + o.ahead, side + o.side, tilt + o.tilt, zoom + o.zoom, roll + o.roll)
    operator fun times(k: Double) = Sticks(up * k, turn * k, ahead * k, side * k, tilt * k, zoom * k, roll * k)

    private fun much(v: Double) = when { abs(v) <= 0.35 -> "poco"; abs(v) <= 0.65 -> "a metà"; else -> "quasi tutta" }

    /** Cosa fa ogni dito, a parole: quale, dove spinge, e cosa fa il drone. */
    fun words(): List<Triple<String, String, String>> = buildList {
        fun stick(name: String, v: Double, h: Double, plus: Pair<String, String>, minus: Pair<String, String>, right: String, left: String) {
            val parts = listOfNotNull(
                (if (v > 0) plus else minus).takeIf { v != 0.0 }?.let { (way, does) -> "${much(v)} $way" to does },
                if (h == 0.0) null else "${much(h)} a ${if (h > 0) "destra" else "sinistra"}" to if (h > 0) right else left)
            if (parts.isNotEmpty()) add(Triple(name, "levetta " + parts.joinToString(" e ") { it.first }, "il drone " + parts.joinToString(" e ") { it.second }))
        }
        stick("Pollice sinistro", up, turn, "in su" to "sale", "in giù" to "scende", "gira a destra", "gira a sinistra")
        stick("Pollice destro", ahead, side, "in avanti" to "va avanti", "indietro" to "va indietro", "si sposta a destra", "si sposta a sinistra")
        if (tilt != 0.0) add(Triple("Indice sinistro", "rotella dietro, piano", "la camera ${if (tilt > 0) "si alza" else "si abbassa"}"))
        if (zoom != 0.0) add(Triple("Indice destro", "rotella dietro, piano", "lo zoom ${if (zoom > 0) "stringe" else "allarga"}"))
        if (roll != 0.0) add(Triple("Indice destro", "rotella dietro, tenendo premuto C1 con la mano sinistra", "l'immagine si inclina"))
    }
}

/** Un pezzo di volo: cosa si fa e i comandi, tenuti così. [fly]: come vola il drone, se non è quello che dicono le levette. */
class Leg(val label: String, val sticks: Sticks, val fly: Sticks = sticks)

/**
 * Un volo della guida: l'effetto, i pezzi coi comandi (nessuno se lo fa il drone), i [tips], i [moves] che gli somigliano, e
 * com'è nel disegno ([course]). [steps]: come si avvia quello che fa il drone; per quelli a mano i passi si ricavano dai comandi.
 */
class Flight(val id: String, val name: String, val effect: String, val group: Group, val legs: List<Leg>, val course: Course, val tips: List<String>,
             val moves: List<String> = emptyList(), private val steps: List<String> = emptyList()) {
    enum class Group(val title: String, val subtitle: String) {
        BASE("Una levetta alla volta", "Le basi: un comando solo, sempre con la stessa spinta"),
        MIXED("Due comandi insieme", "Gli effetti da cinema: le mani lavorano insieme, piano"),
        DOWN("Con la camera a piombo", "La camera guarda dritto in giù"),
        AUTO("Lo fa da solo: QuickShots e MasterShots", "Scegli il soggetto, tocchi e il drone vola e registra"),
        HELP("Ti aiuta: segue, ricorda, tiene la velocità", "Le modalità intelligenti di DJI Fly"),
    }

    val flown by lazy { Flown(this) }
    /** Si fa con le levette; altrimenti si avvia sullo schermo e il drone fa da solo. */
    val manual get() = legs.isNotEmpty()

    /** Quali dita servono, in poche parole. */
    fun fingers(): String = if (!manual) "Fa da solo" else legs.flatMap { it.sticks.words() }.map { it.first }.distinct().joinToString(" + ") { it.lowercase() }
        .replaceFirstChar { it.uppercase() }.ifEmpty { "Non si tocca niente" }

    /** Dove si mette il drone prima di cominciare: lo stesso posto del disegno. */
    fun start(): String {
        course.start?.let { return it }
        val away = hypot(course.from.x - course.at.x, course.from.y - course.at.y)
        val pitch = flown.pose(0.0).pitch.let { Math.toDegrees(it) }
        val camera = when { pitch > -9 -> "La camera dritta."; pitch > -35 -> "La camera un po' in giù."; pitch > -75 -> "La camera verso il basso."; else -> "La camera a piombo." }
        val high = course.from.z.roundToInt().let { if (it == 1) "1 metro" else "$it metri" }
        val where = if (away < 1.5) "sopra il soggetto" else "a ${away.roundToInt()} metri dal soggetto"
        return "Metti il drone alto $high, $where. $camera"
    }

    /** Tutto quello che si fa, in fila, dal primo gesto all'ultimo. */
    fun todo(): List<String> = if (steps.isNotEmpty()) steps else buildList {
        add(start())
        add("Premi REC (dietro, sotto l'indice sinistro) e conta fino a 3.")
        for ((i, leg) in legs.withIndex()) {
            val time = "per circa ${course.secs[i].roundToInt()} secondi"
            val words = leg.sticks.words()
            val name = if (legs.size > 1) "${leg.label}. " else ""
            add(name + when (words.size) {
                0 -> "Non toccare le levette $time: ${if (leg.fly == leg.sticks) "il drone resta fermo in aria" else "il drone continua da solo"}."
                1 -> words[0].let { (who, how, does) -> "$who: $how, $time. Così $does." }
                else -> "Insieme, $time.\n" + words.joinToString("\n") { (who, how, does) -> "• $who: $how. Così $does." }
            })
        }
        add("Lascia piano le levette: il drone si ferma. Conta fino a 3.")
        add("Premi di nuovo REC: la ripresa è salvata.")
    }
}

/**
 * La guida al drone, un DJI Mini 5 Pro col radiocomando DJI RC 2: ogni volo coi comandi. I nomi e come si avviano le modalità
 * vengono dal manuale DJI (v1.0, dicembre 2025).
 */
object Flights {
    const val DRONE = "DJI Mini 5 Pro"
    const val REMOTE = "DJI RC 2"

    private fun leg(label: String, up: Double = 0.0, turn: Double = 0.0, ahead: Double = 0.0, side: Double = 0.0, tilt: Double = 0.0, zoom: Double = 0.0, roll: Double = 0.0) =
        Leg(label, Sticks(up, turn, ahead, side, tilt, zoom, roll))

    private const val QUICK = "Sullo schermo, a destra, tocca l'icona della modalità di ripresa e scegli QuickShots."
    private const val PICK = "Tocca il «+» sul soggetto, o trascina un riquadro attorno col dito."
    private const val GO = "Tocca Avvia e togli le mani dalle levette: vola e registra da solo."
    private const val BACK = "Alla fine torna dov'era partito. Per fermarlo prima: il pulsante Pausa."
    private const val FOCUS = "Trascina un riquadro sul soggetto, col dito sullo schermo: si apre FocusTrack."

    /** Le regole d'oro per una ripresa fluida. */
    val BEFORE = listOf(
        "Interruttore su C (Cine): il drone è più lento e i movimenti vengono morbidi.",
        "Spingi le levette poco e piano, e tienile ferme lì. Non dare colpetti.",
        "Prima di muoverti e dopo esserti fermato, conta fino a 3 registrando: serve in montaggio.",
        "Prova il percorso una volta senza registrare, guardando il drone e non lo schermo.",
        "Se qualcosa non va, lascia le levette: il drone si ferma in aria. O premi Pausa.")

    val RULES = "Con la batteria normale il Mini 5 Pro pesa 249,9 g ed è di classe C0; con la batteria Plus arriva a 355 g, è di classe C1 e " +
        "serve l'attestato A1/A3."

    /** Da quali cominciare, dal più facile. */
    val FIRST = listOf("avanti", "indietro", "allontana", "gru", "orbita")

    private fun tree(x: Double, y: Double, h: Double) = Thing(Thing.Kind.TREE, P3(x, y), h, 2.6)
    private fun wall(y: Double) = listOf(Thing(Thing.Kind.WALL, P3(0.0, y), 3.0, 9.0))
    private const val CAR_START = "Vola accanto all'auto, dove il percorso è libero, e mettila al centro."

    val ALL: List<Flight> = listOf(
        // ---- una levetta alla volta
        Flight("su", "Salita e discesa", "Il posto si apre piano per piano, come un ascensore.", Flight.Group.BASE,
            listOf(leg("Sali", up = 0.5), leg("Scendi", up = -0.4)),
            Course(P3(0.0, -8.0, 2.0), listOf(4.5, 4.5), pitch = -8.0),
            listOf("Bello davanti a un palazzo o a un campanile.", "Puoi fare solo la salita, o solo la discesa."), listOf("pedestal")),
        Flight("avanti", "Avanti", "Ti avvicini al soggetto: diventa importante.", Flight.Group.BASE,
            listOf(leg("Vai avanti", ahead = 0.4)),
            Course(P3(0.0, -11.0, 2.0), listOf(3.4), pitch = -5.0),
            listOf("Fermati ad alcuni metri dalle persone.", "Con qualcosa vicino a terra o ai lati si sente di più che avanzi."), listOf("push-in")),
        Flight("indietro", "Indietro", "Il soggetto resta e il posto si apre attorno: un finale.", Flight.Group.BASE,
            listOf(leg("Vai indietro", ahead = -0.4)),
            Course(P3(0.0, -3.5, 2.0), listOf(3.6), pitch = -8.0),
            listOf("Guarda prima dietro al drone: niente alberi né fili.", "Non vedi dove vai: fai un giro di prova."), listOf("pull-out")),
        Flight("lato", "Di lato", "Il paesaggio scorre, come da un treno.", Flight.Group.BASE,
            listOf(leg("Vai a destra", side = 0.4)),
            Course(P3(-5.0, -7.0, 2.0), listOf(4.4), pitch = -5.0, plan = Diagram.TOP, extras = listOf(tree(-3.2, 2.5, 4.6), tree(3.6, 3.4, 5.0))),
            listOf("Tieni sempre la stessa distanza.", "Con un ramo o un palo vicino al drone si sente la profondità."), listOf("slide", "track", "parallax")),
        Flight("panoramica", "Panoramica", "Giri lo sguardo: si vede tutto il posto.", Flight.Group.BASE,
            listOf(leg("Gira a destra", turn = 0.2)),
            Course(P3(0.0, -8.0, 5.0), listOf(5.5), pitch = -8.0, yaw = -32.0, plan = Diagram.TOP,
                start = "Fermo in aria, alto 5 metri, girato verso l'inizio di quello che vuoi far vedere."),
            listOf("È il comando più nervoso: spingi pochissimo.", "Parti e arriva su qualcosa di preciso."), listOf("pan")),
        Flight("inclina", "Inclinare la camera", "Dal posto sotto di te fino all'orizzonte.", Flight.Group.BASE,
            listOf(leg("Alza la camera", tilt = 0.35)),
            Course(P3(0.0, -6.0, 9.0), listOf(5.0), pitch = -76.0),
            listOf("Anche al contrario: dall'orizzonte in giù.", "Nelle impostazioni di DJI Fly puoi rallentare la rotella."), listOf("tilt")),
        Flight("basso", "Volo basso e veloce", "La terra corre sotto: velocità.", Flight.Group.BASE,
            listOf(leg("Avanti deciso", ahead = 0.8)),
            Course(P3(-2.5, -11.0, 1.3), listOf(3.8), pitch = -4.0, plan = Diagram.TOP, at = P3(3.5, 5.0),
                start = "Scendi a 1–2 metri sopra un prato o una strada vuota. La camera dritta."),
            listOf("Sull'acqua i sensori sbagliano l'altezza: resta più in alto."), listOf("low", "pass-through")),
        Flight("fermo", "Fermo in aria", "Un treppiede alto quanto vuoi.", Flight.Group.BASE,
            listOf(leg("Lascia le levette")),
            Course(P3(0.0, -10.0, 5.0), listOf(6.0), pitch = -10.0),
            listOf("Registra almeno 10 secondi.", "Meglio nelle ore senza vento."), listOf("static", "high")),

        // ---- due comandi insieme
        Flight("orbita", "Orbita", "Giri attorno al soggetto, che resta al centro.", Flight.Group.MIXED,
            listOf(leg("Gira attorno", side = -0.4, turn = 0.3)),
            Course(P3(0.0, -8.0, 3.0), listOf(9.0), aim = true, plan = Diagram.TOP),
            listOf("I due pollici vanno uno contro l'altro: il destro a sinistra, il sinistro a destra.",
                "Se il soggetto scappa verso un bordo, gira un po' di più verso di lui.",
                "Un giro intero dura una ventina di secondi. Se non ti riesce, usa «Punto di interesse»."), listOf("orbit", "arc")),
        Flight("spirale", "Spirale in salita", "L'orbita che sale e si allarga: il finale più grande.", Flight.Group.MIXED,
            listOf(leg("Orbita e sali", side = -0.4, turn = 0.25, up = 0.45, ahead = -0.15)),
            Course(P3(0.0, -7.0, 2.5), listOf(9.0), aim = true, plan = Diagram.TOP),
            listOf("Comincia da un'orbita; quando è regolare aggiungi la salita.", "Col Cruise control viene molto più liscia.")),
        Flight("gru", "Gru in salita", "Sali e tieni il soggetto al centro, sempre più piccolo.", Flight.Group.MIXED,
            listOf(leg("Sali e abbassa la camera", up = 0.45, tilt = -0.25)),
            Course(P3(0.0, -8.0, 2.0), listOf(6.0), aim = true),
            listOf("Pollice sulla levetta e indice sulla rotella: è la stessa mano, provalo da fermo.", "Abbassa la camera quanto basta per tenere il soggetto al centro."), listOf("crane")),
        Flight("gru-giu", "Gru in discesa", "Dall'alto arrivi al viso.", Flight.Group.MIXED,
            listOf(leg("Scendi e alza la camera", up = -0.4, tilt = 0.25)),
            Course(P3(0.0, -7.0, 10.0), listOf(6.0), aim = true),
            listOf("Fermati qualche metro prima delle persone."), listOf("crane-down")),
        Flight("allontana", "Indietro e su", "Dal soggetto al posto intero: la «Dronie» fatta a mano.", Flight.Group.MIXED,
            listOf(leg("Indietro e sali", ahead = -0.5, up = 0.4)),
            Course(P3(0.0, -4.0, 2.6), listOf(5.6), pitch = -21.8),
            listOf("Guarda cosa c'è dietro prima di partire.", "Tenendo la stessa spinta il soggetto resta al centro da solo."), listOf("aerial-pullback")),
        Flight("svela", "Svelamento", "Sbuchi da dietro un ostacolo e si vede tutto.", Flight.Group.MIXED,
            listOf(leg("Sali e alza la camera", up = 0.4, tilt = 0.1)),
            Course(P3(0.0, -10.0, 1.6), listOf(5.5), pitch = -22.0, extras = wall(-7.0),
                start = "Metti il drone basso, a 3 metri da un muro, una siepe o una collina che copre tutto."),
            listOf("Più l'ostacolo è vicino, più la sorpresa è grande. Ma lascia qualche metro."), listOf("reveal")),
        Flight("scavalca", "Sopra l'ostacolo", "Sali, passi sopra e scendi dall'altra parte.", Flight.Group.MIXED,
            listOf(leg("Sali", up = 0.5), leg("Passa sopra", ahead = 0.45), leg("Scendi", up = -0.4)),
            Course(P3(0.0, -11.0, 2.0), listOf(4.0, 4.2, 3.6), pitch = -10.0, at = P3(0.0, 8.0), extras = listOf(tree(0.0, -5.0, 4.8)),
                start = "Metti il drone a 6 metri dall'ostacolo, alto 2 metri. La camera un po' in giù."),
            listOf("Sali finché l'ostacolo è ben sotto.", "Comincia un pezzo un attimo prima di finire quello di prima: diventa una curva sola."), listOf("crane-over")),
        Flight("aerea", "Aerea classica", "Avanzi e sali: la grandezza del posto.", Flight.Group.MIXED,
            listOf(leg("Avanti, su, camera in giù", ahead = 0.45, up = 0.25, tilt = -0.08)),
            Course(P3(0.0, -22.0, 9.5), listOf(5.5), pitch = -10.0, at = P3(0.0, 4.0)),
            listOf("All'alba e al tramonto, con le ombre lunghe."), listOf("drone")),
        Flight("sorvola", "Sorvolo", "Arrivi sul soggetto e lo guardi da sopra.", Flight.Group.MIXED,
            listOf(leg("Avanti e abbassa la camera", ahead = 0.5, tilt = -0.25)),
            Course(P3(0.0, 21.0, 27.0), listOf(7.0), aim = true, who = Course.Who.MONUMENT, plan = Diagram.TOP,
                start = "Parti lontano dal soggetto e più in alto di lui, con la camera che lo guarda."),
            listOf("Su monumenti, barche, scogli. Mai sopra le persone.", "Ci arrivi sopra proprio quando la camera è a piombo."), listOf("push-tilt")),
        Flight("curva", "Curva larga", "Voli come un aereo, seguendo una strada o la costa.", Flight.Group.MIXED,
            listOf(leg("Avanti", ahead = 0.6), leg("Curva a destra", ahead = 0.6, turn = 0.2), leg("Curva a sinistra", ahead = 0.6, turn = -0.2)),
            Course(P3(-26.0, -20.0, 14.0), listOf(3.0, 4.5, 3.5), pitch = -24.0, plan = Diagram.TOP,
                start = "Metti il drone alto sopra la strada o la riva, girato nel suo verso. La camera un po' in giù."),
            listOf("Il pollice destro non si muove mai: curva solo il sinistro.", "Comincia a girare prima della curva vera.")),
        Flight("galleggia", "Galleggiare", "Lentissimo, in due direzioni: sembra un sogno.", Flight.Group.MIXED,
            listOf(leg("Appena avanti e su", ahead = 0.15, up = 0.12)),
            Course(P3(0.0, -11.0, 2.0), listOf(8.0), pitch = -5.0),
            listOf("Tutte e due le levette appena toccate.", "Bello sull'acqua e sulla nebbia."), listOf("floating")),
        Flight("fianco", "Accanto a chi si muove", "Viaggi di fianco a una persona o a un'auto.", Flight.Group.MIXED,
            listOf(leg("Di lato alla sua velocità", side = -0.5)),
            Course(P3(-6.6, 0.0, 2.4), listOf(6.0), speed = 12.0, who = Course.Who.CAR, plan = Diagram.TOP, start = CAR_START),
            listOf("Vai veloce come lui. C è lento: per un'auto metti l'interruttore su N.", "Se scappa dall'inquadratura, il pollice sinistro corregge appena.", "Da solo lo fa ActiveTrack."), listOf("tracking", "car")),
        Flight("segui", "Alle spalle", "Segui qualcuno: si va con lui.", Flight.Group.MIXED,
            listOf(leg("Avanti alla sua velocità", ahead = 0.5)),
            Course(P3(0.0, -8.0, 3.2), listOf(6.0), speed = 12.0, who = Course.Who.CAR, plan = Diagram.TOP,
                start = "Metti il drone dietro, a 8 metri, un po' più in alto, col soggetto al centro."),
            listOf("Vai veloce come lui. C è lento: per un'auto metti l'interruttore su N.", "Nelle curve il pollice sinistro, di lato, gira il drone.", "Da solo lo fa ActiveTrack."), listOf("follow", "chase-car")),
        Flight("precedi", "Davanti, all'indietro", "Il soggetto ti viene incontro.", Flight.Group.MIXED,
            listOf(leg("Indietro alla sua velocità", ahead = -0.5)),
            Course(P3(0.0, 9.0, 2.6), listOf(6.0), speed = 12.0, who = Course.Who.CAR, plan = Diagram.TOP,
                start = "Metti il drone davanti al soggetto, girato verso di lui."),
            listOf("È il più difficile: qualcuno guardi dietro al drone.", "Percorso libero, provato prima a piedi."), listOf("lead")),
        Flight("vertigo", "Effetto vertigine", "Il soggetto resta uguale e lo sfondo si schiaccia.", Flight.Group.MIXED,
            listOf(leg("Indietro e stringi", ahead = -0.2, zoom = 0.3)),
            Course(P3(0.0, -4.5, 1.6), listOf(4.0), aim = true, zooming = true),
            listOf("Il soggetto deve restare sempre grande uguale: se cresce, stringi più piano.", "Lo zoom oltre l'ottica perde qualità: resta entro 2×."), listOf("dolly-zoom")),
        Flight("rollio", "Orizzonte che gira", "L'immagine si inclina, come in un caccia.", Flight.Group.MIXED,
            listOf(leg("Avanti e inclina", ahead = 0.45, roll = 0.25)),
            Course(P3(0.0, -13.0, 5.0), listOf(4.0), pitch = -10.0),
            listOf("Riporta dritta la camera prima di finire.", "Da solo lo fa il QuickShot «Ruota».")),

        // ---- a piombo
        Flight("vortice", "Vortice", "Il mondo gira attorno al soggetto, visto da sopra.", Flight.Group.DOWN,
            listOf(leg("Gira e sali", turn = 0.35, up = 0.3)),
            Course(P3(0.0, 0.0, 4.0), listOf(6.5), pitch = -90.0),
            listOf("Un pollice solo, in diagonale: tienilo sempre nello stesso punto."), listOf("vortex")),
        Flight("trapano", "Cavatappi in discesa", "Scendi girando verso il soggetto.", Flight.Group.DOWN,
            listOf(leg("Gira e scendi", turn = 0.35, up = -0.35)),
            Course(P3(0.0, 0.0, 12.0), listOf(6.5), pitch = -90.0),
            listOf("Fermati ben sopra il soggetto.", "Più sicuro: fallo in salita e montalo al contrario."), listOf("spin")),
        Flight("caduta", "Caduta", "Precipiti dall'alto.", Flight.Group.DOWN,
            listOf(leg("Scendi deciso", up = -0.8), leg("Frena", up = -0.25)),
            Course(P3(0.0, -3.0, 40.0), listOf(5.0, 2.5), pitch = -90.0, speed = 12.0, start = "Sali in alto (massimo 120 metri), con la camera a piombo."),
            listOf("Rallenta molto prima della fine.", "In montaggio la unisci a una mappa: è lo zoom dallo spazio."), listOf("falling", "earth-zoom")),
        Flight("mappa", "Mappa che scorre", "Strade, campi e onde come un disegno.", Flight.Group.DOWN,
            listOf(leg("Avanti", ahead = 0.4)),
            Course(P3(-26.0, -16.0, 15.0), listOf(6.0), pitch = -90.0, plan = Diagram.TOP, start = "Metti il drone alto sopra la strada o la riva, allineato con lei. La camera a piombo."),
            listOf("Con le ombre lunghe della sera è ancora più bella.")),

        // ---- da solo
        Flight("dronie", "Dronie", "Vola indietro e sale, con la camera sul soggetto.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -4.0, 2.6), listOf(5.6), aim = true, legs = listOf(leg("Indietro e su", ahead = -0.5, up = 0.4))),
            listOf("Dietro al drone deve essere tutto libero."), listOf("aerial-pullback"), listOf(QUICK, "Scegli «Dronie».", PICK, GO, BACK)),
        Flight("rocket", "Razzo", "Sale dritto con la camera che guarda in giù.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -3.0, 2.5), listOf(5.5), aim = true, legs = listOf(leg("Sale dritto", up = 0.7))),
            listOf("Controlla che sopra non ci siano rami o fili."), listOf("crane"), listOf(QUICK, "Scegli «Razzo» (Rocket).", PICK, GO, BACK)),
        Flight("circle", "Cerchio", "Gira attorno al soggetto.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -8.0, 3.0), listOf(9.0), aim = true, plan = Diagram.TOP, legs = listOf(leg("Gira attorno", side = -0.5))),
            listOf("La distanza da cui parti è il raggio del giro: guarda tutto attorno."), listOf("orbit"), listOf(QUICK, "Scegli «Cerchio» (Circle) e il verso.", PICK, GO, BACK)),
        Flight("helix", "Spirale", "Sale e si allontana girando attorno.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -5.0, 2.5), listOf(9.0), aim = true, plan = Diagram.TOP, legs = listOf(leg("Sale girando", side = -0.5, up = 0.5, ahead = -0.2))),
            listOf("Serve molto spazio: il giro si allarga."), listOf("orbit"), listOf(QUICK, "Scegli «Spirale» (Helix).", PICK, GO, BACK)),
        Flight("boomerang", "Boomerang", "Un giro ovale: si allontana salendo e torna scendendo.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -5.0, 2.5), listOf(5.0, 5.0), aim = true, plan = Diagram.TOP,
                legs = listOf(leg("Si allontana e sale", side = -0.75, up = 0.4, ahead = -0.18), leg("Torna e scende", side = -0.75, up = -0.4, ahead = 0.18))),
            listOf("DJI chiede almeno 30 metri liberi attorno e 10 sopra."), emptyList(), listOf(QUICK, "Scegli «Boomerang».", PICK, GO, BACK)),
        Flight("asteroid", "Asteroide", "Va via, sale, e il posto diventa un piccolo pianeta.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -4.0, 3.0), listOf(6.5), aim = true, speed = 12.0, legs = listOf(leg("Indietro e molto in alto", ahead = -0.35, up = 0.9))),
            listOf("Il piccolo pianeta lo fa il drone alla fine, unendo le foto: nel disegno vedi solo il volo.", "DJI chiede 40 metri liberi dietro e 50 sopra."),
            emptyList(), listOf(QUICK, "Scegli «Asteroide».", PICK, GO, BACK)),
        Flight("ruota", "Ruota", "La camera gira sull'asse mentre il drone vola.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -13.0, 4.0), listOf(5.5), pitch = -9.0, legs = listOf(leg("Vola e gira l'immagine", ahead = 0.3, roll = 0.9))),
            listOf("È la novità del Mini 5 Pro: la camera ruota fino a 225°."), emptyList(), listOf(QUICK, "Scegli «Ruota».", PICK, GO, BACK)),
        Flight("master", "MasterShots", "Tante riprese diverse in fila, scelte dal drone.", Flight.Group.AUTO, emptyList(),
            Course(P3(0.0, -5.0, 2.5), listOf(3.5, 4.5, 3.5), aim = true, plan = Diagram.TOP,
                legs = listOf(leg("Indietro e su", ahead = -0.35, up = 0.3), leg("Gira attorno", side = -0.6), leg("Si avvicina", ahead = 0.35, up = -0.2))),
            listOf("Comodo quando hai poco tempo: poi scegli i pezzi più belli."), emptyList(),
            listOf("Sullo schermo, a destra, tocca l'icona della modalità di ripresa e scegli MasterShots.", "Trascina un riquadro sul soggetto e regola l'area.", GO, BACK)),

        // ---- ti aiuta
        Flight("riflettore", "Riflettore (Spotlight)", "Tu voli dove vuoi, la camera resta sul soggetto.", Flight.Group.HELP,
            listOf(leg("Muovi solo il destro", side = 0.45)),
            Course(P3(0.0, -8.0, 3.0), listOf(8.0), aim = true, plan = Diagram.TOP),
            listOf("Il modo più facile per fare orbite e archi a mano.", "In modalità S gli ostacoli non li vede."), listOf("arc", "orbit"),
            listOf(FOCUS, "Scegli «Riflettore» (Spotlight).", "Premi REC e conta fino a 3.", "Pollice destro: levetta a metà, di lato. A girare verso il soggetto ci pensa il drone.", "Lascia piano la levetta, conta fino a 3 e premi REC.")),
        Flight("poi", "Punto di interesse", "L'orbita perfetta, da sola.", Flight.Group.HELP, emptyList(),
            Course(P3(0.0, -8.0, 3.5), listOf(9.0), aim = true, plan = Diagram.TOP, legs = listOf(leg("Gira attorno", side = 0.5))),
            listOf("Va bene per cose ferme e per auto, barche e persone."), listOf("orbit"),
            listOf(FOCUS, "Scegli «Punto di interesse» (POI).", "Imposta verso e velocità sullo schermo.", "Premi REC, poi tocca Avvia. Le levette non si toccano.", "Per fermarlo: il pulsante Pausa. Poi REC.")),
        Flight("active", "ActiveTrack", "Segue da solo una persona, un'auto o una barca.", Flight.Group.HELP, emptyList(),
            Course(P3(-3.0, -8.0, 3.4), listOf(7.0), speed = 12.0, who = Course.Who.CAR, plan = Diagram.TOP, legs = listOf(leg("Segue il soggetto", ahead = 0.5))),
            listOf("Segue fino a 12 m/s (43 km/h): una persona da 4 a 20 metri, un'auto da 4 a 50.", "Rami sottili e fili non li vede."), listOf("follow", "tracking", "lead"),
            listOf(FOCUS, "Scegli «ActiveTrack».", "Con la rotella che appare sullo schermo scegli da che lato seguire: dietro, di fianco, davanti. «Auto» lascia scegliere al drone.", "Premi REC, poi tocca Avvia. Le levette non si toccano.", "Per fermarlo: il pulsante Pausa. Poi REC.")),
        Flight("waypoint", "Volo Waypoint", "Ripete lo stesso percorso quando vuoi: giorno e notte, estate e inverno.", Flight.Group.HELP, emptyList(),
            Course(P3(-14.0, -22.0, 13.0), listOf(3.5, 4.0, 3.0), pitch = -22.0, plan = Diagram.TOP, legs = listOf(leg("Dal punto 1 al 2", ahead = 0.6), leg("Dal 2 al 3", ahead = 0.6, turn = 0.2), leg("Dal 3 al 4", ahead = 0.6, up = 0.2))),
            listOf("Fra un punto e l'altro il drone può passare più basso dei punti: lascia spazio sotto."), emptyList(),
            listOf("Sullo schermo, a sinistra, tocca l'icona Waypoint.", "Vola con le levette nei punti che vuoi e aggiungili uno a uno.", "Tocca Avvia: il drone ripassa da tutti.", "Tocca di nuovo l'icona per uscire: il percorso resta salvato.")),
        Flight("cruise", "Cruise control", "Blocca la velocità: niente più dita che tremano.", Flight.Group.HELP,
            listOf(leg("Spingi, poi premi C2", ahead = 0.45), Leg("Lascia: va avanti da solo", Sticks(), Sticks(ahead = 0.45))),
            Course(P3(-1.5, -20.0, 10.0), listOf(3.5, 5.5), pitch = -14.0),
            listOf("Ottimo per la spirale e per i voli lunghi e dritti.", "Tieni d'occhio la strada: non si ferma da solo."), emptyList(),
            listOf("Una volta sola: sullo schermo, ••• › Controllo › Personalizzazione pulsante, metti «Cruise control» su C2.", "Premi REC e conta fino a 3.", "Spingi le levette come vuoi il volo.", "Premi C2 (sul retro, a destra) e lascia le levette: il drone continua uguale.", "Per fermarlo: il pulsante Pausa. Poi REC.")),
        Flight("hyper", "Hyperlapse", "Le ore in pochi secondi: nuvole, traffico, tramonti.", Flight.Group.HELP, emptyList(),
            Course(P3(-6.0, -20.0, 13.0), listOf(8.0), pitch = -16.0, legs = listOf(leg("Avanza piano e scatta", ahead = 0.12))),
            listOf("Tempo di 1 secondo: persone e auto vengono mosse. Davanti va un filtro ND.",
                "Il Mini 5 Pro ha il diaframma fisso (f/1.8): al tramonto o con nuvole scure bastano ND64–ND128; in pieno sole 1 secondo vuole filtri molto più scuri.",
                "Intervallo di 2–3 secondi con persone e auto, fino a 5 per il cielo.",
                "Consuma molta batteria: parti con quella carica.",
                "Il percorso lo vuoi decidere tu, punto per punto? Nella Guida al drone c'è «Hyperlapse coi Waypoint»."), listOf("hyperlapse"),
            listOf("Da spento, monta il filtro ND sull'obiettivo.", "Sullo schermo, a destra, tocca l'icona della modalità di ripresa e scegli Hyperlapse.", "Metti i comandi manuali: ISO 100 e tempo 1 secondo. Se è troppo chiaro serve un ND più scuro.", "Scegli il tipo di volo, l'intervallo fra gli scatti (2–3 secondi, fino a 5 per il cielo) e la durata.", "Tocca Avvia: scatta le foto e monta il video da solo.")),
        Flight("hyper-waypoint", "Hyperlapse coi Waypoint", "Il percorso lo scegli tu, punto per punto: il drone lo rifà scattando le foto.", Flight.Group.HELP, emptyList(),
            Course(P3(-18.0, 12.0, 19.0), listOf(5.2, 5.2), aim = true, who = Course.Who.MONUMENT, plan = Diagram.TOP,
                legs = listOf(leg("Dal punto 1 al 2", side = 0.6), leg("Dal 2 al 3", side = 0.6, ahead = 0.2)),
                start = "Vola al primo punto, di lato al soggetto, lontano e più in alto di lui, e inquadralo."),
            listOf("La velocità non si sceglie: viene dalla lunghezza del percorso e dal numero di foto. Più il percorso è lungo, più il video corre.",
                "Il drone passa da un punto all'altro anche in curva: lascia spazio attorno e sotto, e prima prova il percorso guardandolo.",
                "Tieni il soggetto nello stesso punto dello schermo in ogni waypoint: il video gira attorno a lui senza strappi.",
                "Scatto, filtro ND e intervallo come nell'Hyperlapse normale. I nomi sullo schermo possono cambiare un po' con gli aggiornamenti di DJI Fly."), listOf("hyperlapse"),
            listOf("Da spento, monta il filtro ND sull'obiettivo.", "Sullo schermo, a destra, tocca l'icona della modalità di ripresa, scegli Hyperlapse e poi Waypoint.", "Metti i comandi manuali: ISO 100 e tempo 1 secondo.",
                "Vola con le levette al primo punto, inquadra e aggiungi il waypoint sullo schermo.", "Vola al punto dopo, gira il drone e la camera come li vuoi lì e aggiungilo. Vai avanti così: ne bastano due o tre.",
                "Scegli l'intervallo fra gli scatti (2–3 secondi, fino a 5 per il cielo) e la durata del video.", "Tocca il pulsante di scatto sullo schermo: il drone fa il percorso, scatta e monta il video. Le levette non si toccano.")),
    )

    /** I voli come movimenti, per i disegni e per le immagini delle persone ([People.needed]). */
    val moves: List<Move> get() = ALL.map { it.flown.move }

    fun byId(id: String?): Flight? = ALL.firstOrNull { it.id == id }

    /** Il volo coi comandi per fare il movimento [move]; null se non c'è. */
    fun of(move: String): Flight? = ALL.firstOrNull { it.manual && it.group != Flight.Group.HELP && move in it.moves } ?: ALL.firstOrNull { move in it.moves }
}
