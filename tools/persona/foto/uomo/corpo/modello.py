from v1 import *
from scipy.ndimage import gaussian_filter1d, gaussian_filter, maximum_filter, map_coordinates
from scipy.spatial import cKDTree
V=dict(np.load('viste.npz')); Q={}
def usa(o,key,keep=None,pick=None,infl=0.):
    v=skin(Z[o+'_v']*K,Z[o+'_w'],ST); T=Z[o+'_t']
    if infl: v=v+normals(v,T)*(infl if np.isscalar(infl) else infl(v)[:,None])
    if keep is not None: T=T[keep(v)[T].all(1)]
    u,inv=np.unique(T,return_inverse=True); Q[key+'_v'],Q[key+'_w'],Q[key+'_t']=v[u],Z[o+'_w'][u],inv.reshape(-1,3); return v
W=Z['pelle_w']; b=lambda *n:[i for i,x in enumerate(BN) if any(y in x for y in n)]
MANO=('hand_','index','middle','ring','pinky','thumb'); hdw=W[:,b('head','neck')].sum(1); hw=W[:,b(*MANO)].sum(1); ft=W[:,b('foot','ball')].sum(1)
usa('pelle','pelle',lambda v:((hdw>.12)&(v[:,2]>1.44))|((hw>.3)&(v[:,2]<1.2)))
usa('occhi','occhi')
usa('pelle','piede',lambda v:(ft>.2)&(v[:,2]<.24),infl=.003); usa('scarpe','scarpa'); n0=len(Q['scarpa_v']); Q['scarpe_v'],Q['scarpe_w'],Q['scarpe_t']=np.r_[Q['scarpa_v'],Q['piede_v']],np.r_[Q['scarpa_w'],Q['piede_w']],np.r_[Q['scarpa_t'],Q['piede_t']+n0]
cj=comp('jeans'); usa('jeans','pantaloni',lambda v:cj==1); usa('jeans','maglia',lambda v:(cj==0)&(np.abs(v[:,0])<.20)&(v[:,1]<np.interp(v[:,2],[1.0,1.1,1.42,1.5],[.2,-.03,-.03,.2])),infl=-.006)
ca=comp('abito'); aw=Z['abito_w']; arm=aw[:,b('upperarm','lowerarm','hand_')].sum(1)
ZA=[.64,.97,1.03,1.13,1.28,1.49]; XSX=[-.045,-.030,-.032,-.042,-.055,-.054]; XDX=[.135,.125,.115,.090,.062,.066]     # l'apertura del cappotto nella foto: bordo destro e sinistro
def aperto(v,m=0.): return (v[:,1]<-.03)&(v[:,0]>np.interp(v[:,2],ZA,XSX)-m)&(v[:,0]<np.interp(v[:,2],ZA,XDX)+m)
def giacca(v,mg=0.):
    vx=np.interp(v[:,2],[1.20,1.50,1.56,1.64],[.0,.062,.066,.066]); V_=(v[:,1]<-.035)&(np.abs(v[:,0])<vx-mg)&(v[:,2]>1.22+mg*3); return (ca==1)&~V_&((arm>.3)|(v[:,2]>np.where(aperto(v,.004),.985,np.where(v[:,1]>.02,1.085,1.04))))
vj=usa('abito','giacca',giacca,infl=lambda v:.004+.008*np.clip((arm-.3)/.4,0,1))
Q['giacca2_t']=None; usa('abito','g2',lambda v:giacca(v,.016),infl=lambda v:.004+.008*np.clip((arm-.3)/.4,0,1)); del Q['giacca2_t']
# --- sotto la vita: un guscio aperto davanti, dall'orlo a dove finisce la giacca
HEM,ZT=.655,1.115; NT,NZ=160,90; z=np.linspace(HEM,ZT,NZ); t=np.clip((1.05-z)/(1.05-HEM),0,1)
tj=(ca==1)&(arm<.05)&(np.abs(vj[:,2]-1.06)<.05); r0=vj[tj]; a0,b1,b2=np.abs(r0[:,0]).max(),r0[:,1].min(),r0[:,1].max(); print('vita',a0,b1,b2)
cy=np.full(NZ,(b1+b2)/2); hx=a0+.004+.030*t**.8; hy=(b2-b1)/2+.006+.034*t**.8; cy=cy-.004*t
XL=np.interp(z,ZA,XSX); XR=np.interp(z,ZA,XDX)     # i due bordi del cappotto (x), come nella foto
tl=np.arcsin(np.clip(XL/hx,-1,1)); tr=np.arcsin(np.clip(XR/hx,-1,1)); u=np.linspace(0,1,NT)[None]; th=tr[:,None]+(2*np.pi+tl-tr)[:,None]*u    # 0 davanti (-y), gira verso +x
pw=lambda s,p:np.sign(s)*np.abs(s)**p; x_=hx[:,None]*pw(np.sin(th),.86); y_=cy[:,None]-hy[:,None]*pw(np.cos(th),.86)
fold=.0045*np.sin(th*9+1.3)*t[:,None]+.003*np.sin(th*17)*t[:,None]; nx,ny=np.sin(th),-np.cos(th); dv=np.stack([x_+nx*fold,y_+ny*fold,np.repeat(z[:,None],NT,1)],-1)
I=np.arange(NZ*NT).reshape(NZ,NT); dt=np.r_[np.stack([I[:-1,:-1],I[:-1,1:],I[1:,1:]],-1).reshape(-1,3),np.stack([I[:-1,:-1],I[1:,1:],I[1:,:-1]],-1).reshape(-1,3)]
dv=dv.reshape(NZ,NT,3)
jt=(ca==1)&(arm<.05); C=np.array([0,(b1+b2)/2]); Pj=vj[jt]; tb=(np.arctan2(Pj[:,0],-(Pj[:,1]-C[1]))/(2*np.pi)*72).round().astype(int)%72; RJ=np.zeros((NZ,72))
for i_,z_ in enumerate(z):
    q_=np.abs(Pj[:,2]-max(z_,.985))<.014; np.maximum.at(RJ[i_],tb[q_],np.hypot(Pj[:,0],Pj[:,1]-C[1])[q_])
RJ=gaussian_filter(maximum_filter(RJ,(1,5),mode=('nearest','wrap')),(1.5,1.2),mode=('nearest','wrap')); an=np.arctan2(dv[...,0],-(dv[...,1]-C[1])); rr=np.hypot(dv[...,0],dv[...,1]-C[1]); ia=(an%(2*np.pi))/(2*np.pi)*72; r1=np.stack([np.interp(ia[i_],np.arange(73),np.r_[RJ[i_],RJ[i_,0]]) for i_ in range(NZ)])+np.interp(z,[1.045,1.10],[.0025,-.012])[:,None]; r2=np.maximum.accumulate(r1[::-1],0)[::-1]; r2=r2+(np.maximum(rr,r2)-r2)*np.clip((.95-z)/.25,0,1)[:,None]; r2=gaussian_filter(r2,(7,2),mode='nearest'); k0=np.clip((z-.93)/.10,0,1)[:,None]; r1=r2*(1-k0)+r1*k0; k_=1.; f_=(rr*(1-k_)+r1*k_)/rr; dv[...,0]*=f_; dv[...,1]=C[1]+(dv[...,1]-C[1])*f_
dv=dv.reshape(-1,3); kt=cKDTree(vj[(ca==1)&(arm<.05)]); w=aw[(ca==1)&(arm<.05)][kt.query(dv,k=12)[1]].mean(1).reshape(NZ,NT,-1); w=np.stack([gaussian_filter(w[...,j],(5,5),mode='nearest') for j in range(53)],-1)
low=np.clip((1.0-z)/.30,0,1)[:,None]; low=low*low*(3-2*low); lf=1/(1+np.exp(-dv[:,0].reshape(NZ,NT)/.045)); s=np.zeros_like(w); s[...,IX['thigh_l']]=lf*.72; s[...,IX['thigh_r']]=(1-lf)*.72; s[...,IX['pelvis']]=.28; w=w*(1-low[...,None])+s*low[...,None]; w/=w.sum(-1,keepdims=True)
Q['falda_v'],Q['falda_w'],Q['falda_t']=dv,w.reshape(-1,53),dt
# --- capelli: il volume dalle sagome
p0=skin(Z['pelle_v']*K,W,ST); head=hdw>.5; H0=np.array([0,-.045,1.715]); NU,NW=180,120; uu=np.arange(NU)*2*np.pi/NU; e=np.linspace(-1.05,np.pi/2,NW); D=np.stack([np.cos(e)[:,None]*np.cos(uu),np.cos(e)[:,None]*np.sin(uu),np.repeat(np.sin(e)[:,None],NU,1)],-1).reshape(-1,3)
R=np.arange(.05,.24,.002); X=H0+D[:,None]*R[None,:,None]; occ=np.zeros(X.shape[:2])
for k in ['25s','26s','26d','27s','27d','28s','28d','29s','29d','37s','37d']:
    a_=np.load(f'../uomo/v{k}.npz')['a']; G=V[k+'_G'][IX['head']]; q=X@G[:3,:3].T+G[:3,3]; uv=view(V[k+'_c'],q); occ+=(map_coordinates(a_,[uv[...,1],uv[...,0]],order=1,mode='nearest')<.4)
ins=occ<=2; ri=np.array([Rr[0] if False else R[np.argmax(~r_)] if (~r_).any() else R[-1] for r_ in ins]).reshape(NW,NU) if False else np.array([R[np.argmax(~r_)] if (~r_).any() else R[-1] for r_ in ins]).reshape(NW,NU)
hsk=np.linalg.norm(p0[head]-H0,axis=1); dk=cKDTree((p0[head]-H0)/hsk[:,None]); sr=hsk[dk.query(D,k=4)[1]].max(1).reshape(NW,NU)
az=np.arctan2(D[:,1],D[:,0]).reshape(NW,NU); front=np.abs(((az+np.pi/2)+np.pi)%(2*np.pi)-np.pi); el=np.repeat(e[:,None],NU,1); lim=np.interp(el,[-.9,-.7,-.4,-.1,.1,.3,.5,.68,.80],[3.3,2.6,2.15,1.95,1.55,1.22,1.0,.55,-.4]); mh=np.clip((front-lim)/np.interp(el,[-.3,.2,.5],[.18,.22,.35]),0,1); mh=mh*mh*(3-2*mh)
th_=ri-sr; print('spessore capelli cm alto',(th_[-20:].mean()*100).round(1),'dietro',(th_[60:80,NU//4-10:NU//4+10].mean()*100).round(1),'lati',(th_[60:80,:6].mean()*100).round(1)); ri=sr+.0015+np.clip(th_,.004,np.interp(el,[-.9,-.65,-.3,.0,.4],[.004,.006,.014,.026,.044]))*mh; Dg=np.abs(D).reshape(NW,NU,3); az_=1;ay=np.where(D[:,1].reshape(NW,NU)>0,.112,.135); lm=((Dg[...,0]/.098)**2.4+(Dg[...,1]/ay)**2.4+(Dg[...,2]/.128)**2.4)**(-1/2.4); ri=np.maximum(np.minimum(ri,lm),sr+.0015+.003*mh); ri=gaussian_filter(ri,(2.5,2.5),mode=('nearest','wrap')); hv=H0+D*ri.reshape(-1,1); ok=(mh>.004)&(hv[:,2].reshape(NW,NU)>1.60)
I=np.arange(NW*NU).reshape(NW,NU); n=np.roll(I,-1,1); ht=np.r_[np.stack([I[:-1],n[:-1],n[1:]],-1).reshape(-1,3),np.stack([I[:-1],n[1:],I[1:]],-1).reshape(-1,3)]; ht=ht[ok.ravel()[ht].all(1)]; hW=np.zeros((len(hv),53)); hW[:,IX['head']]=1
Q['capelli_v'],Q['capelli_w'],Q['capelli_t'],Q['capelli_m']=hv,hW,ht,mh.ravel()
if __name__=='__main__': np.savez('modello.npz',**Q)       # solo da qui: fai.py ne apre piu' d'uno insieme
def spingi(P,w,mar=.012):              # la falda non entra mai nei pantaloni
    for _ in range(2):
        q=P['pantaloni']; n=normals(q,Q['pantaloni_t']); d,i=cKDTree(q).query(P['falda'],k=3); 
        for j in range(3): h=((P['falda']-q[i[:,j]])*n[i[:,j]]).sum(1); f=np.clip(mar-h,0,.12)*(d[:,j]<.13)*(h>-.10); P['falda']=P['falda']+n[i[:,j]]*f[:,None]*.6
    return P
if __name__=='__main__':
    S=[]; COL={'pelle':(.8,.55,.45),'occhi':(1,1,1),'scarpe':(.35,.3,.3),'pantaloni':(.35,.4,.6),'maglia':(.3,.7,.4),'giacca':(.6,.6,.62),'falda':(.7,.6,.5),'capelli':(.45,.3,.2)}
    for p,az in(('stand',0),('stand',35),('stand',90),('stand',150),('stand',180),('walk00',0),('walk00',90),('walk18',90),('walk36',270),('run00',90),('run08',90),('run18',90)):
        G=mats(p)@np.linalg.inv(ST); P=spingi({o:skin(Q[o+'_v'],Q[o+'_w'],G) for o in COL},0); t=Tela(400,640); t.start((.5,.5,.5,1)); d,uv=gira(az,320,200,610)
        for o in COL: n=normals(P[o],Q[o+'_t']); flat(t,clip(uv(P[o]),400,640),np.c_[np.array([COL[o]])*(.3+.7*np.clip(np.abs(n@d),0,1))[:,None],np.ones(len(n))],Q[o+'_t'])
        S.append(t.read()[...,2::-1])
    cv2.imwrite('p3.jpg',np.vstack([np.hstack(S[:6]),np.hstack(S[6:])])*255)
