# Il viso preso dal riferimento (vedi LEGGIMI.md, «Come si fanno adesso»): la testa di MakeHuman viene piegata perché i
# suoi 468 punti (riconosciuti da punti.py) cadano dove cadono quelli del riferimento, e il viso del riferimento è
# proiettato sulla pelle. Salva un .blend con la persona ferma, senza capelli né maglia (li mette scena.py).
#   python ../linux/bl.py - volto.py A <cartella di lavoro>      (A, B1 o B2)
# Vuole le variabili PUNTI (il python con ai-edge-litert) e MODELLO (face_landmark.tflite), vedi punti.py.
import bpy, os, sys, subprocess, math, json
import numpy as np
from mathutils import Vector
from mathutils.kdtree import KDTree
from mathutils.bvhtree import BVHTree
from scipy.interpolate import RBFInterpolator
from scipy.ndimage import gaussian_filter
from bl_ext.user_default.mpfb.services.humanservice import HumanService
from bl_ext.user_default.mpfb.services.locationservice import LocationService
from bl_ext.user_default.mpfb.services.targetservice import TargetService

HERE = os.getcwd()
sys.path.insert(0, HERE)
import gait

WHO, WORK = sys.argv[sys.argv.index("--") + 1:][:2]
WORK = os.path.abspath(WORK)

# file del riferimento, dove cercare il viso (centro x, y, lato), forme di partenza
REF = {"A": ("riferimento_A.jpg", (245, 200, 260)),
       "B1": ("riferimento_B.jpg", (165, 185, 200)),
       "B2": ("riferimento_B.jpg", (775, 195, 200))}[WHO]

SHAPE = {"head-oval": .6, "head-round": .25, "chin-width-decr": .4, "chin-height-decr": .15, "head-fat-decr": .1,
         "cheek-bones-incr": .25, "cheek-volume-incr": .15, "nose-scale-horiz-decr": .3, "nose-width2-decr": .25,
         "eye-scale-incr": .25, "eye-bag-decr": .6, "forehead-scale-vert-decr": .25, "neck-scale-horiz-decr": .45,
         "measure-shoulder-dist-decr": .9, "ear-scale-decr": .5, "ear-trans-backward": .3, "mouth-upperlip-volume-incr": .25, "mouth-lowerlip-volume-incr": .3}
if WHO != "A":
    SHAPE.update({"head-round": 0.0, "cheek-bones-incr": .55, "cheek-volume-incr": 0.0, "chin-bones-decr": .2,
                  "mouth-upperlip-volume-incr": .45, "mouth-lowerlip-volume-incr": .5})

S, C = 0.42, Vector((0, 0, 0))  # la foto per i punti: ortogonale, larga S metri, centrata in C
N = 720

# ---------------------------------------------------------------- la persona
for o in list(bpy.data.objects):
    bpy.data.objects.remove(o, do_unlink=True)
macro = {"gender": 0.0, "age": 0.48, "muscle": 0.5, "weight": 0.45, "proportions": 0.65, "height": 0.5, "cupsize": 0.28,
         "firmness": 0.55, "race": {"asian": .05, "caucasian": .9, "african": .05}}
base = HumanService.create_human(macro_detail_dict=macro)
stack = []
for n, v in SHAPE.items():
    for p in ("", "l-", "r-"):
        f = TargetService.target_full_path(p + n)
        if v and f and os.path.basename(f) == p + n + ".target.gz":
            stack.append({"target": p + n, "value": v})
TargetService.bulk_load_targets(base, stack)
HumanService.add_builtin_rig(base, "game_engine")
data = LocationService.get_user_data()
for kind, folder, asset in [("eyes", "high-poly", "Eyes"), ("eyelashes", "eyelashes01", "Eyelashes"),
                            ("eyebrows", "eyebrow001", "Eyebrows")]:
    d = os.path.join(data, kind, folder)
    HumanService.add_mhclo_asset(os.path.join(d, next(f for f in os.listdir(d) if f.endswith(".mhclo"))), base,
                                 asset_type=asset, subdiv_levels=0)
rig = next(o for o in bpy.data.objects if o.type == "ARMATURE")
base = next(o for o in bpy.data.objects if o.type == "MESH" and "." not in o.name)
gait.apply(rig, "stand")
bpy.context.view_layer.update()


def bone(name):
    return rig.matrix_world @ rig.pose.bones[name].head


joints = {n: tuple(bone(n)) for n in ("neck_01", "head", "upperarm_l", "upperarm_r", "lowerarm_l", "lowerarm_r", "hand_l")}
dg = bpy.context.evaluated_depsgraph_get()
meshes = [o for o in bpy.data.objects if o.type == "MESH"]
baked = []
for o in meshes:
    m = bpy.data.meshes.new_from_object(o.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg)
    m.transform(o.matrix_world)
    kind = "occhi" if o.name.endswith("high-poly") else "ciglia" if "eyelashes" in o.name else "brow" if "eyebrow" in o.name else "pelle"
    baked.append((kind, m, list(o.data.materials)))
for o in list(bpy.data.objects):
    bpy.data.objects.remove(o, do_unlink=True)
obj = {}
for kind, m, mats in baked:
    o = bpy.data.objects.new(kind, m)
    bpy.context.scene.collection.objects.link(o)
    obj[kind] = o


def coords(o):
    a = np.empty(len(o.data.vertices) * 3)
    o.data.vertices.foreach_get("co", a)
    return a.reshape(-1, 3)


def put(o, co):
    o.data.vertices.foreach_set("co", co.astype(np.float32).ravel())
    o.data.update()


def subdivide(o):
    mod = o.modifiers.new("s", "SUBSURF")
    mod.levels = mod.render_levels = 1
    dg = bpy.context.evaluated_depsgraph_get()
    m = bpy.data.meshes.new_from_object(o.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg)
    o.modifiers.clear()
    o.data = m


subdivide(obj["pelle"])
for o in obj.values():
    for p in o.data.polygons:
        p.use_smooth = True

# la pelle prima di piegarla: serve a ../b1.py per rimetterla su uno scheletro
prima = coords(obj["pelle"]).copy()
prima_occhi, prima_ciglia = coords(obj["occhi"]).copy(), coords(obj["ciglia"]).copy()
eyes = coords(obj["occhi"])
C = Vector((0, float(eyes[:, 1].mean()), float(eyes[:, 2].mean()) - 0.035))


# ---------------------------------------------------------------- la foto per riconoscere i punti
def plain(name, color, tex=None):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*color, 1)
    b.inputs["Roughness"].default_value = 0.6
    if tex:
        t = m.node_tree.nodes.new("ShaderNodeTexImage")
        t.image = bpy.data.images.load(tex)
        m.node_tree.links.new(t.outputs[0], b.inputs["Base Color"])
    return m


def only(o, mat):
    o.data.materials.clear()
    o.data.materials.append(mat)
    for p in o.data.polygons:
        p.material_index = 0


skin_dir = os.path.join(data, "skins", "young_caucasian_female")
skin_png = os.path.join(skin_dir, next(f for f in os.listdir(skin_dir) if f.endswith(".png")))
eye_png = os.path.join(data, "eyes", "materials", "brownlight_eye.png")
only(obj["pelle"], plain("pelle", (1, 1, 1), skin_png))
only(obj["occhi"], plain("occhi", (1, 1, 1), eye_png))
only(obj["ciglia"], plain("ciglia", (0.02, 0.012, 0.01)))
only(obj["brow"], plain("brow", (0.05, 0.03, 0.02)))


def alpha(mat, path):
    t = mat.node_tree
    a = t.nodes.new("ShaderNodeTexImage")
    a.image = bpy.data.images.load(path)
    t.links.new(a.outputs["Alpha"], t.nodes["Principled BSDF"].inputs["Alpha"])


def find_png(kind, folder):
    d = os.path.join(data, kind, folder)
    return os.path.join(d, folder + ".png")


alpha(obj["ciglia"].data.materials[0], find_png("eyelashes", "eyelashes01"))
# ciglia leggere: quelle dipinte nella foto ci sono già
lt = obj["ciglia"].data.materials[0].node_tree
half = lt.nodes.new("ShaderNodeMath")
half.operation, half.inputs[1].default_value = "MULTIPLY", 0.55
link = lt.nodes["Principled BSDF"].inputs["Alpha"].links[0]
lt.links.new(link.from_socket, half.inputs[0])
lt.links.new(half.outputs[0], lt.nodes["Principled BSDF"].inputs["Alpha"])
alpha(obj["brow"].data.materials[0], find_png("eyebrows", "eyebrow001"))


def photo(path):
    s = bpy.context.scene
    for o in [o for o in s.objects if o.type in ("LIGHT", "CAMERA")]:
        bpy.data.objects.remove(o)
    s.world = bpy.data.worlds.new("w")
    s.world.use_nodes = True
    bg = s.world.node_tree.nodes["Background"]
    bg.inputs[0].default_value = (0.6, 0.6, 0.6, 1)
    cd = bpy.data.cameras.new("c")
    cd.type, cd.ortho_scale = "ORTHO", S
    cam = bpy.data.objects.new("c", cd)
    s.collection.objects.link(cam)
    cam.location, cam.rotation_euler = C + Vector((0, -2, 0)), (math.pi / 2, 0, 0)
    s.camera = cam
    sun = bpy.data.lights.new("s", "SUN")
    sun.energy, sun.angle = 1.6, 0.8
    lo = bpy.data.objects.new("s", sun)
    s.collection.objects.link(lo)
    lo.rotation_euler = (math.radians(55), 0, math.radians(-25))
    r = s.render
    r.engine = "CYCLES"
    s.cycles.samples, s.cycles.use_denoising = 12, True
    r.resolution_x = r.resolution_y = N
    s.view_settings.view_transform = "Standard"
    r.image_settings.file_format = "PNG"
    r.filepath = path
    bpy.ops.render.render(write_still=True)


def detect(path, box, name):
    out = os.path.join(WORK, name + ".npy")
    subprocess.run([os.environ["PUNTI"], "-I", os.path.join(HERE, "punti.py"), os.environ["MODELLO"], path,
                    *map(str, box), out], check=True)
    return np.load(out)


ref_path = os.path.join(HERE, REF[0])
ref = detect(ref_path, REF[1], WHO + "_rif")


def space(p):
    """I punti dell'immagine (x, y in pixel, z) come punti nello spazio di Blender: x a destra, y lontano, z in su."""
    return np.c_[p[:, 0], p[:, 2], -p[:, 1]]


# i punti che cambiano poco con l'espressione e coi capelli: servono ad allineare le due teste
RIGID = [33, 133, 362, 263, 168, 6, 197, 195, 5, 4, 1, 2, 10, 151, 9, 8, 234, 454, 127, 356, 93, 323, 152]
MOUTH_EYES = [33, 133, 362, 263, 159, 145, 386, 374, 61, 291, 0, 17, 13, 14, 1, 2, 98, 327, 152]
L_EYE = [33, 133, 159, 145, 153, 158, 144, 160]
R_EYE = [362, 263, 386, 374, 380, 385, 373, 387]
OVAL = [10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288, 397, 365, 379, 378, 400, 377, 152, 148, 176, 149,
        150, 136, 172, 58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109]


def align(q, p, w):
    """La somiglianza s, R, t che porta [q] su [p] (Umeyama pesato)."""
    w = w / w.sum()
    mq, mp = (w[:, None] * q).sum(0), (w[:, None] * p).sum(0)
    a, b = q - mq, p - mp
    U, D, Vt = np.linalg.svd((w[:, None] * b).T @ a)
    E = np.diag([1, 1, np.sign(np.linalg.det(U @ Vt))])
    R = U @ E @ Vt
    s = np.trace(np.diag(D) @ E) / (w[:, None] * a ** 2).sum()
    return s, R, mp - s * R @ mq


weight = np.full(468, 0.05)
weight[RIGID] = 1.0

for it in range(4):
    path = os.path.join(WORK, "%s_punti%d.png" % (WHO, it))
    photo(path)
    det = detect(path, (N / 2, N / 2, N * 0.7), "%s_punti%d" % (WHO, it))
    k = S / N
    model = np.c_[C.x + (det[:, 0] - N / 2) * k, C.y + det[:, 2] * k, C.z - (det[:, 1] - N / 2) * k]
    s, R, t = align(space(ref), model, weight)
    goal = s * space(ref) @ R.T + t
    move = goal - model
    move[:, 1] *= 0.35  # la profondità dei punti è poco sicura
    front = move.copy()
    err = np.linalg.norm(move[:, [0, 2]], axis=1)
    print("FIT", it, "errore medio mm", round(err.mean() * 1000, 2), "bocca e occhi", round(err[MOUTH_EYES].mean() * 1000, 2), flush=True)
    if it == 3:
        break
    # dove stanno i punti sulla testa: un raggio da davanti
    pelle = obj["pelle"]
    co = coords(pelle)
    tree = BVHTree.FromPolygons([Vector(v) for v in co], [tuple(p.vertices) for p in pelle.data.polygons])
    trust = np.ones(468)
    for i, q in ((10, .4), (338, .4), (109, .4), (297, .35), (67, .35), (332, .3), (103, .3), (284, .25), (54, .25), (251, .25), (21, .25),
                 (389, .35), (162, .35), (356, .45), (127, .45), (454, .55), (234, .55), (323, .65), (93, .65), (361, .8), (132, .8),
                 (368, .4), (139, .4), (301, .4), (71, .4), (298, .4), (68, .4), (264, .5), (34, .5), (447, .55), (227, .55)):
        trust[i] = q
    at, val = [], []
    for i in range(468):
        hit = tree.ray_cast(Vector((model[i, 0], C.y - 1.0, model[i, 2])), Vector((0, 1, 0)))[0]
        if hit is not None:
            at.append(hit)
            val.append(front[i] * trust[i])
    at, val = np.array(at), np.array(val)
    head = np.array(joints["head"])
    # fermi: la nuca, la cima, il collo
    rng = np.random.default_rng(1)
    near = co[(co[:, 2] > joints["neck_01"][2] - 0.04)]
    face_d = np.array([np.min(np.linalg.norm(at - v, axis=1)) for v in near[::7]])
    anchors = near[::7][face_d > 0.035]
    anchors = anchors[rng.permutation(len(anchors))[:500]]
    pts = np.r_[at, anchors]
    vals = np.r_[val, np.zeros((len(anchors), 3))]
    f = RBFInterpolator(pts, vals, kernel="thin_plate_spline", smoothing=2e-5 if it == 0 else 6e-6)
    low = joints["neck_01"][2] - 0.03

    def warp(v):
        out = v.copy()
        sel = v[:, 2] > low
        fade = np.clip((v[sel, 2] - low) / 0.06, 0, 1)[:, None]
        out[sel] = v[sel] + f(v[sel]) * fade
        return out

    eyes = coords(obj["occhi"])
    for name in ("pelle", "ciglia", "brow"):
        put(obj[name], warp(coords(obj[name])))
    # gli occhi non si deformano: si spostano con le loro palpebre
    for side, idx in ((eyes[:, 0] < 0, L_EYE), (eyes[:, 0] >= 0, R_EYE)):
        d = move[idx].mean(0)
        d[1] = f(eyes[side].mean(0)[None])[0, 1]
        eyes[side] += d
    put(obj["occhi"], eyes)

# ---------------------------------------------------------------- i due lati del viso uguali
# La foto è di tre quarti e storta: di faccia gli occhi venivano diversi uno dall'altro. Per la B1, quella dell'app, si
# tiene il lato che nella foto si vede meglio (quello di destra guardandola) e l'altro è il suo specchio: forma, occhi,
# ciglia e foto sulla pelle. Nel mezzo i due lati si fondono, se no resterebbe una cucitura.
MIRROR = np.array([-1.0, 1.0, 1.0])


def twin(before):
    """Per ogni vertice il suo gemello dall'altra parte, prima di piegare la testa."""
    tree = KDTree(len(before))
    for i, q in enumerate(before):
        tree.insert(q, i)
    tree.balance()
    return np.array([tree.find(q * MIRROR)[1] for q in before])


def symmetric(o, before):
    other = twin(before)
    move = coords(o) - before
    flipped = move[other] * MIRROR
    k = np.clip(np.abs(before[:, 0]) / 0.012, 0, 1)[:, None]
    one_side = np.where(before[:, :1] >= 0, move, flipped)
    put(o, before + one_side * k + (move + flipped) / 2 * (1 - k))


# di ogni vertice della pelle, quello da cui prende la foto: sé stesso, o il gemello dal lato buono
source = np.arange(len(prima))
if WHO == "B1":
    source = np.where(prima[:, 0] >= 0, source, twin(prima))
    symmetric(obj["pelle"], prima)
    symmetric(obj["ciglia"], prima_ciglia)
    symmetric(obj["occhi"], prima_occhi)
    # uno sguardo dritto: coi due occhi specchiati l'iride pareva un filo verso il naso
    e = coords(obj["occhi"])
    for side, turn in ((e[:, 0] >= 0, 3.0), (e[:, 0] < 0, -3.0)):
        a = math.radians(turn)
        centre = (e[side].max(0) + e[side].min(0)) / 2
        e[side] = (e[side] - centre) @ np.array([[math.cos(a), math.sin(a), 0], [-math.sin(a), math.cos(a), 0], [0, 0, 1]]) + centre
    put(obj["occhi"], e)

# ---------------------------------------------------------------- la pelle del riferimento
img = bpy.data.images.load(ref_path)
W, H = img.size
rgb = np.array(img.pixels[:], dtype=np.float64).reshape(H, W, 4)[::-1, :, :3]

yy, xx = np.mgrid[0:H, 0:W]


def inside(poly):
    m = np.zeros((H, W), bool)
    x, y = poly[:, 0], poly[:, 1]
    j = len(poly) - 1
    for i in range(len(poly)):
        cross = ((y[i] > yy) != (y[j] > yy)) & (xx < (x[j] - x[i]) * (yy - y[i]) / (y[j] - y[i] + 1e-9) + x[i])
        m ^= cross
        j = i
    return m


oval = inside(ref[OVAL, :2])
face_w = np.linalg.norm(ref[454, :2] - ref[234, :2])
lum = rgb @ np.array([0.3, 0.6, 0.1])
# pelle: dentro l'ovale e non coperta dai capelli (più scuri e meno rossi), occhi, sopracciglia e bocca a parte
features = np.zeros((H, W), bool)
for idx in ([33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246],
            [362, 382, 381, 380, 374, 373, 390, 249, 263, 466, 388, 387, 386, 385, 384, 398],
            [70, 63, 105, 66, 107, 55, 65, 52, 53, 46], [336, 296, 334, 293, 300, 276, 283, 282, 295, 285],
            [61, 185, 40, 39, 37, 0, 267, 269, 270, 409, 291, 375, 321, 405, 314, 17, 84, 181, 91, 146]):
    features |= inside(ref[idx, :2])
skin = oval & ~features & (lum > np.median(lum[oval]) * 0.62)
# le ombre più morbide si spianano: la luce la rimette la scena
sigma = face_w * 0.16
low = gaussian_filter(lum * skin, sigma) / np.maximum(gaussian_filter(skin * 1.0, sigma), 1e-6)
ref_l = np.median(lum[skin])
gain = np.clip((ref_l / np.maximum(low, 1e-3)) ** 0.55, 0.85, 1.35)
gain = np.where(gaussian_filter(skin * 1.0, sigma) > 0.02, gain, 1.0)
flat = np.clip(rgb * gain[:, :, None], 0, 1)
color = np.median(flat[skin], axis=0)
cheek = np.median(flat[skin & (lum < np.percentile(lum[skin], 80))], axis=0)
print("PELLE", color.round(3), cheek.round(3))
# dove la foto ha capelli (o sfondo) al posto della pelle, si riempie con la pelle vicina
core = gaussian_filter(skin * 1.0, 1.0) > 0.6
sm = face_w * 0.05
around = np.stack([gaussian_filter(flat[:, :, c] * core, sm) for c in range(3)], -1)
around /= np.maximum(gaussian_filter(core * 1.0, sm), 1e-6)[:, :, None]
wide = gaussian_filter(core * 1.0, sm)[:, :, None]
above = skin & (yy < ref[168, 1] - face_w * 0.12)
far_color = np.where((yy < ref[168, 1])[:, :, None], np.median(flat[above], axis=0), color)
around = np.where(wide > 0.02, around, far_color)
dark = (lum * gain[:, :] < ref_l * 0.68) & ~inside(ref[[70, 63, 105, 66, 107, 9, 336, 296, 334, 293, 300, 454, 361, 288, 397,
                                                         365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136, 172, 58,
                                                         132, 234], :2])
mix = gaussian_filter((dark | ~oval) * 1.0, face_w * 0.012)[:, :, None]
flat = flat * (1 - mix) + around * mix
middle = ref[[168, 6, 1, 152], 0].mean()
side = np.clip((np.abs(xx - middle) / face_w - 0.27) / 0.12, 0, 1)
shade = (side * np.clip((ref_l * 0.97 - flat @ np.array([0.3, 0.6, 0.1])) / (ref_l * 0.12), 0, 1))
# anche in cima alla fronte: l'ombra rossa dei capelli della foto non serve, i capelli qui sono altri
turn = (ref[10, :2] - ref[152, :2]) / np.linalg.norm(ref[10, :2] - ref[152, :2])
tall = ((xx - ref[168, 0]) * turn[0] + (yy - ref[168, 1]) * turn[1]) / face_w
edge_of = np.clip((np.hypot(xx - middle, np.minimum(0, yy - ref[168, 1])) / face_w - 0.30) / 0.12, 0, 1)
shade = np.maximum(shade, np.clip((tall - 0.16) / 0.08, 0, 1) * edge_of)
shade = np.where(gaussian_filter(features * 1.0, 3) > 0.05, 0, shade)
shade = gaussian_filter(shade, face_w * 0.015)[:, :, None]
flat = flat * (1 - shade) + color * shade
# le ciglia della foto, ingrandite, facevano macchie viola: scure sì, ma mai fredde
flat[:, :, 1] = np.minimum(flat[:, :, 1], flat[:, :, 0] * 0.74)
flat[:, :, 2] = np.minimum(flat[:, :, 2], flat[:, :, 0] * 0.58)
# all'angolo esterno degli occhi le ciglia della foto erano una macchia scura: lì torna la pelle vicina
tone = flat @ np.array([0.3, 0.6, 0.1])
clean = (oval & ~features & (tone > ref_l * 0.85)) * 1.0
near = np.stack([gaussian_filter(flat[:, :, c] * clean, face_w * 0.03) for c in range(3)], -1)
near /= np.maximum(gaussian_filter(clean, face_w * 0.03), 1e-6)[:, :, None]
for corner, inner in ((33, 133), (263, 362)):
    out_dir = (ref[corner, :2] - ref[inner, :2]) / np.linalg.norm(ref[corner, :2] - ref[inner, :2])
    c = ref[corner, :2] + out_dir * face_w * 0.035
    spot = np.clip((0.075 - np.hypot(xx - c[0], yy - c[1]) / face_w) / 0.03, 0, 1)
    spot *= np.clip((ref_l * 0.92 - tone) / (ref_l * 0.2), 0, 1) * 0.92
    spot = gaussian_filter(spot, face_w * 0.006)[:, :, None]
    flat = flat * (1 - spot) + near * spot
    if WHO == "B1":  # e sotto l'angolo restava un'ombra, che da vicino pareva un occhio pesto
        c = ref[corner, :2] + np.array([0.0, face_w * 0.06]) - out_dir * face_w * 0.03
        under = np.clip((0.085 - np.hypot(xx - c[0], (yy - c[1]) * 1.6) / face_w) / 0.05, 0, 1) * (yy > ref[corner, 1] + face_w * 0.02)
        under *= np.clip((ref_l * 0.98 - tone) / (ref_l * 0.18), 0, 1) * 0.8
        under = gaussian_filter(under, face_w * 0.008)[:, :, None]
        flat = flat * (1 - under) + near * under
out = bpy.data.images.new("foto", W, H, alpha=True)
px = np.ones((H, W, 4), np.float32)
px[:, :, :3] = flat[::-1]
out.pixels.foreach_set(px.ravel())
out.filepath_raw = os.path.join(WORK, WHO + "_foto.png")
out.file_format = "PNG"
out.save()
eye_img = bpy.data.images.load(ref_path)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


up = ref[10, :2] - ref[152, :2]
up /= np.linalg.norm(up)
forehead = ref[OVAL, :2].copy()
height = (forehead - ref[168, :2]) @ up
forehead += up * np.clip(height, 0, None)[:, None] * 0.6
edge = gaussian_filter((oval | inside(forehead)) * 1.0, face_w * 0.045)


def project(co):
    q = (co - t) @ R / s
    return np.c_[q[:, 0], -q[:, 2]]


def layer(o, weights, take=None):
    m = o.data
    co = coords(o)
    p = project(co)
    if take is not None:
        p, weights = p[take], weights[take]
    uv = m.uv_layers.new(name="foto")
    loops = np.empty(len(m.loops), int)
    m.loops.foreach_get("vertex_index", loops)
    a = np.c_[p[:, 0] / W, 1 - p[:, 1] / H][loops]
    uv.data.foreach_set("uv", a.astype(np.float32).ravel())
    att = m.attributes.new("peso", "FLOAT", "POINT")
    att.data.foreach_set("value", weights.astype(np.float32))
    m.uv_layers[0].active_render = True


pelle = obj["pelle"]
co = coords(pelle)
nor = np.empty(len(co) * 3)
pelle.data.vertices.foreach_get("normal", nor)
nor = nor.reshape(-1, 3)
view = R @ np.array([0.0, -1.0, 0.0])  # da dove guardava chi ha fatto il riferimento
p = project(co)
i = np.clip(p[:, 1].astype(int), 0, H - 1)
j = np.clip(p[:, 0].astype(int), 0, W - 1)
ye = float(coords(obj["occhi"])[:, 1].mean())
w = smooth(0.12, 0.55, nor @ view) * smooth(0.42, 0.85, edge[i, j]) * (1 - smooth(ye + 0.055, ye + 0.085, co[:, 1]))
far = np.abs(p[:, 0] - ref[[168, 6, 1, 152], 0].mean()) / face_w
w *= 1 - smooth(0.30, 0.50, far)
w *= smooth(joints["neck_01"][2] + 0.0, joints["neck_01"][2] + 0.04, co[:, 2])
# le sopracciglia intere, anche la punta che arriva vicino ai capelli
for idx in ([70, 63, 105, 66, 107, 55, 65, 52, 53, 46], [336, 296, 334, 293, 300, 276, 283, 282, 295, 285]):
    ring = gaussian_filter(inside(ref[idx, :2]) * 1.0, face_w * 0.02)
    w = np.maximum(w, smooth(0.05, 0.45, ring[i, j]) * (co[:, 1] < ye + 0.06) * (1 - smooth(0.46, 0.54, far)))
# dentro la bocca e nelle pieghe delle palpebre la foto va anche dove la pelle è girata: niente fessure nere
for idx in ([61, 185, 40, 39, 37, 0, 267, 269, 270, 409, 291, 375, 321, 405, 314, 17, 84, 181, 91, 146],
            [33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246],
            [362, 382, 381, 380, 374, 373, 390, 249, 263, 466, 388, 387, 386, 385, 384, 398]):
    ring = gaussian_filter(inside(ref[idx, :2]) * 1.0, face_w * 0.012)
    w = np.maximum(w, smooth(0.05, 0.3, ring[i, j]) * (co[:, 1] < ye + 0.035))
layer(pelle, w, source)
w = w[source]
layer(obj["occhi"], np.ones(len(obj["occhi"].data.vertices)))

# il colore del corpo come quello del viso
tex = bpy.data.images.load(skin_png)
tw, th = tex.size
ta = np.array(tex.pixels[:], dtype=np.float32).reshape(th, tw, 4)[:, :, :3]
loops = np.empty(len(pelle.data.loops), int)
pelle.data.loops.foreach_get("vertex_index", loops)
uvs = np.empty(len(pelle.data.loops) * 2)
pelle.data.uv_layers[0].data.foreach_get("uv", uvs)
uvs = uvs.reshape(-1, 2)
sel = w[loops] > 0.9
body = np.median(ta[np.clip((uvs[sel, 1] * th).astype(int), 0, th - 1), np.clip((uvs[sel, 0] * tw).astype(int), 0, tw - 1)], axis=0)
print("CORPO", body.round(3))


def linear(c):
    c = np.asarray(c, float)
    return np.where(c < 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


tint = linear(color) / linear(body)
# la pelle dipinta di MakeHuman cambia colore da zona a zona: la si avvicina al suo colore medio, e non si vede dove finisce il viso
paint = np.array(tex.pixels[:], dtype=np.float32).reshape(th, tw, 4)
paint[:, :, :3] = body + (paint[:, :, :3] - body) * 0.45
even = bpy.data.images.new("pelle_pari", tw, th, alpha=True)
even.pixels.foreach_set(paint.ravel())
even.filepath_raw = os.path.join(WORK, WHO + "_pelle.png")
even.file_format = "PNG"
even.save()


GOLD = (0.86, 0.76, 0.68)


def skin_material(name, base_path, tint, photo, rough, sss):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    b = n["Principled BSDF"]
    a = n.new("ShaderNodeTexImage")
    a.image = bpy.data.images.load(base_path)
    mul = n.new("ShaderNodeVectorMath")
    mul.operation = "MULTIPLY"
    l.new(a.outputs[0], mul.inputs[0])
    mul.inputs[1].default_value = tuple(tint)
    uv = n.new("ShaderNodeUVMap")
    uv.uv_map = "foto"
    f = n.new("ShaderNodeTexImage")
    f.image, f.extension, f.interpolation = photo, "EXTEND", "Cubic"
    l.new(uv.outputs[0], f.inputs[0])
    at = n.new("ShaderNodeAttribute")
    at.attribute_name = "peso"
    mx = n.new("ShaderNodeMix")
    mx.data_type = "RGBA"
    l.new(at.outputs["Fac"], mx.inputs["Factor"])
    l.new(mul.outputs[0], mx.inputs["A"])
    l.new(f.outputs[0], mx.inputs["B"])
    gold = n.new("ShaderNodeVectorMath")  # un po' più dorata: al sole della scena schiariva troppo
    gold.operation = "MULTIPLY"
    gold.inputs[1].default_value = GOLD if sss else (1, 1, 1)
    l.new(mx.outputs["Result"], gold.inputs[0])
    l.new(gold.outputs[0], b.inputs["Base Color"])
    b.inputs["Roughness"].default_value = rough
    b.inputs["Specular IOR Level"].default_value = 0.35
    if sss:
        b.subsurface_method = "RANDOM_WALK_SKIN"
        b.inputs["Subsurface Weight"].default_value = 1.0
        b.inputs["Subsurface Radius"].default_value = (1.0, 0.45, 0.25)
        b.inputs["Subsurface Scale"].default_value = sss
    # la grana della pelle
    noise = n.new("ShaderNodeTexNoise")
    noise.inputs["Scale"].default_value = 900
    coord = n.new("ShaderNodeTexCoord")
    l.new(coord.outputs["Object"], noise.inputs["Vector"])
    bump = n.new("ShaderNodeBump")
    bump.inputs["Strength"].default_value = 0.12 if sss else 0.0
    bump.inputs["Distance"].default_value = 0.0006
    l.new(noise.outputs["Fac"], bump.inputs["Height"])
    l.new(bump.outputs[0], b.inputs["Normal"])
    return m


only(pelle, skin_material("pelle", even.filepath_raw, tint, out, 0.46, 0.0025))
# gli occhi: l'iride, il bianco e il riflesso sono quelli del riferimento
white = os.path.join(WORK, "bianco.png")
wi = bpy.data.images.new("bianco", 4, 4)
wi.pixels.foreach_set(np.tile(np.array([0.55, 0.50, 0.48, 1], np.float32), 16))
wi.filepath_raw, wi.file_format = white, "PNG"
wi.save()
eye_mat = skin_material("occhi", white, (1, 1, 1), eye_img, 0.06, 0)
# da vicinissimo la foto è sfocata: gli occhi nitidi di MakeHuman, col nocciola-verde del riferimento
folder = os.path.join(data, "eyes", "materials")
sharp = [np.array(bpy.data.images.load(os.path.join(folder, n + "_eye.png")).pixels[:], np.float32) for n in ("brownlight", "green")]
sizes = [bpy.data.images[n + "_eye.png"].size[:] for n in ("brownlight", "green")]
print("OCCHI", sizes)
hazel = bpy.data.images.new("nocciola", *sizes[0], alpha=True)
hazel.pixels.foreach_set(sharp[0] * 0.72 + sharp[1] * 0.28 if sizes[0] == sizes[1] else sharp[0])
hazel.filepath_raw, hazel.file_format = os.path.join(WORK, "nocciola.png"), "PNG"
hazel.save()
for n in eye_mat.node_tree.nodes:
    if n.type == "TEX_IMAGE" and n.image.name.startswith("bianco"):
        n.image = hazel
        # la cornea è un guscio trasparente davanti all'iride
        eye_mat.node_tree.links.new(n.outputs["Alpha"], eye_mat.node_tree.nodes["Principled BSDF"].inputs["Alpha"])
eye_mat.node_tree.nodes["Attribute"].attribute_name = "nessuno"  # niente foto sugli occhi
only(obj["occhi"], eye_mat)
et = eye_mat.node_tree
warm = et.nodes.new("ShaderNodeVectorMath")
warm.operation = "MULTIPLY"
mixed = et.nodes["Principled BSDF"].inputs["Base Color"].links[0].from_socket
et.links.new(mixed, warm.inputs[0])
warm.inputs[1].default_value = (0.84, 0.70, 0.56)
et.links.new(warm.outputs[0], et.nodes["Principled BSDF"].inputs["Base Color"])
bpy.data.objects.remove(obj["brow"])  # le sopracciglia sono quelle della foto

pelle.data.materials[0].name = "pelle"

# dietro la fessura delle labbra, un nastro col colore della foto: da lì si vedeva il buio dentro la testa
tree = BVHTree.FromPolygons([Vector(v) for v in coords(pelle)], [tuple(p.vertices) for p in pelle.data.polygons])
upper, lower = [78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308], [78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308]
seamline = []
for a, b in zip(upper, lower):
    m = (goal[a] + goal[b]) / 2
    hits = [tree.ray_cast(Vector((m[0], C.y - 1.0, m[2] + dz)), Vector((0, 1, 0)))[0] for dz in (-0.004, 0.004)]
    seamline.append(Vector((m[0], min(h.y for h in hits if h is not None) + 0.0032, m[2])))
half = [0.0032] * len(seamline)
for c, at in ((61, 0), (291, len(seamline) + 1)):  # fino agli angoli, più sottile e a filo della pelle
    m = goal[c]
    hits = [tree.ray_cast(Vector((m[0], C.y - 1.0, m[2] + dz)), Vector((0, 1, 0)))[0] for dz in (-0.0025, 0.0025)]
    seamline.insert(at, Vector((m[0], min(h.y for h in hits if h is not None) + 0.0006, m[2])))
    half.insert(at, 0.0013)
verts = [tuple(v + Vector((0, 0, dz))) for v, h in zip(seamline, half) for dz in (h, -h)]
strip = bpy.data.meshes.new("labbra")
strip.from_pydata(verts, [], [(2 * i, 2 * i + 1, 2 * i + 3, 2 * i + 2) for i in range(len(seamline) - 1)])
strip.uv_layers.new(name="UVMap")
lips = bpy.data.objects.new("labbra", strip)
bpy.context.scene.collection.objects.link(lips)
strip.materials.append(pelle.data.materials[0])
layer(lips, np.ones(len(verts)))
strip.attributes.new("fessura", "FLOAT", "POINT").data.foreach_set("value", np.full(len(verts), 0.14, np.float32))
# la fessura fra le labbra e l'orlo delle palpebre restano neri nel render: un filo di luce col colore della foto
p = project(coords(pelle))[source]
seam = np.zeros(len(p))
for idx, width, strength in (([33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246], 0.014, 0.12),
                             ([362, 382, 381, 380, 374, 373, 390, 249, 263, 466, 388, 387, 386, 385, 384, 398], 0.014, 0.12)):
    ring = ref[idx, :2]
    dist = np.full(len(p), 1e9)
    for a, b in zip(ring, np.roll(ring, -1, 0)):
        u = np.clip((p - a) @ (b - a) / max((b - a) @ (b - a), 1e-9), 0, 1)
        dist = np.minimum(dist, np.linalg.norm(p - a - u[:, None] * (b - a), axis=1))
    near = 1 - smooth(width * 0.4 * face_w, width * face_w, dist)
    seam = np.maximum(seam, near * strength * (coords(pelle)[:, 1] < ye + 0.035))
for idx in ([78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308], [78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308], [61, 78], [308, 291]):
    dist = np.full(len(p), 1e9)
    for a, b in zip(ref[idx[:-1], :2], ref[idx[1:], :2]):
        u = np.clip((p - a) @ (b - a) / max((b - a) @ (b - a), 1e-9), 0, 1)
        dist = np.minimum(dist, np.linalg.norm(p - a - u[:, None] * (b - a), axis=1))
    near = 1 - smooth(0.008 * face_w, 0.022 * face_w, dist)
    seam = np.maximum(seam, near * 0.3 * (coords(pelle)[:, 1] < ye + 0.035))
pelle.data.attributes.new("fessura", "FLOAT", "POINT").data.foreach_set("value", seam.astype(np.float32))
st = pelle.data.materials[0].node_tree
sb = st.nodes["Principled BSDF"]
glowing = st.nodes.new("ShaderNodeAttribute")
glowing.attribute_name = "fessura"
st.links.new(sb.inputs["Base Color"].links[0].from_socket, sb.inputs["Emission Color"])
st.links.new(glowing.outputs["Fac"], sb.inputs["Emission Strength"])
np.savez(os.path.join(WORK, WHO + ".npz"), ref=ref, prima=prima, prima_ciglia=prima_ciglia, prima_occhi=prima_occhi,
         targets=np.array(json.dumps(stack)), macro=np.array(json.dumps(macro)), s=s, R=R, t=t, color=color, eyes=coords(obj["occhi"]),
         goal=goal, size=(W, H), **{k: np.array(v) for k, v in joints.items()})
bpy.ops.file.pack_all()
bpy.ops.wm.save_as_mainfile(filepath=os.path.join(WORK, WHO + ".blend"))
print("FATTO", WHO)
