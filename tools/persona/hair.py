# I capelli corti della donna, filo per filo: nascono sul cuoio capelluto, seguono la testa senza entrare nel viso, appena
# mossi e riuniti in ciocche. Stanno attaccati all'osso della testa: camminando la seguono. Quattro tagli:
#   «corto»     corto con il ciuffo di lato, orecchie quasi scoperte (quello dell'app)
#   «caschetto» pari sotto il mento, con la riga in mezzo, le punte in dentro
#   «mosso»     corto e mosso, fino al lobo, con la riga in mezzo
#   «frangia»   caschetto al mento con la frangia
import bpy, math
import numpy as np
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

LOCKS = 1500     # le ciocche
PER_LOCK = 24    # i fili di ognuna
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


def grow(rig, base, style="corto"):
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

    def face(q, gap):
        """Se [q] sta davanti al viso, quanto di lato va portato (se no None)."""
        if q.y < middle + 0.005 and eye - 0.14 < q.z < eye + 0.055:
            open_to = 0.066 + 0.014 * min(1.0, (eye + 0.055 - q.z) / 0.06) + gap
            if abs(q.x) < open_to:
                return open_to
        return None

    def short(root, normal, over):
        """Il taglio corto: le ciocche stanno sulla testa; davanti il ciuffo va tutto da un lato, dalla riga."""
        side = 1.0 if root.x >= 0 else -1.0
        front = root.y < middle - 0.02 and root.z > eye + 0.05
        gap = 0.0025 + rnd.random() * (0.014 if root.z > eye + 0.06 else 0.006)
        if front:  # il ciuffo, di traverso sulla fronte
            gap = 0.005 + rnd.random() * 0.017
            toward = over or (-1.0 if root.x < 0.035 else 1.0)
            d = Vector((-1.0, -0.22, -0.16) if toward < 0 else (0.6, -0.1, -0.5))
            length = 0.13 + rnd.random() * 0.05
        else:  # dalla cima in giù e appena in avanti
            d = Vector((root.x * 3, (root.y - middle - 0.035) * 1.5 - 0.15 * (root.z > eye), -0.75))
            length = float(np.interp(root.z - eye, [-0.07, 0.0, 0.05, 0.12], [0.03, 0.055, 0.085, 0.11]))
            length *= 0.8 + rnd.random() * 0.4
        d = (d - normal * d.dot(normal)).normalized()
        p = root + normal * 0.001
        line = [p]
        for i in range(int(length / STEP) + 1):
            d = (d + Vector((0, 0, -0.10))).normalized()
            q = p + d * STEP
            near, out, _, _ = tree.find_nearest(q)
            lift = gap * min(1.0, (i + 1) / 3)
            q = near + out * max(0.001, lift)
            # la fronte resta in parte scoperta, gli occhi del tutto
            if q.y < middle - 0.01 and abs(q.x) < 0.07 and q.z < eye + 0.03 + 0.012 * (q.x > -0.02):
                break
            if (q - p).length < 1e-5:
                break
            d = (q - p).normalized()
            p = p + d * STEP
            line.append(p)
        return line, gap

    def lock(root, normal, over):
        if style == "corto":
            return short(root, normal, over)
        wavy = style == "mosso"
        split = 0.0
        side = over or (1.0 if root.x >= split else -1.0)
        behind = max(0.0, min(1.0, (root.y - middle) / 0.08 + 0.5))
        gap = 0.002 + rnd.random() * (0.009 if wavy else 0.011)
        if wavy:
            tip = eye - 0.055 - rnd.random() * 0.035 - 0.02 * behind
        else:
            tip = eye - 0.125 - rnd.random() * 0.012 - 0.008 * behind  # fin dove arriva la punta
        fringe = style == "frangia" and root.y < middle - 0.035 and abs(root.x) < 0.055 and root.z > eye + 0.05
        if fringe:
            d = Vector((root.x * 1.5, -1.0, -0.2))
            tip = eye + 0.022 + rnd.random() * 0.012
        else:  # dalla riga verso i lati e indietro
            d = Vector((side * (0.9 - 0.5 * behind), 0.55 + 0.3 * behind, -0.15))
        d = (d - normal * d.dot(normal)).normalized()
        p = root + normal * 0.001
        line = [p]
        for i in range(70):
            d = (d + Vector((0, 0.035 * behind, -0.30))).normalized()
            if not fringe and p.z < tip + 0.045:  # le punte girano in dentro
                d = (d + Vector((-p.x, middle - p.y, 0)).normalized() * (0.05 if wavy else 0.14)).normalized()
            q = p + d * STEP
            q, hit = push(q, 0.001 + gap * min(1.0, (i + 1) / 5))
            open_to = None if fringe else face(q, gap)
            if open_to is not None:  # il viso resta scoperto
                q = Vector((side * open_to, q.y + 0.004, q.z))
            if (q - p).length < 1e-5:
                break
            d = (q - p).normalized()
            p = p + d * STEP
            line.append(p)
            if p.z < tip:
                break
        return line, gap

    # lungo la riga, qualche ciocca di un lato scavalca appena l'altro: la riga resta sottile
    split = 0.0
    part = [(p, n) for p, n in roots if abs(p.x - split) < 0.024] if style != "corto" else []
    roots = [(p, n, 0.0) for p, n in roots]
    for dy, k in ((0.004, 0.3), (-0.003, -0.1)):
        for p, n in part:
            other = -1.0 if p.x >= split else 1.0
            roots.append((Vector((split + (p.x - split) * k, p.y + dy, p.z + 0.0008)), n, other))

    def under(root, normal):
        """Il sottofondo: capelli cortissimi aderenti alla testa, così sulla riga non traspare la pelle."""
        a = rnd.random() * 2 * math.pi
        d = Vector((math.cos(a), math.sin(a), -0.3))
        d = (d - normal * d.dot(normal)).normalized()
        line = [root + normal * 0.0006]
        for i in range(2):
            near, out, _, _ = tree.find_nearest(line[-1] + d * STEP * 0.8)
            line.append(near + out * 0.0012)
        return line

    if style == "corto":  # dove il ciuffo si divide, qualche ciocca di un lato scavalca l'altro
        for p, n, _ in [r for r in roots if abs(r[0].x - 0.035) < 0.022 and r[0].y < middle - 0.02 and r[0].z > eye + 0.05]:
            roots.append((p + Vector((0, 0.003, 0.0008)), n, -1.0 if p.x >= 0.035 else 1.0))

    points = 24
    lines = []
    for root, normal, _ in [r for r in roots if r[0].z > eye + 0.055]:
        a = np.array(under(root, normal))
        g = np.stack([np.interp(np.linspace(0, 2, points), np.arange(3), a[:, k]) for k in range(3)], axis=1)
        for child in range(8):
            lines.append((g + rnd.normal(0, 0.0022, 3)).astype(np.float32))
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
        wave = np.clip((s - 0.02) / 0.08, 0, 1)
        phase = rnd.random() * 1.4 + (0.0 if root.x >= 0 else 2.0)
        amount = {"mosso": 0.006, "corto": 0.0025}.get(style, 0.002)
        sideways = np.sin(s * 2 * math.pi / (0.065 if style == "mosso" else 0.11) + phase) * amount * wave
        out = np.stack([g[:, 0], g[:, 1] - middle, np.zeros(points)], axis=1)
        out /= np.maximum(np.linalg.norm(out, axis=1, keepdims=True), 1e-6)
        g = g + out * sideways[:, None]
        for child in range(PER_LOCK):
            jitter = rnd.normal(0, 1, 3)
            offset = jitter * (0.0012 + 0.0028 * np.sin(np.pi * np.minimum(t, 0.85))[:, None] * (1 - 0.55 * t[:, None]))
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
