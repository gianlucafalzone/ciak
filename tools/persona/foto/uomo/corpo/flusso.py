# i colori medi e il flusso ottico che porta ogni foto a combaciare col modello -> flusso.pkl
from resa import *
from scipy.sparse import coo_matrix
from scipy.spatial import cKDTree
import pickle,time
def prendi(I,x,y,m=cv2.INTER_LINEAR):
    n=len(x); N_=-(-n//512)*512; q=[np.resize(v,N_).reshape(-1,512).astype('f4') for v in(x,y)]; r=cv2.remap(I,q[0],q[1],m); return r.reshape(N_,*r.shape[2:])[:n]
def grafo(T,n): e=np.r_[T[:,[0,1]],T[:,[1,2]],T[:,[2,0]]]; e=np.r_[e,e[:,::-1]]; A=coo_matrix((np.ones(len(e)),(e[:,0],e[:,1])),(n,n)).tocsr(); A.data[:]=1; return A,np.maximum(np.asarray(A.sum(1)).ravel(),1)
GR={o:grafo(Q[o+'_t'],len(Q[o+'_v'])) for o in PARTI}; DP=[]
for k in KK:
    h,w=foto(k)[1].shape; t=Tela(w,h,0); t.start((99,)*4); [flat(t,clip(u,w,h),np.repeat(u[:,2:],4,1),Q[o+'_t']) for o in PARTI for u in [view(V[k+'_c'],pose_k(k,o))]]; DP.append(t.read()[...,0])
FB=[cv2.GaussianBlur(foto(k)[0],(0,0),1.) for k in KK]
def medi(flow):
    out={}; LL={}
    for o in PARTI:
        n=len(Q[o+'_v']); C=np.zeros((n,3)); S=np.zeros(n); L=[]
        for i,k in enumerate(KK):
            p=pose_k(k,o); c=V[k+'_c']; u=view(c,p); g=normals(p,Q[o+'_t'])@[np.sin(c[0]),-np.cos(c[0]),0]; h,w=foto(k)[1].shape; x,y=u[:,0],u[:,1]; dd=prendi(DP[i],x,y,cv2.INTER_NEAREST)
            if flow: f=prendi(flow[i],x,y); x,y=x+f[:,0],y+f[:,1]
            col=prendi(FB[i],x,y); al=prendi(foto(k)[1],x,y); q=(g>.25)*np.clip(g,0,1)**2*(al>.95)*(u[:,2]<dd+(.03 if o=='capelli' else .015))*(x>2)*(x<w-3)*(y>2)*(y<h-3); rb=col[:,0]-col[:,2]
            if o in STOFFA: q=q*(rb<.10)
            if o=='pelle': q=q*np.where(MANI,rb>.17,np.where(Q['pelle_v'][:,2]<1.6,rb>.12,1))*np.where(SIN,0,1)
            if o=='capelli': q=q*(col@[.3,.59,.11]<.5)
            if o in('pelle','capelli') and k[:2]=='35': q=q*np.where(MANI,1,.02) if o=='pelle' else q*.02
            L.append((q,col)); C+=q[:,None]*col; S+=q
        ok=S>.05; c=C/np.maximum(S,1e-6)[:,None]; A,d=GR[o]
        if o=='pelle':          # la mano sinistra e' quella destra allo specchio
            v=Q['pelle_v']; sr=np.where(MANI&~SIN&ok)[0]; print('mano: punti visti',len(sr)); l_=c[sr]@[.3,.59,.11]; md=np.median(c[sr][l_>np.percentile(l_,45)],0)*.97
            for z_ in(MANI&~SIN&~ok,SIN): q_=v[z_]*np.where(SIN[z_][:,None],[-1,1,1],[1,1,1]); dd_,j=cKDTree(v[sr]).query(q_); c[z_]=np.where((dd_<.010)[:,None],c[sr][j],md); ok=ok|z_
            sh=np.clip((v[:,2]-.80)/.05,0,1); 
        if o in STOFFA:         # dove nessuna foto arriva: il tono medio della stoffa vista
            md=np.array({'scarpe':(.075,.072,.075),'pantaloni':(.080,.080,.090),'maglia':(.055,.055,.070),'giacca':(.131,.131,.137),'falda':(.131,.131,.137)}[o])
            out[o+'_md']=md; c=np.tile(md/.95,(n,1)); 
        else:
            m=ok.astype(float); c0=np.where(ok[:,None],c,0); c=c0.copy()
            for _ in range(300): m2=A@m; c2=A@(c*m[:,None])/np.maximum(m2,1e-9)[:,None]; c=np.where(ok[:,None],c0,c2); m=np.where(ok,1,np.minimum(m2,1))
            c[m<=0]=BASE[o]
            for _ in range(2): c=.5*c+.5*(A@c)/d[:,None]
            if o=='pelle':
                c1=c.copy()
                for _ in range(8): c1=.5*c1+.5*(A@c1)/d[:,None]
                c=np.where(MANI[:,None],c1,c)
        out[o]=c.astype('f4'); LL[o]=(L,S)
    return out,LL
TONO={'scarpe':(.09,.088,.09),'pantaloni':(.085,.085,.095),'maglia':(.06,.06,.072),'giacca':(.150,.150,.156),'falda':(.15,.15,.156)}
def guadagni(LL,flow):               # ogni foto riportata al tono medio: niente strisce dove due foto si incontrano
    R={o:[] for o in PARTI}; G=[]
    for o in PARTI:
        A,d=GR[o]; L,S=LL[o]; sm=[]; np_={'pelle':60,'capelli':20}.get(o,50)
        for q,col in L:
            a=np.log(np.clip(col,.02,1))*q[:,None]; b_=q.copy()
            for _ in range(np_): a=.5*a+.5*(A@a)/d[:,None]; b_=.5*b_+.5*(A@b_)/d
            sm.append((a/np.maximum(b_,1e-7)[:,None],b_))
        W_=sum(b_ for _,b_ in sm); m=sum(a*b_[:,None] for a,b_ in sm)/np.maximum(W_,1e-7)[:,None]
        if o in STOFFA: md=np.array(TONO[o])[None]*np.ones((len(m),1)); md[aperto(Q[o+'_v'])&(o=='giacca')]=(.06,.06,.072); m=.2*m+.8*np.log(md)
        for a,b_ in sm: R[o].append(np.where((b_>1e-4)[:,None],np.exp((lambda q:(.0 if o in STOFFA else .45)*q+(1. if o in STOFFA else .55)*q.mean(1,keepdims=True))(np.clip(m-a,-.8,1.2))),1.))
    for i,k in enumerate(KK):
        h,w=foto(k)[1].shape; t=Tela(w,h,0); t.start((1,1,1,0)); [flat(t,clip(view(V[k+'_c'],pose_k(k,o)),w,h),np.c_[R[o][i],np.ones(len(R[o][i]))],Q[o+'_t']) for o in PARTI]; gg=cv2.GaussianBlur(t.read(),(0,0),2.).astype('f4')
        # la stoffa: il tono a grandi macchie lo decide il modello, dalla foto restano pieghe, cuciture e risvolti
        t.start((0,)*4)
        for o in PARTI:
            c=np.tile(np.array(TONO.get(o,(0,0,0)),'f4'),(len(Q[o+'_v']),1))
            if o=='giacca': c[aperto(Q[o+'_v'])]=TONO['maglia']
            flat(t,clip(view(V[k+'_c'],pose_k(k,o)),w,h),np.c_[c,np.full(len(c),float(o in STOFFA))],Q[o+'_t'])
        ref=t.read(); F,a=foto(k); yy,xx=np.mgrid[0:h,0:w].astype('f4'); W1=lambda I:cv2.remap(I,xx+flow[i][...,0],yy+flow[i][...,1],cv2.INTER_LINEAR); fo=W1(F)@np.array([.3,.59,.11],'f4'); rb=W1(F)[...,0]-W1(F)[...,2]; m=(ref[...,3]>.9)*(W1(a)>.95)*(rb<.10); sg=13*float(V[k+'_c'][4]/V[k+'_c'][3]/850.); bl=lambda I:cv2.GaussianBlur((I*m).astype('f4'),(0,0),sg)
        q=np.clip((bl(ref[...,:3]@np.array([.3,.59,.11],'f4'))+.002*bl(np.ones_like(fo)))/(bl(fo)+.012*bl(np.ones_like(fo))+1e-6),.35,3.); ms=cv2.GaussianBlur((ref[...,3]>.5).astype('f4'),(0,0),1.)[...,None]; q=np.where(bl(np.ones_like(fo))>.05,q,1.)[...,None]
        q=q*1.04; gg[...,:3]=gg[...,:3]*(1-ms)+q*ms; G.append(gg.astype('f4'))
    return G
def fl_(r,g,fin):
    A,B=[(np.clip(x,0,1)*255).astype(np.uint8) for x in(r,g)]; d=cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_MEDIUM); d.setFinestScale(fin); d.setPatchSize(12); d.setPatchStride(4); d.setVariationalRefinementIterations(8); d.setVariationalRefinementAlpha(40.)
    return np.median(np.stack([d.calc(cv2.cvtColor(A,cv2.COLOR_BGR2GRAY),cv2.cvtColor(B,cv2.COLOR_BGR2GRAY),None)]+[d.calc(A[...,j],B[...,j],None) for j in(0,2)]),0)
if __name__=='__main__':
    ga=lambda x:np.clip(x,0,1)**.6; bg=np.array([.55,.75,.95],'f4'); FLW=[]; t0=time.time(); GI=3
    for giro in range(GI):
        B,LL=medi(FLW or None); PR=FLW; FLW=[]; er=[]
        for i,k in enumerate(KK):
            F,a=foto(k); h,w=a.shape; f0=float(V[k+'_c'][4]/V[k+'_c'][3]/850.); t=Tela(w,h); t.start((*bg,1))
            for o in PARTI:
                p=pose_k(k,o); c=B[o] if giro or o!='pelle' else np.where((Q['pelle_v'][:,2]<9)[:,None],B[o],0)
                
                if o in STOFFA: c=np.tile(np.array(TONO[o],'f4'),(len(p),1)); c[aperto(Q[o+'_v'])&(o=='giacca')]=TONO['maglia']
                flat(t,clip(view(V[k+'_c'],p),w,h),np.c_[c,np.ones(len(p))],Q[o+'_t'])
            r=ga(t.read()[...,:3]); t.start((0,)*4); [flat(t,clip(view(V[k+'_c'],pose_k(k,o)),w,h),np.full((len(Q[o+'_v']),4),1. if o in STOFFA else 0.),Q[o+'_t']) for o in PARTI]; ms=cv2.GaussianBlur(cv2.erode(t.read()[...,0],np.ones((5,5))),(0,0),8*f0)[...,None]; g=ga(cv2.bilateralFilter(F,7,.1,5)*a[...,None]+bg*(1-a[...,None])); lab=cv2.GaussianBlur(g,(0,0),1.5*f0); fl=PR[i].copy() if PR else np.zeros((h,w,2),'f4'); yy,xx=np.mgrid[0:h,0:w].astype('f4')
            for sc,sm in(((4,11),(3,8)),((3,8),(2,6)),((2,6),))[giro]:
                gw=cv2.remap(lab,xx+fl[...,0],yy+fl[...,1],cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); f=np.clip(fl_(cv2.GaussianBlur(r,(0,0),1.5*f0),gw,sc-1),-16*f0,16*f0); 
                if k[:2] not in('24','35'): f=f*np.clip((h-1-yy)/60,0,1)[...,None]
                q_=(fl+f*((1-ms) if giro else 1)).astype('f4'); sl=50*f0; lar=cv2.GaussianBlur(q_*ms,(0,0),sl)/np.maximum(cv2.GaussianBlur(ms,(0,0),sl),.02)[...,None]; lar=lar if not giro else fl; fl=(cv2.GaussianBlur(q_,(0,0),float(sm*f0))*(1-ms)+lar*ms).astype('f4')
            gw=cv2.remap(g,xx+fl[...,0],yy+fl[...,1],cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); er.append((k,round(float(np.abs(r-lab).mean()),3),round(float(np.abs(r-gw).mean()),3))); FLW.append(fl)
        print(giro,er,round(time.time()-t0),flush=True)
    B,LL=medi(FLW); print({o:B.get(o+'_md') for o in STOFFA}); pickle.dump((FLW,B,guadagni(LL,FLW)),open('flusso.pkl','wb')); print(time.time()-t0)
