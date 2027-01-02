package app.ciak

private fun free(file: String, title: String, by: String, licence: String) = Photographer.Picture(file, title, "Foto: $by · $licence, da Wikimedia Commons, ritagliata")

/** Le foto di Ansel Adams di pubblico dominio (governo degli Stati Uniti). */
private val ADAMS = listOf(
    Photographer.Picture("adams_tetons.jpg", "The Tetons and the Snake River, 1942", "Ansel Adams · pubblico dominio (archivi nazionali degli Stati Uniti)"),
    Photographer.Picture("adams_williamson.jpg", "Il monte Williamson e i campi di Manzanar, 1943", "Ansel Adams · pubblico dominio (Biblioteca del Congresso)"),
    Photographer.Picture("adams_taos.jpg", "La chiesa di Taos Pueblo, 1941-42", "Ansel Adams · pubblico dominio (archivi nazionali degli Stati Uniti)"))

/** Un esempio per maestro, già inquadrato con la sua regola. */
private val SAMPLES = mapOf(
    Master.BRESSON to free("bresson.jpg", "Rue Cler, Parigi", "David McSpadden", "CC BY 2.0"),
    Master.ADAMS to Photographer.Picture("adams.jpg", "Sera al lago McDonald, 1941-42", "Ansel Adams · pubblico dominio (archivi nazionali degli Stati Uniti), ritagliata"),
    Master.FONTANA to free("fontana.jpg", "Campo di colza", "Ramsch", "CC BY-SA 4.0"),
    Master.GHIRRI to free("ghirri.jpg", "La Route 66 ad Amboy, California", "Dietmar Rabich", "CC BY-SA 4.0"),
    Master.KENNA to free("kenna.jpg", "Un albero sopra la neve", "Steve Redman", "pubblico dominio"),
    Master.FANHO to free("fanho.jpg", "Una strada di Montmartre", "Shadowgate", "CC BY 2.0"),
    Master.MCCURRY to Photographer.Picture("mccurry.jpg", "Un ritratto", "Immagine fatta con l'intelligenza artificiale"),
    Master.LEITER to free("leiter.jpg", "Un ombrello rosso", "Darko B", "CC0"),
    Master.BASILICO to free("basilico.jpg", "Un corridoio della stazione di Hung Hom, Hong Kong", "WiNG", "CC BY 3.0"),
    Master.KERTESZ to free("kertesz.jpg", "La moschea di Ibn Tulun, al Cairo, vista da un arco", "Musta14494", "CC BY-SA 4.0"),
    Master.CAPA to Photographer.Picture("capa.jpg", "Un volto da vicino", "Immagine fatta con l'intelligenza artificiale"),
    Master.GURSKY to free("gursky.jpg", "Un palazzo", "Rene Bieder", "CC0"))

/**
 * Chi sono i maestri di «Foto coi maestri»: vita, modo di inquadrare, cosa copiare e le foto più famose. Le loro foto sono protette dal
 * diritto d'autore e nell'app non ci sono: di ognuna c'è il titolo, cosa guardare e la ricerca su internet. Fanno eccezione quelle che
 * Ansel Adams fece per il governo degli Stati Uniti, che sono di tutti ([own]). Niente Android: si prova nei test.
 */
class Photographer(val master: Master, val life: String, val who: String, val copy: List<String>, val works: List<Work>, val site: Pair<String, String>,
                   val own: List<Picture> = emptyList()) {
    /** Una foto famosa: [look] cosa guardare. */
    class Work(val title: String, val where: String, val look: String)
    /** Un'immagine dentro l'app, in assets/maestri; [credit] da dove viene. */
    class Picture(val file: String, val title: String, val credit: String)

    /** L'immagine d'esempio con la sua regola sopra: non è sua. */
    val sample get() = SAMPLES.getValue(master)

    /** Dove si vede [w]: la ricerca di immagini. */
    fun search(w: Work) = "https://www.google.com/search?udm=2&q=" + java.net.URLEncoder.encode("${master.label} ${w.title} ${w.where}", "UTF-8")

    companion object {
        fun of(m: Master) = ALL.firstOrNull { it.master == m }

        val ALL = listOf(
            Photographer(Master.BRESSON, "Francia, 1908 – 2004",
                "Ha fondato l'agenzia Magnum con Robert Capa e altri. Per lui la foto è un disegno: le linee devono essere già a posto quando arriva il momento giusto, «l'istante decisivo».",
                listOf("Scegli prima lo sfondo, con linee forti, e aspetta che ci passi qualcuno.", "Componi tutto nel mirino: lui non voleva che le foto venissero ritagliate.", "Scatta quando gesto e linee vanno d'accordo."),
                listOf(Work("Derrière la gare Saint-Lazare", "Parigi, 1932", "L'uomo che salta, un attimo prima di toccare l'acqua, e il suo riflesso."),
                    Work("Hyères", "Francia, 1932", "La scala a spirale porta l'occhio fino al ciclista che passa."),
                    Work("Rue Mouffetard", "Parigi, 1954", "Il bambino fiero con due bottiglie: il gesto vale tutta la foto."),
                    Work("Siphnos", "Grecia, 1961", "Muri, scale e ombre fanno un disegno; la bambina che corre gli dà vita.")),
                "Magnum Photos" to "https://www.magnumphotos.com/artist/henri-cartier-bresson/"),
            Photographer(Master.ADAMS, "Stati Uniti, 1902 – 1984",
                "Il fotografo dei grandi parchi americani, in bianco e nero. Tutto è nitido, dal sasso vicino alla montagna lontana, e ogni tono va dal nero pieno al bianco.",
                listOf("Decidi se è più bello il cielo o la terra, e dagli due terzi della foto.", "Metti qualcosa anche vicino a te: dà profondità.", "Torna quando la luce è bassa o il tempo sta cambiando."),
                listOf(Work("Moonrise, Hernandez", "New Mexico, 1941", "Il cielo nero prende quasi tutto; le croci piccole in basso prendono l'ultima luce."),
                    Work("The Tetons and the Snake River", "Wyoming, 1942", "Il fiume fa una S che porta l'occhio fino ai monti. La vedi anche qui sopra."),
                    Work("Monolith, the Face of Half Dome", "Yosemite, 1927", "La parete riempie la foto: il cielo scurito la fa sembrare enorme."),
                    Work("Clearing Winter Storm", "Yosemite, circa 1938", "Le nuvole che si aprono separano i piani uno dall'altro.")),
                "Ansel Adams Gallery" to "https://www.anseladams.com",
                own = ADAMS),
            Photographer(Master.FONTANA, "Italia, 1933 – 2026",
                "Modenese, ha fatto del paesaggio italiano una cosa quasi astratta: poche fasce di colore pieno, senza niente di superfluo. Usava il colore quando i fotografi d'arte usavano il bianco e nero.",
                listOf("Togli finché restano due, tre colori.", "Usa la lente lunga: schiaccia le colline una sull'altra.", "Cerca il sole di lato e il cielo pulito."),
                listOf(Work("Baia delle Zagare", "Puglia, 1970", "Solo strisce: spiaggia, mare e cielo."),
                    Work("Puglia", "1978", "I campi diventano fasce di colore, una sopra l'altra."),
                    Work("Basilicata", "1978", "Le onde dei campi e una linea sola contro il cielo."),
                    Work("Praga", "1967", "La stessa idea in città: colori e forme prima delle cose.")),
                "Museum of Fine Arts, Houston" to "https://emuseum.mfah.org/objects/16235/landscape-puglia-italy"),
            Photographer(Master.GHIRRI, "Italia, 1943 – 1992",
                "Emiliano, guardava i posti di tutti i giorni come se fosse la prima volta: spiagge vuote, case, insegne. Colori chiari, calma, e quasi sempre di fronte.",
                listOf("Mettiti davanti, al centro, col telefono dritto.", "Lascia aria attorno: non serve avvicinarsi sempre.", "Cerca una porta, un cancello o una finestra che inquadri quello che c'è dietro."),
                listOf(Work("Marina di Ravenna", "1986", "Il mare visto come da una finestra: tutto è in asse."),
                    Work("Alpe di Siusi", "1979", "Due persone di spalle, piccole, davanti alla montagna."),
                    Work("Versailles", "1985", "Il giardino disegnato attorno a una linea di mezzo."),
                    Work("Salzburg", "1977", "Chi guarda il panorama diventa il soggetto.")),
                "MoMA, New York" to "https://www.moma.org/collection/works/165438"),
            Photographer(Master.KENNA, "Inghilterra, 1953",
                "Paesaggi in bianco e nero quasi vuoti: un albero, un palo, una porta nell'acqua. Lavora all'alba o di notte, spesso con pose di molti minuti che lisciano acqua e cielo.",
                listOf("Un solo soggetto, piccolo.", "Cerca neve, nebbia o acqua ferma: cancellano il resto.", "Se hai il treppiede, prova una posa lunga."),
                listOf(Work("Torii, Study 1, Takashima", "Giappone, 2002", "La porta nell'acqua e nient'altro."),
                    Work("Kussharo Lake Tree, Study 1", "Hokkaido, 2002", "Un albero piegato sul lago: il bianco attorno è metà della foto."),
                    Work("Philosopher's Tree, Study 1", "Hokkaido, 2004", "Un albero inclinato su una collina di neve.")),
                "Il suo sito" to "https://michaelkenna.com"),
            Photographer(Master.FANHO, "Cina, 1931 – 2016",
                "Ha fotografato le strade di Hong Kong negli anni Cinquanta e Sessanta come scene di teatro: lame di luce, ombre nette e una persona piccola al posto giusto.",
                listOf("Vai in strada col sole basso.", "Trova prima la luce, poi aspetta la persona.", "Esponi per la parte chiara: le ombre devono restare nere."),
                listOf(Work("Approaching Shadow", "Hong Kong, 1954", "Il triangolo d'ombra sta per arrivare alla ragazza. Lo aggiunse lui in camera oscura."),
                    Work("Hong Kong Venice", "1962", "Una barca fra due rive scure, come una quinta."),
                    Work("As Evening Hurries By", "Hong Kong, circa 1955", "Una figura controluce nella strada piena di luce.")),
                "M+, Hong Kong" to "https://mplus.org.hk/en/magazine/10-facts-about-the-photographer-who-documented-1950s-and-60s-hong-kong"),
            Photographer(Master.MCCURRY, "Stati Uniti, 1950",
                "Ritratti e viaggi, soprattutto in Asia, con colori pieni. Nei suoi ritratti la persona guarda dritto in camera e un occhio sta vicino alla linea di mezzo.",
                listOf("Metti a fuoco l'occhio più vicino.", "Cerca luce morbida: l'ombra, una porta, un giorno coperto.", "Scegli uno sfondo semplice, di un colore che va d'accordo coi vestiti."),
                listOf(Work("Afghan Girl", "Pakistan, 1984", "Gli occhi verdi contro il rosso e il verde dello sfondo."),
                    Work("Dust Storm", "Rajasthan, 1983", "Le donne strette in cerchio: una forma sola nella polvere."),
                    Work("Boy in Mid-Flight", "Jodhpur, 2007", "Le mani sui muri portano al bambino che scappa."),
                    Work("Taj Mahal and train", "Agra, 1983", "Il treno nero davanti, il Taj Mahal chiaro dietro.")),
                "Il suo sito" to "https://www.stevemccurry.com"),
            Photographer(Master.LEITER, "Stati Uniti, 1923 – 2013",
                "Pittore e fotografo, girava le strade vicino a casa, a New York. Fotografava attraverso vetri bagnati, sotto le tende, con grandi parti scure e un solo colore acceso.",
                listOf("Esci quando piove o nevica.", "Fotografa attraverso un vetro o da dietro qualcosa.", "Cerca un colore solo: un ombrello, un taxi, un semaforo."),
                listOf(Work("Snow", "New York, 1960", "Il vetro appannato confonde tutto; restano le forme."),
                    Work("Through Boards", "New York, 1957", "Due terzi di nero: la strada si vede da una fessura."),
                    Work("Footprints", "New York, circa 1950", "L'ombrello rosso sulla neve, visto dall'alto."),
                    Work("Taxi", "New York, 1957", "Un dettaglio basta a far capire tutta la scena.")),
                "Saul Leiter Foundation" to "https://saulleiterfoundation.org/about"),
            Photographer(Master.BASILICO, "Italia, 1944 – 2013",
                "Milanese, architetto, ha raccontato le città: fabbriche, porti, periferie, strade vuote. Le linee delle case e delle strade guidano lo sguardo, lento e preciso.",
                listOf("Vai la domenica mattina presto: le strade sono vuote.", "Mettiti all'angolo: due vie fanno due linee.", "Tieni dritte le linee in piedi delle case."),
                listOf(Work("Milano. Ritratti di fabbriche", "1978 – 1980", "Ogni fabbrica è trattata come un volto."),
                    Work("Le Tréport", "Francia, 1985", "Dall'alto: case, porto e mare si leggono uno dietro l'altro."),
                    Work("Beirut", "1991", "Le strade distrutte dalla guerra, guardate con calma.")),
                "Centre Pompidou" to "https://www.centrepompidou.fr/en/ressources/oeuvre/cGE7yrK"),
            Photographer(Master.KERTESZ, "Ungheria, 1894 – 1985",
                "Ha vissuto a Parigi e a New York. Trovava foto ovunque, spesso dalla finestra, e usava porte, vetri e ombre per chiudere la scena.",
                listOf("Resta dentro, al buio, e fotografa quello che c'è fuori.", "Guarda anche dall'alto, da una finestra.", "Esponi per la parte chiara: il bordo deve restare scuro."),
                listOf(Work("Clock of the Académie Française", "Parigi, 1929 (o 1932)", "La città vista attraverso il quadrante dell'orologio."),
                    Work("Chez Mondrian", "Parigi, 1926", "La porta divide la foto in due: di là la scala, di qua il vaso."),
                    Work("Meudon", "Francia, 1928", "Il treno sul viadotto proprio mentre passa l'uomo col pacco."),
                    Work("Washington Square", "New York, 1954", "Dalla finestra: gli alberi neri disegnano sulla neve.")),
                "MoMA, New York" to "https://www.moma.org/collection/works/83800"),
            Photographer(Master.CAPA, "Ungheria, 1913 – 1954",
                "Il fotografo di guerra più famoso, fra i fondatori di Magnum. Gli si attribuisce la frase: «Se le tue foto non sono abbastanza buone, non sei abbastanza vicino».",
                listOf("Avvicinati coi piedi, non con lo zoom.", "Meglio un po' mossa ma vera.", "Cerca il gesto e il volto, non il panorama."),
                listOf(Work("D-Day, Omaha Beach", "Normandia, 1944", "Il soldato nell'acqua, mosso: sembra di essere lì."),
                    Work("Picasso and Françoise Gilot", "Golfe-Juan, 1948", "L'ombrellone e il sorriso in primo piano riempiono la foto."),
                    Work("The Falling Soldier", "Spagna, 1936", "L'attimo della caduta. Ancora oggi si discute se sia vera e di chi sia.")),
                "Magnum Photos" to "https://www.magnumphotos.com/photographer/robert-capa/"),
            Photographer(Master.GURSKY, "Germania, 1955",
                "Foto enormi, grandi come pareti: palazzi, supermercati, magazzini. Tutto si ripete e tutto è nitido; spesso unisce o ritocca più immagini al computer.",
                listOf("Mettiti di fronte e in alto, se puoi.", "Riempi la foto fino ai bordi con la cosa che si ripete.", "Una persona piccola fa capire quanto è grande."),
                listOf(Work("Paris, Montparnasse", "1993", "Centinaia di finestre, e dietro ognuna una vita."),
                    Work("99 Cent", "Los Angeles, 1999", "Gli scaffali diventano righe di colore."),
                    Work("Rhein II", "1999", "Solo strisce: prato, strada, fiume. Ha tolto lui il resto."),
                    Work("Amazon", "Phoenix, 2016", "Un magazzino senza fine, tutto a fuoco.")),
                "Tate, Londra" to "https://www.tate.org.uk/art/artists/andreas-gursky-2349"),
        )
    }
}
