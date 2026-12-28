# La maglia, fatta dal corpo: una «buccia» un po' larga, fusa fra braccia e busto, con lo scollo tagliato netto, il
# colletto sottile e le coste. «panna»: il maglione del riferimento A; «bianca»: la maglia aderente del B.
import bpy, bmesh
import numpy as np
from mathutils import Vector

KINDS = {
    # quanto sta larga, quanto si liscia, scollo (metri sotto la base del collo davanti, raggi), coste (passo, rilievo)
    "panna": dict(gap=0.012, smooth=45, front=0.040, a=0.072, b=0.084, rib=0.0088, deep=0.0022, color=(0.70, 0.64, 0.53), collar=0.0068),
    "bianca": dict(gap=0.0045, smooth=14, front=0.058, a=0.080, b=0.086, rib=0.0048, deep=0.0009, color=(0.78, 0.76, 0.73), collar=0.0034),
}


def arrays(o):
    m = o.data
    m.calc_loop_triangles()
    co = np.empty(len(m.vertices) * 3)
    m.vertices.foreach_get("co", co)
    tri = np.empty(len(m.loop_triangles) * 3, int)
    m.loop_triangles.foreach_get("vertices", tri)
    return co.reshape(-1, 3), tri.reshape(-1, 3)


def mesh(name, verts, faces):
    m = bpy.data.meshes.new(name)
    m.from_pydata([tuple(v) for v in verts], [], [tuple(int(i) for i in f) for f in faces])
    m.update()
    o = bpy.data.objects.new(name, m)
    bpy.context.scene.collection.objects.link(o)
    return o


def clip(co, tri, f):
    """I triangoli dove [f] è positivo, tagliati netti dove passa per lo zero."""
    verts, faces, cache = list(co), [], {}

    def cross(i, j):
        key = (min(i, j), max(i, j))
        if key not in cache:
            u = f[i] / (f[i] - f[j])
            cache[key] = len(verts)
            verts.append(co[i] + u * (co[j] - co[i]))
        return cache[key]

    for t in tri:
        inside = f[t] > 0
        if inside.all():
            faces.append(t)
        elif inside.any():
            poly = []
            for k in range(3):
                i, j = t[k], t[(k + 1) % 3]
                if f[i] > 0:
                    poly.append(i)
                if (f[i] > 0) != (f[j] > 0):
                    poly.append(cross(i, j))
            faces.append(poly)
    used = sorted({i for p in faces for i in p})
    at = {i: n for n, i in enumerate(used)}
    return np.array([verts[i] for i in used]), [[at[i] for i in p] for p in faces]


def make(d, kind, bottom=1.02):
    """[bottom]: a che altezza finisce la maglia."""
    k = KINDS[kind]
    skin = bpy.data.objects["pelle"]
    neck = d["neck_01"]
    hands = [d["hand_l"], d["hand_l"] * np.array([-1, 1, 1])]

    # il corpo gonfiato e rifatto a cubetti: braccia e busto si fondono e le forme si ammorbidiscono
    co, tri = arrays(skin)
    nor = np.empty(len(co) * 3)
    skin.data.vertices.foreach_get("normal", nor)
    nor = nor.reshape(-1, 3)
    body = mesh("maglia", co + nor * k["gap"], tri)
    mod = body.modifiers.new("r", "REMESH")
    mod.mode, mod.voxel_size = "VOXEL", 0.0035
    mod = body.modifiers.new("s", "SMOOTH")
    mod.factor, mod.iterations = 0.6, k["smooth"]
    dg = bpy.context.evaluated_depsgraph_get()
    m = bpy.data.meshes.new_from_object(body.evaluated_get(dg), depsgraph=dg)
    body.modifiers.clear()
    body.data = m
    co, tri = arrays(body)
    bpy.data.objects.remove(body)

    def neckline(p, a, b):
        x, y, z = p[:, 0], p[:, 1], p[:, 2]
        yc = neck[1] - 0.008
        cut = neck[2] - k["front"] + np.clip(y - (yc - b), 0, None) * 0.52
        out = (np.sqrt((x / a) ** 2 + ((y - yc) / b) ** 2) - 1) * min(a, b)
        f = np.maximum(cut - z, out)
        return np.minimum(f, neck[2] + 0.012 - z)

    f = neckline(co, k["a"], k["b"])
    f = np.minimum(f, co[:, 2] - bottom)

    def wrists(p, inside):
        """Quanto ogni punto sta prima del polso (negativo: sulla mano), se si sa da dove viene l'avambraccio."""
        out = np.full(len(p), 9.0)
        for side, h in zip((1, -1), hands):
            along = h - d["lowerarm_l"] * np.array([side, 1, 1])
            along /= np.linalg.norm(along)
            near = np.linalg.norm(p - h, axis=1) < 0.24
            out[near] = np.minimum(out[near], -((p[near] - h) @ along) - inside)
        return out

    if "lowerarm_l" in d:  # maniche lunghe fino al polso
        f = np.minimum(f, wrists(co, 0.012))
    else:
        for h in hands:
            f = np.minimum(f, np.linalg.norm(co - h, axis=1) - 0.13)
    verts, faces = clip(co, tri, f)
    o = mesh("maglia", verts, faces)
    for p in o.data.polygons:
        p.use_smooth = True

    # la coordinata delle coste: attorno al busto, e attorno al braccio sulle maniche
    x, y, z = verts[:, 0], verts[:, 1], verts[:, 2]
    u = np.arctan2(x, -(y - 0.01)) * 0.15
    att = o.data.attributes.new("costa", "FLOAT", "POINT")
    att.data.foreach_set("value", u.astype(np.float32))

    o.data.materials.append(knit("maglia", k, None))

    # il colletto: un cordone sottile lungo il bordo dello scollo
    edges = {}
    for p in faces:
        for i in range(len(p)):
            e = (p[i], p[(i + 1) % len(p)])
            key = (min(e), max(e))
            edges[key] = edges.get(key, 0) + 1
    border = [e for e, n in edges.items() if n == 1]
    ring = sorted({i for e in border for i in e
                   if verts[i][2] > neck[2] - k["front"] - 0.03 and abs(verts[i][0]) < k["a"] + 0.02})
    pts = verts[ring]
    yc = neck[1] - 0.008
    ang = np.arctan2(pts[:, 0], -(pts[:, 1] - yc))
    bins = 120
    which = ((ang + np.pi) / (2 * np.pi) * bins).astype(int) % bins
    loop = [pts[which == b].mean(0) for b in range(bins) if (which == b).any()]
    loop = np.array(loop)
    for _ in range(3):
        loop = (np.roll(loop, 1, 0) + 2 * loop + np.roll(loop, -1, 0)) / 4
    curve = bpy.data.curves.new("colletto", "CURVE")
    curve.dimensions, curve.bevel_depth, curve.bevel_resolution = "3D", k["collar"], 6
    sp = curve.splines.new("POLY")
    sp.points.add(len(loop) - 1)
    for i, p in enumerate(loop):
        sp.points[i].co = (*p, 1)
    sp.use_cyclic_u = True
    c = bpy.data.objects.new("colletto", curve)
    bpy.context.scene.collection.objects.link(c)
    curve.materials.append(knit("colletto", k, neck))

    # sotto la maglia la pelle non serve
    co, _ = arrays(skin)
    hide = neckline(co, k["a"] + 0.004, k["b"] + 0.004) > 0.015
    if "lowerarm_l" in d:
        hide &= wrists(co, 0.04) > 0
    else:
        for h in hands:
            hide &= np.linalg.norm(co - h, axis=1) > 0.16
    bm = bmesh.new()
    bm.from_mesh(skin.data)
    bm.verts.ensure_lookup_table()
    bmesh.ops.delete(bm, geom=[bm.verts[i] for i in np.nonzero(hide)[0]], context="VERTS")
    bm.to_mesh(skin.data)
    bm.free()


def knit(name, k, ring):
    """La lana: coste in verticale (sul colletto, attorno al collo) e le maglie una sopra l'altra."""
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    b = n["Principled BSDF"]

    def math(op, a, c=None):
        q = n.new("ShaderNodeMath")
        q.operation = op
        for i, v in enumerate((a, c)):
            if v is None:
                continue
            if isinstance(v, (int, float)):
                q.inputs[i].default_value = v
            else:
                l.new(v, q.inputs[i])
        return q.outputs[0]

    coord = n.new("ShaderNodeTexCoord")
    xyz = n.new("ShaderNodeSeparateXYZ")
    l.new(coord.outputs["Object"], xyz.inputs[0])
    if ring is None:
        att = n.new("ShaderNodeAttribute")
        att.attribute_name = "costa"
        # le coste non sono mai dritte del tutto
        wobble = n.new("ShaderNodeTexNoise")
        wobble.inputs["Scale"].default_value = 38
        l.new(coord.outputs["Object"], wobble.inputs["Vector"])
        u = math("ADD", att.outputs["Fac"], math("MULTIPLY", wobble.outputs["Fac"], k["rib"] * 0.7))
        pitch = k["rib"]
    else:
        u = math("MULTIPLY", math("ARCTAN2", xyz.outputs[0], math("SUBTRACT", float(ring[1]), xyz.outputs[1])), 0.085)
        pitch = k["rib"] * 0.6
    rib = math("POWER", math("ABSOLUTE", math("SINE", math("MULTIPLY", u, float(np.pi / pitch)))), 0.55)
    # le maglie: tanti piccoli «V» lungo la costa
    phase = math("ADD", math("MULTIPLY", xyz.outputs[2], float(np.pi / (pitch * 0.62))),
                 math("MULTIPLY", math("ABSOLUTE", math("SINE", math("MULTIPLY", u, float(np.pi / pitch)))), 2.2))
    stitch = math("ABSOLUTE", math("SINE", phase))
    height = math("ADD", rib, math("MULTIPLY", stitch, 0.35))
    bump = n.new("ShaderNodeBump")
    bump.inputs["Distance"].default_value = k["deep"]
    bump.inputs["Strength"].default_value = 1.0
    l.new(height, bump.inputs["Height"])
    l.new(bump.outputs[0], b.inputs["Normal"])
    noise = n.new("ShaderNodeTexNoise")
    noise.inputs["Scale"].default_value = 260
    l.new(coord.outputs["Object"], noise.inputs["Vector"])
    shade = math("ADD", math("ADD", 0.82, math("MULTIPLY", rib, 0.16)), math("MULTIPLY", noise.outputs["Fac"], 0.12))
    mix = n.new("ShaderNodeVectorMath")
    mix.operation = "SCALE"
    mix.inputs[0].default_value = k["color"]
    l.new(shade, mix.inputs["Scale"])
    l.new(mix.outputs[0], b.inputs["Base Color"])
    b.inputs["Roughness"].default_value = 0.9
    b.inputs["Sheen Weight"].default_value = 0.35
    b.inputs["Sheen Roughness"].default_value = 0.4
    return m
