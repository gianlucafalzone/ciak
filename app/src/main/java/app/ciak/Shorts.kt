package app.ciak

/**
 * I cortometraggi pronti da girare: la storia, i fotogrammi disegnati (`assets/corti/<cartella>`), le lenti, la luce, le
 * impostazioni e in che ordine girare. [project] ne fa un progetto, con una ripresa per inquadratura da spuntare.
 */
data class ShortFilm(
    val id: String,
    val title: String,
    /** una riga, per l'elenco */
    val line: String,
    val story: List<String>,
    val frames: List<Frame>,
    val light: List<String>,
    /** titolo e spiegazione */
    val lenses: List<Pair<String, String>>,
    val settings: List<Pair<String, String>>,
    /** prima di girare, poi i luoghi nell'ordine in cui conviene */
    val before: String,
    val places: List<String>,
    val alone: List<String>,
    val sound: List<String>,
) {
    data class Frame(val title: String, val seconds: Int, val image: String, val place: String, val lens: String,
                     val camera: String, val light: String, val action: String, val sound: String)

    val seconds: Int get() = frames.sumOf { it.seconds }

    fun file(f: Frame) = "corti/$id/${f.image}.webp"

    /** I numeri delle inquadrature (da 1) da girare in [place]. */
    fun numbers(place: String): List<Int> = frames.indices.filter { frames[it].place == place }.map { it + 1 }

    /** L'id del suo progetto: sempre lo stesso, così si crea una volta sola. */
    val projectId: String get() = "corto-$id"

    /** Il progetto con le riprese nell'ordine in cui conviene girarle, luogo per luogo. */
    fun project(): Project {
        val spots = places.map { Spot("$projectId-${it.lowercase().replace(' ', '-')}", it) }
        val shots = places.flatMapIndexed { p, place ->
            numbers(place).map { n ->
                val f = frames[n - 1]
                Shot("$projectId-$n", "$n. ${f.title}", spots[p].id, framing = "Dettaglio", movement = Moves.byId("static")!!.name, lens = f.lens,
                    fps = "25p", profile = "S-Cinetone", seconds = f.seconds,
                    note = "Camera: ${f.camera}\nLuce: ${f.light}\nAzione: ${f.action}\nSuono: ${f.sound}")
            }
        }
        return Project(projectId, title, note = before, spots = spots, shots = shots)
    }

    companion object {
        fun of(id: String?): ShortFilm? = ALL.firstOrNull { it.id == id }

        private val NO_LIGHT = ShortFilm("luce", "Non accendere la luce", "Suspense in casa, di notte: una persona sola, nessun dialogo",
            listOf(
                "Sono le 3:07. Il telefono si accende da solo sul comodino. Un uomo apre gli occhi e legge: il messaggio viene dal suo stesso contatto, «Io». Dice: «Non accendere la luce.»",
                "Allunga la mano verso l'interruttore. Si ferma a un centimetro. Si alza scalzo, al buio, e apre la porta del corridoio. Ascolta. Niente.",
                "Il telefono vibra di nuovo. È una foto: lui, di spalle, in quel corridoio. Scattata adesso.",
                "Dietro di lui, fuori fuoco, c'è una sagoma. Lui non si volta. Il dito trova l'interruttore. Clic. Nero. Sul pavimento resta solo il telefono acceso: «Te l'avevo detto.»"),
            listOf(
                Frame("Il telefono si accende", 6, "phone", "Camera da letto", "Sirui 75 mm anamorfico",
                    "Dettaglio, camera all'altezza del comodino, ferma. Inclina lo schermo finché la sua luce striscia nell'obiettivo.",
                    "Solo lo schermo del telefono. Un bicchiere d'acqua accanto prende il riflesso.",
                    "Nero per tre secondi, poi lo schermo si accende: 3:07.",
                    "Vibrazione sul legno, fortissima nel silenzio."),
                Frame("L'occhio si apre", 5, "eye", "Camera da letto", "65 mm f/2, Super 35",
                    "Alla distanza minima, f/4. Inquadri circa 16 cm di viso: stringi sull'occhio al montaggio, oppure usa un tubo di prolunga.",
                    "Il telefono appena fuori campo, a sinistra e a 20 cm: si riflette nella pupilla.",
                    "Apri piano. Resta immobile. Un solo battito di ciglia.",
                    "Il respiro si ferma."),
                Frame("Il messaggio", 5, "msg", "Camera da letto", "65 mm f/2, Super 35",
                    "Lo schermo riempie il quadro. Camera sopra la tua spalla.",
                    "Lo schermo, a luminosità bassa: le scritte non devono bruciarsi.",
                    "Il pollice resta sospeso e non tocca nulla.",
                    "Un ronzio elettrico appena percepibile."),
                Frame("La mano si ferma", 6, "sw", "Interruttore", "65 mm f/2, Super 35",
                    "Strettissima sull'interruttore, di profilo. Fuoco sul tasto, non sulla mano.",
                    "Lampada nell'altra stanza, rimbalzata sul muro: sfiora la placca.",
                    "Il dito entra in quadro già fuori fuoco, diventa nitido, si ferma a un centimetro. Trema.",
                    "Silenzio pieno."),
                Frame("I piedi sul pavimento", 6, "feet", "Camera da letto", "Sirui 75 mm anamorfico",
                    "Camera appoggiata a terra, a circa un metro dai piedi.",
                    "Solo la riga di luce sotto la porta, da dietro.",
                    "Un piede scende, poi l'altro. Aspetta due secondi prima del passo.",
                    "Pelle sul pavimento, uno scricchiolio."),
                Frame("Le dita sulla porta", 8, "door", "Corridoio", "105 mm f/1.4",
                    "Dettaglio sul bordo della porta, da almeno un metro, f/2. Camera ferma.",
                    "Lampada dietro la porta: la lama di luce si allarga mentre apri.",
                    "Quattro dita girano attorno al bordo e tirano, lentissime.",
                    "Il cigolio, allungato al montaggio."),
                Frame("Ascolta", 7, "ear", "Corridoio", "105 mm f/1.4",
                    "Orecchio e guancia da dietro, da almeno un metro, f/1.4. Il corridoio è una macchia.",
                    "Controluce dal fondo: disegna solo il bordo del viso.",
                    "Giri appena la testa, come se avessi sentito qualcosa.",
                    "Un respiro che non è il tuo, bassissimo."),
                Frame("La foto", 6, "photo", "Corridoio", "65 mm f/2, Super 35",
                    "Lo schermo riempie il quadro, come nel 3.",
                    "Lo schermo. La foto è scura, quindi il buio aumenta.",
                    "Appare la foto di spalle. Il telefono scende di un centimetro.",
                    "Parte il suono basso che cresce."),
                Frame("Qualcosa dietro", 8, "both", "Corridoio", "105 mm f/1.4, Super 35",
                    "Occhio a sinistra, buio a destra. Da un metro, f/1.4: a fuoco c'è solo l'occhio.",
                    "Telefono di lato sul viso, lampada debole dietro la sagoma.",
                    "Muovi solo la pupilla verso il fondo, mai la testa. La sagoma è una giacca col cappuccio su una gruccia, a 2 metri: fuori fuoco sembra una persona.",
                    "Il suono cresce. Il tuo respiro accelera."),
                Frame("Clic", 3, "press", "Interruttore", "65 mm f/2, Super 35",
                    "Identica alla 4: stesso cavalletto, stesso fuoco.",
                    "Come la 4. Tagli al nero esattamente sul clic.",
                    "Il dito preme, deciso.",
                    "Clic secco, poi due secondi di niente."),
                Frame("Te l'avevo detto", 8, "end", "Pavimento", "Sirui 75 mm anamorfico",
                    "Il telefono a terra, camera rasoterra. Ferma fino alla fine.",
                    "Solo lo schermo.",
                    "Nessuno in quadro. Dopo sei secondi lo schermo si spegne da solo.",
                    "La vibrazione sul pavimento, poi silenzio.")),
            listOf(
                "Non girare senza luce: verrebbe solo rumore. Tieni una luce piccola per inquadratura e lascia nero tutto il resto.",
                "La luce arriva sempre di lato o da dietro, mai da dove sta la camera. Metà faccia deve restare nera.",
                "Bastano il telefono e una lampada da tavolo puntata contro un muro in un'altra stanza, con la porta socchiusa.",
                "Chiudi le tapparelle e copri led e display. Dietro di te lascia 2 metri o più di buio: una parete vicina prende luce e rovina la notte."),
            listOf(
                "65 mm f/2" to "La lente dei dettagli: occhio, messaggi, interruttore.",
                "105 mm f/1.4" to "Raccoglie più luce di tutte e scioglie il fondo: la giacca sembra una persona. Vuole circa un metro di distanza.",
                "75 mm anamorfico 1,6×" to "Per il telefono e la riga sotto la porta: una luce forte nell'obiettivo può dare la striscia orizzontale. È meno luminoso: sali a ISO 3200.",
                "35 mm anamorfico 1,6×" to "Troppo largo per inquadrature così strette. Al massimo un totale del corridoio, se al montaggio manca respiro."),
            listOf(
                "4K, 25p, 1/50" to "Il movimento da cinema, e le lampade di casa non sfarfallano.",
                "ISO 800–3200" to "S-Cinetone è il più semplice. In S-Log3 usa 800 o 3200, le due sensibilità base. Se serve di più, avvicina la luce.",
                "Bianco fisso a 4000 K" to "Il telefono diventa freddo, la lampada calda. In automatico il colore cambierebbe durante la ripresa.",
                "Super 35 per stringere" to "Con APS-C/Super 35 acceso il 65 inquadra come un 98 e il 105 come un 158, dalla stessa distanza.",
                "Tutto in 2,39:1" to "Gli anamorfici, allargati di 1,6, si tagliano un po' ai lati; le altre lenti sopra e sotto.",
                "Fuoco manuale" to "Metti un oggetto dove starai tu, metti a fuoco con l'ingranditore, poi prendi il suo posto."),
            "Prima di tutto fatti la foto di spalle nel corridoio, con l'autoscatto. Poi prepara tre immagini a schermo intero: i due messaggi e questa foto.",
            listOf("Camera da letto", "Interruttore", "Corridoio", "Pavimento"),
            listOf(
                "Cavalletto sempre, schermo della Sony girato verso di te.",
                "Avvia la registrazione, conta fino a cinque, recita, resta fermo altri cinque secondi: l'attesa serve al montaggio.",
                "Tre riprese per inquadratura, ogni volta più lente. Di solito la più lenta è quella buona.",
                "Leggi sulle lenti la distanza minima di fuoco: se il fotogramma non entra, allontanati e stringi con Super 35.",
                "Prova prima lo schermo del telefono: se nel video compaiono bande, alza la luminosità e allontanalo."),
            listOf(
                "Registra a parte, da vicinissimo: il respiro, i piedi, la porta, il clic, la vibrazione sul legno, e un minuto di silenzio della stanza da tenere sotto tutto.",
                "Niente musica fino alla foto. Lì un suono basso che cresce, e al clic si taglia tutto: due secondi di nero e silenzio prima dell'ultima inquadratura."))

        val ALL = listOf(NO_LIGHT)
    }
}
