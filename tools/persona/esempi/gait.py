# Le pose della persona: ferma ("stand"), camminata ("walkNN", NN la fase) e corsa ("runNN");
# "walk07x3": il passo a 3 ventesimi (la corsa a 3 decimi), quando parte e quando arriva.
# La camminata parte dai piedi: quello a terra resta piantato (tacco, pianta, punta) mentre il corpo gli passa sopra, e
# ginocchia e anche seguono. La corsa va per angoli.
import bpy, math
from mathutils import Vector, Matrix, Quaternion

TWIST = {}  # quanto girare ogni osso attorno a se stesso, in gradi (per il palmo verso la coscia)


def device(scene):
    """Su cosa calcola Cycles: il processore, o la scheda grafica con DEVICE=ONEAPI (Intel), OPTIX, CUDA, HIP, METAL."""
    import os
    kind = os.environ.get("DEVICE", "CPU")
    scene.cycles.device = "CPU" if kind == "CPU" else "GPU"
    if kind != "CPU":
        prefs = bpy.context.preferences.addons["cycles"].preferences
        prefs.compute_device_type = kind
        prefs.get_devices()
        for d in prefs.devices:
            d.use = d.type == kind


def bump(p, mu, s):
    d = p - mu
    d -= round(d)
    return math.exp(-d * d / (2 * s * s))


def model(amount, run, left):
    """Le direzioni degli ossi nelle coordinate della persona (x alla sua destra, y davanti, z in su)."""
    deg = math.radians

    def hip_at(p):
        return amount * (12 + 30 * math.cos(2 * math.pi * (p - 0.9)) if run else 6.5 + 18.5 * math.cos(2 * math.pi * (p - 0.96)))

    def knee_at(p):
        k = (22 + 18 * bump(p, 0.15, 0.07) + 85 * bump(p, 0.68, 0.12)) if run else (5 + 13 * bump(p, 0.15, 0.06) + 57 * bump(p, 0.72, 0.085))
        return 4 + amount * (k - 4)

    def ankle_at(p):
        a = (8 * bump(p, 0.12, 0.06) - 25 * bump(p, 0.38, 0.06)) if run else \
            (-7 * bump(p, 0.07, 0.035) + 9 * bump(p, 0.42, 0.09) - 20 * bump(p, 0.62, 0.045) + 3 * bump(p, 0.85, 0.07))
        return 4 + amount * (a - 4)

    def d(angle):
        return Vector((0.0, math.sin(angle), -math.cos(angle)))

    pelvis_turn = -amount * (0.1 if run else 0.07) * math.cos(2 * math.pi * (left - 0.96))
    shoulders_turn = -0.8 * pelvis_turn
    lean = amount * (0.14 if run else 0.04)
    sway = -amount * (0.01 if run else 0.022) * math.cos(2 * math.pi * (left - 0.3))
    phases = [left, (left + 0.5) % 1.0]

    def turn(v, a):
        return Vector((v.x * math.cos(a) + v.y * math.sin(a), -v.x * math.sin(a) + v.y * math.cos(a), v.z))

    legs = {}
    for i, side in enumerate(["l", "r"]):
        p = phases[i]
        hip = deg(hip_at(p))
        shin = hip - deg(knee_at(p))
        foot = shin + deg(ankle_at(p))
        legs[side] = (d(hip), d(shin), Vector((0.0, math.cos(foot), math.sin(foot))))
    arms = {}
    for i, side in enumerate(["l", "r"]):
        s = -1.0 if side == "l" else 1.0
        other = hip_at(phases[1 - i])
        swing = deg(3 + amount * 0.9 * (other - 12) if run else 2 + amount * 0.75 * (other - 6.5))
        bend = deg(16 + amount * ((70 + 0.3 * math.degrees(swing)) if run else (8 + 0.8 * max(0.0, math.degrees(swing)))))
        upper = turn(d(swing + lean) * 0.3 + Vector((s * 0.022, 0, 0)), shoulders_turn)
        lower = turn(d(swing + bend + lean) * 0.255 + Vector((s * -0.004, 0, 0)), shoulders_turn)
        hand = turn(d(swing + bend * 0.85 + lean) * 0.17 + Vector((s * -0.008, 0, 0)), shoulders_turn)
        arms[side] = (upper.normalized(), lower.normalized(), hand.normalized())
    return pelvis_turn, shoulders_turn, lean, sway, legs, arms


def person_to_blender(v):
    """La persona guarda -Y in Blender: la sua destra è -X."""
    return Vector((-v.x, -v.y, v.z))


_rest = {}


def _update():
    bpy.context.view_layer.update()


def _rotate(pb, q):
    """Gira l'osso [pb] di [q] (nello spazio dell'armatura) attorno alla sua testa."""
    m = pb.matrix.copy()
    head = m.to_translation()
    pb.matrix = Matrix.Translation(head) @ q.to_matrix().to_4x4() @ Matrix.Translation(-head) @ m
    _update()


def _aim(pb, direction, twist=0.0):
    m = pb.matrix
    current = (m.to_3x3() @ Vector((0, 1, 0))).normalized()
    _rotate(pb, current.rotation_difference(direction.normalized()))
    if twist:
        axis = (pb.matrix.to_3x3() @ Vector((0, 1, 0))).normalized()
        _rotate(pb, Quaternion(axis, math.radians(twist)))


def parse(pose):
    if pose == "stand":
        return 0.0, False, 0.0
    run = pose.startswith("run")
    n, _, level = pose[3 if run else 4:].partition("x")
    return int(level) / (10 if run else WALK_LEVELS) if level else 1.0, run, int(n) / (RUN_FRAMES if run else WALK_FRAMES)


WALK_FRAMES = 72  # People.WALK
RUN_FRAMES = 24  # People.RUN
WALK_LEVELS = 20  # People.WALK_LEVELS
STRIDE = 1.67  # quanto è lungo un ciclo di due passi pieni, in lunghezze della gamba (People.STRIDES)
STANCE = 0.61  # per quanta parte del ciclo un piede sta a terra


def curve(points, p):
    """Una curva morbida che si ripete ogni ciclo e passa per i [points] (fase, valore), senza superarli."""
    n = len(points)
    p %= 1.0
    k = next((i for i in range(n) if points[i][0] > p), n) - 1  # -1: prima del primo punto

    def at(i):
        turns, j = divmod(i, n)
        return points[j][0] + turns, points[j][1]

    def slope(i):
        (xa, ya), (xb, yb), (xc, yc) = at(i - 1), at(i), at(i + 1)
        a, b = (yb - ya) / (xb - xa), (yc - yb) / (xc - xb)
        return 0.0 if a * b <= 0 else 2 * a * b / (a + b)

    (x0, y0), (x1, y1) = at(k), at(k + 1)
    return hermite(y0, slope(k), y1, slope(k + 1), (p - x0) / (x1 - x0), x1 - x0)


def hermite(y0, v0, y1, v1, u, length):
    return (2 * u**3 - 3 * u**2 + 1) * y0 + (u**3 - 2 * u**2 + u) * length * v0 + \
        (3 * u**2 - 2 * u**3) * y1 + (u**3 - u**2) * length * v1


# quanto è inclinato il piede (gradi, + la punta in su): giù il tacco, la pianta in piano, su il tallone, avanti
PITCH = [(0.0, 17), (0.09, 0), (0.28, 0), (0.42, -9), (0.52, -30), (0.61, -56), (0.66, -61), (0.76, -28), (0.86, 4), (0.95, 18)]


def ankle(p, amount, leg, stride):
    """La caviglia rispetto all'anca nel punto [p] del ciclo di quel piede: davanti, altezza da terra, inclinazione."""
    k = leg / 0.897  # le misure della scarpa sono quelle del soggetto
    pitch = math.radians(curve(PITCH, p)) * amount

    def turned(y, z, a):
        return y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)

    def grounded(p):
        a = math.radians(curve(PITCH, p)) * amount
        flat = -0.031 * k * (1 - amount) + stride * amount * (0.24 - p)
        if a >= 0:  # sul tacco
            y, z = turned(0.075 * k, 0.081 * k, a)
            return flat - 0.075 * k + y, 0.012 * k + z
        toes = min(0.0, a + BEND)  # sulla punta: prima si piega la scarpa, poi si alza anche lei
        ty, tz = turned(-0.06 * k, 0.0, toes)
        y, z = turned(-0.145 * k, 0.093 * k, a)
        return flat + 0.205 * k + ty + y, tz + z

    if p < STANCE:
        y, z = grounded(p)
        return y, z, pitch
    e = 1e-3
    a, b = grounded(STANCE), grounded(0.0)
    va, vb = [(m - n) / e for m, n in zip(a, grounded(STANCE - e))], [(m - n) / e for m, n in zip(grounded(e), b)]
    u = (p - STANCE) / (1 - STANCE)
    y = hermite(a[0], va[0], b[0], vb[0], u, 1 - STANCE)
    z = hermite(a[1], va[1] * 0.7, b[1], 0.0, u, 1 - STANCE) + 1.0 * k * amount * u**2 * (1 - u)**3  # la punta non striscia
    return y, z, pitch


BEND = math.radians(32)  # quanto si piega la scarpa sulla punta


def walk(rig, amount, left):
    """Il passo della camminata, da [apply]: [amount] 0 in piedi, 1 il passo pieno; [left] la fase del piede sinistro."""
    pb = rig.pose.bones
    up, side_axis, ahead = Vector((0, 0, 1)), Vector((1, 0, 0)), Vector((0, -1, 0))
    tau = 2 * math.pi
    thigh, calf = [(pb[n + "_l"].bone.tail_local - pb[n + "_l"].bone.head_local).length for n in ("thigh", "calf")]
    leg = thigh + calf
    k = leg / 0.897
    right = (left + 0.5) % 1.0
    # il bacino: gira con la gamba che va avanti, si abbassa dal lato del piede in aria, sale e scende due volte per ciclo
    yaw = 0.09 * amount * math.cos(tau * (left - 0.98))
    drop = 0.065 * amount * math.sin(tau * (left + 0.03))
    _rotate(pb["pelvis"], Quaternion(side_axis, 0.03 * amount))
    _rotate(pb["pelvis"], Quaternion(ahead, drop))
    _rotate(pb["pelvis"], Quaternion(up, -yaw))
    # la schiena scioglie il giro e l'inclinazione del bacino; le spalle girano al contrario, un attimo dopo
    twist = -0.085 * amount * math.cos(tau * (left - 0.98 - 0.03))
    for i, name in enumerate(["spine_01", "spine_02", "spine_03"]):
        _rotate(pb[name], Quaternion(up, (yaw - twist) / 3))
        _rotate(pb[name], Quaternion(ahead, -drop * 1.25 / 3))
        _rotate(pb[name], Quaternion(side_axis, (0.012 + 0.012 * math.cos(2 * tau * (left - 0.08))) * amount / 3))
    _rotate(pb["neck_01"], Quaternion(up, twist * 0.75))
    _rotate(pb["neck_01"], Quaternion(ahead, drop * 0.2))
    _rotate(pb["neck_01"], Quaternion(side_axis, -0.035 * amount))
    # il corpo sul piede d'appoggio
    height = (0.991 - 0.028 * amount + 0.021 * amount * math.cos(2 * tau * (left - 0.31))) * k
    sway = 0.024 * amount * math.sin(tau * (left + 0.03)) * k
    _update()
    middle = (pb["thigh_l"].head + pb["thigh_r"].head) / 2
    rig.location = Vector((sway - middle.x, -middle.y, height - middle.z))
    _update()
    width = abs(pb["thigh_l"].bone.head_local.x)
    track = width + (0.076 * k - width) * min(1.0, amount * 1.6)
    for s, p, sign in (("l", left, 1.0), ("r", right, -1.0)):
        y, z, pitch = ankle(p, amount, leg, rig.get("stride", STRIDE * leg))
        hip = rig.matrix_world @ pb["thigh_" + s].head
        target = Vector((sign * track, -y, z))
        d = target - hip
        reach = min(d.length, leg * 0.9985)
        d.normalize()
        # il ginocchio davanti alla linea fra anca e caviglia, appena in fuori come il piede
        front = Vector((sign * 0.10, -1, 0))
        front = (front - d * front.dot(d)).normalized()
        c = (thigh**2 + reach**2 - calf**2) / (2 * thigh * reach)
        knee = hip + d * (thigh * c) + front * (thigh * math.sqrt(max(0.0, 1 - c * c)))
        _aim(pb["thigh_" + s], knee - hip)
        _aim(pb["calf_" + s], hip + d * reach - knee)
        a = pitch - _rest["foot"]
        _aim(pb["foot_" + s], Vector((sign * 0.07 * amount * math.cos(a), -math.cos(a), math.sin(a))))
        if p < 0.75:
            _rotate(pb["ball_" + s], Quaternion(side_axis, -min(BEND, max(0.0, -pitch)) * (1.0 if p < STANCE else max(0.0, 1 - (p - STANCE) / 0.14))))
    # le braccia: pendono dalle spalle e seguono la gamba opposta, l'avambraccio un attimo dopo e un po' verso l'interno
    arms = {}
    for s, p, sign in (("l", right, -1.0), ("r", left, 1.0)):
        swing = math.radians(2 + amount * (18 * math.cos(tau * (p - 0.02)) - 1.0))
        late = 0.5 + 0.5 * math.cos(tau * (p - 0.09))
        bend = math.radians(16 + amount * (-2 + 14 * late))

        def d(angle, out):
            v = Vector((sign * out, math.sin(angle), -math.cos(angle)))
            t = twist
            return Vector((v.x * math.cos(t) + v.y * math.sin(t), -v.x * math.sin(t) + v.y * math.cos(t), v.z)).normalized()

        arms[s] = (d(swing, 0.073 + 0.02 * amount), d(swing + bend, -0.016 - 0.035 * amount * late),
                   d(swing + bend * 0.85 + math.radians(5 * amount * math.cos(tau * (p - 0.16))), -0.047 - 0.045 * amount * late))
    return arms


def by_angles(rig, amount, run, left):
    """Il corpo e le gambe della corsa, e di chi sta fermo, dagli angoli di [model]."""
    pb = rig.pose.bones
    pelvis_turn, shoulders_turn, lean, sway, legs, arms = model(amount, run, left)
    up = Vector((0, 0, 1))
    _rotate(pb["pelvis"], Quaternion(up, -pelvis_turn))
    pb["pelvis"].location = (0, 0, 0)
    spine = ["spine_01", "spine_02", "spine_03"]
    for name in spine:
        _rotate(pb[name], Quaternion(up, -(shoulders_turn - pelvis_turn) / len(spine)))
        _rotate(pb[name], Quaternion(Vector((1, 0, 0)), lean / len(spine)))
    # la testa resta quasi dritta
    _rotate(pb["neck_01"], Quaternion(up, shoulders_turn * 0.7))
    _rotate(pb["neck_01"], Quaternion(Vector((1, 0, 0)), -lean * 0.8))
    tilt = _rest["foot"]
    for side, (thigh, shin, sole) in legs.items():
        _aim(pb["thigh_" + side], person_to_blender(thigh))
        _aim(pb["calf_" + side], person_to_blender(shin))
        # il piede: la pianta va dove dice il modello, l'osso è inclinato come a riposo rispetto alla pianta
        a = math.atan2(sole.z, sole.y) - tilt
        _aim(pb["foot_" + side], person_to_blender(Vector((0.0, math.cos(a), math.sin(a)))))
    return sway, arms


def apply(rig, pose):
    amount, run, left = parse(pose)
    pb = rig.pose.bones
    for b in pb:
        b.rotation_mode = "QUATERNION"
        b.rotation_quaternion = (1, 0, 0, 0)
        b.location = (0, 0, 0)
        b.scale = (1, 1, 1)  # altrimenti un errore minuscolo si moltiplica a ogni posa, e dopo qualche centinaio la figura si deforma
    rig.location = (0, 0, 0)
    _update()
    # la direzione del piede a riposo rispetto alla pianta (la pianta va davanti, in piano)
    if "foot" not in _rest:
        f = pb["foot_l"].matrix.to_3x3() @ Vector((0, 1, 0))
        _rest["foot"] = math.atan2(-f.z, math.hypot(f.x, f.y))
    if run or amount == 0:
        sway, arms = by_angles(rig, amount, run, left)
    else:
        arms = walk(rig, amount, left)
    # le braccia in due tempi: prima giù lungo il fianco (sempre uguali, il palmo verso la coscia), poi avanti o
    # indietro: così il braccio non si attorciglia mentre oscilla
    still = model(0.0, False, 0.0)[5]
    for side, (upper, lower, hand) in arms.items():
        s = 1.0 if side == "l" else -1.0
        for bone, rest, now, key in [("upperarm_", still[side][0], upper, "upperarm"), ("lowerarm_", still[side][1], lower, "lowerarm"),
                                     ("hand_", still[side][2], hand, "hand")]:
            _aim(pb[bone + side], person_to_blender(rest), TWIST.get(key, 0.0) * s)
            _aim(pb[bone + side], person_to_blender(now))
        # le dita appena chiuse, come una mano rilassata
        for finger in ["index", "middle", "ring", "pinky"]:
            for k, bend in [("01", 12), ("02", 18), ("03", 12)]:
                name = "%s_%s_%s" % (finger, k, side)
                if name in pb:
                    axis = (pb[name].matrix.to_3x3() @ Vector((1, 0, 0))).normalized()
                    _rotate(pb[name], Quaternion(axis, math.radians(bend * CURL * (1 if run else 1 + 0.9 * amount))))
    if amount > 0 and not run:
        return
    # di fianco: il bacino si sposta sul piede a terra
    rig.location = person_to_blender(Vector((sway, 0, 0)))
    _update()
    # i piedi a terra: la scarpa più bassa tocca il suolo
    low = min_z(rig)
    rig.location.z -= low
    _update()


CURL = 0.7


def min_z(rig):
    dg = bpy.context.evaluated_depsgraph_get()
    low = None
    for o in bpy.context.scene.objects:
        if o.type == "MESH" and ("shoes" in o.name or o.name.endswith("Human")) and o.visible_get():
            e = o.evaluated_get(dg)
            mesh = e.to_mesh()
            mw = e.matrix_world
            z = min((mw @ v.co).z for v in mesh.vertices)
            e.to_mesh_clear()
            low = z if low is None else min(low, z)
    return low or 0.0
