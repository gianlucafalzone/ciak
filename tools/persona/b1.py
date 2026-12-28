# La donna dei movimenti e di «Luci»: la modella «B1», quella scelta dal proprietario fra gli esempi. Il viso viene dal
# .blend fatto da esempi/volto.py (la testa piegata sul riferimento, ferma e senza scheletro): qui la sua pelle torna
# su uno scheletro, con la maglia bianca a coste (esempi/maglia.py), jeans, scarpe, perle e i capelli filo per filo di
# donna.py, scuri e alle spalle, che vanno bene da tutti i lati e in ogni posa. Si lancia dopo volto.py:
#   W=<cartella di lavoro>; (cd esempi && python ../linux/bl.py - volto.py B1 $W)
#   python linux/bl.py $W/B1.blend b1.py $W/B1.npz $W/donna.blend $W/donna_luci.blend
# Poi le immagini: render_set.py su donna.blend (gruppi wm, wl, wn, wf, we, come in make.sh; per «we»
# CENTER=0.0368,1.7107) e ../luci/stage.py su donna_luci.blend.
# Va anche con Blender 4.2 su Windows (blender -b file -P script -- argomenti), se volto.py trova scipy per Python 3.11.
# Se no serve bpy 4.5 (pip «bpy», con numpy, scipy, pillow), MPFB (i primi due passi in cima a linux/conv.py), le risorse e i
# riferimenti del ramo «esempi-modella» e quello che dice punti.py (vedi esempi/LEGGIMI.md).
# «donna_luci.blend» è lo stesso senza il filo di luce dentro labbra e occhi: in «Luci» le immagini si sommano.
import bpy, os, sys, json
import numpy as np
from mathutils import Vector, Matrix
from mathutils.kdtree import KDTree
from bl_ext.user_default.mpfb.services.humanservice import HumanService
from bl_ext.user_default.mpfb.services.locationservice import LocationService
from bl_ext.user_default.mpfb.services.targetservice import TargetService

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [HERE, os.path.join(HERE, "esempi")]
import gait, donna, maglia

npz, out, out_lights = sys.argv[sys.argv.index("--") + 1:][:3]
d = np.load(npz)
data = LocationService.get_user_data()
face = {n: bpy.data.objects[n] for n in ("pelle", "occhi", "ciglia", "labbra")}
for o in list(bpy.data.objects):
    if o not in face.values():
        bpy.data.objects.remove(o, do_unlink=True)


def coords(o):
    a = np.empty(len(o.data.vertices) * 3)
    o.data.vertices.foreach_get("co", a)
    return a.reshape(-1, 3)


def put(o, co):
    o.data.vertices.foreach_set("co", co.astype(np.float32).ravel())
    o.data.update()


# ---------------------------------------------------------------- lo scheletro, per la stessa persona di volto.py
base = HumanService.create_human(macro_detail_dict=json.loads(str(d["macro"])))
TargetService.bulk_load_targets(base, json.loads(str(d["targets"])))
HumanService.add_builtin_rig(base, "game_engine")
rig = next(o for o in bpy.data.objects if o.type == "ARMATURE")


def asset(kind, folder, what, level=0):
    f = os.path.join(data, kind, folder)
    HumanService.add_mhclo_asset(os.path.join(f, next(x for x in os.listdir(f) if x.endswith(".mhclo"))), base,
                                 asset_type=what, subdiv_levels=level)


asset("clothes", "male_casualsuit02", "Clothes", 1)  # se ne tengono solo i jeans
asset("clothes", "shoes01", "Clothes", 1)

# la pelle a riposo, coi vertici nello stesso ordine di quella di volto.py (tolti gli aiuti di MakeHuman, poi suddivisa)
rig.data.pose_position = "REST"
off = [m for m in base.modifiers if m.type == "SUBSURF" or (m.type == "MASK" and m.name.startswith("Delete."))]
for m in off:
    m.show_viewport = False
bpy.context.view_layer.update()
dg = bpy.context.evaluated_depsgraph_get()
m = bpy.data.meshes.new_from_object(base.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg)
temp = bpy.data.objects.new("riposo", m)
bpy.context.scene.collection.objects.link(temp)
names = [g.name for g in base.vertex_groups]
for n in names:
    temp.vertex_groups.new(name=n)
temp.modifiers.new("s", "SUBSURF").levels = 1
dg = bpy.context.evaluated_depsgraph_get()
m = bpy.data.meshes.new_from_object(temp.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg)
temp.modifiers.clear()
temp.data = m
rest = coords(temp)
assert len(rest) == len(face["pelle"].data.vertices), (len(rest), len(face["pelle"].data.vertices))
bones = {b.name for b in rig.data.bones}
weights = [[(names[g.group], g.weight) for g in v.groups if names[g.group] in bones and g.weight > 1e-4] for v in m.vertices]

# di quanto si muove ogni osso nella posa «ferma», quella in cui volto.py ha piegato il viso
at_rest = rig.matrix_world.copy()
rig.data.pose_position = "POSE"
gait.apply(rig, "stand")  # sposta anche lo scheletro, per mettere i piedi a terra
bpy.context.view_layer.update()
world = rig.matrix_world.copy()
moved = {b.name: np.array(world @ b.matrix @ b.bone.matrix_local.inverted() @ at_rest.inverted()) for b in rig.pose.bones}
blend = np.zeros((len(rest), 4, 4))
for i, w in enumerate(weights):
    total = sum(x for _, x in w)
    blend[i] = sum(moved[n] * (x / total) for n, x in w) if total else np.eye(4)
posed = np.einsum("nij,nj->ni", blend[:, :3, :3], rest) + blend[:, :3, 3]
error = np.linalg.norm(posed - d["prima"], axis=1)
print("SCHELETRO errore mm: medio", round(float(error.mean()) * 1000, 2), "massimo", round(float(error.max()) * 1000, 2))
assert error.mean() < 0.004, "la pelle non combacia con quella di volto.py"

# il viso piegato, riportato a riposo
final = coords(face["pelle"])
put(face["pelle"], rest + np.einsum("nij,nj->ni", np.linalg.inv(blend[:, :3, :3]), final - d["prima"]))
head = np.linalg.inv(moved["head"])
for n in ("occhi", "ciglia", "labbra"):
    put(face[n], coords(face[n]) @ head[:3, :3].T + head[:3, 3])
joints = {n: np.array(at_rest @ rig.data.bones[n].head_local) for n in ("neck_01", "hand_l", "lowerarm_l")}
rig.data.pose_position = "REST"
bpy.context.view_layer.update()
bpy.data.objects.remove(temp)
jeans = next(o for o in bpy.data.objects if "casualsuit" in o.name)
shoes = next(o for o in bpy.data.objects if "shoes" in o.name)
bpy.data.objects.remove(base)


def skin_to(o, ws):
    """Il peso di ogni osso, vertice per vertice, e il modificatore che segue lo scheletro."""
    groups = {}
    for i, w in enumerate(ws):
        for n, x in w:
            (groups.get(n) or groups.setdefault(n, o.vertex_groups.new(name=n))).add([i], x, "REPLACE")
    o.parent = rig
    o.modifiers.new("a", "ARMATURE").object = rig


pelle = face["pelle"]
pelle.vertex_groups.clear()
skin_to(pelle, weights)
for n in ("occhi", "ciglia", "labbra"):
    face[n].vertex_groups.clear()
    skin_to(face[n], [[("head", 1.0)]] * len(face[n].data.vertices))

# ---------------------------------------------------------------- la maglia, che prende i pesi dalla pelle sotto
tree = KDTree(len(rest))
for i, p in enumerate(coords(pelle)):
    tree.insert(p, i)
tree.balance()
# di male_casualsuit02 restano i jeans: la sua maglietta è il pezzo che arriva in alto
import bmesh
bm = bmesh.new()
bm.from_mesh(jeans.data)
seen, shirt = set(), []
for start in bm.verts:
    if start in seen:
        continue
    part, todo = [], [start]
    seen.add(start)
    while todo:
        v = todo.pop()
        part.append(v)
        for e in v.link_edges:
            w = e.other_vert(v)
            if w not in seen:
                seen.add(w)
                todo.append(w)
    if max(v.co.z for v in part) > 1.3:
        shirt += part
bmesh.ops.delete(bm, geom=shirt, context="VERTS")
bm.to_mesh(jeans.data)
bm.free()
maglia.make(joints, "bianca", bottom=0.865)  # toglie anche la pelle che sta sotto
# l'orlo della maglia sta sopra la vita dei jeans, non dentro
sweater = bpy.data.objects["maglia"]
co = coords(sweater)
nor = np.array([v.normal for v in sweater.data.vertices])
nor[:, 2] = 0
nor /= np.maximum(np.linalg.norm(nor, axis=1, keepdims=True), 1e-9)
hem = np.clip((0.98 - co[:, 2]) / 0.05, 0, 1) * (np.abs(co[:, 0]) < 0.24)
put(sweater, co + nor * (0.009 * hem)[:, None])


def soften(o, ws, times=60):
    """I pesi mediati coi vicini: sotto le ascelle la stoffa passa piano dal braccio al busto, senza strapparsi."""
    order = sorted({n for w in ws for n, _ in w})
    at = {n: i for i, n in enumerate(order)}
    a = np.zeros((len(ws), len(order)))
    for i, w in enumerate(ws):
        for n, x in w:
            a[i, at[n]] += x
    e = np.array([tuple(x.vertices) for x in o.data.edges])
    many = np.maximum(np.bincount(e.ravel(), minlength=len(a)), 1)[:, None]
    for _ in range(times):
        near = np.stack([np.bincount(e[:, 0], a[e[:, 1], j], len(a)) + np.bincount(e[:, 1], a[e[:, 0], j], len(a))
                         for j in range(a.shape[1])], 1)
        a = 0.4 * a + 0.6 * near / many
    a /= np.maximum(a.sum(1, keepdims=True), 1e-9)
    return [[(order[j], float(r[j])) for j in np.nonzero(r > 1e-3)[0]] for r in a]


collar = bpy.data.objects["colletto"]
dg = bpy.context.evaluated_depsgraph_get()
ring = bpy.data.objects.new("colletto_m", bpy.data.meshes.new_from_object(collar.evaluated_get(dg), depsgraph=dg))
bpy.context.scene.collection.objects.link(ring)
bpy.data.objects.remove(collar)
for o in (bpy.data.objects["maglia"], ring):
    for p in o.data.polygons:
        p.use_smooth = True
    skin_to(o, soften(o, [weights[tree.find(v.co)[1]] for v in o.data.vertices]))


def cut(o, gone, name):
    g = o.vertex_groups.new(name=name)
    g.add([int(i) for i in np.nonzero(gone)[0]], 1.0, "ADD")
    mod = o.modifiers.new(name, "MASK")
    mod.vertex_group, mod.invert_vertex_group = name, True


# ---------------------------------------------------------------- tutti alti come serve, come in build.py
bpy.context.view_layer.update()
eyes = face["occhi"]
seen = [(eyes.matrix_world @ v.co) for v in eyes.data.vertices]
rig.data.pose_position = "POSE"
gait.apply(rig, "stand")
bpy.context.view_layer.update()
dg = bpy.context.evaluated_depsgraph_get()
e = eyes.evaluated_get(dg)
z = [(e.matrix_world @ v.co).z for v in e.to_mesh().vertices]
k = 1.7107 / ((max(z) + min(z)) / 2)
rig.data.pose_position = "REST"
bpy.context.view_layer.update()
# i jeans col solo colore della stoffa: l'ombra dipinta sotto la maglietta che non c'è più li faceva neri in vita
folder = os.path.join(data, "clothes", "male_casualsuit02")
denim = bpy.data.materials.new("jeans")
denim.use_nodes = True
tex = denim.node_tree.nodes.new("ShaderNodeTexImage")
tex.image = bpy.data.images.load(os.path.join(folder, "male_casualsuit02_diffuse.png"))
bsdf = denim.node_tree.nodes["Principled BSDF"]
denim.node_tree.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
bsdf.inputs["Roughness"].default_value = 0.85
jeans.data.materials.clear()
jeans.data.materials.append(denim)
# la calza della scarpa esce dai jeans
cut(shoes, coords(shoes)[:, 2] * k > 0.11, "Delete.calza")
scale = Matrix.Scale(k, 4)
for o in bpy.data.objects:
    w = o.matrix_world.copy()
    if o.type == "MESH":
        o.data.transform(scale @ w, shape_keys=True)
    else:
        o.data.transform(scale @ w)
for o in bpy.data.objects:
    o.matrix_basis = Matrix.Identity(4)
    o.matrix_parent_inverse = Matrix.Identity(4)
rig["stride"] = 1.501  # quanto fa in due passi (People.STRIDE): il piede a terra non scivola
rig.data.pose_position = "POSE"
pelle.name = "Human"  # gait.py cerca i piedi a terra in «Human» e nelle scarpe
gait.apply(rig, "stand")
bpy.context.view_layer.update()


def seen_now(o):
    dg = bpy.context.evaluated_depsgraph_get()
    e = o.evaluated_get(dg)
    a = np.array([e.matrix_world @ v.co for v in e.to_mesh().vertices])
    e.to_mesh_clear()
    return a


a = seen_now(eyes)
left = a[a[:, 0] > 0]
eye = (left.max(0) + left.min(0)) / 2
middle = (a.max(0) + a.min(0)) / 2
print("EYE", round(k, 4), eye.round(4).tolist(), "occhi", middle.round(4).tolist())


def under_head(o):
    """Appeso all'osso della testa, fermo dove si trova adesso."""
    o.parent, o.parent_type, o.parent_bone = rig, "BONE", "head"
    bpy.context.view_layer.update()
    o.matrix_world = Matrix.Identity(4)


# ---------------------------------------------------------------- le perle ai lobi
skin = seen_now(pelle)


def material(name, color, metal, rough):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*color, 1)
    b.inputs["Metallic"].default_value, b.inputs["Roughness"].default_value = metal, rough
    return m


pearl = material("perla", (.80, .74, .66), 0.25, 0.22)
for side in (-1, 1):
    near = skin[(skin[:, 0] * side > 0.05) & (np.abs(skin[:, 2] - (middle[2] - 0.040)) < 0.006)
                & (skin[:, 1] > middle[1] + 0.05) & (skin[:, 1] < middle[1] + 0.13)]
    lobe = near[np.argmax(near[:, 0] * side)]
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.0052, location=(float(lobe[0]) + side * 0.003, float(lobe[1]), float(lobe[2]) - 0.003))
    o = bpy.context.object
    o.data.transform(o.matrix_world)
    o.matrix_world = Matrix.Identity(4)
    o.name = "perla"
    o.data.materials.append(pearl)
    for p in o.data.polygons:
        p.use_smooth = True
    under_head(o)
    print("PERLA", lobe.round(4).tolist())

# ---------------------------------------------------------------- i capelli: scuri, mossi, alle spalle
skins = os.path.join(data, "skins", "young_caucasian_female")
donna.FRONT = 8  # la fronte scoperta, come nel riferimento
donna.stubble(os.path.join(skins, next(f for f in os.listdir(skins) if f.endswith(".png"))))
donna.END, donna.SHORTEST = 1.53, 0.12
donna.WAVE, donna.LONG, donna.MESSY, donna.LOCKS = 0.022, 0.165, 0.08, 520  # grandi ciocche a S, morbide
donna.SWEPT = 0.55  # niente frangia: davanti si aprono dalla fronte
donna.JITTER = 0.0009  # lisci e ordinati, senza crespo
donna.PART, donna.ZIGZAG, donna.CROSS = -0.016, 0.0018, 0.0028  # la riga di lato, come nel riferimento, e non netta
donna.VOLUME = 1.4
donna.MELANIN, donna.REDNESS = (0.97, 0.85), 0.42


# quanto in avanti possono stare i capelli (y), secondo l'altezza rispetto agli occhi
BEHIND = ([-0.17, -0.09, -0.05, -0.01, 0.03, 0.07, 0.11], [-0.080, -0.054, -0.036, -0.052, -0.088, -0.130, -0.30])


def guard(p):
    """Tiene libero il viso: un uovo invisibile davanti, messo rispetto agli occhi."""
    c, r = np.array([0.0, middle[1] - 0.02, middle[2] - 0.022]), np.array([0.076, 0.092, 0.146])
    q = (p - c) / r
    n = np.linalg.norm(q, axis=-1)
    out = p.copy()
    sign = np.where(q[..., 0] + 0.02 * np.sign(p[..., 0] - donna.PART) >= 0, 1, -1)
    out[..., 0] = np.where(n < 1, c[0] + sign * r[0] * np.sqrt(np.maximum(0, 1 - q[..., 1] ** 2 - q[..., 2] ** 2)), p[..., 0])
    # i ciuffi davanti si aprono dalla fronte e passano dietro le guance: le perle si vedono
    out[..., 1] = np.maximum(p[..., 1], np.interp(p[..., 2] - middle[2], *BEHIND))
    return p + np.clip(out - p, -0.01, 0.01)


donna.guard = guard

# la pelle sotto i capelli prende il loro colore, se no fra le ciocche si vedono chiazze chiare
me = pelle.data
loops = np.empty(len(me.loops), int)
me.loops.foreach_get("vertex_index", loops)
uv = np.empty(len(me.loops) * 2)
me.uv_layers[0].data.foreach_get("uv", uv)
uv = uv.reshape(-1, 2)
value = np.where(donna.SCALP(uv), donna.DENSITY(uv), 0.0)
cute = np.zeros(len(me.vertices))
cute[loops] = value
high = skin[:, 2] > 1.55 if len(skin) == len(cute) else np.ones(len(cute), bool)
cute = np.clip(cute * high * 1.1, 0, 1)
me.attributes.new("cute", "FLOAT", "POINT").data.foreach_set("value", cute.astype(np.float32))
mat = me.materials[0]
nodes, links = mat.node_tree.nodes, mat.node_tree.links
b = nodes["Principled BSDF"]
before = b.inputs["Base Color"].links[0].from_socket
att = nodes.new("ShaderNodeAttribute")
att.attribute_name = "cute"
mix = nodes.new("ShaderNodeMix")
mix.data_type = "RGBA"
links.new(att.outputs["Fac"], mix.inputs["Factor"])
links.new(before, mix.inputs["A"])
mix.inputs["B"].default_value = (0.022, 0.010, 0.006, 1)
links.new(mix.outputs["Result"], b.inputs["Base Color"])

donna.hair(pelle, [bpy.data.objects["maglia"]], rig)
gait.apply(rig, "stand")
bpy.ops.file.pack_all()
bpy.ops.wm.save_as_mainfile(filepath=os.path.abspath(out))
for m in bpy.data.materials:
    if m.use_nodes:
        for n in m.node_tree.nodes:
            if n.type == "BSDF_PRINCIPLED":
                for link in list(n.inputs["Emission Strength"].links):
                    m.node_tree.links.remove(link)
                n.inputs["Emission Strength"].default_value = 0.0
bpy.ops.wm.save_as_mainfile(filepath=os.path.abspath(out_lights))
print("FATTO")
