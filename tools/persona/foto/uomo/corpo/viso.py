# di fronte, dalle foto: r (figura intera), f (viso), e (occhio), tutte nella stessa misura
import sys,os; sys.path.insert(0,'../foto/lib'); os.chdir('../uomo'); exec(open('avv.py').read().split("W,H=600,800; N=90")[0]); os.chdir('../ucorpo')
from PIL import Image
out=sys.argv[1]; PXM=559.; P=I0[2]; iri=(T4@[572,437,1])[:2]; s_=[np.hypot(T[0,0],T[1,0]) for T in(T1,T2,T3,T4)]; print('scale',s_,'iride',iri,'occhi',P[[33,133,362,263]].round(1)); x0=iri[0]-.029*PXM; y0=iri[1]
def quadro(W,H,ppm,cx,cz): s=ppm/PXM; return np.array([[s,0,W/2-(cx*PXM+x0)*s],[0,s,H/2+(cz-1.7107)*ppm-y0*s],[0,0,1.]])
def strato(o,F,a,T,A,W,H,w=None):
    B=(A@T)[:2]; s=np.hypot(B[0,0],B[1,0]); fl=cv2.INTER_LINEAR if s<1 else cv2.INTER_CUBIC
    if s<.75: F=G(F,.42/s); a=G(a,.42/s)
    x=np.clip(cv2.warpAffine(F,B,(W,H),flags=fl,borderMode=cv2.BORDER_REPLICATE),0,1); y=np.clip(cv2.warpAffine(a,B,(W,H),flags=fl),0,1); q=np.ones((H,W),np.float32) if w is None else cv2.warpAffine(w,B,(W,H),flags=cv2.INTER_LINEAR); q=q[...,None]; return o*(1-q)+np.dstack([x*y[...,None],y])*q
def fa(nome,W,H,ppm,cx,cz,ql,liv,ay=None):
    A=quadro(W,H,ppm,cx,cz); o=np.zeros((H,W,4),np.float32); U=lambda h,w:np.ones((h,w),np.float32)
    o=strato(o,I0[0],I0[1],np.eye(3),A,W,H); o=strato(o,I1[0],I1[1],T1,A,W,H,np.clip((1130-np.arange(1152))/130,0,1).astype(np.float32)[:,None]*U(1,864))
    if liv>0: o=strato(o,I2[0],I2[1],T2,A,W,H,w2)
    if liv>1: o=strato(o,e3,U(1152,864),T3,A,W,H,w3); o=strato(o,e4,U(864,1152),T4,A,W,H,w4)
    if liv>1: al=o[...,3:]; c=np.clip(o[...,:3]/np.maximum(al,.02),0,1); bu=cv2.dilate((al[...,0]<.6).astype(np.uint8),EL(9)); c=cv2.inpaint((c*255).astype(np.uint8),bu,5,cv2.INPAINT_TELEA).astype(np.float32)/255; o=np.dstack([c,np.ones((H,W),np.float32)])
    b=o[...,3]; men=(A@np.r_[P[152],1])[1]; k_=np.clip((np.arange(H)[:,None]-men)/(.02*ppm),0,1); nb=np.clip((b-.06)/.90,0,1)*(1-k_)+np.clip((b-.45)/.45,0,1)*k_; 
    if liv<2: o=np.dstack([o[...,:3]*(nb/np.maximum(b,1e-3))[...,None],nb]); l_=cv2.connectedComponentsWithStats((nb>.02).astype(np.uint8)); o=o*(l_[1]==1+np.argmax(l_[2][1:,4]))[...,None]
    a=o[...,3]; ys=np.where(a.max(1)>.01)[0]; xs=np.where(a.max(0)>.01)[0]; y0_,y1=max(0,ys[0]-1),min(H,ys[-1]+2); x0_,x1=max(0,xs[0]-1),min(W,xs[-1]+2); q=o[y0_:y1,x0_:x1]; c=np.clip(q[...,:3]/np.maximum(q[...,3:],1e-3),0,1)[...,::-1]
    os.makedirs(f'{out}/{nome}',exist_ok=True); im=(np.dstack([c,np.clip(q[...,3],0,1)])*255+.5).astype(np.uint8); (Image.fromarray(im[...,:3],'RGB') if liv>1 else Image.fromarray(im,'RGBA')).save(f'{out}/{nome}/stand_e0_a0.webp',quality=ql,method=6)
    top=1.7107+(H/2-(H/2+(cz-1.7107)*ppm))/ppm; z=1.7107+((H/2+(cz-1.7107)*ppm)-y0_)/ppm; l=f'stand 0 0 {x0_} {y0_} {x1-x0_} {y1-y0_} {W/2-cx*ppm:.1f} {H/2+cz*ppm:.1f}'; open(f'{out}/{nome}.txt','w').write(f'SET {nome} {W} {H} {ppm:.4f} {z:.4f}\n{l}\n'); print(nome,l,round(z,4))
fa('r',1440,1800,1800/2.3,0,(1692-900)/(1800/2.3),85,1); fa('f',2400,2400,4000,0,1.6,85,1); fa('e',1600,1000,16000,.029,1.7107,88,2)
S=[]
for n in 'rfe':
    i=Image.open(f'{out}/{n}/stand_e0_a0.webp').convert('RGBA'); c=Image.new('RGBA',i.size,(150,150,150,255)); c.alpha_composite(i); c=c.convert('RGB'); S.append(c.resize((int(c.width*800/c.height),800)))
C=Image.new('RGB',(sum(i.width for i in S),800)); x=0
for i in S: C.paste(i,(x,0)); x+=i.width
C.save('p8.jpg')
