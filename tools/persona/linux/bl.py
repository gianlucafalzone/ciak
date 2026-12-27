# esegue uno script come «blender -b file -P script -- argomenti», col modulo bpy
import sys, runpy, bpy, addon_utils
blend, script = sys.argv[1], sys.argv[2]
if blend != "-":
    bpy.ops.wm.open_mainfile(filepath=blend)
else:
    bpy.ops.wm.read_factory_settings()
addon_utils.enable("bl_ext.user_default.mpfb", default_set=True, handle_error=None)
sys.argv = ["blender", "--"] + sys.argv[3:]
runpy.run_path(script, run_name="__main__")
sys.stdout.flush()
import os
os._exit(0)
