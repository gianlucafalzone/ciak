# L'uomo, dalle foto

Come la donna (vedi `../LEGGIMI.md`), con le foto dell'uomo (fatte con l'AI dal proprietario) in `uomo/src/`.

- 24 la figura intera di fronte, 32 il mezzo busto, 33 il viso, 22 e 23 l'occhio (la 33 fa da ponte)
- 25–31 e 37 i mezzi busti girati, 34 e 35 le figure intere girate (ogni foto ha due metà: `s` sinistra, `d` destra)

Le cartelle attese sono `uomo/` e `corpo/`, una accanto all'altra, più `foto/lib` con le librerie. Nell'ordine:

1. in `uomo/`: `rit.py`, `int.py`, `int2.py <n>` (i ritagli), `reg.py` (l'occhio sul viso), `avv.py` (da lontano a vicinissimo)
2. in `uomo/`: `python foto_uomo.py - <uscita>` fa le 182 immagini di «Luci» (`assets/luci/persona`); poi, una volta sola,
   `python tools/luci/correggi.py <uscita>` (colore della pelle e ombre; vale anche per `tools/luci/foto/foto.py`, la donna)
3. in `corpo/`: `scheletro.py -- pose.txt corpo.npz` da Blender con MPFB (vedi `tools/persona/make.sh`; usa `gait.py`)
4. in `corpo/`: `s2d.py`, `adatta.py`, `fronte2.py`, poi `corri.sh` (`modello.py`, `flusso.py` e il foglio di prova)
5. in `corpo/`: `fai.py <uscita> m|l|n 80 <parte> <parti>` (`PERSONA` = `assets/persona`, legge da lì l'elenco delle viste e scrive un
   pezzo di indice `<gruppo>.<parte>.part`) e `viso.py <uscita>` per `r`, `f`, `e`; `contatti.py` mostra un foglio di controllo
6. `tools/persona/battito.py` per la palpebra, se cambia `e`

Quello che le foto non mostrano (il cappotto sotto la vita visto da dietro, il dietro delle gambe) lo fa il modello col colore e la
trama delle foto: i colori dei tessuti hanno un tono solo, deciso dal modello, e dalle foto viene solo il dettaglio.
