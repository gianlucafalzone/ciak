# I capelli ricalcati sul riferimento: per ogni lato della riga, una fila di coppie di punti dell'immagine (il bordo verso
# il viso e il bordo di fuori), dall'alto in basso. I fili riempiono la fascia fra i due bordi, raccolti in grandi ciocche
# a S; la profondità viene dalla testa e dalla maglia (davanti), e un secondo strato copre la nuca e la schiena.
import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree
from scipy.interpolate import PchipInterpolator
from scipy.ndimage import gaussian_filter, gaussian_filter1d


def rows(text):
    a = np.array([float(v) for v in text.replace(",", " ").split()])
    return a.reshape(-1, 4)  # x, y verso il viso; x, y di fuori


A_LEFT = rows("""204,79 212,14   191,84 188,15   172,98 162,28   158,138 126,75   150,185 106,142   150,235 95,218   170,285 78,305
                 192,345 74,368   198,420 78,436   204,500 82,515   214,590 98,592   222,652 160,660""")
A_RIGHT = rows("""204,79 212,14   226,82 244,13   262,93 279,29   296,135 326,75   316,182 348,140   322,222 372,208   306,280 376,292
                  296,335 404,345   294,390 408,395   278,495 438,495   274,600 424,582   290,648 405,640""")
A2_LEFT = np.r_[A_LEFT[:8], rows("200,388 80,392   204,412 112,420")]
A2_RIGHT = np.r_[A_RIGHT[:8], rows("292,388 404,392   300,416 372,424")]
B1_LEFT = rows("""116,92 128,44   103,98 108,41   90,114 88,53   80,148 56,94   83,190 42,152   90,224 31,205   99,264 23,258
                  116,300 14,304   122,328 22,334   110,348 60,350""")
B1_RIGHT = rows("""116,92 128,44   134,91 160,37   155,96 196,51   186,135 236,94   214,164 256,147   232,192 267,196   229,243 281,243
                   220,274 292,274   222,306 288,308   234,328 262,330""")
B2_LEFT = rows("""729,96 746,37   712,103 724,35   695,120 698,48   686,153 657,100   689,195 638,158   703,232 630,212   724,274 621,274
                  752,317 616,333   757,391 672,362   768,444 698,444   788,480 728,494""")
B2_RIGHT = rows("""729,96 746,37   746,92 776,32   765,96 807,50   795,136 848,94   820,164 870,142   841,192 886,190   838,243 892,258
                   834,296 902,327   838,359 899,391   848,433 896,444   852,488 874,494""")

# colori (lineari): radice, mezzo, riflessi; dove cominciano i riflessi (y del riferimento); le onde in pixel
STYLE = {
    "A1": dict(left=A_LEFT, right=A_RIGHT, root=(.018, .008, .004), mid=(.036, .015, .0065), light=(.22, .085, .028), from_y=(230, 430), amp=14.0, long=122),
    "A2": dict(left=A2_LEFT, right=A2_RIGHT, root=(.018, .008, .004), mid=(.036, .015, .0065), light=(.22, .085, .028), from_y=(180, 360), amp=12.0, long=108),
    "B1": dict(left=B1_LEFT, right=B1_RIGHT, root=(.007, .0035, .0022), mid=(.022, .0085, .004), light=(.130, .044, .013), from_y=(130, 300), amp=8.0, long=118),
    "B2": dict(left=B2_LEFT, right=B2_RIGHT, root=(.007, .0035, .0022), mid=(.020, .0078, .0036), light=(.120, .040, .012), from_y=(200, 440), amp=7.5, long=150),
}
PEARLS = {"B1": [(101, 257), (236, 202)], "B2": [(706, 254), (848, 204)]}
for _name, _style in STYLE.items():
    _style["name"] = _name
POINTS = 56


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


class Depth:
    """Per ogni punto dell'immagine, quanto avanti (o indietro) arrivano testa e maglia."""

    def __init__(self, d, world, y0, back):
        W, H = d["size"]
        x0, x1 = (-120, W + 120) if W < 600 else (-60, W + 130)
        self.x0, self.y0_px, self.step = x0, -40, 4.0
        xs = np.arange(x0, x1, self.step)
        ys = np.arange(-40, H + 80, self.step)
        dg = bpy.context.evaluated_depsgraph_get()
        trees = []
        for name in ("pelle", "maglia"):
            o = bpy.data.objects[name].evaluated_get(dg)
            m = o.to_mesh()
            trees.append(BVHTree.FromPolygons([v.co.copy() for v in m.vertices], [tuple(p.vertices) for p in m.polygons]))
            o.to_mesh_clear()
        dir_ = Vector(d["R"] @ np.array([0.0, 1.0, 0.0]))
        if back:
            dir_ = -dir_
        raw = np.full((len(ys), len(xs)), y0)
        hit = np.zeros(raw.shape, bool)
        for i, py in enumerate(ys):
            for j, px in enumerate(xs):
                o = Vector(world(px, py)) - dir_ * 0.8
                found = [h for h in (tr.ray_cast(o, dir_)[0] for tr in trees) if h is not None]
                if found:
                    v = max(h.y for h in found) if back else min(h.y for h in found)
                    raw[i, j] = max(v, y0) if back else min(v, y0)
                    hit[i, j] = True
        soft = gaussian_filter(raw, 3.5)
        self.map = np.maximum(soft, gaussian_filter(raw, 1.0)) if back else np.minimum(soft, gaussian_filter(raw, 1.0))
        self.hit = gaussian_filter(hit * 1.0, 3.0)

    def at(self, p, what=None):
        m = self.map if what is None else what
        x = np.clip((p[..., 0] - self.x0) / self.step, 0, m.shape[1] - 1.001)
        y = np.clip((p[..., 1] - self.y0_px) / self.step, 0, m.shape[0] - 1.001)
        i, j = y.astype(int), x.astype(int)
        fy, fx = y - i, x - j
        return (m[i, j] * (1 - fx) * (1 - fy) + m[i, j + 1] * fx * (1 - fy) + m[i + 1, j] * (1 - fx) * fy
                + m[i + 1, j + 1] * fx * fy)


def ribbon(table, u, v):
    """I punti dell'immagine dei fili a distanza [u] (0 viso, 1 fuori) lungo la fascia, alle lunghezze [v] (fili x punti)."""
    step = np.linalg.norm(np.diff(table.reshape(-1, 2, 2), axis=0), axis=2).mean(axis=1)
    t = np.r_[0, np.cumsum(np.maximum(step, 1))]
    t /= t[-1]
    f = PchipInterpolator(t, table, axis=0)
    at = f(np.clip(v, 0, 1))
    return at[..., :2] * (1 - u[..., None]) + at[..., 2:] * u[..., None]


def sheet(table, side, count, depth, world, d, style, rng, back, clumps):
    v = np.linspace(0, 1, POINTS)
    cid = rng.integers(0, clumps, count)
    center = (cid + 0.5) / clumps
    u = np.clip(center + rng.normal(0, 0.55 / clumps, count), -0.02, 1.02)
    phase = rng.uniform(-0.9, 0.9, clumps) + (1.3 if side > 0 else 0) + np.arange(clumps) * 0.35
    length = rng.uniform(0.86, 1.0, clumps)
    lift = rng.random(clumps)
    spread = rng.normal(0, 1, clumps)
    # le ciocche si stringono scendendo
    pull = 0.68 * smooth(0.22, 0.75, v)[None, :] * rng.uniform(0.5, 1.0, (count, 1))
    uu = u[:, None] * (1 - pull) + (center[:, None] + rng.normal(0, 0.012, (count, 1))) * pull
    uu = uu + rng.normal(0, 0.11, (count, 1)) * (1 - smooth(0.05, 0.4, v))[None, :]
    uu = np.clip(uu, -0.03, 1.03)
    end = np.clip(length[cid] - rng.random(count) ** 1.5 * 0.22 + rng.normal(0, 0.012, count), 0.3, 1.0)
    # partono un poco sotto la riga: la cima la copre la calotta, che segue il cranio
    begin = 0.09 + (0.10 if back else 0.0) + 0.17 * np.clip(u, 0, 1)[:, None] + rng.uniform(0.0, 0.09, (count, 1))
    vv = begin + v[None, :] * np.maximum(end[:, None] - begin, 0.1)
    p = ribbon(table, uu, vv)
    # l'inizio rientra verso il centro della testa: si infila sotto la calotta senza sporgere
    middle = table[2, :2]
    tuck = (1 - smooth(0.0, 0.2, vv - begin)) * 0.2
    p = p + (middle - p) * tuck[..., None]
    w = 2 * np.pi * p[..., 1] / style["long"] + phase[cid][:, None] + rng.normal(0, 0.18, (count, 1))
    amp = style["amp"] * smooth(0.2, 0.55, vv) * rng.uniform(0.75, 1.2, (count, 1))
    amp = amp * (0.35 + 0.65 * smooth(0.0, 0.3, uu))  # accanto al viso le onde restano quiete
    p[..., 0] += amp * np.sin(w)
    # ogni filo un poco per conto suo, qualcuno di più
    loose = np.where(rng.random(count) < 0.035, 3.5, 1.0)[:, None]
    f1, f2 = rng.uniform(0, 6.28, (2, count, 1))
    n1, n2 = rng.normal(0, 1, (2, count, 2))
    wig = np.sin(6 * v + f1)[..., None] * n1[:, None] + 0.6 * np.sin(15 * v + f2)[..., None] * n2[:, None]
    p += (loose * smooth(0.04, 0.4, v)[None, :])[..., None] * wig * 1.7

    # ciocche piccole dentro le grandi: ognuna scarta un po' e ha il suo tono
    small = rng.integers(0, 16, count) + 16 * cid
    a1, a2 = rng.normal(0, 1, (2, clumps * 16, 2))
    g1, g2 = rng.uniform(0, 6.28, (2, clumps * 16, 1))
    drift = np.sin(5 * v + g1[small])[..., None] * a1[small][:, None] + 0.5 * np.sin(12 * v + g2[small])[..., None] * a2[small][:, None]
    p += drift * (0.7 + 3.0 * smooth(0.05, 0.5, v))[None, :, None]
    p += rng.normal(0, 0.7, (count, 1, 2))
    tone = np.clip(rng.lognormal(0, 0.28, clumps * 16), 0.55, 1.9)[small]

    y = depth.at(p)
    outside = 1 - np.clip(depth.at(p, depth.hit) * 1.3, 0, 1)
    gap = (0.0012 + smooth(0.0, 0.18, vv) * (0.004 + 0.016 * lift[cid][:, None]) + rng.random((count, 1)) * 0.004 * smooth(0, 0.1, vv))
    wave_y = 0.006 * smooth(0.2, 0.5, vv) * np.cos(w)
    sign = 1 if back else -1
    gap = gap + rng.random((count, 1)) ** 3 * 0.007 * smooth(0.02, 0.2, v)[None, :]
    y = y + sign * (gap + outside * (0.006 + np.abs(spread[cid])[:, None] * 0.014 + rng.random((count, 1)) * 0.012) * smooth(0.0, 0.3, vv)) + wave_y * sign * 0.7
    y = gaussian_filter1d(y, 1.6, axis=1, mode="nearest")
    lim = depth.at(p)
    if not back:  # fra occhi e mento i fili del bordo passano di fianco alla guancia, non sopra
        eyes, chin = float(d["ref"][[33, 263], 1].mean()), float(d["ref"][152, 1])
        band = smooth(eyes - 10, eyes + 25, p[..., 1]) * (1 - smooth(chin - 5, chin + 30, p[..., 1])) * (1 - smooth(0.12, 0.4, uu))
        beside = float(d["eyes"][:, 1].mean()) + 0.040
        y = y + (np.maximum(y, beside) - y) * band
        lim = np.where(band > 0.05, 9.0, lim) + sign * 0.0012
    y = np.maximum(y, lim) if back else np.minimum(y, lim)
    if back:  # dietro la nuca l'inizio sta aderente
        y = lim + (y - lim) * smooth(0.0, 0.18, vv - begin)

    # dal punto dell'immagine allo spazio, lungo il raggio di chi guardava, fino alla profondità y
    s, R, t = float(d["s"]), d["R"], d["t"]
    q = np.stack([p[..., 0], np.zeros(p.shape[:2]), -p[..., 1]], -1) @ (s * R).T + t
    ray = R @ np.array([0.0, 1.0, 0.0])
    pos = q + ray * ((y - q[..., 1]) / ray[1])[..., None]

    # il colore: scuro alla radice, riflessi a ciocche dalla metà in giù
    lo, hi = style["from_y"]
    k = smooth(lo, hi, p[..., 1])[..., None]
    shine = np.clip(rng.normal(0.25, 0.3, clumps), 0, 0.85)[cid] + rng.normal(0, 0.14, count)
    shine = np.clip(shine + (rng.random(count) < 0.07) * 0.5, 0, 1)[:, None, None]
    root, mid, light = (np.array(style[n]) for n in ("root", "mid", "light"))
    col = root * (1 - k) + (mid * (1 - shine) + light * shine) * k
    col = col * (tone[:, None, None] * rng.uniform(0.75, 1.25, (count, 1, 1)))
    return pos, col


def wisps(table, side, depth, world, d, style, rng, count=260):
    """I capellini corti dell'attaccatura, che ammorbidiscono il bordo verso la fronte."""
    v = np.linspace(0, 1, POINTS)
    top = len(table) // 2
    a = rng.uniform(0.0, 0.2, count)[:, None]
    vv = a + v[None, :] * rng.uniform(0.04, 0.14, (count, 1))
    uu = rng.uniform(-0.02, 0.05, (count, 1)) - 0.02 * v[None, :] * rng.random((count, 1))
    p = ribbon(table, uu * np.ones((1, POINTS)), vv)
    p += (np.sin(5 * v[None, :] + rng.uniform(0, 6.3, (count, 1)))[..., None] * rng.normal(0, 1.6, (count, 1, 2))) * v[None, :, None]
    y = depth.at(p) - 0.0015 - 0.003 * rng.random((count, 1))
    s, R, t = float(d["s"]), d["R"], d["t"]
    q = np.stack([p[..., 0], np.zeros(p.shape[:2]), -p[..., 1]], -1) @ (s * R).T + t
    ray = R @ np.array([0.0, 1.0, 0.0])
    pos = q + ray * ((y - q[..., 1]) / ray[1])[..., None]
    col = np.array(style["root"]) * 1.6 * rng.uniform(0.7, 1.4, (count, 1, 1)) * np.ones((1, POINTS, 1))
    return pos, col


def cap(d, table_l, world, style, rng, count=19000):
    """La cima: fili che nascono su tutto il cranio, via dalla riga e giù, appoggiati alla testa."""
    skin = bpy.data.objects["pelle"].data
    skin.calc_loop_triangles()
    co = np.empty(len(skin.vertices) * 3)
    skin.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3)
    cute = np.empty(len(skin.vertices), np.float32)
    skin.attributes["cute"].data.foreach_get("value", cute)
    tri = np.empty(len(skin.loop_triangles) * 3, int)
    skin.loop_triangles.foreach_get("vertices", tri)
    tri = tri.reshape(-1, 3)
    eye = float(d["eyes"][:, 2].mean())
    tri = tri[(cute[tri].mean(1) > 0.75) & (co[tri][:, :, 2].min(1) > eye - 0.01)]
    c = co[tri]
    area = np.linalg.norm(np.cross(c[:, 1] - c[:, 0], c[:, 2] - c[:, 0]), axis=1)
    pick = rng.choice(len(tri), count, p=area / area.sum())
    a = rng.random((count, 2))
    a = np.where(a.sum(1, keepdims=True) > 1, 1 - a, a)
    k = np.c_[1 - a.sum(1), a][:, :, None]
    root = (co[tri[pick]] * k).sum(1)
    tree = BVHTree.FromPolygons([Vector(v) for v in co], [tuple(p.vertices) for p in skin.polygons])
    part = float(world(*(table_l[0, :2] * 0.5 + table_l[0, 2:] * 0.5))[0])
    n = 20
    pos = np.empty((count, n, 3))
    for i, r in enumerate(root):
        side = 1.0 if r[0] > part + rng.normal(0, 0.0015) else -1.0
        step = rng.uniform(0.09, 0.17) / (n - 1)
        off = 0.002 + rng.random() ** 1.6 * 0.014
        way = np.array([side * rng.uniform(0.7, 1.2), rng.uniform(0.15, 0.7), -0.45])
        q = Vector(r)
        for j in range(n):
            at, normal, _, _ = tree.find_nearest(q)
            grow = off * min(1.0, 0.15 + j / 5)
            q = at + normal * grow
            pos[i, j] = q
            down = smooth(0.2, 0.8, j / (n - 1))
            w = Vector(way * (1 - down) + np.array([side * 0.2, 0.15, -1.0]) * down)
            w -= normal * w.dot(normal) * (1 - down * 0.7)
            q = q + w.normalized() * step
    pos += rng.normal(0, 0.0004, (count, 1, 3))
    x = np.linspace(0, 1, n)
    at = np.linspace(0, n - 1, POINTS)
    pos = np.stack([[np.interp(at, np.arange(n), pos[i, :, a]) for a in range(3)] for i in range(count)]).transpose(0, 2, 1)
    col = np.array(style["root"]) * rng.lognormal(0, 0.3, (count, 1, 1)) * np.ones((1, POINTS, 1))
    return pos, col


def material():
    m = bpy.data.materials.new("capelli")
    m.use_nodes = True
    t = m.node_tree
    t.nodes.clear()
    b = t.nodes.new("ShaderNodeBsdfHairPrincipled")
    b.model, b.parametrization = "CHIANG", "COLOR"
    att = t.nodes.new("ShaderNodeAttribute")
    att.attribute_name = "tinta"
    t.links.new(att.outputs["Color"], b.inputs["Color"])
    b.inputs["Roughness"].default_value = 0.24
    b.inputs["Radial Roughness"].default_value = 0.45
    b.inputs["Random Roughness"].default_value = 0.2
    b.inputs["IOR"].default_value = 1.4
    b.inputs["Coat"].default_value = 0.0
    out = t.nodes.new("ShaderNodeOutputMaterial")
    t.links.new(b.outputs[0], out.inputs[0])
    return m


def scalp(d, table_l, table_r, color):
    """La pelle sotto i capelli prende il loro colore: niente chiazze chiare fra le ciocche."""
    skin = bpy.data.objects["pelle"]
    m = skin.data
    co = np.empty(len(m.vertices) * 3)
    m.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3)
    s, R, t = float(d["s"]), d["R"], d["t"]
    q = (co - t) @ R / s
    px, py = q[:, 0], -q[:, 2]
    face = np.r_[table_l[:len(table_l) // 2 + 1, :2], table_r[:len(table_r) // 2 + 1, :2][::-1]]
    face = face + (face - face.mean(0)) * 0.015
    inside = np.zeros(len(co), bool)
    j = len(face) - 1
    for i in range(len(face)):
        (xi, yi), (xj, yj) = face[i], face[j]
        inside ^= ((yi > py) != (yj > py)) & (px < (xj - xi) * (py - yi) / (yj - yi + 1e-9) + xi)
        j = i
    eye = float(d["eyes"][:, 2].mean())
    ye = float(d["eyes"][:, 1].mean())
    front = ~inside & (co[:, 2] > eye + 0.022)
    behind = (co[:, 1] > ye + 0.115) & (co[:, 2] > eye - 0.07)
    top = co[:, 2] > eye + 0.095
    weight = ((front | behind | (top & ~inside)) & (co[:, 2] > 1.38)).astype(float)
    # sfumato lungo la superficie
    e = np.empty(len(m.edges) * 2, int)
    m.edges.foreach_get("vertices", e)
    e = e.reshape(-1, 2)
    deg = np.bincount(e.ravel(), minlength=len(co))
    for _ in range(5):
        sums = np.bincount(e[:, 0], weight[e[:, 1]], len(co)) + np.bincount(e[:, 1], weight[e[:, 0]], len(co))
        weight = (weight + sums) / (1 + deg)
    att = m.attributes.new("cute", "FLOAT", "POINT")
    att.data.foreach_set("value", weight.astype(np.float32))
    mat = m.materials[0]
    n, l = mat.node_tree.nodes, mat.node_tree.links
    bsdf = n["Principled BSDF"]
    before = bsdf.inputs["Base Color"].links[0].from_socket
    a = n.new("ShaderNodeAttribute")
    a.attribute_name = "cute"
    mix = n.new("ShaderNodeMix")
    mix.data_type = "RGBA"
    l.new(a.outputs["Fac"], mix.inputs["Factor"])
    l.new(before, mix.inputs["A"])
    mix.inputs["B"].default_value = (*(np.array(color) * 1.6), 1)
    l.new(mix.outputs["Result"], bsdf.inputs["Base Color"])


def make(name, d, world, count=72000, seed=5):
    style = STYLE[name]
    rng = np.random.default_rng(seed)
    y0 = -0.012
    front, rear = Depth(d, world, y0 - 0.004, False), Depth(d, world, y0 + 0.012, True)
    left, right = style["left"], style["right"]
    pos, col = [], []
    for side, table in ((-1, left), (1, right)):
        p, c = sheet(table, side, int(count * 0.30), front, world, d, style, rng, False, 11)
        pos.append(p)
        col.append(c)
        # dietro: dalla mezzeria al bordo di fuori
        mid = (left[:, :2] + right[:, :2]) / 2
        back = np.c_[mid[:, 0], table[:, 3], table[:, 2], table[:, 3]]
        back[:, 2] += -side * 6
        back[0] = [*table[0, 2:], table[0, 2] + side * 8, table[0, 3]]
        p, c = sheet(back, side, int(count * 0.20), rear, world, d, style, rng, True, 8)
        pos.append(p)
        col.append(c * 0.8)
        for p, c in (wisps(table, side, front, world, d, style, rng),):
            pos.append(p)
            col.append(c)
    scalp(d, left, right, style["root"])
    p, c = cap(d, left, world, style, rng)
    pos.append(p)
    col.append(c)
    pos, col = np.concatenate(pos), np.concatenate(col)
    # sulla faccia nessun filo: quelli che entrano nell'ovale fra sopracciglia e mento si tolgono
    s_, R, t = float(d["s"]), d["R"], d["t"]
    q = (pos - t) @ R / s_
    px, py = q[..., 0], -q[..., 2]
    ref = d["ref"]
    mid = ref[[33, 263, 61, 291], :2].mean(0)
    half = np.linalg.norm(ref[454, :2] - ref[234, :2]) / 2
    brow, chin = ref[[105, 334], 1].mean(), ref[152, 1]
    on = (((px - mid[0]) / (half * 0.62)) ** 2 < 1) & (py > brow) & (py < chin - half * 0.15) & (pos[..., 1] < float(d["eyes"][:, 1].mean()) + 0.04)
    keep = ~on.any(axis=1)
    pos, col = pos[keep], col[keep]
    n = len(pos)
    data = bpy.data.hair_curves.new("capelli")
    data.add_curves([POINTS] * n)
    data.attributes["position"].data.foreach_set("vector", pos.astype(np.float32).ravel())
    r = data.attributes.get("radius") or data.attributes.new("radius", "FLOAT", "POINT")
    u = np.linspace(0, 1, POINTS)
    thick = 0.00010 * (1 - 0.7 * u ** 3) * np.clip(0.15 + u / 0.1, 0, 1)  # anche l'inizio è sottile
    r.data.foreach_set("value", np.tile(thick, n).astype(np.float32))
    att = data.attributes.new("tinta", "FLOAT_COLOR", "POINT")
    att.data.foreach_set("color", np.concatenate([col, np.ones((n, POINTS, 1))], -1).astype(np.float32).ravel())
    data.materials.append(material())
    o = bpy.data.objects.new("capelli", data)
    bpy.context.scene.collection.objects.link(o)


def pearls(d, name=None):
    """Le perle ai lobi, dove si vedono nel riferimento."""
    s, R, t = float(d["s"]), d["R"], d["t"]
    who = "B1" if d["size"][0] > 0 and float(d["ref"][1, 0]) < 450 else "B2"
    ye = float(d["eyes"][:, 1].mean())

    def mat(nome, color, metal, rough):
        m = bpy.data.materials.new(nome)
        m.use_nodes = True
        b = m.node_tree.nodes["Principled BSDF"]
        b.inputs["Base Color"].default_value = (*color, 1)
        b.inputs["Metallic"].default_value, b.inputs["Roughness"].default_value = metal, rough
        return m

    pearl, gold = mat("perla", (.80, .74, .66), 0.25, 0.22), mat("oro", (.75, .52, .22), 1.0, 0.3)
    ray = R @ np.array([0.0, 1.0, 0.0])
    for px, py in PEARLS[who]:
        hair = bpy.data.objects["capelli"].data
        a = np.empty(len(hair.points) * 3, np.float32)
        hair.attributes["position"].data.foreach_get("vector", a)
        a = a.reshape(-1, 3)
        h = (a - t) @ R / s
        close = a[np.hypot(h[:, 0] - px, -h[:, 2] - py) < 6, 1]
        front = min(ye + 0.06, np.percentile(close, 3) - 0.004 if len(close) else 9)
        for dy, radius, m in ((0, 0.0052, pearl), (-12, 0.0022, gold), (-7, 0.0014, gold)):
            q = s * R @ np.array([px, 0.0, -(py + dy)]) + t
            p = q + ray * ((front - q[1]) / ray[1])
            bpy.ops.mesh.primitive_uv_sphere_add(radius=radius, location=tuple(p))
            o = bpy.context.object
            o.data.materials.append(m)
            for f in o.data.polygons:
                f.use_smooth = True
