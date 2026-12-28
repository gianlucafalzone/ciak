# Crea la persona con MPFB (MakeHuman) e la salva in un .blend: blender -b -P build.py -- <out.blend> <suit> <shoes> <hair> <skin> [woman] [subject]
# «subject»: è un soggetto che prende il posto dell'uomo nei disegni (la donna, coi capelli corti; FACE e HAIR nell'ambiente: viso e taglio, per gli esempi): occhi alla stessa altezza,
# passo lungo uguale e niente pelle che buca i jeans alle caviglie.
import bpy, sys, os
from bl_ext.user_default.mpfb.services.humanservice import HumanService
from bl_ext.user_default.mpfb.services.locationservice import LocationService

args = sys.argv[sys.argv.index("--") + 1:]
out, suit, shoes, hair, skin = args[:5]
data = LocationService.get_user_data()

for o in list(bpy.data.objects):
    bpy.data.objects.remove(o, do_unlink=True)

woman = len(args) > 5 and args[5] == "woman"
macro = {"gender": 0.0 if woman else 1.0, "age": 0.5, "muscle": 0.55, "weight": 0.5, "proportions": 0.6, "height": 0.55,
         "cupsize": 0.5, "firmness": 0.5, "race": {"asian": 0.0, "caucasian": 1.0, "african": 0.0}}
base = HumanService.create_human(macro_detail_dict=macro)
if "subject" in args[5:]:
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import face
    face.feminine(base, os.environ.get("FACE", "a"))
HumanService.add_builtin_rig(base, "game_engine")
HumanService.set_character_skin(os.path.join(data, "skins", skin, skin + ".mhmat"), base, skin_type="ENHANCED_SSS")


def mhclo(kind, folder, name=None):
    d = os.path.join(data, kind, folder)
    f = [x for x in os.listdir(d) if x.endswith(".mhclo")][0] if name is None else name
    return os.path.join(d, f)


for kind, folder, asset in [("eyes", "high-poly", "Eyes"), ("eyebrows", "eyebrow001", "Eyebrows"),
                            ("eyelashes", "eyelashes01", "Eyelashes"), ("teeth", "teeth_base", "Teeth")]:
    try:
        HumanService.add_mhclo_asset(mhclo(kind, folder), base, asset_type=asset, subdiv_levels=0)
    except Exception as e:
        print("SKIP", kind, e)
HumanService.add_mhclo_asset(mhclo("hair", hair), base, asset_type="Hair", subdiv_levels=0)
HumanService.add_mhclo_asset(mhclo("clothes", suit), base, asset_type="Clothes", subdiv_levels=1)
HumanService.add_mhclo_asset(mhclo("clothes", shoes), base, asset_type="Clothes", subdiv_levels=1)

if "subject" in args[5:]:
    from mathutils import Matrix, Vector
    rig = next(o for o in bpy.data.objects if o.type == "ARMATURE")
    bpy.context.view_layer.update()
    # sotto il ginocchio i jeans coprono tutto: la pelle lì non serve
    group = base.vertex_groups.new(name="Delete.caviglie")
    calves = {base.vertex_groups[n].index for n in ("calf_l", "calf_r")}
    group.add([v.index for v in base.data.vertices if sum(g.weight for g in v.groups if g.group in calves) > 0.5], 1.0, "ADD")
    mask = base.modifiers.new("Delete.caviglie", "MASK")
    mask.vertex_group, mask.invert_vertex_group = group.name, True
    # la calza che sta nel modello della scarpa esce dai jeans: si toglie sopra il collo della scarpa
    for o in [o for o in bpy.data.objects if "shoes" in o.name]:
        sock = o.vertex_groups.new(name="Delete.calza")
        sock.add([v.index for v in o.data.vertices if (o.matrix_world @ v.co).z > 0.11], 1.0, "ADD")
        cut = o.modifiers.new("Delete.calza", "MASK")
        cut.vertex_group, cut.invert_vertex_group = sock.name, True
    # gli occhi all'altezza di quelli dell'uomo (People.MODEL_EYE), così le inquadrature dei movimenti restano giuste
    eyes = next(o for o in bpy.data.objects if o.name.endswith("high-poly"))
    seen = [eyes.matrix_world @ v.co for v in eyes.data.vertices]
    k = 1.7107 / ((max(p.z for p in seen) + min(p.z for p in seen)) / 2)
    scale = Matrix.Scale(k, 4)
    for o in bpy.data.objects:
        world = o.matrix_world.copy()
        if o.type == "MESH":
            o.data.transform(scale @ world, shape_keys=True)
        elif o.type == "ARMATURE":
            o.data.transform(scale @ world)
    for o in bpy.data.objects:
        o.matrix_basis = Matrix.Identity(4)
        o.matrix_parent_inverse = Matrix.Identity(4)
    rig["stride"] = 1.501  # quanto fa in due passi (People.STRIDE): il piede a terra non scivola
    bpy.context.view_layer.update()
    left = [eyes.matrix_world @ v.co for v in eyes.data.vertices if v.co.x > 0]
    c = [(max(p[i] for p in left) + min(p[i] for p in left)) / 2 for i in range(3)]
    print("EYE", round(k, 4), [round(v, 4) for v in c])

if "subject" in args[5:]:
    # al posto delle lamine di long01, i capelli veri, filo per filo
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import hair as strands
    bpy.data.objects.remove(next(o for o in bpy.data.objects if o.name.endswith(hair)), do_unlink=True)
    strands.grow(rig, base, os.environ.get("HAIR", "corto"))

for o in bpy.data.objects:
    print("OBJ", o.name, o.type, [m.type for m in o.modifiers] if hasattr(o, "modifiers") else "")
bpy.ops.wm.save_as_mainfile(filepath=out)
