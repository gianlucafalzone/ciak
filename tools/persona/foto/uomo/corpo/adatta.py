from v1 import *
from scipy.optimize import least_squares
P2=dict(np.load('punti2d.npz')); v0=skin(Z['pelle_v']*K,Z['pelle_w'],ST); eyes=skin(Z['occhi_v']*K,Z['occhi_w'],ST); g0=skin(Z['abito_v']*K,Z['abito_w'],ST)[comp('abito')==1]
el,er=eyes[eyes[:,0]>0],eyes[eyes[:,0]<0]; el,er=[np.array([e[:,0].mean(),e[:,1].min(),e[:,2].mean()]) for e in(el,er)]
hd=Z['pelle_w'][:,IX['head']]>.8; hv=v0[hd]; nose=hv[np.argmin(hv[:,1]+100*(np.abs(hv[:,0])>.01))]; earl=np.array([hv[:,0].max()-.004,el[1]+.10,el[2]-.012]); c_=hv[(np.abs(hv[:,0])<.012)&(hv[:,1]<nose[1]+.035)]; chin=c_[np.argmin(c_[:,2])]
sh_=g0[(np.abs(g0[:,2]-1.49)<.012)&(g0[:,0]>0)]; shl=sh_[np.argmax(sh_[:,0])]; print('occhio',el,'naso',nose,'mento',chin,'orecchio',earl,'spalla',shl)
mx=np.array([-1,1,1]); j=lambda n:J[IX[n]]
def tip(s): f=v0[Z['pelle_w'][:,IX['ball_'+s]]>.5]; return f[np.argmin(f[:,1])]
def heel(s): f=v0[Z['pelle_w'][:,IX['foot_'+s]]>.5]; return f[np.argmax(f[:,1])]
MOD={'nose':('head',nose,1.5),'eyel':('head',el,1.5),'eyer':('head',er,1.5),'earl':('head',earl,1.),'earr':('head',earl*mx,1.),'chin':('head',chin,1.),'shl':('spine_03',shl,.9),'shr':('spine_03',shl*mx,.9)}
for s in 'lr': MOD|={'el'+s:('lowerarm_'+s,j('lowerarm_'+s),.8),'wr'+s:('hand_'+s,j('hand_'+s),1),'hp'+s:('thigh_'+s,j('thigh_'+s),.3),'kn'+s:('calf_'+s,j('calf_'+s),1),'an'+s:('foot_'+s,j('foot_'+s),1),'he'+s:('foot_'+s,heel(s),.6),'to'+s:('ball_'+s,tip(s),1),'um'+s:('upperarm_'+s,j('upperarm_'+s),.7)}
MP={'nose':0,'eyel':2,'eyer':5,'earl':7,'earr':8,'uml':11,'umr':12,'ell':13,'elr':14,'wrl':15,'wrr':16,'hpl':23,'hpr':24,'knl':25,'knr':26,'anl':27,'anr':28,'hel':29,'her':30,'tol':31,'tor':32}
q=lambda ox,oy,**k:{n:((x-ox)/.7440,(y-oy)/.7440) for n,(x,y) in k.items()}; o2=504.5
MAN={'25s':q(0,0,earl=(196,196),earr=(304,196),shl=(100,325),shr=(402,325)),
'26s':q(1000,0,eyel=(1176,177),nose=(1163,208),chin=(1185,258),earl=(1240,192),shl=(1144,328),shr=(1398,328)),
'26d':q(1000+o2,0,eyer=(1826,180),nose=(1840,210),chin=(1808,258),earr=(1766,193),shr=(1853,328),shl=(1600,330)),
'27s':q(0,500,eyel=(198,678),nose=(163,708),chin=(195,755),earl=(270,690),shl=(372,820),shr=(186,815)),
'27d':q(o2,500,eyer=(797,680),nose=(838,708),chin=(808,755),earr=(725,692),shr=(616,820),shl=(834,810)),
'28s':q(1000,500,eyer=(1172,678),eyel=(1214,676),nose=(1180,712),chin=(1197,760),earl=(1290,690),shr=(1128,820),shl=(1417,820)),
'28d':q(1000+o2,500,eyer=(1768,678),eyel=(1815,675),nose=(1800,708),chin=(1788,760),earr=(1700,692),shr=(1606,825),shl=(1911,820)),
'29s':q(0,1000,eyer=(192,1180),eyel=(240,1180),nose=(207,1212),chin=(213,1262),earl=(300,1190),shr=(105,1325),shl=(408,1320)),
'29d':q(o2,1000,eyer=(741,1180),eyel=(793,1176),nose=(776,1212),chin=(768,1264),earr=(699,1190),shr=(608,1325),shl=(908,1318)),
'37s':dict(eyer=(275,177),eyel=(341,175),nose=(308,208),chin=(310,285),earl=(402,190),shr=(170,370),shl=(552,365)),
'37d':{k:(x-678,y) for k,(x,y) in dict(eyer=(1012,178),eyel=(1070,180),nose=(1047,210),chin=(1030,285),earr=(945,185),shr=(800,370),shl=(1175,370)).items()}}
YAW={'24':0,'25s':180,'26s':-125,'26d':125,'27s':-60,'27d':55,'28s':-20,'28d':20,'29s':-10,'29d':12,'35s':-25,'35d':25,'37s':-12,'37d':15}
OS=['upperarm_l','lowerarm_l','upperarm_r','lowerarm_r','thigh_l','calf_l','thigh_r','calf_r','foot_l','foot_r','neck_01','spine_02']; R={}
for k in YAW:
    full=k in('24','35s','35d'); pt={n:(*P2[k][i,:2],P2[k][i,2]) for n,i in MP.items()} if full else {n:(*p,1.) for n,p in MAN[k].items()}
    N=list(pt); BI=np.array([IX[MOD[n][0]] for n in N]); X0=np.array([MOD[n][1] for n in N]); w=np.array([max(pt[n][2],.2)*MOD[n][2] for n in N]); q2=np.array([pt[n][:2] for n in N])
    O_=OS if full else ['neck_01','spine_02']; D0=3.4 if full else 2.6; s0=(P2[k][[27,28],1].mean()-P2[k][[2,5],1].mean())/(1.7107-.10) if full else 830.; ey=np.mean([p[1] for n,p in pt.items() if n[:2] in('ey','ea')]); cx=432. if k=='24' else 216. if full else 334.; hor=ey+s0*(1.7107-1.5); a0=-np.radians(YAW[k])
    def unpack(x): return [x[0],x[1],1.5+x[3],D0,s0*D0*np.exp(x[2]),cx,hor],{o:x[4+3*i:7+3*i] for i,o in enumerate(O_)}
    def pr(x): c,D=unpack(x); G=delta(D); return c,G,view(c,np.einsum('nij,nj->ni',G[BI],hom(X0))[:,:3])[:,:2]
    def err(x):
        c,G,u=pr(x); r=((u-q2)/s0*w[:,None]).ravel()/.012; reg=x[4:].reshape(-1,3)/np.where(np.isin(O_,['neck_01'])[:,None],np.array([.25,.25,.9]),.25); reg[O_.index('spine_02')]*=4; return np.r_[r,reg.ravel(),(x[0]-a0)/.25,x[2]/.2,x[3]/.2]
    o=least_squares(err,np.r_[a0,(q2[:,0].mean()-cx)/s0,0,0,np.zeros(3*len(O_))],loss='soft_l1'); c,G,u=pr(o.x); D=unpack(o.x)[1]
    print(k,'giro',round(np.degrees(o.x[0])),'err px',np.abs(u-q2).mean().round(1),'collo',np.degrees(D['neck_01']).round(),'px/m',round(c[4]/c[3])); R[k+'_c']=np.array(c); R[k+'_G']=G
np.savez('viste.npz',**R); S=[]
P={o:(Z[o+'_v']*K,Z[o+'_w'],Z[o+'_t']) for o in('pelle','abito','scarpe')}
for k in YAW:
    z=np.load('../uomo/'+{'24':'intera'}.get(k,'v'+k)+'.npz'); a=z['a']; h,w=a.shape; bg=z['F']*a[...,None]+.6*(1-a[...,None]); t=Tela(w,h); t.start((0,0,0,0)); c=R[k+'_c']; d=np.array([np.sin(c[0]),-np.cos(c[0]),0])
    for o,(v,ww,T) in P.items(): p=skin(skin(v,ww,ST),ww,R[k+'_G']); n=normals(p,T); flat(t,clip(view(c,p),w,h),np.c_[np.array([[.9,.5,.4]] if o=='pelle' else [[.4,.9,.5]])*(.3+.7*np.clip(n@d,0,1))[:,None],np.ones(len(p))],T)
    r=t.read(); x=bg*(1-.5*r[...,3:])+.5*r[...,:3]; x=x[60:1130,190:680] if k=='24' else x; S.append(cv2.resize(x[...,::-1],(int(x.shape[1]*560/x.shape[0]),560)))
a=np.hstack(S[:7]); b=np.hstack(S[7:]); w=max(a.shape[1],b.shape[1]); cv2.imwrite('p2.jpg',np.vstack([cv2.copyMakeBorder(x,0,0,0,w-x.shape[1],0) for x in(a,b)]).clip(0,1)*255)
