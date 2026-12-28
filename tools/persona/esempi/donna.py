# La donna dei movimenti e di «Luci»: il viso ([face], con le forme di MakeHuman) e, a persona pronta, i colori e i capelli
# ([finish]). I capelli sono 60.000 fili veri: qualche ciocca guida cade col suo peso su testa e spalle ([drape]), prende
# le onde ([wave]) e gli altri fili seguono le più vicine. Stanno attaccati alla testa, quindi vanno bene in ogni posa.
# La usa build.py con «subject».
import bpy, os
import numpy as np
import ragazze
ME = ragazze.ME
CUT = ME["cut"]
SHORT = CUT == "pixie"

FACE = {"head-oval": 0.8, "chin-triangle": 0.35, "chin-width-decr": 0.7, "chin-bones-decr": 0.5, "chin-height-decr": 0.15,
        "head-fat-decr": 0.35, "cheek-bones-incr": 0.45, "cheek-volume-decr": 0.25, "head-scale-horiz-decr": 0.55,
        "forehead-scale-vert-decr": 0.8, "nose-scale-horiz-decr": 0.35, "nose-point-width-decr": 0.35, "nose-width2-decr": 0.3,
        "nose-flaring-decr": 0.3, "nose-point-up": 0.15, "mouth-lowerlip-volume-incr": 0.35, "mouth-upperlip-volume-incr": 0.3,
        "mouth-upperlip-height-incr": 0.35, "mouth-lowerlip-height-incr": 0.25, "mouth-cupidsbow-incr": 0.3, "mouth-angles-up": 0.2,
        "eye-scale-incr": 0.55, "eye-corner2-up": 0.3, "eye-eyefold-down": 0.3, "eye-height2-decr": 0.15, "mouth-scale-horiz-decr": 0.1, "eyebrows-angle-up": 0.2, "eye-bag-decr": 0.5,
        "neck-scale-horiz-decr": 0.35, "measure-shoulder-dist-decr": 0.4}


FACE = ragazze.FACE


def face(base):
    from bl_ext.user_default.mpfb.services.targetservice import TargetService
    stack = []
    for n, v in FACE.items():
        for p in ("", "l-", "r-"):
            f = TargetService.target_full_path(p + n)
            if f and os.path.basename(f) == p + n + ".target.gz":
                stack.append({"target": p + n, "value": v})
    print("TARGETS", len(stack), [n for n in FACE if not any(s["target"].endswith(n) for s in stack)])
    TargetService.bulk_load_targets(base, stack)


def field(objects, low, high, step):
    """Quanto dista ogni punto di una griglia dalla superficie degli [objects] (negativo: dentro)."""
    from mathutils.bvhtree import BVHTree
    dg = bpy.context.evaluated_depsgraph_get()
    n = np.ceil((high - low) / step).astype(int) + 1
    axes = [low[i] + step * np.arange(n[i]) for i in range(3)]
    pts = np.stack(np.meshgrid(*axes, indexing="ij"), -1).reshape(-1, 3)
    best = np.full(len(pts), 1.0)
    for o in objects:
        e = o.evaluated_get(dg)
        m = e.to_mesh()
        w = e.matrix_world
        tree = BVHTree.FromPolygons([w @ v.co for v in m.vertices], [tuple(p.vertices) for p in m.polygons])
        e.to_mesh_clear()
        for i, p in enumerate(pts):
            at, normal, _, d = tree.find_nearest(p, 0.06)
            if at is not None:
                if (p[0] - at.x) * normal.x + (p[1] - at.y) * normal.y + (p[2] - at.z) * normal.z < 0:
                    d = -d if d < 0.03 else 1.0
                best[i] = min(best[i], d)
    return best.reshape(n)


class Solid:
    def __init__(self, grid, low, step):
        self.g, self.low, self.step = grid, low, step
        self.grad = np.stack(np.gradient(grid, step), -1)

    def at(self, p):
        q = np.clip((p - self.low) / self.step, 0, np.array(self.g.shape) - 1.001)
        i = q.astype(int)
        f = q - i
        d, g = 0.0, 0.0
        for a in (0, 1):
            for b in (0, 1):
                for c in (0, 1):
                    w = (f[..., 0] if a else 1 - f[..., 0]) * (f[..., 1] if b else 1 - f[..., 1]) * (f[..., 2] if c else 1 - f[..., 2])
                    k = (i[..., 0] + a, i[..., 1] + b, i[..., 2] + c)
                    d = d + w * self.g[k]
                    g = g + w[..., None] * self.grad[k]
        return d, g / np.maximum(np.linalg.norm(g, axis=-1, keepdims=True), 1e-6)

    def push(self, p, gap):
        """I punti [p] portati ad almeno [gap] dalla superficie."""
        d, g = self.at(p)
        return p + g * np.clip(gap - d, 0, 0.012)[..., None]


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def scalp(base, count, rng):
    """[count] radici a caso dove la pelle ha la ricrescita dei capelli (si vede dal colore della texture)."""
    dg = bpy.context.evaluated_depsgraph_get()
    e = base.evaluated_get(dg)
    m = e.to_mesh()
    m.calc_loop_triangles()
    co = np.empty(len(m.vertices) * 3); m.vertices.foreach_get("co", co); co = co.reshape(-1, 3)
    w = np.array(e.matrix_world); co = co @ w[:3, :3].T + w[:3, 3]
    no = np.empty(len(m.vertices) * 3); m.vertices.foreach_get("normal", no); no = no.reshape(-1, 3) @ w[:3, :3].T
    tri = np.empty(len(m.loop_triangles) * 3, int); m.loop_triangles.foreach_get("vertices", tri); tri = tri.reshape(-1, 3)
    lo = np.empty(len(m.loop_triangles) * 3, int); m.loop_triangles.foreach_get("loops", lo); lo = lo.reshape(-1, 3)
    uv = np.empty(len(m.loops) * 2); m.uv_layers.active.data.foreach_get("uv", uv); uv = uv.reshape(-1, 2)
    e.to_mesh_clear()
    mask = SCALP(uv[lo].mean(axis=1)) & (co[tri][:, :, 2].min(axis=1) > 1.5)
    tri, lo = tri[mask], lo[mask]
    c = co[tri]
    area = np.linalg.norm(np.cross(c[:, 1] - c[:, 0], c[:, 2] - c[:, 0]), axis=1)
    pick = rng.choice(len(tri), count * 3, p=area / area.sum())
    a = rng.random((count * 3, 2)); a = np.where(a.sum(axis=1, keepdims=True) > 1, 1 - a, a)
    k = np.c_[1 - a.sum(axis=1), a][:, :, None]
    p, n, t = (co[tri[pick]] * k).sum(1), unit((no[tri[pick]] * k).sum(1)), (uv[lo[pick]] * k).sum(1)
    keep = rng.random(len(p)) < DENSITY(t)
    return p[keep][:count], n[keep][:count]


def SCALP(uv):
    return (uv[:, 0] > 0.63) & (uv[:, 0] < 0.93) & (uv[:, 1] > 0.12) & (uv[:, 1] < 0.86)


def DENSITY(uv):
    h, w = STUBBLE.shape
    return STUBBLE[np.clip((uv[:, 1] * h).astype(int), 0, h - 1), np.clip((uv[:, 0] * w).astype(int), 0, w - 1)]


def stubble(path):
    """Dove crescono i capelli, dalla texture della pelle: 0..1, sfumato all'attaccatura."""
    global STUBBLE
    img = bpy.data.images.load(path)
    img.scale(512, 512)
    a = np.array(img.pixels[:], dtype=np.float32).reshape(512, 512, 4)[:, :, :3].mean(axis=2)
    bpy.data.images.remove(img)
    for _ in range(12):
        a = (np.roll(a, 1, 0) + np.roll(a, -1, 0) + np.roll(a, 1, 1) + np.roll(a, -1, 1) + a) / 5
    u, v = np.meshgrid((np.arange(512) + .5) / 512, (np.arange(512) + .5) / 512)
    s = 1 - smooth(HAIR_LUM - 0.03, HAIR_LUM + 0.03, a)
    s[(u < 0.63) | (u > 0.80)] = 0  # oltre c'è il viso, e le orecchie
    # l'attaccatura della texture è alta: la fronte finisce qualche centimetro prima
    ahead = np.abs(v - 0.485) < 0.14
    for _ in range(FRONT):
        s = np.where(ahead, np.maximum(s, np.roll(s, 1, 1)), s)
    for _ in range(5):
        s = (np.roll(s, 1, 0) + np.roll(s, -1, 0) + np.roll(s, 1, 1) + np.roll(s, -1, 1) + s) / 5
    STUBBLE = s
    return s


HAIR_LUM = 0.60
FRONT = 20 if ME.get("glow") else 16
SOFT = 0.55 if ME.get("glow") else 1.0
AHEAD = -0.045  # le radici più avanti di qui scendono davanti alle spalle, le altre dietro
PART = ME["part"]  # la riga, un filo a sinistra di lei
GUIDES, STRANDS, POINTS = 1400, 60000, 36
END = {"bob": 1.585, "mosso": 1.565, "frangia": 1.60, "corto": 1.60, "ricci": 1.63, "pixie": 1.70, "garcon": 1.672, "morbido": ME.get("end", 1.535)}[CUT]  # fin dove arrivano le punte


def fringe(p):
    if CUT != "frangia":
        return np.zeros(len(p), bool)
    return (p[:, 1] < -0.055) & (np.abs(p[:, 0]) < 0.052) & (p[:, 2] > 1.775)


def comb(p, n):
    d = comb0(p, n)
    if SHORT:
        top = smooth(1.75, 1.82, p[:, 2])
        side = np.where(p[:, 0] > PART, 1.0, -1.0)
        a = np.c_[side * 1.0 * top, -0.22 * top + 0.35 * (1 - top), 0.05 * top - 1.0 * (1 - top)]
        a -= n * (a * n).sum(axis=1, keepdims=True)
        return unit(unit(a) + n * (0.16 + 0.30 * top)[:, None])
    f = fringe(p)
    a = np.c_[p[:, 0] * 2.0, np.full(len(p), -1.0), np.full(len(p), -0.4)]
    a -= n * (a * n).sum(axis=1, keepdims=True)
    return np.where(f[:, None], unit(unit(a) + n * 0.25), d)


def comb0(p, n):
    """Da che parte è pettinata la radice: via dalla riga, e davanti anche all'indietro."""
    side = np.where(p[:, 0] > PART, 1.0, -1.0)
    front = 1 - smooth(-0.13, -0.02, p[:, 1])
    back = smooth(-0.02, 0.035, p[:, 1])  # dietro la riga finisce: giù dritti
    low = 1 - smooth(1.70, 1.79, p[:, 2])
    x = side * (0.8 + 0.1 * front) * (1 - back) + np.clip(p[:, 0] / 0.08, -1, 1) * 0.35 * back
    d = np.c_[x * (1 - 0.7 * low), 0.30 + 0.10 * front - 0.2 * low, 0.10 - 1.0 * low - 0.5 * back]
    d -= n * (d * n).sum(axis=1, keepdims=True)
    lift = 0.12 + SOFT * (0.22 + 0.28 * front) * (1 - low) * smooth(0.0, 0.035, np.abs(p[:, 0] - PART) + 0.012 * front)
    return unit(unit(d) + n * lift[:, None])


def drape(root, normal, solid, guard, rng):
    """Le ciocche guida cadono: peso, lunghezza che non cambia, testa e spalle che le tengono fuori."""
    count = len(root)
    # quelli di lato, sopra le spalle, sono più corti: ci si appoggiano appena invece di ammucchiarsi
    beside = smooth(0.045, 0.065, np.abs(root[:, 0])) * smooth(-0.075, -0.05, root[:, 1]) * (1 - smooth(0.0, 0.03, root[:, 1]))
    length = np.clip((root[:, 2] - END) * (1.13 if CUT != "ricci" else 0.9) + rng.normal(0, 0.006 if CUT in ("bob", "frangia") else 0.014, count), 0.025, 0.6)
    if SHORT:
        up = smooth(1.735, 1.83, root[:, 2])
        length = 0.034 + 0.050 * up + 0.020 * up * (root[:, 0] > PART) + rng.normal(0, 0.007, count)
    fr = fringe(root)
    length = np.where(fr, (root[:, 2] - 1.732) * 1.02 + 0.012 + rng.normal(0, 0.003, count), length)
    seg = (length / (POINTS - 1))[:, None]
    s = seg * np.arange(POINTS)
    first = comb(root, normal)
    p = root[:, None] + first[:, None] * s[:, :, None]
    # partenza: segue la pettinatura per poco, poi giù
    down = np.array([0, 0.0, -1.0])
    for i in range(1, POINTS):
        k = smooth(0.0, 0.16, s[:, i])[:, None]
        p[:, i] = p[:, i - 1] + unit(first * (1 - k) + down * k) * seg
    layer = rng.random(count) ** 0.8
    gap = 0.002 + SOFT * (0.006 + 0.021 * layer[:, None]) * smooth(0.0, 0.09, s) * (1 - 0.5 * smooth(0.2, 0.3, s))
    free = smooth(0.02, 0.05, s)
    ahead = (END < 1.5) * np.where(root[:, 1] < AHEAD, -1.0, 1.0)[:, None]
    for it in range(320):
        p[:, 2:, 2] -= 0.004 * (1 - 0.6 * it / 320)
        # sulle spalle non si allargano: scendono davanti o dietro
        deep = 1 - smooth(1.50, 1.60, p[:, 2:, 2])
        touch = (solid.at(p[:, 2:])[0] < 0.018) * smooth(0.045, 0.08, np.abs(p[:, 2:, 0]))
        p[:, 2:, 1] += ahead * 0.0016 * deep * touch
        wide = (0.160 if SOFT == 1 else 0.132) - (0.025 if SOFT == 1 else 0.055 * (ahead > 0) * (END < 1.5)) * deep
        p[:, 2:, 0] -= np.clip(p[:, 2:, 0] - wide, 0, 0.006) + np.clip(p[:, 2:, 0] + wide, -0.006, 0)
        p[:, 1] = root + first * seg
        for i in range(2, POINTS):  # dalla radice alla punta: ogni punto alla sua distanza, rigido solo vicino alla radice
            straight = unit(p[:, i - 1] - p[:, i - 2])
            stiff = 0.45 * (1 - smooth(0.0, 0.11, s[:, i]))[:, None] + 0.02
            p[:, i] = p[:, i - 1] + unit(unit(p[:, i] - p[:, i - 1]) * (1 - stiff) + straight * stiff) * seg
        q = solid.push(p, gap)
        q = q + (guard(q) - q) * free[:, :, None]
        p[:, 2:] = q[:, 2:]
    return p, s


def guard(p):
    """Tiene libero il viso: un uovo invisibile davanti."""
    if CUT in ("pixie", "frangia"):
        return p
    c, r = np.array([0.004, -0.17, 1.66]), np.array([0.080, 0.12, 0.145 if CUT not in ("corto", "garcon", "morbido") else 0.17])
    d = (p - c) / r
    n = np.linalg.norm(d, axis=-1, keepdims=True)
    out = p.copy()
    k = np.where(n < 1, 1 / np.maximum(n, 1e-3), 1.0)
    out[..., 0] = np.where(n[..., 0] < 1, c[0] + np.where(d[..., 0] + 0.02 * np.sign(p[..., 0] - PART) >= 0, 1, -1) * r[0] * np.sqrt(np.maximum(0, 1 - d[..., 1] ** 2 - d[..., 2] ** 2)), p[..., 0])
    return p + np.clip(out - p, -0.01, 0.01)


def wave(p, s, phase, size, long):
    """Le onde: larghe, più forti verso le punte."""
    t = unit(np.gradient(p, axis=1))
    side = unit(np.cross(t, np.array([0.0, 0.0, 1.0]) + 1e-3))
    # lungo la testa «di lato» è lungo la sua curva; l'altro verso esce in fuori
    normal = np.cross(side, t)
    a = size * (smooth(0.05, 0.22, s) if CUT != "ricci" else smooth(0.0, 0.05, s))
    w = 2 * np.pi * s / long + phase
    return p + side * (a * np.sin(w))[..., None] + normal * (0.7 * a * np.cos(w))[..., None]


def hair(base, clothes, rig, seed=4):
    import gait
    rng = np.random.default_rng(seed)
    gait.apply(rig, "stand")
    bpy.context.view_layer.update()
    low, high, step = np.array([-0.26, -0.30, 1.32]), np.array([0.26, 0.24, 1.94]), 0.008
    solid = Solid(field([base] + clothes, low, high, step), low, step)
    g0, gn = scalp(base, GUIDES, rng)
    print("HAIR roots", g0.min(axis=0), g0.max(axis=0), flush=True)
    guide, s = drape(g0, gn, solid, guard, rng)
    angle = np.arctan2(g0[:, 0] - PART, g0[:, 1] + 0.02)
    phase = angle * 2.2 + 5 * g0[:, 2] / 0.1 + rng.normal(0, 0.5, len(g0))
    guide = wave(guide, s, phase[:, None], {"bob": 0.0025, "frangia": 0.002, "pixie": 0.0035, "garcon": 0.008, "morbido": 0.015, "mosso": 0.017, "corto": 0.011, "ricci": 0.017}[CUT] * rng.uniform(0.7, 1.3, (len(g0), 1)), {"bob": 0.2, "frangia": 0.2, "pixie": 0.07, "garcon": 0.085, "morbido": 0.125, "mosso": 0.10, "corto": 0.10, "ricci": 0.034}[CUT] * rng.uniform(0.9, 1.1, (len(g0), 1)))
    guide = solid.push(solid.push(guide, 0.003), 0.003)
    rel = guide - g0[:, None]
    root, _ = scalp(base, STRANDS, rng)
    centers, _ = scalp(base, 2600, rng)

    def near(q, to, k):
        d = np.empty((len(q), k)); ids = np.empty((len(q), k), int)
        for a in range(0, len(q), 4000):
            x = q[a:a + 4000]
            dd = ((x[:, None] - to[None]) ** 2).sum(-1)
            if True:
                dd = dd + (fringe(x)[:, None] != fringe(to)[None]) + 1.0 * ((x[:, None, 0] > PART) != (to[None, :, 0] > PART)) + 1.0 * ((x[:, None, 1] < AHEAD) != (to[None, :, 1] < AHEAD))
            i = np.argpartition(dd, k - 1, axis=1)[:, :k] if k > 1 else dd.argmin(axis=1)[:, None]
            ids[a:a + 4000] = i
            d[a:a + 4000] = np.take_along_axis(dd, i, 1)
        return ids, np.sqrt(d)

    def grow(q):
        ids, d = near(q, g0, 3)
        w = 1 / (d + 0.002); w /= w.sum(axis=1, keepdims=True)
        out = np.repeat(q[:, None], POINTS, 1)
        for j in range(3):
            out += rel[ids[:, j]] * w[:, j, None, None]
        return out

    lock = grow(centers)
    mine = near(root, centers, 1)[0][:, 0]
    hairs = grow(root)
    u = np.linspace(0, 1, POINTS)
    pull = (0.15 + 0.65 * smooth(0.1, 0.8, u))[None, :, None] * rng.uniform(0.5, 1.0, (len(root), 1, 1))
    hairs = hairs * (1 - pull) + (lock[mine] + (root - centers[mine])[:, None] * (1 - 0.6 * u)[None, :, None]) * pull
    # ogni capello un po' per conto suo, e qualcuno fuori posto
    loose = np.where(rng.random(len(root)) < 0.04, 1.0 if CUT == "frangia" else 3.0, 1.0)[:, None, None]
    n1, n2 = rng.normal(0, 1, (2, len(root), 1, 3))
    f1, f2 = rng.uniform(0, 6.28, (2, len(root), 1, 1))
    x = u[None, :, None]
    hairs += loose * 0.0016 * smooth(0.02, 0.5, x) * (n1 * np.sin(5 * x + f1) + 0.6 * n2 * np.sin(13 * x + f2))
    hairs = solid.push(hairs, 0.0015 * smooth(0, 0.1, u)[None])
    hairs[:, 0] = root - 0.0
    cut = 1 - rng.random(len(root)) ** 3 * 0.35  # le punte non tutte pari
    at = u[None] * cut[:, None] * (POINTS - 1)
    i = np.minimum(at.astype(int), POINTS - 2); f = (at - i)[..., None]
    hairs = np.take_along_axis(hairs, i[..., None], 1) * (1 - f) + np.take_along_axis(hairs, i[..., None] + 1, 1) * f
    data = bpy.data.hair_curves.new("capelli")
    data.add_curves([POINTS] * len(root))
    data.attributes["position"].data.foreach_set("vector", hairs.astype(np.float32).ravel())
    r = data.attributes.get("radius") or data.attributes.new("radius", "FLOAT", "POINT")
    r.data.foreach_set("value", np.tile(0.00016 * (1 - 0.75 * u ** 2), len(root)).astype(np.float32))
    data.materials.append(hair_material())
    o = bpy.data.objects.new("capelli", data)
    bpy.context.scene.collection.objects.link(o)
    bpy.context.view_layer.update()
    o.parent, o.parent_type, o.parent_bone = rig, "BONE", "head"
    bpy.context.view_layer.update()
    from mathutils import Matrix
    o.matrix_world = Matrix.Identity(4)
    bpy.context.view_layer.update()
    return o


def thin(part):
    """Tiene solo una [part] (0..1) dei capelli, più grossi perché coprano uguale."""
    old = bpy.data.objects["capelli"].data
    n = len(old.curves)
    p = np.empty(n * POINTS * 3, dtype=np.float32)
    old.attributes["position"].data.foreach_get("vector", p)
    r = np.empty(n * POINTS, dtype=np.float32)
    old.attributes["radius"].data.foreach_get("value", r)
    keep = np.random.default_rng(1).permutation(n)[:int(n * part)]
    new = bpy.data.hair_curves.new("capelli")
    new.add_curves([POINTS] * len(keep))
    new.attributes["position"].data.foreach_set("vector", p.reshape(n, -1)[keep].ravel())
    a = new.attributes.get("radius") or new.attributes.new("radius", "FLOAT", "POINT")
    a.data.foreach_set("value", (r.reshape(n, -1)[keep] / part ** 0.75).ravel())
    new.materials.append(old.materials[0])
    bpy.data.objects["capelli"].data = new


def hair_material():
    m = bpy.data.materials.new("capelli")
    m.use_nodes = True
    t = m.node_tree
    t.nodes.clear()
    b = t.nodes.new("ShaderNodeBsdfHairPrincipled")
    b.model, b.parametrization = "CHIANG", "MELANIN"
    info = t.nodes.new("ShaderNodeHairInfo")
    ramp = t.nodes.new("ShaderNodeMapRange")  # castano scuro alle radici, più chiaro e caldo verso le punte
    for k, v in ((1, 0.15), (2, 0.95), (3, 0.80), (4, 0.60)):
        ramp.inputs[k].default_value = {1: .15, 2: .95, 3: ME["color"][0], 4: ME["color"][1]}[k]
    t.links.new(info.outputs["Intercept"], ramp.inputs[0])
    t.links.new(ramp.outputs[0], b.inputs["Melanin"])
    b.inputs["Melanin Redness"].default_value = ME["color"][2]
    b.inputs["Roughness"].default_value = 0.32
    b.inputs["Radial Roughness"].default_value = 0.42
    b.inputs["Random Color"].default_value = 0.25
    b.inputs["Random Roughness"].default_value = 0.2
    t.links.new(info.outputs["Random"], b.inputs["Random"])
    out = t.nodes.new("ShaderNodeOutputMaterial")
    t.links.new(b.outputs[0], out.inputs[0])
    return m


def pixels(img):
    w, h = img.size
    a = np.empty(w * h * 4, dtype=np.float32)
    img.pixels.foreach_get(a)
    return a.reshape(h, w, 4)


def textures(o):
    """Le immagini a colori dei materiali di [o] (non quelle dei rilievi)."""
    seen = []

    def walk(tree):
        for n in tree.nodes:
            if n.type == "TEX_IMAGE" and n.image and n.image.colorspace_settings.name == "sRGB" and n.image not in seen:
                seen.append(n.image)
            if n.type == "GROUP" and n.node_tree:
                walk(n.node_tree)
    for m in o.data.materials:
        walk(m.node_tree)
    return seen


def paint(img, change):
    """Cambia i colori dell'immagine e la tiene dentro al .blend."""
    a = pixels(img)
    a[:, :, :3] = np.clip(change(a[:, :, :3]), 0, 1)
    img.pixels.foreach_set(a.ravel())
    img.pack()


def black(rgb):
    """Giacca e camicia nere, senza righe; i jeans restano jeans, più scuri."""
    r, g, b = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]
    jeans = smooth(0.03, 0.09, b - r)[:, :, None]
    lum = rgb.min(axis=2, keepdims=True)
    red = smooth(0.08, 0.2, r - g)[:, :, None]
    cloth = np.array([0.105, 0.108, 0.118]) * (0.6 + 1.1 * np.minimum(lum, 0.45)) * (1 - 0.25 * red)
    return cloth * (1 - jeans) + rgb * np.array([0.42, 0.45, 0.52]) * jeans


def cream(rgb):
    """Maglia chiara liscia al posto di quella blu; i jeans restano jeans."""
    h, w = rgb.shape[:2]
    u, v = np.meshgrid((np.arange(w) + .5) / w, (np.arange(h) + .5) / h)
    top = ((v > 0.593) | (u > 0.77) | ((u > 0.735) & (v < 0.34)))[:, :, None]
    lum = rgb.mean(axis=2, keepdims=True)
    mid = np.median(lum[int(h * .7):int(h * .9), :int(w * .3)])
    k = np.where(lum / mid < 0.8, 1.0, np.clip(lum / mid, 0.92, 1.08))
    plain = (rgb[:, :, 2:] - rgb[:, :, :1]) > 0.2  # il blu; scritte e bordi diventano lisci
    return np.where(top, np.array([0.80, 0.765, 0.70]) * np.where(plain, k, 1.0), rgb * np.array([0.6, 0.64, 0.72]))


def glow(out, u, v):
    """Guance, lentiggini e labbra."""
    rng = np.random.default_rng(3)
    h, w = u.shape
    for c in (0.533, 0.437):
        b = np.exp(-((u - 0.872) / 0.020) ** 2 - ((v - c) / 0.026) ** 2)[:, :, None]
        out = out * (1 - b * np.array([0.02, 0.13, 0.12]))
    f = np.zeros((h, w))
    for _ in range(150):
        y = rng.normal(0.485, 0.034); x = rng.normal(0.866, 0.009)
        r = rng.uniform(0.7, 1.4) * w / 2048; a = rng.uniform(0.05, 0.16)
        i, j = int(y * h), int(x * w); yy, xx = np.mgrid[-7:8, -7:8]
        f[i - 7:i + 8, j - 7:j + 8] = np.maximum(f[i - 7:i + 8, j - 7:j + 8], a * np.exp(-(xx ** 2 + yy ** 2) / (2 * r * r)))
    out = out * (1 - f[:, :, None] * np.array([0.6, 0.9, 1.0]))
    lip = smooth(0.10, 0.22, out[:, :, 0] - out[:, :, 1] - 0.12)[:, :, None] * np.exp(-(((u - 0.911) / 0.020) ** 4 + ((v - 0.485) / 0.028) ** 4))[:, :, None]
    lum = out.mean(axis=2, keepdims=True)
    return out * (1 - 0.7 * lip) + 0.7 * lip * lum * np.array([1.38, 0.86, 0.80])


def pearls(base, rig):
    """Due perle ai lobi (il punto più basso dell'orecchio, trovato con la sua zona nella texture)."""
    from mathutils import Matrix
    dg = bpy.context.evaluated_depsgraph_get()
    e = base.evaluated_get(dg); m = e.to_mesh()
    uv = m.uv_layers.active.data
    seen = {l.vertex_index for l in m.loops if 0.825 < uv[l.index].uv[0] < 0.872 and (0.606 < uv[l.index].uv[1] < 0.636 or 0.334 < uv[l.index].uv[1] < 0.364)}
    pts = [e.matrix_world @ m.vertices[i].co for i in seen]
    e.to_mesh_clear()
    mat = bpy.data.materials.new("perla"); mat.use_nodes = True
    b = mat.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (0.86, 0.82, 0.76, 1); b.inputs["Roughness"].default_value = 0.18
    for s in (1, -1):
        side = [p for p in pts if p.x * s > 0.05 and p.z > 1.6]
        low = min(side, key=lambda p: p.z)
        print("LOBO", s, tuple(round(c, 4) for c in low), len(side))
        bpy.ops.mesh.primitive_uv_sphere_add(radius=0.0048, location=(low.x + 0.003 * s, low.y - 0.002, low.z - 0.003))
        o = bpy.context.object; o.name = "perla"; o.data.materials.append(mat)
        for f in o.data.polygons:
            f.use_smooth = True
        w = o.matrix_world.copy()
        o.parent, o.parent_type, o.parent_bone = rig, "BONE", "head"
        bpy.context.view_layer.update()
        o.matrix_world = w


def makeup(rgb):
    """Pelle un po' più calda e abbronzata, e sotto i capelli scura come loro."""
    h, w = rgb.shape[:2]
    out = rgb ** np.array(ME["tone"])
    u, v = np.meshgrid((np.arange(w) + .5) / w, (np.arange(h) + .5) / h)
    s = STUBBLE[np.clip((v * 512).astype(int), 0, 511), np.clip((u * 512).astype(int), 0, 511)][:, :, None]
    # le palpebre meno rosse
    k = (np.exp(-((u - 0.835) / 0.03) ** 2 - ((np.abs(v - 0.485) - 0.037) / 0.035) ** 2) * 0.75)[:, :, None]
    grey = out.mean(axis=2, keepdims=True) * np.array([1.16, 0.97, 0.87])
    out = out * (1 - k) + grey * k
    if ME.get("glow"):
        out = glow(out, u, v)
    return out * (1 - 0.93 * s) + np.array([0.07, 0.045, 0.035]) * (1 if ME["color"][0] > .8 else 3.5) * 0.93 * s


def hazel(rgb):
    """L'iride castana senza il rosso."""
    k = smooth(0.05, 0.15, rgb.max(axis=2) - rgb.min(axis=2))[:, :, None]
    return rgb * (1 - k) + rgb * np.array(ME.get("hazel", [0.92, 1.12, 0.95]) if ME["eye"].startswith("brown") else [1.0, 1.0, 1.0]) * k if ME["eye"].startswith("brown") else rgb * (1 - k) + (rgb * 0.5 + rgb.mean(axis=2, keepdims=True) * np.array([0.40, 0.40, 0.36])) * np.array(ME.get("hazel", (1, 1, 1))) * k


def ragazze_eye(img):
    d = os.path.dirname(bpy.path.abspath(img.filepath))
    return os.path.join(d, ME["eye"] + "_eye.png")


def finish(base, rig, skin):
    """[skin]: la texture della pelle, da cui si capisce dove crescono i capelli."""
    stubble(skin)
    eyes = next(o for o in bpy.data.objects if o.name.endswith("high-poly"))
    img = textures(eyes)[0]
    img.filepath = ragazze_eye(img); img.reload()
    clothes = [o for o in bpy.data.objects if "suit" in o.name]
    hair(base, clothes, rig)
    if ME.get("glow"):
        pearls(base, rig)
    for o, change in ((clothes[0], globals()[ME.get("cloth", "black")]), (base, makeup), (eyes, hazel)):
        for img in textures(o):
            paint(img, change)
