# La donna dei movimenti, dalle foto

Le foto (fatte con l'AI dal proprietario) stanno in `src/`: 16 da dietro, 17 a 120°, 18 a 90°, 19 a 55°, 20 a 35°, 21 a 15°
(sinistra | destra), `occhio.jpg`; quelle di fronte sono `busto.jpg` e `intera.jpg` in `tools/luci/foto`.

Un corpo di MakeHuman messo nella posa di ogni foto fa da sagoma: i colori vengono tutti dalle foto, mescolate secondo il lato
da cui si guarda. Così la stessa persona gira, cammina e corre senza passare da Cycles: tutte le immagini in pochi minuti.

Python 3 con numpy, scipy, opencv, pillow, moderngl, onnxruntime, pymatting (nelle cartelle `lib`), in quest'ordine:

1. `intere.py`: ritaglia le foto (`foto/vNN.npz`); la foto del viso e il mezzo busto li ritaglia `tools/luci/foto/ritaglia.py`
2. `scheletro.py` (da Blender con MPFB, vedi `tools/persona/make.sh`; usa `gait.py`): corpo, pesi e ossa in ogni posa di `pose.txt`
3. `scheletri2d.py`, `adatta.py`: i punti del corpo su ogni foto e la posa del corpo in ogni foto
4. `modello.py`, `fronte2.py`, `flusso.py`: vestito e capelli dalle sagome, poi ogni foto portata a combaciare
5. `fai.py <uscita> wm|wl|wn 80 <parte> <parti>` (`PERSONA` = `assets/persona`) e `viso.py <uscita>` per viso e occhio (`avvicina.py`)

6. `corsa.py <assets/persona>` (Issue 39), **dopo** `fai.py wm`: la corsa di fianco con le braccia piegate che oscillano e il busto
   inclinato; lavora una volta sola sulle immagini appena uscite da `fai.py` (rilanciandolo su quelle già fatte le rovina)

`fai.py` rifà le viste elencate negli indici che ci sono già; `prova.py` mostra un foglio con qualche lato e qualche passo.
Al passo i capelli si muovono un po' (`soffio` in `resa.py`); il vento vero lo aggiunge l'app mentre disegna
(`People.breeze`). Le cartelle attese sono `foto/` e `corpo/`, una accanto all'altra.

## Di fronte: `wr`, `wf`, `we` (Issue 38)

`wr` è la foto intera (`tools/luci/foto/intera.jpg`) ritagliata, con sopra la testa di `wf`; serve nei movimenti che
la vedono sempre di fronte. `wr`, `wf` e `we` sono nella stessa misura: **610 pixel della foto intera per metro**, occhi a
1,7107 m, foto non ruotata, l'iride di `we` a x = 0,029 m. `viso.py` misura invece sulla distanza fra gli occhi (0,066 m),
che rimpiccioliva il viso di un quinto rispetto al corpo e raddrizzava la testa: rifacendo `wf` e `we` con quello, vanno
riportati a questa misura, se no lo zoom sull'occhio torna a sdoppiare viso e capelli.

## Il battito di ciglia (Issue 40)

`python3 tools/persona/battito.py app/src/main/assets/persona` (dalla cartella del repository) rifà, da `we` e da `e`, i
pezzi `blink1`…`blink10` e gli indici `we_blink.txt` ed `e_blink.txt`. Va rilanciato se cambia l'immagine dell'occhio
(i punti degli orli sono scritti nello script).
