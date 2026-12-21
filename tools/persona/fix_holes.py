# Toglie le macchie nere (holes.py) dalle immagini già fatte: blender -b -P fix_holes.py -- <cartella persona> <qualità per gruppo: m=80,l=82,...>
import bpy, sys, os
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import holes

args = sys.argv[sys.argv.index("--") + 1:]
root = args[0]
quality = dict(kv.split("=") for kv in args[1].split(","))
scene = bpy.context.scene
scene.render.image_settings.file_format = "WEBP"
scene.render.image_settings.color_mode = "RGBA"
scene.view_settings.view_transform = "Standard"
scene.view_settings.look = "None"
for group, q in quality.items():
    scene.render.image_settings.quality = int(q)
    folder = os.path.join(root, group)
    for f in sorted(os.listdir(folder)):
        path = os.path.join(folder, f)
        img = bpy.data.images.load(path)
        w, h = img.size
        px = np.array(img.pixels[:], dtype=np.float32).reshape(h, w, 4)
        bpy.data.images.remove(img)
        n = holes.clear(px)
        if n:
            out = bpy.data.images.new("pulito", w, h, alpha=True)
            out.pixels = px.ravel()
            out.save_render(path, scene=scene)
            bpy.data.images.remove(out)
            print("FIX", group, f, n)
