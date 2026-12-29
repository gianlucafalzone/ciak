# la foto intera di fronte, grande il doppio, con dentro il mezzo busto che e' piu' nitido -> fronte2.npz
from comune import *
a,b=[np.load(f'../uomo/{n}.npz') for n in('intera','busto')]; H,W=a['a'].shape; B=2
M,_=cv2.estimateAffinePartial2D(b['P'][:,:2].astype('f4'),(a['P'][:,:2]*B).astype('f4'),method=cv2.LMEDS); print('scala',np.hypot(*M[0,:2]))
F=cv2.resize(a['F'],(W*B,H*B),interpolation=cv2.INTER_CUBIC); A=cv2.resize(a['a'],(W*B,H*B),interpolation=cv2.INTER_CUBIC).clip(0,1); wp=lambda x,v:cv2.warpAffine(x,M,(W*B,H*B),flags=cv2.INTER_CUBIC,borderMode=cv2.BORDER_CONSTANT,borderValue=v)
Fb,Ab=wp(b['F'],(0,0,0)),wp(b['a'],0).clip(0,1); h=b['a'].shape[0]; yb=(M@[W/2,h-70,1])[1]; yy,xx=np.mgrid[0:H*B,0:W*B].astype('f4'); w=np.clip((yb-yy)/70,0,1); w=w*w*(3-2*w)
c=lambda F,A:(np.clip(F*A[...,None]+.5*(1-A[...,None]),0,1)*255).astype(np.uint8)
d=cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_MEDIUM); d.setFinestScale(3); g=lambda x:cv2.GaussianBlur(cv2.cvtColor(x,cv2.COLOR_RGB2GRAY),(0,0),2.5); f=d.calc(g(c(F,A)),g(c(Fb,Ab)),None); f=np.clip(cv2.GaussianBlur(f,(0,0),14),-30,30); k=np.clip((yy-yb+760)/300,0,1)[...,None]; f=(f*k).astype("f4")   # il viso resta quello del mezzo busto
r=lambda x:cv2.remap(x,xx+f[...,0],yy+f[...,1],cv2.INTER_CUBIC); Fb,Ab=r(Fb),r(Ab).clip(0,1)
lo=lambda F,A:cv2.GaussianBlur(F*A[...,None],(0,0),40)/np.maximum(cv2.GaussianBlur(A,(0,0),40),.02)[...,None]
Fb=Fb*np.clip(lo(F,A)/np.maximum(lo(Fb,Ab),.02),.75,1.3)**.8
z=np.load('../uomo/intera.npz'); m=cv2.morphologyEx((A>.6).astype(np.uint8),cv2.MORPH_OPEN,np.ones((23,23))); A=A*cv2.GaussianBlur(cv2.dilate(m,np.ones((41,41))).astype('f4'),(0,0),3)
Ab=Ab*cv2.GaussianBlur(cv2.dilate(cv2.morphologyEx((Ab>.6).astype(np.uint8),cv2.MORPH_OPEN,np.ones((23,23))),np.ones((41,41))).astype('f4'),(0,0),3); Ab=np.where(yy>yb,A,Ab)
np.savez('fronte2.npz',F=np.clip(F*(1-w[...,None])+Fb*w[...,None],0,1).astype('f4'),a=(A*(1-w)+Ab*w).astype('f4')); x=c(np.load('fronte2.npz')['F'],np.load('fronte2.npz')['a'])[180:2260,400:1300,::-1]; cv2.imwrite('p6.jpg',cv2.resize(x,None,fx=.6,fy=.6,interpolation=cv2.INTER_AREA))
