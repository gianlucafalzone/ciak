import sys; sys.path[:0]=['../b1/libpunti']
import numpy as np, cv2
from ai_edge_litert.interpreter import Interpreter
it=Interpreter(model_path='../corpo/tfl/pose_landmark_full.tflite'); it.allocate_tensors(); I=it.get_input_details()[0]; O=it.get_output_details()
VK=['24','32','25s','26s','26d','27s','27d','28s','28d','29s','29d','35s','35d','37s','37d']; R={}; S=[]
for k in VK:
    z=np.load('../uomo/'+{'24':'intera','32':'busto'}.get(k,'v'+k)+'.npz'); a=z['a']; ys,xs=np.where(a>.5); full=k in('24','35s','35d')
    c=np.array([(xs.min()+xs.max())/2,(ys.min()+ys.max())/2]); s=(ys.max()-ys.min())*1.2
    if not full: h=(ys.max()-ys.min()); c[1]=ys.min()+h*.5+ (0 if k!='32' else 0); s=max(h*1.2,(xs.max()-xs.min())*1.1)
    bg=((z['F']*a[...,None]+.55*(1-a[...,None]))[...,::-1]*255).astype(np.uint8)
    M=np.array([[256/s,0,128-c[0]*256/s],[0,256/s,128-c[1]*256/s]]); x=cv2.warpAffine(bg,M,(256,256),flags=cv2.INTER_AREA,borderValue=(140,)*3); it.set_tensor(I['index'],(x[...,::-1].astype(np.float32)/255)[None]); it.invoke(); T={tuple(o['shape']):it.get_tensor(o['index']) for o in O}
    p=T[(1,195)].reshape(39,5); w=T[(1,117)].reshape(39,3)[:33]; q=np.c_[(p[:,0]-M[0,2])/M[0,0],(p[:,1]-M[1,2])/M[1,1],1/(1+np.exp(-p[:,3]))][:33]; q[(q[:,1]>a.shape[0])|(q[:,0]<0)|(q[:,0]>a.shape[1]),2]=0; R[k]=q; R[k+'_box']=np.array([xs.min(),xs.max(),ys.min(),ys.max()])
    sh=w[11]-w[12]; hp=w[23]-w[24]; hd=w[7]-w[8]; print(k,a.shape,'giro spalle',*[round(np.degrees(np.arctan2(t[2],t[0]))) for t in(sh,hp,hd)],q[[0,11,12,13,14,15,16,23],2].round(1))
    v=bg.copy()
    for a_,b_ in((11,13),(13,15),(12,14),(14,16),(11,12),(23,24),(11,23),(12,24),(23,25),(25,27),(24,26),(26,28),(7,2),(2,0),(0,5),(5,8),(27,31),(28,32)): cv2.line(v,tuple(int(t) for t in q[a_,:2]),tuple(int(t) for t in q[b_,:2]),(0,255,0) if a_%2 else (0,160,255),2)
    v=v[ys.min():ys.max(),xs.min():xs.max()]; v=cv2.resize(v,(int(v.shape[1]*500/v.shape[0]),500)); S.append(v)
np.savez('punti2d.npz',**R); a=np.hstack(S[:8]); b=np.hstack(S[8:]); w=max(a.shape[1],b.shape[1]); cv2.imwrite('p1.jpg',np.vstack([cv2.copyMakeBorder(x,0,0,0,w-x.shape[1],0) for x in(a,b)]))
