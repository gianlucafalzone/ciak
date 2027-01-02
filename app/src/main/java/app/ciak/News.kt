package app.ciak

import android.content.Context

/**
 * Le Novità: cosa porta ogni aggiornamento, dalla più recente (come in Effemeridi). Stanno nell'app: a ogni modifica
 * se ne aggiunge una in cima, con un id più grande («AAAA-MM-GG-n»). Il pallino rosso sull'omino resta finché non si
 * aprono.
 */
object News {
    data class Entry(val id: String, val date: String, val title: String, val items: List<String>)

    val ENTRIES = listOf(
        Entry("2027-01-02-7", "2 gennaio 2027", "Telefono di scena: si accende da solo alle 3:07", listOf(
            "In «Cortometraggi» c'è il telefono di scena: lo schermo resta nero e, dopo i secondi che scegli, si accende da solo.",
            "Può mostrare l'ora che scrivi tu, un messaggio, una foto o solo luce. Scegli colore, pioggia sullo sfondo, luminosità, vibrazione e quando si spegne.",
            "In «Non accendere la luce» è già pronto per le riprese 1, 2, 3, 8, 9 e 11: lo apri dal pulsante sotto «Come si fa».",
            "Nella 8 devi solo scegliere la foto. Se avevi già creato il progetto, cancellalo e ricrealo per avere i passaggi nuovi nelle note."
        )),
        Entry("2027-01-02-6", "2 gennaio 2027", "Cortometraggi: tutto in S-Log3", listOf(
            "Le undici riprese di «Non accendere la luce» sono in S-Log3, con le impostazioni giuste per il buio: ISO 800 o 3200, esposizione, zebra, assistenza gamma.",
            "In fondo c'è anche come fare il colore al montaggio.",
            "Se avevi già creato il progetto, cancellalo e ricrealo: quello vecchio resta in S-Cinetone."
        )),
        Entry("2027-01-02-5", "2 gennaio 2027", "Cortometraggi: ogni fotogramma spiegato passo per passo", listOf(
            "Di ogni fotogramma ora leggi cosa si vede nel film e, sotto, «Come si fa»: cosa preparare, dove metterti e cosa fare.",
            "Il disegno della foto (numero 8) è nuovo: si capisce che è il telefono in mano, con te ripreso di spalle.",
            "Gli stessi passaggi sono nelle note delle riprese quando crei il progetto. Se l'avevi già creato, cancellalo e ricrealo per averli."
        )),
        Entry("2027-01-02-4", "2 gennaio 2027", "Cortometraggi: storie pronte da girare", listOf(
            "Nella pagina iniziale c'è «Cortometraggi». Il primo è «Non accendere la luce»: suspense in casa, di notte, da girare da solo.",
            "Undici fotogrammi disegnati: di ognuno la lente, dove mettere la camera, la luce, cosa fare e il suono.",
            "In fondo trovi l'ordine in cui girare, le impostazioni della Sony e i consigli per il montaggio.",
            "«Crea il progetto» mette le undici riprese fra i tuoi progetti, da spuntare mentre giri."
        )),
        Entry("2027-01-02-3", "2 gennaio 2027", "I grandi fotografi: una pagina per ognuno", listOf(
            "Nella pagina iniziale, sotto «Foto coi maestri», trovi i dodici fotografi: chi sono, la loro regola disegnata su una foto d'esempio, cosa copiare.",
            "Di ognuno ci sono le foto più famose e cosa guardare: toccane una per vederla su internet. Nell'app non si possono mettere, sono protette dal diritto d'autore.",
            "Di Ansel Adams ci sono anche quattro foto vere: le fece per il governo americano e sono di tutti.",
            "In «Foto coi maestri» tocca il nome del maestro per aprire la sua pagina; da lì «Prova con la fotocamera» torna a inquadrare con la sua regola."
        )),
        Entry("2027-01-02-2", "2 gennaio 2027", "Foto coi maestri: apri una foto da 50 o 200 megapixel", listOf(
            "Il telefono può tenere le risoluzioni più alte per la sua fotocamera. Se servono, scatta con quella, un po' più largo, e poi tocca «Apri una foto».",
            "I maestri scelgono l'inquadratura in 4:3 e leggi quanti megapixel restano. La tua foto non cambia: quella inquadrata si aggiunge in Galleria, nella cartella Ciak.",
            "Dalla Galleria va bene anche «Condividi» › Ciak. E toccando i megapixel, accanto alle lenti, trovi tutti i passaggi."
        )),
        Entry("2027-01-02-1", "2 gennaio 2027", "Foto coi maestri: 4:3, megapixel e quattro regole nuove", listOf(
            "Le proposte sono in 4:3, come il sensore del telefono, in orizzontale o in verticale. Quando la cornice riempie lo schermo si salva la foto intera, così com'esce dalla fotocamera.",
            "Accanto alle lenti vedi i megapixel. Tocca per scegliere fra quelli che il telefono dà alle app. Se 50 e 200 li tiene per la sua fotocamera, te lo dice e la apre.",
            "«Scatta da qui» dice quanti megapixel resterebbero senza avvicinarti.",
            "Quattro regole nuove: le linee guida (Basilico), la cornice dentro la foto (Kertész), riempire l'inquadratura (Capa), la ripetizione (Gursky)."
        )),
        Entry("2027-01-01-5", "1 gennaio 2027", "Foto coi maestri: sempre in 3:2", listOf(
            "Ogni proposta ha la proporzione 3:2, quella della fotocamera: niente più quadrati o altri tagli. Vale per tutti i maestri.",
            "Se la foto rende di più in verticale la cornice è un 3:2 in piedi e in alto leggi «gira il telefono»: tocca «Voglio questa», giralo di 90 gradi e la parte scelta resta agganciata. Lo stesso al contrario."
        )),
        Entry("2027-01-01-4", "1 gennaio 2027", "Foto coi maestri: sceglie con calma e non cambia idea", listOf(
            "Prima di proporre, l'app studia la scena per circa due secondi: fa la media di tante letture e dà più peso a quelle col telefono fermo.",
            "Quando ha scelto, la tiene: la cornice resta attaccata a quello che inquadri anche se la mano si muove o ti sposti un po'.",
            "Cambia solo se quella parte esce dall'inquadratura, o se per diversi secondi un'altra è molto migliore. Se ti sposti, a parità resta con lo stesso maestro.",
            "Vuoi un altro parere? Tocca «Automatico» e ricomincia da capo, oppure scegli tu un maestro o tocca il soggetto."
        )),
        Entry("2027-01-01-3", "1 gennaio 2027", "Foto coi maestri: ti avvicini tu, scatta tutto il sensore", listOf(
            "Quando la proposta ti piace tocca «Voglio questa»: l'app la aggancia e la segue mentre ti muovi.",
            "Avvicinati finché la cornice azzurra riempie quella bianca. In alto leggi quanto manca e da che parte puntare; se la foto è orizzontale ti dice di girare il telefono, e la parte scelta resta agganciata.",
            "Quando combaciano il telefono vibra: scatti con tutto il sensore, alla massima qualità. Con «Da sola: sì» scatta lei.",
            "Se non puoi avvicinarti cambia lente, oppure «Scatta da qui» ritaglia come prima. Dopo lo scatto leggi quanti megapixel ha la foto."
        )),
        Entry("2027-01-01-2", "1 gennaio 2027", "Foto coi maestri si apre", listOf(
            "Aprendo «Foto coi maestri» l'app si chiudeva: corretto.",
            "Da adesso, prima di pubblicare una versione, un Android simulato apre la pagina iniziale e «Foto coi maestri»: se si chiudono, la versione non esce."
        )),
        Entry("2027-01-01-1", "1 gennaio 2027", "Foto coi maestri", listOf(
            "Nella pagina iniziale c'è «Foto coi maestri». Inquadri largo e l'app guarda con te: lascia chiara la parte che vale la foto, scurisce il resto e ti dice quale regola rispetta.",
            "Le regole sono nove: i terzi, Cartier-Bresson (sezione aurea e diagonali), Ansel Adams (orizzonte), Franco Fontana (fasce di colore), Luigi Ghirri (equilibrio di fronte), Michael Kenna (il vuoto), Fan Ho (luce e ombra), Steve McCurry (il ritratto) e Saul Leiter (il colore in verticale).",
            "In «Automatico» sceglie l'app; oppure tocchi il maestro che vuoi. Se l'app non capisce il soggetto, toccalo sull'immagine.",
            "In alto trovi i consigli: raddrizza, avvicinati, sposta l'inquadratura. Quando la cornice diventa azzurra, scatta.",
            "Dopo lo scatto vedi la stessa foto con gli occhi degli altri maestri, e salvi quelle che ti piacciono. Vanno in Galleria, nella cartella Ciak."
        )),
        Entry("2026-12-30-1", "30 dicembre 2026", "Luci: colori naturali e ombre più pulite", listOf(
            "In «Luci» la donna e l'uomo non hanno più quel giallo: a 5600K la pelle ha un colore naturale. Era la luce della strada rimasta nelle foto da cui sono fatti.",
            "Sul viso e sul corpo ci sono meno chiazze, le ombre hanno bordi più morbidi e non vanno al nero pieno.",
            "Il viso non viene più bruciato dalla troppa esposizione, e alzando o abbassando la potenza di una lampada ora l'immagine si schiarisce o si scurisce, anche in «Automatica». I dati delle lampade restano quelli di chi le fa."
        )),
        Entry("2026-12-29-6", "29 dicembre 2026", "Luci: sullo sfondo arriva solo la sua lampada", listOf(
            "In «Luci» le lampade puntate sul soggetto, davanti, di lato o dietro, ora non illuminano più lo sfondo.",
            "Lo sfondo lo illumina solo la lampada che scegli nel riquadro «Sfondo»: resta com'è anche se metti la griglia sulle altre. Senza, è nero."
        )),
        Entry("2026-12-29-5", "29 dicembre 2026", "Un uomo nuovo, dalle tue foto", listOf(
            "L'uomo ora è quello delle tue foto: capelli scuri mossi, cappotto nero aperto, maglietta e jeans scuri. Prima era un disegno in 3D.",
            "In «Luci» le tue lampade lo illuminano da ogni lato, con le ombre sul viso e sullo sfondo.",
            "Nei movimenti si vede da ogni lato, anche da dietro e dall'alto, fermo, in camminata e in corsa. Nello «Zoom nell'occhio» da lontano a vicinissimo è sempre la stessa foto, col battito di ciglia.",
            "Quello che nelle foto non si vede (il dietro delle gambe, il cappotto sotto la vita) è ricostruito."
        )),
        Entry("2026-12-29-4", "29 dicembre 2026", "Il braccio robotico si muove fluido", listOf(
            "Nel movimento «Braccio robotico» la camera ora parte piano, prende velocità e si ferma morbida e precisa, in un arco continuo di circa tre secondi, senza scatti.",
            "Ho tolto la scia e il sobbalzo dei passi: un braccio vero è fermo per terra e, col tempo di scatto giusto, l'immagine resta nitida."
        )),
        Entry("2026-12-29-3", "29 dicembre 2026", "Zoom nell'occhio: il battito di ciglia", listOf(
            "Nello «Zoom nell'occhio», quando la camera arriva sull'occhio, la palpebra si chiude e si riapre: veloce a scendere, più morbida a salire, con le ciglia che la seguono.",
            "Vale per la donna e per l'uomo. Per rivederlo aspetta il giro dopo del video."
        )),
        Entry("2026-12-29-2", "29 dicembre 2026", "Il vento nei capelli e una corsa più vera", listOf(
            "Nei movimenti i capelli della donna ora si muovono col vento: le punte ondeggiano, il viso resta fermo, e quando cammina o corre vanno indietro.",
            "Nella corsa (in «Camera car») le braccia sono piegate e vanno avanti e indietro, le mani sono raccolte e il busto è un po' inclinato in avanti.",
            "Il vento c'è nei video dei movimenti; la foto in «Luci» resta ferma."
        )),
        Entry("2026-12-29-1", "29 dicembre 2026", "Zoom nell'occhio: viso e capelli restano gli stessi", listOf(
            "Nello «Zoom nell'occhio» e negli altri movimenti che la riprendono sempre di fronte, da lontano a vicinissimo la donna è ora la stessa foto: i capelli non cambiano più forma e il viso non salta di misura.",
            "La camminata (e le mani che spariscono nel vestito) non è ancora sistemata: le immagini vanno rifatte sul PC."
        )),
        Entry("2026-12-28-4", "28 dicembre 2026", "Nei movimenti la ragazza delle tue foto", listOf(
            "Nei movimenti la donna ora è la ragazza delle tue foto: capelli corti, vestito bordeaux e scarpe bianche. Prima c'era la B1.",
            "Si vede da ogni lato, anche da dietro e dall'alto, ferma, in camminata e in corsa. Al passo si muovono un po' anche i capelli.",
            "Da vicino il viso e l'occhio sono quelli delle foto."
        )),
        Entry("2026-12-28-3", "28 dicembre 2026", "In «Luci» la modella è quella delle tue foto", listOf(
            "In «Luci» la donna ora viene dalla tua foto a mezzo busto: capelli corti, vestito bordeaux. Non è più un disegno in 3D.",
            "La luce della strada è stata tolta dalla foto, e le tue lampade la illuminano da ogni lato con le loro ombre, anche sullo sfondo.",
            "Nei movimenti per ora resta la B1: servono ancora il giro completo e la camminata, a figura intera."
        )),
        Entry("2026-12-28-2", "28 dicembre 2026", "La modella è la B1, quella che hai scelto", listOf(
            "In «Luci» e nei movimenti la donna ora è la B1: viso preso dalla tua seconda immagine, fronte scoperta, capelli scuri e mossi alle spalle, orecchini di perla, maglia bianca a coste e jeans.",
            "I capelli sono fatti filo per filo tutto attorno, così si vede bene anche di profilo e da dietro, ferma, in camminata e in corsa.",
            "Di profilo somiglia meno che di fronte: il riferimento era una foto sola, vista davanti. Se vuoi ritoccare qualcosa, scrivilo da «Idee e richieste»."
        )),
        Entry("2026-12-28-1", "28 dicembre 2026", "Scegli la modella: quattro esempi", listOf(
            "Ci sono quattro esempi nuovi, fatti per assomigliare alle tue due immagini: A1 e A2 la prima, B1 e B2 la seconda, coi capelli lunghi o alle spalle.",
            "Li trovi in «Luci»: scegli «Donna», apri «Scegli la modella» e tocca «Guarda gli esempi». Ognuna è vista di fronte e di tre quarti.",
            "Quale ti piace? Mandami il nome da «Idee e richieste». Per ora la donna delle luci e dei movimenti resta quella di prima."
        )),
        Entry("2026-12-27-9", "27 dicembre 2026", "La modella è tutta nuova", listOf(
            "I capelli ora sembrano veri: lunghi, mossi, castani con le punte più chiare, fatti di decine di migliaia di fili che cadono sulle spalle e prendono la luce.",
            "Il viso è nuovo: più fine, con occhi castani e pelle più calda. Al posto della maglietta blu ha giacca e camicia nere, coi jeans.",
            "La trovi sia in «Luci» sia nei movimenti, scegliendo «Donna»."
        )),
        Entry("2026-12-27-8", "27 dicembre 2026", "La donna è più vera, coi capelli filo per filo", listOf(
            "I capelli lunghi ora sono fatti filo per filo, a ciocche, e prendono la luce come quelli veri: si vede bene in «Luci» col controluce.",
            "Anche il viso è più naturale: lineamenti più femminili, pelle più calda e occhi castani. Vale per tutti i disegni dei movimenti e per «Luci».",
            "«Uomo» o «Donna» si sceglie una volta: quello che scegli in «Luci» vale anche nei movimenti, e viceversa."
        )),
        Entry("2026-12-27-7", "27 dicembre 2026", "Luci: lo spot sullo sfondo, ancora più spot", listOf(
            "Per la lampada che illumina lo sfondo c'è il cursore «Spot sullo sfondo»: stringe l'alone dietro il soggetto e fuori scurisce in fretta.",
            "Fa come un cono davanti alla lampada: toglie la luce ai lati, il centro resta della sua potenza vera. Se il centro viene tutto bianco, abbassa la potenza."
        )),
        Entry("2026-12-27-6", "27 dicembre 2026", "Il soggetto può essere una donna", listOf(
            "Ora c'è anche una donna coi capelli lunghi, in maglietta blu e jeans, oltre all'uomo.",
            "Nei movimenti scegli «Uomo» o «Donna» in «Chi c'è davanti»: la scelta vale per tutti i disegni.",
            "In «Luci» in cima ci sono «Uomo», «Donna» e «Oggetto»."
        )),
        Entry("2026-12-27-5", "27 dicembre 2026", "Luci: la griglia della P60x e lo spot sullo sfondo", listOf(
            "Per la P60x, in «Come esce la luce», c'è «Griglia»: si monta sul softbox, stringe il fascio e sullo sfondo fa uno spot, più chiaro dietro il soggetto. I suoi lux sono una stima.",
            "Le ombre profonde ora vanno al nero come in una camera: una lampada all'1% sullo sfondo si vede molto meno. I lux della lampada restano quelli dichiarati da amaran.",
            "Col solo softbox la luce sullo sfondo si sparge larga."
        )),
        Entry("2026-12-27-4", "27 dicembre 2026", "Luci: il colore si sceglie nello spettro", listOf(
            "Con AL-MC e PT1c scegli «Colorata»: al posto del cursore c'è lo spettro dei colori. Tocca il colore che vuoi, o trascina il dito, e vedi subito il risultato.",
            "Di lato cambia la tinta; verso il basso il colore diventa più tenue, fino al bianco."
        )),
        Entry("2026-12-27-3", "27 dicembre 2026", "Luci: la lente della LS 60d e l'alone sullo sfondo", listOf(
            "La LS 60d ha la lente: con «Lente (fascio)» la regoli da 15° (concentrata e fortissima) a 45° (larga), coi lux dichiarati da Aputure.",
            "La lampada dello sfondo ora fa un alone dietro il soggetto: più luminoso al centro, poi si smorza verso i bordi.",
            "Anche puntata sul soggetto, la LS 60d stretta lascia sullo sfondo un centro chiaro e i bordi più scuri (col softbox no)."
        )),
        Entry("2026-12-27-2", "27 dicembre 2026", "Luci: potenze vere sullo sfondo, principali ed effetti", listOf(
            "La lampada dello sfondo ora si vede con la sua potenza vera: l'immagine non si schiarisce più da sola per farla sembrare forte. Scegliendola, la potenza resta quella che aveva.",
            "LS 60d e P60x sono le luci principali; AL-MC e PT1c sono d'effetto, troppo deboli per fare la principale.",
            "La lampada messa sullo sfondo non si può usare per il soggetto: è scritto nel riquadro «Sfondo», con quelle che ti restano."
        )),
        Entry("2026-12-27-1", "27 dicembre 2026", "Luci: lo sfondo, e il risultato sempre in vista", listOf(
            "In «Luci» c'è il riquadro «Sfondo»: scegli la lampada che lo illumina, poi regola la sua potenza.",
            "L'immagine resta ferma in alto mentre scorri: cambi la potenza di una lampada e vedi subito il risultato.",
            "In cima non c'è più il titolo: accanto alla freccia ci sono i pulsanti «Persona» e «Oggetto»."
        )),
        Entry("2026-12-26-12", "26 dicembre 2026", "Decidi tu ogni quanto Claude controlla le idee", listOf(
            "In «Idee e richieste» c'è «Controlli automatici»: scegli ogni 30 minuti o ogni ora, dalle 8 alle 22.",
            "Se non ti serve, mettili in pausa per 6 ore o fino a domattina; poi riprendono da soli."
        )),
        Entry("2026-12-26-11", "26 dicembre 2026", "Nuova sezione «Luci»: le tue 4 lampade", listOf(
            "Nella pagina iniziale tocca «Luci»: al centro c'è una persona (o un oggetto), attorno le tue Aputure LS 60d, AL-MC, amaran P60x e PT1c. Trascinale col dito: in alto vedi come viene l'immagine.",
            "Per ogni lampada scegli potenza, altezza, bianco o colore, softbox, e se punta il soggetto o lo sfondo. Leggi quanti lux arrivano, se le ombre sono nette o morbide e come regolare la Sony.",
            "Ci sono 8 schemi pronti: tre punti, Rembrandt, farfalla, metà e metà, controluce, sagoma, blu e arancio, prodotto."
        )),
        Entry("2026-12-26-10", "26 dicembre 2026", "Movimenti: tre lenti e video più grandi", listOf(
            "In ogni movimento, sotto il video, scegli la lente: Normale (16:9), Anamorfica 1,33× (2,37:1) o Anamorfica 1,6× (2,84:1). La scelta resta per tutti i movimenti.",
            "Con l'anamorfica il video diventa più largo e basso, e di lato si vede di più. Con le luci accese c'è anche la riga azzurra.",
            "Il video ora prende tutta la larghezza dello schermo. Tocca «Schermo intero» per vederlo ancora più grande, col telefono sdraiato."
        )),
        Entry("2026-12-26-9", "26 dicembre 2026", "Anamorfica meno esagerata; «Falla da solo» già scelto", listOf(
            "Nei movimenti la riga azzurra dell'anamorfica si vede solo quando una luce forte entra nell'obiettivo: un lampione vicino, il faro di un'auto che lo guarda o il sole basso.",
            "In «Idee e richieste» una richiesta nuova parte già con «Falla da solo»; se è complessa scegli «Con me»."
        )),
        Entry("2026-12-26-8", "26 dicembre 2026", "Nei movimenti la cittadina di notte", listOf(
            "In un movimento, sotto «Che luce c'è», ora c'è «Notte»: cielo con la luna e le stelle, lampioni che illuminano strade e parco, finestre e negozi accesi, fari delle auto e il monumento illuminato.",
            "Anche all'alba e al tramonto le luci della città restano accese.",
            "Con le luci accese puoi scegliere la lente: «Anamorfica» fa sulle luci la classica riga azzurra di bagliore, «Normale» la toglie."
        )),
        Entry("2026-12-26-7", "26 dicembre 2026", "Movimenti: una città più viva, e la Snorricam gira", listOf(
            "Nella Snorricam il soggetto a metà strada fa un giro su sé stesso e la camera gira con lui: il mondo ruota e il sole entra nell'inquadratura.",
            "Più case e palazzi, anche alti, e più gente che cammina.",
            "I muri portano un po' i segni del tempo, con qualche scritta e qualche murale.",
            "Alle fermate dell'autobus c'è gente che aspetta; nel parco qualche cane e qualche gatto.")),
        Entry("2026-12-26-6", "26 dicembre 2026", "Schermo intero: video più largo coi comandi nascosti", listOf(
            "Con la Sony a schermo intero tocca l'occhio: sparisce anche la colonna di destra e il video prende tutta la larghezza del telefono. Con la lente 1,6× si vede più grande.",
            "Restano il pulsante rosso in basso al centro (avvia e ferma), l'esposizione in basso a destra (quando la Sony la manda, col cavo) e l'occhio in alto a destra per far tornare tutto.",
            "Il foro della fotocamera del telefono può coprire un puntino di lato: solo sullo schermo, non nel video."
        )),
        Entry("2026-12-26-5", "26 dicembre 2026", "Snorricam: camera più vicina e un po' dal basso", listOf(
            "Nel disegno della Snorricam la camera è più vicina: viso e spalle riempiono l'inquadratura.",
            "La camera sta un po' sotto il viso e guarda in su, come quando è legata al petto: dietro si vedono più cielo, alberi e case."
        )),
        Entry("2026-12-26-4", "26 dicembre 2026", "Movimenti: ora c'è «Cerca»", listOf(
            "In cima a «Movimenti» scrivi in «Cerca un movimento»: mentre scrivi restano solo quelli che corrispondono. Tocca quello che vuoi per aprirlo.",
            "Cerca fra tutti, anche quelli nascosti dai filtri; vanno bene pezzi di parola e anche i nomi inglesi. Cancellando torna l'elenco intero."
        )),
        Entry("2026-12-26-3", "26 dicembre 2026", "Parigi: le foto del posto si vedono subito", listOf(
            "Se per un posto non arrivano le foto da Wikimedia Commons, adesso compaiono da sole quelle di internet, dentro la stessa pagina: scorrile col dito e toccane una per vederla grande.",
            "Sopra c'è scritto da dove vengono e, se qualcosa è andato storto, il motivo. «Riprova» cerca di nuovo.",
            "Vale sia da «Dove girare a Parigi» sia da «Le foto del posto» nel progetto. Serve internet."
        )),
        Entry("2026-12-26-2", "26 dicembre 2026", "Parigi: le foto di ogni posto", listOf(
            "In «Dove girare a Parigi» tocca un posto: si apre la sua pagina con le foto, per capire com'è e se ti va di andarci.",
            "Sotto ci sono la ripresa da fare, «Aggiungi al progetto» e «Come si fa»; «Altre foto su internet» apre la ricerca nel browser.",
            "Per i posti già nel progetto c'è «Le foto del posto» nella loro pagina.",
            "La prima volta serve internet; le foto viste restano sul telefono."
        )),
        Entry("2026-12-26-1", "26 dicembre 2026", "Snorricam: ora si vede che cammina veloce", listOf(
            "Nel disegno della Snorricam il soggetto cammina svelto in avanti, senza mai fermarsi.",
            "Il viso resta fermo al centro, mentre alberi e viale scorrono via alle spalle e sobbalzano a ogni passo.",
            "La camera è un po' più in là, così si vedono anche le spalle e le braccia."
        )),
        Entry("2026-12-25-7", "25 dicembre 2026", "Nei movimenti una cittadina moderna, coi negozi", listOf(
            "Al piano terra di tanti palazzi ci sono i negozi: vetrine con la merce, porte a vetri, tende colorate e insegne (bar, pane, fiori, libri, farmacia, gelati…).",
            "Le case adesso sono moderne: tetto piano, finestre larghe, balconi di vetro e attici col terrazzo.",
            "Non ci sono più le case con le travi di legno, né i tetti di coppi e le mansarde."
        )),
        Entry("2026-12-25-6", "25 dicembre 2026", "Nei movimenti auto più vere e gli autobus", listOf(
            "Le auto sono ridisegnate: berline, utilitarie e SUV, con ruote che girano, specchietti, maniglie, fari, fanali e targhe.",
            "Per le strade del paese ci sono due autobus, uno per senso: frenano, aprono le porte alle fermate e ripartono, e le auto dietro aspettano in coda.",
            "Quattro fermate con pensilina, panchina, palina e riquadro giallo sull'asfalto."
        )),
        Entry("2026-12-25-5", "25 dicembre 2026", "Parigi con le tue lenti", listOf(
            "In «Dove girare a Parigi» ogni posto dice con quale lente riprenderlo: il Sony 16-35 quando cammini o la cosa è alta, i Sirui anamorfici 35 e 75 mm per le riprese da cinema.",
            "In cima c'è «Le tue lenti», coi consigli: fuoco a mano, SteadyShot, 1,33× o 1,6× e, se serve, APS-C.",
            "Se avevi già aggiunto delle riprese, tocca «Scrivi le lenti nelle riprese già aggiunte»: riempie solo quelle senza obiettivo."
        )),
        Entry("2026-12-25-4", "25 dicembre 2026", "Parigi in 4 giorni: dove girare a mano libera", listOf(
            "Nella pagina di un progetto, sotto «Posti», c'è «Dove girare a Parigi»: 20 posti suggestivi divisi in 4 giornate, con la luce giusta, cosa riprendere e come farlo tenendo la camera in mano.",
            "Aggiungi un posto solo, una giornata o tutti e 4 i giorni: diventano posti e riprese del progetto, con le ore della luce. Quello che avevi già resta com'è.",
            "Orari e biglietti di terrazze e monumenti vanno controllati prima di andare."
        )),
        Entry("2026-12-25-3", "25 dicembre 2026", "Col drone è tutto in una pagina", listOf(
            "Nella pagina di un movimento, scegliendo «Col drone», c'è già tutto: le levette, cosa fare in fila e i consigli. Niente più pagine una dentro l'altra.",
            "La Guida al drone resta in cima ai Movimenti, per conto suo: dai suoi voli non si salta più ai movimenti."
        )),
        Entry("2026-12-25-2", "25 dicembre 2026", "Guida al drone: Hyperlapse coi Waypoint", listOf(
            "Nuovo volo «Hyperlapse coi Waypoint»: scegli tu i punti del percorso e il drone lo rifà scattando le foto.",
            "C'è il disegno del giro attorno al monumento, coi passi uno per uno e i consigli."
        )),
        Entry("2026-12-25-1", "25 dicembre 2026", "Iperlapse più vero: 1 secondo di scatto e filtro ND", listOf(
            "Nel disegno ogni foto è scattata con 1 secondo di tempo: persone e auto vengono mosse, con la scia, come negli iperlapse veri.",
            "Fra una foto e l'altra passano 2 secondi e mezzo, e c'è più gente nel viale e davanti al monumento. Lo stesso nel volo Hyperlapse della Guida al drone.",
            "Le istruzioni, per Sony e drone: 1 secondo con un filtro ND davanti, 2–3 secondi fra gli scatti con persone e auto, fino a 5 per il cielo.",
            "Col Mini 5 Pro il diaframma è fisso: 1 secondo si fa bene al tramonto o con nuvole scure (ND64–ND128); in pieno sole servono filtri molto più scuri."
        )),
        Entry("2026-12-24-2", "24 dicembre 2026", "Movimenti: Vortex dritto e un Iperlapse vero", listOf(
            "Nel Vortex la persona adesso parte dritta: guardando molto in su era disegnata storta.",
            "L'Iperlapse è fatto di 72 foto, una dopo l'altra: a ognuna ti avvicini di un passo e il monumento resta esattamente al centro.",
            "Fra una foto e l'altra nuvole, passanti e auto saltano avanti, come negli iperlapse veri. Sotto il disegno c'è il numero della foto."
        )),
        Entry("2026-12-24-1", "24 dicembre 2026", "Guida al drone rifatta, col tuo DJI RC 2", listOf(
            "Vedi il DJI RC 2 com'è davvero, con le mani: quale dito muovere, dove e quando. Nel suo schermo c'è quello che vede il drone in quel momento.",
            "«La prima ripresa»: dall'accensione all'atterraggio, un passo alla volta, col tasto da premere acceso.",
            "Tutti i comandi del radiocomando, coi numeri: toccane uno per sapere a cosa serve.",
            "Ogni volo dice dove mettere il drone, quando premere REC, per quanti secondi tenere le levette e quando lasciarle. Sotto, il percorso del drone.",
            "Cinque voli da cui cominciare, dal più facile."
        )),
        Entry("2026-12-23-8", "23 dicembre 2026", "Guida al drone, coi comandi", listOf(
            "In «Movimenti», in alto, c'è la «Guida al drone» per il DJI Mini 5 Pro: ogni volo col disegno delle levette che si muovono, a parole e passo per passo.",
            "Ci sono i voli a mano (orbita, spirale, gru, svelamento, vortice…) e quelli che il drone fa da solo: QuickShots, MasterShots, ActiveTrack, Waypoint, Hyperlapse.",
            "Anche nella pagina di un movimento, scegliendo «Col drone», vedi quali levette muovere."
        )),
        Entry("2026-12-23-7", "23 dicembre 2026", "Movimenti: strade vere, con le curve", listOf(
            "Le strade del paese, la strada delle riprese in auto e i sentieri adesso curvano; case, alberi e lampioni le seguono.",
            "Non sono più perfette: toppe, crepe, macchie, tombini, righe consumate, cordoli e bordi irregolari, con l'erba che invade il sentiero.",
            "In «Car mount» e «Chase car» le auto seguono le curve.",
            "Le strisce pedonali sono nel verso giusto."
        )),
        Entry("2026-12-23-6", "23 dicembre 2026", "Movimenti: la camminata è più fluida", listOf(
            "Le persone camminano in modo più sciolto: il bacino e le spalle si muovono, le braccia dondolano, il tallone si alza e il piede si piega sulla punta.",
            "I piedi non scivolano più per terra, neanche quando partono e quando si fermano.",
            "Il doppio delle immagini per ogni passo, quindi niente scatti, e un'andatura più calma: prima il passo era troppo svelto.",
            "Anche i passanti sui marciapiedi camminano così."
        )),
        Entry("2026-12-23-5", "23 dicembre 2026", "Movimenti: alba e tramonto, strade e passanti", listOf(
            "Sotto il disegno scegli Giorno, Alba o Tramonto: cambiano il cielo, le nuvole, la luce, le ombre lunghe e il sole davanti all'obiettivo. La scelta resta e vale per tutti i movimenti.",
            "All'alba e al tramonto si accendono i lampioni e qualche finestra.",
            "Attorno al prato ci sono le strade, con i marciapiedi, le strisce, le case in fila e le auto che girano.",
            "Sui marciapiedi e sul sentiero di ghiaia passeggiano le persone: una donna e due uomini, vestiti in modo diverso.",
            "Siepi e cespugli con le rose e la lavanda, e nuvole più grandi e più vere."
        )),
        Entry("2026-12-23-4", "23 dicembre 2026", "Idee e richieste: scegli chi la fa", listOf(
            "Scrivendo una richiesta scegli «Falla da solo» (piccola, la fa e la pubblica senza di te, al giro programmato) o «Con me» (complessa, si fa insieme). Se non tocchi niente è «Con me»."
        )),
        Entry("2026-12-23-3", "23 dicembre 2026", "Movimenti: alberi veri, case europee e un monumento", listOf(
            "Gli alberi non sono più palle verdi: ci sono querce, pini, cipressi, pioppi, betulle e abeti, con le foglie, i rami e la loro forma.",
            "Le case sono in tre stili europei: di campagna con le persiane e i coppi, di città con i balconi e la mansarda, a graticcio con le travi e i fiori.",
            "In fondo alla scena c'è un arco di trionfo con la sua piazza: si vede in tanti movimenti, per esempio Fisso, Iperlapse, FPV e quelli dall'alto.",
            "Il viale è di cipressi, e lungo la strada delle riprese in auto ci sono pini e pioppi."
        )),
        Entry("2026-12-23-2", "23 dicembre 2026", "Idee e richieste: un grazie in fondo", listOf(
            "In fondo alla pagina «Idee e richieste» ora c'è scritto «Grazie per l'idea»."
        )),
        Entry("2026-12-23-1", "23 dicembre 2026", "Movimenti: tutto più fluido, come in un film", listOf(
            "La persona cammina e corre con il triplo delle immagini per passo, e girandole attorno cambia ogni 2 gradi invece di 15.",
            "Quando parte e quando si ferma il passo cresce e cala piano, non passa più di colpo da ferma a in cammino.",
            "Il vento attraversa la scena: si muovono l'erba, le piante, i cespugli e gli alberi, e le nuvole scorrono piano.",
            "L'erba, i mattoni e la sfocatura compaiono gradualmente, e fermando il disegno non c'è più il saltino.",
            "Lo zoom nell'occhio arriva davvero all'occhio, nitido; prima il viso restava sgranato.",
            "Gli alberi vicini alla camera non coprono più lo schermo (Snorricam, FPV), e il mosso si accende e si spegne piano."
        )),
        Entry("2026-12-21-8", "21 dicembre 2026", "Movimenti: Snorricam e braccio robotico", listOf(
            "Nella Snorricam, con la camera vicinissima al viso, la persona non è più inclinata.",
            "Nel braccio robotico la scia del mosso è continua e la persona non si moltiplica più.",
            "Nello «Zoom nell'occhio» l'occhio arriva nitido fino in fondo."
        )),
        Entry("2026-12-21-7", "21 dicembre 2026", "Movimenti: la persona senza immagini doppie", listOf(
            "La persona non si sdoppia più: si vede un'immagine sola, e ce ne sono molte di più, così girandole attorno si muove fluida.",
            "Con la camera vicina e dall'alto, come nell'«High mode», le persone restano alte giuste: sono disegnate con la prospettiva della camera.",
            "Il viso e l'occhio nei primi piani cadono esattamente sulla persona."
        )),
        Entry("2026-12-21-6", "21 dicembre 2026", "Movimenti: una persona vera al posto dell'omino", listOf(
            "Nei video dei movimenti c'è una persona realistica: maglietta bianca, jeans, scarpe bianche. Le altre persone della scena hanno la giacca.",
            "È fatta in 3D da tutti i lati e dall'alto: girandoci attorno la vedi davvero di fianco e di spalle, e cammina e corre col passo giusto.",
            "Da vicino resta nitida, e nello «Zoom nell'occhio» si arriva fino all'occhio. Lontano o fuori fuoco si sfoca come il resto della scena."
        )),
        Entry("2026-12-21-5", "21 dicembre 2026", "Movimenti: più film, con la scena da guardare", listOf(
            "In «Guardalo nei film» ci sono più film per movimento: per ognuno la scena e cosa guardare nella ripresa.",
            "«Scena» la cerca su YouTube, «Fotogrammi» mostra le immagini del film su Google Immagini (nell'app non ci sono: sono dei film)."
        )),
        Entry("2026-12-21-4", "21 dicembre 2026", "Movimenti: l'omino più vero", listOf(
            "Le braccia scendono lungo il corpo, col gomito appena piegato e le mani a metà coscia; la maglietta ha le maniche corte e le spalle scendono dal collo.",
            "La testa è in 3D: girandoci attorno si vede piano piano il viso, il profilo col naso e l'orecchio, la nuca coi capelli, senza scatti.",
            "I capelli seguono l'attaccatura vera: la fronte, le basette, sopra le orecchie e giù fino alla nuca, con le ciocche."
        )),
        Entry("2026-12-21-3", "21 dicembre 2026", "Preset: più impostazioni con un tocco", listOf(
            "Sotto il Rec c'è «Preset», in verticale e a schermo intero: tocca un preset e la Sony cambia tutte le sue impostazioni insieme.",
            "C'è già quello di esempio: PP8 S-Log3, XAVC S 4K, 25p, la registrazione più alta che c'è, 1/50, ISO 800.",
            "Per farne altri: «Salva le impostazioni di adesso», scegli cosa metterci (profilo, formato, fotogrammi, registrazione, tempo, ISO, diaframma, bianco…) e dai un nome. Tenendo premuto un preset lo aggiorni, lo rinomini o lo togli.",
            "Se qualcosa non va (per esempio il tempo in modo A, che lo decide la fotocamera) Ciak te lo dice. Mentre registri i preset non si usano."
        )),
        Entry("2026-12-21-2", "21 dicembre 2026", "Tutta l'app coi pulsanti squadrati", listOf(
            "I pulsanti tondi non ci sono più: in tutta l'app le scelte sono riquadri quasi a spigolo, con le scritte in maiuscolo piccolo e il bordo azzurro su quella scelta.",
            "Così anche i pulsanti grandi («Collega», «Salva», «Aggiungi»), le etichette («Adesso», «Nuova»), «Esci» e «Gira» sul video e le scelte nel pannello del video dal vivo."
        )),
        Entry("2026-12-21-1", "21 dicembre 2026", "Movimenti: «Tutti» e i riquadri squadrati", listOf(
            "In «Come riprendi» c'è anche «Tutti»: l'elenco mostra tutti i movimenti e, per ognuno, la difficoltà col gimbal, a mano e col drone insieme («–» dove non si fa).",
            "I filtri non sono più pulsanti tondi ma riquadri squadrati, con le scritte in maiuscolo piccolo e il bordo azzurro su quello scelto, come nei menu delle cineprese.",
            "Anche la scelta col gimbal, a mano o col drone nella pagina di un movimento usa gli stessi riquadri."
        )),
        Entry("2026-12-20-11", "20 dicembre 2026", "Movimenti: i preferiti, e i filtri in ordine", listOf(
            "Al posto delle stelle da 1 a 3 c'è una stella sola: i preferiti. All'inizio non ce n'è nessuno, li scegli tu.",
            "Nella pagina di un movimento tocca la stella in alto a destra; i preferiti compaiono in cima all'elenco, in «★ Preferiti», con la stella accanto al nome.",
            "I filtri in alto sono in un riquadro solo e in ordine: «Come riprendi» (gimbal, a mano, drone) e «Cosa riprendi», con i pulsanti tutti larghi uguali; sotto, quanti movimenti restano."
        )),
        Entry("2026-12-20-10", "20 dicembre 2026", "Movimenti: le stelle dell'importanza", listOf(
            "Ogni movimento ha da 1 a 3 stelle: ★★★ quelli di base, che si usano sempre; ★★ quelli utili; ★ gli effetti speciali, belli ma rari.",
            "Nell'elenco, in ogni parte, i più importanti vengono prima; con «Importanza» puoi vedere solo quelli da ★★★, o da ★★ in su.",
            "Le stelle sono consigliate, ma puoi cambiarle: nella pagina del movimento tocca le stelle. Per tornare a quelle consigliate tocca «torna a»."
        )),
        Entry("2026-12-20-9", "20 dicembre 2026", "Movimenti: cosa puoi riprendere", listOf(
            "Ogni movimento dice per cosa va bene: una persona ferma, una persona che si muove, un oggetto o un monumento, un mezzo in movimento (auto, moto, bici, barca), un posto intero.",
            "Nel disegno c'è sempre una persona: quando è ferma, al suo posto spesso va bene anche una cosa; quando cammina, il movimento è fatto per chi si muove, e a volte anche per un'auto.",
            "Nell'elenco, «Cosa riprendi» mostra solo i movimenti adatti: per esempio, con «Oggetto o monumento» ne restano 32."
        )),
        Entry("2026-12-20-8", "20 dicembre 2026", "Movimenti: col drone, e la riga in scaletta", listOf(
            "Oltre a «Col gimbal» e «A mano» c'è «Col drone»: 34 movimenti spiegati col drone, con le modalità automatiche, le impostazioni e le regole per volare in Italia. Scegliendo «Col drone» restano solo quelli che col drone si fanno.",
            "Quelli che si fanno solo col drone (Aerea, Aerial pullback, FPV, Earth zoom) nell'elenco dicono «Serve il drone» e si aprono già col drone.",
            "In ogni movimento c'è la riga in scaletta: taglio, angolazione, movimento, ottica, durata e un consiglio per girarla.",
            "Poi «Prima di girare»: come scriverlo in sceneggiatura e come disegnarlo nello storyboard; con quali movimenti si abbina (toccandoli li apri) e in quali film guardarlo."
        )),
        Entry("2026-12-20-7", "20 dicembre 2026", "Movimenti: l'omino si muove come una persona vera", listOf(
            "La camminata segue le misure vere del passo: il tallone tocca per primo, poi il piede si appoggia tutto, poi spinge sulla punta; il ginocchio si piega quando la gamba passa avanti.",
            "Il bacino gira a ogni passo e le spalle al contrario, il peso passa da un piede all'altro e il corpo si alza e si abbassa.",
            "Il passo si allunga quando parte e si accorcia quando si ferma; chi corre ha le braccia piegate e il passo più lungo.",
            "Da ferme, le persone respirano e oscillano appena. Le camminate sono più lente, alla velocità di una persona vera."
        )),
        Entry("2026-12-20-6", "20 dicembre 2026", "Movimenti: le persone camminano davvero", listOf(
            "Le persone dei disegni ora sono costruite con le articolazioni (anche, ginocchia, caviglie, spalle, gomiti e polsi): si vedono giuste di faccia, di lato, di spalle e dall'alto.",
            "La camminata è quella vera: il ginocchio si piega quando la gamba passa avanti, le braccia vanno al contrario delle gambe, il corpo si abbassa a ogni passo e i piedi non scivolano.",
            "Di profilo c'è il naso, di faccia le orecchie e, da vicino, gli occhi e la bocca.",
            "In ogni movimento c'è «Guarda esempi veri su YouTube»: il disegno spiega il movimento, gli esempi ti fanno vedere come lo usano al cinema.",
        )),
        Entry("2026-12-20-5", "20 dicembre 2026", "Movimenti: tutti quelli del cinema", listOf(
            "Ventidue movimenti nuovi: whip tilt, arc shot, crane down, crane over, pedestal, double dolly, walk and talk, pass-through, car mount, chase car, aerial pullback, FPV, earth zoom, falling camera, fisso, camera fluttuante, snorricam, braccio robotico, turntable, iperlapse, crash zoom e zoom nell'occhio.",
            "Quelli che hanno più nomi ora li dicono tutti, sotto «A cosa serve»: per esempio il push-in è anche «Dolly in», lo slide è anche «Slider shot» e «Truck shot», il boom è anche «Crane up» e «Jib shot».",
            "Nei disegni ci sono anche strade e auto, porte da attraversare, e da vicino le persone hanno gli occhi.",
            "Anche il fisso e l'iperlapse ora hanno la loro pagina; nella ripresa si scelgono fra i movimenti come gli altri.",
        )),
        Entry("2026-12-20-4", "20 dicembre 2026", "Movimenti: il video più vero", listOf(
            "Il prato ora è steso per terra con la prospettiva vera: quando la camera si muove lo vedi scorrere come in una ripresa.",
            "Case, muri e colonne sono in 3D: girandoci attorno se ne vedono i lati, il tetto di coppi, le finestre con le persiane, i mattoni.",
            "Le ombre di case, muri e colonne sono quelle vere del sole; gli alberi si muovono col vento, il busto delle persone prende luce da un lato.",
            "Sul disegno grande c'è anche un po' di grana, come in un filmato.",
        )),
        Entry("2026-12-20-3", "20 dicembre 2026", "Movimenti: più numerosi e più realistici", listOf(
            "Le parti ora sono quelle classiche: <b>Panoramiche</b>, <b>Carrellate</b>, <b>Verticali e aerei</b>, <b>Camera a mano e gimbal</b>, <b>Ottici</b>.",
            "Nuovi movimenti: panoramica, panoramica verticale, whip pan, dutch angle, vortex, carrellata a mano, slide, push-in e tilt, camera car, boom, high mode, aerea col drone, spin, a spalla, zoom e dolly zoom.",
            "I disegni sono più realistici: sole, ombre, erba, case e alberi, la foschia in lontananza, lo sfocato dell'obiettivo e il mosso nel whip pan.",
            "In alto scegli <b>Col gimbal</b> o <b>A mano</b>: a mano il disegno trema come la camera in mano. Per le rotazioni c'è il disegno visto da dietro.",
        )),
        Entry("2026-12-20-2", "20 dicembre 2026", "Movimenti di ripresa", listOf(
            "Nella pagina iniziale c'è la nuova sezione <b>Movimenti di ripresa</b>, divisa in parti: avanti e indietro, di lato e attorno, profondità, in alto e in basso.",
            "Ci sono push-in, pull-out, follow, lead, tracking, orbit, reveal, parallax, crane e low mode. Ognuno ha un <b>disegno che si muove</b>: sopra la scena dall'alto, con te e il soggetto, sotto quello che vede la Sony con quell'obiettivo.",
            "Tocca il disegno per fermarlo, trascina di lato per andare avanti e indietro.",
            "Per ognuno: a cosa serve, come si fa <b>col gimbal</b> o <b>a mano</b> (con la difficoltà), cosa mettere sulla Sony e cosa evitare. Quelli che ti piacciono li segni «Da provare».",
            "Nella ripresa, il movimento si sceglie fra questi, e sotto c'è «Come si fa».",
        )),
        Entry("2026-12-20-1", "20 dicembre 2026", "Barra in alto riordinata, tempo senza millesimi", listOf(
            "A schermo intero, in alto a destra: <b>formato</b> in fondo, poi profilo, fps, impostazione di registrazione e tempo. A sinistra batteria, WB, diaframma, ISO e compensazione.",
            "Il tempo di ripresa torna senza i millesimi: ore, minuti e secondi.",
        )),
        Entry("2026-12-16-8", "16 dicembre 2026", "Due linguette al posto di quattro icone", listOf(
            "<b>Linee e mirino</b>: un'icona sola. Toccandola si apre una linguetta dove scegli il mirino e le linee (orizzonte o regola dei terzi).",
            "<b>Contorno e zebra</b>: anche qui un'icona sola, con dentro il contorno, il suo livello e il colore, e la soglia della zebra.",
            "Quello che scegli si vede subito sul video. La linguetta si chiude toccando fuori.",
        )),
        Entry("2026-12-16-7", "16 dicembre 2026", "Effetto contorno", listOf(
            "Con le <b>lenti manuali</b> i bordi di quello che è a fuoco si colorano: gira la ghiera dell'obiettivo finché il contorno sta dove vuoi tu.",
            "Il pulsante <b>Contorno</b> ha tre posizioni: <b>Auto</b> (si vede solo con la messa a fuoco manuale), <b>Sì</b> (sempre) e <b>No</b>.",
            "Accendendolo si apre la ghiera del livello: Basso, Medio o Alto. Il colore (rosso, giallo, blu o bianco) è nelle Impostazioni e nel menu laterale.",
            "Lo calcola l'app dal video: sul file registrato non c'è.",
        )),
        Entry("2026-12-16-6", "16 dicembre 2026", "Esposizione, gamma sul telefono e Impost. registraz.", listOf(
            "Sotto il video c'è la <b>scala dell'esposizione</b>, misurata dalla Sony: 0 è giusta, sotto zero è sottoesposta, sopra zero è sovraesposta. " +
                "A schermo intero sta sopra l'istogramma.",
            "Quella che si chiamava «EV» è la compensazione, un'altra cosa: ora si chiama <b>COMP.</b>",
            "<b>Gamma</b>: accendendola i colori diventano normali anche <b>sul telefono</b>. Zebra e istogramma continuano a misurare il Log, cioè quello che registri.",
            "<b>Impost. registraz.</b>: 200M 4:2:2 10 bit e le altre, quelle che la Sony permette col formato e i fotogrammi scelti.",
        )),
        Entry("2026-12-16-5", "16 dicembre 2026", "Mappa messa a fuoco", listOf(
            "Terzo interruttore accanto a Super 35 e Gamma: <b>Mappa fuoco</b>. Accende la «Mappa messa a fuoco» della Sony: puntini freddi su quello che è " +
                "<b>dietro</b> il fuoco, caldi su quello che è <b>davanti</b>, niente dove è a fuoco.",
            "Con la mappa accesa l'app chiede alla Sony il suo schermo e lo mette sopra il video: si vedono anche le scritte della fotocamera.",
            "Secondo la Sony c'è <b>solo in video</b>, e non con l'ingranditore, con gli adattatori o con obiettivi senza autofocus a rilevamento di fase.",
            "In «Valori» ci sono anche le altre voci di quel menu: durata dell'ingranditore, AF nell'ingranditore e ingrandimento iniziale per le foto.",
        )),
        Entry("2026-12-16-4", "16 dicembre 2026", "Super 35 e assistenza gamma", listOf(
            "Due interruttori nuovi, che cambiano l'impostazione <b>sulla Sony</b>: sotto i valori col telefono dritto, in fondo alla striscia in basso a schermo intero.",
            "<b>Super 35</b>: la ripresa APS-C / S35, che usa solo il centro del sensore. In «Valori» si può mettere anche su Auto.",
            "<b>Assistenza gamma</b>: coi profili S-Log e HLG la Sony fa vedere i colori normali; il file registrato resta com'è.",
            "Si provano anche senza fotocamera: per la gamma scegli prima il profilo PP8.",
        )),
        Entry("2026-12-16-3", "16 dicembre 2026", "Esci, gira e istogramma", listOf(
            "In alto ci sono due pulsanti chiari: <b>Esci</b> a sinistra e <b>Gira</b> a destra, per passare da verticale a orizzontale e ritorno.",
            "Dalla prova si esce con un tocco, e si torna da dove si era partiti.",
            "<b>Mentre registri non si esce</b>: prima va fermata la registrazione.",
            "L'<b>istogramma</b> c'è anche a schermo intero. Si calcola dal video vero: a sinistra lo scuro, a destra il chiaro. Toccandolo si spegne e si " +
                "riaccende, come il suono.",
            "Mentre vedi il video o registri <b>lo schermo resta acceso</b>; si può togliere nelle Impostazioni.",
        )),
        Entry("2026-12-16-2", "16 dicembre 2026", "La fotocamera in verticale, tutta nuova", listOf(
            "Col telefono dritto la Sony sta <b>tutta in una schermata</b>: il tempo, il video largo quanto lo schermo, il pulsante rosso con " +
                "l'<b>istogramma</b> e i livelli del suono accanto, i valori, le icone e lo spazio sulla scheda.",
            "Tocca un valore (ISO, tempo, diaframma…) e giralo sul <b>righello</b>. ISO e bilanciamento del bianco hanno il tasto <b>AUTO</b>.",
            "Anche qui si tocca il video per mettere a fuoco e si ingrandisce con due dita. A schermo intero si va con «Intero», o girando il telefono.",
            "In fondo c'è la barra: <b>Camera</b>, <b>Valori</b> (tutte le impostazioni e gli strumenti), <b>Progetti</b> e <b>Impostazioni</b>. " +
                "Collegata la fotocamera, il video parte da solo; se lo spegni, la volta dopo resta spento.",
        )),
        Entry("2026-12-16-1", "16 dicembre 2026", "I millesimi nel tempo di ripresa", listOf(
            "Mentre registri il tempo mostra anche i <b>millesimi</b>, a schermo intero e nella pagina della Sony.",
            "La fotocamera manda solo i secondi interi: i millesimi li conta il telefono, restando nel secondo che dice la Sony.",
        )),
        Entry("2026-12-15-15", "15 dicembre 2026", "La prova senza fotocamera", listOf(
            "Per vedere l'app senza collegare niente: <b>Prova senza</b> nella pagina iniziale, o «Prova senza fotocamera» nella pagina della Sony.",
            "C'è una fotocamera finta con un video che si muove. La ghiera cambia la luce e i colori, il tocco mette a fuoco il ciak o " +
                "il mare, e funzionano anche lo zoom, la zebra e il pulsante rosso.",
            "Non registra niente. Si esce con «Esci dalla prova», o collegando la fotocamera vera.",
        )),
        Entry("2026-12-15-14", "15 dicembre 2026", "Il livello del suono e la ghiera trasparente", listOf(
            "A schermo intero, con <b>Suono</b> nella striscia in basso, c'è l'indicatore del livello: verde, giallo da −10 e rosso da −3.",
            "Sente il <b>microfono del telefono</b>, non quello della Sony: la fotocamera col cavo non manda il suono. Ciak ascolta e " +
                "basta, non registra niente.",
            "La ghiera e il pannello a sinistra hanno lo sfondo <b>semitrasparente</b>: sotto si continua a vedere il video.",
        )),
        Entry("2026-12-15-13", "15 dicembre 2026", "Lo zoom per mettere a fuoco a mano", listOf(
            "A schermo intero, con la messa a fuoco manuale, <b>tocca un punto per ingrandirlo</b>; un altro tocco torna all'immagine intera.",
            "Si ingrandisce anche <b>con due dita</b>, fino a 8 volte, o con <b>Zoom</b> nella striscia in basso. Col dito si sposta, e il " +
                "riquadro piccolo in alto a destra dice quale parte stai guardando.",
            "Dopo 2× e 4×, se la fotocamera lo permette, c'è lo zoom <b>Sony</b>: usa il suo ingranditore, che dovrebbe essere più nitido. È da provare.",
            "Lo zoom cambia solo quello che vedi, non la registrazione.",
        )),
        Entry("2026-12-15-12", "15 dicembre 2026", "I comandi del video in basso", listOf(
            "A schermo intero linee, mirino, zebra e lente stanno in una <b>striscia in basso</b>, fatta come quella dei valori in " +
                "alto: si toccano per cambiarli.",
            "Linee, mirino e zebra hanno la loro <b>icona</b>, anche nella pagina della Sony.",
            "L'<b>occhio barrato</b> in alto a destra toglie tutto dal video tranne le linee, il mirino e la zebra. A lato restano solo il " +
                "pulsante rosso e l'occhio, che rimette tutto.",
        )),
        Entry("2026-12-15-11", "15 dicembre 2026", "Il fuoco col tocco, corretto", listOf(
            "Prima compariva il riquadro ma la Sony non metteva a fuoco. Ora in foto Ciak fa anche la <b>mezza pressione</b>, e " +
                "se la fotocamera ignora il tocco sposta il suo riquadro della messa a fuoco.",
            "Il riquadro dice com'è andata: azzurro mentre cerca, <b>verde</b> a fuoco, arancio se non ci riesce.",
            "Se l'area di messa a fuoco copre tutta l'immagine, Ciak la mette su Spot. Con «Fuoco sul punto ×» torna quella di prima.",
        )),
        Entry("2026-12-15-10", "15 dicembre 2026", "Impostazioni, scritte più piccole e fuoco col tocco", listOf(
            "Le scritte sono <b>più piccole</b> in tutta l'app. La grandezza si sceglie nelle Impostazioni.",
            "Nel menu dell'omino, e nella pagina della Sony con la rotellina, ci sono le <b>Impostazioni</b>: scritte, tema " +
                "chiaro o scuro, lente anamorfica, linee, mirino, zebra, bordo rosso e vibrazione della ghiera.",
            "Sul video a schermo intero <b>tocca un punto per metterlo a fuoco</b>. La fotocamera deve essere in autofocus. " +
                "È una prima versione: se il fuoco non va dove tocchi, manda il rapporto.",
        )),
        Entry("2026-12-15-9", "15 dicembre 2026", "Ciak in blu", listOf(
            "Tutta l'app passa dal giallo al <b>blu azzurro</b>, anche l'icona. Il rosso resta per la registrazione, e " +
                "l'arancio per la luce del sole.",
            "A schermo intero, in mezzo ai valori, c'è il <b>logo della videocamera</b>: toccalo per aprire il menu di lato. " +
                "Mentre è aperto il logo diventa una ×, che lo chiude.",
            "A schermo intero la <b>ghiera è in verticale</b>, a sinistra: si gira in su e in giù e lascia libero il video.",
            "Orizzonte, Mirino e Zebra sono in colonna a sinistra, al posto dei tre puntini.",
        )),
        Entry("2026-12-15-8", "15 dicembre 2026", "La ghiera per cambiare i valori", listOf(
            "Al posto di − e + c'è una <b>ghiera</b>: tocca un'impostazione e si apre in basso, coi valori in fila e quello " +
                "scelto al centro, in oro.",
            "Girala col dito, lanciala per andare lontano, o tocca un valore per portarlo al centro. A ogni valore c'è " +
                "uno scatto, e la fotocamera cambia appena ti fermi.",
            "Funziona anche sul video a schermo intero: tocca un valore in alto, o una riga del pannello. Per chiuderla " +
                "tocca l'immagine o la ×.",
            "Anche la soglia della zebra si sceglie con la ghiera, che si apre quando la accendi.",
        )),
        Entry("2026-12-15-7", "15 dicembre 2026", "Bordo rosso, linee e zebra", listOf(
            "Mentre la fotocamera registra, tutta la pagina della Sony ha un <b>bordo rosso</b>, anche a schermo intero.",
            "Sul video puoi mettere le <b>linee</b>: una orizzontale e una verticale in mezzo, per l'orizzonte, oppure quelle " +
                "dei terzi. Tocca ancora e spariscono.",
            "Il <b>mirino</b> segna gli angoli dell'inquadratura e il centro. Si toglie con un tocco.",
            "La <b>zebra</b> mette le righe sulle parti troppo chiare. La soglia va dal 60 al 100%: in S-Log3 tienila sul 90, " +
                "perché lì il bianco bruciato non arriva a 100.",
            "Linee, mirino e zebra si vedono solo sul telefono: nella registrazione non ci sono.",
        )),
        Entry("2026-12-15-6", "15 dicembre 2026", "Ciak tutta nuova", listOf(
            "Un aspetto nuovo in tutta l'app: nero da sala, l'<b>oro</b> per quello che si tocca e il <b>rosso</b> solo per la " +
                "registrazione.",
            "Nella pagina iniziale la Sony è in primo piano, e ogni progetto dice quanto manca e quante riprese hai già girato.",
            "La <b>luce di ogni giorno è disegnata</b>: notte, ora blu, ora d'oro e giorno, con le ore sotto.",
            "La pagina della Sony è più corta: video, registrazione e foto in alto, poi le impostazioni con le icone. " +
                "Ultimi cambi, esperimenti e rapporto stanno in <b>Strumenti</b>, in fondo.",
        )),
        Entry("2026-12-15-5", "15 dicembre 2026", "Le informazioni a schermo intero", listOf(
            "Sul video a schermo intero, in alto, ci sono <b>i valori con le icone</b>: Picture Profile, fotogrammi, tempo, " +
                "diaframma, ISO, compensazione, bilanciamento del bianco, formato e batteria. In mezzo il tempo di " +
                "registrazione, rosso mentre registra. Toccando un valore lo cambi.",
            "Scorrendo col dito <b>verso destra</b> si apre un pannello con tutte le altre informazioni; con − e + le " +
                "cambi senza uscire dal video. Scorrendo verso sinistra si chiude.",
            "Il pulsante con l'<b>occhio</b> nasconde tutte le informazioni e lascia solo l'immagine.",
        )),
        Entry("2026-12-15-4", "15 dicembre 2026", "Più spazio nella pagina della Sony", listOf(
            "Modello, versione e collegamento della fotocamera stanno nell'intestazione, al posto del riquadro: il video " +
                "è subito sotto.",
        )),
        Entry("2026-12-15-3", "15 dicembre 2026", "Video a schermo intero e lenti anamorfiche", listOf(
            "Tocca il video, o gira il telefono, per vederlo a <b>schermo intero in orizzontale</b>.",
            "I comandi sono come sulla fotocamera: il <b>tondo rosso</b> avvia la registrazione e, diventato quadrato, la " +
                "ferma; l'altro pulsante accende e spegne il video.",
            "Con le lenti anamorfiche scegli <b>1,33×</b> o <b>1,6×</b> e il video si allarga subito alle proporzioni " +
                "giuste. Cambia solo quello che vedi sul telefono: la registrazione resta com'è.",
        )),
        Entry("2026-12-15-2", "15 dicembre 2026", "Le novità di ogni aggiornamento", listOf(
            "Nel menu dell'omino c'è <b>Novità</b>: cosa è cambiato in ogni aggiornamento, dal più recente. Quando ce n'è " +
                "una da leggere, sull'omino compare il pallino rosso.",
        )),
        Entry("2026-12-15-1", "15 dicembre 2026", "Il video dal vivo", listOf(
            "Con la Sony collegata col cavo in «Remoto PC» c'è la scheda <b>Dal vivo</b>: con <b>Accendi il video</b> vedi " +
                "sul telefono quello che la fotocamera inquadra, anche mentre registra; con <b>Spegni il video</b> si " +
                "chiude. È una prima versione: se l'immagine non arriva, manda il rapporto.",
            "Nella pagina della Sony puoi girare il telefono in orizzontale senza perdere il collegamento.",
        )),
        Entry("2026-12-14-11", "14 dicembre 2026", "Istruzioni del Wi-Fi", listOf(
            "Le istruzioni per collegare la Sony senza cavo usano i nomi del menu italiano della A7 IV, nell'ordine giusto.",
        )),
        Entry("2026-12-14-10", "14 dicembre 2026", "La Sony senza cavo", listOf(
            "La fotocamera si può collegare anche col Wi-Fi: <b>Cerca sul Wi-Fi</b> la trova da sola, oppure scrivi tu " +
                "l'indirizzo. È una prima versione.",
        )),
        Entry("2026-12-14-9", "14 dicembre 2026", "Formato file", listOf(
            "Dal telefono si cambia anche il formato del video: XAVC HS 4K, S 4K, S HD, S-I 4K e S-I HD.",
        )),
        Entry("2026-12-14-8", "14 dicembre 2026", "Aggiornamenti più sicuri", listOf(
            "L'app trova la versione nuova anche quando GitHub limita le richieste.",
        )),
        Entry("2026-12-14-7", "14 dicembre 2026", "Fotogrammi e ISO", listOf(
            "I fotogrammi (da 24p a 120p) si cambiano dal telefono.",
            "In video con l'S-Log3 gli ISO si possono di nuovo cambiare.",
        )),
        Entry("2026-12-14-6", "14 dicembre 2026", "Picture Profile", listOf(
            "Il Picture Profile si vede e si cambia dal telefono, da PP1 a PP11 o spento.",
        )),
        Entry("2026-12-14-5", "14 dicembre 2026", "Ultimi cambi", listOf(
            "La scheda <b>Ultimi cambi</b> mostra cosa cambia quando tocchi un'impostazione sulla fotocamera; con " +
                "<b>Segna cosa stai cambiando</b> ci metti accanto una nota.",
            "Quando tempo o diaframma li decide la fotocamera (modi P, A e S) lo si legge, e − e + non ci sono.",
        )),
        Entry("2026-12-14-4", "14 dicembre 2026", "La ghiera e il REC", listOf(
            "Le impostazioni si cambiano con − e +, o con una ghiera da girare col dito: tocca il valore per aprirla.",
            "Mentre la fotocamera registra si vede «● REC» col tempo e i minuti che restano sulla scheda.",
        )),
        Entry("2026-12-14-3", "14 dicembre 2026", "Più impostazioni dalla Sony", listOf(
            "Ciak legge oltre 300 impostazioni della A7 IV, invece di 25.",
        )),
        Entry("2026-12-14-2", "14 dicembre 2026", "Le impostazioni coi loro nomi", listOf(
            "Bilanciamento del bianco, messa a fuoco, modo ed esposimetro si leggono coi loro nomi.",
            "Diaframma, tempo, ISO e compensazione si cambiano dal telefono. Le foto restano sulla scheda della fotocamera.",
        )),
        Entry("2026-12-14-1", "14 dicembre 2026", "Prima versione", listOf(
            "Progetti coi posti dove girare e la luce di ogni giorno: ora blu, ora d'oro, alba e tramonto, senza internet.",
            "Le riprese da fare, col pulsante <b>Ciak!</b>, e le clip lette dalla Sony che si abbinano da sole.",
            "La Sony A7 IV col cavo USB-C: impostazioni, registrazione e foto dal telefono.",
        )),
    )

    val latest: String get() = ENTRIES.first().id

    private fun prefs(context: Context) = context.getSharedPreferences("novita", Context.MODE_PRIVATE)

    fun seen(context: Context): String = prefs(context).getString("seen", "") ?: ""

    fun unseen(context: Context): Boolean = newer(latest, seen(context))

    /** Se l'id [a] è più recente di [b]: la data, poi il numero come numero («-10» viene dopo «-9»). */
    fun newer(a: String, b: String): Boolean {
        val (da, na) = a.substringBeforeLast('-') to (a.substringAfterLast('-').toIntOrNull() ?: 0)
        val (db, nb) = b.substringBeforeLast('-') to (b.substringAfterLast('-').toIntOrNull() ?: 0)
        return if (da != db) da > db else na > nb
    }

    fun markSeen(context: Context) = prefs(context).edit().putString("seen", latest).apply()
}
