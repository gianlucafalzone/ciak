import sys; sys.path.insert(0,'../foto/lib')
import numpy as np, cv2, onnxruntime as ort, os
from concurrent.futures import ThreadPoolExecutor
from pymatting import estimate_alpha_cf, estimate_foreground_ml
S=ort.InferenceSession('../foto/mod/umano.onnx')
def mask(i):
    h,w=i.shape[:2]; n=max(h,w); q=cv2.copyMakeBorder(i,0,n-h,0,n-w,cv2.BORDER_REPLICATE); x=cv2.resize(q,(1024,1024),interpolation=cv2.INTER_CUBIC)[:,:,::-1].astype(np.float32)/255-.5
    o=S.run(None,{S.get_inputs()[0].name:x.transpose(2,0,1)[None]})[0][0,0]; o=(o-o.min())/(o.max()-o.min()); return cv2.resize(o,(n,n))[:h,:w]
J={}
for n in [int(sys.argv[1])]:
    i=cv2.imread(f'src/{n}.jpg'); print(n,i.shape)
    m2=i.shape[1]//2; J[f'{n}s'],J[f'{n}d']=(i[:,:668],i[:,678:]) if i.shape[1]>i.shape[0] else (i[:,:m2],i[:,m2:])
def go(kv):
    k,i=kv; m=mask(i); e=cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(5,5)); t=np.full(m.shape,.5); t[cv2.erode((m>.95).astype(np.uint8),e)>0]=1; t[cv2.dilate((m>.05).astype(np.uint8),e)==0]=0
    im=i[:,:,::-1].astype(np.float64)/255; a=np.minimum(estimate_alpha_cf(im,t),np.clip(m*1.5,0,1)); F=estimate_foreground_ml(im,a); np.savez(f'v{k}.npz',a=a.astype(np.float32),F=F.astype(np.float32),m=m)
    ys,xs=np.where(a>.5); print(k,i.shape,xs.min(),xs.max(),ys.min(),ys.max()); g=((F*a[...,None]+.5*(1-a[...,None]))[...,::-1]*255).astype(np.uint8)[ys.min()-5:ys.max()+6]; return cv2.resize(g,(int(g.shape[1]*800/g.shape[0]),800))
K=list(J); R=[go((k,J[k])) for k in K]
c=[r[:,max(0,r.shape[1]//2-190):r.shape[1]//2+190] for r in R]; cv2.imwrite('w'+sys.argv[1]+'.jpg',np.hstack(R)); print(K)
