# Le immagini di una persona per l'app: blender -b persona.blend -P render_set.py -- <cartella> <nome> <altezza px> <qualità> <elenco>
# elenco: un file con una riga «posa elevazione lato» per immagine (lo scrive il test «peopleImages»). Per ogni immagine:
# render, ritaglio al contorno della persona, WebP; in <cartella>/<nome>.txt l'indice (dove cade il punto per terra, il
# ritaglio). PART=i/n: solo una parte dell'elenco, con l'indice in <nome>.i.part, per farne più insieme; quelle già fatte
# si saltano, così si può riprendere.
import bpy, sys, os, math
import numpy as np
from bpy_extras.object_utils import world_to_camera_view
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gait
import holes

args = sys.argv[sys.argv.index("--") + 1:]
out, name, height, quality, spec = args[0], args[1], int(args[2]), int(args[3]), args[4]
samples = int(os.environ.get("SAMPLES", "16"))
folder = os.path.join(out, name)
os.makedirs(folder, exist_ok=True)

scene = bpy.context.scene
rig = next(o for o in scene.objects if o.type == "ARMATURE")
strands = any(o.type == "CURVES" for o in scene.objects)
SPAN = float(os.environ.get("SPAN", "2.3"))  # metri di altezza dell'immagine intera
# CENTER "x,z": l'immagine centrata su quel punto (per il viso e l'occhio, solo di fronte) invece che coi piedi in basso
CENTER = [float(v) for v in os.environ["CENTER"].split(",")] if "CENTER" in os.environ else None
width = int(height * float(os.environ.get("ASPECT", "0.8")))

scene.render.engine = "CYCLES"
scene.cycles.device = "CPU"
scene.cycles.samples = samples
scene.cycles.use_denoising = True
scene.render.film_transparent = True
scene.cycles_curves.shape = "RIBBONS"
scene.render.use_persistent_data = True  # la scena resta pronta fra un'immagine e l'altra: molto più svelto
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


def frame():
    """La zona dell'immagine dove c'è la persona, con un po' di margine: si calcola solo quella."""
    dg = bpy.context.evaluated_depsgraph_get()
    m = np.array(cam.matrix_world.inverted())
    low, high, top = np.full(2, 1e9), np.full(2, -1e9), 0.0
    for o in scene.objects:
        if o.type not in ("MESH", "CURVES") or not o.visible_get():
            continue
        e = o.evaluated_get(dg)
        if o.type == "CURVES":  # i capelli filo per filo
            co = np.empty(len(e.data.points) * 3, dtype=np.float32)
            e.data.attributes["position"].data.foreach_get("vector", co)
            world_co = np.c_[co.reshape(-1, 3), np.ones(len(co) // 3)] @ np.array(e.matrix_world).T
            top = max(top, world_co[:, 2].max())
            seen = (world_co @ m.T)[:, :2]
            low, high = np.minimum(low, seen.min(axis=0)), np.maximum(high, seen.max(axis=0))
            continue
        mesh = e.to_mesh()
        co = np.empty(len(mesh.vertices) * 3, dtype=np.float32)
        mesh.vertices.foreach_get("co", co)
        e.to_mesh_clear()
        world_co = np.c_[co.reshape(-1, 3), np.ones(len(co) // 3)] @ np.array(e.matrix_world).T
        top = max(top, world_co[:, 2].max())
        seen = (world_co @ m.T)[:, :2]
        low, high = np.minimum(low, seen.min(axis=0)), np.maximum(high, seen.max(axis=0))
    side = SPAN / max(width, height) * np.array([width, height])
    low, high = low / side + 0.5 - 0.01, high / side + 0.5 + 0.01
    r = scene.render
    r.use_border, r.use_crop_to_border = True, False
    r.border_min_x, r.border_min_y = [float(max(0, v)) for v in low]
    r.border_max_x, r.border_max_y = [float(min(1, v)) for v in high]
    return top


part, parts = [int(v) for v in os.environ.get("PART", "0/1").split("/")]
with open(spec) as fh:
    wanted = sorted(tuple(ln.split()) for ln in fh if ln.strip())[part::parts]
index = os.path.join(out, name + (".%d.part" % part if parts > 1 else ".txt"))
done = {}
if os.path.exists(index):
    with open(index) as fh:
        done = {tuple(ln.split()[:3]): ln for ln in fh if len(ln.split()) == 9}
temp = os.path.join(out, "_temp_%s_%d.png" % (name, part))
gait.apply(rig, "stand")
place_camera(0, 0)
with open(index, "w") as fh:
    # l'ortografica prende SPAN sul lato più lungo dell'immagine
    fh.write("SET %s %d %d %.4f %.4f\n" % (name, width, height, max(width, height) / SPAN, frame()))
    now = "stand"
    for pose, el, az in wanted:
        file = os.path.join(folder, "%s_e%s_a%s.webp" % (pose, el, az))
        if (pose, el, az) in done and os.path.exists(file):
            fh.write(done[pose, el, az])
            continue
        if pose != now:
            gait.apply(rig, pose)
            now = pose
        place_camera(int(az), int(el))
        bpy.context.view_layer.update()
        frame()
        scene.render.image_settings.file_format = "PNG"
        scene.render.image_settings.color_mode = "RGBA"
        scene.render.filepath = temp
        bpy.ops.render.render(write_still=True)
        img = bpy.data.images.load(temp)
        px = np.empty(width * height * 4, dtype=np.float32)
        img.pixels.foreach_get(px)
        px = px.reshape(height, width, 4)[::-1]  # riga 0 in alto
        bpy.data.images.remove(img)
        rows = np.where(px[:, :, 3].max(axis=1) > 0.01)[0]
        cols = np.where(px[:, :, 3].max(axis=0) > 0.01)[0]
        y0, y1 = max(0, rows[0] - 1), min(height, rows[-1] + 2)
        x0, x1 = max(0, cols[0] - 1), min(width, cols[-1] + 2)
        crop = px[y0:y1, x0:x1].copy()
        if not strands:
            holes.clear(crop)  # le macchie nere delle lamine dei capelli; coi capelli veri non ce ne sono
        h, w = crop.shape[:2]
        out_img = bpy.data.images.new("ritaglio", w, h, alpha=True)
        out_img.pixels.foreach_set(crop[::-1].ravel())
        scene.render.image_settings.file_format = "WEBP"
        scene.render.image_settings.color_mode = "RGBA"
        scene.render.image_settings.quality = quality
        # i pixel sono già pronti da vedere: niente trasformazione dei colori nel salvarli
        scene.view_settings.view_transform = "Standard"
        scene.view_settings.look = "None"
        out_img.save_render(file, scene=scene)
        scene.view_settings.view_transform = "AgX"
        scene.view_settings.look = "AgX - Base Contrast"
        bpy.data.images.remove(out_img)
        # dove cade il punto per terra sotto la persona, anche fuori dall'immagine
        g = world_to_camera_view(scene, cam, Vector((0, 0, 0)))
        fh.write("%s %s %s %d %d %d %d %.1f %.1f\n" % (pose, el, az, x0, y0, w, h, g.x * width, (1 - g.y) * height))
        fh.flush()
if os.path.exists(temp):
    os.remove(temp)
print("DONE", name, len(wanted))
