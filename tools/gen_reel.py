"""The shadow scene for the game: the pictures Blender made (tools/reel), softened like a tape, 15 a second, and the game fades from one to the next. Noise, tearing and the clock are drawn by the game.
gen_reel.py <film dir> part0.mkv part1.mkv ..."""
import sys,os,struct,subprocess; av=sys.argv[1:]; sys.path.insert(0,av[0]); sys.argv=['film.py','none']
import numpy as np,cv2,film as F
W,H,FPS,Q=672,378,15,int(os.environ.get('Q','62')); A=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../src/main/resources/assets/doctor_nowhere/')
vy,vx=np.mgrid[0:720,0:1280].astype(np.float32); VG=1-.55*np.clip((((vx-640)/640)**2+((vy-360)/360)**2-.35)/1.65,0,1)**1.2
def look(im,t):
    I=(im.astype(np.float32)/255)**2.2*.95*VG[...,None]; I=1.05*I**1.22; I=I/(1+.3*I); I=np.clip(I*1.04-.006,0,1.3); I*=0. if t<1 else 1-F.ss(30.5,30.9,t); I=cv2.resize(I**(1/2.05),(W,H),interpolation=cv2.INTER_AREA)
    y=I@np.array([.114,.587,.299],np.float32); c=I-y[...,None]; c=cv2.resize(cv2.resize(c,(W//10,H//2),interpolation=cv2.INTER_AREA),(W,H),interpolation=cv2.INTER_LINEAR); c=np.roll(c,3,1); y=cv2.GaussianBlur(y,(0,0),.7); c*=np.clip(y/.26,0,1)[...,None]; y=np.maximum(y,0)**.86*1.04+.02; y=np.where(y>.72,.72+(y-.72)*.62,y); return (np.clip(y[...,None]+c*.95,0,1)*255).astype(np.uint8)
out=[]; n=0
for f in av[1:]:
    r=subprocess.Popen(['ffmpeg','-loglevel','error','-i',f,'-f','rawvideo','-pix_fmt','bgr24','-'],stdout=subprocess.PIPE)
    while True:
        b=r.stdout.read(1280*720*3)
        if len(b)<1280*720*3: break
        if int(n*FPS/30)>=len(out): out.append(cv2.imencode('.jpg',look(np.frombuffer(b,np.uint8).reshape(720,1280,3),n/30),[cv2.IMWRITE_JPEG_QUALITY,Q,cv2.IMWRITE_JPEG_OPTIMIZE,1])[1].tobytes())
        n+=1
os.makedirs(A+'reels',exist_ok=True)
with open(A+'reels/shadow.bin','wb') as f:
    f.write(struct.pack('>iii',len(out),FPS,0))
    for b in out: f.write(struct.pack('>i',len(b))+b)
print(n,len(out),round(sum(map(len,out))/1e6,2),'MB')
g=np.random.default_rng(1).normal(0,1,(256,256)); g=g+cv2.GaussianBlur(np.random.default_rng(2).normal(0,1,(256,256)),(0,0),.8)*1.2; a=np.clip(np.abs(g)*52,0,150).astype(np.uint8); v=np.where(g>0,255,0).astype(np.uint8); cv2.imwrite(A+'textures/gui/noise.png',np.dstack([v,v,v,a]))
