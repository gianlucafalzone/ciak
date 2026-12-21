package app.ciak

import java.net.URLEncoder

/**
 * Un film dove si vede un movimento: [title] il titolo italiano, [year] l'anno (null per più film), [search] come trovare la scena su YouTube
 * e le immagini (titolo originale e parole della scena, in inglese), [scene] quale scena e quando, [look] cosa guardare
 * nella ripresa. Niente minuti: cambiano fra un'edizione e l'altra, la scena si trova cercandola.
 */
class Film(val title: String, val year: Int?, val search: String, val scene: String, val look: String) {
    private fun encoded(extra: String = "") = URLEncoder.encode(search + extra, "UTF-8")

    /** La scena su YouTube. */
    fun video() = "https://www.youtube.com/results?search_query=${encoded()}"

    /** I fotogrammi su Google Immagini: nell'app non ci sono, sono del film. */
    fun frames() = "https://www.google.com/search?tbm=isch&q=${encoded(" still")}"
}

/** Per ogni movimento (id di [Moves]) i film dove vederlo, dal più chiaro. */
object Films {
    private fun f(title: String, year: Int?, search: String, scene: String, look: String) = Film(title, year, search, scene, look)

    val byMove: Map<String, List<Film>> = mapOf(
        "pan" to listOf(
            f("Psyco", 1960, "Psycho 1960 opening shot Phoenix window",
                "L'inizio, subito dopo i titoli.",
                "La camera scorre sui tetti di Phoenix, sceglie una finestra e ci entra: dal tutto al dettaglio, senza stacchi."),
            f("Revenant – Redivivo", 2015, "The Revenant opening attack scene long take",
                "L'attacco al campo dei cacciatori, all'inizio.",
                "La camera non stacca mai: gira da un uomo all'altro come uno sguardo che cerca dove guardare."),
        ),
        "tilt" to listOf(
            f("Guerre stellari", 1977, "Star Wars 1977 opening shot star destroyer",
                "L'inizio, dopo la scritta che scorre.",
                "La camera scende dalle stelle al pianeta, poi passa sopra di lei un'astronave enorme: il tilt prepara la sorpresa."),
            f("2001: Odissea nello spazio", 1968, "2001 A Space Odyssey opening sunrise Also sprach Zarathustra",
                "L'inizio, sulla musica di Strauss.",
                "Dalla Luna la camera sale piano e scopre la Terra e il Sole allineati: il movimento va a tempo con la musica."),
        ),
        "whip" to listOf(
            f("Whiplash", 2014, "Whiplash final scene Caravan whip pan",
                "Il finale, il concerto con «Caravan».",
                "La camera frusta fra la batteria e il direttore: i movimenti vanno a ritmo con la musica, è un duello."),
            f("La La Land", 2016, "La La Land whip pan jazz club",
                "Le scene al jazz club, con Sebastian e la band.",
                "Panoramiche a frusta da un musicista all'altro, a tempo: lo stacco è nascosto nel mosso."),
        ),
        "dutch" to listOf(
            f("Il terzo uomo", 1949, "The Third Man dutch angle Vienna",
                "Quasi tutto il film, soprattutto le strade di Vienna di notte.",
                "Le inquadrature storte fanno sentire che qualcosa non torna, anche quando sullo schermo non succede niente."),
            f("Batman Forever", 1995, "Batman Forever Two-Face dutch angle",
                "Le scene di Due Facce.",
                "Il cattivo è sempre inquadrato storto: l'inclinazione racconta il personaggio."),
            f("Thor", 2011, "Thor 2011 dutch angles",
                "Quasi ogni scena, ad Asgard e sulla Terra.",
                "La camera è inclinata di continuo: nota come, usata sempre, diventa lo stile del film e non sorprende più."),
        ),
        "vortex" to listOf(
            f("Inception", 2010, "Inception hallway fight rotating corridor",
                "La lotta nel corridoio dell'albergo, a metà film.",
                "Il corridoio gira su se stesso e la camera con lui: la gravità sembra impazzita."),
        ),
        "push-in" to listOf(
            f("Il padrino", 1972, "The Godfather restaurant scene Michael Sollozzo",
                "Michael al ristorante con Sollozzo e il capitano McCluskey.",
                "Mentre Michael decide, la camera si avvicina piano al suo viso: non parla nessuno, è la carrellata a dire cosa pensa."),
            f("Il silenzio degli innocenti", 1991, "Silence of the Lambs Clarice Lecter first meeting",
                "Il primo incontro fra Clarice e Lecter, davanti al vetro.",
                "A ogni battuta l'inquadratura si stringe sui due visi, fino ai primi piani che guardano quasi in macchina."),
        ),
        "pull-out" to listOf(
            f("Arancia meccanica", 1971, "A Clockwork Orange opening shot Korova Milk Bar",
                "L'inizio.",
                "Si parte dagli occhi di Alex e ci si allontana piano fino a vedere tutto il Korova Milk Bar: prima la persona, poi il suo mondo."),
            f("Via col vento", 1939, "Gone with the Wind crane shot Atlanta wounded soldiers",
                "Rossella alla stazione di Atlanta, fra i feriti.",
                "La camera sale e si allontana finché i feriti diventano migliaia: la carrellata indietro dà la misura del disastro."),
        ),
        "track" to listOf(
            f("Birdman", 2014, "Birdman backstage long take",
                "Quasi tutto il film, nei corridoi dietro le quinte del teatro.",
                "La camera sta a un passo dagli attori fra muri stretti: sembra un solo piano sequenza."),
            f("1917", 2019, "1917 trench long take",
                "La partenza nelle trincee, all'inizio.",
                "La camera cammina accanto ai due soldati, a volte davanti, a volte dietro, senza mai staccare."),
        ),
        "spin" to listOf(
            f("Gravity", 2013, "Gravity opening long take",
                "L'inizio, il lungo piano nello spazio.",
                "La camera gira attorno agli astronauti e su se stessa: nello spazio non c'è più un sopra e un sotto."),
        ),
        "reveal" to listOf(
            f("Jurassic Park", 1993, "Jurassic Park brachiosaurus reveal",
                "L'arrivo sull'isola, il primo dinosauro.",
                "Prima si vedono i visi stupiti, poi il dinosauro: lo svelamento si costruisce sulla reazione di chi guarda."),
            f("Il Signore degli Anelli – La Compagnia dell'Anello", 2001, "Fellowship of the Ring Argonath",
                "La discesa del fiume, fra le statue degli Argonath, verso la fine.",
                "Le statue enormi compaiono mentre si avanza: la grandezza del posto si capisce di colpo."),
        ),
        "tracking" to listOf(
            f("Orizzonti di gloria", 1957, "Paths of Glory trench tracking shot",
                "Il generale, e poi il colonnello Dax, passano lungo la trincea.",
                "Un movimento lungo e continuo fra i soldati ai lati: la trincea sembra non finire."),
            f("Moonrise Kingdom", 2012, "Moonrise Kingdom opening house tracking shot",
                "L'inizio, dentro la casa di Suzy.",
                "La camera scorre di lato da una stanza all'altra come in una casa delle bambole: simmetria e precisione."),
            f("Week End", 1967, "Godard Weekend traffic jam tracking shot",
                "L'ingorgo sulla strada di campagna.",
                "Una carrellata laterale lunghissima lungo le auto ferme: guarda quanto racconta un solo movimento."),
        ),
        "follow" to listOf(
            f("Quei bravi ragazzi", 1990, "Goodfellas Copacabana steadicam shot",
                "Henry porta Karen al Copacabana, entrando dalla cucina.",
                "La camera li segue senza stacchi fra corridoi e cucine fino al tavolo: si sente quanto Henry conta."),
            f("Shining", 1980, "The Shining Danny tricycle steadicam",
                "Danny in triciclo nei corridoi dell'albergo.",
                "La camera bassa lo segue da vicino: senti le ruote passare dalla moquette al pavimento."),
            f("Elephant", 2003, "Elephant Gus Van Sant hallway walking",
                "I ragazzi che camminano nei corridoi della scuola.",
                "Lunghe camminate seguite alle spalle: il tempo normale di un giorno qualunque diventa angoscia."),
            f("Il figlio di Saul", 2015, "Son of Saul camera",
                "Tutto il film.",
                "La camera resta attaccata a Saul e lo sfondo è sfocato: vedi solo quello che vede lui."),
        ),
        "lead" to listOf(
            f("Full Metal Jacket", 1987, "Full Metal Jacket Hartman opening speech",
                "L'inizio, il sergente Hartman davanti alle reclute.",
                "La camera indietreggia davanti a lui mentre cammina e urla: non lo lascia mai, ti sta addosso come a loro."),
        ),
        "orbit" to listOf(
            f("Le iene", 1992, "Reservoir Dogs opening diner scene",
                "La colazione all'inizio.",
                "La camera gira lenta attorno al tavolo, dietro le spalle: entri nel gruppo prima di conoscerli."),
            f("The Avengers", 2012, "The Avengers 360 shot New York",
                "La battaglia di New York, quando gli eroi si ritrovano insieme.",
                "La camera gira attorno ai sei in cerchio: per la prima volta sono una squadra."),
            f("La donna che visse due volte", 1958, "Vertigo 1958 kiss 360 shot hotel room",
                "Il bacio nella stanza d'albergo, verso la fine.",
                "La camera gira attorno a Scottie e Judy e lo sfondo cambia: il passato torna."),
        ),
        "arc" to listOf(
            f("Matrix", 1999, "The Matrix bullet time rooftop",
                "Neo schiva i proiettili sul tetto.",
                "Il tempo quasi si ferma e la camera gira a metà attorno a lui."),
        ),
        "crane" to listOf(
            f("L'infernale Quinlan", 1958, "Touch of Evil opening shot",
                "L'inizio: la bomba nel bagagliaio.",
                "Un piano sequenza con la gru, alto e basso per le strade, finché l'auto esplode."),
            f("C'era una volta il West", 1968, "Once Upon a Time in the West Jill train station crane",
                "Jill arriva alla stazione di Flagstaff.",
                "La camera la segue, poi sale sopra il tetto e scopre la città: la musica sale insieme."),
            f("Mezzogiorno di fuoco", 1952, "High Noon crane shot Kane alone street",
                "Lo sceriffo da solo nella strada vuota, prima del duello.",
                "La gru sale e si allontana: lui diventa piccolo e solo."),
        ),
        "crane-down" to listOf(
            f("Notorious – L'amante perduta", 1946, "Notorious 1946 crane shot key",
                "Il ricevimento in casa di Sebastian.",
                "La gru parte dall'alto sopra tutta la sala e scende fino alla chiave nella mano di Alicia: dal tutto al dettaglio che conta."),
        ),
        "double-dolly" to listOf(
            f("Malcolm X", 1992, "Malcolm X double dolly shot",
                "Verso la fine, Malcolm va verso la sala dove parlerà.",
                "Lui sembra scivolare senza camminare: è sul carrello insieme alla camera."),
            f("I film di Spike Lee", null, "Spike Lee double dolly shot supercut",
                "In molti suoi film, dagli anni '80 in poi.",
                "Ci sono montaggi che li mettono tutti insieme: guarda come ogni volta il personaggio è fuori dal mondo."),
        ),
        "walk-talk" to listOf(
            f("West Wing", 1999, "The West Wing walk and talk",
                "Quasi ogni episodio, nei corridoi della Casa Bianca.",
                "I personaggi parlano camminando e la camera li precede: tante informazioni, ma con energia."),
            f("Prima dell'alba", 1995, "Before Sunrise walking scene Vienna",
                "Le passeggiate per Vienna.",
                "Lunghi piani che li precedono mentre parlano: sembra di camminare con loro."),
        ),
        "pass-through" to listOf(
            f("Panic Room", 2002, "Panic Room break in long take",
                "La prima notte, quando entrano i ladri.",
                "La camera passa da un piano all'altro della casa, anche attraverso il manico della caffettiera."),
            f("Contact", 1997, "Contact mirror shot young Ellie",
                "La bambina corre a prendere le medicine per il padre.",
                "Alla fine si scopre che l'ultima parte era il riflesso nello specchio dell'armadietto."),
        ),
        "car-mount" to listOf(
            f("I figli degli uomini", 2006, "Children of Men car ambush scene",
                "L'agguato nel bosco, a bordo dell'auto.",
                "La camera si muove dentro l'auto fra i passeggeri durante l'attacco, senza stacchi."),
            f("Il braccio violento della legge", 1971, "The French Connection car chase",
                "L'inseguimento sotto la ferrovia sopraelevata.",
                "La camera è sull'auto, bassa sul cofano: la velocità e i quasi incidenti si sentono."),
        ),
        "chase-car" to listOf(
            f("Bullitt", 1968, "Bullitt car chase San Francisco",
                "L'inseguimento per le strade di San Francisco.",
                "Camere sulle auto e su un'altra che corre con loro: si sentono i salti sui dossi."),
            f("Mad Max: Fury Road", 2015, "Mad Max Fury Road chase scene",
                "Gli inseguimenti nel deserto, quasi tutto il film.",
                "La camera corre accanto ai mezzi, alla loro velocità, e resta leggibile anche nel caos."),
        ),
        "low" to listOf(
            f("Quarto potere", 1941, "Citizen Kane low angle Kane Leland election",
                "Kane e Leland dopo la sconfitta alle elezioni.",
                "La camera è così bassa che si vede il soffitto: Kane sembra enorme anche quando ha perso."),
            f("Le iene", 1992, "Reservoir Dogs trunk shot",
                "Mr. Blonde apre il bagagliaio dell'auto.",
                "Si guarda in su dal bagagliaio: l'inquadratura dal basso che Tarantino usa spesso."),
        ),
        "high" to listOf(
            f("Taxi Driver", 1976, "Taxi Driver ending overhead shot",
                "Il finale, dopo la sparatoria.",
                "La camera passa dall'alto, lenta, sopra la stanza e le scale: si guarda la scena da fuori, freddi."),
        ),
        "drone" to listOf(
            f("Shining", 1980, "The Shining opening helicopter shot",
                "L'inizio, l'auto sulla strada di montagna.",
                "La camera vola alta e segue l'auto piccola fra lago e montagne: un mondo enorme e isolato."),
            f("Il Signore degli Anelli – La Compagnia dell'Anello", 2001, "Fellowship of the Ring mountains helicopter shot",
                "La Compagnia in cammino sulle creste.",
                "Ripresi dall'alto e da lontano, piccoli nel paesaggio: il viaggio è lungo."),
        ),
        "fpv" to listOf(
            f("Ambulance", 2022, "Ambulance 2022 FPV drone shots",
                "Gli inseguimenti per Los Angeles.",
                "Il drone scende dai grattacieli fino in strada e passa vicinissimo alle auto, in un solo volo."),
        ),
        "earth-zoom" to listOf(
            f("Contact", 1997, "Contact 1997 opening shot",
                "L'inizio.",
                "Dalla Terra la camera si allontana fino a tutto l'universo: è l'earth zoom al contrario."),
            f("Men in Black", 1997, "Men in Black ending galaxy marble",
                "Il finale.",
                "Dalla strada ci si allontana fino alla galassia, che si scopre essere una biglia."),
        ),
        "static" to listOf(
            f("Viaggio a Tokyo", 1953, "Tokyo Story Ozu shots",
                "Tutto il film.",
                "Camera bassa e ferma, all'altezza di chi è seduto sul tatami: sono le persone a muoversi."),
            f("Grand Budapest Hotel", 2014, "The Grand Budapest Hotel symmetry shots",
                "Quasi tutto il film.",
                "Inquadrature ferme e simmetriche, i personaggi al centro: tutto è composto come un quadro."),
        ),
        "shoulder" to listOf(
            f("Salvate il soldato Ryan", 1998, "Saving Private Ryan Omaha beach",
                "Lo sbarco a Omaha Beach, all'inizio.",
                "Camera a spalla che trema, schizzi sull'obiettivo: sembra un cinegiornale girato sotto il fuoco."),
            f("The Bourne Supremacy", 2004, "The Bourne Supremacy Moscow car chase",
                "L'inseguimento a Mosca, nel finale.",
                "Camera a mano nervosa e stacchi veloci: la tensione viene anche da come si muove l'immagine."),
        ),
        "floating" to listOf(
            f("Enter the Void", 2009, "Enter the Void camera flying over Tokyo",
                "Dopo che Oscar muore.",
                "La camera vola sopra Tokyo e passa attraverso muri e soffitti, come uno spirito."),
        ),
        "snorricam" to listOf(
            f("Requiem for a Dream", 2000, "Requiem for a Dream snorricam",
                "I momenti peggiori dei personaggi.",
                "La camera è legata all'attore: lui resta fermo al centro e il mondo intorno ondeggia."),
            f("Mean Streets", 1973, "Mean Streets Harvey Keitel drunk scene",
                "Charlie ubriaco alla festa.",
                "Harvey Keitel cammina, barcolla e cade, e la camera è attaccata a lui."),
        ),
        "robot-arm" to listOf(
            f("Gravity", 2013, "Gravity opening scene",
                "Quasi tutto il film.",
                "Gli attori stavano fermi e le camere sui bracci robotici giravano attorno: movimenti precisi impossibili a mano."),
        ),
        "zoom" to listOf(
            f("Barry Lyndon", 1975, "Barry Lyndon slow zoom out",
                "Molte scene, spesso all'inizio di una sequenza.",
                "Si parte da un dettaglio e lo zoom si allarga lento fino al paesaggio, come un quadro."),
            f("Il padrino", 1972, "The Godfather opening scene I believe in America",
                "L'inizio, Bonasera parla nello studio.",
                "Il suo primo piano si allarga lentissimo finché entra di spalle don Vito: chi ascolta è chi comanda."),
        ),
        "crash-zoom" to listOf(
            f("Kill Bill vol. 1", 2003, "Kill Bill crash zoom",
                "I duelli, soprattutto alla Casa delle foglie blu.",
                "Zoom a schiaffo sui visi, come nei film di arti marziali degli anni '70."),
            f("Hot Fuzz", 2007, "Hot Fuzz crash zoom montage",
                "I montaggi veloci del lavoro di poliziotto.",
                "Crash zoom sui dettagli, a ritmo: anche una cosa banale diventa un'azione."),
        ),
        "dolly-zoom" to listOf(
            f("La donna che visse due volte", 1958, "Vertigo dolly zoom stairs",
                "Scottie sale nel campanile e guarda giù.",
                "La tromba delle scale si allunga sotto di lui: la vertigine."),
            f("Lo squalo", 1975, "Jaws dolly zoom beach Brody",
                "Brody sulla spiaggia vede l'attacco.",
                "Il viso resta grande uguale e la spiaggia dietro si stringe: lo shock."),
            f("Quei bravi ragazzi", 1990, "Goodfellas diner scene dolly zoom",
                "Henry e Jimmy al tavolo del locale, verso la fine.",
                "La strada dietro la finestra si avvicina piano: la paranoia di Henry."),
        ),
        "eye" to listOf(
            f("Blade Runner", 1982, "Blade Runner opening eye close up",
                "L'inizio, sopra la città.",
                "Un occhio in primissimo piano riflette le fiamme della città: lo sguardo apre il film."),
            f("Psyco", 1960, "Psycho shower scene eye zoom out",
                "Subito dopo la scena della doccia.",
                "Dall'occhio fermo di Marion la camera si allontana girando: il contrario dello zoom nell'occhio."),
        ),
    )

    fun of(id: String): List<Film> = byMove[id].orEmpty()
}
