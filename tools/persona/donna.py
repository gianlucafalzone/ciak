# La donna dei movimenti e di «Luci»: il viso ([face], con le forme di MakeHuman) e, a persona pronta, i colori e i capelli
# ([finish]). I capelli sono 60.000 fili veri: qualche ciocca guida cade col suo peso su testa e spalle ([drape]), prende
# le onde ([wave]) e gli altri fili seguono le più vicine. Stanno attaccati alla testa, quindi vanno bene in ogni posa.
# La usa build.py con «subject».
import bpy, os
import numpy as np

FACE = {"head-oval": 0.8, "chin-triangle": 0.35, "chin-width-decr": 0.7, "chin-bones-decr": 0.5, "chin-height-decr": 0.15,
        "head-fat-decr": 0.35, "cheek-bones-incr": 0.45, "cheek-volume-decr": 0.25, "head-scale-horiz-decr": 0.55,
        "forehead-scale-vert-decr": 0.8, "nose-scale-horiz-decr": 0.35, "nose-point-width-decr": 0.35, "nose-width2-decr": 0.3,
        "nose-flaring-decr": 0.3, "nose-point-up": 0.15, "mouth-lowerlip-volume-incr": 0.35, "mouth-upperlip-volume-incr": 0.3,
        "mouth-upperlip-height-incr": 0.35, "mouth-lowerlip-height-incr": 0.25, "mouth-cupidsbow-incr": 0.3, "mouth-angles-up": 0.2,
        "eye-scale-incr": 0.55, "eye-corner2-up": 0.3, "eye-eyefold-down": 0.3, "eye-height2-decr": 0.15, "mouth-scale-horiz-decr": 0.1, "eyebrows-angle-up": 0.2, "eye-bag-decr": 0.5,
        "neck-scale-horiz-decr": 0.35, "measure-shoulder-dist-decr": 0.4}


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
FRONT = 16
AHEAD = -0.045  # le radici più avanti di qui scendono davanti alle spalle, le altre dietro
PART = 0.012  # la riga, un filo a sinistra di lei
ZIGZAG = 0.0  # quanto la riga va a destra e a sinistra: dritta dritta sembra disegnata
CROSS = 0.0  # quanto i capelli vicino alla riga la scavalcano (m)
SWEPT = 0.0  # quanto i ciuffi davanti vanno all'indietro, invece di cadere sulla fronte
JITTER = 0.0016  # quanto ogni capello va per conto suo
GUIDES, STRANDS, POINTS = 1400, 60000, 36
END = 1.445  # fin dove arrivano le punte
SHORTEST = 0.2  # la ciocca più corta
MELANIN = (0.95, 0.80)  # quanto sono scuri alle radici e alle punte
REDNESS = 0.33
WAVE, LONG, MESSY = 0.019, 0.115, 0.5  # le onde: quanto larghe, quanto lunghe (m), quanto ognuna per conto suo
VOLUME = 1.0  # quanto stanno sollevati dalla testa
LOCKS = 2600  # in quante ciocche si raccolgono


def part(p):
    """Dove passa la riga all'altezza (avanti e indietro) dei punti [p]."""
    y = p[..., 1]
    return PART + ZIGZAG * (np.sin(75 * y) + 0.5 * np.sin(190 * y + 1.3))


def comb(p, n):
    """Da che parte è pettinata la radice: via dalla riga, e davanti anche all'indietro."""
    side = np.where(p[:, 0] > part(p), 1.0, -1.0)
    front = 1 - smooth(-0.13, -0.02, p[:, 1])
    back = smooth(-0.02, 0.035, p[:, 1])  # dietro la riga finisce: giù dritti
    low = 1 - smooth(1.70, 1.79, p[:, 2])
    x = side * (0.8 + 0.1 * front) * (1 - back) + np.clip(p[:, 0] / 0.08, -1, 1) * 0.35 * back
    d = np.c_[x * (1 - 0.7 * low), 0.30 + (0.10 + SWEPT) * front - 0.2 * low, 0.10 - 1.0 * low - 0.5 * back]
    d -= n * (d * n).sum(axis=1, keepdims=True)
    lift = 0.12 + (0.22 + 0.28 * front) * (1 - low) * smooth(0.0, 0.035, np.abs(p[:, 0] - PART) + 0.012 * front)
    return unit(unit(d) + n * lift[:, None])


def drape(root, normal, solid, guard, rng):
    """Le ciocche guida cadono: peso, lunghezza che non cambia, testa e spalle che le tengono fuori."""
    count = len(root)
    # quelli di lato, sopra le spalle, sono più corti: ci si appoggiano appena invece di ammucchiarsi
    beside = smooth(0.045, 0.065, np.abs(root[:, 0])) * smooth(-0.075, -0.05, root[:, 1]) * (1 - smooth(0.0, 0.03, root[:, 1]))
    length = np.clip((root[:, 2] - END - 0.075 * beside) * 1.13 + rng.normal(0, 0.02, count), SHORTEST, 0.6)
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
    gap = 0.002 + (0.006 + 0.021 * layer[:, None]) * VOLUME * smooth(0.0, 0.09, s) * (1 - 0.5 * smooth(0.2, 0.3, s))
    free = smooth(0.02, 0.05, s)
    ahead = np.where(root[:, 1] < AHEAD, -1.0, 1.0)[:, None]
    for it in range(320):
        p[:, 2:, 2] -= 0.004 * (1 - 0.6 * it / 320)
        # sulle spalle non si allargano: scendono davanti o dietro
        deep = 1 - smooth(1.50, 1.60, p[:, 2:, 2])
        touch = (solid.at(p[:, 2:])[0] < 0.018) * smooth(0.045, 0.08, np.abs(p[:, 2:, 0]))
        p[:, 2:, 1] += ahead * 0.0016 * deep * touch
        wide = 0.160 - 0.025 * deep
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
    c, r = np.array([0.004, -0.17, 1.67]), np.array([0.086, 0.12, 0.13])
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
    a = size * smooth(0.07, 0.30, s)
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
    phase = angle * 2.2 + 5 * g0[:, 2] / 0.1 + rng.normal(0, MESSY, len(g0))
    guide = wave(guide, s, phase[:, None], WAVE * rng.uniform(0.7, 1.3, (len(g0), 1)), LONG * rng.uniform(0.9, 1.1, (len(g0), 1)))
    for _ in range(4):  # neanche le onde vanno sul viso
        guide += (guard(guide) - guide) * smooth(0.02, 0.05, s)[:, :, None]
    guide = solid.push(solid.push(guide, 0.003), 0.003)
    rel = guide - g0[:, None]
    root, _ = scalp(base, STRANDS, rng)
    centers, _ = scalp(base, LOCKS, rng)

    def near(q, to, k):
        d = np.empty((len(q), k)); ids = np.empty((len(q), k), int)
        for a in range(0, len(q), 4000):
            x = q[a:a + 4000]
            dd = ((x[:, None] - to[None]) ** 2).sum(-1)
            left = x[:, 0] - part(x) + rng.normal(0, CROSS, len(x)) > 0
            dd = dd + 1.0 * (left[:, None] != (to[None, :, 0] > part(to)[None])) + 1.0 * ((x[:, None, 1] < AHEAD) != (to[None, :, 1] < AHEAD))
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
    loose = np.where(rng.random(len(root)) < 0.04, 3.0, 1.0)[:, None, None]
    n1, n2 = rng.normal(0, 1, (2, len(root), 1, 3))
    f1, f2 = rng.uniform(0, 6.28, (2, len(root), 1, 1))
    x = u[None, :, None]
    hairs += loose * JITTER * smooth(0.02, 0.5, x) * (n1 * np.sin(5 * x + f1) + 0.6 * n2 * np.sin(13 * x + f2))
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


_still = {}


def sway(pose):
    """Camminando e correndo i capelli ondeggiano: le punte vanno da un lato all'altro una volta ogni due passi, si
    sollevano a ogni passo e restano un po' indietro, sempre in ritardo sulla testa. Le radici stanno ferme."""
    o = bpy.data.objects.get("capelli")
    if o is None:
        return
    at = o.data.attributes["position"].data
    n = len(o.data.curves)
    if o.data.name not in _still:
        p = np.empty(n * POINTS * 3, dtype=np.float32)
        at.foreach_get("vector", p)
        _still[o.data.name] = p.reshape(n, POINTS, 3)
    p = _still[o.data.name].copy()
    if pose != "stand":
        running = pose.startswith("run")
        name, _, level = pose.partition("x")
        frames, levels = (RUN_FRAMES, RUN_STEPS) if running else (WALK_FRAMES, WALK_STEPS)
        amount = int(level) / levels if level else 1.0
        phase = int(name[-2:]) / frames
        root = p[:, :1]
        w = smooth(0.02, 0.24, root[:, :, 2] - p[:, :, 2])  # quanto pende sotto la sua radice
        own = 0.5 * np.sin(40 * root[:, :, 0] + 31 * root[:, :, 1])  # ogni ciocca un po' per conto suo
        turn = 2 * np.pi * phase - 1.6 * w + own
        step = 4 * np.pi * phase - 2.2 * w + own
        big = amount * (1.5 if running else 1.0)
        p[:, :, 0] += big * w * (0.028 * np.sin(turn) + 0.006 * np.sin(step + 1.0))
        p[:, :, 2] += big * w ** 2 * 0.014 * (1 + np.sin(step))
        p[:, :, 1] += big * w ** 2 * ((0.055 if running else 0.016) + 0.012 * np.sin(step + 0.8))
    at.foreach_set("vector", p.ravel())
    o.data.update_tag()


# i fotogrammi di un ciclo e i gradi del passo, come in People.kt
WALK_FRAMES, RUN_FRAMES, WALK_STEPS, RUN_STEPS = 72, 24, 20, 10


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
    for k, v in ((1, 0.15), (2, MELANIN[0]), (3, MELANIN[1]), (4, 0.60)):
        ramp.inputs[k].default_value = v
    t.links.new(info.outputs["Intercept"], ramp.inputs[0])
    t.links.new(ramp.outputs[0], b.inputs["Melanin"])
    b.inputs["Melanin Redness"].default_value = REDNESS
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


def makeup(rgb):
    """Pelle un po' più calda e abbronzata, e sotto i capelli scura come loro."""
    h, w = rgb.shape[:2]
    out = rgb ** np.array([1.06, 1.14, 1.20])
    u, v = np.meshgrid((np.arange(w) + .5) / w, (np.arange(h) + .5) / h)
    s = STUBBLE[np.clip((v * 512).astype(int), 0, 511), np.clip((u * 512).astype(int), 0, 511)][:, :, None]
    # le palpebre meno rosse
    k = (np.exp(-((u - 0.835) / 0.03) ** 2 - ((np.abs(v - 0.485) - 0.037) / 0.035) ** 2) * 0.75)[:, :, None]
    grey = out.mean(axis=2, keepdims=True) * np.array([1.16, 0.97, 0.87])
    out = out * (1 - k) + grey * k
    return out * (1 - 0.93 * s) + np.array([0.07, 0.045, 0.035]) * 0.93 * s


def hazel(rgb):
    """L'iride castana senza il rosso."""
    k = smooth(0.05, 0.15, rgb.max(axis=2) - rgb.min(axis=2))[:, :, None]
    return rgb * (1 - k) + rgb * np.array([0.92, 1.12, 0.95]) * k


def finish(base, rig, skin):
    """[skin]: la texture della pelle, da cui si capisce dove crescono i capelli."""
    stubble(skin)
    eyes = next(o for o in bpy.data.objects if o.name.endswith("high-poly"))
    clothes = [o for o in bpy.data.objects if "suit" in o.name]
    hair(base, clothes, rig)
    for o, change in ((clothes[0], black), (base, makeup), (eyes, hazel)):
        for img in textures(o):
            paint(img, change)
