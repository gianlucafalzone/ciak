# La maglietta della donna (female_casualsuit01): via il logo, ricopiando il tessuto liscio accanto; e il grigio fra un
# pezzo e l'altro della stoffa preso dal colore vicino, perché qualche faccia dei jeans ci finisce fuori.
#   blender -b -P donna_tex.py -- <texture.jpg>
import bpy, sys
import numpy as np

path = sys.argv[sys.argv.index("--") + 1]
img = bpy.data.images.load(path)
w, h = img.size  # 2048 x 2048
px = np.array(img.pixels[:], dtype=np.float32).reshape(h, w, 4)[::-1].copy()  # riga 0 in alto
# il riquadro del logo e da quanto più a sinistra si copia; il bordo sfuma in qualche pixel
x0, y0, x1, y1, left = 1450, 280, 1800, 690, 340
patch = px[y0:y1, x0 - left:x1 - left, :3].copy()
ys, xs = np.mgrid[0:y1 - y0, 0:x1 - x0]
edge = np.minimum(np.minimum(xs, x1 - x0 - 1 - xs), np.minimum(ys, y1 - y0 - 1 - ys))
k = np.clip((edge - 6) / 16.0, 0, 1)[:, :, None]
px[y0:y1, x0:x1, :3] = px[y0:y1, x0:x1, :3] * (1 - k) + patch * k
a = px[:, :, :3]
empty = np.abs(a - a[2, 2]).max(axis=2) < 6 / 255
for _ in range(120):
    for axis, step in ((0, 1), (0, -1), (1, 1), (1, -1)):
        moved, gone = np.roll(a, step, axis), np.roll(empty, step, axis)
        take = empty & ~gone
        a[take] = moved[take]
        empty = empty & ~take
out = bpy.data.images.new("pulita", w, h, alpha=True)
out.pixels = px[::-1].ravel()
out.filepath_raw = path
out.file_format = "JPEG"
out.save()
print("CLEANED", path)
