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
                     val camera: String, val light: String, val action: String, val sound: String,
                     /** cosa si vede nel film, in parole semplici */
                     val see: String,
                     /** come si prepara e si gira, passo per passo */
                     val steps: List<String>,
                     /** cosa mostra il telefono in scena, se c'è ([PropActivity]) */
                     val prop: Prop? = null)

    val seconds: Int get() = frames.sumOf { it.seconds }

    fun file(f: Frame) = "corti/$id/${f.image}.webp"

    /** Sotto che nome si salva il telefono di scena dell'inquadratura [i] (da 0). */
    fun propKey(i: Int) = "$id-${i + 1}"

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
                    fps = "25p", profile = "S-Log3", seconds = f.seconds,
                    note = "Si vede: ${f.see}\n\nCome si fa:\n${f.steps.mapIndexed { i, x -> "${i + 1}. $x" }.joinToString("\n")}\n\nCamera: ${f.camera}\nLuce: ${f.light}\nAzione: ${f.action}\nSuono: ${f.sound}")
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
                    "Vibrazione sul legno, fortissima nel silenzio.",
                    "Un comodino al buio. All'improvviso lo schermo del telefono si accende: sono le 3:07.",
                    listOf("Qui sotto apri il telefono di scena: è pronto, con le 3:07 su una pioggia blu. Scegli colore e luminosità.",
                        "Appoggialo coricato sul comodino, un po' inclinato verso la camera, con il bicchiere d'acqua accanto.",
                        "Spegni le luci, avvia la registrazione e poi tocca «Avvia»: hai dieci secondi di nero per togliere la mano.",
                        "Si accende da solo e vibra. Non toccarlo più: al montaggio tieni tre secondi di nero e tre di schermo acceso."),
                    Prop(Prop.Kind.CLOCK, "3:07", rain = true, delay = 10, buzz = true)),
                Frame("L'occhio si apre", 5, "eye", "Camera da letto", "65 mm f/2, Super 35",
                    "Alla distanza minima, f/4. Inquadri circa 16 cm di viso: stringi sull'occhio al montaggio, oppure usa un tubo di prolunga.",
                    "Il telefono appena fuori campo, a sinistra e a 20 cm: si riflette nella pupilla.",
                    "Apri piano. Resta immobile. Un solo battito di ciglia.",
                    "Il respiro si ferma.",
                    "Solo un tuo occhio chiuso, che si apre. Nella pupilla c'è il riflesso bianco del telefono.",
                    listOf("Sdraiati sul letto. La Sony è sul cavalletto, davanti al viso.",
                        "Avvia il telefono di scena: qui è tutto bianco, già acceso. Tienilo di lato, a 20 cm, fuori dall'inquadratura.",
                        "Metti a fuoco sulle ciglia, poi non muovere più la testa.",
                        "Chiudi gli occhi, conta fino a cinque, apri piano e guarda verso il telefono."),
                    Prop(Prop.Kind.LIGHT, color = Prop.WHITE, delay = 0, light = 60)),
                Frame("Il messaggio", 5, "msg", "Camera da letto", "65 mm f/2, Super 35",
                    "Lo schermo riempie il quadro. Camera sopra la tua spalla.",
                    "Lo schermo, a luminosità bassa: le scritte non devono bruciarsi.",
                    "Il pollice resta sospeso e non tocca nulla.",
                    "Un ronzio elettrico appena percepibile.",
                    "Il telefono nella tua mano, ripreso da sopra la spalla. Si legge: «Io. Non accendere la luce.»",
                    listOf("Apri il telefono di scena qui sotto: il messaggio è già scritto, con «Io» e le 3:07.",
                        "Abbassa la luminosità finché le scritte non si bruciano, poi tocca «Avvia».",
                        "Metti la Sony dietro di te, sopra la spalla, col fuoco sulle scritte. Il viso non si vede.",
                        "Tieni il telefono fermo: il pollice si avvicina allo schermo e si ferma prima di toccarlo."),
                    Prop(Prop.Kind.MESSAGE, "3:07", "Io", "Non accendere la luce.", color = 0xFF7C8790.toInt(), delay = 3, light = 25, wide = false)),
                Frame("La mano si ferma", 6, "sw", "Interruttore", "65 mm f/2, Super 35",
                    "Strettissima sull'interruttore, di profilo. Fuoco sul tasto, non sulla mano.",
                    "Lampada nell'altra stanza, rimbalzata sul muro: sfiora la placca.",
                    "Il dito entra in quadro già fuori fuoco, diventa nitido, si ferma a un centimetro. Trema.",
                    "Silenzio pieno.",
                    "Il tuo dito arriva vicino all'interruttore e si ferma a un centimetro. La luce resta spenta.",
                    listOf("Metti la Sony di fianco al muro, così vedi il dito di profilo e la placca.",
                        "Metti a fuoco sul tasto e non cambiare più.",
                        "Allunga la mano lentamente da fuori campo, col solo indice teso.",
                        "Fermati a un centimetro per tre secondi, poi ritirala. Non spostare il cavalletto: la 10 si gira da qui.")),
                Frame("I piedi sul pavimento", 6, "feet", "Camera da letto", "Sirui 75 mm anamorfico",
                    "Camera appoggiata a terra, a circa un metro dai piedi.",
                    "Solo la riga di luce sotto la porta, da dietro.",
                    "Un piede scende, poi l'altro. Aspetta due secondi prima del passo.",
                    "Pelle sul pavimento, uno scricchiolio.",
                    "I tuoi piedi nudi che scendono dal letto sul pavimento. Dietro c'è solo la riga di luce sotto la porta.",
                    listOf("Accendi la lampada nel corridoio e chiudi la porta: la luce passa solo da sotto.",
                        "Metti la Sony a terra, su un libro, fra te e il muro di fronte alla porta: i piedi devono stare davanti alla riga di luce.",
                        "Siediti sul bordo del letto con i piedi sollevati, fuori campo.",
                        "Appoggia un piede, poi l'altro. Aspetta due secondi e fai un passo.")),
                Frame("Le dita sulla porta", 8, "door", "Corridoio", "105 mm f/1.4",
                    "Dettaglio sul bordo della porta, da almeno un metro, f/2. Camera ferma.",
                    "Lampada dietro la porta: la lama di luce si allarga mentre apri.",
                    "Quattro dita girano attorno al bordo e tirano, lentissime.",
                    "Il cigolio, allungato al montaggio.",
                    "Il bordo di una porta. Quattro dita lo afferrano e la aprono piano: entra una lama di luce.",
                    listOf("Accendi la lampada dall'altra parte della porta e lasciala appena socchiusa.",
                        "Metti la Sony dalla parte buia, a un metro, col fuoco sul bordo della porta.",
                        "Resta nascosto dietro la porta: si devono vedere solo le dita.",
                        "Infila le dita una alla volta attorno al bordo e tira, contando fino a sei.")),
                Frame("Ascolta", 7, "ear", "Corridoio", "105 mm f/1.4",
                    "Orecchio e guancia da dietro, da almeno un metro, f/1.4. Il corridoio è una macchia.",
                    "Controluce dal fondo: disegna solo il bordo del viso.",
                    "Giri appena la testa, come se avessi sentito qualcosa.",
                    "Un respiro che non è il tuo, bassissimo.",
                    "Il tuo orecchio e la guancia, da dietro. In fondo il corridoio è una macchia di luce. Stai ascoltando.",
                    listOf("Mettiti in piedi nel corridoio. In fondo c'è la lampada rivolta al muro.",
                        "Metti la Sony un metro dietro di te, un po' di lato, all'altezza dell'orecchio.",
                        "Metti a fuoco sull'orecchio. Il viso resta quasi tutto nero.",
                        "Trattieni il respiro, conta fino a tre e gira la testa di pochissimo verso la camera.")),
                Frame("La foto", 6, "photo", "Corridoio", "65 mm f/2, Super 35",
                    "Lo schermo riempie il quadro, come nel 3.",
                    "Lo schermo. La foto è scura, quindi il buio aumenta.",
                    "Appare la foto di spalle. Il telefono scende di un centimetro.",
                    "Parte il suono basso che cresce.",
                    "Il telefono nella tua mano, con una foto: sei tu, di spalle, in quel corridoio. Qualcuno ti ha appena fotografato da dietro.",
                    listOf("Prima scatta la foto: telefono in fondo al corridoio all'altezza del petto, autoscatto a 10 secondi. Tu a 2–3 metri, di spalle, con gli stessi vestiti e solo la lampada in fondo accesa.",
                        "Apri il telefono di scena qui sotto e scegli quella foto.",
                        "Metti la Sony dietro di te, sopra la spalla, col fuoco sullo schermo. Si vedono il telefono in orizzontale e le tue dita, mai il viso.",
                        "Tocca «Avvia»: dopo dieci secondi di nero la foto appare da sola. Resta fermo tre secondi, poi abbassa la mano di un centimetro."),
                    Prop(Prop.Kind.PHOTO, "3:09", delay = 10, light = 35, buzz = true)),
                Frame("Qualcosa dietro", 8, "both", "Corridoio", "105 mm f/1.4, Super 35",
                    "Occhio a sinistra, buio a destra. Da un metro, f/1.4: a fuoco c'è solo l'occhio.",
                    "Telefono di lato sul viso, lampada debole dietro la sagoma.",
                    "Muovi solo la pupilla verso il fondo, mai la testa. La sagoma è una giacca col cappuccio su una gruccia, a 2 metri: fuori fuoco sembra una persona.",
                    "Il suono cresce. Il tuo respiro accelera.",
                    "A sinistra il tuo occhio, nitido. A destra, lontana e sfocata, una sagoma in piedi dietro di te.",
                    listOf("Appendi una giacca col cappuccio a una gruccia, 2 metri dietro di te, all'altezza di una persona.",
                        "Metti una lampada debole dietro la giacca, verso il muro: si deve vedere solo il contorno.",
                        "Avvia il telefono di scena, che qui fa solo luce, tienilo di lato al viso, fuori campo, e metti a fuoco sull'occhio.",
                        "Guarda nel vuoto per tre secondi, poi sposta solo la pupilla verso la giacca. La testa resta ferma."),
                    Prop(Prop.Kind.LIGHT, color = Prop.ICE, delay = 0, light = 50)),
                Frame("Clic", 3, "press", "Interruttore", "65 mm f/2, Super 35",
                    "Identica alla 4: stesso cavalletto, stesso fuoco.",
                    "Come la 4. Tagli al nero esattamente sul clic.",
                    "Il dito preme, deciso.",
                    "Clic secco, poi due secondi di niente.",
                    "Lo stesso interruttore della 4. Questa volta il dito preme. Nero.",
                    listOf("Gira subito dopo la 4, senza spostare nulla.",
                        "Riparti col dito fermo a un centimetro, come si era fermato.",
                        "Premi con decisione e lascia il dito sul tasto per due secondi.",
                        "Al montaggio taglia al nero nell'istante del clic: se la lampada vera si accende, non si vede.")),
                Frame("Te l'avevo detto", 8, "end", "Pavimento", "Sirui 75 mm anamorfico",
                    "Il telefono a terra, camera rasoterra. Ferma fino alla fine.",
                    "Solo lo schermo.",
                    "Nessuno in quadro. Dopo sei secondi lo schermo si spegne da solo.",
                    "La vibrazione sul pavimento, poi silenzio.",
                    "Il telefono a terra, da solo, acceso: «Te l'avevo detto.» Poi si spegne. Di te non c'è traccia.",
                    listOf("Apri il telefono di scena qui sotto: la scritta è pronta e dopo sei secondi lo schermo si spegne da solo.",
                        "Avvia la registrazione, poi tocca «Avvia»: hai venti secondi di nero.",
                        "Appoggia il telefono a terra, leggermente inclinato su un oggetto nascosto, con la Sony rasoterra davanti.",
                        "Esci dall'inquadratura e aspetta che si accenda e si spenga. Al montaggio tieni i sei secondi accesi e un po' di nero."),
                    Prop(Prop.Kind.MESSAGE, text = "Te l'avevo detto.", color = 0xFF7C8790.toInt(), delay = 20, off = 6, buzz = true))),
            listOf(
                "Non girare senza luce: verrebbe solo rumore. Tieni una luce piccola per inquadratura e lascia nero tutto il resto.",
                "La luce arriva sempre di lato o da dietro, mai da dove sta la camera. Metà faccia deve restare nera.",
                "Bastano il telefono e una lampada da tavolo puntata contro un muro in un'altra stanza, con la porta socchiusa.",
                "Chiudi le tapparelle e copri led e display. Dietro di te lascia 2 metri o più di buio: una parete vicina prende luce e rovina la notte."),
            listOf(
                "65 mm f/2" to "La lente dei dettagli: occhio, messaggi, interruttore.",
                "105 mm f/1.4" to "Raccoglie più luce di tutte e scioglie il fondo: la giacca sembra una persona. Vuole circa un metro di distanza.",
                "75 mm anamorfico 1,6×" to "Per il telefono e la riga sotto la porta: una luce forte nell'obiettivo può dare la striscia orizzontale. È meno luminoso: ISO 3200.",
                "35 mm anamorfico 1,6×" to "Troppo largo per inquadrature così strette. Al massimo un totale del corridoio, se al montaggio manca respiro."),
            listOf(
                "4K, 25p, 1/50" to "Il movimento da cinema, e le lampade di casa non sfarfallano.",
                "Tutto in S-Log3" to "Profilo PP8 (S-Gamut3.Cine e S-Log3) in tutte le riprese, in 4:2:2 a 10 bit: con 8 bit il buio fa le strisce.",
                "ISO 3200, o 800" to "Sono le due sensibilità base dell'S-Log3: usa solo queste. 800 per la 3 e la 8, dove lo schermo riempie il quadro; 3200 per tutte le altre. Se non basta, avvicina la luce.",
                "Esponi più chiaro" to "In Log non girare già buio: tieni la parte illuminata circa uno stop e mezzo più chiara di come la vuoi, e scurisci al montaggio. Così le ombre restano pulite.",
                "Zebra a 94+" to "È il limite dell'S-Log3: se compare sullo schermo del telefono, abbassagli la luminosità, se no le scritte si bruciano.",
                "Assistenza gamma accesa" to "L'immagine in Log è grigia e slavata: con l'assistenza la vedi giusta sullo schermo, ma il file resta in Log.",
                "Bianco fisso a 4000 K" to "Il telefono diventa freddo, la lampada calda. In automatico il colore cambierebbe durante la ripresa.",
                "Super 35 per stringere" to "Con APS-C/Super 35 acceso il 65 inquadra come un 98 e il 105 come un 158, dalla stessa distanza.",
                "Tutto in 2,39:1" to "Gli anamorfici, allargati di 1,6, si tagliano un po' ai lati; le altre lenti sopra e sotto.",
                "Fuoco manuale" to "Metti un oggetto dove starai tu, metti a fuoco con l'ingranditore, poi prendi il suo posto."),
            "Prima di tutto scatta la foto di te di spalle nel corridoio (come si fa è nella 8). Gli altri schermi sono già pronti nel telefono di scena.",
            listOf("Camera da letto", "Interruttore", "Corridoio", "Pavimento"),
            listOf(
                "Cavalletto sempre, schermo della Sony girato verso di te.",
                "Avvia la registrazione, conta fino a cinque, recita, resta fermo altri cinque secondi: l'attesa serve al montaggio.",
                "Tre riprese per inquadratura, ogni volta più lente. Di solito la più lenta è quella buona.",
                "Leggi sulle lenti la distanza minima di fuoco: se il fotogramma non entra, allontanati e stringi con Super 35.",
                "Prova prima lo schermo del telefono: se nel video compaiono bande, alza la luminosità e allontanalo."),
            listOf(
                "Registra a parte, da vicinissimo: il respiro, i piedi, la porta, il clic, la vibrazione sul legno, e un minuto di silenzio della stanza da tenere sotto tutto.",
                "Niente musica fino alla foto. Lì un suono basso che cresce, e al clic si taglia tutto: due secondi di nero e silenzio prima dell'ultima inquadratura.",
                "Il colore: porta tutte le clip da S-Log3 a Rec.709 con la stessa LUT, poi abbassa l'esposizione finché il fondo è nero e resta chiaro solo quello che conta. Per ultimo un filo di riduzione del rumore, uguale per tutte."))

        val ALL = listOf(NO_LIGHT)
    }
}
