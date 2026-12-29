# «Luci», l'uomo: dal ritaglio del mezzo busto (busto.npz, busto.png) una immagine per ogni posizione della lampada
#   python foto_uomo.py - <cartella uscita>   (come tools/luci/foto/foto.py, che fa la donna)
import sys; sys.path.insert(0,'../foto/lib')
import numpy as np, cv2, os
from concurrent.futures import ThreadPoolExecutor
cv2.setNumThreads(2)
z=np.load('busto.npz'); Y0,Y1=70,761; a,F,m,d=[z[k][Y0:Y1].astype(np.float32) for k in 'aFmd']; P=z['P'].copy(); P[:,1]-=Y0
H,W=a.shape; yy,xx=np.mgrid[0:H,0:W].astype(np.float32); G=lambda i,s:cv2.GaussianBlur(i,(0,0),s); ss=lambda p,q,x:(lambda t:t*t*(3-2*t))(np.clip((x-p)/(q-p),0,1))
lin=lambda c:np.where(c<.04045,c/12.92,((c+.055)/1.055)**2.4); srgb=lambda c:np.where(c<.0031308,c*12.92,1.055*np.clip(c,1e-9,None)**(1/2.4)-.055); lw=np.array([.2126,.7152,.0722],np.float32)
chin=P[152,1]; EL=lambda n:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(n,n))
O=cv2.imread('busto.png')[Y0:Y1,:,::-1].astype(np.float32)/255; ol=O@lw
face=np.zeros((H,W),np.uint8); OV=[10,338,297,332,284,251,389,356,454,323,361,288,397,365,379,378,400,377,152,148,176,149,150,136,172,58,132,93,234,127,162,21,54,103,67,109]; cv2.fillPoly(face,[P[OV,:2].astype(np.int32)],1)
fs=G(face.astype(np.float32),1.2)
lab=cv2.cvtColor(F,cv2.COLOR_RGB2Lab); L,la,lb=lab[...,0],lab[...,1],lab[...,2]
tq=cv2.GaussianBlur(F,(0,0),1.5); te=((tq[...,0]-tq[...,2]>.17)&(tq@lw>.24)&(a>.9)&(yy<chin+5)&(yy>P[10,1]-32)&(np.abs(xx-P[4,0])<np.abs(P[454,0]-P[234,0])/2+26)).astype(np.uint8)
te=cv2.morphologyEx(cv2.morphologyEx(np.maximum(te,face),cv2.MORPH_OPEN,EL(7)),cv2.MORPH_CLOSE,EL(7)); q_,ql,qs,_=cv2.connectedComponentsWithStats(te); te=(ql==1+np.argmax(qs[1:,4])).astype(np.uint8); face=np.maximum(face,te); fs=G(face.astype(np.float32),2.2)
red=ss(.30,.18,F[...,1]/np.maximum(F.sum(2),.02)*1.0)*0; hue=F[...,1]/np.maximum(F[...,0],.02)
warm=ss(.52,.6,hue)*ss(.95,.88,hue)*ss(30,42,L)
warm=cv2.morphologyEx(warm.astype(np.float32),cv2.MORPH_CLOSE,EL(17))*ss(.42,.5,G(hue.astype(np.float32),2)); up=ss(chin+12,chin-8,yy)                    # zona della testa
hairz=up*(1-fs)*(1-warm*ss(P[:,1].min()+70,P[:,1].min()+90,yy)*(cv2.distanceTransform(face,cv2.DIST_L2,3)*0+1)*(ss(48,56,L)))
# via lo sfondo chiaro rimasto fra i capelli
band=(cv2.erode((m>.97).astype(np.uint8),EL(9))==0)|((ol>.42)&(cv2.distanceTransform((m>.5).astype(np.uint8),cv2.DIST_L2,5)<15))
band&=~((O[...,0]-O[...,2]>.2)&(ol>.3)&(np.hypot(xx-P[4,0],yy-P[4,1])<118))
hairz=np.where((np.hypot(xx-P[9,0],(yy-P[9,1])*1.0)<62)&(O[...,0]-O[...,2]>.18)&(ol>.36),0,hairz)
a=np.where(band&(hairz>.5),a*(1-ss(.30,.46,ol)),a); core=cv2.dilate(cv2.morphologyEx((m>.6).astype(np.uint8),cv2.MORPH_OPEN,EL(11)),EL(23)); a=a*G(core.astype(np.float32),2); a[(a<.03)]=0
n_,lb_,st_,_c=cv2.connectedComponentsWithStats((a>.12).astype(np.uint8)); a=a*G(cv2.dilate((lb_==1+np.argmax(st_[1:,4])).astype(np.uint8),EL(5)).astype(np.float32),1)
pel=cv2.morphologyEx(((F[...,0]-F[...,2]>.13)&(F@lw>.13)&(yy>chin-10)&(yy<chin+130)&(np.abs(xx-P[152,0])<105)).astype(np.uint8),cv2.MORPH_OPEN,EL(7)); pel=cv2.morphologyEx(pel,cv2.MORPH_CLOSE,EL(25)); dress=((pel==0)&(a>.5)&(yy>chin+5)).astype(np.uint8)
de=cv2.distanceTransform((a>.5).astype(np.uint8),cv2.DIST_L2,5); arm=(a>.5)&(pel>0)
sp0=arm&(de<16); Fb=cv2.medianBlur((np.clip(F,0,1)*255).astype(np.uint8),21).astype(np.float32)/255; bad=sp0&((F@lw)<(Fb@lw)*.9); q0=G(cv2.dilate(bad.astype(np.uint8),EL(5)).astype(np.float32),1)[...,None]; F=(F*(1-q0)+Fb*q0).astype(np.float32)
skin=G(np.maximum(warm*(1-hairz)*(a>.9),arm),1.0); skin=np.maximum(skin,fs*.999*(L>30)); hair=G(hairz.astype(np.float32),1)
hc=np.median(F[(hairz>.9)&(a>.98)],0); e=(band&(hairz>.5))[...,None]; F=np.where(e,np.minimum(F,hc*1.3),F)
# rilievo: viso dai punti, corpo dalla profondita' e dalla sagoma
ip=np.clip(P[:,:2].astype(int),0,[W-1,H-1]); k=np.polyfit(d[ip[:,1],ip[:,0]],-P[:,2],1); print('scala',k,'viso',P[OV,0].max()-P[OV,0].min())
Z=(d*k[0]).astype(np.float32); inn=(a>.9); w=inn.astype(np.float32); Z=np.where(inn,Z,G(np.where(inn,Z,0),5)/np.maximum(G(w,5),1e-4))
dist=cv2.distanceTransform((a>.5).astype(np.uint8),cv2.DIST_L2,5); R=np.where(yy<chin,36.,34.).astype(np.float32); t=np.clip(1-dist/R,0,.985); Z=Z-R*(1-np.sqrt(1-t**2)); 
Zs=G(cv2.bilateralFilter(Z.astype(np.float32),7,6,3),.9)
gx=cv2.Sobel(Zs,cv2.CV_32F,1,0,ksize=3)/8; gy=cv2.Sobel(Zs,cv2.CV_32F,0,1,ksize=3)/8; g=np.hypot(gx,gy); c=np.minimum(1,2.4/np.maximum(g,1e-6)); gx*=c; gy*=c
# bordo del corpo: il rilievo continua quello interno, senza gradini
di=(dist>7).astype(np.float32); wi=np.maximum(G(di,4),1e-4); bo=ss(chin+15,chin+35,yy)*ss(8,6,dist); fi=lambda v:v*(1-bo)+G(v*di,4)/wi*bo
gx=fi(gx).astype(np.float32); gy=fi(gy).astype(np.float32); Zs=np.where((dist<8)&(yy>chin+15),-1e4,Zs).astype(np.float32)
# le pieghe del vestito dalla foto
cl=(1-skin)*(1-hair); fl=G(F@lw,.8); q=np.log(fl+.03)-np.log(G(fl,9)+.03); gx+=cv2.Sobel(q,cv2.CV_32F,1,0,ksize=3)*-.5*cl; gy+=cv2.Sobel(q,cv2.CV_32F,0,1,ksize=3)*-.5*cl
N=np.dstack([-gx,gy,np.ones_like(gx)]); N=(N/np.linalg.norm(N,axis=2,keepdims=True)).astype(np.float32); Nm=G(N,2.2); Nm/=np.linalg.norm(Nm,axis=2,keepdims=True)
A=lin(F).astype(np.float32); lum=A@lw; B=lambda n:np.dstack([np.ones_like(n[...,0]),n[...,0],n[...,1],n[...,2],n[...,0]*n[...,1],n[...,0]**2-n[...,1]**2])
sk=(skin>.9)&(face>0)&(yy>P[10,1]+15); b=B(Nm); 
from scipy.interpolate import RBFInterpolator
from scipy.spatial import cKDTree
# l'ombra del sole su una guancia: ogni parte del viso prende la luminosita' della sua gemella dall'altro lato, se quella e' piu' chiara
c_=P[[10,152,4,6,168],:2].mean(0); ax=P[152,:2]-P[10,:2]; ax/=np.linalg.norm(ax); nx=np.array([ax[1],-ax[0]]); mz=np.array([.0]); q=P[:,:2]-P[168,:2]; mir=P[:,:2]-2*(q@nx)[:,None]*nx; _,ix=cKDTree(np.c_[P[:,:2],P[:,2]]).query(np.c_[mir,P[:,2]]); sel=np.arange(0,468,3); rb=RBFInterpolator(P[sel,:2],P[ix[sel],:2]-P[sel,:2],smoothing=60,kernel='thin_plate_spline',neighbors=40)
gy_,gx_=np.mgrid[0:H:6,0:W:6]; dm=rb(np.c_[gx_.ravel(),gy_.ravel()].astype(float)).reshape(*gx_.shape,2).astype(np.float32); dm=cv2.resize(dm,(W,H),interpolation=cv2.INTER_CUBIC)
Ls=np.log(lum+.01).astype(np.float32); wf=(face*(skin>.6)).astype(np.float32); low=cv2.bilateralFilter(np.where(wf>0,Ls,np.median(Ls[wf>0])).astype(np.float32),21,.5,9); low=G(low,2.5); ml=cv2.remap(low,xx+dm[...,0],yy+dm[...,1],cv2.INTER_LINEAR); ex=np.clip(ml-low,0,1.1); far=np.exp(-((np.abs(xx-P[159,0])/34)**2+((yy-P[159,1])/15)**2)**2)+np.exp(-((np.abs(xx-P[386,0])/34)**2+((yy-P[386,1])/15)**2)**2)
ex=G((ex*(1-.6*np.clip(far,0,1))).astype(np.float32),7)*G(wf,3); A=A*np.exp(ex*.6)[...,None]; A[...,0]*=np.exp(-ex*.10); A[...,2]*=np.exp(ex*.10); lum=A@lw
co,*_=np.linalg.lstsq(b[sk],np.log(lum[sk]+1e-3),rcond=None); sh=b@co; sh-=np.median(sh[sk]); sh=np.clip(sh,-.45,.4); A=A/np.exp(sh*(.35+.45*skin))[...,None]
A=np.minimum(A,np.where(skin[...,None]>.5,np.array([.72,.50,.40],np.float32),1.))
xs,ys=np.meshgrid(np.arange(W,dtype=np.float32),np.arange(H,dtype=np.float32))
def shadow(l):
    n=max(np.hypot(l[0],l[1]),1e-4); st=1.6; dx,dy=l[0]/n*st,-l[1]/n*st; u=l[2]/n*st
    if u>20: return np.ones((H,W),np.float32)
    o=np.full_like(Zs,1e9)
    for i in range(1,95): o=np.minimum(o,(Zs+u*i+1.3-cv2.remap(Zs,xs+dx*i,ys+dy*i,cv2.INTER_LINEAR,borderValue=-1e4))/(1+.18*i))
    return fi(ss(-.8,.8,o).astype(np.float32)).astype(np.float32)
det=np.clip(fl/np.maximum(G(fl,2.5),.03),.3,2.6)**1.8
def one(az,el):
    t,u=np.radians(az),np.radians(el); l=np.array([np.sin(t)*np.cos(u),np.sin(u),np.cos(t)*np.cos(u)],np.float32); nl=N@l; nlm=Nm@l; S=shadow(l) if l[2]>-.25 else np.zeros((H,W),np.float32)
    dif=np.stack([np.clip((nl*(1-q)+nlm*q+wr)/(1+wr),0,1) for q,wr in((.75,.12),(.4,.05),(.3,.03))],-1); cd=np.clip(nl,0,1)[...,None]; hd=np.clip((nlm+.25)/1.25,0,1)[...,None]; hh,sc=hair[...,None],skin[...,None]
    Ss=np.stack([G(S,q) for q in(1.9,1.,.7)],-1); h=l+np.array([0,0,1]); h/=max(np.linalg.norm(h),1e-3); sp=np.clip(N@h,0,1); spec=(sp**22*.03+sp**90*.02)*skin*(nl>0)
    c=A*(dif*sc*(1-hh)+cd*(1-sc)*(1-hh)+hd*hh)*Ss+(spec*S)[...,None]; bk=np.clip(-l[2]+.25,0,1.25)
    if bk>0:
        side=np.clip(.35+Nm[...,0]*l[0]+Nm[...,1]*l[1],0,1.3); rim=np.exp(-dist/(1.8+3.6*hair))*(1+(det-1)*hair); c=c+((lin(hc)*5+.03)*hh+A*1.3*(1-hh))*((ss(0,1,1.1-a)*.7*hair+rim)*side*bk)[...,None]*1.1
    return c.astype(np.float32)
# come tools/luci/stage.py: una lampada a 1,5 m, lo sfondo grigio a 1,8 m dietro, i pixel sono la radice della luce
OUT=sys.argv[2]; os.makedirs(OUT,exist_ok=True); RINGS={-30:20,-10:10,10:10,30:10,50:10,70:20}; DIST,WALL,FULL,BACK,WIDE=1.5,1.8,1.6,2.2,.68
pz=WIDE/W; X=(xx-W/2)*pz; Yv=(H/2-yy)*pz; Zm=np.clip((Zs-np.median(Zs[face>0]))*pz,-.25,.15)      # dove sta ogni punto, in metri
k=(BACK+WALL)/BACK; WX,WY=X*k,Yv*k
am=cv2.copyMakeBorder(a,300,600,600,600,cv2.BORDER_CONSTANT); q=np.where(am[300+H-1]>.5)[0]; am[300+H:]=0; am[300+H:,q[0]:q[-1]+1]=1; am=G(am,8)
def wall(l):
    p=l*DIST; vx,vy,vz=WX-p[0],WY-p[1],-WALL-p[2]; r=np.sqrt(vx*vx+vy*vy+vz*vz); cw=np.clip(-vz/r,0,1)
    ca=-(vx*l[0]+vy*l[1]+vz*l[2])/r; z=np.cos(np.radians(50)); f=ss(z,z+(1-z)*.6,ca); v=.30*cw*(DIST/r)**2*f
    if p[2]>.05:
        t=p[2]/(p[2]+WALL); sx=(p[0]+vx*t)/pz+W/2; sy=H/2-(p[1]+vy*t)/pz; v=v*(1-cv2.remap(am,(sx+600).astype(np.float32),(sy+300).astype(np.float32),cv2.INTER_LINEAR))
    return v[...,None]
def save(n,v,q):
    from PIL import Image
    v=cv2.resize(v.astype(np.float32),(640,512),interpolation=cv2.INTER_AREA); Image.fromarray((np.clip(v,0,1)*255+.5).astype(np.uint8)).save(f'{OUT}/{n}.webp',quality=q,method=6)
def job(j):
    e,az=j; t,u=np.radians(az),np.radians(e); l=np.array([np.sin(t)*np.cos(u),np.sin(u),np.cos(t)*np.cos(u)]); p=l*DIST
    f=(DIST**2/((X-p[0])**2+(Yv-p[1])**2+(Zm-p[2])**2))[...,None]; c=np.clip(one(az,e),0,None)*np.clip(f,.5,1.8)
    save(f'e{e}_a{az}',np.sqrt(np.clip(((c+A*.004)*a[...,None]+wall(l)*(1-a[...,None])+.0012)/FULL,0,1)),82)
if __name__=='__main__':
    J=[(e,az) for e,st in RINGS.items() for az in range(0,360,st)]+[(90,0)]
    if len(sys.argv)>3: J=[tuple(map(int,v.split(':'))) for v in sys.argv[3].split(',')]
    cv2.setNumThreads(1)
    with ThreadPoolExecutor(6) as x: list(x.map(job,J))
    save('m',np.dstack([1-a]*3),90); print('FINE',len(J))
