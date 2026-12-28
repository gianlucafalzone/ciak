# il colore medio di ogni vertice, da tutte le foto che lo vedono (stoffa sulla stoffa, pelle sulla pelle); dove nessuna lo vede, dai vicini
from resa import *
from scipy.sparse import coo_matrix
def prendi(I,x,y,m=cv2.INTER_LINEAR):
    n=len(x); N_=-(-n//512)*512; q=[np.resize(v,N_).reshape(-1,512).astype('f4') for v in(x,y)]; r=cv2.remap(I,q[0],q[1],m); return r.reshape(N_,*r.shape[2:])[:n]
def tinta(F): return F[...,1]/np.maximum(F[...,0],.02)
def grafo(T,n): e=np.concatenate([T[:,[0,1]],T[:,[1,2]],T[:,[2,0]]]); e=np.concatenate([e,e[:,::-1]]); A=coo_matrix((np.ones(len(e)),(e[:,0],e[:,1])),(n,n)).tocsr(); A.data[:]=1; d=np.maximum(np.asarray(A.sum(1)).ravel(),1); return A,d
PESO=1.
def medi(flow=None):
    D=[];PH=[];AM=[]; MA=['lowerarm','upperarm','hand_','index','middle','ring','pinky','thumb']; ar=Q['pelle_w'][:,[j for j,x in enumerate(BN) if any(y in x for y in MA)]].sum(1)>.5
    for i,k in enumerate(KK):
        F,a=foto(k); h,w=a.shape; t=Tela(w,h,0); t.start((99,)*4)
        for o in PARTI: u=view(V[k+'_c'],pose_k(k,o)); flat(t,clip(u,w,h),np.repeat(u[:,2:],4,1),Q[o+'_t'])
        D.append(t.read()[...,0]); t.start((0,)*4); [flat(t,clip(view(V[k+'_c'],pose_k(k,o)),w,h),np.repeat((ar if o=='pelle' else np.zeros(len(Q[o+'_v'])))[:,None],4,1),Q[o+'_t']) for o in PARTI]; q=2*int(w/668*8)+1; AM.append(cv2.dilate(t.read()[...,0],cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(q,q)))); PH.append((F,a))
    out={}
    for o in PARTI:
        n=len(Q[o+'_v']); C=np.zeros((n,3)); S=np.zeros(n); dr=np.zeros(n); arm=Q[o+'_w'][:,[j for j,x in enumerate(BN) if any(y in x for y in('lowerarm','hand_','index','middle','ring','pinky','thumb','calf','foot'))]].sum(1); low=(Q[o+'_v'][:,2]<float(Q['orlo'])+.1); low=low|SPALLA if o=='pelle' else low; L=[]
        for i,k in enumerate(KK):
            p=pose_k(k,o); nn=normals(p,Q[o+'_t']); c=V[k+'_c']; u=view(c,p); g=nn@[np.sin(c[0]),-np.cos(c[0]),0]; F,a=PH[i]; x,y=u[:,0],u[:,1]; dd=prendi(D[i],x,y,cv2.INTER_NEAREST)
            if flow is not None: f=prendi(flow[i],x,y); x,y=x+f[:,0],y+f[:,1]
            col=prendi(cv2.GaussianBlur(F,(0,0),1.),x,y); al=prendi(a,x,y); w=(g>.25)*np.clip(g,0,1)**2*(al>.95)*(u[:,2]<dd+(.03 if o=='capelli' else .015)); st=(tinta(col)<.52)&(col[:,0]<.62)
            if o=='pelle': w=w*np.where((arm>.5)|low,~st,1)
            if o=='vestito': w=w*(st|(tinta(col)>.88))*(prendi(AM[i],u[:,0],u[:,1])<.05)
            if o=='capelli': w=w*(col@[.3,.59,.11]<.62)
            w=w*(PESO if i==0 else 1.); L.append((w,col,st)); C+=w[:,None]*col; S+=w; dr+=w*st
        if o=='pelle':   # sul busto decide la maggioranza: stoffa o pelle
            maj=dr/np.maximum(S,1e-6)>.5; C[:]=0; S[:]=0
            for w,col,st in L: w=w*(st==maj); C+=w[:,None]*col; S+=w
            out['stoffa']=maj&~((arm>.5)|low)
        out[o+'_L']=L; A,d=grafo(Q[o+'_t'],n); ok=S>.05; c=np.where(ok[:,None],C/np.maximum(S,1e-6)[:,None],0); 
        m=ok.astype(float)
        for _ in range(400):
            m2=A@m; c2=A@(c*m[:,None])/np.maximum(m2,1e-9)[:,None]; c=np.where(ok[:,None],c,c2); m=np.where(ok,1,np.minimum(m2,1))
        for _ in range(2): c=.5*c+.5*(A@c)/d[:,None]
        c[m<=0]={'pelle':(.62,.42,.32),'occhi':(.6,.58,.55),'scarpe':(.75,.72,.7),'vestito':(.27,.08,.12),'capelli':(.22,.15,.10)}[o]; out[o]=c.astype('f4')
    return out

def liscia(A,d,c,w,n):                 # media pesata coi vicini, n passi: il colore a grandi macchie
    a,b=c*w[:,None],w.copy()
    for _ in range(n): a=.5*a+.5*(A@a)/d[:,None]; b=.5*b+.5*(A@b)/d
    return a/np.maximum(b,1e-7)[:,None],b
def _peso(*n): return Q['pelle_w'][:,[j for j,x in enumerate(BN) if any(y in x for y in n)]].sum(1)
def _arto(*n,s=.6): return Q['pelle_w'][:,[j for j,x in enumerate(BN) if any(y in x for y in n)]].sum(1)>s
def guadagni(flow,out):              # ogni foto riportata al colore medio: niente strisce dove due foto si incontrano
    G=[]; R={o:[] for o in PARTI}
    for o in PARTI:
        n=len(Q[o+'_v']); A,d_=grafo(Q[o+'_t'],n); L=out[o+'_L']; tot=sum(l[0] for l in L); keep=out.get('stoffa'); passi={'pelle':60,'vestito':25,'capelli':15}.get(o,10); sm=[]
        for w,col,st in L:
            w=w*(tot>0)
            if o=='pelle': w=w*(st==keep)
            sm.append(liscia(A,d_,np.log(np.clip(col,.02,1)),w,passi))
        W=sum(b for _,b in sm); m=sum(a*b[:,None] for a,b in sm)/np.maximum(W,1e-7)[:,None]
        if o=='pelle':   # braccia e gambe: quasi lo stesso tono tutto attorno, cosi' non si vede dove cambia foto
            for z_,q_ in((_arto('hand_','index','middle','ring','pinky','thumb',s=.5),.65),(_arto('upperarm','lowerarm',s=.45),.5),(_arto('thigh','calf')&(Q['pelle_v'][:,2]<float(Q['orlo'])+.02),.2)):
                ok=z_&(tot>.05); c_=np.median(m[ok],0); wz=np.clip(np.asarray(A@(A@z_.astype(float)))/36,0,1)[:,None]*z_[:,None]; m=np.where((W>1e-4)[:,None],m,c_); m=m+((c_-m)*.5+(c_-m).mean(1,keepdims=True)*.25)*q_/.5*wz; sc=z_; wb=np.clip((_peso('upperarm','lowerarm','thigh','calf','hand_','index','middle','ring','pinky','thumb')-.45)/.4,0,1)[sc][:,None]; out[o][sc]=out[o][sc]*(1-wb)+np.exp(m[sc])*wb
        for a,b in sm: g=np.exp((lambda q:.45*q+.55*q.mean(1,keepdims=True))(np.clip(m-a,-.5,.4))); R[o].append(np.where((b>1e-4)[:,None],g,1.))
    MA=['lowerarm','upperarm','hand_','index','middle','ring','pinky','thumb']; ar=Q['pelle_w'][:,[j for j,x in enumerate(BN) if any(y in x for y in MA)]].sum(1)
    for i,k in enumerate(KK):
        h,w=foto(k)[1].shape; t=Tela(w,h,0); t.start((1,1,1,0))
        for o in PARTI: flat(t,clip(view(V[k+'_c'],pose_k(k,o)),w,h),np.c_[R[o][i],(ar>.5) if o=='pelle' else np.zeros(len(R[o][i]))],Q[o+'_t'])
        x=t.read(); q=int(w/668*7)|1; am=cv2.GaussianBlur(cv2.dilate(x[...,3],cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(2*q+1,2*q+1))),(0,0),q/4); x=np.dstack([cv2.GaussianBlur(x[...,:3],(0,0),1.5),am]); G.append(x.astype('f4'))
    return G
