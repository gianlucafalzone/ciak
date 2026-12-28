# Lo sfondo chiaro e caldo dietro le foto di scena.py, e le due viste affiancate:
#   python monta.py uscita.(png|webp) [--rif riferimento.jpg] foto.png...
import sys
import numpy as np
from PIL import Image


def backdrop(im):
    im = im.convert("RGBA")
    w, h = im.size
    y, x = np.mgrid[0:h, 0:w]
    light = np.exp(-(((x - w * 0.2) / (w * 0.9)) ** 2 + ((y - h * 0.25) / (h * 0.8)) ** 2))[:, :, None]
    a = np.array([214, 208, 199]) + light * np.array([28, 29, 29])
    a = a + np.random.default_rng(1).normal(0, 0.7, (h, w, 1))
    back = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8)).convert("RGBA")
    back.alpha_composite(im)
    return back.convert("RGB")


out, args = sys.argv[1], sys.argv[2:]
ref = None
if args[0] == "--rif":
    ref, args = Image.open(args[1]).convert("RGB"), args[2:]
ims = [backdrop(Image.open(p)) for p in args]
if ref:
    ims = [ref] + ims
h = min(990, max(i.height for i in ims if i is not ref))  # foto più grandi: rimpicciolite, i fili vengono netti
ims = [i.resize((round(i.width * h / i.height), h), Image.LANCZOS) for i in ims]
sheet = Image.new("RGB", (sum(i.width for i in ims), h))
x = 0
for i in ims:
    sheet.paste(i, (x, 0))
    x += i.width
if out.endswith(".webp"):
    for q in (90, 86, 82, 76, 70, 62):
        sheet.save(out, quality=q, method=6)
        import os
        if os.path.getsize(out) < 195_000:
            break
    print(out, sheet.size, os.path.getsize(out), q)
else:
    sheet.save(out)
