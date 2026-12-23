# Crea la persona con MPFB (MakeHuman) e la salva in un .blend: blender -b -P build.py -- <out.blend> <suit> <shoes> <hair> <skin> [woman]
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

for o in bpy.data.objects:
    print("OBJ", o.name, o.type, [m.type for m in o.modifiers] if hasattr(o, "modifiers") else "")
bpy.ops.wm.save_as_mainfile(filepath=out)
