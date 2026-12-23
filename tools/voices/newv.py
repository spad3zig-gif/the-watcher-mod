"""The new voices: same people, a more natural engine, and speech that is written the way people talk."""
from eng import *
import soundfile as sf,re,zlib,difflib,pyworld as pw
from scipy.signal import butter,sosfilt,sosfiltfilt
SR=24000
K=None
def kok(s,v,sp=1.0):
    global K
    if K is None:K=Kokoro('kokoro-v1.0.onnx','voices-v1.0.bin')
    a,_=K.create(s,voice=v,speed=sp,lang='en-gb' if v[0]=='b' else 'en-us');return np.asarray(a,float)
def f(x,lo=None,hi=None,o=2):
    if lo:x=sosfilt(butter(o,lo,'hp',fs=SR,output='sos'),x)
    if hi:x=sosfilt(butter(o,hi,'lp',fs=SR,output='sos'),x)
    return x
def n1(x):return x/max(1e-6,np.abs(x).max())
# ---- how people actually say it
C=[(r"\b([Dd]o|[Dd]oes|[Dd]id|[Ii]s|[Aa]re|[Ww]as|[Ww]ere|[Hh]as|[Hh]ad|[Ww]ould|[Cc]ould|[Ss]hould) not\b",r"\1n't"),(r"\b([Hh]ave) not\b",r"\1n't"),(r"\b([Cc])annot\b",r"\1an't"),(r"\b([Ww])ill not\b",r"\1on't"),
(r"\b([Ll])et us\b(?! (?:go|in|out)\b)",r"\1et's"),(r"\bI am (?=[A-Za-z])",r"I'm "),(r"\b([Yy]ou|[Ww]e|[Tt]hey) are (?=[A-Za-z])",r"\1're "),(r"\b([Hh]e|[Ss]he|[Ii]t|[Tt]hat|[Tt]here|[Ww]hat|[Ww]ho|[Ww]here) is (?=[A-Za-z])",r"\1's "),
(r"\b(I|[Yy]ou|[Ww]e|[Tt]hey|[Hh]e|[Ss]he|[Ii]t) will (?=[A-Za-z])",r"\1'll "),(r"\b(I|[Yy]ou|[Ww]e|[Tt]hey) would (?=[A-Za-z])",r"\1'd "),(r"\b(I|[Yy]ou|[Ww]e|[Tt]hey) have (?=(?:been|seen|heard|got|never|already|done|walked|lost|had|watched|read|eaten|slept|found|kept|told|not|only|come|gone|buried|met|known|given|forgotten|stopped|started|run|taken|left|won|made)\b)",r"\1've ")]
KEEP=re.compile(r"\b((?:what|where|who|how|why|whatever|wherever|whoever|when|which|than|as) (?:it|he|she|that|there|you|we|they|I)) (is|are|am|will|would|have)\b",re.I)
def spoken(s):
    s=KEEP.sub(r"\1_\2",s) # "I know what it is now" is never "what it's now"
    for a,b in C:s=re.sub(a,b,s)
    return s.replace("_"," ")
# ---- who is talking, and in what state
CALM="Well, I don't know. We had about nine people out there last night, and, uh, only four of them came back. You tell me what that sounds like. I'm not going to stand here and pretend it was the weather."
LOUD="Get down! Get down, now! They're coming round the back! Come on, move, move! I can't hold this on my own! Somebody get over here!"
SOFT="Shh. Keep your voice down. I don't think it's gone. I think it's still standing out there, by the trees. Just stay with me. We'll wait until it gets light."
HURT="Oh God. Please. Please don't leave me here. It hurts. I can't feel my hands. Is somebody there? Please, just talk to me."
def effort(x,up,tilt):
    """Raising your voice is not turning it up: it goes higher, moves more and gets brighter."""
    x=np.ascontiguousarray(x,dtype=np.float64);f0,t=pw.harvest(x,SR,f0_floor=60,f0_ceil=600);sp=pw.cheaptrick(x,f0,t,SR);ap=pw.d4c(x,f0,t,SR)
    v=f0>0;m=np.exp(np.log(f0[v]).mean());g=f0.copy();g[v]=m*up*(f0[v]/m)**1.25
    hz=np.linspace(0,SR/2,sp.shape[1]);sp=sp*10**(tilt*np.log2(np.clip(hz,500,5000)/1000)/10)[None,:]
    return pw.synthesize(g,sp,ap*0.9,SR)
REFS={}
def ref(v,mood,sp=1.0):
    k=(v,mood)
    if k not in REFS:
        p=f'refs/{v}_{mood}.wav'
        if not os.path.exists(p):
            os.makedirs('refs',exist_ok=True)
            if mood=='loud':x=effort(kok(LOUD,v,1.15),1.32,4.5)
            elif mood=='soft':x=f(effort(kok(SOFT,v,.92),.94,-2.5),70)
            elif mood=='hurt':x=effort(kok(HURT,v,.95),1.16,1)
            else:x=kok(CALM,v,sp)
            sf.write(p,n1(x)*.8,SR)
        REFS[k]=sf.read(p)[0]
    return REFS[k]
# ---- checking that it said what was written
ASR=None
def heard(x):
    global ASR
    if ASR is None:
        d='asr/'+os.listdir('asr')[0]+'/'
        ASR=sherpa_onnx.OfflineRecognizer.from_moonshine(preprocessor=d+'preprocess.onnx',encoder=d+'encode.int8.onnx',uncached_decoder=d+'uncached_decode.int8.onnx',cached_decoder=d+'cached_decode.int8.onnx',tokens=d+'tokens.txt',num_threads=1)
    s=ASR.create_stream();y=np.r_[np.zeros(4800),n1(x)*.7,np.zeros(4800)];s.accept_waveform(SR,y.astype(np.float32));ASR.decode_stream(s);return s.result.text
W=lambda s:re.sub(r"[^a-z0-9 ]","",s.lower().replace("-"," ").replace("'","")).split()
def right(a,b):return difflib.SequenceMatcher(None," ".join(W(a)),W(b) and " ".join(W(b)) or "").ratio()
def trim(x):
    e=np.convolve(np.abs(x),np.ones(480)/480,'same');q=np.where(e>.012*np.abs(x).max()+1e-4)[0]
    if len(q)==0:return x
    return x[max(0,q[0]-900):q[-1]+2600]
T=None
def speak(s,v,mood='calm',tries=4,steps=5,temp=.75,threads=2):
    global T
    if T is None:T=pocket(threads)
    best=None
    for i in range(tries):
        x,sr=say(T,s,ref(v,mood),seed=zlib.crc32((s+v).encode())%9999+i,steps=steps,temp=temp);x=trim(x)
        r=right(s,heard(x));sec=len(x)/SR;n=len(s)
        if sec>n/6.5+1.6:r-=.25 # wandered off
        if best is None or r>best[0]:best=(r,x)
        if r>.93:break
    return best[1],best[0]
def room(x,wet=.10,size=.22):
    """Being in the same place as whoever is listening: a few early reflections, very quiet."""
    g=np.random.default_rng(7);q=np.arange(int(size*SR))/SR;i=f(g.normal(0,1,len(q)),250,5000)*np.exp(-9*q/size);n=len(x)+len(i);w=np.fft.irfft(np.fft.rfft(x,n)*np.fft.rfft(i,n),n);return np.pad(n1(x),(0,len(i)))+wet*n1(w)
def level(x):
    """Gentle compression, so quiet words survive distance."""
    x=n1(x);e=np.sqrt(np.maximum(sosfiltfilt(butter(1,12,'lp',fs=SR,output='sos'),x*x),1e-7));return n1(x*(np.maximum(e,.02)/.25)**-.35)
def radio(x,noise=.012):
    x=f(level(x),280,4200,2);x=np.tanh(1.5*n1(x));g=np.random.default_rng(3);return n1(x)+noise*n1(f(g.normal(0,1,len(x)),500,4500))
