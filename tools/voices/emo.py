"""Emotions. A reference per speaker and feeling: words somebody in that state would say, and a voice bent the way that state bends one."""
from newv import *
import newv
TEXT={
'calm':CALM,
'warm':"Hey! Look who it is! Oh, it is so good to see you, really. Come in, come in, sit down! We were just talking about you. Ha, you look great!",
'happy':"We did it! Oh my God, we actually did it! They're running, look at them, they're running! Ha! Come here, all of you, come here! We made it!",
'angry':"No! Don't you dare! You did this! You think I'm going to forget that? Get out of my sight, get out, before I do something about it!",
'firm':"Stop there. That's far enough. I'm not going to say it twice. Turn around, go back the way you came, and tell the others the same thing.",
'loud':LOUD,
'scared':"Oh God, oh God, did you see that? It's right there, it's right there! It looked at me! Please, we have to go, we have to go now, please!",
'hurt':"Ah! Oh God, it hurts! Please, please, somebody help me! I can't, I can't feel my leg! Don't leave me here, please!",
'sad':"He was right next to me. He was right there, and now he's just gone. I don't know what to tell his mother. I don't know what to say to anybody.",
'tired':"Yeah. It's over, I think. I don't know. I haven't slept in three days. Just let me sit here a minute. Then we'll go and count who's left.",
'soft':SOFT,
'hushed':"Listen, come here, closer. Don't look round. I heard something, and I'm not supposed to tell anybody. You didn't get this from me, all right?",
'worried':"Hey, hey, you're bleeding. Sit down. No, sit down, let me look at it. That's a lot, that is really a lot. How long have you been walking around like that?",
'mad':"Do you hear it? Do you? It's singing. It says my name, you know, it says it so nicely. No, no, no. Don't look at the wall. Never look at the wall."}
# speed for the first engine, then: how much higher, how much more it moves, how much brighter (dB an octave), how breathy, shake (Hz, amount), how much slower at the end
BEND={'calm':(1.0,1,1,0,1,0,0),'warm':(1.02,1.08,1.45,.8,1,0,0),'happy':(1.10,1.28,1.5,3,1,0,0),'angry':(1.12,1.30,1.35,5,.7,0,0),'firm':(1.05,1.05,.9,2.5,.9,0,0),'loud':(1.15,1.36,1.3,5,.8,0,0),
'scared':(1.20,1.34,1.25,1.5,1.5,7,.035),'hurt':(1.0,1.26,1.5,2.5,1.4,5.5,.045),'sad':(.86,.95,.65,-3,1.4,4.5,.018),'tired':(.86,.90,.6,-3,1.3,0,0),'soft':(.92,.94,.8,-2.5,1.5,0,0),'hushed':(1.02,.97,.9,-2,1.6,0,0),'worried':(1.06,1.10,1.15,.5,1.25,0,0),'mad':(.93,1.10,1.8,-.5,1.3,3.1,.05)}
def bend(x,up,move,tilt,air,hz,much):
    x=np.ascontiguousarray(x,dtype=np.float64);f0,t=pw.harvest(x,SR,f0_floor=60,f0_ceil=600);sp=pw.cheaptrick(x,f0,t,SR);ap=pw.d4c(x,f0,t,SR);v=f0>0;m=np.exp(np.log(f0[v]).mean());g=f0.copy();g[v]=m*up*(f0[v]/m)**move
    if much:
        r=np.random.default_rng(3);w=np.interp(t,np.arange(0,t[-1]+1,.12),r.normal(0,1,len(np.arange(0,t[-1]+1,.12))));g[v]*=(1+much*np.sin(2*np.pi*hz*t+w)+much*.5*w)[v]
    h=np.linspace(0,SR/2,sp.shape[1]);sp=sp*10**(tilt*np.log2(np.clip(h,500,5000)/1000)/10)[None,:];ap=np.clip(ap**(1/air),0,1)
    if much:sp*=(1+much*4*np.sin(2*np.pi*hz*t+1.3))[:,None]**2
    return pw.synthesize(np.clip(g,0,560),sp,ap,SR)
def ref(v,mood,sp=1.0):
    k=(v,mood)
    if k not in REFS:
        p=f'refs2/{v}_{mood}.wav'
        if not os.path.exists(p):
            os.makedirs('refs2',exist_ok=True);s,up,mv,ti,ai,hz,mu=BEND[mood];x=kok(TEXT[mood],v,s)
            if mood!='calm':x=bend(x,up,mv,ti,ai,hz,mu)
            sf.write(p,n1(x)*.8,SR)
        REFS[k]=sf.read(p)[0]
    return REFS[k]
newv.ref=ref
SV=None
def feels(x):
    """What somebody who only heard the voice would call it: (words, feeling)."""
    global SV
    if SV is None:
        d='sv/'+os.listdir('sv')[0]+'/';SV=sherpa_onnx.OfflineRecognizer.from_sense_voice(model=d+'model.int8.onnx',tokens=d+'tokens.txt',num_threads=1,use_itn=False,language='en')
    s=SV.create_stream();y=np.r_[np.zeros(3200),n1(x)*.7,np.zeros(3200)];s.accept_waveform(SR,y.astype(np.float32));SV.decode_stream(s);r=s.result;return r.text,r.emotion.strip('<|>')
def shape(x):
    f0,t=pw.harvest(np.ascontiguousarray(x,dtype=np.float64),SR,f0_floor=60,f0_ceil=600);v=f0>0;S=np.abs(np.fft.rfft(x))**2;h=np.fft.rfftfreq(len(x),1/SR)
    if v.sum()<5:return 0,0,0
    s=12*np.log2(f0[v]/np.median(f0[v]));return float(np.median(f0[v])),float(s.std()),float(10*np.log10(S[(h>1000)&(h<5000)].sum()/S[(h>100)&(h<1000)].sum()))
