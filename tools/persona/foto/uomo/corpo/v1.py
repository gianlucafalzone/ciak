from gl import *
from scipy.sparse import coo_matrix; from scipy.sparse.csgraph import connected_components as cc
def gira(az,ppm,ax,ay): a=np.radians(az); d=np.array([np.sin(a),-np.cos(a),0]); r=np.array([np.cos(a),np.sin(a),0]); return d,lambda p:np.stack([ax+ppm*(p@r),ay-ppm*p[:,2],4-p@d],1)
def comp(o):
    T=Z[o+'_t']; n=len(Z[o+'_v']); e=np.r_[T[:,[0,1]],T[:,[1,2]]]; return cc(coo_matrix((np.ones(len(e)),(e[:,0],e[:,1])),(n,n)),directed=False)[1]
if __name__=='__main__':
    P={o:skin(Z[o+'_v']*K,Z[o+'_w'],ST) for o in('pelle','scarpe','occhi','abito','jeans')}
    for o in('abito','jeans','scarpe'):
        L=comp(o)
        for l in np.unique(L): p=P[o][L==l]; (len(p)>60) and print(o,l,len(p),p.min(0).round(2),p.max(0).round(2))
    print({n:J[IX[n]].round(3) for n in('hand_l','thigh_l','calf_l','foot_l','upperarm_l','neck_01','head','spine_02')}, P['pelle'][:,2].max())
    PAL=np.array([[.9,.4,.3],[.3,.8,.4],[.3,.4,.9],[.9,.8,.3],[.8,.3,.8],[.3,.8,.8]]); S=[]
    for sel in(('pelle','scarpe'),('abito','pelle'),('jeans',)):
        for az in(0,45,90,180):
            t=Tela(400,800); t.start((.5,.5,.5,1)); d,uv=gira(az,410,200,780)
            for o in sel: n=normals(P[o],Z[o+'_t']); c=(PAL[comp(o)%6] if o in('abito','jeans') else np.full((len(n),3),.8))*(.35+.65*np.clip(n@d,0,1))[:,None]; flat(t,clip(uv(P[o]),400,800),np.c_[c,np.ones(len(n))],Z[o+'_t'])
            S.append(t.read()[...,2::-1])
    cv2.imwrite('v1.jpg',np.hstack(S)*255)
