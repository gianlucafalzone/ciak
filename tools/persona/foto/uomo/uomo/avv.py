import sys; sys.path.insert(0,'../foto/lib')
import numpy as np, cv2
from concurrent.futures import ThreadPoolExecutor
cv2.setNumThreads(1); EL=lambda n:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(n,n)); G=lambda i,s:cv2.GaussianBlur(i,(0,0),s)
def load(n,hb):
    z=np.load(n+'.npz'); a,F=z['a'],z['F']; m=z['m']; P=z['P'][:,:2] if 'P' in z.files else np.load('viso.npy')[:,:2]; H,W=a.shape
    r=np.linalg.norm(P[10]-P[152]); core=cv2.dilate(cv2.morphologyEx((m>.6).astype(np.uint8),cv2.MORPH_OPEN,EL(int(r*.09)|1)),EL(int(r*.16)|1)); a=a*G(core.astype(np.float32),r*.008+.5)
    ol=F@np.array([.3,.59,.11],np.float32); yy,xx=np.mgrid[0:H,0:W]; b=(cv2.distanceTransform((m>.5).astype(np.uint8),cv2.DIST_L2,5)<r*.07)&(yy<P[152,1]-r*.12)&~((F[...,0]-F[...,2]>.2)&(np.hypot(xx-P[4,0],yy-P[4,1])<r*.6)); a=np.where(b,a*(1-np.clip((ol-.34)/.16,0,1)),a)
    return F[...,::-1].astype(np.float32),a.astype(np.float32),P
I0=load('intera',0); I1=load('busto',0); I2=load('viso',0)
def sim(p,q):
    M,_=cv2.estimateAffinePartial2D(p.astype(np.float32),q.astype(np.float32),method=cv2.LMEDS); return np.vstack([M,[0,0,1]])
T1=sim(I1[2],I0[2]); T2=T1@sim(I2[2],I1[2]); p=I2[2]
A3=np.vstack([np.load('reg.npz')['A'],[0,0,1]]); B4=sim(np.float32([[572,437],[322,500],[825,478],[190,330],[975,290]]),np.float32([[503,262],[370,293],[625,275],[268,200],[722,180]])); T3=T2@A3; T4=T3@B4
sk=lambda F,a,P:np.median(F[[*map(int,P[[50,280,205,425],1])],[*map(int,P[[50,280,205,425],0])]],0)
c0=sk(*I1); 
def tone(I,p): F,a,P=I; return F*np.clip(c0/sk(F,a,P),.8,1.25)**p,a,P
I0=tone(I0,.8); I2=tone(I2,.8)
def tono(im,Mi,ref,fw,fh):   # luce della foto vicina come quella appena piu' larga
    r=cv2.warpAffine(ref,Mi,(fw,fh),flags=cv2.WARP_INVERSE_MAP|cv2.INTER_LINEAR); return np.clip(im*np.clip(G(r,60)/G(im,60),.6,1.6)**.8,0,1)
e3=tono(cv2.imread('src/22.jpg').astype(np.float32)/255,A3[:2],I2[0],864,1152); e4=tono(cv2.imread('src/23.jpg').astype(np.float32)/255,B4[:2],e3,1152,864)
def bordo(w,h):
    k=np.minimum(np.minimum(np.arange(w),np.arange(w)[::-1])[None],np.minimum(np.arange(h),np.arange(h)[::-1])[:,None])/150.; k=np.clip(k,0,1).astype(np.float32); return k*k*(3-2*k)
# della foto del viso solo la testa: la giacca di jeans no
H2,W2=I2[1].shape; yy=np.arange(H2)[:,None]; hw=np.clip((I2[2][152,1]-10-yy)/60,0,1); I2=(I2[0],I2[1],I2[2],hw.astype(np.float32))
_x=np.clip(np.minimum(np.arange(W2),np.arange(W2)[::-1])[None]/110.,0,1)*np.clip(np.arange(H2)[::-1][:,None]/170.,0,1); w2=(_x*_x*(3-2*_x)).astype(np.float32); w3,w4=bordo(864,1152),bordo(1152,864)
W,H=600,800; N=90; s1=np.hypot(T1[0,0],T1[1,0]); s2=np.hypot(T2[0,0],T2[1,0]); s3=np.hypot(T3[0,0],T3[1,0]); s4=np.hypot(T4[0,0],T4[1,0]); print(s1,s2,s3,s4)
eye=(T4@[572,437,1])[:2]; c=np.array([432.,607.]); z0=.68; z1=.80/s4
yg=np.linspace(0,1,H)[:,None,None]; BG=np.ones((H,W,3),np.float32)*(.62-.12*yg)
def layer(o,F,a,T,A,k,soft=None,w=None):
    if k<=0: return o
    B=(A@T)[:2]; s=np.hypot(B[0,0],B[1,0]); fl=cv2.INTER_LINEAR if s<1 else cv2.INTER_CUBIC
    if s<.75: F=G(F,.42/s); a=G(a,.42/s)
    x=cv2.warpAffine(F,B,(W,H),flags=fl,borderMode=cv2.BORDER_REPLICATE); y=np.clip(cv2.warpAffine(a,B,(W,H),flags=fl),0,1)
    q=k if w is None else k*cv2.warpAffine(w,B,(W,H),flags=cv2.INTER_LINEAR)[...,None]
    return o*(1-q)+(BG*(1-y[...,None])+x*y[...,None])*q
def fr(n):
    t=n/(N-1); z=z0*(z1/z0)**(t*t*(3-2*t)); 
    # il punto guardato scivola verso l'occhio
    u=(1-z0/z)/(1-z0/z1); q=c*(1-u)+eye*u; A=np.array([[z,0,W/2-z*q[0]],[0,z,H/2-z*q[1]],[0,0,1.]]); S=lambda lo,hi:float(np.clip((np.log(z)-np.log(lo))/(np.log(hi)-np.log(lo)),0,1))
    y=BG.copy(); k1=S(1.0,1.35); o=layer(y,I0[0],I0[1],np.eye(3),A,1.)
    # il mezzo busto entra quando riempie il quadro
    if k1>0: o=layer(o,I1[0],I1[1],T1,A,k1,w=np.clip((1130-np.arange(1152))/60,0,1).astype(np.float32)[:,None]*np.ones((1,864),np.float32))
    o=layer(o,I2[0],I2[1],T2,A,S(.55/s2,.85/s2),w=w2)
    if z*s3>.62: o=layer(o,e3,np.ones((1152,864),np.float32),T3,A,S(.62/s3,.9/s3),w=w3)
    if z*s4>.5: o=layer(o,e4,np.ones((864,1152),np.float32),T4,A,S(.5/s4,.72/s4),w=w4)
    cv2.imwrite(f'out/avv{n:02d}.jpg',(np.clip(o,0,1)*255).astype(np.uint8),[1,91]); return cv2.resize(o.astype(np.float32),(300,400),interpolation=cv2.INTER_AREA)
with ThreadPoolExecutor(8) as x: R=list(x.map(fr,range(N)))
cv2.imwrite('v9.jpg',(np.hstack([R[i] for i in(0,18,27,33,39,46,54,66,89)])*255).clip(0,255).astype(np.uint8))
