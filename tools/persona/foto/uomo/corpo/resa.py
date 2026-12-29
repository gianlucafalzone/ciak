# disegna l'uomo delle foto: ogni punto prende il colore dalle foto che lo vedono meglio da quel lato
from modello import *
Q=dict(np.load('modello.npz')); V=dict(np.load('viste.npz')); PARTI=['pelle','occhi','scarpe','pantaloni','maglia','giacca','falda','capelli']; STOFFA=('scarpe','pantaloni','maglia','giacca','falda')
KK=['24','25s','26s','26d','27s','27d','28s','28d','29s','29d','35s','35d','37s','37d']; N=len(KK); X0=360; V['24_c'][4:]*=2; V['24_c'][5]-=X0; V['24_c'][6]-=150; SZ=(1000,2130); _F={}
MANI=Q['pelle_w'][:,b(*MANO)].sum(1)>.3; SIN=MANI&(Q['pelle_v'][:,0]>0)
def foto(k):
    if k not in _F:
        z=np.load('fronte2.npz' if k=='24' else f'../uomo/v{k}.npz'); F,a=z['F'],z['a']
        if k=='24': F,a=F[150:150+2130,X0:X0+1000],a[150:150+2130,X0:X0+1000]
        _F[k]=(np.ascontiguousarray(F).astype(np.float32),np.ascontiguousarray(a).astype(np.float32))
    return _F[k]
_P={}
def pose_k(k,o):
    if k not in _P: _P[k]=spingi({q:skin(Q[q+'_v'],Q[q+'_w'],V[k+'_G']) for q in PARTI},0)
    return _P[k][o]
BASE={'pelle':(.62,.42,.32),'occhi':(.6,.58,.55),'scarpe':(.07,.065,.07),'pantaloni':(.08,.08,.09),'maglia':(.05,.05,.065),'giacca':(.13,.13,.135),'falda':(.13,.13,.135),'capelli':(.15,.10,.07)}
class Modello:
    def __init__(s,flow=None,gain=None,base=None):
        T=[];D=[];GG=[]; s.P={o:[pose_k(k,o) if o!='giacca' else skin(Q['g2_v'],Q['g2_w'],V[k+'_G']) for k in KK] for o in PARTI}
        for i,k in enumerate(KK):
            F,a=foto(k); h,w=a.shape; gg=np.ones((SZ[1],SZ[0],4),np.float32); gg[...,3]=0
            if gain is not None: gg[:h,:w,:3]=gain[i][...,:3]
            GG.append(gg.astype('f2')); m=np.pad((a>.9).astype(np.uint8),1); 
            ins=np.clip(cv2.distanceTransform(m,cv2.DIST_L2,5)[1:-1,1:-1]/(18. if k=='24' else 9. if k[:2]=='35' else 14.),0,1); X=np.zeros((SZ[1],SZ[0],4),np.float32); X[:h,:w]=np.dstack([F,a]); T.append(X.astype('f2'))
            t=Tela(w,h,0); t.start((99,99,99,99))
            for o in PARTI: u=view(V[k+'_c'],s.P[o][i]); flat(t,clip(u,w,h),np.repeat(u[:,2:],4,1),Q[('g2' if o=='giacca' else o)+'_t'])
            d=t.read()[...,0]; X=np.full((SZ[1],SZ[0],4),99,np.float32); X[:h,:w,0]=d; X[...,1:]=0; bd=np.clip((h-1-np.arange(h))/190.,0,1)[:,None] if k[:2] not in('24','35') else 1.; X[:h,:w,3]=ins*bd; X[:h,:w,1:3]=0 if flow is None else flow[i]; D.append(X)
        s.T=ctx.texture_array((*SZ,N),4,np.stack(T).tobytes(),dtype='f2'); s.T.build_mipmaps(); s.T.filter=(moderngl.LINEAR_MIPMAP_LINEAR,moderngl.LINEAR); s.T.anisotropy=8; s.D=ctx.texture_array((*SZ,N),4,np.stack(D).tobytes(),dtype='f4'); s.D.filter=(moderngl.LINEAR,moderngl.LINEAR); s.g=ctx.texture_array((*SZ,N),4,np.stack(GG).tobytes(),dtype='f2')
        for q in(s.T,s.D,s.g): q.repeat_x=q.repeat_y=False
        s.nm={o:[normals(s.P[o][i],Q[('g2' if o=='giacca' else o)+'_t']) for i in range(N)] for o in PARTI}; s.base={o:(np.tile(np.array(BASE[o],'f4'),(len(Q[('g2' if o=='giacca' else o)+'_v']),1)) if base is None else np.tile(base[o][:1],(len(Q['g2_v']),1)) if o=='giacca' else base[o]) for o in PARTI}
        s.tipo={o:np.full(len(Q[('g2' if o=='giacca' else o)+'_v']),3.4 if o=='giacca' else 3. if o in('giacca','falda') else 2. if o in STOFFA else 0.) for o in PARTI}; s.tipo['pelle'][MANI|(Q['pelle_v'][:,2]<1.58)]=1.3
        s.pr=ctx.program(vertex_shader='''#version 330
        in vec4 p; in vec3 n; in vec3 b; in vec4 q0,q1,q2,q3,q4,q5,q6,q7; in vec4 wa,wb; in vec2 ha; out vec3 N,B; out vec4 q[8]; out float w[8]; out float H,Y; out vec3 L; in vec3 l;
        void main(){gl_Position=p;N=n;B=b;H=ha.x;Y=ha.y;L=l;q[0]=q0;q[1]=q1;q[2]=q2;q[3]=q3;q[4]=q4;q[5]=q5;q[6]=q6;q[7]=q7;for(int i=0;i<4;i++){w[i]=wa[i];w[i+4]=wb[i];}}''',fragment_shader='''#version 330
        in vec3 N,B; in vec4 q[8]; in float w[8]; in float H,Y; in vec3 L; uniform sampler2DArray T,D,U; uniform vec2 S; uniform float strato[8]; uniform float hair,only,bias; out vec4 o;
        float hash(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
        float h3(vec3 p){return hash(p.xy+p.z*vec2(37.,17.3));} float vn(vec3 p){vec3 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(mix(h3(i),h3(i+vec3(1,0,0)),f.x),mix(h3(i+vec3(0,1,0)),h3(i+vec3(1,1,0)),f.x),f.y),mix(mix(h3(i+vec3(0,0,1)),h3(i+vec3(1,0,1)),f.x),mix(h3(i+vec3(0,1,1)),h3(i+vec3(1,1,1)),f.x),f.y),f.z);}
        void main(){ if(Y>3.2){ float z=L.z+1.7,y=L.y-.045; float vx=z<1.5?mix(0.,.062,clamp((z-1.2)/.3,0.,1.)):mix(.062,.066,clamp((z-1.5)/.06,0.,1.)); if(y<-.035&&z>1.22&&abs(L.x)<vx) discard;  } float ar=Y<1.5?smoothstep(1.,1.3,Y):0.; vec3 c=vec3(0); float s=0,al=0,sa=0; for(int i=0;i<8;i++){ if(w[i]<1e-5) continue; float li=strato[i]; vec2 u=q[i].xy/S; vec4 d=texture(D,vec3(u,li)); float vis=1.-smoothstep(bias,bias*2.,q[i].z-d.x); vec2 uf=u+d.yz/S; float ins=texture(D,vec3(uf,li)).w; vec4 t=texture(T,vec3(uf,li)); vec4 gn=texture(U,vec3(u,li)); float g=q[i].w; float ti=t.g/max(t.r,.02); float st=1.-smoothstep(.09,.17,t.r-t.b); float ok=1.; if(Y>.5&&Y<1.5) ok=1.-st; if(Y>1.5) ok=st; if(hair<.5) ok*=smoothstep(.8,.97,t.a); else ok*=1.-smoothstep(.6,.75,dot(t.rgb,vec3(.3,.59,.11)))*step(.9,t.a); float k=w[i]*(vis*mix(mix(smoothstep(.0,.25,ins),smoothstep(.05,1.,ins),ar),1.,hair)+(only>=0.?0.:3e-5))*(Y>1.5?smoothstep(.22,.7,g):smoothstep(.05,.5,g))*g*ok; al+=t.a*k; sa+=k; k*=hair>.5?smoothstep(.4,.9,t.a):1.; c+=t.rgb*gn.rgb*k; s+=k; }
          float f=hair>.5?2e-3:Y>1.5?.10:mix(.02,.14,ar); if(Y>1.5) c*=N.x; if(only>=0.) f=1e-9; vec3 col=(c+B*f)/(s+f); if(Y>2.5){ float n1=.6*vn(L*300.)+.4*vn(L.yzx*620.); vec3 BN=B*(1.+.22*(vn(L*vec3(38.,38.,9.))-.5)+.12*(vn(L*vec3(90.,90.,40.))-.5))*(1.+.5*(1.-smoothstep(.4,1.2,length(fwidth(L))*300.))*(n1-.5)); float q1=s/(s+.02)*smoothstep(0.,1.,H); col=mix(BN,(c+BN*f)/(s+f),smoothstep(0.,1.,H)); } else if(hair<.5) col=mix(B,col,smoothstep(0.,1.,H)); if(Y>1.5){ float lu=dot(col,vec3(.3,.59,.11)); col=mix(lu*vec3(.985,.99,1.05),col,.04); } float A=1.; if(hair>.5){A=smoothstep(.15,.85,al/max(sa,1e-7)); A=mix(A,1.,smoothstep(.25,.55,H)); vec2 sp=vec2(atan(L.y,L.x)*46.+sin(L.z*70.)*1.6,L.z*26.); vec2 i0=floor(sp),f0=fract(sp); f0=f0*f0*(3.-2.*f0); float ns=mix(mix(hash(i0),hash(i0+vec2(1,0)),f0.x),mix(hash(i0+vec2(0,1)),hash(i0+vec2(1,1)),f0.x),f0.y); A*=smoothstep(ns*.10-.05,ns*.10+.10,H);} if(only>=0.&&s<1e-3) discard; if(A<.004) discard; o=vec4(col*A,A); }''')
    def draw(s,t,G,uv,cam,only=-1,sig=24.,parti=PARTI):
        ctx.enable(moderngl.BLEND); ctx.blend_func=(moderngl.ONE,moderngl.ONE_MINUS_SRC_ALPHA); cam=np.asarray(cam,float)
        P=spingi({o:skin(Q[o+'_v'],Q[o+'_w'],G) for o in PARTI},0)
        if only<0:
            c0=np.array([0,-.045,1.715]); v=Q['capelli_v']; r_=np.linalg.norm(v-c0,axis=1,keepdims=True); p=skin(c0+(v-c0)*(1-.005/r_),Q['capelli_w'],G); flat(t,clip(uv(p),t.w,t.h,s.near,s.far),np.c_[s.base['capelli']*.7,np.ones(len(p))],Q['capelli_t'][(Q['capelli_m']>.8)[Q['capelli_t']].all(1)])
        for o in parti:
            ge='g2' if o=='giacca' else o; p=skin(Q['g2_v'],Q['g2_w'],G) if o=='giacca' else P[o]; W=Q[ge+'_w']; T=Q[ge+'_t']; n=normals(p,T); A=[];WW=[]; R=(W@G.reshape(-1,16)).reshape(-1,4,4)[:,:3,:3]; loc=np.einsum('nji,j->ni',R,cam); loc/=np.linalg.norm(loc,axis=1,keepdims=True)+1e-9
            for i,k in enumerate(KK):
                c=V[k+'_c']; e=np.array([np.sin(c[0]),-np.cos(c[0]),0.]); Rk=(W@V[k+'_G'].reshape(-1,16)).reshape(-1,4,4)[:,:3,:3]; lk=np.einsum('nji,j->ni',Rk,e); ang=np.degrees(np.arccos(np.clip((loc*lk).sum(1),-1,1))); g=s.nm[o][i]@e; w=np.exp(-(ang/(15. if o in STOFFA else sig))**2)+1e-4*np.exp(-(ang/60)**2)
                if k[:2]=='35' and o in('pelle','capelli','occhi'): w=w*np.where(MANI,1,.02) if o=='pelle' else w*.02
                WW.append(w)
            WW=np.stack(WW,1); sel=np.argsort(-WW.sum(0))[:8] if only<0 else np.array([only]*8); WW=WW[:,sel]; WW/=np.maximum(WW.max(1,keepdims=True),1e-12)
            if only>=0: WW[:,1:]=0
            for i in sel: A.append(np.c_[view(V[KK[i]+'_c'],s.P[o][i]),s.nm[o][i]@np.array([np.sin(V[KK[i]+'_c'][0]),-np.cos(V[KK[i]+'_c'][0]),0.])])
            face=n@cam; B=s.base[o]
            if o in STOFFA:
                rt=np.cross([0,0,1.],cam); rt/=max(np.linalg.norm(rt),1e-3); L_=cam*.55+np.array([0,0,.6])-rt*.45; L_/=np.linalg.norm(L_); om=.50+.80*np.clip(n@L_,0,1)**1.2+.10*np.clip(1-np.abs(face),0,1)**3; B=B*om[:,None]
            else: om=np.ones(len(p))
            if o=='capelli': ha=np.clip(face,0,1)+(1-Q['capelli_m'])*(face>-.2)
            elif o=='falda': q_=np.clip(face*8+.3,0,1); B=B*(.35+.65*q_[:,None]); ha=np.zeros(len(p))
            elif o=='pelle': ha=np.where(MANI,0.,1.)
            else: ha=np.ones(len(p))
            data=[(clip(uv(p),t.w,t.h,s.near,s.far),'4f','p'),(np.repeat(om[:,None],3,1),'3f','n'),(Q[ge+'_v']-[0,-.045,1.7],'3f','l'),(B,'3f','b'),(WW[:,:4],'4f','wa'),(WW[:,4:],'4f','wb'),(np.c_[ha,s.tipo[o]],'2f','ha')]+[(A[i],'4f',f'q{i}') for i in range(8)]
            names=set(s.pr); bs=[(ctx.buffer(np.ascontiguousarray(d,'f4').tobytes()),f,m) for d,f,m in data if m in names]; ib=ctx.buffer(np.ascontiguousarray(T,'i4').tobytes()); va=ctx.vertex_array(s.pr,bs,ib); s.T.use(0); s.D.use(1); s.g.use(2)
            for m,v in(('T',0),('D',1),('U',2),('S',SZ),('hair',1. if o=='capelli' else 0.),('only',-1.),('bias',.03 if o=='capelli' else .012),('strato',tuple(float(x) for x in sel))):
                if m in names: s.pr[m].value=v
            va.render(); va.release(); ib.release(); [x[0].release() for x in bs]
    near,far=.5,8.
def gira(az,el,ppm,w,h,ax,ay):               # come l'app: senza prospettiva, piedi in (ax,ay)
    a,e=np.radians(az),np.radians(el); d=np.array([np.sin(a)*np.cos(e),-np.cos(a)*np.cos(e),np.sin(e)]); r=np.array([np.cos(a),np.sin(a),0]); u=np.cross(d,r); return d,lambda p:np.stack([ax+ppm*(p@r),ay-ppm*(p@u),4-p@d],1)
