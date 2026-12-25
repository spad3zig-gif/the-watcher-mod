"""Real recordings in place of the made-up effects. Sources (cloned next to this): tgstation, space-station-14, C-Dogs SDL. See SOUND-CREDITS.md. real_sounds.py <sources> [only...]"""
import sys,os,subprocess,numpy as np
from scipy.signal import butter,sosfilt,resample_poly,fftconvolve
SR=44100; R=sys.argv[1].rstrip('/')+'/'; T,S,C=R+'gh/tg/sound/',R+'gh/ss14/Resources/Audio/',R+'cdogs-sdl-data/x/usr/share/games/cdogs-sdl/sounds/'
A=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../src/main/resources/assets/doctor_nowhere/sounds/'); g=np.random.default_rng(11)
def dec(f): return np.frombuffer(subprocess.run(['ffmpeg','-loglevel','error','-i',f,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True,check=True).stdout,np.float32).astype(float)
def fl(x,lo=None,hi=None):
    if lo: x=sosfilt(butter(2,lo,'high',fs=SR,output='sos'),x)
    if hi: x=sosfilt(butter(2,hi,'low',fs=SR,output='sos'),x)
    return x
def ev(x,a,b): t=np.arange(len(x))/SR; return x*np.minimum(1,t/max(a,1e-3))*np.minimum(1,(len(x)/SR-t)/max(b,1e-3))
def r(f,sp=1.,a=0,b=None,lo=45,hi=None,fi=.003,fo=.04):
    x=dec((f if f[0]=='/' else T+f)+('' if f.endswith('.ogg') else '.ogg')); x=x[int(a*SR):int(b*SR) if b else None]; x=resample_poly(x,1000,int(1000*sp)) if sp!=1 else x; x=ev(fl(x,lo,hi),fi,fo); return x/(np.abs(x).max()+1e-9)
def mix(L,*p):
    o=np.zeros(int(L*SR))
    for x,t,v in p: i=int(t*SR); n=min(len(x),len(o)-i); o[i:i+n]+=x[:n]*v
    return ev(o,.002,.05)
def room(x,wet=.25,dec_=5.,tail=.9): n=int(tail*SR); ir=g.normal(0,1,n)*np.exp(-np.arange(n)/SR*dec_); ir=fl(ir,150,3500); y=fftconvolve(np.r_[x,np.zeros(n)],ir); y=y[:len(x)+n]; y/=np.abs(y).max()+1e-9; return np.r_[x,np.zeros(n)]+y*wet*np.abs(x).max()
W='effects/wounds/'; F='effects/footstep/'; SC='mobs/humanoids/human/scream/'; SN='mobs/humanoids/human/snore/'; V=S+'Voice/Vulpkanin/'; BF='effects/bodyfall/bodyfall'
def nails(t0,n,sp): return [(r('effects/writing_pen/writing_pen%d'%(2+2*(k%2)),sp*g.uniform(.85,1.1),lo=180,hi=7000),t0+k*g.uniform(.34,.52),g.uniform(.6,1)) for k in range(n)]
M=dict(
 gore1=lambda: mix(1.4,(r('effects/dismember',.85),0,1),(r(W+'blood1',.85),.10,.6),(r(W+'splatter',.8),.35,.35)), gore2=lambda: mix(2.2,(r(W+'blood3',.8),0,.9),(r('effects/goresplat',.9,.7,2.3),.12,1),(r('effects/butcher',.8),.05,.5)),
 crunch=lambda: mix(1.1,(r(W+'crackandbleed',.85),0,1),(r(W+'crack1',.8),.12,.7),(r(W+'crack2',.8),.34,.5)),
 **{'step%d'%k:(lambda k=k: mix(.42,(r(F+'woodbarefoot%d'%k,.80),0,1),(r(F+'wood%d'%k,.75,hi=1400),0,.35))) for k in (1,2,3,4)},
 breath1=lambda: r(S+'Effects/Gasp/deathgasp_2',.88,hi=7000,fi=.05,fo=.4), breath2=lambda: r(SN+'snore_male3',.72,hi=5200,fi=.1,fo=.5),
 cry1=lambda: room(r(SC+'malescream_1',.96),.10,8,.5), cry2=lambda: room(r(S+'Voice/Human/cry_male_3',.80),.08,8,.5), cry3=lambda: room(r(SC+'malescream_1',.84),.10,8,.5),
 creak1=lambda: room(r('effects/creak/creak2',.9,0,2.6,fo=.5),.10), creak2=lambda: room(r('effects/creak/creak3',.8,0,2.8,fo=.5),.10),
 scratch1=lambda: mix(3.2,*[(r('effects/writing_pen/writing_pen%d'%(4 if k%2 else 2),(1,.93,1.05)[k%3],lo=150),k*.52+.03,(1,.8,.95,.6,.9,.7)[k]) for k in range(6)]), scratch2=lambda: mix(3.2,*[(r('effects/writing_pen/writing_pen%d'%(2 if k%2 else 4),(.95,1.04,.9)[k%3],lo=150),k*.60+(.06 if k%2 else 0),(.7,1,.8,1,.6)[k]) for k in range(5)]),
 crawl=lambda: mix(3.9,*[(r(F+'carpetbarefoot%d'%(1+k%5),.85),.10+k*.47+g.uniform(-.05,.05),.9) for k in range(8)],*[(r('items/handling/cloth/cloth_pickup%d'%(1+k%4),.8,hi=6000),.28+k*.93,.5) for k in range(4)]),
 drag=lambda: mix(3.6,*[(r('effects/rustle/rustle%d'%(3 if k%2 else 5),.62,lo=120,hi=6000,fi=.10,fo=.3),k*1.05,.55) for k in range(3)],*[(r('items/handling/toolbelt_drop',.8,hi=5000),.12+k*1.05,.5) for k in range(3)],(r(BF+'1',.8,hi=2600),.0,.8),(r(BF+'2',.8,hi=2200),1.9,.5)),
 thud=lambda: mix(1.2,(r(BF+'1',.7),0,1),(r(BF+'4',.6,hi=900),.01,.6)),
 **{'knock%d'%q:(lambda q=q: room(mix(1.5+.1*q,*[(mix(.5,(r('items/bowl/bowl_drop1',.62*(1+.02*k),hi=3200),0,1),(r(S+'Effects/soft_thump',.8,hi=900),0,.7)),k*(.42,.30,.62)[q-1],(1,.92,1.1,.9)[k]) for k in range((3,4,3)[q-1])]),.16,7,.6)) for q in (1,2,3)},
 heartbeat=lambda: r('effects/health/fastbeat',.95,2.0,5.5,hi=900,fi=.02,fo=.1),
 mourner_scream=lambda: room(mix(2.9,(r(SC+'femalescream_3',.92),0,1),(r(SC+'femalescream_5',.86),1.75,.85)),.10,6,.7),
 kennel1=lambda: mix(3.0,(r(V+'dog_snarl1',.74),0,1),(r(V+'dog_growl2',.66),.7,.7)), kennel2=lambda: mix(3.0,(r(V+'dog_snarl2',.70),0,1),(r(V+'dog_growl3',.62),.8,.8)), kennel3=lambda: mix(3.2,(r(V+'dog_snarl3',.70),0,1),(r(V+'dog_growl6',.7),1.3,.7)),
 maw1=lambda: mix(2.6,(r(C+'hits/dog_growl/2',.55),0,1),(r(V+'dog_growl5',.6),.9,.9),(r(S+'Effects/Changeling/devour_windup',.9),.5,.4)), maw2=lambda: mix(3.0,(r(C+'hits/dog_growl/3',.48),0,1),(r(C+'hits/dog_growl/1',.45),1.2,.9),(r('effects/changeling_absorb/changeling_absorb7',.85),.3,.55)),
 swarm1=lambda: mix(3.4,*[(r('mobs/humanoids/moth/moth_chitter',g.uniform(.75,1.25)),k*.38+g.uniform(0,.15),g.uniform(.5,1)) for k in range(8)]), swarm2=lambda: mix(3.4,*[(r('mobs/humanoids/moth/moth_chitter',g.uniform(.6,1.4)),k*.27+g.uniform(0,.1),g.uniform(.4,1)) for k in range(11)],(r('mobs/non-humanoids/bee/bee_swarm',.8,fi=.3,fo=.4),.2,.35)))
if __name__=='__main__':
    k=int(.08*SR); loud=lambda x: np.sqrt(np.convolve(x**2,np.ones(k)/k,'valid').max()) if len(x)>k else np.sqrt((x**2).mean())
    for n,f in M.items():
        if sys.argv[2:] and n not in sys.argv[2:]: continue
        old=dec(A+n+'.ogg'); x=f(); x=x/loud(x)*loud(old); p=np.abs(x).max(); x=np.where(np.abs(x)<.7,x,np.sign(x)*(.7+.28*np.tanh((np.abs(x)-.7)/.28))) if p>.7 else x
        subprocess.run(['ffmpeg','-y','-loglevel','error','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-c:a','libvorbis','-q:a','5',A+n+'.ogg'],input=x.astype('<f4').tobytes(),check=True)
