"""Every line, said by its own speaker in the state they would be in. rec3.py <shard> <shards> [only] ; writes rec/<key>.ogg and rec_<shard>.json"""
import sys
from emo import *
import newv,multiprocessing as mp
OUT='rec/'
P={'collectors':('am_onyx','af_kore'),'forsaken':('bm_fable','af_nicole'),'free_camps':('am_michael','af_sarah'),'ninth_division':('am_eric','af_river'),'lantern_guard':('bm_lewis','bf_lily'),'salt_republic':('am_liam','af_jessica'),'hollow_crown':('bm_george','bf_isabella'),
'vesper_institute':('bm_daniel','bf_alice'),'ironmouth_union':('am_fenrir','af_alloy'),'drowned_fleet':('am_santa','bf_emma'),'pale_road':('am_echo','af_aoede'),'hearthless':('am_adam','af_sky'),'black_orchard':('am_puck','af_bella'),'alder_rangers':('bm_lewis','af_nicole'),'glass_eye':('am_michael','af_nova')}
FORMAL={'collectors','hollow_crown'};LOST={'scared','plead','grief','angry','hurt'} # nobody is formal then
SHIFT={'glass_eye':.90,'alder_rangers':1.07} # the same speaker as another side, so somebody else's throat
def sp(x,k):n=int(len(x)/k);return np.interp(np.arange(n)*k,np.arange(len(x)),x)
def throat(x,k):
    x=np.ascontiguousarray(x,dtype=np.float64);f0,t=pw.harvest(x,SR,f0_floor=60,f0_ceil=600);s=pw.cheaptrick(x,f0,t,SR);a=pw.d4c(x,f0,t,SR);m=s.shape[1];q=np.clip(np.arange(m)/k**.6,0,m-1);l=q.astype(int);r=q-l;h=np.minimum(l+1,m-1);s=np.exp(np.log(s[:,l])*(1-r)+np.log(s[:,h])*r);return pw.synthesize(f0*k,np.ascontiguousarray(s),np.ascontiguousarray(a),SR)
def slow(x,k):
    """The cult takes its time."""
    r=subprocess.run(['ffmpeg','-v','error','-f','f64le','-ar',str(SR),'-ac','1','-i','-','-af',FIL%k,'-f','f64le','-'],input=np.asarray(x,'<f8').tobytes(),stdout=subprocess.PIPE,check=True).stdout
    return np.frombuffer(r,'<f8').copy()
FIL='rubberband=tempo=%s:formant=preserved' if b'rubberband' in subprocess.run(['ffmpeg','-hide_banner','-filters'],stdout=subprocess.PIPE,stderr=subprocess.DEVNULL).stdout else 'atempo=%s'
def mask(x):x=f(level(x),160,3300);return n1(x)+.22*n1(np.r_[np.zeros(60),x[:-60]])
def close(x):return n1(n1(x)+.3*n1(f(x,60,220)))
def phone(x):x=np.tanh(1.3*n1(f(level(x),350,3500)));g=np.random.default_rng(4);return n1(x)+.008*n1(f(g.normal(0,1,len(x)),400,3000))
def wet(x):t=np.arange(len(x))/SR;return np.tanh(2.2*n1(x))*(.8+.2*np.sin(2*np.pi*23*t))
def verb(x,s,m):return room(x,m*1.5,s)
pick=lambda s,vs:vs[zlib.crc32(s.encode())%len(vs)]
near=lambda x:room(level(x))

FEEL=dict(hi='warm',trade='calm',warn='firm',fight='loud',hurt='hurt',win='happy',night='soft',rumor='hushed',join='warm',idle='calm',ash='tired',black='worried',fog='hushed',cold='tired',moon='soft',bleeding='worried',mad='hushed',after='tired',known='warm',scared='scared',plead='scared',grief='sad',angry='angry')
OWN=dict(collectors=dict(hi='calm',join='firm',known='calm',win='firm',rumor='hushed',bleeding='calm',mad='calm',trade='firm',grief='tired',night='calm'),
 forsaken=dict(hi='warm',known='warm',fight='mad',win='soft',warn='soft',trade='soft',idle='soft',rumor='hushed',join='soft',bleeding='soft',after='soft',ash='soft',cold='soft',black='mad',fog='soft',mad='mad'),
 hearthless=dict(hi='soft',known='warm',fight='mad',win='happy',warn='soft',trade='soft',idle='soft',bleeding='mad',after='soft',night='soft',join='soft',cold='soft'),
 alder_rangers=dict(hi='hushed',idle='hushed',known='warm',win='tired',trade='hushed',join='hushed',bleeding='hushed',warn='firm'),
 glass_eye=dict(hi='calm',known='calm',win='calm',join='calm',bleeding='calm',mad='calm',night='hushed'),
 ninth_division=dict(hi='firm',trade='calm',join='firm',after='tired'),
 hollow_crown=dict(hi='calm',warn='angry',join='firm'),
 vesper_institute=dict(hi='calm',win='calm',bleeding='worried',join='calm'),
 black_orchard=dict(idle='tired',rumor='hushed'),drowned_fleet=dict(idle='tired',hi='calm'),pale_road=dict(idle='tired',hi='warm'),salt_republic=dict(trade='warm'),lantern_guard=dict(hi='calm',idle='tired'),ironmouth_union=dict(hi='firm',idle='tired'))
LOUDNESS=dict(loud=.17,angry=.165,scared=.155,happy=.15,hurt=.15,firm=.135,warm=.13,calm=.125,worried=.13,tired=.11,sad=.11,mad=.115,hushed=.10,soft=.10)
QUIETER=.8 # the cult takes its time
def person(k):
    who,cat=k.split('.');who=who[7:];sex='mf'.index(cat[-1]);c=cat[:-1].rstrip('0123456789');v=P[who][sex];mood=OWN.get(who,{}).get(c,FEEL[c]);sh=SHIFT.get(who)
    def fx(x):
        if sh:x=throat(x,sh)
        if who=='collectors':return mask(x)
        if who=='forsaken':return room(close(level(slow(x,.95 if c in('hurt','scared','plead','angry') else .86 if c=='fight' else .8))),.05,.12)
        if who=='hearthless' and c not in LOST and c!='fight':x=slow(x,.9)
        if who=='hollow_crown':return room(level(x),.13,.45)
        return near(x)
    return v,mood,fx,who not in FORMAL or c in LOST
RUIN=dict(picnic='happy',shack='scared',bus='worried',lamps='hushed',hospital='tired',house='sad',parachute='hurt',graves='sad',checkpoint='tired',playground='worried')
def how(k,s):
    """speaker, feeling, what is done to it, whether it is written the way people talk. None: leave it as it is."""
    who,cat=k.split('.');c=cat.rstrip('0123456789');T4=('af_kore','am_liam','bf_alice','am_eric')
    if who.startswith('people_'):return person(k)
    if who=='radio':
        r={'news':('bm_george','calm'),'trade':('af_jessica','warm'),'help':(pick(s,('af_heart','am_michael','am_puck')),'scared'),'quiet':('af_nicole','soft'),'false':(pick(s,T4),'calm')}.get(c)
        return r and (*r,(lambda x:radio(x,.05)) if c in('help','false') else radio,c in('trade','help'))
    if who=='phone':
        r={'warn':('am_echo','hushed'),'job':('af_alloy','calm'),'beg':(pick(s,('af_heart','am_liam')),'scared'),'wrong':('bm_daniel','soft')}.get(c)
        return r and (*r,phone,c!='wrong')
    if c=='fake':return pick(s,T4),'warm' if who=='refugee' else 'calm',near,False # the words are sad and the voice is not
    if who=='prisoner':return pick(s,('am_michael','bf_lily','af_sarah')),'hushed',near,True
    if who=='wounded':return pick(s,('am_liam','am_michael','am_puck')),'hurt',near,True
    if who=='refugee':return pick(s,('af_sarah','am_echo','bf_emma')),'sad',near,True
    if who=='doctor':return 'bf_alice','worried',near,True
    if who=='deserter':return pick(s,('am_eric','am_adam')),'worried',near,True
    if who=='hitchhiker':return 'bm_fable','warm',near,True
    if who=='survivor':return pick(s,('am_michael','af_sarah','am_echo')),'tired',near,True
    if who=='collector':return 'am_onyx','firm',mask,False
    if who=='forsaken':return 'bm_fable','warm',lambda x:room(close(level(slow(x,.82))),.05,.12),False
    if who=='tape':return pick(s,('bm_george','bf_alice','am_fenrir','am_eric')),'tired',lambda x:radio(x,.03),True
    if who=='ruin':return dict(picnic='bm_george',shack='am_michael',bus='af_sarah',lamps='bm_lewis',hospital='bf_alice',house='bf_emma',parachute='am_eric',graves='am_adam',checkpoint='am_liam',playground='af_heart')[c],RUIN[c],lambda x:radio(x,.035),True
    if who=='dream':return 'af_nicole','soft',lambda x:verb(level(x),1.8,.3),False
    if who=='intake':return 'af_kore','calm',lambda x:verb(radio(x),1.2,.2),False
    if who=='horde':return 'bm_lewis','loud',lambda x:verb(level(x),1.5,.3),False
    hunt=c in('hunt','who','why','where','leave')
    m={'pale_witness':('bm_daniel','hushed' if hunt else 'soft',lambda x:room(close(level(x)),.06,.12)),'the_remnant':('bf_emma','warm' if hunt else 'soft',lambda x:verb(close(sp(level(x),.93)),.7,.15)),'daystar':('af_bella','happy' if hunt else 'warm',near),'the_tenant':('am_puck','happy' if hunt else 'warm',near),
       'the_stitcher':('bm_george','warm' if hunt else 'soft',lambda x:f(level(x),90,2600)),'the_mourner':('af_heart','angry' if c=='hunt' else 'sad',lambda x:verb(level(x),.8,.18)),'the_usher':('bm_lewis','firm' if hunt else 'soft',lambda x:verb(close(level(x)),.9,.2)),'the_understudy':(pick(s,T4),'warm' if hunt else 'calm',near),
       'the_widow_machine':('af_sarah','sad',lambda x:verb(radio(x,.04),.5,.2)),'the_maw':('am_fenrir','angry',lambda x:wet(sp(level(x),.80))),'the_kennel':('am_adam','angry' if hunt else 'mad',lambda x:wet(sp(level(x),.76))),'skybound':('am_onyx','calm',lambda x:verb(sp(level(x),.62),2.2,.34))}.get(who)
    return m and (*m,False)
def loud(x,want):
    a=np.abs(x);x=x/(np.sqrt(np.mean(x[a>.02*a.max()]**2))+1e-9)*want
    return np.where(np.abs(x)>.7,np.sign(x)*(.7+.25*np.tanh((np.abs(x)-.7)/.25)),x)
def save(name,x):
    x=x-x.mean();x[:200]*=np.linspace(0,1,200);x[-900:]*=np.linspace(1,0,900)
    subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-c:a','libvorbis','-q:a','2.5',OUT+name+'.ogg'],input=x.astype('<f4').tobytes(),check=True);return round(len(x)/SR*20)

def lines():
    d='voices.json' if os.path.exists('voices.json') else '/home/claude/the-watcher-mod/src/main/resources/assets/doctor_nowhere/voices.json'
    o={k:v['text'] for k,v in json.load(open(d)).items() if k.split('.')[0] not in('broadcast','spell','the_choir','hollow_swarm') and not any(q in k for q in('.scared','.plead','.grief','.angry') if k.startswith('people_'))};w=None
    for l in open('lines_feel.txt'):
        l=l.strip()
        if not l or l[0]=='#':continue
        if l[0]=='@':w=l[1:];continue
        c,*ls=l.split('|')
        for x in'mf':o.update({f'people_{w}.{c}{i}{x}':t for i,t in enumerate(ls,1)})
    return o
HIGH={'loud','angry','scared','happy','hurt','warm'};LOW={'sad','tired','soft','hushed'}
def best(t,v,mood,takes=3):
    """A few tries. The words have to be right; after that, the one that sounds most like how they feel."""
    got=[]
    for i in range(6):
        x,sr=say(newv.T,t,ref(v,mood),seed=zlib.crc32((t+v).encode())%9999+i*17,steps=5,temp=.82 if mood in HIGH else .72);x=trim(x);r=right(t,heard(x))
        if len(x)/SR>len(t)/6.0+1.8:r-=.25 # wandered off
        got.append((r,x))
        if sum(q[0]>.9 for q in got)>=takes:break
    top=max(q[0] for q in got);ok=[q for q in got if q[0]>=min(top,.9)]
    if len(ok)>1 and mood in HIGH|LOW:
        def much(x):p,m,b=shape(x);return 12*np.log2(max(p,50)/100)+.9*m+.15*b
        s=sorted(ok,key=lambda q:much(q[1]));return s[-1] if mood in HIGH else s[0]
    return max(ok,key=lambda q:q[0])
def one(j):
    k,s=j;v,mood,fx,talk=how(k,s);t=spoken(s) if talk else s
    try:
        if newv.T is None:newv.T=pocket(1)
        r,x=best(t,v,mood);x=loud(fx(x),LOUDNESS[mood]);return k,dict(text=t,ticks=save(k.replace('.','_'),x),right=round(r,2),mood=mood)
    except Exception as e:return k,dict(error=repr(e))
if __name__=='__main__':
    n,of=int(sys.argv[1]),int(sys.argv[2]);only=sys.argv[3] if len(sys.argv)>3 else '';os.makedirs(OUT,exist_ok=True)
    J=[(k,s) for k,s in lines().items() if how(k,s) and re.search(only,k)];J.sort(key=lambda j:(how(*j)[0],how(*j)[1]));a=len(J)*n//of;b=len(J)*(n+1)//of;J=J[a:b];need={how(*j)[:2] for j in J}
    for v,m in sorted(need):ref(v,m) # made once, before everybody wants them
    newv.K=None;print(len(J),'lines',len(need),'references',flush=True);t0=time.time();o={}
    with mp.get_context('fork').Pool(int(os.environ.get('PROCS',os.cpu_count()))) as p:
        for i,(k,r) in enumerate(p.imap_unordered(one,J,chunksize=4)):
            o[k]=r
            if i%40==0 or 'error' in r:print(i,k,{a:r[a] for a in r if a!='text'},round(time.time()-t0),flush=True)
    json.dump(o,open(f'rec_{n}.json','w'));print('DONE',len(o),'errors',sum('error' in r for r in o.values()),'worst',sorted((r.get('right',0),k) for k,r in o.items())[:8])
