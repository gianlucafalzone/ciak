# Ritaglia dalla strada le foto della modella (busto.jpg, intera.jpg: fatte con l'AI dal proprietario) e ne stima la profondita'.
#   python ritaglia.py <cartella di lavoro>      poi foto.py
# Nella cartella di lavoro: umano.onnx (github.com/danielgatis/rembg, isnet-general-use.onnx), depth.onnx (huggingface.co/onnx-community/depth-anything-v2-small,
# onnx/model.onnx), face_landmark.tflite (tools/persona/esempi/LEGGIMI.md).
# Vuole numpy, opencv-python-headless, onnxruntime, pymatting, ai-edge-litert.
import sys
import numpy as np, cv2, onnxruntime as ort, os, subprocess
from pymatting import estimate_alpha_cf, estimate_foreground_ml
HERE=os.path.dirname(os.path.abspath(__file__)); PUNTI=os.path.join(HERE,'../../persona/esempi/punti.py'); bust,full=[cv2.imread(os.path.join(HERE,n+'.jpg')) for n in('busto','intera')]; os.chdir(sys.argv[1])
S=ort.InferenceSession('umano.onnx'); D=ort.InferenceSession('depth.onnx')
def mask(i):
    x=cv2.resize(i,(1024,1024),interpolation=cv2.INTER_AREA if i.shape[0]>1024 else cv2.INTER_CUBIC)[:,:,::-1].astype(np.float32); x=x/255-.5
    o=S.run(None,{S.get_inputs()[0].name:x.transpose(2,0,1)[None]})[0][0,0]; o=(o-o.min())/(o.max()-o.min()); return cv2.resize(o,(i.shape[1],i.shape[0]))
def depth(i):
    h,w=i.shape[:2]; k=840/max(h,w); s=(int(w*k)//14*14,int(h*k)//14*14); x=cv2.resize(i,s,interpolation=cv2.INTER_AREA)[:,:,::-1].astype(np.float32)/255; x=(x-[.485,.456,.406])/[.229,.224,.225]
    return cv2.resize(D.run(None,{D.get_inputs()[0].name:x.astype(np.float32).transpose(2,0,1)[None]})[0].squeeze(),(w,h),interpolation=cv2.INTER_CUBIC)
def pts(i,n,c,s):
    cv2.imwrite(n+'.png',i); subprocess.run([sys.executable,PUNTI,'face_landmark.tflite',n+'.png',str(c[0]),str(c[1]),str(s),n+'.npy'],check=True); return np.load(n+'.npy')
out=[]
for n,i,c,s in(('busto',bust,(427,290),280),('intera',full,(377,255),180)):
    P=pts(i,n,c,s); H,W=i.shape[:2]; m=mask(i); fc=(P[10,:2]+P[152,:2])/2; r=np.linalg.norm(P[10,:2]-P[152,:2])
    x0,x1,y0,y1=[int(v) for v in(max(0,fc[0]-r*1.15),min(W,fc[0]+r*1.15),max(0,fc[1]-r*1.25),fc[1]+r*1.25)]
    head=i[y0:y1,x0:x1]; k=3; hm=cv2.resize(mask(cv2.resize(head,None,fx=k,fy=k,interpolation=cv2.INTER_CUBIC)),(x1-x0,y1-y0),interpolation=cv2.INTER_AREA)
    w=np.clip((fc[1]+r*.75-np.arange(y0,y1))/(r*.2),0,1)[:,None]; m[y0:y1,x0:x1]=hm*w+m[y0:y1,x0:x1]*(1-w)
    e=cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(7,7)); tri=np.full((H,W),.5); tri[cv2.erode((m>.95).astype(np.uint8),e)>0]=1; tri[cv2.dilate((m>.04).astype(np.uint8),e)==0]=0
    im=i[:,:,::-1].astype(np.float64)/255; a=estimate_alpha_cf(im,tri); a=np.minimum(a,np.clip(m*1.5,0,1)); F=estimate_foreground_ml(im,a); np.savez(n+'.npz',a=a.astype(np.float32),m=m,F=F.astype(np.float32),d=depth(i),P=P)
    g=(F*a[...,None]+.42*(1-a[...,None]))[...,::-1]*255; out.append(cv2.resize(g.astype(np.uint8),(int(W*1100/H),1100))); out.append(cv2.resize(g[y0:y1,x0:x1].astype(np.uint8),(int((x1-x0)*1100/(y1-y0)),1100)))
    print(n,i.shape,fc,r)
cv2.imwrite('ritagli.jpg',np.hstack(out))
