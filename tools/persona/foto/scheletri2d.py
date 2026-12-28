# i 33 punti del corpo (MediaPipe) su ogni foto intera
import sys,os; sys.path[:0]=['../b1/libpunti']
import numpy as np, cv2
from ai_edge_litert.interpreter import Interpreter
it=Interpreter(model_path='tfl/pose_landmark_full.tflite'); it.allocate_tensors(); I=it.get_input_details()[0]; O=it.get_output_details(); print(I['shape'],[(o['name'],o['shape']) for o in O])
R={}; S=[]
def img(k):
    if k=='14': return cv2.imread('../foto/src/14.jpg')
    if k=='16': return cv2.imread('../foto/src/16.jpg')
    i=cv2.imread(f'../foto/src/{k[:2]}.jpg'); return i[:,:668] if k[2]=='s' else i[:,678:]
for k in ['14','16','17s','17d','18s','18d','19s','19d','20s','20d','21s','21d']:
    i=img(k); z=np.load('../foto/'+('intera' if k=='14' else 'v'+k)+'.npz'); a=z['a']; ys,xs=np.where(a>.5); c=np.array([(xs.min()+xs.max())/2,(ys.min()+ys.max())/2]); s=(ys.max()-ys.min())*1.2
    bg=(z['F']*a[...,None]+.55*(1-a[...,None]))[...,::-1]*255
    for r in range(2):
        M=np.array([[256/s,0,128-c[0]*256/s],[0,256/s,128-c[1]*256/s]]); x=cv2.warpAffine(bg.astype(np.uint8),M,(256,256),flags=cv2.INTER_AREA,borderValue=(140,140,140)); it.set_tensor(I['index'],(x[...,::-1].astype(np.float32)/255)[None]); it.invoke(); T={tuple(o['shape']):it.get_tensor(o['index']) for o in O}
    p=T[(1,195)].reshape(39,5); w=T[(1,117)].reshape(39,3)[:33]; q=np.c_[(p[:,0]-M[0,2])/M[0,0],(p[:,1]-M[1,2])/M[1,1],1/(1+np.exp(-p[:,3]))][:33]; R[k]=q; R[k+'_w']=w; R[k+'_box']=np.array([xs.min(),xs.max(),ys.min(),ys.max()])
    hip=w[23]-w[24]; sh=w[11]-w[12]; print(k,'giro anche',round(np.degrees(np.arctan2(hip[2],hip[0]))),'spalle',round(np.degrees(np.arctan2(sh[2],sh[0]))),'box',R[k+'_box'])
    v=bg.astype(np.uint8).copy()
    for a_,b_ in((11,13),(13,15),(12,14),(14,16),(11,12),(23,24),(11,23),(12,24),(23,25),(25,27),(24,26),(26,28),(27,31),(28,32),(27,29),(28,30)): cv2.line(v,tuple(int(t) for t in q[a_,:2]),tuple(int(t) for t in q[b_,:2]),(0,255,0) if a_%2 else (0,160,255),2)
    x0=int(c[0]); h=ys.max()-ys.min(); v=v[ys.min():ys.max(),max(0,x0-h//4):x0+h//4]; S.append(cv2.resize(v,(int(v.shape[1]*600/v.shape[0]),600)))
np.savez('punti2d.npz',**R); cv2.imwrite('p1.jpg',np.hstack(S))
