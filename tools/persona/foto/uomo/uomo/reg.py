import sys; sys.path.insert(0,'../foto/lib')
import cv2,numpy as np
I={k:cv2.imread(f'src/{k}.jpg') for k in(22,23,33)}; S=cv2.SIFT_create(6000)
def reg(a,b,k0):   # a -> b, stima iniziale dalla scala k0
    x=cv2.resize(I[a],None,fx=k0,fy=k0,interpolation=cv2.INTER_AREA); u,du=S.detectAndCompute(x,None); v,dv=S.detectAndCompute(I[b],None); m=[p for p,q in cv2.BFMatcher().knnMatch(du,dv,k=2) if p.distance<.8*q.distance]
    M,i=cv2.estimateAffinePartial2D(np.float32([u[p.queryIdx].pt for p in m])/k0,np.float32([v[p.trainIdx].pt for p in m]),method=cv2.RANSAC,ransacReprojThreshold=4); print(a,b,len(m),i.sum(),np.hypot(*M[:,0]),M.round(3).tolist()); return M
A=reg(22,33,.42); B=reg(23,22,.55); np.savez('reg.npz',A=A,B=B)
print('occhio',A@[503,262,1],B@[572,440,1])
