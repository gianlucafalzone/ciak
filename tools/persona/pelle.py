# La pelle della donna è quasi grigia e gli occhi rossicci: un colore più caldo alla pelle, gli occhi castano scuro.
#   blender -b -P pelle.py -- <pelle.png> <occhi.png>
import bpy, sys
import numpy as np


def tint(path, gain, gamma=1.0, colored=False):
    """[colored]: solo dove c'è colore (l'iride), il bianco dell'occhio resta bianco."""
    img = bpy.data.images.load(path)
    px = np.empty(img.size[0] * img.size[1] * 4, dtype=np.float32)
    img.pixels.foreach_get(px)
    px = px.reshape(-1, 4)
    rgb = px[:, :3]
    new = np.clip(rgb ** gamma * np.array(gain, dtype=np.float32), 0, 1)
    if colored:
        sat = (rgb.max(axis=1) - rgb.min(axis=1)) / np.maximum(rgb.max(axis=1), 1e-3)
        k = np.clip((sat - 0.25) / 0.25, 0, 1)[:, None]
        new = rgb * (1 - k) + new * k
    px[:, :3] = new
    img.pixels.foreach_set(px.ravel())
    img.filepath_raw = path
    img.file_format = "PNG" if path.endswith(".png") else "JPEG"
    img.save()
    print("TINTA", path)


skin, eyes = sys.argv[sys.argv.index("--") + 1:]
tint(skin, (0.98, 0.89, 0.83), 1.12)
tint(eyes, (0.62, 0.85, 0.85), 1.1, colored=True)
