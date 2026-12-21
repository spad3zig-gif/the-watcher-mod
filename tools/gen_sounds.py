"""Synthesises every sound in the mod. No samples used. Mono, so Minecraft can position them."""
import numpy as np, subprocess, os, json
from scipy.signal import butter,sosfilt
SR=44100; OUT=os.path.join(os.path.dirname(__file__),'..','src/main/resources/assets/doctor_nowhere/sounds'); os.makedirs(OUT,exist_ok=True)
rng=np.random.default_rng(1983)
t=lambda s:np.arange(int(SR*s))/SR
no=lambda s:rng.normal(0,1,int(SR*s))
def f(x,lo=None,hi=None):
    if lo: x=sosfilt(butter(2,lo,'hp',fs=SR,output='sos'),x)
    if hi: x=sosfilt(butter(2,hi,'lp',fs=SR,output='sos'),x)
    return x
def env(n,a,r): e=np.ones(n);A=int(a*SR);Q=int(r*SR);e[:A]=np.linspace(0,1,A)**2;e[-Q:]*=np.linspace(1,0,Q)**2;return e
def at(L,parts):
    x=np.zeros(int(L*SR))
    for o,p in parts: i=int(o*SR);n=min(len(p),len(x)-i);x[i:i+n]+=p[:n]
    return x
def verb(x,s=1.2,m=.35):
    ir=f(no(s),200,3500)*np.exp(-t(s)*5/s);n=len(x)+len(ir);y=np.fft.irfft(np.fft.rfft(x,n)*np.fft.rfft(ir,n),n);y/=max(1e-9,abs(y).max());return np.pad(x,(0,n-len(x)))/max(1e-9,abs(x).max())*(1-m)+y*m
def fm(sec,base,dev,rate): return 2*np.pi*np.cumsum(base+dev*f(no(sec),None,rate)/.02*.2)/SR
def save(n,x,peak):
    x=x-x.mean();x=x/abs(x).max()*peak;x[-400:]*=np.linspace(1,0,400);x[:60]*=np.linspace(0,1,60)
    subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-c:a','libvorbis','-q:a','4',f'{OUT}/{n}.ogg'],input=x.astype('<f4').tobytes(),check=True)
hit=lambda fr,s,d:np.sin(2*np.pi*fr*t(s)*(1-.15*t(s)))*np.exp(-t(s)*d)+f(no(s),None,900)*np.exp(-t(s)*d*2)*.8
for k in(1,2,3): save(f'knock{k}',verb(at(1.6,[(i*(.34+.05*k)+.02*rng.random(),hit(150+12*k,.3,24)*(1-.12*i)) for i in range(2+k%2+1)]),.7,.25),.7)
for k in(1,2,3,4): save(f'step{k}',at(.35,[(0,hit(80+9*k,.2,32)),(.05,f(no(.2),900,4200)*np.exp(-t(.2)*26)*.35)]),.5)
def breath(s,lo,hi): 
    e=np.sin(np.pi*t(s)/s)**1.6; return f(no(s),lo,hi)*e
save('breath1',at(4.4,[(0,breath(1.6,500,2200)),(1.9,breath(2.2,250,1300)*.9)]),.4)
save('breath2',at(4.2,[(0,breath(1.2,700,2600)),(1.4,breath(2.6,200,1000)*(1+.5*np.sign(np.sin(2*np.pi*23*t(2.6)))))]),.4)
x=f(no(8),18,70);save('rumble',x*env(len(x),2,3)*(1+.4*np.sin(2*np.pi*.4*t(8))),.85)
def static(s): 
    x=f(no(s),500,5000)*(.5+.5*np.kron(rng.random(int(s*18)+1),np.ones(SR//18+1))[:int(s*SR)]); return x
def voice(s,b): # wordless formant murmur
    ph=2*np.pi*np.cumsum(b*(1+.12*np.sin(2*np.pi*2.7*t(s))+.05*np.sin(2*np.pi*.9*t(s))))/SR; src=np.sign(np.sin(ph))*.5+np.sin(ph)
    a=f(src,350,800)+.7*f(src,1000,1700); return a*np.clip(np.sin(2*np.pi*3.1*t(s)+2*np.sin(2*np.pi*.7*t(s)))+.2,0,1)
x=static(5)*.35+f(voice(5,92),300,2600)*.9;save('radio1',x*env(len(x),.1,.8),.55)
x=static(6)*.45+np.sin(2*np.pi*440*t(6))*(np.sin(2*np.pi*.8*t(6))>.55)*.35+f(voice(6,71),300,2200)*.7;save('radio2',x*env(len(x),.1,.8),.55)
x=at(7,[(0,np.sin(2*np.pi*853*t(1.4))*.4+np.sin(2*np.pi*611*t(1.4))*.4),(1.7,np.sin(2*np.pi*853*t(1.4))*.4+np.sin(2*np.pi*611*t(1.4))*.4),(3.2,static(3.6)*.4+f(voice(3.6,64),250,1900)*.9)]);save('broadcast',f(x,200,3600),.6)
def creak(s,b): 
    r=b*(1+.7*np.sin(np.pi*t(s)/s)+.2*f(no(s),None,6)/.02*.1); ph=np.cumsum(r)/SR; p=np.diff(np.floor(ph),prepend=0); return f(np.convolve(p,np.sin(2*np.pi*520*t(.03))*np.exp(-t(.03)*150))[:int(s*SR)],150,3200)*env(int(s*SR),.1,.3)
save('creak1',verb(creak(1.7,38),.8,.3),.6);save('creak2',verb(creak(2.4,24),.8,.3),.6)
def whisper(s): 
    g=np.clip(np.sin(2*np.pi*4.3*t(s)+3*np.sin(2*np.pi*1.1*t(s))),0,1)**.7; return (f(no(s),1800,6500)+.5*f(no(s),700,1500))*g*env(int(s*SR),.1,.5)
save('whisper1',verb(whisper(2.4),1.4,.4),.4);save('whisper2',verb(whisper(3.2),1.4,.4),.4)
def bug(s,c,r): return f(no(s)*.4+np.sin(2*np.pi*c*t(s)),c*.6,c*1.6)*(np.sin(2*np.pi*r*t(s))>.1)*(.6+.4*np.sin(2*np.pi*.7*t(s)))*env(int(s*SR),.4,.7)
save('swarm1',bug(4,2900,31)+.6*bug(4,3700,43),.4);save('swarm2',at(1.6,[(rng.random()*1.3,f(no(.03),1500,6000)*np.exp(-t(.03)*120)) for _ in range(34)]),.5)
s=4.5;ph=fm(s,46,5,4);x=np.sin(ph)+.6*np.sin(2.02*ph)+.4*np.sin(3.97*ph);save('skybound1',verb(f(x,None,700)*env(len(x),1.4,2)+creak(s,17)*.5,2,.4),.8)
s=5;ph=fm(s,61,9,3);x=(np.sin(ph)+.5*np.sin(3.01*ph))*env(int(s*SR),.9,3);save('skybound2',verb(x,2.4,.5),.75)
s=5;x=sum(np.sin(2*np.pi*q*t(s)+i)/(1+i*.4) for i,q in enumerate((523,554.4,1046,1109,1567)))*(.7+.3*np.sin(2*np.pi*5.5*t(s)))*env(int(s*SR),2,1.5)+f(no(s),4000)*.12*env(int(s*SR),2,1.5);save('daystar',x,.4)
s=6;x=sum(np.sin(2*np.pi*q*t(s)) for q in(55,58.3,82.4,87.3))*env(int(s*SR),2.5,2)+f(no(s),None,240)*2*env(int(s*SR),2.5,2);save('drone',x,.6)
s=1.8;x=sum(np.sin(2*np.pi*np.cumsum(q*(1+.02*t(s)))/SR) for q in(311,329.6,349,622,659))*env(int(s*SR),.02,1.6)+f(no(s),900,5000)*np.exp(-t(s)*6);save('sting',verb(x,1.6,.35),.65)
save('heartbeat',at(3.6,[(i*.9+o,hit(52,.25,20)*a) for i in range(4) for o,a in((0,1),(.22,.7))]),.8)
save('vanish',(lambda x:x[::-1])(verb(f(no(.9),300,3000)*np.exp(-t(.9)*6),.6,.4)),.45)
save('child_hum',verb(at(5.5,[(i*.62,np.sin(2*np.pi*q*t(.6)+.4*np.sin(2*np.pi*5*t(.6)))*env(int(.6*SR),.08,.2)*.6) for i,q in enumerate((392,466,440,370,392,311,294,277))]),1.8,.5),.35)
G=dict(knock=3,step=4,breath=2,rumble=0,radio=2,broadcast=0,creak=2,whisper=2,swarm=2,skybound=2,daystar=0,drone=0,sting=0,heartbeat=0,vanish=0,child_hum=0)
far={'skybound':48,'rumble':32,'radio':32,'swarm':32}
def e(n,g): d=dict(name=f'doctor_nowhere:{n}'); d.update({'attenuation_distance':far[g]} if g in far else {}); return d
json.dump({g:dict(subtitle=f'subtitles.doctor_nowhere.{g}',sounds=[e(f'{g}{i+1}',g) for i in range(k)] if k else [e(g,g)]) for g,k in G.items()},open(OUT+'/../sounds.json','w'),indent=2)
