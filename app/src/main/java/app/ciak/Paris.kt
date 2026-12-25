package app.ciak

/**
 * Parigi in quattro giorni, a mano libera: i posti più suggestivi, in ogni giornata vicini fra loro e in ordine di
 * luce, con cosa riprendere e come. Si aggiungono al progetto come posti e riprese (senza Android, nei test).
 */
object Paris {
    /**
     * Le lenti che ci si porta: lo zoom per quando si cammina (ha l'autofocus) e i due Sirui anamorfici, a fuoco a
     * mano, per le riprese da cinema da fermi o tenendo sempre la stessa distanza.
     */
    enum class Lens(val label: String, val use: String) {
        WIDE("Sony 16-35 f/4 PZ",
            "Per camminare e per le cose alte: ha l'autofocus e pesa poco. Non è stabilizzato: tieni acceso lo " +
                "SteadyShot della Sony. Con la levetta del power zoom lo zoom è lento e regolare."),
        ANAMORPHIC_35("Sirui 35 mm anamorfico",
            "Il largo da cinema: vedute, strade e chi cammina, restando alla stessa distanza."),
        ANAMORPHIC_75("Sirui 75 mm anamorfico",
            "Il lungo da cinema: visi, dettagli e cose lontane. Da vicino non mette a fuoco: stai almeno a un metro " +
                "e mezzo."),
    }

    /** Quello che vale per tutti e due i Sirui. */
    val ANAMORPHIC_TIPS = listOf(
        "Si mettono a fuoco a mano: accendi l'effetto contorno o l'ingranditore.",
        "La Sony non sa che obiettivo è: in SteadyShot scegli «Manuale» e scrivi 35 o 75 mm; con lo zoom rimetti «Auto».",
        "Guarda sulla lente se è 1,33× o 1,6× e scegli lo stesso in Ciak («Lente») per vedere l'immagine giusta; " +
            "in montaggio allargala dello stesso numero.",
        "Se è 1,33× (per APS-C) metti sulla Sony la ripresa APS-C/Super 35, se no vedi gli angoli neri.",
    )

    /**
     * Un'idea: il posto, la luce giusta, la ripresa da fare ([what]), il movimento (l'id in [Moves]) e il consiglio
     * per farlo tenendo la camera in mano ([tip]), con quale lente ([lens]; per lo zoom anche a che focale, [mm]).
     */
    data class Idea(
        val place: String,
        val lat: Double,
        val lon: Double,
        val light: Light,
        val what: String,
        val move: String,
        val framing: String,
        val tip: String,
        val lens: Lens,
        val mm: Int = 0,
    ) {
        /** Come si scrive nella ripresa: «Sony 16-35 f/4 PZ a 24 mm». */
        val glass: String get() = if (mm > 0) "${lens.label} a $mm mm" else lens.label
    }

    data class Day(val title: String, val ideas: List<Idea>)

    val DAYS = listOf(
        Day("Tour Eiffel e la Senna", listOf(
            Idea("Trocadéro", 48.8616, 2.2893, Light.SUNRISE, "La Tour Eiffel dalla terrazza, con la piazza ancora vuota",
                "push-in", "Totale", "Cammina piano verso la balaustra, ginocchia morbide e gomiti stretti.",
                Lens.WIDE, 24),
            Idea("Ponte di Bir-Hakeim", 48.8556, 2.2876, Light.GOLDEN_MORNING,
                "Fra le colonne di ferro, con la Tour Eiffel in fondo", "follow", "Campo medio",
                "Segui di spalle chi cammina: le colonne che passano danno profondità.", Lens.ANAMORPHIC_35),
            Idea("Rue de l'Université", 48.8592, 2.2975, Light.DAY, "La Tour Eiffel che spunta fra i palazzi",
                "tilt", "Totale", "Piedi fermi e larghi: parti dalla strada e sali piano fino alla punta.",
                Lens.WIDE, 16),
            Idea("Pont Alexandre III", 48.8639, 2.3136, Light.GOLDEN_EVENING,
                "I lampioni e le statue dorate, con la Senna dietro", "arc", "Campo medio",
                "Gira attorno a un lampione a piccoli passi, tenendo lui al centro.", Lens.ANAMORPHIC_35),
            Idea("Champ de Mars", 48.8556, 2.2986, Light.NIGHT, "La Tour Eiffel che scintilla",
                "static", "Totale", "Di sera scintilla per 5 minuti allo scoccare di ogni ora. Appoggia i gomiti a una " +
                    "panchina o a un muretto.", Lens.WIDE, 20),
        )),
        Day("Montmartre e Pigalle", listOf(
            Idea("Sacré-Cœur, il sagrato", 48.8862, 2.3431, Light.SUNRISE, "La città che si sveglia dall'alto",
                "pan", "Totale", "Ruota solo il busto, piedi fermi, da sinistra a destra in una volta.",
                Lens.ANAMORPHIC_35),
            Idea("Rue de l'Abreuvoir, La Maison Rose", 48.8877, 2.3398, Light.GOLDEN_MORNING,
                "La casa rosa e la strada in salita coi sampietrini", "reveal", "Campo medio",
                "Parti dietro un angolo o un muro e spostati di lato finché si scopre la casa.",
                Lens.ANAMORPHIC_35),
            Idea("Place du Tertre", 48.8865, 2.3408, Light.DAY, "I pittori: le mani, i pennelli, le tele",
                "static", "Dettaglio", "Dettagli brevi, da vicino; chiedi prima di riprendere in faccia.",
                Lens.ANAMORPHIC_75),
            Idea("Galeries Lafayette, la terrazza", 48.8735, 2.3321, Light.SUNSET, "I tetti di Parigi e l'Opéra al tramonto",
                "pan", "Totale", "Prima di salire guarda la cupola dall'interno. Controlla gli orari della terrazza.",
                Lens.ANAMORPHIC_35),
            Idea("Moulin Rouge", 48.8841, 2.3323, Light.BLUE_EVENING, "Il mulino acceso e le luci del viale",
                "push-in", "Totale", "Dal marciapiede di fronte; lascia che le auto passino davanti.",
                Lens.WIDE, 35),
        )),
        Day("Dal Louvre all'Arco di Trionfo", listOf(
            Idea("Louvre, la piramide", 48.8610, 2.3358, Light.BLUE_MORNING, "La piramide accesa che si specchia nelle vasche",
                "push-in", "Totale", "Camera bassa, vicino all'acqua, e avanza lentamente.", Lens.WIDE, 16),
            Idea("Palais Royal, le colonne di Buren", 48.8638, 2.3371, Light.GOLDEN_MORNING,
                "Le colonne a righe e qualcuno che ci cammina in mezzo", "tracking", "Campo medio",
                "Cammina di lato a passi incrociati, alla stessa velocità di chi riprendi.", Lens.ANAMORPHIC_35),
            Idea("Galerie Vivienne", 48.8667, 2.3397, Light.DAY, "La galleria coperta: mosaici, vetrate e vetrine",
                "pull-out", "Totale", "Cammina all'indietro piano: prima controlla che dietro sia libero.",
                Lens.WIDE, 20),
            Idea("Giardino delle Tuileries", 48.8635, 2.3275, Light.GOLDEN_EVENING,
                "Le sedie verdi, la fontana e le ombre lunghe", "parallax", "Campo medio",
                "Scorri di lato con una sedia o un ramo vicino all'obiettivo.", Lens.ANAMORPHIC_35),
            Idea("Arco di Trionfo, la terrazza", 48.8738, 2.2950, Light.BLUE_EVENING,
                "I viali a stella con le auto e la Tour Eiffel accesa", "pan", "Dall'alto",
                "Si sale a pagamento, controlla l'orario. Appoggia i gomiti al parapetto.", Lens.ANAMORPHIC_75),
        )),
        Day("Notre-Dame, il Marais e i ponti", listOf(
            Idea("Notre-Dame dal Quai de la Tournelle", 48.8505, 2.3535, Light.GOLDEN_MORNING,
                "La cattedrale vista dal fiume", "reveal", "Totale",
                "Parti da un albero o da una bancarella di libri e spostati finché compare la cattedrale.",
                Lens.ANAMORPHIC_35),
            Idea("Sainte-Chapelle", 48.8554, 2.3450, Light.DAY, "Le vetrate, dal basso fino alla volta",
                "tilt", "Totale", "Meglio con il sole. Serve il biglietto, conviene prenotare.", Lens.WIDE, 16),
            Idea("Place des Vosges", 48.8555, 2.3655, Light.DAY, "I portici rossi e la piazza del Marais",
                "lead", "Campo medio", "Precedi chi cammina sotto i portici, passi corti e sguardo dove vai.",
                Lens.WIDE, 24),
            Idea("Pont des Arts", 48.8583, 2.3375, Light.SUNSET, "Il tramonto sulla Senna, con l'Île de la Cité",
                "static", "Primo piano", "Una persona di profilo contro il cielo; fermo almeno 10 secondi.",
                Lens.ANAMORPHIC_75),
            Idea("Square du Vert-Galant", 48.8575, 2.3403, Light.BLUE_EVENING, "I battelli e le luci riflesse sull'acqua",
                "pan", "Totale", "Segui un battello ruotando il busto, alla sua velocità.", Lens.ANAMORPHIC_75),
        )),
    )

    /** La ripresa di un'idea è già nel progetto (stesso titolo). */
    fun has(project: Project, idea: Idea): Boolean = project.shots.any { it.title == idea.what }

    /**
     * Il progetto con in più i posti e le riprese delle idee della giornata [index] (da 0): la ripresa va nel giorno
     * del progetto con lo stesso numero, se c'è. Quello che c'è già non si tocca e non si raddoppia; a un posto con lo
     * stesso nome senza posizione la si aggiunge.
     */
    fun add(project: Project, index: Int, ideas: List<Idea> = DAYS[index].ideas): Project =
        ideas.fold(project) { p, idea ->
            if (has(p, idea)) return@fold p
            val old = p.spots.firstOrNull { it.name.equals(idea.place, ignoreCase = true) }
            val spot = when {
                old == null -> Spot(newId(), idea.place, idea.lat, idea.lon)
                old.located -> old
                else -> old.copy(lat = idea.lat, lon = idea.lon)
            }
            val shot = Shot(newId(), idea.what, spot = spot.id, day = p.days().getOrNull(index), light = idea.light,
                framing = idea.framing, movement = Moves.byId(idea.move)?.name ?: "", lens = idea.glass, seconds = 10,
                note = "A mano libera. ${idea.tip}")
            p.copy(spots = if (old == null) p.spots + spot else p.spots.map { if (it.id == spot.id) spot else it },
                shots = p.shots + shot)
        }

    /** L'idea di una ripresa del progetto (stesso titolo). */
    private fun ideaOf(shot: Shot): Idea? = DAYS.flatMap { it.ideas }.firstOrNull { it.what == shot.title }

    /** Ci sono riprese di Parigi aggiunte senza lente. */
    fun missingLenses(project: Project): Boolean = project.shots.any { it.lens.isBlank() && ideaOf(it) != null }

    /** Scrive la lente nelle riprese di Parigi che non ce l'hanno; quelle scritte a mano restano. */
    fun withLenses(project: Project): Project = project.copy(shots = project.shots.map { shot ->
        val idea = ideaOf(shot)
        if (idea == null || shot.lens.isNotBlank()) shot else shot.copy(lens = idea.glass)
    })
}
