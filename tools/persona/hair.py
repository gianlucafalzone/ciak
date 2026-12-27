# I capelli lunghi della donna, filo per filo: nascono sul cuoio capelluto con la riga in mezzo, seguono la testa e poi
# cadono per il loro peso, senza entrare nel viso, nel collo e nelle spalle, appena mossi e riuniti in ciocche.
# Stanno attaccati all'osso della testa: camminando la seguono.
import bpy, math
import numpy as np
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

LOCKS = 1100     # le ciocche
PER_LOCK = 26    # i fili di ognuna
STEP = 0.011     # quanto è lungo ogni pezzetto di un filo (m)
RADIUS = 0.00020


def surface(o, dg):
    """I punti e le facce di [o] come si vedono, nel mondo."""
    e = o.evaluated_get(dg)
    mesh = e.to_mesh()
    verts = [o.matrix_world @ v.co for v in mesh.vertices]
    faces = [list(p.vertices) for p in mesh.polygons]
    e.to_mesh_clear()
    return verts, faces


def hairline(phi, eye):
    """Fin dove scendono le radici, per ogni lato [phi] (gradi, 0 la fronte, 180 la nuca)."""
    return eye + float(np.interp(phi, [0, 30, 55, 75, 100, 130, 180], [0.068, 0.064, 0.040, 0.030, 0.022, -0.045, -0.070]))


def grow(rig, base):
    rnd = np.random.default_rng(7)
    bpy.context.view_layer.update()
    dg = bpy.context.evaluated_depsgraph_get()
    eyes = next(o for o in bpy.data.objects if o.name.endswith("high-poly"))
    seen = [eyes.matrix_world @ v.co for v in eyes.data.vertices]
    eye = (max(p.z for p in seen) + min(p.z for p in seen)) / 2
    skin, skin_faces = surface(base, dg)
    body, faces = list(skin), [list(f) for f in skin_faces]
    for o in bpy.data.objects:
        if o.type == "MESH" and ("suit" in o.name):
            v, f = surface(o, dg)
            faces += [[i + len(body) for i in face] for face in f]
            body += v
    # qui le braccia sono ancora aperte: se i capelli ci si appoggiassero si allargherebbero a ventaglio
    faces = [f for f in faces if all(abs(body[i].x) < 0.19 or body[i].z > eye - 0.2 for i in f)]
    tree = BVHTree.FromPolygons(body, faces)
    top = max(p.z for p in skin)
    high = [p for p in skin if p.z > eye]
    middle = (max(p.y for p in high) + min(p.y for p in high)) / 2

    # le radici: a caso sulla pelle della testa, sopra l'attaccatura, tanto più fitte quanto più è grande la faccia
    triangles = [(skin[f[0]], skin[f[i]], skin[f[i + 1]]) for f in skin_faces for i in range(1, len(f) - 1)
                 if skin[f[0]].z > eye - 0.09]
    areas = np.array([((b - a).cross(c - a)).length for a, b, c in triangles])
    roots = []
    while len(roots) < LOCKS:
        for t in rnd.choice(len(triangles), size=LOCKS, p=areas / areas.sum()):
            a, b, c = triangles[t]
            u, v = rnd.random(), rnd.random()
            if u + v > 1:
                u, v = 1 - u, 1 - v
            p = a + (b - a) * u + (c - a) * v
            phi = math.degrees(math.atan2(abs(p.x), -(p.y - middle)))
            if p.z > hairline(phi, eye) and len(roots) < LOCKS:
                n = (b - a).cross(c - a).normalized()
                if n.dot(p - Vector((0, middle, eye + 0.02))) < 0:
                    n = -n
                roots.append((p, n))

    def push(p, gap):
        """Fuori dal corpo, almeno di [gap]."""
        near, normal, _, dist = tree.find_nearest(p)
        if near is None:
            return p, None
        outside = (p - near).dot(normal) >= 0
        if not outside or dist < gap:
            return near + normal * gap, normal
        return p, None

    def lock(root, normal, over):
        side = over or (1.0 if root.x >= 0 else -1.0)
        behind = max(0.0, min(1.0, (root.y - middle) / 0.08 + 0.5))
        gap = 0.002 + rnd.random() * 0.011
        tip = eye - 0.36 - rnd.random() * 0.09 - 0.05 * behind  # fin dove arriva la punta
        # dalla riga in mezzo verso i lati e indietro
        d = Vector((side * (0.9 - 0.5 * behind), 0.55 + 0.3 * behind, -0.15))
        d = (d - normal * d.dot(normal)).normalized()
        p = root + normal * 0.001
        line = [p]
        for i in range(70):
            d = (d + Vector((0, 0.035 * behind, -0.30))).normalized()
            q = p + d * STEP
            q, hit = push(q, 0.001 + gap * min(1.0, (i + 1) / 5))
            # il viso resta scoperto
            if q.y < middle + 0.005 and eye - 0.14 < q.z < eye + 0.055:
                open_to = 0.066 + 0.014 * min(1.0, (eye + 0.055 - q.z) / 0.06) + gap
                if abs(q.x) < open_to:
                    q = Vector((side * open_to, q.y + 0.004, q.z))
            # sulle spalle restano raccolti, non si aprono di lato
            if q.z < eye - 0.17 and abs(q.x) > 0.15:
                q.x -= math.copysign((abs(q.x) - 0.15) * 0.35, q.x)
            if (q - p).length < 1e-5:
                break
            d = (q - p).normalized()
            p = p + d * STEP
            line.append(p)
            if p.z < tip:
                break
        return line, gap

    # lungo la riga, qualche ciocca di un lato scavalca appena l'altro: la riga resta sottile
    part = [(p, n) for p, n in roots if abs(p.x) < 0.024]
    roots = [(p, n, 0.0) for p, n in roots]
    for dy, k in ((0.004, 0.3), (-0.003, -0.1)):
        for p, n in part:
            other = -1.0 if p.x >= 0 else 1.0
            roots.append((Vector((p.x * k, p.y + dy, p.z + 0.0008)), n, other))

    points = 24
    lines = []
    for root, normal, over in roots:
        line, gap = lock(root, normal, over)
        if len(line) < 3:
            continue
        a = np.array(line)
        along = np.r_[0, np.cumsum(np.linalg.norm(np.diff(a, axis=0), axis=1))]
        length = along[-1]
        t = np.linspace(0, 1, points)
        g = np.stack([np.interp(t * length, along, a[:, k]) for k in range(3)], axis=1)
        s = t * length
        # appena mossi: di più verso le punte
        wave = np.clip((s - 0.08) / 0.2, 0, 1)
        phase = rnd.random() * 1.4 + (0.0 if root.x >= 0 else 2.0)
        sideways = np.sin(s * 2 * math.pi / 0.13 + phase) * 0.0065 * wave
        out = np.stack([g[:, 0], g[:, 1] - middle, np.zeros(points)], axis=1)
        out /= np.maximum(np.linalg.norm(out, axis=1, keepdims=True), 1e-6)
        g = g + out * sideways[:, None]
        for child in range(PER_LOCK):
            jitter = rnd.normal(0, 1, 3)
            offset = jitter * (0.0016 + 0.0040 * np.sin(np.pi * np.minimum(t, 0.85))[:, None] * (1 - 0.55 * t[:, None]))
            frizz = np.cumsum(rnd.normal(0, 0.00028, (points, 3)), axis=0) * t[:, None]
            h = g + offset * 1.0 + frizz
            if child % 3 == 0:  # qualcuno più corto
                cut = rnd.uniform(0.75, 1.0)
                h = np.stack([np.interp(t * cut, t, h[:, k]) for k in range(3)], axis=1)
            lines.append(h.astype(np.float32))

    curves = bpy.data.hair_curves.new("capelli")
    curves.add_curves([points] * len(lines))
    flat = np.concatenate(lines).ravel()
    curves.attributes["position"].data.foreach_set("vector", flat)
    radius = curves.attributes.get("radius") or curves.attributes.new("radius", "FLOAT", "POINT")
    taper = RADIUS * (1 - 0.7 * np.linspace(0, 1, points) ** 2)
    radius.data.foreach_set("value", np.tile(taper, len(lines)).astype(np.float32))

    material = bpy.data.materials.new("capelli")
    material.use_nodes = True
    tree_ = material.node_tree
    for n in list(tree_.nodes):
        tree_.nodes.remove(n)
    shader = tree_.nodes.new("ShaderNodeBsdfHairPrincipled")
    shader.parametrization = "MELANIN"
    shader.inputs["Melanin"].default_value = 0.72
    shader.inputs["Melanin Redness"].default_value = 0.45
    shader.inputs["Roughness"].default_value = 0.28
    shader.inputs["Radial Roughness"].default_value = 0.45
    shader.inputs["Random Color"].default_value = 0.35
    output = tree_.nodes.new("ShaderNodeOutputMaterial")
    tree_.links.new(shader.outputs[0], output.inputs["Surface"])
    curves.materials.append(material)

    o = bpy.data.objects.new("capelli", curves)
    bpy.context.scene.collection.objects.link(o)
    o.parent, o.parent_type, o.parent_bone = rig, "BONE", "head"
    bone = rig.data.bones["head"]  # qui la persona è a riposo: il figlio di un osso parte dalla sua punta
    o.matrix_parent_inverse = (rig.matrix_world @ bone.matrix_local @ Matrix.Translation((0, bone.length, 0))).inverted()
    bpy.context.view_layer.update()
    print("HAIRAT", [round(v, 4) for v in o.matrix_world.translation], [round(v, 3) for v in o.matrix_world.to_euler()])
    print("HAIR", len(lines), "occhi", round(eye, 3), "cima", round(top, 3))
