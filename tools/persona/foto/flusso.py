# porta ogni foto a combaciare col modello: flusso ottico fra il modello colorato e la foto
from colori import *
import colori
import pickle
COL={'pelle':(.76,.55,.43),'scarpe':(.80,.78,.76),'vestito':(.30,.08,.13),'capelli':(.28,.19,.13),'occhi':(.6,.55,.5)}; FLW=[]; S=[]
def comp(F,a): return F*a[...,None]+np.array([.45,.55,.62],np.float32)*(1-a[...,None])
def flusso(r,g,fin):
    A,B=[(np.clip(x,0,1)*255).astype(np.uint8) for x in(r,g)]; out=np.zeros((*A.shape[:2],2),np.float32)
    d=cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_MEDIUM); d.setFinestScale(fin); d.setPatchSize(12); d.setPatchStride(4); d.setVariationalRefinementIterations(8); d.setVariationalRefinementAlpha(40.)
    f=np.stack([d.calc(cv2.cvtColor(A,c),cv2.cvtColor(B,c),None) for c in(cv2.COLOR_BGR2GRAY,)]+[d.calc(A[...,j],B[...,j],None) for j in(0,1,2)]); return np.median(f,0)
for giro in range(3):
  colori.PESO=6. if giro else 1.; B=medi(FLW or None); PR=FLW; FLW=[]
  for i,k in enumerate(KK):
    F,a=foto(k); h,w=a.shape; t=Tela(w,h); t.start((.45,.55,.62,1)); f0=w/668
    for o in COL:
        p=skin(Q[o+'_v'],Q[o+'_w'],V[k+'_G']); flat(t,clip(view(V[k+'_c'],p),w,h),np.c_[B[o],np.ones(len(p))],Q[o+'_t'])
    r=t.read()[...,:3]; g=comp(cv2.bilateralFilter(F,9,.12,6),a); lab=cv2.GaussianBlur(g,(0,0),1.5*f0); fl=PR[i].copy() if PR else np.zeros((h,w,2),np.float32); yy,xx=np.mgrid[0:h,0:w].astype(np.float32)
    # due giri, sempre piu' fini, ognuno riparte da quello prima
    if giro==0:                      # prima di tutto lo spostamento intero che la fa combaciare meglio
        q=lambda x:cv2.resize(x,(w//4*668//w,h//4*668//w),interpolation=cv2.INTER_AREA); a_,b_=q(r),q(lab); best=min((np.abs(a_[12:-12,12:-12]-np.roll(b_,(-dy,-dx),(0,1))[12:-12,12:-12]).mean(),dx,dy) for dx in range(-6,7) for dy in range(-4,5)); fl[...,0]+=best[1]*4*f0; fl[...,1]+=best[2]*4*f0; print(k,'sposta',best[1:])
    for sc,sm in(((4,9),(3,7)),((3,7),(2,5)),((2,5),(2,3.5)))[giro]:
        if i==0: sm=11 if giro==0 else 14; sc+=1
        gw=cv2.remap(lab,xx+fl[...,0],yy+fl[...,1],cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); f=flusso(cv2.GaussianBlur(r,(0,0),1.5*f0),gw,sc-1); f=np.clip(f,-9*f0,9*f0); fl=cv2.GaussianBlur(fl+f,(0,0),sm*f0)
    FLW.append(fl); gw=cv2.remap(g,xx+fl[...,0],yy+fl[...,1],cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); e0=np.abs(r-lab).mean(); e1=np.abs(r-gw).mean(); print(k,'differenza',e0.round(4),'->',e1.round(4),'spostamento max px',np.abs(fl).max().round(1))
colori.PESO=1.; OUT=medi(FLW); GU=guadagni(FLW,OUT); OUT={k:v for k,v in OUT.items() if not k.endswith('_L')}; pickle.dump((FLW,OUT,GU),open('flusso.pkl','wb'))
