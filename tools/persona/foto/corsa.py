# La corsa della donna (di fianco, gruppo wm): le braccia delle immagini di fai.py restavano tese avanti a mani aperte, e il busto
# dritto. Qui si tolgono, si rimettono con gli stessi pixel a oscillare come in chi corre (gomiti piegati, una avanti e una
# indietro, la mano raccolta, quella lontana dietro il busto) e il busto si inclina un poco in avanti.
#   python corsa.py <assets/persona appena usciti da fai.py> [uscita]     (una volta sola: riparte sempre dalle immagini di prima)
# Vuole numpy, pillow, opencv-python-headless.
import sys, numpy as np, cv2
from PIL import Image

SRC = sys.argv[1]; OUT = sys.argv[2] if len(sys.argv) > 2 else SRC
W, H = 512, 640
RIGHE = [l.split() for l in open(f'{SRC}/wm.txt').read().splitlines()]


def tela(r):                      # l'immagine nel quadro intero, coi colori gia' moltiplicati per l'opacita'
    c = np.zeros((H, W, 4), np.float32); x, y = int(r[3]), int(r[4])
    q = np.asarray(Image.open(f'{SRC}/wm/{r[0]}_e{r[1]}_a{r[2]}.webp').convert('RGBA'), np.float32) / 255
    c[y:y + q.shape[0], x:x + q.shape[1]] = q; c[..., :3] *= c[..., 3:]
    return c


def pelle(c):
    a = np.maximum(c[..., 3], 1e-3); r, g, b = [c[..., i] / a for i in range(3)]
    return (c[..., 3] > .05) & (r > .28) & (g / np.maximum(r, .01) > .40) & (r - b > .05)


def capsula(a, b, ra, rb):        # dentro il segmento a-b, largo ra in a e rb in b
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32); a, b = np.float32(a), np.float32(b); d = b - a
    t = np.clip(((xx - a[0]) * d[0] + (yy - a[1]) * d[1]) / (d @ d), 0, 1)
    return np.hypot(xx - a[0] - t * d[0], yy - a[1] - t * d[1]) <= ra + (rb - ra) * t


def cima(c):
    return int(np.where((c[..., 3] > .5).sum(1) > 2)[0][0])


# --- il braccio vicino di run00, in due pezzi: spalla-gomito e gomito-mano
R00 = next(r for r in RIGHE[1:] if r[:3] == ['run00', '0', '90'])
c0 = tela(R00)
S, E, P = np.float32([237, cima(c0) + 110]), np.float32([248, cima(c0) + 186]), np.float32([183, cima(c0) + 212])
MANO = P + (P - E) / np.linalg.norm(P - E) * 34 + [0, 8]
pk = pelle(c0)
def pezzo(m):
    return c0 * cv2.GaussianBlur((m & pk).astype(np.float32), (0, 0), .6)[..., None]
SOPRA = pezzo(capsula(S, E, 17, 13))
m_ = capsula(E, P, 13, 8) | capsula(P, MANO, 12, 17)
SOTTO = pezzo(m_)
def ang(a, b):                    # gradi dal basso, positivi in avanti (a sinistra nell'immagine)
    return np.degrees(np.arctan2(-(b[0] - a[0]), b[1] - a[1]))
A1, A2 = ang(S, E), ang(E, P)


def posa(img, perno, dove, gradi, stringi=None):
    t = np.radians(gradi); R = np.float32([[np.cos(t), -np.sin(t)], [np.sin(t), np.cos(t)]])
    M = np.c_[R, np.float32(dove) - R @ perno]
    return cv2.warpAffine(img, M, (W, H), flags=cv2.INTER_LINEAR)


def mano_raccolta(img):           # le dita aperte, accorciate oltre il polso: una mano morbida
    d = (P - E) / np.linalg.norm(P - E); yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    lungo = (xx - P[0]) * d[0] + (yy - P[1]) * d[1]; di_lato = -(xx - P[0]) * d[1] + (yy - P[1]) * d[0]
    s = np.where(lungo > 0, lungo / .62, lungo); l = np.where(lungo > 0, di_lato / .8, di_lato)
    return cv2.remap(img, (P[0] + s * d[0] - l * d[1]).astype(np.float32), (P[1] + s * d[1] + l * d[0]).astype(np.float32), cv2.INTER_LINEAR)


SOTTO = mano_raccolta(SOTTO)


def braccio(spalla, su, piega):
    d = np.radians(su); gomito = spalla + np.linalg.norm(E - S) * np.float32([-np.sin(d), np.cos(d)])
    sopra = posa(SOPRA, S, spalla, su - A1); sotto = posa(SOTTO, E, gomito, su + piega - A2)
    return sotto + sopra * (1 - sotto[..., 3:])


def senza_braccia(c, sy):
    a = c[..., 3]; rgb = c[..., :3] / np.maximum(a, 1e-3)[..., None]
    zona = np.zeros((H, W), bool); zona[sy - 6:sy + 168] = True
    via = cv2.dilate((pelle(c) & zona).astype(np.uint8), np.ones((5, 5), np.uint8)) > 0
    via &= zona
    veste = (a > .9) & (rgb[..., 0] > .08) & (rgb[..., 1] < .42 * rgb[..., 0]) & zona & ~via
    veste = cv2.morphologyEx(veste.astype(np.uint8), cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(veste); veste = lab == 1 + np.argmax(st[1:, 4])
    # la sagoma del busto, che di fianco non cambia: (x, y) attorno alla spalla
    busto = np.int32([(4, -23), (-16, -17), (-27, 3), (-31, 30), (-31, 75), (-30, 132), (30, 132), (33, 112), (28, 75), (28, 45), (32, 18), (26, -8), (14, -21)])
    dentro = np.zeros((H, W), np.uint8); cv2.fillPoly(dentro, [busto + [237, sy]], 1); dentro = dentro > 0
    chiuso = cv2.morphologyEx(veste.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((17, 17), np.uint8)) > 0
    buco = (dentro | (via & chiuso)) & ~veste
    im = (np.clip(rgb, 0, 1) * 255).astype(np.uint8); im[~veste] = 0
    pieno = cv2.inpaint(im, (~veste).astype(np.uint8), 6, cv2.INPAINT_TELEA).astype(np.float32) / 255
    o = c.copy()
    o[via & ~dentro] = 0
    o[buco] = np.dstack([pieno, np.ones((H, W))])[buco]
    collo = via & ~dentro & (np.arange(H)[:, None] < sy - 8) & (np.abs(np.arange(W)[None] - 232) < 22)
    o[collo] = c[collo]
    # pezzetti rimasti staccati (dita, contorni)
    n, lab, st, _ = cv2.connectedComponentsWithStats((o[..., 3] > .1).astype(np.uint8))
    for i in range(1, n):
        if st[i, 4] < 250: o[lab == i] = 0
    return o


def inclina(c, k, anca):          # busto e testa in avanti, dall'anca in su
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32); su = np.clip(anca - yy, 0, None)
    return cv2.remap(c, xx + k * su * np.clip(su / 40, 0, 1), yy, cv2.INTER_LINEAR)


nuove = [RIGHE[0]]
for r in RIGHE[1:]:
    if not r[0].startswith('run'):
        nuove.append(r); continue
    n, _, liv = r[0][3:].partition('x'); fase = int(n) / 24; q = int(liv) / 10 if liv else 1.
    c = tela(r); sy = cima(c) + 110; spalla = np.float32([237, sy])
    base = senza_braccia(c, sy)
    w = np.cos(2 * np.pi * (fase - .9))           # +1: la gamba sinistra (quella vicina) e' avanti
    def arto(v):                                  # v: -1 braccio tutto indietro, +1 tutto avanti
        su = -4 * (1 - q) + q * (-8 + 36 * v); piega = 18 + q * (68 + 18 * v)
        return su, piega
    vicino = braccio(spalla, *arto(-w)); lontano = braccio(spalla + [-7, 1], *arto(w))
    lontano[..., :3] *= .72
    o = base + lontano * (1 - base[..., 3:])
    o = vicino + o * (1 - vicino[..., 3:])
    o = np.clip(inclina(o, .085 * q, sy + 122), 0, 1)
    a = o[..., 3]; ys = np.where(a.max(1) > .01)[0]; xs = np.where(a.max(0) > .01)[0]
    y0, y1, x0, x1 = ys[0] - 1, min(H, ys[-1] + 2), xs[0] - 1, min(W, xs[-1] + 2)
    k = o[y0:y1, x0:x1]; rgb = k[..., :3] / np.maximum(k[..., 3:], 1e-3)
    Image.fromarray((np.dstack([np.clip(rgb, 0, 1), k[..., 3]]) * 255 + .5).astype(np.uint8), 'RGBA').save(
        f'{OUT}/wm/{r[0]}_e{r[1]}_a{r[2]}.webp', quality=80, method=6)
    nuove.append(r[:3] + [str(x0), str(y0), str(x1 - x0), str(y1 - y0)] + r[7:])
open(f'{OUT}/wm.txt', 'w').write(''.join(' '.join(r) + '\n' for r in nuove))
print('fatte', sum(r[0].startswith('run') for r in nuove[1:]))
