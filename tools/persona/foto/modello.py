# vestito e capelli dalle sagome delle foto -> modello.npz (tutto nella posa ferma, con i pesi)
from comune import *
from scipy.ndimage import gaussian_filter1d, gaussian_filter, distance_transform_edt, map_coordinates
from scipy.spatial import cKDTree
V=dict(np.load('viste.npz')); ph={}
for k in VK: z=np.load('../foto/'+('intera' if k=='14' else 'v'+k)+'.npz'); ph[k]=(z['F'].astype(np.float32),z['a'].astype(np.float32))
W0=Z['pelle_w']; p0=skin(Z['pelle_v']*K,W0,ST); T0=Z['pelle_t']; sh=skin(Z['scarpe_v']*K,Z['scarpe_w'],ST)
arm=W0[:,[i for i,n in enumerate(BN) if any(x in n for x in('upperarm','lowerarm','hand_','index','middle','ring','pinky','thumb'))]].sum(1); hdw=W0[:,[IX['head'],IX['neck_01']]].sum(1)
from scipy.sparse import coo_matrix
e_=np.concatenate([T0[:,[0,1]],T0[:,[1,2]],T0[:,[2,0]]]); A_=coo_matrix((np.ones(len(e_)*2),(np.r_[e_[:,0],e_[:,1]],np.r_[e_[:,1],e_[:,0]])),(len(p0),)*2).tocsr(); A_.data[:]=1; d_=np.asarray(A_.sum(1)).ravel()[:,None]
mm=(np.clip((p0[:,2]-1.10)/.05,0,1)*np.clip((1.44-p0[:,2])/.09,0,1)*np.clip((.02-p0[:,1])/.03,0,1)*np.clip((.35-arm)/.2,0,1))[:,None]
for _ in range(150): p0=p0+mm*.6*(A_@p0/d_-p0)
def dress(F,a): return (F[...,1]/np.maximum(F[...,0],.02)<.50)&(F[...,0]<.62)&(F[...,0]-F[...,1]>.03)&(a>.6)
# --- larghezza del vestito a ogni altezza, vista da ogni foto
zz=np.arange(.60,1.375,.008); obs=[]
for k in VK:
    F,a=ph[k]; c=V[k+'_c']; m=cv2.morphologyEx(dress(F,a).astype(np.uint8),cv2.MORPH_OPEN,np.ones((3,3))); ys=np.where(m.sum(1)>20)[0]; s=c[4]/c[3]; hem=c[2]-(ys.max()-c[6])/s; print(k,'orlo z',round(hem,3))
    e=[]
    for z in zz:
        y=int(round(c[6]-s*(z-c[2]))); xs=np.where(m[min(max(y,0),m.shape[0]-1)])[0]; e.append(((xs.min()-c[5])/s-c[1],(xs.max()+1-c[5])/s-c[1]) if len(xs)>12 and z>hem else (np.nan,np.nan))
    obs.append((c[0],np.array(e),hem))
HEM=float(np.median([o[2] for o in obs if abs(np.sin(o[0]))<.4])); print('ORLO',HEM)
E=[]
for i,z in enumerate(zz):
    A=[];B=[]
    # x_vista = x cos + y sin ; semi-larghezza sqrt(a2 cos2 + b2 sin2)
    q=[(o[0],*o[1][i]) for o in obs if np.isfinite(o[1][i]).all()]
    if len(q)<8: E.append([np.nan]*4); continue
    th=np.array([t[0] for t in q]); mid=np.array([(t[1]+t[2])/2 for t in q]); hw=np.array([(t[2]-t[1])/2 for t in q]); cxy,*_=np.linalg.lstsq(np.c_[np.cos(th),np.sin(th)],mid,rcond=None)
    w=np.ones(len(q)); 
    for _ in range(5): ab,*_=np.linalg.lstsq(np.c_[np.cos(th)**2,np.sin(th)**2]*w[:,None],hw**2*w,rcond=None); r=hw**2-np.c_[np.cos(th)**2,np.sin(th)**2]@ab; w=np.where(r>0,1.6,.6)
    E.append([*np.sqrt(np.maximum(ab,1e-4)),*cxy])
E=np.array(E); g=np.isfinite(E[:,0]); E=np.stack([np.interp(zz,zz[g],E[g,j]) for j in range(4)],1); E=gaussian_filter1d(E,2.5,axis=0,mode='nearest'); print('mezza larghezza, profondita, centro:'); print(np.c_[zz,E][::12].round(3))
# --- la stoffa: un tubo dall'orlo alle ascelle; mai dentro al corpo
NT,NZ=128,96; ZT=1.335; th=np.arange(NT)*2*np.pi/NT; z=np.linspace(HEM,ZT,NZ); a,b,cx,cy=[np.interp(z,zz,E[:,j]) for j in range(4)]; cx=cx*0
t=np.clip((1.06-z)/(1.06-HEM),0,1); wa=[np.interp(1.06,zz,E[:,j]) for j in range(4)]; lin=z<1.06; a=np.where(lin,.172+(.226-.172)*t**.8,a); b=np.where(lin,.112+(.158-.112)*t**.7,np.maximum(b,.105)); cy=np.where(lin,wa[3]+(-.028-wa[3])*t,cy); a,b,cy=[gaussian_filter1d(q,4,mode='nearest') for q in(a,b,cy)]
tor=(arm<.05)&(hdw<.05)&(p0[:,2]>HEM-.1)&(p0[:,2]<1.42); P=p0[tor]; r=np.zeros((NZ,NT)); C=np.stack([cx,cy],1); g=1/np.sqrt((np.cos(th)/a[:,None])**2+(np.sin(th)/b[:,None])**2)
from scipy.ndimage import maximum_filter
body=np.zeros((NZ,NT)); zi=np.clip(((P[:,2]-HEM)/(ZT-HEM)*(NZ-1)).round().astype(int),0,NZ-1); q=P[:,:2]-C[zi]; ti=(np.arctan2(q[:,1],q[:,0])/(2*np.pi)*NT).round().astype(int)%NT; np.maximum.at(body,(zi,ti),np.hypot(q[:,0],q[:,1])*(P[:,2]<ZT+.01)); raw=body.copy(); body=gaussian_filter(maximum_filter(body,(3,5),mode=('nearest','wrap')),(2.5,3),mode=('nearest','wrap'))
up=np.clip((z-1.20)/(ZT-.01-1.20),0,1)[:,None]; up=up*up*(3-2*up); r=np.maximum(g,body*.97+.003)*(1-up)+(gaussian_filter(maximum_filter(raw,(3,3),mode=('nearest','wrap')),(1,1.5),mode=('nearest','wrap'))-.004)*up
def tesa(z,r):                       # la stoffa tesa fra i punti che sporgono: l'inviluppo da fuori
    h=[]
    for i in range(len(z)):
        while len(h)>1 and (r[h[-1]]-r[h[-2]])*(z[i]-z[h[-2]])<=(r[i]-r[h[-2]])*(z[h[-1]]-z[h[-2]]): h.pop()
        h.append(i)
    return np.interp(z,z[h],r[h])
q_=(z>.86)&(z<1.325); fr=np.clip(-np.sin(th)*1.5,0,1); T_=np.stack([tesa(z[q_],r[q_,j]) for j in range(NT)],1); r[q_]+=(T_-r[q_])*(.35+.50*fr); r=gaussian_filter(r,(1.5,2),mode=('nearest','wrap')); r=r+(gaussian_filter(r,(7,5),mode=('nearest','wrap'))-r)*fr*np.clip((z-1.12)/.06,0,1)[:,None]
from scipy.interpolate import LinearNDInterpolator, RegularGridInterpolator
# davanti, sopra e sotto la fine del tubo, la stessa superficie tesa per stoffa e pelle: nessuno scalino e nessuna punta
cyf=lambda q:np.interp(q,z,cy); s_=(arm<.5)&(hdw<.3)&(p0[:,2]>1.25)&(p0[:,2]<1.50); Ps=p0[s_]; ts=np.arctan2(Ps[:,1]-cyf(Ps[:,2]),Ps[:,0]); rs=np.hypot(Ps[:,0],Ps[:,1]-cyf(Ps[:,2])); li=LinearNDInterpolator(np.c_[np.r_[ts-2*np.pi,ts,ts+2*np.pi]*.15,np.tile(Ps[:,2],3)],np.tile(rs,3))
zg=np.arange(.95,1.451,.006); ta=np.linspace(-np.pi,0,65); rg=np.stack([np.interp(np.arange(65)*1.,np.arange(65),[np.interp(q,z,r[:,int(round((t_%(2*np.pi))/(2*np.pi)*NT))%NT]) for t_ in ta]) for q in zg]); sk=li(np.repeat(ta[None]*.15,len(zg),0),np.repeat(zg[:,None],65,1)); hi=zg>1.29; rg[hi]=np.where(np.isfinite(sk[hi]),sk[hi],rg[hi])
S_=np.stack([tesa(zg,rg[:,j]) for j in range(65)],1); S_=.25*rg+.75*S_; S_=gaussian_filter(S_,(9,5),mode='nearest'); fS=RegularGridInterpolator((zg,ta),S_,bounds_error=False,fill_value=None)
peso=lambda t_,q:np.clip((-np.sin(t_)-.25)/.45,0,1)*np.clip((q-1.02)/.14,0,1)*np.clip((1.45-q)/.07,0,1)
tt=np.repeat((((th+np.pi)%(2*np.pi))-np.pi)[None],NZ,0); zq=np.repeat(z[:,None],NT,1); w_=peso(tt,zq); r=r+(fS(np.stack([zq,np.minimum(tt,0)],-1))+.0012-r)*w_
tp=np.arctan2(p0[:,1]-cyf(p0[:,2]),p0[:,0]); rp=np.hypot(p0[:,0],p0[:,1]-cyf(p0[:,2])); wp=peso(tp,p0[:,2])*np.clip((.5-arm)/.4,0,1)*(p0[:,2]>1.2)*(p0[:,2]<1.46)*(hdw<.5); rn=rp+(fS(np.c_[p0[:,2],np.minimum(tp,0)])-rp)*wp; f_=(rn/np.maximum(rp,1e-6)); p0=np.c_[p0[:,0]*f_,cyf(p0[:,2])+(p0[:,1]-cyf(p0[:,2]))*f_,p0[:,2]]; print('pelle spostata al massimo cm',np.abs(rn-rp).max()*100)
dv=np.stack([C[:,None,0]+r*np.cos(th),C[:,None,1]+r*np.sin(th),np.repeat(z[:,None],NT,1)],-1).reshape(-1,3); I=np.arange(NZ*NT).reshape(NZ,NT); n=np.roll(I,-1,1); dt=np.concatenate([np.stack([I[:-1],n[:-1],n[1:]],-1).reshape(-1,3),np.stack([I[:-1],n[1:],I[1:]],-1).reshape(-1,3)])
kt=cKDTree(p0[tor]); w=W0[tor][kt.query(dv,k=12)[1]].mean(1); dw=w.reshape(NZ,NT,-1); L=[IX['thigh_l'],IX['thigh_r']]; pel=IX['pelvis']
dw=np.stack([gaussian_filter(dw[...,j],(5,5),mode=('nearest','wrap')) if dw[...,j].max()>0 else dw[...,j] for j in range(53)],-1); low=np.clip((.93-z)/.28,0,1)[:,None]; low=low*low*(3-2*low); lf=1/(1+np.exp(-dv[:,0].reshape(NZ,NT)/.030))
s=np.zeros_like(dw); s[...,L[0]]=lf*.88; s[...,L[1]]=(1-lf)*.88; s[...,pel]=.12; dw=dw*(1-low[...,None])+s*low[...,None]; dw/=dw.sum(-1,keepdims=True); dw=dw.reshape(-1,53)
# la pelle che resta: niente sotto il vestito
leg=W0[:,L].sum(1)+W0[:,pel]; inside=(arm<.3)&(p0[:,2]>HEM+.10)&(p0[:,2]<np.where(p0[:,1]<-.03,1.322,1.30)); foot=(p0[:,2]<.07); keep=~(inside|foot); Tk=T0[keep[T0].all(1)]
# --- capelli: attorno alla testa, fin dove arrivano le sagome
H0=np.array([0,-.045,1.715]); NU,NW=160,110; u=np.arange(NU)*2*np.pi/NU; e=np.linspace(-1.05,np.pi/2,NW); D=np.stack([np.cos(e)[:,None]*np.cos(u),np.cos(e)[:,None]*np.sin(u),np.repeat(np.sin(e)[:,None],NU,1)],-1).reshape(-1,3)
R=np.arange(.05,.24,.002); X=H0+D[:,None]*R[None,:,None]; occ=np.zeros(X.shape[:2]); nv=0; hair=np.zeros(X.shape[:2]); hn=np.zeros(X.shape[:2])
head=(hdw>.5); hk=cKDTree(p0[head])
for k in ['14','16','17s','17d','18s','18d','19s','19d','21s','21d']:
    F,a_=ph[k]; G=V[k+'_G'][IX['head']]; q=X@G[:3,:3].T+G[:3,3]; uv=view(V[k+'_c'],q); al=map_coordinates(a_,[uv[...,1],uv[...,0]],order=1); occ+=(al<.35); nv+=1
ins=occ<=1; ri=np.array([R[np.argmax(~r_)] if (~r_).any() else R[-1] for r_ in ins]).reshape(NW,NU)
hsk=np.linalg.norm(p0[head]-H0,axis=1); dirs=(p0[head]-H0)/hsk[:,None]; dk=cKDTree(dirs); sr=hsk[dk.query(D,k=4)[1]].max(1).reshape(NW,NU)
az=np.arctan2(D[:,1],D[:,0]).reshape(NW,NU); front=np.abs(((az+np.pi/2)+np.pi)%(2*np.pi)-np.pi); el=np.repeat(e[:,None],NU,1); lim=np.interp(el,[-1.05,-.8,-.5,-.25,0,.25,.45,.62,.72],[2.5,2.2,1.80,1.50,1.18,.98,.70,.30,-.4]); mh=np.clip((front-lim)/np.interp(el,[-.3,.2,.5],[.22,.35,.5]),0,1); mh=mh*mh*(3-2*mh); ri=sr+.0015+np.clip(ri-sr,.006,.062)*mh; ri=gaussian_filter(ri,(2.2,2.2),mode=('nearest','wrap'))
hv=H0+D*ri.reshape(-1,1); lum=[]; cnt=np.zeros(len(hv)); hs=np.zeros(len(hv)); nn=D
for k in ['14','16','17s','17d','18s','18d','19s','19d']:
    F,a_=ph[k]; c=V[k+'_c']; G=V[k+'_G'][IX['head']]; q=hv@G[:3,:3].T+G[:3,3]; uv=view(c,q); nd=nn@G[:3,:3].T; f=nd[:,0]*np.sin(c[0])-nd[:,1]*np.cos(c[0]); ff=np.clip(f,0,1)**2*(f>.15); col=np.stack([map_coordinates(F[...,j],[uv[:,1],uv[:,0]],order=1) for j in range(3)],-1); L_=col@[.3,.59,.11]; ish=1/(1+np.exp((L_-.42)/.05)); hs+=ff*ish; cnt+=ff
hs=gaussian_filter((hs/np.maximum(cnt,1e-3)).reshape(NW,NU),(1.5,1.5),mode=('nearest','wrap')); thick=ri-sr; print('spessore capelli cm: alto',(thick[-20:].mean()*100).round(1),'dietro',(thick[50:70,NU//4-10:NU//4+10].mean()*100).round(1),'lati',(thick[45:60,:6].mean()*100).round(1),'viso',(thick[40:55,3*NU//4-8:3*NU//4+8].mean()*100).round(1))
face=(front<.95)&(el<.55); ok=(mh>.004)&(hv[:,2].reshape(NW,NU)>1.565)
I=np.arange(NW*NU).reshape(NW,NU); n=np.roll(I,-1,1); ht=np.concatenate([np.stack([I[:-1],n[:-1],n[1:]],-1).reshape(-1,3),np.stack([I[:-1],n[1:],I[1:]],-1).reshape(-1,3)]); ht=ht[ok.ravel()[ht].all(1)]
hw=np.zeros((len(hv),53)); hw[:,IX['head']]=1; print('capelli',len(ht),'triangoli')
ev=skin(Z['occhi_v']*K,Z['occhi_w'],ST)
np.savez('modello.npz',pelle_v=p0,pelle_w=W0,pelle_t=Tk,scarpe_v=sh,scarpe_w=Z['scarpe_w'],scarpe_t=Z['scarpe_t'][(sh[:,2]<.112)[Z['scarpe_t']].all(1)],vestito_v=dv,vestito_w=dw,vestito_t=dt,capelli_v=hv,capelli_w=hw,capelli_t=ht,capelli_m=mh.ravel(),occhi_v=ev,occhi_w=Z['occhi_w'],occhi_t=Z['occhi_t'],orlo=HEM)
