# La foto di un esempio: apre il .blend di volto.py, mette maglia (maglia.py), capelli (chioma.py), perle, luce da
# finestra e la macchina dove stava quella del riferimento; lo sfondo resta trasparente (lo mette monta.py).
#   python ../linux/bl.py <cartella>/A.blend scena.py A1 <cartella>      (A1, A2, B1, B2)
# Variabili: ALTO (altezza in pixel, 990), CAMPIONI (48), LISCIA (0: senza antirumore, i fili restano netti), VISTE («0,30»: gradi attorno alla testa), NUDA (senza capelli).
import bpy, os, sys, math
import numpy as np
from mathutils import Vector, Matrix

HERE = os.getcwd()
sys.path.insert(0, HERE)
import maglia, chioma

NAME, WORK = sys.argv[sys.argv.index("--") + 1:][:2]
WHO = {"A1": "A", "A2": "A", "B1": "B1", "B2": "B2"}[NAME]
d = np.load(os.path.join(WORK, WHO + ".npz"))
s, R, t = float(d["s"]), d["R"], d["t"]


def world(px, py, depth=0.0):
    """Un punto del riferimento (in pixel, [depth] nella stessa misura, positivo lontano) nello spazio della testa."""
    return s * R @ np.array([px, depth, -py], float) + t


scene = bpy.context.scene
for o in list(scene.objects):
    if o.type in ("LIGHT", "CAMERA"):
        bpy.data.objects.remove(o)

maglia.make(d, "panna" if WHO == "A" else "bianca")
if not os.environ.get("NUDA"):
    chioma.make(NAME, d, world)
if WHO != "A":
    chioma.pearls(d)

# il riquadro del riferimento che si fotografa: centro e altezza in pixel (la larghezza è 0,707 dell'altezza)
cx, cy, high = {"A": (242, 343, 687), "B1": (156, 262, 455), "B2": (764, 278, 500)}[WHO]
aim = Vector(world(cx, cy))
tall = s * high
view = Vector(R @ np.array([0.0, -1.0, 0.0]))
up = Vector(R @ np.array([0.0, 0.0, 1.0]))
if WHO != "A":  # la testa del riferimento B è inclinata: se ne tiene solo un poco
    up = up.lerp(Vector((0, 0, 1)), 0.6).normalized()
    view = view.lerp(Vector((0, -1, 0)), 0.3).normalized()

w = bpy.data.worlds.new("w")
scene.world = w
w.use_nodes = True
bg = w.node_tree.nodes["Background"]
bg.inputs[0].default_value = (0.80, 0.77, 0.73, 1)
bg.inputs[1].default_value = 0.62


def area(at, size, energy, color):
    a = bpy.data.lights.new("a", "AREA")
    a.size, a.energy, a.color = size, energy, color
    o = bpy.data.objects.new("a", a)
    scene.collection.objects.link(o)
    o.location = at
    o.rotation_euler = (aim - Vector(at)).to_track_quat("-Z", "Y").to_euler()


c = aim
area(c + Vector((-1.25, -1.15, 0.45)), 1.3, 17, (1.0, 0.96, 0.92))   # la finestra
area(c + Vector((1.4, -1.1, 0.05)), 1.6, 5, (1.0, 0.95, 0.90))       # il riempimento
area(c + Vector((0.9, 0.9, 0.75)), 0.6, 14, (1.0, 0.88, 0.76))       # il filo di luce sui capelli
area(c + Vector((-0.5, 0.5, 1.0)), 0.6, 8, (1.0, 0.92, 0.84))

cd = bpy.data.cameras.new("c")
cam = bpy.data.objects.new("c", cd)
scene.collection.objects.link(cam)
scene.camera = cam
DIST = 2.2
cd.sensor_fit, cd.sensor_height = "VERTICAL", 36
cd.lens = 36 * DIST / tall

r = scene.render
r.engine = "CYCLES"
scene.cycles.device = "CPU"
scene.cycles.samples = int(os.environ.get("CAMPIONI", "48"))
scene.cycles.use_denoising = os.environ.get("LISCIA", "1") == "1"
scene.cycles.transparent_max_bounces = 32
r.resolution_y = int(os.environ.get("ALTO", "990"))
r.resolution_x = round(r.resolution_y * 700 / 990)
r.film_transparent = True
scene.view_settings.view_transform = "Standard"
scene.view_settings.look = "None"
r.image_settings.file_format, r.image_settings.color_mode = "PNG", "RGBA"
head = Vector(d["head"])
for angle in os.environ.get("VISTE", "0,30").split(","):
    turn = Matrix.Rotation(math.radians(-float(angle)), 3, "Z")
    # di tre quarti si gira attorno al collo, tenendo la testa nel mezzo
    target = aim if angle == "0" else aim + (turn @ (head - aim) - (head - aim)) * 0.0 + Vector((0, 0.02, 0))
    v = turn @ view
    u = turn @ up
    cam.location = target + v * DIST
    z = v.normalized()
    x = u.cross(z).normalized()
    y = z.cross(x)
    cam.rotation_euler = Matrix((x, y, z)).transposed().to_euler()
    r.filepath = os.path.join(WORK, "%s_%s.png" % (NAME, angle))
    bpy.ops.render.render(write_still=True)
