# Esempi di modella

Il proprietario ha mostrato due immagini e vuole una donna 3D il più possibile uguale a quelle. Sono immagini fatte con l'AI (lo ha
detto lui): `riferimento_A.jpg` e `riferimento_B.jpg`, qui accanto, e descritte sotto. Gli esempi fatti finora («7», «8», «9» in `ragazze.py`) NON gli sono
piaciuti: viso rigido e un po' da manichino, testa piatta in cima, capelli a blocchi, spalle larghe, colletto spesso.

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
