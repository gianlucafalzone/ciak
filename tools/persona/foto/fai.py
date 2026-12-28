# tutte le immagini della donna per i movimenti: fai.py <cartella uscita> <gruppo> <qualita'> <i> <n>
# posizioni, lati e misure sono quelli dell'indice che c'e' gia' (<gruppo>.txt); scrive le immagini e un pezzo di indice
import sys,os
from prova import *
from PIL import Image
CASA=os.environ['PERSONA']; out,g,ql,i,n=sys.argv[1],sys.argv[2],int(sys.argv[3]),int(sys.argv[4]),int(sys.argv[5])
R=[l.split() for l in open(f'{CASA}/{g}.txt')]; W,H=int(R[0][2]),int(R[0][3]); PPM=H/2.3; W2=2 if H<1000 else 1; os.makedirs(f'{out}/{g}',exist_ok=True); o=open(f'{out}/{g}.{i}.part','w')
t=Tela(W*W2,H*W2); G0=np.linalg.inv(ST)
for pose,el,az in sorted(tuple(r[:3]) for r in R[1:])[i::n]:
    e=min(float(el),89.9); ay=H*(1-(.06+.44*np.sin(np.radians(float(el)))**2)); G=mats(pose)@G0; M.G=G; M.soffio=soffio(pose); d,uv=gira(float(az),e,PPM*W2,W*W2,H*W2,W/2*W2,ay*W2); t.start((0,0,0,0)); M.draw(t,G,uv,d); r=np.clip(t.read(),0,1)
    if W2>1: r=cv2.resize(r,(W,H),interpolation=cv2.INTER_AREA)
    a=r[...,3]; ys=np.where(a.max(1)>.01)[0]; xs=np.where(a.max(0)>.01)[0]; y0,y1=max(0,ys[0]-1),min(H,ys[-1]+2); x0,x1=max(0,xs[0]-1),min(W,xs[-1]+2); q=r[y0:y1,x0:x1]; c=q[...,:3]/np.maximum(q[...,3:],1e-3)
    if H<1000: c=np.clip(c+.35*(c-cv2.GaussianBlur(c,(0,0),1.)),0,1)*(q[...,3:]>0)       # piccola: un filo piu' nitida
    Image.fromarray((np.dstack([np.clip(c,0,1),q[...,3]])*255+.5).astype(np.uint8),'RGBA').save(f'{out}/{g}/{pose}_e{el}_a{az}.webp',quality=ql,method=6)
    o.write(f'{pose} {el} {az} {x0} {y0} {x1-x0} {y1-y0} {W/2:.1f} {ay:.1f}\n')
o.close(); print(g,i,'fatto')
