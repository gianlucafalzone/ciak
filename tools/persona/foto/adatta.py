from comune import *
from scipy.optimize import least_squares
P2=dict(np.load('punti2d.npz')); v0=skin(Z['pelle_v']*K,Z['pelle_w'],ST); eyes=skin(Z['occhi_v']*K,Z['occhi_w'],ST)
el,er=eyes[eyes[:,0]>0].mean(0),eyes[eyes[:,0]<0].mean(0); hd=Z['pelle_w'][:,IX['head']]>.8; hv=v0[hd]; nose=hv[np.argmin(hv[:,1]+100*(np.abs(hv[:,0])>.01))]; earl=np.array([hv[:,0].max()-.004,el[1]+.085,el[2]-.012]); earr=earl*[-1,1,1]; print('occhi',el,'naso',nose,'orecchio',earl)
def tip(s): f=v0[Z['pelle_w'][:,IX['ball_'+s]]>.5]; return f[np.argmin(f[:,1])]
def heel(s): f=v0[Z['pelle_w'][:,IX['foot_'+s]]>.5]; return f[np.argmax(f[:,1])]
j=lambda n:J[IX[n]]
# (punto MediaPipe, osso, punto da ferma, peso)
L=[(0,'head',nose,1.5),(2,'head',el,1.5),(5,'head',er,1.5),(7,'head',earl,.8),(8,'head',earr,.8)]
for s,q in(('l',0),('r',1)):
    L+=[(11+q,'upperarm_'+s,j('upperarm_'+s),1),(13+q,'lowerarm_'+s,j('lowerarm_'+s),1),(15+q,'hand_'+s,j('hand_'+s),1),(23+q,'thigh_'+s,j('thigh_'+s),.4),(25+q,'calf_'+s,j('calf_'+s),1),(27+q,'foot_'+s,j('foot_'+s),1),(29+q,'foot_'+s,heel(s),.6),(31+q,'ball_'+s,tip(s),1)]
ID=np.array([l[0] for l in L]); BI=np.array([IX[l[1]] for l in L]); X0=np.array([l[2] for l in L]); WT=np.array([l[3] for l in L])
OS=['upperarm_l','lowerarm_l','upperarm_r','lowerarm_r','thigh_l','calf_l','thigh_r','calf_r','foot_l','foot_r','neck_01','spine_02']; YAW={'14':0,'16':180,'17s':-128,'17d':125,'18s':-62,'18d':60,'19s':-18,'19d':20,'20s':-15,'20d':19,'21s':-13,'21d':17}
DIST=3.4; R={}
for k in VK:
    q=P2[k]; big=k in('14','16'); hor=440. if big else 240.; cx=378. if big else 334.; an=q[[27,28],1].mean(); ey=q[[2,5],1].mean(); s=(an-ey)/(1.7107-.078); zc=1.7107-(hor-ey)/s
    a0=-np.radians(YAW[k]); w=q[ID,2]*WT; w=np.maximum(w,.15*WT)
    if abs(YAW[k])>100: w[:5]*=.6
    def unpack(x): return [x[0],x[1],zc+x[3],DIST,s*DIST*np.exp(x[2]),cx,hor],{o:x[4+3*i:7+3*i] for i,o in enumerate(OS)}
    def err(x):
        c,D=unpack(x); G=delta(D); p=np.einsum('nij,nj->ni',G[BI],hom(X0))[:,:3]; u=view(c,p)[:,:2]; r=((u-q[ID,:2])/s*w[:,None]).ravel()/.012
        reg=x[4:].reshape(-1,3)/np.where(np.isin(OS,['neck_01'])[:,None],.6,.22); reg[OS.index('spine_02')]*=4; return np.r_[r,reg.ravel(),(x[0]-a0)/.12,x[2]/.03,x[3]/.05]
    x=np.r_[a0,(q[[23,24],0].mean()-cx)/s,0,0,np.zeros(3*len(OS))]; o=least_squares(err,x,loss='soft_l1'); c,D=unpack(o.x); G=delta(D); u=view(c,np.einsum('nij,nj->ni',G[BI],hom(X0))[:,:3])[:,:2]
    print(k,'giro',round(np.degrees(o.x[0])),'errore px',np.abs(u-q[ID,:2]).mean().round(1),'collo',np.degrees(D['neck_01']).round(),'scala px/m',round(s)); R[k+'_c']=np.array(c); R[k+'_G']=G
np.savez('viste.npz',**R)
