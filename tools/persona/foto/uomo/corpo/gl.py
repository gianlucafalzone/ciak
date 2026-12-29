from comune import *
import moderngl
ctx=moderngl.create_standalone_context()
class Tela:
    def __init__(s,w,h,ms=4):
        s.w,s.h=w,h; s.ms=ctx.framebuffer([ctx.renderbuffer((w,h),4,samples=ms,dtype='f2')],ctx.depth_renderbuffer((w,h),samples=ms)) if ms else None; s.t=ctx.texture((w,h),4,dtype='f4'); s.fb=ctx.framebuffer([s.t],ctx.depth_renderbuffer((w,h)))
    def start(s,bg=(0,0,0,0)): (s.ms or s.fb).use(); ctx.enable(moderngl.DEPTH_TEST); ctx.clear(*bg)
    def read(s):
        if s.ms: ctx.copy_framebuffer(s.fb,s.ms)
        return np.frombuffer(s.t.read(),np.float32).reshape(s.h,s.w,4)[::-1].copy()
def clip(uvd,w,h,near=.5,far=8.):           # pixel (x,y) e distanza -> clip (senza prospettiva sulle varianti: gia' in pixel)
    d=uvd[:,2]; return np.c_[uvd[:,0]/w*2-1,1-uvd[:,1]/h*2,(d-near)/(far-near)*2-1,np.ones(len(d))].astype('f4')
FL=ctx.program(vertex_shader='#version 330\nin vec4 p;in vec4 c;out vec4 v;void main(){gl_Position=p;v=c;}',fragment_shader='#version 330\nin vec4 v;out vec4 o;void main(){o=v;}')
def flat(t,P,C,T): b=[ctx.buffer(np.ascontiguousarray(a,'f4').tobytes()) for a in(P,C)]; i=ctx.buffer(np.ascontiguousarray(T,'i4').tobytes()); va=ctx.vertex_array(FL,[(b[0],'4f','p'),(b[1],'4f','c')],i); va.render(); [x.release() for x in(va,*b,i)]
def normals(v,T):
    n=np.cross(v[T[:,1]]-v[T[:,0]],v[T[:,2]]-v[T[:,0]]); o=np.zeros_like(v)
    for k in range(3):
        for a in range(3): o[:,a]+=np.bincount(T[:,k],n[:,a],len(v))
    return o/np.maximum(np.linalg.norm(o,axis=1,keepdims=True),1e-12)
