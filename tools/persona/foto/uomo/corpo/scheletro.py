# Da Blender: il corpo di MakeHuman a riposo, i pesi e lo scheletro in ogni posa di gait.py -> corpo.npz
import bpy, os, sys, json, numpy as np
from mathutils import Matrix
from bl_ext.user_default.mpfb.services.humanservice import HumanService
from bl_ext.user_default.mpfb.services.locationservice import LocationService
from bl_ext.user_default.mpfb.services.targetservice import TargetService
poses, out = sys.argv[sys.argv.index("--")+1:][:2]
sys.path.insert(0, os.getcwd()); import gait
data=LocationService.get_user_data()
for o in list(bpy.data.objects): bpy.data.objects.remove(o, do_unlink=True)
base=HumanService.create_human(macro_detail_dict={"gender":1.0,"age":0.5,"muscle":0.6,"weight":0.45,"proportions":0.75,"height":0.6,"cupsize":0.5,"firmness":0.5,"race":{"asian":0.0,"caucasian":1.0,"african":0.0}}); HumanService.add_builtin_rig(base,"game_engine")
rig=next(o for o in bpy.data.objects if o.type=="ARMATURE")
def asset(kind,folder,what):
    f=os.path.join(data,kind,folder); HumanService.add_mhclo_asset(os.path.join(f,next(x for x in os.listdir(f) if x.endswith(".mhclo"))),base,asset_type=what,subdiv_levels=0)
print("SCARPE",os.listdir(os.path.join(data,"clothes"))); asset("clothes","shoes03","Clothes"); asset("clothes","male_elegantsuit01","Clothes"); asset("clothes","male_casualsuit06","Clothes"); asset("eyes","low-poly" if os.path.isdir(os.path.join(data,"eyes","low-poly")) else os.listdir(os.path.join(data,"eyes"))[0],"Eyes")
print("OGGETTI",[(o.name,o.type,[(m.name,m.type) for m in o.modifiers]) for o in bpy.data.objects])
shoes=next(o for o in bpy.data.objects if "shoes" in o.name); suit=next(o for o in bpy.data.objects if "elegant" in o.name); jeans=next(o for o in bpy.data.objects if "casual" in o.name); eyes=next(o for o in bpy.data.objects if o.type=="MESH" and o not in(base,shoes,suit,jeans))
for o in(base,shoes,eyes,suit,jeans):
    for m in o.modifiers:
        if m.type=="SUBSURF" or (m.type=="MASK" and m.name.startswith("Delete.")): m.show_viewport=False
bones=[b.name for b in rig.data.bones]; at={n:i for i,n in enumerate(bones)}
rig.data.pose_position="REST"; bpy.context.view_layer.update(); dg=bpy.context.evaluated_depsgraph_get(); R={}
def grab(o,key,sub):
    m=bpy.data.meshes.new_from_object(o.evaluated_get(dg),preserve_all_data_layers=True,depsgraph=dg); t=bpy.data.objects.new(key,m); bpy.context.scene.collection.objects.link(t); names=[g.name for g in o.vertex_groups]
    for n in names: t.vertex_groups.new(name=n)
    if sub:
        t.modifiers.new("s","SUBSURF").levels=1; bpy.context.view_layer.update(); g2=bpy.context.evaluated_depsgraph_get(); m=bpy.data.meshes.new_from_object(t.evaluated_get(g2),preserve_all_data_layers=True,depsgraph=g2)
    mw=np.array(o.matrix_world); co=np.array([v.co for v in m.vertices]); co=co@mw[:3,:3].T+mw[:3,3]; W=np.zeros((len(co),len(bones)),np.float32)
    for i,v in enumerate(m.vertices):
        for g in v.groups:
            if g.group<len(names) and names[g.group] in at: W[i,at[names[g.group]]]=g.weight
    m.calc_loop_triangles(); T=np.array([t.vertices for t in m.loop_triangles]); bpy.data.objects.remove(t); W/=np.maximum(W.sum(1,keepdims=True),1e-6); R[key+"_v"],R[key+"_w"],R[key+"_t"]=co.astype(np.float32),W,T.astype(np.int32); print(key,len(co),len(T),flush=True)
grab(base,"pelle",True); grab(shoes,"scarpe",True); grab(eyes,"occhi",False); grab(suit,"abito",True); grab(jeans,"jeans",True)
rest=rig.matrix_world.copy(); R["bones"]=np.array(bones); R["head0"]=np.array([rest@b.head_local for b in rig.data.bones]); R["tail0"]=np.array([rest@b.tail_local for b in rig.data.bones]); R["parent"]=np.array([at[b.parent.name] if b.parent else -1 for b in rig.data.bones])
rig.data.pose_position="POSE"; gait.apply(rig,"stand"); bpy.context.view_layer.update(); e=eyes.evaluated_get(bpy.context.evaluated_depsgraph_get()); z=[(e.matrix_world@v.co).z for v in e.to_mesh().vertices]; k=1.7107/((max(z)+min(z))/2); print("SCALA",k); R["k"]=k
rig["stride"]=1.501/k
P=[l.strip() for l in open(poses) if l.strip()]; M=[]
for p in P:
    gait.apply(rig,p); bpy.context.view_layer.update(); w=rig.matrix_world; M.append([np.array(w@b.matrix@b.bone.matrix_local.inverted()@rest.inverted()) for b in rig.pose.bones])
R["pose"]=np.array(P); R["M"]=np.array(M,np.float32); np.savez(out,**R); print("FATTO",len(P))
