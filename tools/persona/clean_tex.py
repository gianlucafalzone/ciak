# Toglie il logo dalla maglietta: blender -b -P clean_tex.py -- <in.png> <out.png> x0,y0,x1,y1 [...]
# Nei riquadri, i punti colorati o scuri diventano del bianco del tessuto intorno (riempiti dai vicini, piano piano).
import bpy, sys
import numpy as np

args = sys.argv[sys.argv.index("--") + 1:]
src, dst = args[0], args[1]
boxes = [tuple(int(v) for v in b.split(",")) for b in args[2:]]
img = bpy.data.images.load(src)
w, h = img.size
px = np.array(img.pixels[:], dtype=np.float32).reshape(h, w, 4)[::-1].copy()  # riga 0 in alto
rgb = px[:, :, :3]
mx = rgb.max(axis=2)
mn = rgb.min(axis=2)
sat = (mx - mn) / np.maximum(mx, 1e-4)
for (x0, y0, x1, y1) in boxes:
    region = rgb[y0:y1, x0:x1]
    ref = np.median(region.reshape(-1, 3), axis=0)
    bad = (sat[y0:y1, x0:x1] > 0.12) | (mx[y0:y1, x0:x1] < ref.max() - 0.12)
    # un po' più largo, per togliere anche il bordo sfumato delle lettere
    grown = bad.copy()
    for _ in range(3):
        g = grown.copy()
        g[1:, :] |= grown[:-1, :]
        g[:-1, :] |= grown[1:, :]
        g[:, 1:] |= grown[:, :-1]
        g[:, :-1] |= grown[:, 1:]
        grown = g
    region[grown] = ref
    for _ in range(300):
        avg = (np.roll(region, 1, 0) + np.roll(region, -1, 0) + np.roll(region, 1, 1) + np.roll(region, -1, 1)) / 4
        region[grown] = avg[grown]
    rgb[y0:y1, x0:x1] = region
px[:, :, :3] = rgb
out = bpy.data.images.new("pulita", w, h, alpha=True)
out.pixels = px[::-1].ravel()
out.filepath_raw = dst
out.file_format = "PNG"
out.save()
print("CLEANED", dst)
