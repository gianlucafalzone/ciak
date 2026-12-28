# disegna il modello vestito delle foto: ogni punto prende il colore dalle foto che lo vedono meglio da quel lato
from gl import *
PARTI=['pelle','occhi','scarpe','vestito','capelli']; Q=dict(np.load('modello.npz')); V=dict(np.load('viste.npz'))
KK=['14','16','17s','17d','18s','18d','19s','19d']; N=len(KK); SZ=(1512,2688); V['14_c'][4:]*=2
def foto(k):
    z=np.load('fronte2.npz' if k=='14' else '../foto/v'+k+'.npz'); return z['F'].astype(np.float32),z['a'].astype(np.float32)
def pose_k(k,o): return skin(Q[o+'_v'],Q[o+'_w'],V[k+'_G'])
_a=Q['pelle_w'][:,[j for j,x in enumerate(BN) if 'upperarm' in x]].sum(1); SPALLA=((np.abs(Q['pelle_v'][:,0])>np.interp(Q['pelle_v'][:,2],[1.30,1.34,1.38,1.42],[.155,.132,.126,.134]))&(Q['pelle_v'][:,2]>1.33)&(Q['pelle_v'][:,2]<1.5))|(_a>.75)
def mossa(d):                                # in alto stanno fermi, le punte si muovono; vicino al viso meno
    v=Q['capelli_v']; k=np.clip((1.78-v[:,2])/.20,0,1)**1.5*np.clip((v[:,1]+.13)/.10,0.15,1); return k[:,None]*np.asarray(d)[None]
def soffio(pose):                            # due rimbalzi per ogni ciclo (uno per passo), un ondeggiare a destra e sinistra
    if pose=='stand': return None
    run=pose.startswith('run'); f=(int(pose[-2:]) if 'x' not in pose else int(pose[len('run' if run else 'walk'):].split('x')[0]))/(24. if run else 72.)*2*np.pi; a=.011 if run else .0055; return (a*np.sin(f-.6),a*.8*np.cos(2*f-.8),a*np.sin(2*f-.8))
class Modello:
    def __init__(s,flow=None,gain=None,base=None):
        s.w,s.h=[],[]; T=[];D=[];GG=[]
        s.P={o:[pose_k(k,o) for k in KK] for o in PARTI}
        for i,k in enumerate(KK):
            F,a=foto(k); h,w=a.shape; s.w.append(w); s.h.append(h); gg=np.ones((SZ[1],SZ[0],4),np.float32); gg[...,3]=0
            if gain is not None: gg[:h,:w]=gain[i]
            GG.append(gg)
            ins=np.clip(cv2.distanceTransform((a>.9).astype(np.uint8),cv2.DIST_L2,5)/(w/50.),0,1); X=np.zeros((SZ[1],SZ[0],4),np.float32); X[:h,:w]=np.dstack([F,a]); T.append(X)
            t=Tela(w,h,0); t.start((99,99,99,99))
            for o in PARTI: u=view(V[k+'_c'],s.P[o][i]); flat(t,clip(u,w,h),np.repeat(u[:,2:],4,1),Q[o+'_t'])
            d=t.read()[...,0]; X=np.full((SZ[1],SZ[0],4),99,np.float32); X[:h,:w,0]=d; X[...,3]=0; X[:h,:w,3]=ins; fl=np.zeros((h,w,2),np.float32) if flow is None else flow[i]; X[:h,:w,1:3]=fl; D.append(X)
        s.T=ctx.texture_array((*SZ,N),4,np.stack(T).astype('f2').tobytes(),dtype='f2'); s.T.build_mipmaps(); s.T.filter=(moderngl.LINEAR_MIPMAP_LINEAR,moderngl.LINEAR); s.T.anisotropy=8; s.D=ctx.texture_array((*SZ,N),4,np.stack(D).astype('f4').tobytes(),dtype='f4'); s.D.filter=(moderngl.LINEAR,moderngl.LINEAR)
        s.g=ctx.texture_array((*SZ,N),4,np.stack(GG).astype('f2').tobytes(),dtype='f2'); s.g.repeat_x=s.g.repeat_y=False
        s.T.repeat_x=s.T.repeat_y=s.D.repeat_x=s.D.repeat_y=False
        s.nm={o:[normals(s.P[o][i],Q[o+'_t']) for i in range(N)] for o in PARTI}; s.base={o:np.tile(np.array({'pelle':(.62,.42,.32),'occhi':(.6,.58,.55),'scarpe':(.75,.72,.7),'vestito':(.27,.08,.12),'capelli':(.22,.15,.10)}[o],'f4'),(len(Q[o+'_v']),1)) for o in PARTI}
        if base:
            s.base={o:base[o].copy() for o in PARTI};  zz=Q['pelle_v'][:,2]; H=float(Q['orlo']); sh=np.clip((H+.02-zz)/.07,0,1); lw=(zz<H+.15)&(Q['pelle_w'][:,[j for j,x in enumerate(BN) if any(y in x for y in('hand','arm','index','middle','ring','pinky','thumb'))]].sum(1)<.3); s.base['pelle'][lw]*=(.45+.55*sh[lw])[:,None]
        W=Q['pelle_w']; arm=W[:,[j for j,x in enumerate(BN) if any(y in x for y in('lowerarm','hand_','index','middle','ring','pinky','thumb','calf','foot'))]].sum(1); s.tipo={o:np.full(len(Q[o+'_v']),{'vestito':2.,'scarpe':0.}.get(o,0.)) for o in PARTI}; s.tipo['pelle']=((arm>.5)|(Q['pelle_v'][:,2]<float(Q['orlo'])+.1)|SPALLA).astype(float); bw_=W[:,[j for j,x in enumerate(BN) if 'upperarm' in x or 'lowerarm' in x]].sum(1); s.tipo['pelle']=np.where((bw_>.5)&((s.tipo['pelle']>.5)|(Q['pelle_v'][:,2]<1.3)),1+.3*np.clip((bw_-.5)/.45,0,1),s.tipo['pelle']); DITA=W[:,[j for j,x in enumerate(BN) if any(y in x for y in('index','middle','ring','pinky','thumb'))]].sum(1); s.tipo['pelle'][DITA>.4]=1.3; s.tipo['pelle'][W[:,[j for j,x in enumerate(BN) if 'thigh' in x or 'calf' in x]].sum(1)>.6]=1.3
        s.pr=ctx.program(vertex_shader='''#version 330
        in vec4 p; in vec3 n; in vec3 b; in vec4 q0,q1,q2,q3,q4,q5,q6,q7; in vec4 wa,wb; in vec2 ha; out vec3 N,B; out vec4 q[8]; out float w[8]; out float H,Y; out vec3 L; in vec3 l;
        void main(){gl_Position=p;N=n;B=b;H=ha.x;Y=ha.y;L=l;q[0]=q0;q[1]=q1;q[2]=q2;q[3]=q3;q[4]=q4;q[5]=q5;q[6]=q6;q[7]=q7;for(int i=0;i<4;i++){w[i]=wa[i];w[i+4]=wb[i];}}''',fragment_shader='''#version 330
        in vec3 N,B; in vec4 q[8]; in float w[8]; in float H,Y; in vec3 L; uniform sampler2DArray T,D,U; uniform vec2 S; uniform float hair,only,bias; out vec4 o;
        float hash(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
        void main(){ float ar=Y<1.5?smoothstep(1.,1.3,Y):0.; vec3 c=vec3(0); float s=0,al=0,sa=0; for(int i=0;i<8;i++){ if(w[i]<1e-5) continue; if(only>=0.&&int(only)!=i) continue; vec2 u=q[i].xy/S; vec4 d=texture(D,vec3(u,i)); float vis=1.-smoothstep(bias,bias*2.,q[i].z-d.x); vec2 uf=u+d.yz/S; float ins=texture(D,vec3(uf,i)).w; vec4 t=texture(T,vec3(uf,i)); vec4 gn=texture(U,vec3(u,i)); float g=q[i].w; float ti=t.g/max(t.r,.02); float st=(1.-smoothstep(.49,.55,ti))*(1.-smoothstep(.55,.65,t.r)); float ok=1.; if(Y>.5&&Y<1.5) ok=1.-st; if(Y>1.5) ok=max(st,smoothstep(.84,.9,ti))*(1.-gn.a); if(hair<.5) ok*=smoothstep(.8,.97,t.a); else ok*=1.-smoothstep(.6,.75,dot(t.rgb,vec3(.3,.59,.11)))*step(.9,t.a); float k=w[i]*(vis*mix(mix(smoothstep(.0,.25,ins),smoothstep(.05,1.,ins),ar),1.,hair)+(only>=0.?0.:3e-5))*mix(smoothstep(.02,.45,g),smoothstep(.12,.7,g),ar)*g*ok; al+=t.a*k; sa+=k; k*=hair>.5?smoothstep(.4,.9,t.a):1.; c+=t.rgb*gn.rgb*k; s+=k; }
          float f=hair>.5?2e-3:mix(.02,.14,ar); if(only>=0.) f=1e-9; vec3 col=(c+B*f)/(s+f); if(hair<.5&&only<0.) col=mix(B,col,smoothstep(0.,1.,H)); float A=1.; if(hair>.5){A=smoothstep(.15,.85,al/max(sa,1e-7)); A=mix(A,1.,smoothstep(.25,.55,H)); vec2 sp=vec2(atan(L.y,L.x)*46.+sin(L.z*70.)*1.6,L.z*26.); vec2 i0=floor(sp),f0=fract(sp); f0=f0*f0*(3.-2.*f0); float ns=mix(mix(hash(i0),hash(i0+vec2(1,0)),f0.x),mix(hash(i0+vec2(0,1)),hash(i0+vec2(1,1)),f0.x),f0.y); A*=smoothstep(ns*.22-.08,ns*.22+.10,H);} if(only>=0.&&s<1e-3) discard; if(A<.004) discard; o=vec4(col*A,A); }''')
    def draw(s,t,posa,uv,cam_dir,only=-1,sig=24.,parti=PARTI):
        """posa: osso->4x4 dalla posa ferma; uv(p)->(x,y,dist) nel quadro; cam_dir: dal corpo verso la camera"""
        ctx.enable(moderngl.BLEND); ctx.blend_func=(moderngl.ONE,moderngl.ONE_MINUS_SRC_ALPHA)
        if 'capelli' in parti and only<0:    # sotto, una chioma piu' piccola e scura: fra i fili e dietro le orecchie non si vede attraverso
            v=Q['capelli_v'] if s.soffio is None else Q['capelli_v']+mossa(s.soffio); c0=np.array([0,-.045,1.715]); r_=np.linalg.norm(v-c0,axis=1,keepdims=True); vv=c0+(v-c0)*(1-.007/r_); p=skin(vv,Q['capelli_w'],posa); flat(t,clip(uv(p),t.w,t.h,s.near,s.far),np.c_[s.base['capelli']*.7,np.ones(len(p))],Q['capelli_t'][(Q['capelli_m']>.8)[Q['capelli_t']].all(1)])
        for o in parti:
            vo=Q[o+'_v'] if o!='capelli' or s.soffio is None else Q[o+'_v']+mossa(s.soffio); p=skin(vo,Q[o+'_w'],posa) if not isinstance(posa,dict) else posa[o]; G=s.G; W=Q[o+'_w']; T=Q[o+'_t']; n=normals(p,T)
            A=[]; WW=[]
            R=(W@G.reshape(-1,16)).reshape(-1,4,4)[:,:3,:3]; loc=np.einsum('nji,nj->ni',R,np.broadcast_to(cam_dir,p.shape)); loc/=np.linalg.norm(loc,axis=1,keepdims=True)+1e-9
            for i,k in enumerate(KK):
                c=V[k+'_c']; a=c[0]; e=np.array([np.sin(a),-np.cos(a),0.]); g=s.nm[o][i]@e; u=view(c,s.P[o][i]); Rk=(W@V[k+'_G'].reshape(-1,16)).reshape(-1,4,4)[:,:3,:3]; lk=np.einsum('nji,j->ni',Rk,e); ang=np.degrees(np.arccos(np.clip((loc*lk).sum(1),-1,1))); WW.append(np.exp(-(ang/sig)**2/1.)+1e-4*np.exp(-(ang/60)**2)); A.append(np.c_[u,g])
            face=n@cam_dir; ha=np.clip(face,0,1)+(1-Q['capelli_m'])*(face>-.2) if o=='capelli' else (np.where(Q[o+'_v'][:,2]<.8,np.clip((float(Q['orlo'])-.02-Q[o+'_v'][:,2])/.13,0,1),1.) if o=='pelle' else np.ones(len(p))); WW=np.stack(WW,1); WW[:,1]*=np.where(np.isin(o,['pelle','vestito']),1-np.clip((Q[o+'_v'][:,0]-.085)/.04,0,1)*np.clip((Q[o+'_v'][:,2]-1.12)/.06,0,1)*.9999,1); WW/=WW.max(1,keepdims=True)
            data=[(clip(uv(p),t.w,t.h,s.near,s.far),'4f','p'),(n,'3f','n'),(Q[o+'_v']-[0,-.045,1.7],'3f','l'),(s.base[o],'3f','b'),(WW[:,:4],'4f','wa'),(WW[:,4:],'4f','wb'),(np.c_[ha,s.tipo[o]],'2f','ha')]+[(A[i],'4f',f'q{i}') for i in range(N)]
            names=set(s.pr); bs=[(ctx.buffer(np.ascontiguousarray(d,'f4').tobytes()),f,m) for d,f,m in data if m in names]; ib=ctx.buffer(np.ascontiguousarray(T,'i4').tobytes()); va=ctx.vertex_array(s.pr,bs,ib)
            s.T.use(0); s.D.use(1); s.g.use(2); 
            for m,v in(('T',0),('D',1),('U',2),('S',SZ),('hair',1. if o=='capelli' else 0.),('only',float(only)),('bias',.03 if o=='capelli' else .012)):
                if m in names: s.pr[m].value=v
            va.render(); va.release(); ib.release(); [b[0].release() for b in bs]
    near,far=.5,8.
    soffio=None                              # spostamento delle punte dei capelli al passo (x,y,z in metri)
def gira(az,el,ppm,w,h,ax,ay):               # come l'app: senza prospettiva, piedi in (ax,ay)
    a,e=np.radians(az),np.radians(el); d=np.array([np.sin(a)*np.cos(e),-np.cos(a)*np.cos(e),np.sin(e)]); r=np.array([np.cos(a),np.sin(a),0]); u=np.cross(r,d)*-1; u=np.cross(d,r); return d,lambda p:np.stack([ax+ppm*(p@r),ay-ppm*(p@u),4-p@d],1)
