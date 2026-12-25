"""Steam engines: whistle, toot, one stroke of the pistons, wheels over a joint, and everything coming off the rails."""
import json,os,subprocess,sys,numpy as np
from scipy.signal import butter,sosfilt,fftconvolve
R=os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),'src/main/resources/assets/doctor_nowhere')
SR=32000;g=np.random.default_rng(1912)
def band(x,lo,hi,o=2): return sosfilt(butter(o,[lo/(SR/2),min(.99,hi/(SR/2))],'band',output='sos'),x)
def low(x,f,o=2): return sosfilt(butter(o,f/(SR/2),output='sos'),x)
def T(s): return np.arange(int(s*SR))/SR
def hall(x,s=1.6,m=.25):
    n=int(s*SR);ir=g.normal(0,1,n)*np.exp(-np.arange(n)/SR*4.2/s);ir=low(ir,3200);ir/=np.sqrt((ir**2).sum())
    w=fftconvolve(x,ir);y=np.zeros(len(w));y[:len(x)]=x;return y+w*m
def save(x,name,peak=.92):
    x=x/np.abs(x).max()*peak;x=np.tanh(x*1.2)/np.tanh(1.2);n=int(.012*SR);x[-n:]*=np.linspace(1,0,n)
    p=subprocess.run(['ffmpeg','-y','-loglevel','error','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-c:a','libvorbis','-q:a','4',f'{R}/sounds/{name}.ogg'],input=x.astype('f4').tobytes());assert p.returncode==0
def whistle(s):
    t=T(s);env=np.clip(t/.13,0,1)**1.4*np.clip((s-t)/.24,0,1)**.8;bend=1-.045*np.exp(-t/.09)-.02*np.clip((t-(s-.3))/.3,0,1)
    x=np.zeros(len(t))
    for f,a in((311,1),(370,.85),(466,.8),(622,.42)): # a chime of four pipes, not quite in tune
        d=g.uniform(.996,1.004);ph=2*np.pi*np.cumsum(f*d*bend*(1+.0025*np.sin(2*np.pi*5.3*t+g.uniform(0,6))))/SR
        x+=a*(np.sin(ph)+.36*np.sin(2*ph+.4)+.16*np.sin(3*ph)+.07*np.sin(4*ph))
    air=band(g.normal(0,1,len(t)),700,5200)*(.42+.5*np.exp(-t/.1));return (x*.34+air*.5)*env
def chuff(k):
    t=T(.34);n=g.normal(0,1,len(t));e=np.clip(t/.012,0,1)*np.exp(-t/(.075+.012*k));x=low(n,900+140*k,2)*1.5+band(n,1200,4200)*.28;b=np.sin(2*np.pi*(62+4*k)*t)*np.exp(-t/.06)*.9
    return (x+b)*e+band(g.normal(0,1,len(t)),2500,6000)*.05*np.exp(-t/.2)
def clank(t0,f,d,n):
    t=T(n);x=np.zeros(len(t));u=t-t0;m=u>0
    for k in range(6): x[m]+=np.sin(2*np.pi*f*(1+.61*k+.13*k*k)*u[m])*np.exp(-u[m]/(d/(1+.5*k)))/(1+.6*k)
    return x
def rattle():
    n=.62;x=np.zeros(int(n*SR))
    for a in(.0,.085,.33,.415):
        t=T(n);u=t-a;m=u>0;y=np.zeros(len(t));y[m]=g.normal(0,1,m.sum())*np.exp(-u[m]/.018);x+=low(y,700)*2.2+clank(a,410,.03,n)*.16
    return x+low(g.normal(0,1,len(x)),140)*.5
def crash():
    s=5.2;t=T(s);x=low(g.normal(0,1,len(t)),190,3)*4*np.exp(-t/1.7)*np.clip(t/.05,0,1)
    for i in range(46):
        a=g.beta(1.1,2.6)*3.7;x+=clank(a,g.uniform(90,620),g.uniform(.1,.7),s)*g.uniform(.15,.75)*np.exp(-a/2.4)
        u=t-a;m=u>0;y=np.zeros(len(t));y[m]=g.normal(0,1,m.sum())*np.exp(-u[m]/g.uniform(.02,.12));x+=low(y,g.uniform(400,2600))*g.uniform(.6,2.2)*np.exp(-a/2.2)
    sc=np.zeros(len(t))
    for f in(870,1240,1730,2350): sc+=np.sin(2*np.pi*np.cumsum(f*(1+.05*low(g.normal(0,1,len(t)),14)*9))/SR)
    x+=sc*.2*np.clip(t/.2,0,1)*np.exp(-t/1.1)*(1+.6*low(g.normal(0,1,len(t)),30)*8);x+=band(g.normal(0,1,len(t)),900,6500)*1.3*np.clip((t-.9)/.25,0,1)*np.exp(-np.clip(t-1.1,0,9)/1.3)
    return x
save(hall(whistle(2.5),2.6,.34),'train_whistle');save(hall(whistle(.38),1.8,.3),'train_toot')
for k in range(3): save(hall(chuff(k),.7,.12),f'train_chuff{k+1}',.8)
save(rattle(),'train_rattle',.7);save(hall(crash(),2.4,.3),'train_crash',.97)
p=R+'/sounds.json';S=json.load(open(p))
def e(n,files,d): S[n]={"subtitle":f"subtitles.doctor_nowhere.{'train_whistle' if n=='train_toot' else n}","sounds":[{"name":f"doctor_nowhere:{f}","attenuation_distance":d} for f in files]}
e('train_whistle',['train_whistle'],260);e('train_toot',['train_toot'],220);e('train_chuff',['train_chuff1','train_chuff2','train_chuff3'],90);e('train_rattle',['train_rattle'],40);e('train_crash',['train_crash'],240)
json.dump(S,open(p,'w'),separators=(',',':'),ensure_ascii=False)
