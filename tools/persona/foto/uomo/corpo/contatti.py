import sys; sys.path.insert(0,'../foto/lib'); import glob
from PIL import Image
d,g,out,W,H,z=sys.argv[1],sys.argv[2],sys.argv[3],int(sys.argv[4]),int(sys.argv[5]),float(sys.argv[6]); R=[l.split() for f in glob.glob(f'{d}/{g}.*part') for l in open(f)]; R.sort(); st=max(1,len(R)//24); R=R[::st][:24]; w,h=int(W*z),int(H*z); S=Image.new('RGB',(w*8,h*((len(R)+7)//8)),(170,)*3)
for n,r in enumerate(R):
    i=Image.open(f'{d}/{g}/{r[0]}_e{r[1]}_a{r[2]}.webp'); c=Image.new('RGBA',(W,H),(170,175,180,255)); c.alpha_composite(i,(int(r[3]),int(r[4]))); S.paste(c.convert('RGB').resize((w,h),Image.LANCZOS),(n%8*w,n//8*h))
S.save(out,quality=92)
