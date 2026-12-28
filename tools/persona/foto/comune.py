import sys; sys.path[:0]=['lib','../foto/lib']
import numpy as np, cv2
Z=dict(np.load('corpo.npz')); BN=[str(x) for x in Z['bones']]; IX={n:i for i,n in enumerate(BN)}; PAR=Z['parent']; K=float(Z['k']); POSE=[str(p) for p in Z['pose']]
def hom(v): return np.c_[v,np.ones(len(v))]
def mats(p):                       # dalla posa a riposo (in metri dell'app) alla posa p
    M=Z['M'][POSE.index(p)].astype(np.float64).copy(); M[:,:3,3]*=K; return M
def skin(v,w,M): return np.einsum('nij,nj->ni',(w@M.reshape(-1,16)).reshape(-1,4,4)[:,:3],hom(v))
ST=mats('stand'); J=np.einsum('nij,nj->ni',ST,hom(Z['head0']*K))[:,:3]     # le giunture da ferma
def rv(r):
    r=np.asarray(r,float); a=np.linalg.norm(r)
    if a<1e-9: return np.eye(3)
    k=r/a; X=np.array([[0,-k[2],k[1]],[k[2],0,-k[0]],[-k[1],k[0],0]]); return np.eye(3)+np.sin(a)*X+(1-np.cos(a))*X@X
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
