# Il battito di ciglia (Issue 40): dalle immagini dell'occhio aperto (we la donna, e l'uomo) i fotogrammi
# della palpebra che scende. Ogni fotogramma è solo il pezzo che cambia, da disegnare sopra l'occhio aperto.
# Uso, dalla cartella del repository: python3 tools/persona/battito.py app/src/main/assets/persona
# Serve Python 3 con numpy, opencv-python-headless e pillow.
import sys, numpy as np, cv2
from PIL import Image

PASSI = 10   # quanti gradini da aperto (0) a chiuso (10): come People.BLINK_STEPS

# Punti presi sull'immagine ingrandita tre volte a partire da (500, 280):
# orlo della palpebra di sopra, orlo di sotto, piega della palpebra; dall'angolo vicino al naso a quello esterno
OCCHI = {
    'we': dict(
        sopra=[(175,838),(300,722),(420,602),(550,500),(700,432),(850,414),(1000,426),(1150,465),(1280,535),(1370,610),(1445,685)],
        sotto=[(175,845),(300,866),(500,864),(700,886),(850,897),(1000,890),(1100,872),(1250,818),(1350,752),(1445,688)],
        piega=[(100,800),(200,640),(350,450),(500,300),(700,205),(900,190),(1100,215),(1300,300),(1450,420),(1560,560)],
        ciglia=260),
    'e': dict(
        sopra=[(60,860),(180,760),(270,685),(400,600),(520,530),(650,485),(800,462),(950,465),(1100,485),(1230,530),(1350,610),(1470,690),(1580,768)],
        sotto=[(60,868),(180,905),(400,903),(550,935),(700,965),(850,978),(1000,982),(1150,962),(1300,915),(1450,850),(1580,774)],
        piega=[(60,540),(250,410),(400,350),(600,320),(800,320),(1000,330),(1200,345),(1400,395),(1600,470),(1750,570),(1900,690)],
        ciglia=180, sotto_occhio=True, tieni_angolo=True),
}

def linea(punti, xs):
    p = np.array(punti, float) / 3 + [500, 280]
    y = np.interp(xs, p[:, 0], p[:, 1])
    return cv2.GaussianBlur(y.astype(np.float32)[None], (0, 0), 7, borderType=cv2.BORDER_REPLICATE)[0]

def liscio(t):
    t = np.clip(t, 0, 1)
    return t * t * (3 - 2 * t)

def fai(cartella, nome, d):
    rgba = np.array(Image.open(f'{cartella}/{nome}/stand_e0_a0.webp').convert('RGBA')).astype(np.float32) / 255
    buchi = (rgba[..., 3] < .5).astype(np.uint8)          # qualche puntino trasparente nell'immagine aperta
    img = cv2.inpaint((rgba[..., :3] * 255 + .5).astype(np.uint8), buchi, 3, cv2.INPAINT_TELEA).astype(np.float32) / 255
    H, W = img.shape[:2]
    xs = np.arange(W, dtype=float)
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    U, L, C = linea(d['sopra'], xs), linea(d['sotto'], xs), linea(d['piega'], xs)
    x0 = d['sopra'][0][0] / 3 + 500
    x1 = d['sopra'][-1][0] / 3 + 500
    dentro = liscio((xs - x0) / 30) * liscio((x1 - xs) / 30)          # agli angoli dell'occhio non si muove niente
    apre = np.maximum(L - U, 0)
    C = np.minimum(C, U - 22)

    lum = img @ np.float32([.3, .59, .11])
    # la pelle della palpebra chiusa: per ogni colonna i colori chiari fra la piega e le ciglia, sfumati di lato, e la
    # grana presa dalla guancia
    tinta = np.zeros((W, 3), np.float32)
    for x in range(int(x0) - 60, int(x1) + 60):
        col = img[int(C[x]) + 6:max(int(C[x]) + 16, int(U[x]) - 8), x]
        l = col @ np.float32([.3, .59, .11])
        tinta[x] = col[(l >= np.percentile(l, 55)) & (l <= np.percentile(l, 90))].mean(0)
    if d.get('sotto_occhio'):      # la palpebra aperta è in ombra e pare truccata: il colore della pelle da sotto l'occhio
        for x in range(int(x0) - 60, int(x1) + 60):
            tinta[x] = np.median(img[int(L[x]) + 62:int(L[x]) + 104, x], 0) * .86
    da, a_ = int(x0) - 60, int(x1) + 60
    tinta[:da] = tinta[da]
    tinta[a_:] = tinta[a_ - 1]
    tinta = cv2.GaussianBlur(tinta[None], (0, 0), 30, borderType=cv2.BORDER_REPLICATE)[0]
    gy, gx = int(L[int((x0 + x1) / 2)]) + 110, int(x0) - 20
    toppa = img[gy:gy + 110, gx:gx + 300]
    toppa = toppa - cv2.GaussianBlur(toppa, (0, 0), 3)
    toppa = np.clip(toppa @ np.float32([.3, .59, .11]), -.035, .035)
    toppa = np.hstack([toppa, toppa[:, ::-1]])
    toppa = np.vstack([toppa, toppa[::-1]])
    grana = np.tile(toppa, (H // toppa.shape[0] + 1, W // toppa.shape[1] + 1))[:H, :W]
    # il colore dei fili
    attorno = (yy > U[None] - d['ciglia'] / 6) & (yy < U[None] + 2) & (xx > x0 + 60) & (xx < x1)
    filo = np.median(img[attorno & (lum <= np.percentile(lum[attorno], 12))], 0) * .8

    lum = img @ np.float32([.3, .59, .11])
    # l'immagine senza le ciglia di sopra (salgono sulla palpebra e spuntano all'angolo di fuori): quelle da aperto
    # vanno via mentre la palpebra scende, al loro posto scendono quelle disegnate
    tondo = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (19, 19))
    chiaro = cv2.morphologyEx((img * 255).astype(np.uint8), cv2.MORPH_CLOSE, tondo).astype(np.float32) / 255
    zona = (yy > U[None] - d['ciglia'] / 3) & (yy < U[None] + 6) & (xx > x0 + 20) & (xx < x1 + (-30 if d.get('tieni_angolo') else 20))
    if not d.get('tieni_angolo'):
        zona |= ((xx - x1 - 18) / 55) ** 2 + ((yy - U[int(x1) - 8] + 8) / 40) ** 2 < 1
    fili = zona & ((cv2.GaussianBlur(chiaro, (0, 0), 2) - img) @ np.float32([.3, .59, .11]) > .045)
    # il ciuffo fitto all'angolo di fuori: più grosso di un filo, lo si prende per quanto è scuro
    angolo = ((xx - x1 - 4) / 34) ** 2 + ((yy - U[int(x1) - 8] + 2) / 26) ** 2 < 1
    if not d.get('tieni_angolo'):
        fili |= angolo & (lum < np.percentile(lum[angolo], 75) - .04)
    fili = cv2.dilate(fili.astype(np.uint8), np.ones((5, 5), np.uint8))
    senza = cv2.inpaint((img * 255 + .5).astype(np.uint8), fili, 7, cv2.INPAINT_TELEA).astype(np.float32) / 255
    senza = img + (senza - img) * np.clip(cv2.GaussianBlur(fili.astype(np.float32) * 2, (0, 0), 1.5), 0, 1)[..., None]

    # le ciglia: dove nascono lungo l'orlo (0 l'angolo vicino al naso), quanto sono lunghe e come piegano
    rng = np.random.default_rng(40)
    peli = []
    for k in range(150):
        t = (k + rng.uniform(-.7, .7)) / 149 * .9 + .09
        t = float(np.clip(t, .08, 1))
        lungo = d['ciglia'] / 3 * (.28 + .58 * np.sin(np.pi * min(t * .8 + .05, 1)) ** 1.5) * rng.uniform(.55, 1.2)
        peli.append((t, lungo, (t - .4) * 1.1 + rng.uniform(-.18, .18), rng.uniform(1.4, 2.6), rng.uniform(0, 5)))

    def ciglia(nuovo, verso):
        S = 4
        tela = np.zeros((H * S, W * S), np.uint8)
        for t, lungo, lato, grosso, sfalso in peli:
            x = x0 + t * (x1 - x0)
            y = float(np.interp(x, xs, nuovo)) - 1 - sfalso * .6
            u = np.linspace(0, 1, 14)
            px = x + lato * lungo * (.35 * u + .65 * u * u)
            # da aperto salgono, chiudendo pendono e poi si arricciano appena in punta
            py = y + verso * lungo * (u * 1.15 - .4 * u * u)
            for j in range(13):
                cv2.line(tela, (int(px[j] * S), int(py[j] * S)), (int(px[j + 1] * S), int(py[j + 1] * S)), 255,
                         max(1, int(round(grosso * S * (1 - .8 * j / 13)))), cv2.LINE_AA)
        return cv2.resize(tela, (W, H), interpolation=cv2.INTER_AREA).astype(np.float32) / 255

    fotogrammi = []
    for i in range(1, PASSI + 1):
        c = i / PASSI
        nuovo = U + (apre + 5) * c * dentro                          # dove arriva l'orlo
        piega = C + apre * .12 * c * dentro                          # anche la piega scende un poco
        t = np.clip((yy - piega[None]) / np.maximum(nuovo - piega, 1)[None], 0, 1)
        cx = x0 + (x1 - x0) * .48
        tondo_x = np.exp(-((xx - cx) / ((x1 - x0) * .3)) ** 2)
        luce = 1 + (.1 * tondo_x * np.exp(-((t - .5) / .26) ** 2) - .13 * liscio((t - .6) / .4)
                    - .12 * np.clip(1 - t / .22, 0, 1) - .09 * (1 - tondo_x) * t + .02)
        lid = tinta[None] * luce[..., None] + (grana * 1.1)[..., None]
        # le venature leggere e il rosa verso l'orlo
        lid = lid * (1 + (liscio((t - .55) / .45) * .5)[..., None] * np.float32([.04, -.035, -.025]))
        # dove copre: dalla piega (sfumando nella pelle vera) fino all'orlo nuovo, che ai lati finisce negli angoli
        copre = liscio((nuovo[None] - yy) / 2.5 + .5) * liscio((yy - piega[None] + 4) / 26)
        copre *= liscio((xx - x0 + 10) / 40) * liscio((x1 + 10 - xx) / 40)
        base = img + (senza - img) * np.clip(c * 3, 0, 1)
        out = base + (lid - base) * copre[..., None]

        # le ciglia da aperto che stavano sopra l'orlo sono coperte dalla pelle; ai lati si spengono
        verso = float(np.interp(c, [0, .25, .55, 1], [-1, -.6, .35, .8]))
        verso = verso if abs(verso) >= .22 else (.22 if verso > 0 else -.22)
        # l'ombra dell'orlo su quello che resta aperto, e l'orlo bagnato
        q = yy - nuovo[None]
        ombra = .42 * np.clip(1 - q / 24, 0, 1) * (q > -1) * np.clip(c * 3, 0, 1) * dentro[None]
        out *= (1 - ombra)[..., None]
        orlo = np.exp(-((q + 1.5) / 3.2) ** 2) * (dentro ** .3)[None] * np.clip(c * 2.5, 0, 1)
        out += (filo[None, None] * 1.5 - out) * (orlo * .7)[..., None]

        lash = np.clip(ciglia(nuovo, verso) * .92, 0, 1) * np.clip(c * 4, 0, 1)
        out += (filo[None, None] - out) * lash[..., None]
        fotogrammi.append(np.clip(out, 0, 1))

    # lo stesso ritaglio per tutti: dove qualcosa cambia, con l'orlo sfumato sull'immagine aperta
    cambia = np.max([np.abs(f - img).max(2) for f in fotogrammi], 0) > .012
    cambia = cv2.dilate(cambia.astype(np.uint8), np.ones((21, 21), np.uint8))
    maschera = np.clip(cv2.GaussianBlur(cambia.astype(np.float32), (0, 0), 4), 0, 1)
    ys, xs_ = np.where(maschera > .01)
    top, bot, sx, dx = ys.min(), ys.max() + 1, xs_.min(), xs_.max() + 1

    indice = open(f'{cartella}/{nome}.txt').read().split('\n')
    testa = indice[0]
    s = indice[1].split()
    ox, oy, ax, ay = int(s[3]), int(s[4]), s[7], s[8]
    righe = [testa]
    for i, f in enumerate(fotogrammi, 1):
        pezzo = np.dstack([f, maschera])[top:bot, sx:dx]
        Image.fromarray((pezzo * 255 + .5).astype(np.uint8), 'RGBA').save(
            f'{cartella}/{nome}/blink{i}_e0_a0.webp', quality=90, method=6)
        righe.append(f'blink{i} 0 0 {ox + sx} {oy + top} {dx - sx} {bot - top} {ax} {ay}')
    open(f'{cartella}/{nome}_blink.txt', 'w').write('\n'.join(righe) + '\n')
    print(nome, 'ritaglio', sx, top, dx - sx, bot - top)

for nome, d in OCCHI.items():
    fai(sys.argv[1], nome, d)
