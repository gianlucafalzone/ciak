# viso (wf) e occhio (we): dalle foto da vicino, messe dove il modello ha gli occhi
import sys,os; sys.path.insert(0,'../foto/lib'); sys.path.insert(0,'../foto')
import re; os.chdir('../foto'); src=open('avvicina.py').read().split("W,H=600,800")[0]; exec(src); os.chdir('../corpo')
from PIL import Image
P=I0[2]; el=(P[[33,133,159,145]].mean(0)+P[[33,133]].mean(0))/2; er=(P[[362,263,386,374]].mean(0)+P[[362,263]].mean(0))/2; mid=(el+er)/2; iri=(T3@[437,592,1])[:2]; mid=mid+np.array([0,(iri-er)[1]*.9]); k=np.linalg.norm(er-el)/.066   # px della figura intera per metro
an=np.arctan2(er[1]-el[1],er[0]-el[0]); print('px/m',k,'inclinazione',np.degrees(an))
def quadro(W,H,ppm,cx,cz): s=ppm/k; ca,sa=np.cos(-an)*s,np.sin(-an)*s; R=np.array([[ca,-sa],[sa,ca]]); q=np.array([W/2-cx*ppm,H/2+(cz-1.7107)*ppm]); return np.vstack([np.c_[R,q-R@mid],[0,0,1]])
def strato(o,F,a,T,A,W,H,w=None):
    B=(A@T)[:2]; s=np.hypot(B[0,0],B[1,0]); fl=cv2.INTER_LINEAR if s<1 else cv2.INTER_CUBIC
    if s<.75: F=G(F,.42/s); a=G(a,.42/s)
    x=np.clip(cv2.warpAffine(F,B,(W,H),flags=fl,borderMode=cv2.BORDER_REPLICATE),0,1); y=np.clip(cv2.warpAffine(a,B,(W,H),flags=fl),0,1); q=np.ones((H,W),np.float32) if w is None else cv2.warpAffine(w,B,(W,H),flags=cv2.INTER_LINEAR); q=q[...,None]
    return o*(1-q)+np.dstack([x*y[...,None],y])*q
def fa(nome,W,H,ppm,cx,cz,ql,occhio,out):
    A=quadro(W,H,ppm,cx,cz); o=np.zeros((H,W,4),np.float32); o=strato(o,I0[0],I0[1],np.eye(3),A,W,H); o=strato(o,I1[0],I1[1],T1,A,W,H,np.clip((1130-np.arange(1152))/60,0,1).astype(np.float32)[:,None]*np.ones((1,864),np.float32)); o=strato(o,I2[0],I2[1],T2,A,W,H,I2[3]*np.ones((1,W2),np.float32))
    if occhio: o=strato(o,e,np.ones((1152,864),np.float32),T3,A,W,H,w)
    mento=(A@np.r_[P[152],1])[1]; yy_=np.arange(H)[:,None]; b=o[...,3]; f=np.clip((yy_-mento+.026*ppm)/(.008*ppm),0,1); nb=np.clip((b-.06)/.94,0,1)*(1-f)+np.clip((b-.72)/.25,0,1)*f
    lu=(o[...,:3]@[.11,.59,.3])/np.maximum(b,1e-3); nb=nb*(1-((lu<.36)&(yy_>mento-.024*ppm)&(yy_<mento)&(np.abs(np.arange(W)[None]-(A@np.r_[P[152],1])[0])>.035*ppm)))
    if not occhio: o=np.dstack([o[...,:3]*(nb/np.maximum(b,1e-3))[...,None],nb]); lab_=cv2.connectedComponentsWithStats((nb>.02).astype(np.uint8)); big=1+np.argmax(lab_[2][1:,4]); o=o*(lab_[1]==big)[...,None]
    a=o[...,3]; ys=np.where(a.max(1)>.01)[0]; xs=np.where(a.max(0)>.01)[0]; y0,y1=max(0,ys[0]-1),min(H,ys[-1]+2); x0,x1=max(0,xs[0]-1),min(W,xs[-1]+2); q=o[y0:y1,x0:x1]; c=np.clip(q[...,:3]/np.maximum(q[...,3:],1e-3),0,1)[...,::-1]
    os.makedirs(f'{out}/{nome}',exist_ok=True); Image.fromarray((np.dstack([c,np.clip(q[...,3],0,1)])*255+.5).astype(np.uint8),'RGBA').save(f'{out}/{nome}/stand_e0_a0.webp',quality=ql,method=6)
    l=f'stand 0 0 {x0} {y0} {x1-x0} {y1-y0} {W/2-cx*ppm:.1f} {H/2+cz*ppm:.1f}\n'; open(f'{out}/{nome}.0.part','w').write(l); print(nome,l.strip(),'occhio nel quadro',A@T3@[437,592,1])
out=sys.argv[1]; xo=(quadro(1000,1000,1000,0,1.7107)@(np.r_[eye0:=(T3@[437,592,1])[:2],1]))[0]/1000-.5; zo=1.7107-((quadro(1000,1000,1000,0,1.7107)@np.r_[eye0,1])[1]/1000-.5); print('occhio x,z',xo,zo)
fa('wf',2400,2400,4000,0,1.6,85,False,out); fa('we',1600,1000,16000,float(xo),1.7107,88,True,out)
