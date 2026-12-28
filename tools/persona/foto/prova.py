from resa import *; import pickle,time
FL2,BA,GU=pickle.load(open('flusso.pkl','rb')); M=Modello(FL2,base=BA,gain=GU); S=[]; H=700; ppm=360; W=300
def frame(pose,az,el=0,W=W,H=H,ppm=ppm,ay=None,ax=None):
    G=mats(pose)@np.linalg.inv(ST); M.G=G; M.soffio=soffio(pose); d,uv=gira(az,el,ppm,W,H,W/2 if ax is None else ax,H*.96 if ay is None else ay); t=Tela(W,H); t.start((0,0,0,0)); M.draw(t,G,uv,d); return t.read()
if __name__=='__main__':
    t0=time.time(); bg=np.linspace(.75,.55,H)[:,None,None]; f=lambda r:((r[...,:3]+bg*(1-r[...,3:]))*255).clip(0,255).astype(np.uint8)[...,::-1]
    A=[f(frame('stand',a)) for a in(0,30,60,90,130,180,240,300)]; B=[f(frame(p,a)) for p,a in(('walk00',0),('walk18',8),('walk00',90),('walk20',270),('walk50',270),('walk10',180),('walk30',288),('run06',90))]; cv2.imwrite('p4.jpg',np.vstack([np.hstack(A),np.hstack(B)])); print(time.time()-t0)
