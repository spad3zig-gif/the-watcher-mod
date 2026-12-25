"""The horn of a steamer: two low reeds, never quite in tune, and the steam that drives them."""
import numpy as np,subprocess,os
from scipy.signal import butter,sosfilt,fftconvolve
SR=44100; g=np.random.default_rng(5); L=3.4; n=int(L*SR); t=np.arange(n)/SR; x=np.zeros(n)
def bp(x,a,b): return sosfilt(butter(2,(a,b),'band',fs=SR,output='sos'),x)
up=np.clip(t/.22,0,1)**1.5*np.clip((2.75-t)/.35,0,1); w=1+.0045*bp(g.normal(0,1,n),1,9)*14
for f,v in ((87.3,1),(110.6,.85),(174.9,.35)):
    ph=2*np.pi*np.cumsum(f*(1-.05*np.exp(-t/.09))*w)/SR
    x+=v*sum(np.sin(k*ph+.4*k)/k**1.05*(1 if k<9 else .6) for k in range(1,17))
x=np.tanh(x*.6)*up+bp(g.normal(0,1,n),500,4200)*.16*up; e=int(3.2*SR); ir=g.normal(0,1,e)*np.exp(-np.arange(e)/SR*1.5); ir=bp(ir,70,1500); y=fftconvolve(np.r_[x,np.zeros(e)],ir)[:n+e]; x=np.r_[x,np.zeros(e)]+y/np.abs(y).max()*.55; x/=np.abs(x).max()/.93
o=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../src/main/resources/assets/doctor_nowhere/sounds/ship_horn.ogg'); subprocess.run(['ffmpeg','-y','-loglevel','error','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-c:a','libvorbis','-q:a','4',o],input=x.astype('<f4').tobytes(),check=True)
