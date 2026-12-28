# Esempi di modella

Il proprietario ha mostrato due immagini e vuole una donna 3D il più possibile uguale a quelle. Sono immagini fatte con l'AI (lo ha
detto lui): `riferimento_A.jpg` e `riferimento_B.jpg`, qui accanto, e descritte sotto. Gli esempi fatti finora («7», «8», «9» in `ragazze.py`) NON gli sono
piaciuti: viso rigido e un po' da manichino, testa piatta in cima, capelli a blocchi, spalle larghe, colletto spesso.

La cartella `data/` e i due riferimenti non stanno su `main`: restano sul ramo `esempi-modella`
(`git checkout origin/esempi-modella -- tools/persona/esempi/data tools/persona/esempi/riferimento_A.jpg tools/persona/esempi/riferimento_B.jpg`).

## Come si fanno adesso (A1, A2, B1, B2, in `app/src/main/assets/visi`)

Servono bpy e MPFB (sotto) con anche `scipy` e `pillow`, e per i punti del viso un secondo ambiente Python con
`ai-edge-litert`, `opencv-python-headless` e `numpy`. Il modello `face_landmark.tflite` (468 punti) sta dentro il pacchetto
macOS di `mediapipe` 0.10.21 su PyPI: è uno zip, si prende `mediapipe/modules/face_landmark/face_landmark.tflite`.

    export PUNTI=<secondo ambiente>/bin/python MODELLO=<cartella>/face_landmark.tflite W=<cartella di lavoro>
    for r in A B1 B2; do python ../linux/bl.py - volto.py $r $W; done          # circa un minuto l'uno
    LISCIA=0 ALTO=1485 python ../linux/bl.py $W/A.blend scena.py A1 $W          # A1 e A2 da A.blend, B1 e B2 dai loro
    python monta.py ../../../app/src/main/assets/visi/A1.webp $W/A1_0.png $W/A1_30.png

(ogni vista a questa misura circa 4 minuti su 4 processori; per provare: `ALTO=720 CAMPIONI=24`; `--rif immagine`
in `monta.py` mette accanto il riferimento).

- `volto.py`: la testa di MakeHuman piegata finché i suoi punti cadono su quelli del riferimento (circa 1 mm), il viso del
  riferimento proiettato sulla pelle e sugli occhi, un nastro dietro la fessura delle labbra.
- `maglia.py`: la maglia fatta dal corpo, con le coste, lo scollo coprente e il colletto sottile.
- `chioma.py`: i capelli ricalcati sui riferimenti (per ogni lato, il bordo verso il viso e quello di fuori, in pixel),
  a grandi ciocche a S, con la calotta che segue il cranio. `scena.py`: luce da finestra e inquadratura del riferimento.

**Scelta: la B1**, che ora è la donna dell'app: `../b1.py` la mette su uno scheletro e le rifà i capelli tutto attorno.

Gli esempi sono buoni di fronte e fin verso i tre quarti; di profilo e da dietro il viso proiettato e i capelli non sono fatti, e
per le immagini dell'app (`w*`, `luci/donna`, tutto il giro) andranno completati.

## Il metodo di prima (le ragazze «1»–«9», scartate)

`data/`: risorse di MakeHuman (CC0) da copiare in `~/.config/blender/4.5/extensions/.user/user_default/mpfb/data`.
Per avere bpy e MPFB su Linux: i primi due passi in cima a `../linux/conv.py`. Da questa cartella:

    export CHI=7
    python ../linux/bl.py - build.py $PWD/r7.blend male_casualsuit02 shoes01 fili young_caucasian_female woman subject
    CHIARO=1 RES=720 python ../linux/bl.py $PWD/r7.blend shot.py $PWD/r7f.png 0 .46 stand 40      # -28 al posto di 0: di tre quarti

(una ragazza: circa un minuto di costruzione, poi le foto). `ragazze.py`: le ricette (forme del viso, colori, taglio);
`donna.py`: capelli filo per filo (`comb`, `drape`, `wave`), pelle (`makeup`, `glow`), maglia (`cream`).

## A — la prima immagine
Ragazza sui 25 anni, viso ovale morbido con guance piene, mento piccolo e arrotondato. Sorriso vero a bocca chiusa: angoli
ben in su, guance sollevate, occhi un po' socchiusi dal sorriso. Pelle chiara e rosata, guance e naso arrossati, lentiggini
fini su naso e guance. Occhi verde-nocciola chiari, non spalancati. Sopracciglia scure, piene, quasi dritte, con un arco
leggero. Naso dritto con la punta un po' tonda. Labbra rosa naturali, medie. Capelli lunghi fino al petto, castano medio con
riflessi ramati e miele dalla metà in giù, riga quasi in mezzo; aderenti e lisci in cima (la testa è tonda, non piatta), poi
onde larghe e morbide in grandi ciocche a S, che si allargano ai lati del viso e scendono davanti alle spalle. Maglione panna
a coste grosse, girocollo sottile, spalle morbide. Luce del giorno morbida da finestra, sfondo bianco caldo.

## B — la seconda immagine (stessa ragazza con tre lunghezze: alle spalle, poco sotto, al petto)
Ragazza sui 25 anni, viso ovale con zigomi alti e mandibola definita ma femminile. Testa un po' inclinata. Pelle dorata,
abbronzata, luminosa, con poche lentiggini. Occhi verde-nocciola a mandorla, palpebre rilassate, ciglia scure. Sopracciglia
castano scuro, folte, ben disegnate, angolo esterno un po' alto. Naso dritto e fine. Labbra piene rosa-malva, mezzo sorriso.
Capelli castano scurissimo con riflessi cioccolato, riga appena di lato, volume alla radice; i ciuffi davanti si aprono dalla
fronte e curvano attorno agli zigomi, punte mosse. Piccole perle alle orecchie, che si vedono. Maglia bianca attillata a
maniche lunghe. Luce calda e morbida, sfondo chiaro.
