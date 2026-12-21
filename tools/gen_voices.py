"""Speaks every line with a formant synthesiser (espeak-ng) and pushes it through a worn-out emergency-broadcast chain.
All wording is original and nothing is sampled. Deliberately contains no real alert header tones or attention signal."""
import ctypes, espeakng_loader as l, numpy as np, subprocess, os, json, re, sys
from concurrent.futures import ThreadPoolExecutor
from scipy.signal import butter,sosfilt,resample_poly
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','src/main/resources/assets/doctor_nowhere/');OUT=R+'sounds/voice/';os.makedirs(OUT,exist_ok=True)
L=ctypes.CDLL(l.get_library_path());L.espeak_Initialize(2,0,l.get_data_path().encode(),0);SR0=22050;SR=44100;buf=[]
CB=ctypes.CFUNCTYPE(ctypes.c_int,ctypes.POINTER(ctypes.c_short),ctypes.c_int,ctypes.c_void_p)
@CB
def cb(w,n,e):
    if w and n: buf.append(np.ctypeslib.as_array(w,(n,)).copy())
    return 0
L.espeak_SetSynthCallback(cb)
def tts(text,voice='en-us',rate=130,pitch=30,rng=12,gap=2):
    buf.clear();assert L.espeak_SetVoiceByName(voice.encode())==0,voice
    for k,v in((1,rate),(3,pitch),(4,rng),(7,gap)): L.espeak_SetParameter(k,v,0)
    b=text.encode();L.espeak_Synth(b,len(b)+1,0,0,0,1,None,None);L.espeak_Synchronize()
    x=np.concatenate(buf).astype(float)/32768;nz=np.flatnonzero(abs(x)>.004);return resample_poly(x[nz[0]:nz[-1]+800],2,1)
G=np.random.default_rng(1963)
def f(x,lo=None,hi=None,o=4):
    if lo: x=sosfilt(butter(o,lo,'hp',fs=SR,output='sos'),x)
    if hi: x=sosfilt(butter(o,hi,'lp',fs=SR,output='sos'),x)
    return x
def speed(x,k): n=int(len(x)/k);return np.interp(np.arange(n)*k,np.arange(len(x)),x)
def broadcast(x,worn=.5):
    """Telephone band, sample-and-hold, coarse quantising, clipping, mains hum, hiss and drop-outs."""
    x=x/abs(x).max();t=np.arange(len(x))/SR
    x=f(x,320,3100);h=5;y=np.repeat(x[::h],h)[:len(x)];y=np.round(np.tanh(y*3.2)*22)/22;y=f(y,280,3600,2)
    warble=np.interp(t,np.arange(0,t[-1]+.4,.2)[:int(t[-1]/.2)+3],1-worn*.55*(G.random(int(t[-1]/.2)+3)>.86)) if len(x)>SR*.4 else 1
    y=y*warble; pad=int(.12*SR);y=np.r_[np.zeros(pad),y,np.zeros(pad)];t=np.arange(len(y))/SR
    n=f(G.normal(0,1,len(y)),600,4200,2); y=y+.035*(1+worn)*n+.03*np.sign(np.sin(2*np.pi*60*t))*.6+.02*np.sin(2*np.pi*120*t)
    for _ in range(int(len(y)/SR*5*worn)): i=G.integers(0,len(y)-90);y[i:i+60]+=G.normal(0,.5,60)*np.exp(-np.arange(60)/14)
    return y
def verb(x,s,m):
    i=f(G.normal(0,1,int(s*SR)),200,3000,2)*np.exp(-5*np.arange(int(s*SR))/SR/s);n=len(x)+len(i);w=np.fft.irfft(np.fft.rfft(x,n)*np.fft.rfft(i,n),n);return np.pad(x,(0,len(i)))/abs(x).max()*(1-m)+w/abs(w).max()*m
def mix(*p):
    n=max(o+len(x) for o,x in p);y=np.zeros(n)
    for o,x in p:y[o:o+len(x)]+=x/abs(x).max()
    return y
V=lambda **k:k
def witness(s): return broadcast(tts(s,rate=122,pitch=24,rng=6,gap=3),.5)
def swarm(s):
    x=tts(s,'en-us+croak',165,62,40,0);t=np.arange(len(x))/SR;return broadcast(x*(np.sin(2*np.pi*37*t)>-.2)+.35*x*np.sin(2*np.pi*870*t),.7)
def remnant(s): a=tts(s,'en-us+whisper',112,40,18,4);b=tts(s,'en-us+f2',112,58,14,4);return verb(broadcast(mix((0,a*1),(int(.05*SR),b)),.45),1.3,.3)
def sky(s): x=speed(tts(s,'en-us',150,8,4,6),.6);return verb(broadcast(mix((0,x),(int(.03*SR),speed(x,.985))),.4),2.2,.4)
def day(s): x=tts(s,'en-us+f4',118,66,3,4);t=np.arange(len(x))/SR;return broadcast(x*(1+.25*np.sin(2*np.pi*6*t))+.12*abs(x).max()*np.sin(2*np.pi*1046*t),.25)
def maw(s): x=speed(tts(s,'en-us+croak',190,20,30,0),.72);t=np.arange(len(x))/SR;return broadcast(np.tanh(6*x/abs(x).max())*(.65+.35*np.sign(np.sin(2*np.pi*29*t))),.9)
def choir(s):
    v=[('en-us',28),('en-us+f3',60),('en-us+m3',12),('en-us+f1',80),('en-us+croak',40),('en-us+f5',95)];return verb(broadcast(mix(*[(int(G.uniform(0,.09)*SR),tts(s,q,118,p,8,3)) for q,p in v]),.5),1.6,.3)
def tenant(s): x=tts(s,'en-us+m5',138,44,75,1);r=tts(s,'en-us+m5',138,44,75,1)[::-1];return broadcast(mix((0,x))+.16*np.interp(np.arange(len(x)),np.arange(len(r)),r)/abs(r).max(),.5)
def eas(s): return broadcast(tts(s,rate=128,pitch=34,rng=9,gap=4),.35)
KEYS=['idle1','idle2','idle3','idle4','hunt1','hunt2','who','why','where','leave','hello','other']
LINES=dict(
 pale_witness=(witness,["Remain where you are. You are already being observed.","Do not blink during this message.","This station can see your house.","There is no one behind you. That is what I am here to correct.","Observation has ended. Collection has begun.","You looked away. Thank you.","I am the one you noticed.","Because you looked first.","Closer than the last time you checked.","You may close your eyes. I will not.","Good evening. Please face forward.","Your question has been seen."]),
 hollow_swarm=(swarm,["Warm husk. Warm husk walking.","Chaff day is come. Chaff day is come.","Seven of us in the wall. Six now. You kept one.","We ate the field, and the field said thank you.","Run, husk. Running makes it soft.","Open. Open. Open. Open.","We are what was in the wheat.","Hungry has no why.","In your ear. In your ear. In your ear.","No leaving. Only husking.","Hello warm. Hello hollow soon.","Talking. The meat is talking."]),
 the_remnant=(remnant,["You moved the bed. I liked it where it was.","I only came back for my things.","I kept the room exactly how you had it.","You left without saying goodbye, so I stayed.","You should not have come home.","Lie down. It is your turn to be remembered.","I lived here before you built it.","Somebody has to stay.","Every room you have ever slept in.","I did leave. It did not work.","You remembered me. Nobody does.","Please keep talking. It has been so quiet."]),
 skybound=(sky,["Small.","Tall now. Was not.","Walk. I will too.","The trees are only pretending.","Stop. Running.","Down. To me.","Root.","It grew.","Between.","No.","Little one.","Louder."]),
 daystar=(day,["There is no shade where you are standing.","It is noon again. It is still noon.","Your shadow left some time ago.","Please do not look away. It is dark when you look away.","Hold still. You are nearly bright enough.","The burning is normal. The burning is normal.","I am what the window was for.","Someone must stay lit.","Directly above you.","There is no evening scheduled.","Good morning. Good morning. Good morning.","Look up when you speak to me."]),
 the_maw=(maw,["I can hear you being quiet.","You smell like stairs.","I had a name. I ate it.","Come down here. Come down here.","There you are!","Run! Run! Run! I like the running!","Teeth.","Because you are not inside me.","Under. Under. Under.","Leave! Yes! Run!","Closer. Say it closer.","Your voice has bones in it."]),
 the_choir=(choir,["We were eleven people. Now we agree.","There is room for one more.","Sing the low part. We lost the low part.","Do not be afraid. We were afraid, and look at us.","Join us. Join us. Join us.","Open your mouth. We will do the rest.","We are everyone who answered.","It is very lonely, being one.","All around you, soon.","Nobody has left. Nobody can.","Hello. Hello. Hello. Hello.","We used to sound like that."]),
 the_tenant=(tenant,["I have been living in your walls. The rent is due.","Is this your front door? It is not anymore.","Do not turn around. It ruins my surprise.","I practiced your face. I put it on wrong.","Knock knock.","I am coming in now.","I am from downstairs. You have no downstairs.","The house asked me to.","Right behind the door you did not close.","You first. I insist.","Oh, you are home early.","Ha. Ha. Ha. Ha. Ha."]),
 dream=(lambda s:verb(broadcast(tts(s,'en-us+f3',118,40,8,4),.35),1.8,.3),["You did not survive. Please do not be alarmed. You are being kept.","Welcome back. Your room is ready. Your room is always ready.","You cannot die here. Others have tried.","Again. From the beginning. Again.","You have been in this room before. You will be in this room before.","Somebody is walking toward the light. It is not you.","Please return to the party. The party is still going.","If you hear humming, follow it. If you hear walking, do not.","You are awake. You are awake. You are nearly awake.","Visiting hours are over. You may go home for now."]),
 broadcast=(eas,["This is not a test. This is not a test.","The following message is for one resident only.","Residents should remain indoors and away from windows.","If someone you know is standing outside, they are not.","Do not open the door. It has learned to knock.","Do not look at the figure in the field. It has asked us to tell you this.","The following resident has been selected.","Remain in your home. It is already there.","This message will not repeat. There will be no one to repeat it."]))
def save(n,x,peak=.72):
    x=x-x.mean();x=x/abs(x).max()*peak;x[:200]*=np.linspace(0,1,200);x[-600:]*=np.linspace(1,0,600)
    subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-ar','22050','-c:a','libvorbis','-q:a','3',OUT+n+'.ogg'],input=x.astype('<f4').tobytes(),check=True);return round(len(x)/SR*20)
S=json.load(open(R+'sounds.json'));S={k:v for k,v in S.items() if not k.startswith('voice.')};T={}
for who,(fx,lines) in LINES.items():
    ks=KEYS if who not in('broadcast','dream') else ['enter1','enter2','loop1','loop2','loop3','idle1','idle2','idle3','wake1','wake2'] if who=='dream' else [f'line{i+1}' for i in range(len(lines))];assert len(ks)==len(lines),who
    for k,s in zip(ks,lines): n=f'{who}_{k}';T[f'{who}.{k}']=dict(text=s,ticks=save(n,fx(s)));S[f'voice.{who}.{k}']=dict(sounds=[dict(name='doctor_nowhere:voice/'+n,stream=False,attenuation_distance=40 if who!='skybound' else 80)])
for c in 'abcdefghijklmnopqrstuvwxyz0123456789':
    T['spell.'+c]=dict(text=c,ticks=save('spell_'+c,eas(c.upper()+'.')));S['voice.spell.'+c]=dict(sounds=[dict(name='doctor_nowhere:voice/spell_'+c)])
# creature noises for the new three
t=lambda s:np.arange(int(s*SR))/SR
def shriek(s,b,sp,wob):
    q=t(s);ph=2*np.pi*np.cumsum(b*(1+sp*np.sin(np.pi*q/s))*(1+.05*np.sin(2*np.pi*wob*q)+.03*f(G.normal(0,1,len(q)),None,40,2)/.03))/SR;x=np.tanh(3*(np.sin(ph)+.6*np.sin(2.01*ph)+.5*np.sin(3.03*ph)+.4*np.sin(ph*.5)))+.5*f(G.normal(0,1,len(q)),900,6000,2);return x*np.sin(np.pi*np.clip(q/s*1.02,0,1))**.45
OLD=OUT;OUT=R+'sounds/'
save('maw1',verb(shriek(1.6,310,.9,31),.9,.25),.8);save('maw2',verb(shriek(2.1,190,1.3,24)*(.6+.4*np.sign(np.sin(2*np.pi*21*t(2.1)))),.9,.25),.8)
save('choir1',verb(mix(*[(int(G.uniform(0,.25)*SR),shriek(2.6,b,.35,5+i)) for i,b in enumerate((220,277,311,415,466,622))]),2,.35),.85)
q=t(2.4);save('tenant1',verb(mix(*[(int(o*SR),np.convolve(G.normal(0,1,int(.05*SR))*np.exp(-np.arange(int(.05*SR))/90),np.sin(2*np.pi*(700+300*G.random())*t(.02))*np.exp(-t(.02)*250))) for o in np.cumsum(G.uniform(.03,.22,15))]),.7,.3),.75)
def squelch(s,k): return sum((np.pad(f(G.normal(0,1,int(.16*SR)),250,G.uniform(900,2600),2)*np.exp(-t(.16)*G.uniform(14,40))*np.sin(2*np.pi*G.uniform(18,60)*t(.16))**2,(o,int(s*SR)-o-int(.16*SR))) for o in (G.uniform(0,s-.2,k)*SR).astype(int)))
save('gore1',verb(squelch(1.1,14)+.7*np.pad(f(G.normal(0,1,int(.3*SR)),None,240,2)*np.exp(-t(.3)*13)*4,(0,int(1.1*SR)-int(.3*SR))),.3,.15),.8);save('gore2',verb(squelch(1.7,24),.3,.15),.75)
q=t(7);save('dream_hum',(.7*np.sin(2*np.pi*120*q)+.35*np.sin(2*np.pi*240.4*q)+.2*np.sin(2*np.pi*359.7*q)+.5*f(G.normal(0,1,len(q)),90,420,2))*np.minimum(1,np.minimum(q/1.2,(7-q)/1.2)),.4)
q=t(4.5);save('way_out',verb(sum(np.sin(2*np.pi*b*q+i)*np.clip(np.sin(np.pi*np.clip((q-i*.35)/3.2,0,1)),0,1) for i,b in enumerate((392,493.9,587.3,740,987.8))),2,.4),.6)
for k,n,a in(('gore',2,16),('dream_hum',0,16),('way_out',0,32)): S[k]=dict(subtitle='subtitles.doctor_nowhere.'+k,sounds=[dict(name='doctor_nowhere:'+k+(str(i+1) if n else ''),attenuation_distance=a) for i in range(max(1,n))])
S['maw']=dict(subtitle='subtitles.doctor_nowhere.maw',sounds=[dict(name=f'doctor_nowhere:maw{i}',attenuation_distance=40) for i in(1,2)]);S['choir']=dict(subtitle='subtitles.doctor_nowhere.choir',sounds=[dict(name='doctor_nowhere:choir1',attenuation_distance=48)]);S['tenant']=dict(subtitle='subtitles.doctor_nowhere.tenant',sounds=['doctor_nowhere:tenant1'])
json.dump(S,open(R+'sounds.json','w'),indent=1);json.dump(T,open(R+'voices.json','w'),indent=1);print(len(T),'lines',round(sum(v['ticks'] for v in T.values())/20),'seconds')
