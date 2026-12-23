package app.ciak

import kotlin.math.abs

/**
 * Come stanno i comandi del radiocomando DJI nella modalità 2, quella di fabbrica: da -1 a 1, 0 al centro. Levetta sinistra:
 * [up] su e giù, [turn] gira a destra (+) o a sinistra. Levetta destra: [ahead] avanti e indietro, [side] a destra (+) o a
 * sinistra. Rotella sinistra: [tilt] la camera in su (+) o in giù. Rotella destra: [zoom], o [roll] tenendo premuto C1.
 */
data class Sticks(val up: Double = 0.0, val turn: Double = 0.0, val ahead: Double = 0.0, val side: Double = 0.0,
                  val tilt: Double = 0.0, val zoom: Double = 0.0, val roll: Double = 0.0) {

    private fun much(v: Double) = when { abs(v) <= 0.35 -> "poco"; abs(v) <= 0.65 -> "a metà"; else -> "quasi tutta" }

    /** Cosa fare con ogni comando che si usa, a parole: il comando, e come si muove. */
    fun words(): List<Pair<String, String>> = buildList {
        fun stick(name: String, v: Double, h: Double, plus: Pair<String, String>, minus: Pair<String, String>, right: String, left: String) {
            val parts = listOfNotNull(
                (if (v > 0) plus else minus).takeIf { v != 0.0 }?.let { (way, does) -> "${much(v)} $way" to does },
                if (h == 0.0) null else "${much(h)} a ${if (h > 0) "destra" else "sinistra"}" to if (h > 0) right else left)
            if (parts.isNotEmpty()) add(name to parts.joinToString(" e ") { it.first } + ": " + parts.joinToString(" e ") { it.second })
        }
        stick("Levetta sinistra", up, turn, "in su" to "sale", "in giù" to "scende", "gira a destra", "gira a sinistra")
        stick("Levetta destra", ahead, side, "in avanti" to "va avanti", "indietro" to "va indietro", "va a destra", "va a sinistra")
        if (tilt != 0.0) add("Rotella sinistra" to "piano: la camera ${if (tilt > 0) "si alza" else "si abbassa"}")
        if (zoom != 0.0) add("Rotella destra" to "piano: ${if (zoom > 0) "stringe" else "allarga"} lo zoom")
        if (roll != 0.0) add("C1 premuto + rotella destra" to "l'immagine si inclina e gira")
    }
}

/** Un pezzo di volo: cosa si fa e i comandi, tenuti così. */
class Leg(val label: String, val sticks: Sticks)

/** Un volo della guida: l'effetto, i pezzi coi comandi (nessuno se lo fa il drone), i passi, un consiglio, e i [moves] che gli somigliano. */
class Flight(val id: String, val name: String, val effect: String, val group: Group, val legs: List<Leg>, val steps: List<String>,
             val tip: String, val moves: List<String> = emptyList()) {
    enum class Group(val title: String, val subtitle: String) {
        BASE("Una levetta alla volta", "Le basi: un comando solo, sempre con la stessa spinta"),
        MIXED("Due comandi insieme", "Gli effetti da cinema: le mani lavorano insieme, piano"),
        DOWN("Con la camera a piombo", "La camera guarda dritto in giù"),
        AUTO("Lo fa da solo: QuickShots e MasterShots", "Scegli il soggetto, tocchi e il drone vola e registra"),
        HELP("Ti aiuta: segue, ricorda, tiene la velocità", "Le modalità intelligenti di DJI Fly"),
    }
}

/**
 * La guida al drone, un DJI Mini 5 Pro: ogni volo coi comandi. I nomi e come si avviano le modalità vengono dal manuale DJI
 * (v1.0, dicembre 2025).
 */
object Flights {
    const val DRONE = "DJI Mini 5 Pro"

    private fun leg(label: String, up: Double = 0.0, turn: Double = 0.0, ahead: Double = 0.0, side: Double = 0.0, tilt: Double = 0.0, zoom: Double = 0.0, roll: Double = 0.0) =
        Leg(label, Sticks(up, turn, ahead, side, tilt, zoom, roll))

    private const val QUICK = "In DJI Fly tocca l'icona della modalità di ripresa, a destra, e scegli QuickShots."
    private const val PICK = "Trascina un riquadro sul soggetto (o tocca il «+») e avvia."
    private const val BACK = "Alla fine il drone torna da solo dov'era partito. Per fermarlo prima: il pulsante Pausa."
    private const val FOCUS = "Trascina un riquadro sul soggetto: si apre FocusTrack."

    /** Da ricordare prima di ogni volo. */
    val BEFORE = listOf(
        "Interruttore su C (Cine): il drone è più lento e i movimenti vengono morbidi. S (Sport) spegne i sensori degli ostacoli: per riprendere non serve.",
        "Metti a posto l'inquadratura, avvia la registrazione, conta fino a 3, poi muovi le levette.",
        "Parti e fermati piano: la levetta si spinge un po' alla volta, e si tiene sempre uguale.",
        "Se qualcosa non va: lascia le levette o premi il pulsante Pausa, e il drone si ferma in aria.",
        "Prova il percorso una volta senza registrare, guardando il drone e non lo schermo.")

    val RULES = "Con la batteria normale il Mini 5 Pro pesa 249,9 g ed è di classe C0; con la batteria Plus arriva a 355 g, è di classe C1 e " +
        "serve l'attestato A1/A3."

    val ALL: List<Flight> = listOf(
        // ---- una levetta alla volta
        Flight("su", "Salita e discesa", "Il posto si apre piano per piano, come un ascensore.", Flight.Group.BASE,
            listOf(leg("Sali", up = 0.5), leg("Oppure scendi", up = -0.35)),
            listOf("Metti la camera dritta davanti a te.", "Solo la levetta sinistra, in su. La destra non si tocca.", "Lascia la levetta piano per fermarti."),
            "Bello davanti a un palazzo o a un campanile.", listOf("pedestal")),
        Flight("avanti", "Avanti", "Ti avvicini al soggetto: diventa importante.", Flight.Group.BASE,
            listOf(leg("Vai avanti", ahead = 0.4)),
            listOf("Punta il drone sul soggetto, da lontano.", "Solo la levetta destra, in avanti.", "Fermati ad alcuni metri dalle persone."),
            "Tieni qualcosa vicino a terra o ai lati: si sente di più che avanzi.", listOf("push-in")),
        Flight("indietro", "Indietro", "Il soggetto resta e il posto si apre attorno: un finale.", Flight.Group.BASE,
            listOf(leg("Vai indietro", ahead = -0.4)),
            listOf("Parti vicino al soggetto, a qualche metro.", "Guarda dietro al drone: niente alberi né fili.", "Solo la levetta destra, indietro."),
            "Non vedi dove vai: fai prima un giro di prova.", listOf("pull-out")),
        Flight("lato", "Di lato", "Il paesaggio scorre, come da un treno.", Flight.Group.BASE,
            listOf(leg("Vai a destra", side = 0.4)),
            listOf("Metti la camera dritta su quello che vuoi far scorrere.", "Solo la levetta destra, di lato.", "Tieni sempre la stessa distanza."),
            "Con un ramo o un palo vicino al drone si sente la profondità.", listOf("slide", "track", "parallax")),
        Flight("panoramica", "Panoramica", "Giri lo sguardo: si vede tutto il posto.", Flight.Group.BASE,
            listOf(leg("Gira", turn = 0.2)),
            listOf("Fermo in aria.", "Solo la levetta sinistra, di lato, appena.", "Parti e arriva su qualcosa di preciso."),
            "È il comando più nervoso: spingi pochissimo.", listOf("pan")),
        Flight("inclina", "Inclinare la camera", "Dalla strada sotto di te fino all'orizzonte.", Flight.Group.BASE,
            listOf(leg("Alza la camera", tilt = 0.4)),
            listOf("Fermo in aria, con la camera verso il basso.", "Solo la rotella sinistra, piano, fino all'orizzonte.", "Anche al contrario: dall'orizzonte in giù."),
            "Nelle impostazioni di DJI Fly puoi rallentare la rotella.", listOf("tilt")),
        Flight("basso", "Volo basso e veloce", "La terra corre sotto: velocità.", Flight.Group.BASE,
            listOf(leg("Avanti deciso", ahead = 0.8)),
            listOf("Scendi a 1–2 m sopra un prato o una strada vuota.", "Camera dritta in avanti.", "Solo la levetta destra, in avanti, decisa."),
            "Sull'acqua i sensori sbagliano l'altezza: resta più in alto.", listOf("low", "pass-through")),
        Flight("fermo", "Fermo in aria", "Un treppiede alto quanto vuoi.", Flight.Group.BASE,
            listOf(leg("Lascia le levette")),
            listOf("Trova l'inquadratura e lascia tutto.", "Registra almeno 10 secondi.", "Non correggere: se si sposta un po', rifalla."),
            "Meglio nelle ore senza vento.", listOf("static", "high")),

        // ---- due comandi insieme
        Flight("orbita", "Orbita", "Giri attorno al soggetto, che resta al centro.", Flight.Group.MIXED,
            listOf(leg("A sinistra girando a destra", side = -0.4, turn = 0.3)),
            listOf("Soggetto al centro, ad almeno 5–10 m.", "Levetta destra di lato, e insieme la sinistra dal lato opposto.",
                "Se il soggetto scappa verso un bordo, gira un po' di più verso di lui."),
            "Le levette vanno una contro l'altra: a sinistra e a destra. Se non ti riesce, usa «Punto di interesse».", listOf("orbit", "arc")),
        Flight("spirale", "Spirale in salita", "L'orbita che sale e si allarga: il finale più grande.", Flight.Group.MIXED,
            listOf(leg("Orbita e sali", side = -0.4, turn = 0.25, up = 0.35, ahead = -0.2)),
            listOf("Comincia un'orbita.", "Quando è regolare, aggiungi un po' di salita con la levetta sinistra.", "Con la destra tira appena indietro, così il giro si allarga."),
            "Coi comandi bloccati dal Cruise control viene molto più liscia."),
        Flight("gru", "Gru in salita", "Sali e tieni il soggetto al centro, sempre più piccolo.", Flight.Group.MIXED,
            listOf(leg("Sali e abbassa la camera", up = 0.45, tilt = -0.3)),
            listOf("Parti basso, a 2–3 m, col soggetto davanti.", "Levetta sinistra in su.", "Insieme, rotella sinistra: la camera si abbassa quanto basta per tenerlo al centro."),
            "Pollice sulla levetta e indice sulla rotella: è la stessa mano, provalo da fermo.", listOf("crane")),
        Flight("gru-giu", "Gru in discesa", "Dall'alto arrivi al viso.", Flight.Group.MIXED,
            listOf(leg("Scendi e alza la camera", up = -0.35, tilt = 0.3)),
            listOf("Parti alto, con la camera verso il basso.", "Levetta sinistra in giù, piano.", "Insieme, la rotella sinistra alza la camera."),
            "Fermati qualche metro sopra le persone.", listOf("crane-down")),
        Flight("allontana", "Indietro e su", "Dal soggetto al posto intero: la «Dronie» fatta a mano.", Flight.Group.MIXED,
            listOf(leg("Indietro e sali", ahead = -0.45, up = 0.4)),
            listOf("Parti a qualche metro, con la camera un po' in giù.", "Levetta destra indietro e sinistra in su, insieme.",
                "Con la stessa spinta il soggetto resta al centro da solo."),
            "Guarda cosa c'è dietro prima di partire.", listOf("aerial-pullback")),
        Flight("svela", "Svelamento", "Sbuchi da dietro un ostacolo e si vede tutto.", Flight.Group.MIXED,
            listOf(leg("Sali e alza la camera", up = 0.4, tilt = 0.2)),
            listOf("Mettiti basso dietro un muro, un albero o una collina.", "Levetta sinistra in su, piano.", "Quando sbuchi, alza un po' la camera verso l'orizzonte."),
            "Più l'ostacolo è vicino, più la sorpresa è grande. Ma lascia qualche metro.", listOf("reveal")),
        Flight("scavalca", "Sopra l'ostacolo", "Sali, passi sopra e scendi dall'altra parte.", Flight.Group.MIXED,
            listOf(leg("Sali", up = 0.5), leg("Passa sopra", ahead = 0.45), leg("Scendi", up = -0.35)),
            listOf("Sali finché l'ostacolo è ben sotto.", "Avanti con la levetta destra.", "Dall'altra parte scendi piano."),
            "Comincia il pezzo dopo un attimo prima di finire quello di prima: diventa una curva sola.", listOf("crane-over")),
        Flight("aerea", "Aerea classica", "Avanzi e sali: la grandezza del posto.", Flight.Group.MIXED,
            listOf(leg("Avanti, su, camera in giù", ahead = 0.45, up = 0.25, tilt = -0.15)),
            listOf("Levetta destra in avanti.", "Aggiungi un po' di salita con la sinistra.", "Abbassa piano la camera per tenere il posto al centro."),
            "All'alba e al tramonto, con le ombre lunghe.", listOf("drone")),
        Flight("sorvola", "Sorvolo", "Arrivi sul soggetto e lo guardi da sopra.", Flight.Group.MIXED,
            listOf(leg("Avanti e abbassa la camera", ahead = 0.4, tilt = -0.35)),
            listOf("Parti lontano, più in alto del soggetto.", "Levetta destra in avanti.", "La rotella abbassa la camera: arriva a piombo quando sei sopra."),
            "Su monumenti, barche, scogli. Mai sopra le persone.", listOf("push-tilt")),
        Flight("curva", "Curva larga", "Voli come un aereo, seguendo una strada o la costa.", Flight.Group.MIXED,
            listOf(leg("Avanti", ahead = 0.5), leg("Curva a destra", ahead = 0.5, turn = 0.2), leg("Curva a sinistra", ahead = 0.5, turn = -0.2)),
            listOf("Levetta destra in avanti, sempre uguale.", "La sinistra, appena di lato, fa la curva.", "Comincia a girare prima della curva vera."),
            "La destra non si muove mai: curva solo la sinistra."),
        Flight("galleggia", "Galleggiare", "Lentissimo, in due direzioni: sembra un sogno.", Flight.Group.MIXED,
            listOf(leg("Appena avanti e su", ahead = 0.15, up = 0.12)),
            listOf("Modalità C (Cine).", "Tutte e due le levette appena toccate.", "Tieni così per 10–15 secondi."),
            "Bello sull'acqua e sulla nebbia.", listOf("floating")),
        Flight("fianco", "Accanto a chi si muove", "Viaggi di fianco a una persona o a un'auto.", Flight.Group.MIXED,
            listOf(leg("Di lato alla sua velocità", side = 0.55)),
            listOf("Affianca il soggetto, la camera su di lui.", "Levetta destra di lato, veloce come lui.", "La sinistra corregge appena se scappa dall'inquadratura."),
            "Da solo lo fa ActiveTrack.", listOf("tracking", "car")),
        Flight("segui", "Alle spalle", "Segui qualcuno: si va con lui.", Flight.Group.MIXED,
            listOf(leg("Avanti alla sua velocità", ahead = 0.5)),
            listOf("Dietro al soggetto, un po' più in alto della testa.", "Levetta destra in avanti, veloce come lui.", "La sinistra, di lato, per seguirlo nelle curve."),
            "Da solo lo fa ActiveTrack.", listOf("follow", "chase-car")),
        Flight("precedi", "Davanti, all'indietro", "Il soggetto ti viene incontro.", Flight.Group.MIXED,
            listOf(leg("Indietro alla sua velocità", ahead = -0.5)),
            listOf("Davanti al soggetto, la camera sul viso.", "Levetta destra indietro, veloce come lui.", "Percorso libero, provato prima a piedi."),
            "È il più difficile: qualcuno guardi dietro al drone.", listOf("lead")),
        Flight("vertigo", "Effetto vertigine", "Il soggetto resta uguale e lo sfondo si allarga o si schiaccia.", Flight.Group.MIXED,
            listOf(leg("Indietro e stringi", ahead = -0.35, zoom = 0.4)),
            listOf("Parti vicino al soggetto, zoom a 1×.", "Levetta destra indietro.", "Insieme la rotella destra stringe lo zoom: il soggetto deve restare grande uguale."),
            "Lo zoom oltre l'ottica perde qualità: resta entro 2×.", listOf("dolly-zoom")),
        Flight("rollio", "Orizzonte che gira", "L'immagine si inclina, come in un caccia.", Flight.Group.MIXED,
            listOf(leg("Avanti e inclina", ahead = 0.45, roll = 0.4)),
            listOf("Levetta destra in avanti.", "Tieni premuto C1 e gira la rotella destra: la camera ruota sull'asse.", "Riportala dritta prima di finire."),
            "Col radiocomando RC-N3: tieni il pulsante personalizzabile e gira la rotella. Da solo lo fa il QuickShot «Ruota»."),

        // ---- a piombo
        Flight("vortice", "Vortice", "Il mondo gira attorno al soggetto, visto da sopra.", Flight.Group.DOWN,
            listOf(leg("Camera a piombo", tilt = -0.6), leg("Gira e sali", turn = 0.35, up = 0.35)),
            listOf("Sopra il soggetto, abbassa la camera a 90° con la rotella.", "Levetta sinistra di lato: l'immagine gira.", "Se la spingi anche in su, ti allontani girando."),
            "Una levetta sola, in diagonale: tienila sempre nello stesso punto.", listOf("vortex")),
        Flight("trapano", "Cavatappi in discesa", "Scendi girando verso il soggetto.", Flight.Group.DOWN,
            listOf(leg("Camera a piombo", tilt = -0.6), leg("Gira e scendi", turn = 0.35, up = -0.4)),
            listOf("Parti alto, camera a 90°.", "Levetta sinistra in giù e di lato, in diagonale.", "Fermati ben sopra il soggetto."),
            "Più sicuro: fallo in salita e montalo al contrario.", listOf("spin")),
        Flight("caduta", "Caduta", "Precipiti dall'alto.", Flight.Group.DOWN,
            listOf(leg("Camera a piombo", tilt = -0.6), leg("Scendi deciso", up = -0.8), leg("Frena", up = -0.25)),
            listOf("Sali in alto (massimo 120 m), camera a 90°.", "Levetta sinistra in giù, decisa.", "Rallenta molto prima della fine."),
            "In montaggio la unisci a una mappa: è lo zoom dallo spazio.", listOf("falling", "earth-zoom")),
        Flight("mappa", "Mappa che scorre", "Strade, campi e onde come un disegno.", Flight.Group.DOWN,
            listOf(leg("Camera a piombo", tilt = -0.6), leg("Avanti", ahead = 0.35)),
            listOf("Camera a 90°.", "Solo la levetta destra, in avanti, piano.", "Allinea prima il drone alla strada o alla riva."),
            "Con le ombre lunghe della sera è ancora più bella."),

        // ---- da solo
        Flight("dronie", "Dronie", "Vola indietro e sale, con la camera sul soggetto.", Flight.Group.AUTO, emptyList(),
            listOf(QUICK, "Scegli «Dronie».", PICK, BACK), "Dietro al drone deve essere tutto libero.", listOf("aerial-pullback")),
        Flight("rocket", "Razzo", "Sale dritto con la camera che guarda in giù.", Flight.Group.AUTO, emptyList(),
            listOf(QUICK, "Scegli «Razzo» (Rocket).", PICK, BACK), "Controlla che sopra non ci siano rami o fili.", listOf("crane")),
        Flight("circle", "Cerchio", "Gira attorno al soggetto.", Flight.Group.AUTO, emptyList(),
            listOf(QUICK, "Scegli «Cerchio» (Circle) e il verso.", PICK, BACK), "La distanza da cui parti è il raggio del giro: guarda tutto attorno.", listOf("orbit")),
        Flight("helix", "Spirale", "Sale e si allontana girando attorno.", Flight.Group.AUTO, emptyList(),
            listOf(QUICK, "Scegli «Spirale» (Helix).", PICK, BACK), "Serve molto spazio: il giro si allarga.", listOf("orbit")),
        Flight("boomerang", "Boomerang", "Un giro ovale: si allontana salendo e torna scendendo.", Flight.Group.AUTO, emptyList(),
            listOf(QUICK, "Scegli «Boomerang».", PICK, BACK), "DJI chiede almeno 30 m liberi attorno e 10 m sopra."),
        Flight("asteroid", "Asteroide", "Va via, sale, e il posto diventa un piccolo pianeta.", Flight.Group.AUTO, emptyList(),
            listOf(QUICK, "Scegli «Asteroide».", PICK, BACK), "DJI chiede 40 m liberi dietro e 50 m sopra. In montaggio, al contrario: dal pianeta al soggetto."),
        Flight("ruota", "Ruota", "La camera gira sull'asse mentre il drone vola.", Flight.Group.AUTO, emptyList(),
            listOf(QUICK, "Scegli «Ruota».", PICK, BACK), "È la novità del Mini 5 Pro: la camera ruota fino a 225°."),
        Flight("master", "MasterShots", "Tante riprese diverse in fila, scelte dal drone.", Flight.Group.AUTO, emptyList(),
            listOf("In DJI Fly tocca l'icona della modalità di ripresa, a destra, e scegli MasterShots.", "Trascina un riquadro sul soggetto e regola l'area.", "Avvia: vola e registra tutto da solo.", BACK),
            "Comodo quando hai poco tempo: poi scegli i pezzi più belli."),

        // ---- ti aiuta
        Flight("riflettore", "Riflettore (Spotlight)", "Tu voli dove vuoi, la camera resta sul soggetto.", Flight.Group.HELP,
            listOf(leg("Tu muovi solo la destra", side = 0.45)),
            listOf(FOCUS, "Scegli «Riflettore».", "Vola con la levetta destra: a girare verso il soggetto ci pensa il drone."),
            "Il modo più facile per orbite e archi a mano. In modalità S gli ostacoli non li vede.", listOf("arc", "orbit")),
        Flight("poi", "Punto di interesse", "L'orbita perfetta, da sola.", Flight.Group.HELP, emptyList(),
            listOf(FOCUS, "Scegli «Punto di interesse» (POI).", "Imposta verso e velocità sullo schermo, poi avvia.", "Per fermarlo: il pulsante Pausa."),
            "Va bene per cose ferme e per auto, barche e persone.", listOf("orbit")),
        Flight("active", "ActiveTrack", "Segue da solo una persona, un'auto o una barca.", Flight.Group.HELP, emptyList(),
            listOf(FOCUS, "Scegli «ActiveTrack».", "Con la rotella sullo schermo scegli da che lato seguire: dietro, di fianco, davanti.", "«Auto» lascia scegliere tutto al drone."),
            "Segue fino a 12 m/s (43 km/h): una persona da 4 a 20 m, un'auto da 4 a 50 m. Rami sottili e fili non li vede.", listOf("follow", "tracking", "lead")),
        Flight("waypoint", "Volo Waypoint", "Ripete lo stesso percorso quando vuoi: giorno e notte, estate e inverno.", Flight.Group.HELP, emptyList(),
            listOf("Tocca l'icona Waypoint, a sinistra nella vista della camera.", "Vola nei punti che vuoi e aggiungili uno a uno.", "Avvia: il drone ripassa da tutti.", "Tocca di nuovo l'icona per uscire: il percorso resta salvato."),
            "Fra un punto e l'altro il drone può passare più basso dei punti: lascia spazio sotto."),
        Flight("cruise", "Cruise control", "Blocca la velocità: niente più dita che tremano.", Flight.Group.HELP,
            listOf(leg("Spingi, poi premi il pulsante", ahead = 0.45)),
            listOf("Una volta sola: in DJI Fly, Controllo › Personalizzazione pulsante, metti «Cruise control» su C2.", "Spingi le levette come vuoi il volo.", "Premi il pulsante e lascia le levette: il drone continua uguale.", "Per uscire: il pulsante Pausa."),
            "Ottimo per la spirale e per i voli lunghi e dritti. Tieni d'occhio la strada."),
        Flight("hyper", "Hyperlapse", "Le ore in pochi secondi: nuvole, traffico, tramonti.", Flight.Group.HELP, emptyList(),
            listOf("In DJI Fly tocca l'icona della modalità di ripresa e scegli Hyperlapse.", "Scegli il tipo di volo, l'intervallo fra gli scatti e la durata.", "Avvia: scatta le foto e monta il video da solo."),
            "Consuma molta batteria: parti con quella carica.", listOf("hyperlapse")),
    )

    fun byId(id: String?): Flight? = ALL.firstOrNull { it.id == id }

    /** Il volo coi comandi per fare il movimento [move]; null se non c'è. */
    fun of(move: String): Flight? = ALL.firstOrNull { it.legs.isNotEmpty() && it.group != Flight.Group.HELP && move in it.moves } ?: ALL.firstOrNull { move in it.moves }
}
