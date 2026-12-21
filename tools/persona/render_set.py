# Le immagini di una persona per l'app: blender -b persona.blend -P render_set.py -- <cartella> <nome> <altezza px> <qualità> <spec>
# spec: "stand:0,35,70,90:24;walk:0,35,70:12;run:0,35:12" (posa: elevazioni: quanti lati). Per ogni immagine: render,
# ritaglio al contorno della persona, WebP; in <cartella>/<nome>.txt l'indice (dove cade il punto per terra, il ritaglio).
import bpy, sys, os, math
import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gait
import holes

args = sys.argv[sys.argv.index("--") + 1:]
out, name, height, quality, spec = args[0], args[1], int(args[2]), int(args[3]), args[4]
samples = int(os.environ.get("SAMPLES", "40"))
folder = os.path.join(out, name)
os.makedirs(folder, exist_ok=True)

scene = bpy.context.scene
rig = next(o for o in scene.objects if o.type == "ARMATURE")
SPAN = float(os.environ.get("SPAN", "2.3"))  # metri di altezza dell'immagine intera
# CENTER "x,z": l'immagine centrata su quel punto (per il viso e l'occhio, solo di fronte) invece che coi piedi in basso
CENTER = [float(v) for v in os.environ["CENTER"].split(",")] if "CENTER" in os.environ else None
width = int(height * float(os.environ.get("ASPECT", "0.5")))

scene.render.engine = "CYCLES"
scene.cycles.device = "CPU"
scene.cycles.samples = samples
scene.cycles.use_denoising = True
scene.render.film_transparent = True
scene.cycles.transparent_max_bounces = 64  # i capelli sono tante lamine trasparenti: con poche, macchie nere
scene.render.resolution_y = height
scene.render.resolution_x = width
scene.render.resolution_percentage = 100
scene.view_settings.view_transform = "AgX"
scene.view_settings.look = "AgX - Base Contrast"

# la luce: il cielo intorno e il sole basso davanti a sinistra della persona
world = bpy.data.worlds.new("cielo")
scene.world = world
world.use_nodes = True
bg = world.node_tree.nodes["Background"]
bg.inputs[0].default_value = (0.55, 0.68, 0.85, 1)
bg.inputs[1].default_value = 0.9
sun_data = bpy.data.lights.new("sole", "SUN")
sun_data.energy = 3.2
sun_data.angle = math.radians(6)
sun = bpy.data.objects.new("sole", sun_data)
scene.collection.objects.link(sun)
sun.rotation_euler = (Vector((0.45, -0.75, 0.5)) * -1).to_track_quat("-Z", "Y").to_euler()

cam_data = bpy.data.cameras.new("camera")
cam_data.type = "ORTHO"
cam_data.ortho_scale = SPAN
cam = bpy.data.objects.new("camera", cam_data)
scene.collection.objects.link(cam)
scene.camera = cam


def ground_at(elevation):
    """Dove cade il punto per terra, dal basso (frazione dell'altezza): più su se la camera guarda dall'alto."""
    return 0.06 + 0.44 * math.sin(math.radians(elevation)) ** 2


def place_camera(azimuth, elevation):
    """[azimuth] 0 di fronte alla persona, 90 alla sua sinistra; [elevation] quanto guarda dall'alto (gradi)."""
    a = math.radians(azimuth)
    e = math.radians(min(elevation, 89.9))
    d = Vector((math.sin(a) * math.cos(e), -math.cos(a) * math.cos(e), math.sin(e)))
    if CENTER is not None:
        target = Vector((CENTER[0], 0, CENTER[1]))
        cam.location = target + d * 20
        cam.rotation_euler = (-d).to_track_quat("-Z", "Y").to_euler()
        return
    cam.location = d * 20
    cam.rotation_euler = (-d).to_track_quat("-Z", "Y").to_euler()
    bpy.context.view_layer.update()
    up = cam.matrix_world.to_quaternion() @ Vector((0, 1, 0))
    cam.location = cam.location + up * (SPAN * (0.5 - ground_at(elevation)))


def tallest():
    dg = bpy.context.evaluated_depsgraph_get()
    top = 0.0
    for o in scene.objects:
        if o.type == "MESH" and o.visible_get():
            e = o.evaluated_get(dg)
            m = e.to_mesh()
            top = max(top, max((e.matrix_world @ v.co).z for v in m.vertices))
            e.to_mesh_clear()
    return top


temp = os.path.join(out, "_temp_" + name + ".png")
lines = []
# REUSE=<cartella>: le immagini già fatte lì (stessa posa, altezza e lato) si ricopiano invece di rifarle
old = {}
if os.environ.get("REUSE"):
    import shutil
    with open(os.path.join(os.environ["REUSE"], name + ".txt")) as fh:
        for ln in fh.read().split("\n")[1:]:
            if ln.strip():
                old[tuple(ln.split()[:3])] = ln
gait.apply(rig, "stand")
# l'ortografica prende SPAN sul lato più lungo dell'immagine
lines.append("SET %s %d %d %.4f %.4f" % (name, width, height, max(width, height) / SPAN, tallest()))
for part in spec.split(";"):
    kind, els, count = part.split(":")
    frames = 1 if kind == "stand" else (gait.WALK_FRAMES if kind == "walk" else gait.RUN_FRAMES)
    for f in range(frames):
        pose = "stand" if kind == "stand" else "%s%02d" % (kind, f)
        gait.apply(rig, pose)
        for el in [int(e) for e in els.split(",")]:
            for i in range(int(count)):
                az = 360.0 * i / int(count)
                file = "%s_e%d_a%d.webp" % (pose, el, int(round(az)))
                key = (pose, str(el), str(int(round(az))))
                if key in old and os.path.exists(os.path.join(os.environ["REUSE"], name, file)):
                    shutil.copyfile(os.path.join(os.environ["REUSE"], name, file), os.path.join(folder, file))
                    lines.append(old[key])
                    continue
                place_camera(az, el)
                scene.render.image_settings.file_format = "PNG"
                scene.render.image_settings.color_mode = "RGBA"
                scene.render.filepath = temp
                bpy.ops.render.render(write_still=True)
                img = bpy.data.images.load(temp)
                px = np.array(img.pixels[:], dtype=np.float32).reshape(height, width, 4)[::-1]  # riga 0 in alto
                bpy.data.images.remove(img)
                rows = np.where(px[:, :, 3].max(axis=1) > 0.01)[0]
                cols = np.where(px[:, :, 3].max(axis=0) > 0.01)[0]
                if len(rows) == 0:
                    continue
                y0, y1 = max(0, rows[0] - 1), min(height, rows[-1] + 2)
                x0, x1 = max(0, cols[0] - 1), min(width, cols[-1] + 2)
                crop = px[y0:y1, x0:x1].copy()
                holes.clear(crop)
                h, w = crop.shape[:2]
                out_img = bpy.data.images.new("ritaglio", w, h, alpha=True)
                out_img.pixels = crop[::-1].ravel()
                scene.render.image_settings.file_format = "WEBP"
                scene.render.image_settings.color_mode = "RGBA"
                scene.render.image_settings.quality = quality
                # i pixel sono già pronti da vedere: niente trasformazione dei colori nel salvarli
                scene.view_settings.view_transform = "Standard"
                scene.view_settings.look = "None"
                out_img.save_render(os.path.join(folder, file), scene=scene)
                scene.view_settings.view_transform = "AgX"
                scene.view_settings.look = "AgX - Base Contrast"
                bpy.data.images.remove(out_img)
                # dove cade il punto per terra sotto la persona, anche fuori dall'immagine
                bpy.context.view_layer.update()
                from bpy_extras.object_utils import world_to_camera_view
                g = world_to_camera_view(scene, cam, Vector((0, 0, 0)))
                ax = g.x * width
                ay = (1 - g.y) * height
                lines.append("%s %d %d %d %d %d %d %.1f %.1f" % (pose, el, int(round(az)), x0, y0, w, h, ax, ay))
with open(os.path.join(out, name + ".txt"), "w") as fh:
    fh.write("\n".join(lines) + "\n")
os.remove(temp)
print("DONE", name, len(lines) - 1)
