# Ciak

App Android per pianificare le riprese (soprattutto video) e collegarsi alla Sony A7 IV col cavo USB-C.

## Cosa fa

- **Progetti**: un viaggio, un evento, un corto. Ognuno ha un nome, i giorni, il fuso orario delle riprese e le note.
- **Posti**: dove girare. La posizione si prende dal GPS («Dove sono adesso»), dalle coordinate (anche in gradi,
  41°53'24.8"N 12°29'32.0"E) o da un link di Google Maps, anche breve (maps.app.goo.gl). Da Google Maps si può anche
  condividere un posto a Ciak («Condividi» › Ciak).
- **Dove girare a Parigi** (nella pagina del progetto, `Paris`): quattro giornate di posti suggestivi da riprendere a
  mano libera, con la luce giusta, il movimento e un consiglio. Se ne aggiunge uno, una giornata o tutti: diventano
  posti e riprese nei giorni del progetto, senza toccare quello che c'è già. Ogni idea dice con quale lente
  girarla (Sony 16-35 f/4 PZ o Sirui anamorfici 35 e 75 mm), con in cima i consigli per ognuna. Toccando un posto
  (`PlaceActivity`, anche da «Le foto del posto» nella sua pagina) si vedono fino a sei foto da Wikimedia Commons
  (`Photos`), con autore e licenza; la prima volta serve internet, poi restano nella memoria del telefono. Se da
  Commons non ne arriva nessuna, nella stessa pagina si apre la ricerca per immagini di DuckDuckGo.
- **La luce** di ogni giorno in ogni posto, calcolata sul telefono senza internet (formule NOAA, circa un minuto di
  precisione): ora blu (sole da −6° a −4°), ora d'oro (da −4° a +6°), alba e tramonto con la direzione del sole,
  il sole più alto.
- **Riprese**: cosa, dove, quando (giorno e luce, o un'ora precisa), come (inquadratura, movimento, obiettivo,
  fotogrammi, profilo, durata), note. Nel progetto sono in ordine di giorno e di ora (quella della luce se non
  è scritta).
- **Ciak!**: sul posto, quando si gira una ripresa, si tocca «Ciak!». Le clip lette dopo si abbinano da sole alla
  ripresa del ciak battuto subito prima, fino a mezz'ora dopo e con 3 minuti di tolleranza per l'orologio della
  fotocamera (`Matcher`). Una clip si può spostare a mano.
- **Clip**: di ogni clip si legge solo il file XML che la Sony scrive accanto al video
  (`PRIVATE/M4ROOT/CLIP/C0001M01.XML`): ora d'inizio, durata, fotogrammi (anche il rallenty), risoluzione, profilo
  (gamma), obiettivo e fotocamera. Dalla Sony col cavo (in «MTP») o dalla scheda con un lettore (si sceglie la
  cartella). Si tengono solo le clip dei giorni del progetto.
- **La Sony col cavo** (esperimento): il telefono fa da computer (USB host) e parla PTP sull'interfaccia
  «immagini». In «Remoto PC» fa la stretta di mano Sony (SDIOConnect 1, 2, GetExtDeviceInfo, 3), legge tutte le
  impostazioni ogni 2 secondi (batteria, ISO, tempo, diaframma, compensazione, bilanciamento del bianco) e prova a
  far partire e fermare la registrazione (0xD2C8) e a scattare (0xD2C1/0xD2C2). «Accendi il video» fa vedere dal
  vivo quello che la fotocamera inquadra (solo col cavo). In «MTP» legge le clip. Il
  «Rapporto per Claude» dice cosa ha risposto la fotocamera (senza il numero di serie): va mandato per far
  funzionare meglio il collegamento. Quando si collega la Sony, Android propone di aprire Ciak.
- **Preset**: il pulsante sotto il Rec (in verticale e a schermo intero) manda alla Sony più impostazioni insieme
  (profilo, formato, fotogrammi, registrazione, tempo, ISO e altre). Vanno una alla volta in un ordine fisso
  (`Presets.ORDER`): il profilo prima dell'ISO, formato e fotogrammi prima della registrazione. Prima di ognuna si
  rileggono le scelte; «la registrazione più alta» si sceglie fra quelle che restano. Alla fine si rilegge e si dice
  cosa non ha preso. Si salvano dalle impostazioni di adesso, scegliendo quali; c'è già quello di esempio (PP8,
  XAVC S 4K, 25p, registrazione più alta, 1/50, ISO 800).
- **Luci** (`Lights`, `LightsActivity`): una persona (uomo o donna) o un oggetto al centro e le quattro lampade attorno (Aputure LS 60d, AL-MC,
  amaran P60x e PT1c, coi lux dichiarati da chi le fa), da trascinare in pianta; sopra si vede come viene l'immagine, che resta ferma mentre il resto scorre. Nel riquadro «Sfondo» si sceglie la lampada che lo illumina (`LightSet.withBackground`): non serve più per il soggetto e tiene la sua potenza.
  Con AL-MC e PT1c il colore si tocca in uno spettro (`Spectrum`, `SpectrumView`): tinta di lato, più tenue verso il basso
  (`Placed.hue`, `Placed.sat`). La LS 60d ha la lente, da 15° a 45° (`Placed.beam`); la P60x ha la griglia sul softbox (`Placed.grid`, lux stimati) per fare uno spot, e le ombre profonde vanno al nero (`LightMath.toe`). Le lampade puntate sul soggetto sullo sfondo non arrivano
  (`Stage.kept`): lo illumina solo la sua lampada, calcolata punto per punto: un alone gaussiano dietro
  il soggetto (`Stage.wallLux`, `Stage.halo`), largo quanto il fascio; con «Spot sullo sfondo» (`Placed.focus`) si stringe e scurisce più in fretta.
  LS 60d e P60x sono le principali (`Lamp.key`), AL-MC e PT1c le luci d'effetto. L'esposizione automatica si misura solo
  sulla luce del soggetto e non schiarisce oltre ISO 320 (`LightMath.exposure`), così le potenze si vedono per quello che sono, e compensa la potenza solo in parte (`LightMath.seen`). Le
  immagini sono fatte prima in Blender, una per direzione della lampada (`assets/luci`, `tools/luci/stage.py`): `Stage.mix` sceglie
  quali servono e `Lit` le somma in luce vera, ognuna con forza e colore della sua lampada. Una luce grande (softbox) è la
  somma di tante vicine. Dai lux vengono l'esposizione consigliata per la Sony e i consigli (`LightSet.advice`). Con «Donna», «Scegli la modella» mostra gli esempi in 3D di prima (`ModelExamples`, `assets/visi`, `tools/persona/esempi`).
- **Foto coi maestri** (`PhotoActivity`, `PhotoCamera`, `Masters`): la fotocamera del telefono (Camera2) guarda largo e l'app propone
  quale parte tenere secondo la regola di un fotografo (`Master`: terzi, Cartier-Bresson, Adams, Fontana, Ghirri, Kenna, Fan Ho,
  McCurry, Leiter, Basilico per le linee guida, Kertész per la cornice naturale, Capa per riempire l'inquadratura, Gursky per la ripetizione), sempre in 4:3 come il sensore, orizzontale o verticale. Sei volte al secondo `Scene` riduce l'immagine a 96×72 quadretti e ne ricava cosa attira l'occhio, il
  soggetto (un volto, trovato dal telefono, o quello che stacca; o il punto toccato, che viene inseguito), l'orizzonte; ogni maestro
  dà un voto a migliaia di ritagli (`Master.propose`). `Chooser` studia la scena per un
  paio di secondi (media pesata dei pareri, riallineati al movimento della mano), poi decide e tiene la proposta agganciata alla scena: cambia solo se
  esce dall'inquadratura o se un'altra è molto migliore per diversi secondi; dà anche i consigli. Tutto sul telefono, senza internet. «Voglio questa» aggancia la proposta: `Follower` la insegue
  mentre ci si avvicina (ingrandimento, rotazione e spostamento, minimi quadrati su tre misure dell'immagine 160×120, con ricerca se si perde) e
  `Follower.aim` guida finché riempie lo schermo, così si scatta con tutto il sensore e si salva il JPEG originale. `PhotoCamera.sizes` elenca i megapixel che il telefono dà alle app (50 e 200 solo se dichiara il sensore ad altissima risoluzione; il Galaxy S25 Ultra pare fermarsi a 12): se non vanno si torna ai normali. Per averli lo stesso si apre una foto già fatta («Apri una foto», o «Condividi» dalla Galleria): stesse proposte, ritaglio a piena risoluzione (`PhotoActivity.region`). Le foto vanno in Galleria (Pictures/Ciak); dopo si
  provano gli altri maestri sulla stessa foto. `OpenTest` apre la schermata su un Android simulato (Robolectric, solo su GitHub).
- **I grandi fotografi** (`PhotographersActivity`, `Photographers`): una pagina per ogni maestro (chi è, la regola sopra una foto d'esempio, le foto famose, cosa copiare). Le loro foto sono protette: nell'app ci sono solo titoli e ricerca su internet, tranne quelle di Ansel Adams fatte per il governo americano (pubblico dominio). Le immagini in `assets/maestri` hanno autore e licenza in `Photographers.kt`, e si vedono sotto ognuna.
- **Cortometraggi** (`Shorts`, `ShortsActivity`): storie pronte da girare. Ogni corto ha la storia, i fotogrammi disegnati (`assets/corti/<id>`, WebP) con cosa si vede, lente, camera, luce, azione, suono e i passi per girarlo, l'ordine delle riprese per luogo, le impostazioni e il montaggio. `ShortFilm.project` ne fa un progetto (id fisso, si crea una volta sola) con una ripresa per inquadratura. Per aggiungerne uno: un altro `ShortFilm` in `ShortFilm.ALL` e le sue immagini.
- **Telefono di scena** (`Prop`, `PropActivity`, `PropStageActivity`): uno schermo finto da riprendere. Resta nero, poi si accende da solo con l'ora scritta a mano, un messaggio, una foto o solo luce, del colore scelto. Ogni inquadratura di un corto può averne uno pronto (`ShortFilm.Frame.prop`).
- **Menu dell'omino**: aggiornamento dell'app, novità di ogni aggiornamento, idee e richieste da mandare a Claude (Issue su GitHub) o su WhatsApp, link per un altro telefono. Per ogni richiesta si sceglie «Falla da solo» (senza revisione, già scelto) o «Con me» (complessa): nella Issue lo dice una riga sotto il testo. «Controlli automatici» (`Checks`) dice ogni quanto le attività nel cloud guardano le richieste, e le mette in pausa: è una Issue con quel titolo, sempre la stessa, che loro leggono per prima.

I progetti restano sul telefono (`progetti.json` nella memoria privata dell'app).

## La Sony: cosa si sa e cosa no

Sony non pubblica il protocollo per Android: il suo Camera Remote SDK è solo per computer. I codici Sony usati
(operazioni 0x9201–0x9209, impostazioni 0xD2xx) sono quelli di [libgphoto2](https://github.com/gphoto/libgphoto2),
che li usa con la A7 IV. Le Sony più nuove mandano due elenchi di scelte per ogni impostazione: `Ptp.sonyProps` lo
riconosce perché dopo il primo elenco non comincia un'impostazione valida. Provato sulla A7 IV (versione 5.00) il
14/12/2026: la stretta di mano riesce col protocollo 200 e arrivano 25 impostazioni, con un elenco di scelte
solo. Le info estese hanno due elenchi: le impostazioni e quelle che si cambiano «a scatti» come una ghiera
(diaframma, tempo, ISO, compensazione): queste si cambiano a scatti (SetControlDeviceB, +1 o −1), le altre
modificabili scegliendo dall'elenco (SetControlDeviceA). Prima di una foto il salvataggio va su «Solo
fotocamera» (0xD222), così la Sony non aspetta che il telefono prenda la foto. Col protocollo 300 (0x12C,
provato lo stesso giorno) le impostazioni sono 333 e il secondo elenco ha solo i pulsanti: ora è il predefinito,
il 200 resta fra gli «Esperimenti». Il rapporto è corto (passa per WhatsApp): prima le impostazioni note, poi
quelle cambiate fra due letture con l'ora (per scoprire i codici, es. quello che dice «sta registrando»), gli
scambi con l'ora e infine tutte le impostazioni come codice=valore. Provati il 14/12/2026 sulla A7 IV: avvia e
ferma la registrazione (0xD2C8) e la foto funzionano. Dalle impostazioni cambiate durante la prova: 0xD197 passa
da 1 a 2 mentre registra (in «Adesso» diventa «● REC» col tempo), 0xD24A sono i secondi di video che stanno ancora
sulla scheda, 0xD249 le foto (è sceso di 1 allo scatto). Col 300 modo e scatto hanno altri dati nella parte alta
(0x20003 = A), e diaframma, tempo, ISO e compensazione si scelgono dall'elenco della fotocamera
(SetControlDeviceA): toccando l'impostazione si apre in basso la ghiera (`Dial`), che si gira, si lancia o si tocca,
con uno scatto a ogni valore (lo spazio di ogni valore dipende dalla lunghezza della scritta). Il valore parte quando ci
si ferma un attimo, uno alla volta e solo l'ultimo; per poco più di un secondo si mostra quello scelto anche se la
fotocamera dice ancora quello di prima. Col 200 non c'è l'elenco: la ghiera gira senza fine e ogni scatto è +1 o −1. Durante la registrazione 0xD261 conta i secondi: il «● REC» usa quelli.
Il rapporto mette per prime le impostazioni cambiate e gli scambi (incollato si taglia verso i 5000 caratteri) e
si può copiare senza passare da WhatsApp. In P (e auto) diaframma e tempo li decide la
fotocamera (accetta il cambio ma non lo fa), in A il tempo, in S il diaframma: lì la ghiera non si apre. La scheda «Ultimi
cambi» mostra i codici che cambiano mentre si cambia qualcosa sulla fotocamera. Così si è trovato il Picture
Profile: 0xD23F (0 spento, n = PPn); accendendolo la DRO (0xD201) si spegne e con PP8 (S-Log3) l'ISO minimo
(0xD1B6?) va a 800; il Picture Profile si cambia anche dal telefono. I fotogrammi sono in 0xD286 e 0xD0D0 (come
nel Camera Remote SDK: 1 = 120p, 2 = 100p, 3 = 60p, 4 = 50p, 5 = 30p, 6 = 25p, 7 = 24p; la riga «Fotogrammi» usa
quella che si può scrivere); passando da 25p a 50p cambiano anche 0xD241 e 0xD242 (forse l'impostazione di
registrazione). In video con l'S-Log3 gli ISO arrivano con un segno in più (0x10000320 = ISO 800): si confronta
il numero. I fotogrammi si cambiano dal telefono (SetControlDeviceA su 0xD286); a 100p 0xD286 = 2 ma 0xD0D0 = 4,
quindi i fotogrammi veri sono in 0xD286. Il formato file è 0xD241 (8 = XAVC S 4K, 9 = XAVC S HD, 0xB = XAVC HS 4K,
0xE = XAVC S-I 4K, 0xF = XAVC S-I HD; 3 = AVCHD sulla RX100 VII): ogni formato si ricorda i suoi fotogrammi, quindi
cambiandolo cambia anche 0xD286. 0xD242 è l'impostazione di registrazione, 0xD219 dice
se sta ritagliando in Super 35 (2 in 4K a 50p) e si legge soltanto. Si cambiano invece, secondo il «Camera Control PTP 3 Reference» di Sony che
li dà per la A7 IV (da provare), la ripresa APS-C/Super 35, 0xD1C7 (1 no, 2 sì, 3 auto), e l'assistenza gamma, 0xD1FE (1 no, 2 sì; il tipo è
0xD1FF): sono interruttori (`SWITCHES` in `CameraActivity`), e dopo 4 secondi e mezzo si guarda se la fotocamera l'ha fatto.
L'assistenza gamma accesa dal telefono funziona (provato sulla A7 IV), ma cambia solo lo schermo della fotocamera: il video dal vivo resta in Log. Quindi lo
sviluppa l'app (`Gamma.kt`: curve S-Log2, S-Log3 e HLG, gamut Sony → BT.709, alte luci arrotondate fino all'800%), scegliendo dal tipo 0xD1FF o dal
Picture Profile; zebra e istogramma si calcolano prima, sul Log. L'esposizione misurata (il «M.M.» della Sony) è 0xD1B5, in millesimi di stop
(`Exposure.kt`), e col video acceso si rilegge due volte al secondo. 0xD242, «Impost. registraz.», ha i nomi del «Reference» (0x2E = 200M 4:2:2 10 bit,
0x34 = 140M 4:2:2 10 bit, 0x38 = 100M 4:2:0 8 bit, 0x3C = 60M 4:2:0 8 bit…); le scelte le dà la fotocamera e dipendono da formato e fotogrammi.
L'effetto contorno (peaking) lo calcola l'app (`Peaking.kt`): nel «Reference» i codici ci sono (0xE11A acceso, 0xE11B livello, 0xE11C colore), ma non per la
A7 IV. Un punto è nitido se il salto di luce sta quasi tutto in due punti invece che in sei, quindi non dipende dal contrasto. In «Auto» si vede con 0x500A
manuale (1) o DMF (0x8006). Le soglie sono da provare sul video vero, che può essere più morbido di quello finto.
Il terzo è la mappa messa a fuoco, 0xD1B9 (1 no, 2 sì): il codice viene dall'SDK di Sony, il «Reference» non lo elenca, quindi sulla A7 IV è
tutto da provare. Sony la dà solo in video, e non con l'ingranditore, gli adattatori o obiettivi senza rilevamento di fase. Per vederla sul telefono
(anche questo da provare) si chiede lo schermo della fotocamera: 0xD207 = 1, poi l'operazione 0x9238, che secondo il «Reference» dà un PNG
(`Sony.screenImage`, tre volte al secondo; `Overlay` in `Monitor.kt` lo mette sul video). Se non arriva o copre il video l'app lo dice, e il rapporto
scrive perché. Le altre voci di quel menu: 0xD17B durata dell'ingranditore (secondi, 0xFF senza limite), 0xD1BA AF nell'ingranditore, 0xD1BD
ingrandimento iniziale per le foto (in decimi). Da trovare: Creative Look. Per trovarli c'è «Segna cosa stai cambiando» negli «Ultimi cambi»: mette un segno fra i cambi, e il rapporto li
raccoglie per momento («20:11:47 D286 6→4 · D0D0 6→4»), senza i numeri che cambiano da soli (0xD1B5 esposizione
misurata, 0xD218 batteria, 0xD261, 0xD24A, 0xD249, 0xD20C menu).

Il video dal vivo (da provare sulla A7 IV) è fatto come in libgphoto2: l'oggetto PTP 0xFFFFC002 (GetObjectInfo finché
non c'è, poi GetObject) dà ogni volta un JPEG, l'inquadratura di adesso, con davanti un'intestazione che nei primi 4
byte dice dove comincia (`Ptp.jpegStart`). 0x2009 vuol dire che non c'è ancora, 0x200F che lo si è chiesto troppo
presto. I fotogrammi si chiedono uno alla volta sullo stesso filo dei comandi e non vanno fra gli «Scambi»: il
rapporto dice quanti ne sono arrivati, quanti no e perché. In verticale la fotocamera è una schermata sola (`deck` in
`CameraActivity`), sopra la pagina: tempo, video, istogramma (`Histogram.kt`), pulsante, suono, valori, icone, righello (`Dial` con
`ruler`) e scheda; la barra in fondo passa ai valori (la pagina di prima), ai progetti (la fotocamera resta collegata sotto,
FLAG_ACTIVITY_REORDER_TO_FRONT) e alle impostazioni. Con «Gira», o girando il telefono, va a schermo intero in
orizzontale (`pin`: l'orientamento resta quello scelto finché il telefono non è girato allo stesso modo). Mentre registra «Esci», indietro e
«Progetti» chiedono prima di fermare (`stopFirst`), e lo schermo resta acceso (FLAG_KEEP_SCREEN_ON), coi comandi a destra; per le lenti anamorfiche si allarga di 1,33 o 1,6 (`Anamorphic`), solo sul telefono. In alto ci sono i valori con le icone e il tempo di registrazione
(`RecClock`: lo conta il telefono, corretto a ogni lettura coi secondi interi di 0xD261), lo
swipe verso destra, o il logo in mezzo (`LogoButton`, che poi diventa una × per chiudere), apre il pannello con tutte.
Toccando un valore si apre la ghiera, in piedi a sinistra. In basso una striscia uguale ha linee e mirino, contorno e zebra,
lente, zoom e il resto. Le prime due icone aprono una linguetta (`Flap.kt`), qui e in verticale: una riga per voce, quello che si tocca vale subito. Lo zoom serve a mettere a fuoco a mano (`Magnify`): 2× e 4× li fa il telefono ingrandendo il JPEG (con due
dita fino a 8×), poi ci sono quelli dell'ingranditore della Sony, 0xD254 con SetControlDeviceA (64 bit: i decimi di
ingrandimento nei 32 alti, poi il punto su 640 × 480, come in libgphoto2), se li dichiara. Da provare sulla A7 IV: se l'immagine dal
vivo arriva ingrandita, e se funziona mentre registra. In manuale (0x500A = 1) un tocco ingrandisce invece di mettere a fuoco.
Senza fotocamera c'è la prova (`Demo.kt`): `DemoCamera` è un `PtpLink` che risponde come la A7 IV col protocollo 300
(impostazioni, pulsanti, immagine dal vivo disegnata da `DemoScene`), quindi gira il codice vero; non prova però che la Sony vera faccia lo stesso.
Il livello del suono (`Sound.kt`) è quello del microfono del telefono, che si ascolta e non si registra: un comando che dia il livello
della Sony non si conosce (forse nell'immagine delle scritte sullo schermo, 0x9238, che sulla A7 IV è da verificare: il rapporto dice se c'è). L'occhio nasconde tutto, anche la colonna a destra, così l'immagine è larga quanto lo schermo (utile con la lente 1,6×): restano linee, mirino, zebra, l'esposizione misurata, il pulsante rosso in basso e l'occhio in alto a destra.
Un tocco sull'immagine mette a fuoco lì: SetControlDeviceB con 0xD2E4 (il tocco a distanza, che si annulla con 0xD2E5) o
0xD2DC (la posizione del riquadro AF, come in libgphoto2). Provato sulla A7 IV il 15/12/2026: a 0xD2E4 risponde OK ma in
foto non fa niente. Quindi (come ha trovato [RawLab](https://github.com/dancancer/RawLab/pull/602) sulla α7C II) si usa solo se 0xD284 vale 1, si
guarda che 0xD285 diventi 1, e se no si va con 0xD2DC, che vuole un'area (0xD22C) che si sposta: se è ampia o al centro si
mette Spot e poi si rimette. In foto serve la mezza pressione (0xD2C1), tenuta finché 0xD213 dice 2 o 6 (a fuoco) o 3 (no), al
massimo due secondi. Da riprovare sulla A7 IV: il rapporto scrive ogni tocco passo per passo («Fuoco col tocco»);
il punto è x nei 16 bit alti e y nei bassi, su una griglia di 640 × 480. Sopra l'immagine ci sono le linee
(`Lines`: orizzonte o terzi), il mirino e la zebra (`Zebra`, calcolata su ogni JPEG: 255 = 100%), solo sul telefono;
mentre registra tutta la pagina ha il bordo rosso (`RecFrame`).

Senza cavo: con «Remoto PC» col collegamento Wi-Fi la Sony parla PTP/IP (CIPA DC-005) sulla porta 15740, due
collegamenti TCP (comandi ed eventi), con gli stessi comandi del cavo. Ciak si presenta col nome «Ciak» e un codice di
16 byte sempre uguale (salvato), così l'accoppiamento vale anche le volte dopo. La fotocamera si cerca all'ultimo
indirizzo, a 192.168.122.1 (Wi-Fi Direct) e poi su tutte le reti del telefono (Wi-Fi o hotspot); una rete Wi-Fi senza
internet si usa col suo `socketFactory`, se no Android manderebbe tutto sui dati. L'«Autenticazione accesso» della
Sony (SSH, dal firmware 2.00) non è ancora fatta: va spenta, e col punto di accesso serve allora l'«Accoppiamento».
Sulla A7 IV il menu è Rete › Cnct./Remote Sht. › Remote Shoot Function (Remote Shooting, Pairing, Wi-Fi Direct Info.)
e Rete › Network Option › Access Authen. Settings. Da provare.

I movimenti di ripresa sono una sezione a parte, dalla pagina iniziale e dalla ripresa, divisa nelle parti classiche
(`Part`: panoramiche, carrellate, verticali e aerei, camera a mano e gimbal, ottici). In cima all'elenco «Cerca un
movimento» (`Moves.search`) lascia, mentre si scrive, solo quelli che corrispondono nel nome, nella riga in italiano o
negli altri nomi, fra tutti e senza contare i filtri. `Moves` li elenca con le istruzioni
col gimbal e a mano, e per il disegno una scena in metri (soggetto, persone, alberi, case, un paese, montagne, nuvole,
erba) con la posa della Sony da 0 a 1: posizione, direzione, inclinazione e rollio, più la focale (`zoom`, per zoom e
dolly zoom), il mosso (`blur`) e il tremolio a mano (`shake`). `MoveView` la disegna dall'alto, di lato o da dietro
(`Diagram`, il rollio per dutch e vortex) e come la vede l'obiettivo, con la prospettiva vera (`Sight`: 36 mm di
sensore, 16:9), il sole e le ombre, la foschia con la distanza e lo sfocato calcolato da focale, diaframma e fuoco.
Il prato è una texture di rumore (fatta dall'app, senza immagini) stesa sul terreno con una matrice prospettica
(`setPolyToPoly` da quattro punti per terra), due volte a scale diverse; case, muri e colonne sono solidi convessi
(`Basis`, `box`, `house`): si disegnano le facce rivolte alla camera, tagliate davanti all'obiettivo, illuminate col
sole, e l'ombra è il contorno convesso dei vertici proiettati per terra lungo il sole. Le case sono moderne, di tre tipi
(`Thing.House`: palazzo coi negozi al piano terra, palazzina coi balconi di vetro, casa con l'attico); i negozi hanno
vetrine, tende e insegne (`Moves.shops`, `shopfronts`, `awnings`). I pezzi di una facciata dello stesso colore si disegnano
insieme (`facade`), con meno dettagli da lontano. In fondo c'è il monumento (`Moves.monument`, un arco di trionfo), con la vista libera davanti
(`open`). Attorno al prato c'è
un giro di strade con le case in fila, e nel prato un sentiero (`Roads.kt`). Una strada (`Road`) segue una linea curva misurata
in metri (`Track`) e ha i suoi difetti (`flaws`: toppe, crepe, macchie, tombini, sempre negli stessi posti), i bordi irregolari
(`band`) e le righe consumate; `Moves.bend` piega il paese: si progetta dritto, poi strade, case, lampioni e viali passano di
lì, e in mezzo al prato non cambia niente. `MoveView.streets` le disegna a strati (marciapiedi, asfalto, difetti, righe, grana). Le
auto e gli autobus (`Moves.traffic`) e i passanti (`Moves.passers`) girano su percorsi chiusi (`Track`), col tempo della scena
e non col movimento, così nessuno compare o sparisce; il test `streets` controlla che non vadano addosso alla camera o al
soggetto. In ogni corsia un autobus (`Route`, in `Vehicles.kt`) frena, sta fermo con le porte aperte alle fermate (`Moves.STOPS`:
pensilina, palina e riquadro giallo) e riparte; le auto dietro rifanno la sua strada in ritardo, così si mettono in coda (test
`buses`). Sotto le pensiline c'è gente che aspetta (`Moves.waiting`: ferma, con l'immagine del passo a piedi vicini), nel
parco cani e gatti, e qualche cane va a spasso coi passanti (`Moves.pets`, `MoveView.pet`: tratti tondi fra punti veri; fermi
solo dove non stanno fra camera e soggetto). Le case in più file, fino ai palazzi in fondo, i muri un po' consumati
(`wear`), le scritte e i murales (`Moves.tag`, `Moves.mural`, dalla posizione: sempre gli stessi; test `lived`). Le auto sono berline, due volumi e SUV (`CarShape`).
**Giorno, Alba, Tramonto o Notte** (`Daylight`, scelto sotto il disegno, in `MovePrefs`): da dove viene il sole, i colori di cielo,
aria, nuvole e ombre, un filtro caldo su tutto e il bagliore nell'obiettivo (`grade`); col sole basso le ombre si allungano.
All'alba, al tramonto e di notte (con luna e stelle) la città è accesa (`Night`): lampioni in strada, nel parco e davanti al
monumento, col loro cerchio di luce per terra, finestre e vetrine, fari e fanali, il monumento illuminato. Il colore dell'ora
si dà a ogni cosa mentre la si disegna, così le luci restano chiare e quello che sta davanti le copre. In ogni movimento
si sceglie la lente (`MovePrefs.squeeze`, solo nei disegni: 16:9, 1,33× in 2,37:1, 1,6× in 2,84:1; `MoveView.squeeze`): l'anamorfica tiene
l'altezza e allarga il campo di lato. Il video va da un bordo all'altro dello schermo, o a schermo intero (`MoveFullActivity`). Con l'anamorfica parte la riga azzurra orizzontale (`streaks`) solo quando una luce forte entra nell'obiettivo: un lampione
vicino (`Night.nearLamp`), un faro che lo guarda (`Night.beam`) o il sole basso. Cespugli e nuvole sono immagini fatte dall'app come le chiome (`Trees`).
Gli alberi sono di sei tipi (`Thing.Tree`): tronco e rami in 3D (`trunk`) e la chioma, un'immagine fatta
dall'app foglia per foglia una volta sola, a parte (`Trees`), con le copie già sfocate per il fuori fuoco. Vicino alla
camera `tree` sceglie solo quelli stretti o con la chioma alta, che non coprono il soggetto. Le persone sono immagini vere
(`People`, `assets/persona`): una persona 3D di MakeHuman (risorse CC0) fatta in Blender, ferma, che cammina (72 immagini
per ciclo di due passi) e che corre (24), col passo più corto quando parte e quando arriva (la camminata in 20 gradini, la
corsa in 10). Il passo è in `tools/persona/gait.py`: la camminata parte dai piedi, con quello a terra piantato, e ginocchia,
anche, bacino, schiena e braccia seguono; quanti metri fa un ciclo sta lì (`STRIDE`) e in `People.stride`, e devono
andare insieme. La Snorricam ha la camera legata al corpo: chi la porta, a metà strada, fa un giro su sé stesso (la camera
con lui, e il sole entra nel quadro col suo riflesso, `flare`), e cammina senza fermarsi per otto cicli di passi
esatti (`snorriWalker`), la camera sta vicina al viso e un po' più in basso (guarda in su), segue il su e giù del busto
e a ogni passo sobbalza attorno al viso; per le immagini della persona conta quanto è grande il viso, non la vita che
resta quasi fuori dal quadro. Non da tutti i lati, ma lungo i percorsi che la camera fa nei movimenti (`People.needed`), ogni
2° attorno e ogni 3° in altezza, e ognuna grande quanto la si vede (`People.Tier`): così sono fitte senza pesare. **Se
cambia un movimento con una persona, il test `peopleImages` dice che mancano immagini** e ne scrive gli elenchi in
`app/build/persona`: `tools/persona/make.sh` fa solo quelle che mancano. I passanti (`People.PASSERS`, gruppi `p`, `q`, `v`) sono piccoli e lontani:
hanno una griglia fissa di viste (`People.passerViews`), che non dipende dai movimenti. Il soggetto può essere l'uomo o una donna
(`People.Model`, si sceglie nel movimento in «Chi c'è davanti»; la scelta vale anche in «Luci» e viceversa): la donna ha gli occhi
alla stessa altezza e le stesse viste, nei gruppi `wm`, `wl`, `wn`, `wf`, `we`. Viene dalle foto fatte con l'AI dal proprietario,
qui e in «Luci» (`assets/luci/donna`, `tools/luci/foto`), e così l'uomo (`m`, `l`, `n`, `f`, `e`, `r` e `assets/luci/persona`,
`tools/persona/foto/uomo`; in «Luci» le immagini di tutti e due si ripassano con `tools/luci/correggi.py`, che toglie la luce
della strada rimasta nelle foto): non la fa Blender ma `tools/persona/foto` (vedi `LEGGIMI.md`), che veste
con le foto un corpo in ogni posa; la corsa di fianco ha le braccia rifatte dopo (`corsa.py`). Al soggetto donna il disegno
muove i capelli col vento, di più mentre cammina o corre (`People.breeze`, `MoveView.drawPerson`: l'immagine stesa su una
rete, col viso fermo). Nei movimenti che la vedono sempre ferma e di fronte (`People.frontal`, per esempio
lo «Zoom nell'occhio») è invece la foto intera ritagliata (`assets/persona/wr`, `r` per l'uomo), nella stessa misura del viso e dell'occhio
(`wf`, `we`; `f`, `e`), che si vedono solo sopra quella. Nello «Zoom nell'occhio», a camera ferma sull'occhio, c'è il battito di ciglia
(`People.blink`, `MoveView.eyelid`): sopra `we` (o `e` per l'uomo) si disegnano i pezzi con la palpebra che scende, fatti
prima da `tools/persona/battito.py`; se il test dice che mancano sue immagini, si aggiungono all'indice e si rifà con `fai.py`. `person` sceglie la posa dal passo (`People.Gait`)
e una sola immagine, la più vicina (`People.nearest`: due sfumate fanno braccia e gambe doppie), più il viso e l'occhio di
fronte da vicinissimo. Le immagini sono senza prospettiva: `spriteMatrix` la stende
perché tre punti (`People.at`: due sull'asse del corpo attorno alla parte che la camera ha davanti, uno di fianco; da
lontano dai piedi alla testa, da vicino stretti attorno al viso) cadano dove li vede la camera, così da vicino e
dall'alto ha l'altezza giusta e nella Snorricam non si piega (il punto di fianco va a livello con gli altri due,
`People.level`, se no guardando molto in su, come nel Vortex, viene storta); nel mosso (`blur`) la scia è la media di sette istanti,
con le persone sempre nell'immagine scelta da adesso; gli occhi stanno a `People.EYE`. Le immagini si aprono a parte
(`Sprites.load`), 0,4 secondi prima che servano (`prepare`), a metà grandezza se si vedono piccole. La sfoca disegnandola
piccola e ingrandendola, e le dà il colore dell'aria. Tutto il fotogramma usa l'ora dello schermo (`now`, `clock`), non
quella in cui si disegna, così il movimento è uniforme; il vento (`wind`) attraversa la scena e muove erba, piante,
cespugli e chiome, le nuvole scorrono, e quello che dipende dalla distanza o dalla velocità (ciuffi, mattoni, sfocato, scia del mosso, chiome attraversate, passo della camera)
compare piano invece che di colpo. Sopra, una grana leggera;
la ripete, si ferma toccandola e si trascina di lato. «Col gimbal / A mano / Col drone» è una preferenza (`MovePrefs`, `Rig`):
col drone l'elenco mostra solo i movimenti che col drone si fanno. In `MoveNotes` ci sono il modo col drone di ognuno, quelli
che si fanno solo col drone, e le indicazioni per prepararlo: la riga in scaletta (taglio, angolazione, movimento, ottica,
durata, consiglio), come scriverlo in sceneggiatura e disegnarlo nello storyboard, con cosa si abbina. In `Films` i film dove vederlo:
la scena, cosa guardare e due link, alla scena su YouTube e ai fotogrammi su Google Immagini (nell'app non ci sono).
Ogni movimento dice anche per cosa va bene (`Subject`: persona ferma, persona che si muove, oggetto o monumento, mezzo
in movimento, posto), e l'elenco si filtra con «Cosa riprendi» (`MovePrefs.subject`).
La **guida al drone** (`Flights`, `DroneActivity`, per il DJI Mini 5 Pro col DJI RC 2) ha ogni volo coi comandi: `Sticks` dice
dove stanno levette e rotelle (modalità 2), `Course` da dove si parte e per quanti secondi. `Flown` ne calcola il volo istante per
istante: da lì vengono le mani sul radiocomando (`RcView`), quello che si vede nel suo schermo, il percorso e i passi scritti
(`Flight.todo`), così non si contraddicono. `RcView` serve anche alla «prima ripresa» un passo alla volta e alla legenda dei comandi
(`Rc`, `Still`). C'è anche l'Hyperlapse coi Waypoint, col percorso scelto punto per punto. Il test `flights` controlla che nessun volo passi dentro alberi, case o muri. `Flights.of` dà i comandi alla pagina
di ogni movimento, con «Col drone»: lì le mani, i passi e i consigli stanno nella pagina stessa. Fra i movimenti e la guida non ci
sono rimandi, per non perdersi fra pagine una dentro l'altra: la guida si apre solo dalla cima dei Movimenti. I nomi, i comandi dell'RC 2 e l'avvio delle
modalità automatiche vengono dal manuale DJI.

La stella in alto nella pagina di un movimento lo mette fra i preferiti (`MovePrefs.favorites`), in cima all'elenco. I filtri dell'elenco sono riquadri squadrati (`Ui.tiles`, lo stile di tutti i pulsanti dell'app: `Ui.square`, `Ui.caps`, `Ui.paintTile`): «Come riprendi» ha anche «Tutti» (`MovePrefs.listRig` null), che mostra la difficoltà col gimbal, a mano e col drone in ogni riga.
Ogni movimento ha anche gli altri nomi con cui si trova (`also`, «Dolly in», «Truck shot»…) e le cose che si muovono
oltre al soggetto (`crowd`: la seconda persona del walk and talk, le nuvole dell'iperlapse, l'auto che arriva).
L'iperlapse è fatto di foto (`Move.photos`): camera, nuvole, passanti, auto e vento cambiano solo da una foto all'altra
(`Moves.photo`), e il monumento sta sempre al centro. Ogni foto ha 1 secondo di scatto (`Move.exposure`) e ne passano
2,5 fra una e l'altra: passanti e auto si disegnano in 12 istanti leggeri (`Moves.instants`), così vengono mossi. Vale
anche per il volo Hyperlapse della guida al drone.
Le auto (`CAR`) sono solidi come le case; la strada (`ROAD`) ha dentro la sua `Road`.
Le persone (`person`) camminano come quelle vere: il bacino gira, si inclina e sale e scende, le spalle vanno al
contrario, il peso passa da un piede all'altro. La velocità vera (`People.Gaits`) decide se si cammina o si corre e quanto è
ampio il passo; i passi fatti sono la strada divisa per quell'ampiezza, così i piedi non scivolano neanche alla partenza e
all'arrivo (test `people`, che controlla anche che nessuno cammini a più di 145 passi al minuto).

Prossimi passi possibili: la registrazione col «Ciak!», il video dal vivo anche col Wi-Fi.

## Cosa sta dove

| File | Cosa |
|---|---|
| `Model.kt` | progetto, posto, ripresa, clip, luce; date e fusi orari |
| `Paris.kt` | le idee di dove girare a Parigi, in 4 giorni (senza Android, nei test) |
| `Sun.kt` | posizione del sole, alba, tramonto, ora d'oro e ora blu |
| `Coords.kt`, `Where.kt` | coordinate e link di Google Maps; «Dove sono adesso» |
| `Clips.kt` | il file XML delle clip Sony e l'abbinamento ai ciak |
| `Ptp.kt` | i pacchetti PTP e le impostazioni Sony (senza Android, nei test) |
| `Link.kt`, `UsbCamera.kt`, `WifiCamera.kt` | il filo con la fotocamera: cavo USB o Wi-Fi (PTP/IP) |
| `Sony.kt` | la sessione con la Sony |
| `SettingsActivity.kt` | le Impostazioni di Ciak e l'aspetto (grandezza delle scritte, tema) di tutte le schermate |
| `Monitor.kt` | il video dal vivo con la lente anamorfica, le linee, il mirino e la zebra; il pulsante e il bordo rossi |
| `Moves.kt` | i movimenti di ripresa (catalogo, istruzioni) e la scena 3D dei disegni (senza Android, nei test) |
| `MovesActivity.kt` | le pagine dei movimenti e il disegno che si muove (`MoveView`) |
| `People.kt` | le persone dei disegni: l'indice delle immagini in `assets/persona` e la scelta di quella giusta |
| `tools/persona/` | gli script di Blender che fanno le immagini delle persone (`make.sh`) |
| `tools/luci/` | lo script di Blender che fa le immagini della sezione «Luci» (serve `subject.blend`, di `tools/persona/make.sh`); `foto/` fa quelle della donna da una foto, senza Blender |
| `Films.kt` | i film dove si vede ogni movimento: la scena, cosa guardare, i link a YouTube e a Google Immagini |
| `Presets.kt` | i preset: più impostazioni della Sony con un tocco, l'ordine in cui vanno, il salvataggio |
| `Flap.kt` | la linguetta sopra un'icona, con le voci da scegliere |
| `*Activity.kt` | le schermate |
| `Ui.kt`, `Rows.kt` | i mattoni delle schermate (gli stessi di Viaggi) |
| `Updater.kt` | l'aggiornamento dalle release di GitHub |
| `LightBar.kt` | la luce di un giorno disegnata |
| `News.kt` | le Novità, cosa porta ogni aggiornamento |

## Costruzione e aggiornamenti

GitHub Actions (`.github/workflows/android.yml`) prova e costruisce l'app e su `main` la pubblica come release
`ciak-N` («Ciak 1.N», `ciak.apk`). L'app si aggiorna da lì (il repository deve essere pubblico). Segreti del
repository: `ANDROID_KEYSTORE` (la chiave `ciak.p12` in base64) e `ANDROID_KEYSTORE_PASSWORD`. Senza, l'app si
costruisce lo stesso (scaricabile dagli artifact del giro) ma non si pubblica.

Le **Novità** stanno nell'app (`News.kt`): **a ogni modifica se ne aggiunge una in cima**, con id più grande
(`AAAA-MM-GG-n`), scritta per chi usa l'app; quelle non lette accendono il pallino sull'omino finché non si apre
Menu › Novità.

## Crediti

Comandi Sony dal lavoro di [libgphoto2](https://github.com/gphoto/libgphoto2) (LGPL; qui nessun codice copiato,
solo i numeri dei comandi); formule del sole della [NOAA](https://gml.noaa.gov/grad/solcalc/calcdetails.html).
