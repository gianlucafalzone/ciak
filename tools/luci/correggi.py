# Corregge le immagini della donna e dell'uomo di «Luci» dopo foto.py / foto_uomo.py. Nelle foto da cui vengono resta la luce
# della strada: pelle gialla e a chiazze, che poi si somma alle ombre delle lampade. Qui la pelle torna di un colore naturale
# alla luce bianca e più uniforme, le ombre sul corpo hanno bordi morbidi e non vanno al nero (la stanza rimanda un po' di luce).
# Lavora sul posto, UNA volta sola su immagini appena fatte.
#   python correggi.py <cartella di assets/luci/donna o persona>      (numpy, opencv-python-headless, pillow)
import sys, glob, os, re
import numpy as np, cv2
from PIL import Image

D = sys.argv[1]
FULL = 1.6
LW = np.array([.2126, .7152, .0722], np.float32)
# la pelle chiara sotto una luce bianca: verde e blu rispetto al rosso, in luce vera
SKIN = np.array([1.0, .585, .44], np.float32)


def read(f):
    return (np.asarray(Image.open(f).convert('RGB'), np.float32) / 255) ** 2 * FULL


G = lambda i, s: cv2.GaussianBlur(i, (0, 0), s)


def near(v, w, s):
    """La media di v vicino a ogni punto, contando solo dove w."""
    d = np.maximum(G(w, s), 1e-4)
    return G(v * (w[..., None] if v.ndim == 3 else w), s) / (d[..., None] if v.ndim == 3 else d)


a = 1 - np.asarray(Image.open(f'{D}/m.webp').convert('L'), np.float32) / 255
# come si vede il soggetto con la luce davanti
ref = np.mean([read(f'{D}/{n}.webp') for n in ('e10_a0', 'e-10_a0', 'e10_a20', 'e10_a340', 'e30_a0')], axis=0).astype(np.float32)
srgb = np.clip(ref, 0, 1) ** (1 / 2.2)
hsv = cv2.cvtColor(srgb.astype(np.float32), cv2.COLOR_RGB2HSV)
h, s, v = hsv[..., 0], hsv[..., 1], hsv[..., 2]
skin = ((a > .95) & (h > 8) & (h < 48) & (s > .15) & (s < .75) & (v > .36)).astype(np.uint8)
skin = cv2.morphologyEx(skin, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
# solo le zone grandi: viso, collo, spalle e braccia, non i riflessi sui capelli
n, lab, st, _ = cv2.connectedComponentsWithStats(skin)
skin = np.isin(lab, [i for i in range(1, n) if st[i, 4] > 900]).astype(np.uint8)
skin = cv2.morphologyEx(skin, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9))).astype(np.float32) * (a > .95)
soft = G(skin, 2.0) * np.clip(a, 0, 1)
core = skin > .5

# via la luce della strada: le differenze larghe di chiaro e di colore sulla pelle si riducono
L = np.log(ref @ LW + .01).astype(np.float32)
flat = np.clip(np.exp(-.75 * (near(L, skin, 12) - np.median(L[core]))), .72, 1.35)
tone = near(ref, skin, 13)
chroma = tone / np.maximum(tone @ LW, 1e-4)[..., None]
med = np.median(ref[core], axis=0)
want = SKIN / (SKIN @ LW)
now = med / (med @ LW)
gain = np.clip(want / now, .7, 1.45)
even = np.clip((now / np.maximum(chroma, 1e-3)) ** .6, .75, 1.3)
fix = 1 + (flat[..., None] * even * gain - 1) * soft[..., None]
# capelli e vestiti: solo un po' meno gialli
rest = np.clip(a - soft, 0, 1)[..., None]
fix = (fix * (1 + (np.clip(gain, .9, 1.15) - 1) * .4 * rest)).astype(np.float32)
base = np.minimum(ref * fix, .75)
print('pelle prima', np.round(med / med[0], 2), 'dopo', np.round(np.median(base[core], axis=0) / np.median(base[core], axis=0)[0], 2))

files = sorted(f for f in glob.glob(f'{D}/e*.webp'))
for f in files:
    el, az = map(int, re.match(r'e(-?\d+)_a(\d+)', os.path.basename(f)).groups())
    x = read(f) * fix
    # quanta luce prende la pelle rispetto a davanti: ammorbidita, senza chiazze né bordi netti
    ratio = ((x @ LW) + .004) / ((base @ LW) + .004)
    smooth = near(ratio.astype(np.float32), skin, 3.5)
    k = 1 + (np.clip(smooth / np.maximum(ratio, 1e-3), .5, 3.0) - 1) * .75 * soft
    x = x * k[..., None]
    # la luce che torna dalle pareti: di più con la lampada davanti, quasi niente in controluce
    front = max(0.0, np.cos(np.radians(az)) * np.cos(np.radians(el)))
    x = x + base * a[..., None] * (.03 + .025 * front)
    out = (np.sqrt(np.clip(x / FULL, 0, 1)) * 255 + .5).astype(np.uint8)
    Image.fromarray(out).save(f, quality=86, method=6)
print('FINE', len(files))
