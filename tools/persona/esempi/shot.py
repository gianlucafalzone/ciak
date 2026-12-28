import bpy,sys,os,math
sys.path.insert(0,os.getcwd())
from mathutils import Vector
import gait
a=sys.argv[sys.argv.index('--')+1:]
out=a[0]; az=float(a[1]) if len(a)>1 else 0; wide=float(a[2]) if len(a)>2 else .5; pose=a[3] if len(a)>3 else 'stand'; sm=int(a[4]) if len(a)>4 else 24
s=bpy.context.scene
rig=next(o for o in s.objects if o.type=='ARMATURE'); gait.apply(rig,pose)
for o in list(s.objects):
    if o.type=='LIGHT': bpy.data.objects.remove(o)
s.world=bpy.data.worlds.new('w'); s.world.use_nodes=True; s.world.node_tree.nodes['Background'].inputs[0].default_value=((.42,.40,.37,1) if os.environ.get('CHIARO') else (.05,.06,.075,1)); s.world.node_tree.nodes['Background'].inputs[1].default_value=1
c=Vector((0,-.05,1.685 if wide<1 else 1.0))
def area(p,size,e,col=(1,1,1)):
    d=bpy.data.lights.new('a','AREA'); d.size=size; d.energy=e; d.color=col; o=bpy.data.objects.new('a',d); s.collection.objects.link(o); o.location=p; o.rotation_euler=(c-Vector(p)).to_track_quat('-Z','Y').to_euler()
area((-1.3,-1.3,2.3),1.0,(45 if not os.environ.get('CHIARO') else 30),(1,.93,.85)); area((1.4,-1.0,1.7),1.2,22,(1,.95,.9)); area((.8,1.2,2.4),.5,25)
cd=bpy.data.cameras.new('c'); cd.sensor_width=36; cd.lens=36*2.4/wide; cam=bpy.data.objects.new('c',cd); s.collection.objects.link(cam); t=math.radians(az)
cam.location=c+Vector((math.sin(t)*2.4,-math.cos(t)*2.4,0)); cam.rotation_euler=(c-cam.location).to_track_quat('-Z','Y').to_euler(); s.camera=cam
r=s.render; r.engine='CYCLES'; s.cycles.device='CPU'; gait.device(s); s.cycles.samples=sm; s.cycles.use_denoising=True; s.cycles.transparent_max_bounces=32
r.resolution_x,r.resolution_y,r.resolution_percentage=int(os.environ.get('RES','560')),int(os.environ.get('RES','560')),100; r.use_border=False; r.film_transparent=False; r.threads_mode='FIXED'; r.threads=int(os.environ.get('THREADS','7'))
s.view_settings.view_transform='AgX'; s.view_settings.look='AgX - Medium High Contrast'
r.image_settings.file_format='PNG'; r.image_settings.color_mode='RGB'; r.filepath=os.path.abspath(out); bpy.ops.render.render(write_still=True)
