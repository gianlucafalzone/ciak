# Le immagini della sezione «Luci»: lo stesso soggetto illuminato da una lampada sola, bianca, da tante direzioni
# (come un «light stage»). L'app le somma, ognuna con la forza e il colore della sua lampada: la luce si somma davvero così.
#   blender -b subject.blend -P stage.py -- persona <cartella>     (subject.blend lo fa tools/persona/make.sh)
#   blender -b --factory-startup -P stage.py -- oggetto <cartella>
# PART=i/n: solo una parte, per farne più insieme; ONLY=az:el,…: solo quelle; quelle già fatte si saltano.
# I pixel sono la radice della luce (0 buio, 1 = FULL volte la luce che fa bianco un foglio bianco davanti alla lampada).
import bpy, sys, os, math
import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "persona"))
args = sys.argv[sys.argv.index("--") + 1:]
what, out = args[0], args[1]
W, H = 640, 512
RINGS = {-30: 20, -10: 10, 10: 10, 30: 10, 50: 10, 70: 20}  # altezza: ogni quanti gradi attorno (Lights.kt: Stage)
DIST = 1.5      # la lampada è a questa distanza dal soggetto
WALL = 1.8      # lo sfondo è a questa distanza dietro al soggetto
FULL = 1.6
folder = os.path.join(out, what)
os.makedirs(folder, exist_ok=True)
scene = bpy.context.scene


def material(name, color, rough, metal=0.0, coat=0.0):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*color, 1)
    b.inputs["Roughness"].default_value = rough
    b.inputs["Metallic"].default_value = metal
    b.inputs["Coat Weight"].default_value = coat
    return m


def lathe(name, profile, mat, at=(0, 0, 0), steps=96):
    """Un solido di rotazione dal profilo [(raggio, altezza)]."""
    verts, faces = [], []
    for r, z in profile:
        for i in range(steps):
            a = 2 * math.pi * i / steps
            verts.append((at[0] + r * math.cos(a), at[1] + r * math.sin(a), at[2] + z))
    for j in range(len(profile) - 1):
        for i in range(steps):
            k = (i + 1) % steps
            faces.append((j * steps + i, j * steps + k, (j + 1) * steps + k, (j + 1) * steps + i))
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], faces)
    mesh.shade_smooth()
    o = bpy.data.objects.new(name, mesh)
    o.data.materials.append(mat)
    scene.collection.objects.link(o)
    return o


if what == "persona":
    import gait
    gait.apply(next(o for o in scene.objects if o.type == "ARMATURE"), "stand")
    center, wide, back = Vector((0.0, -0.08, 1.60)), 0.68, 2.2
else:
    for o in list(scene.objects):
        bpy.data.objects.remove(o, do_unlink=True)
    glass = material("vetro", (0.012, 0.035, 0.018), 0.08, coat=1.0)
    body = [(0.0, 0.0), (0.034, 0.0), (0.0375, 0.004), (0.0375, 0.17), (0.036, 0.185), (0.030, 0.203), (0.020, 0.220), (0.0145, 0.236),
            (0.0140, 0.288), (0.0160, 0.289), (0.0160, 0.296), (0.0142, 0.298), (0.0142, 0.302), (0.0, 0.302)]
    lathe("bottiglia", body, glass, (-0.05, 0.02, 0))
    lathe("etichetta", [(0.0378, 0.055), (0.0378, 0.135)], material("carta", (0.78, 0.72, 0.60), 0.75), (-0.05, 0.02, 0))
    lathe("riga", [(0.0380, 0.118), (0.0380, 0.123)], material("oro", (0.83, 0.55, 0.20), 0.25, 1.0), (-0.05, 0.02, 0))
    lathe("capsula", [(0.0147, 0.246), (0.0143, 0.288), (0.0163, 0.289), (0.0163, 0.297), (0.0145, 0.299), (0.0145, 0.3025), (0.0, 0.3025)],
          material("stagnola", (0.30, 0.03, 0.04), 0.35, 0.6), (-0.05, 0.02, 0))
    apple = []
    for i in range(41):
        t = math.pi * i / 40
        r = 0.040 * math.sin(t) * (1 + 0.12 * math.cos(t) * -1)
        z = 0.036 - 0.036 * math.cos(t)
        z -= 0.012 * math.exp(-(r / 0.011) ** 2) * (1 if t > 1.57 else -0.5)
        apple.append((r, z))
    lathe("mela", apple, material("mela", (0.50, 0.035, 0.03), 0.28, coat=0.3), (0.058, -0.045, 0))
    lathe("picciolo", [(0.0016, 0.058), (0.0014, 0.082), (0.0, 0.082)], material("legno", (0.10, 0.05, 0.02), 0.8), (0.058, -0.045, 0))
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, 0.1, 0))
    table = bpy.context.object
    table.scale = (1.6, 0.9, 1)
    table.data.materials.append(material("tavolo", (0.24, 0.15, 0.09), 0.45))
    center, wide, back = Vector((0.0, 0.0, 0.135)), 0.47, 1.6

# lo sfondo grigio
bpy.ops.mesh.primitive_plane_add(size=1, location=(0, WALL, center.z), rotation=(math.pi / 2, 0, 0))
wall = bpy.context.object
wall.scale = (9, 9, 1)
wall.data.materials.append(material("sfondo", (0.30, 0.30, 0.30), 0.95))

scene.world = bpy.data.worlds.new("buio")
scene.world.use_nodes = True
scene.world.node_tree.nodes["Background"].inputs[1].default_value = 0
for o in list(scene.objects):
    if o.type == "LIGHT":
        bpy.data.objects.remove(o, do_unlink=True)
r = scene.render
r.engine = "CYCLES"
scene.cycles.device = "CPU"
scene.cycles.samples = int(os.environ.get("SAMPLES", "16"))
scene.cycles.use_denoising = True
scene.cycles.transparent_max_bounces = 64
scene.cycles.max_bounces = 5
scene.cycles.caustics_reflective = scene.cycles.caustics_refractive = False
scene.cycles.sample_clamp_indirect = 3
r.use_persistent_data = True
r.resolution_x, r.resolution_y, r.resolution_percentage = W, H, 100
r.use_border = False
r.threads_mode = "FIXED"
r.threads = int(os.environ.get("THREADS", "5"))

cam_data = bpy.data.cameras.new("camera")
cam_data.sensor_width = 36
cam_data.lens = 36 * back / wide
cam = bpy.data.objects.new("camera", cam_data)
scene.collection.objects.link(cam)
lift = 0.0 if what == "persona" else 0.22
cam.location = center + Vector((0, -back, lift))
cam.rotation_euler = (center - cam.location).to_track_quat("-Z", "Y").to_euler()
scene.camera = cam

data = bpy.data.lights.new("lampada", "SPOT")
data.shadow_soft_size = 0.05
data.spot_size = math.radians(100)
data.spot_blend = 0.6
# un foglio bianco davanti alla lampada, a DIST, manda 1: irradianza pi greco (uno SPOT fa potenza / (4 pi d^2))
data.energy = math.pi * 4 * math.pi * DIST ** 2
lamp = bpy.data.objects.new("lampada", data)
scene.collection.objects.link(lamp)
temp = os.path.join(out, "_t_%s_%d" % (what, os.getpid()))


def save(name, px, quality):
    img = bpy.data.images.new("x", W, H, alpha=False)
    img.pixels.foreach_set(px.astype(np.float32).ravel())
    scene.view_settings.view_transform = "Standard"
    scene.view_settings.look = "None"
    r.image_settings.file_format = "WEBP"
    r.image_settings.color_mode = "RGB"
    r.image_settings.quality = quality
    img.save_render(os.path.join(folder, name + ".webp"), scene=scene)
    bpy.data.images.remove(img)


def shoot():
    r.image_settings.file_format = "OPEN_EXR"
    r.image_settings.color_mode = "RGBA"
    r.image_settings.color_depth = "32"
    r.filepath = temp + ".exr"
    bpy.ops.render.render(write_still=True)
    img = bpy.data.images.load(temp + ".exr")
    px = np.empty(W * H * 4, dtype=np.float32)
    img.pixels.foreach_get(px)
    bpy.data.images.remove(img)
    os.remove(temp + ".exr")
    return px.reshape(-1, 4)


def lit(name, at, to):
    if os.path.exists(os.path.join(folder, name + ".webp")):
        return
    lamp.location = at
    lamp.rotation_euler = (to - at).to_track_quat("-Z", "Y").to_euler()
    px = shoot()
    px[:, :3] = np.sqrt(np.clip(px[:, :3] / FULL, 0, 1))
    px[:, 3] = 1
    save(name, px, 98 if name[0] == "s" else 82)  # sullo sfondo liscio la compressione si vedrebbe
    print("FATTA", name, flush=True)


jobs = [(a, e) for e, step in RINGS.items() for a in range(0, 360, step)] + [(0, 90)] + [("s", i) for i in range(5)] + [("m", 0)]
if "ONLY" in os.environ:
    jobs = [tuple(int(v) if v.lstrip("-").isdigit() else v for v in j.split(":")) for j in os.environ["ONLY"].split(",")]
part, parts = [int(v) for v in os.environ.get("PART", "0/1").split("/")]
for a, e in jobs[part::parts]:
    if a == "s":        # puntata sullo sfondo, da dietro il soggetto: da sinistra a destra della camera
        x = (e - 2) * 0.6
        lit("s%d" % e, Vector((x, WALL - 1.0, center.z - 0.25)), Vector((x, WALL, center.z)))
    elif a == "m":      # dov'è lo sfondo: bianco; il soggetto nero
        wall.hide_render = True
        r.film_transparent = True
        px = shoot()
        r.film_transparent = False
        wall.hide_render = False
        px[:, :3] = 1 - np.clip(px[:, 3:4], 0, 1)
        px[:, 3] = 1
        save("m", px, 90)
    else:               # 0 davanti (dalla camera), 90 a destra di chi guarda, 180 dietro
        t, u = math.radians(a), math.radians(e)
        d = Vector((math.sin(t) * math.cos(u), -math.cos(t) * math.cos(u), math.sin(u)))
        lit("e%d_a%d" % (e, a), center + d * DIST, center)
print("FINE", flush=True)
