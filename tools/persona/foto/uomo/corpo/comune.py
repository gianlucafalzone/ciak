import sys; sys.path[:0]=['../corpo/lib','../foto/lib']
import numpy as np, cv2
Z=dict(np.load('corpo.npz')); BN=[str(x) for x in Z['bones']]; IX={n:i for i,n in enumerate(BN)}; PAR=Z['parent']; K=float(Z['k']); POSE=[str(p) for p in Z['pose']]
def hom(v): return np.c_[v,np.ones(len(v))]
def rv(r):
    r=np.asarray(r,float); a=np.linalg.norm(r)
    if a<1e-9: return np.eye(3)
    k=r/a; X=np.array([[0,-k[2],k[1]],[k[2],0,-k[0]],[-k[1],k[0],0]]); return np.eye(3)+np.sin(a)*X+(1-np.cos(a))*X@X
def mats0(p): M=Z['M'][POSE.index(p)].astype(np.float64).copy(); M[:,:3,3]*=K; return M
KID={i:[k for k in range(len(PAR)) if any(k==i or a==i for a in (lambda f,x:f(f,x))(lambda f,x:[x]+(f(f,PAR[x]) if PAR[x]>=0 else []),k))] for i in range(len(PAR))}
def _j(M,i): return (M[i]@np.r_[Z['head0'][i]*K,1])[:3]
def _gira(M,i,R):                   # gira l'osso i, e quelli attaccati, attorno alla sua giuntura
    c=_j(M,i); T=np.eye(4); T[:3,:3]=R; T[:3,3]=c-R@c
    for k in KID[i]: M[k]=T@M[k]
def _verso(a,b):
    a,b=a/np.linalg.norm(a),b/np.linalg.norm(b); x=np.cross(a,b); n=np.linalg.norm(x); return np.eye(3) if n<1e-8 else rv(x/n*np.arctan2(n,a@b))
SPALLE,APRI=11.,5.                  # le spalle della foto sono piu' basse; le braccia un filo staccate per il cappotto
def mats(p):                        # dalla posa a riposo (in metri dell'app) alla posa p
    M=mats0(p); run=p.startswith('run'); q=float(p.split('x')[1])/10 if run and 'x' in p else 1.
    for s,e in(('l',1),('r',-1)):
        c,u,l,h=[IX[n+'_'+s] for n in('clavicle','upperarm','lowerarm','hand')]; _gira(M,c,rv([0,np.radians(SPALLE)*e,0])); _gira(M,u,rv([0,-np.radians(SPALLE+APRI)*e,0]))
        if run:                     # la corsa: braccia piegate che oscillano al contrario delle gambe, mani raccolte
            t=_j(M,IX['calf_'+s])-_j(M,IX['thigh_'+s]); th=np.arctan2(-t[1],-t[2]); a=-.85*(th-.15)-.18; lean=.0; b=np.radians(82)+.25*a
            for i,k,d in((u,l,np.array([e*.17,-np.sin(a),-np.cos(a)])),(l,h,np.array([-e*.16,-np.sin(a+b),-np.cos(a+b)]))):
                v=_j(M,k)-_j(M,i); d=v/np.linalg.norm(v)*(1-q)+d/np.linalg.norm(d)*q; _gira(M,i,_verso(v,d))
            m=[IX[f'middle_0{n}_{s}'] for n in(1,2,3)]; v=_j(M,m[0])-_j(M,h); f=_j(M,h)-_j(M,l); _gira(M,h,rv(np.cross(v,f)/np.linalg.norm(np.cross(v,f)).clip(1e-6)*0)); _gira(M,h,_verso(v,v*(1-q)+f/np.linalg.norm(f)*np.linalg.norm(v)*q)) 
            for g in('index','middle','ring','pinky'):
                m=[IX[f'{g}_0{n}_{s}'] for n in(1,2,3)]; x=np.cross(_j(M,m[1])-_j(M,m[0]),_j(M,m[2])-_j(M,m[1])); x/=np.linalg.norm(x)
                for i,w in zip(m,(48,62,40)): _gira(M,i,rv(x*np.radians(w)*q))
    return M
def skin(v,w,M): return np.einsum('nij,nj->ni',(w@M.reshape(-1,16)).reshape(-1,4,4)[:,:3],hom(v))
ST=mats('stand'); J=np.einsum('nij,nj->ni',ST,hom(Z['head0']*K))[:,:3]     # le giunture da ferma
def delta(D):                      # D: {osso: rotazione} attorno alla giuntura, da ferma -> 4x4 per osso
    G=np.zeros((53,4,4)); R=np.zeros((53,3,3)); P=np.zeros((53,3))
    for i in range(53):
        q=PAR[i]; L=rv(D[BN[i]]) if BN[i] in D else np.eye(3)
        if q<0: R[i]=L; P[i]=J[i]
        else: R[i]=R[q]@L; P[i]=P[q]+R[q]@(J[i]-J[q])
        G[i,:3,:3]=R[i]; G[i,:3,3]=P[i]-R[i]@J[i]; G[i,3,3]=1
    return G
VK=['14','16','17s','17d','18s','18d','19s','19d','20s','20d','21s','21d']
def view(c,p):                     # c: yaw, tx, zc (altezza camera), dist, f, cx, cy ; la persona guarda -Y, camera davanti a -Y girata di yaw attorno a lei
    a=c[0]; ca,sa=np.cos(a),np.sin(a); x=p[...,0]*ca+p[...,1]*sa; y=-p[...,0]*sa+p[...,1]*ca; d=c[3]+y; return np.stack([c[5]+c[4]*(x+c[1])/d, c[6]-c[4]*(p[...,2]-c[2])/d, d],-1)
