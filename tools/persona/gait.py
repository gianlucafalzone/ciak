# Le pose della persona: ferma ("stand"), camminata ("walkNN", NN la fase) e corsa ("runNN");
# "walk07x3": il passo al 30%, quando parte e quando arriva.
# Gli angoli sono quelli di MovesActivity.person: le stesse curve della camminata misurate negli studi.
import bpy, math
from mathutils import Vector, Matrix, Quaternion

TWIST = {}  # quanto girare ogni osso attorno a se stesso, in gradi (per il palmo verso la coscia)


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
    return int(level) / 10 if level else 1.0, run, int(n) / (RUN_FRAMES if run else WALK_FRAMES)


WALK_FRAMES = 36  # People.WALK
RUN_FRAMES = 24  # People.RUN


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
                    _rotate(pb[name], Quaternion(axis, math.radians(bend * CURL)))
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
