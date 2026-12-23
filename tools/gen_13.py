"""Music that knows: a piece for being safe, for the road, for a battle and for the cult's place. When it stops, something has found you."""
import os,json,numpy as np
HERE=os.path.dirname(os.path.abspath(__file__));S=open(HERE+'/gen_11.py').read();exec(S.split('# guns\n')[0].replace("os.path.dirname(os.path.abspath(__file__))","HERE"))
exec(S[S.index("def bell(n"):S.index("put('bells'")]);exec(S[S.index("def voicebox"):S.index("for i,(hz,n) in enumerate(((330")]);exec(S[S.index("def monks"):S.index("put('chant'")])
G=np.random.default_rng(5);hz=lambda m:440*2**((m-69)/12)
def pad(m,n,bright=.35,det=.004):
    q=t(n);x=sum(a*np.sin(2*np.pi*hz(m)*r*(1+d)*q+G.uniform(0,6)) for r,a in((1,1),(2,bright),(3,bright*.4),(4,bright*.15)) for d in(-det,0,det));return x*np.minimum(1,np.minimum(q/2.2,(n-q)/2.6))/3
def pluck(m,n=3.4,k=2.2): q=t(n);return sum(a*np.sin(2*np.pi*hz(m)*r*(1+.0004*r*r)*q)*np.exp(-q*(k+r*.9)) for r,a in((1,1),(2,.5),(3,.24),(4,.12),(5,.06)))*np.minimum(1,q/.004)
def piece(n,name,parts,wet,peak):
    x=at(n+6,*parts);y=verb(x,3.8,wet)[:int((n+6)*SR)];e=int(6*SR);y=np.asarray(y,float);y=np.pad(y,(0,max(0,int((n+6)*SR)-len(y))));y[:e]+=y[int(n*SR):int(n*SR)+e];y=y[:int(n*SR)];y=y-y.mean();y=y/abs(y).max()*peak # the tail comes round to the start, so it loops
    subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-ar','32000','-c:a','libvorbis','-q:a','3',OUT+name+'.ogg'],input=y.astype('<f4').tobytes(),check=True)
# safe: four chords, somebody picking at a guitar in another room
P=[];ch=[(45,52,57,60,64),(41,48,53,57,60),(48,52,55,60,64),(43,50,55,59,62)]*2
for i,c in enumerate(ch):
    P+=[(i*8,pad(m,10.5,.22)*(.5 if j else .8)) for j,m in enumerate(c)]
    for j in range(5):
        if G.random()<.72: P.append((i*8+j*1.5+G.uniform(0,.12),pluck(int(G.choice(c[1:]))+12)*G.uniform(.35,.8)))
piece(64,'music_safe',P,.4,.5)
# the road: one low note that never quite settles, and a piano with most of its keys missing
P=[(i*9,pad(m,13,.5,.007)*1.1) for i,m in enumerate((38,38,37,38,41,40,38))]+[(i*9+4,pad(m,9,.15)*.35) for i,m in enumerate((62,65,61,57,60,64,58))]
for i in range(17): P.append((G.uniform(0,60),pluck(int(G.choice([50,53,57,58,62,65,69])),4.4,1.3)*G.uniform(.2,.6)))
piece(63,'music_travel',P,.5,.5)
# battle: a drum that is not quite a heart, low strings sawing, brass that never resolves
drum=lambda k:np.sin(2*np.pi*np.cumsum(58*(.5+.5*np.exp(-t(.7)*9)))/SR)*np.exp(-t(.7)*6)*k+noise(.7,80,700)*np.exp(-t(.7)*22)*k*.6
P=[]
for b in range(80):
    s=b*.6
    if b%8 in(0,3,6): P.append((s,drum(1.5)))
    if b%2==1 and b%16>7: P.append((s,drum(.5)))
    m=[38,38,39,38,38,41,39,37][b//2%8];q=t(.34);P.append((s,f(saw(np.full(len(q),hz(m)),.34)+saw(np.full(len(q),hz(m)*1.006),.34),60,1100,2)*np.exp(-q*5)*.55))
for i,m in enumerate(((50,56),(51,57),(49,55),(50,58))): q=t(10);P+=[(i*12+3,f(np.tanh(1.6*(saw(np.full(len(q),hz(k)),10)+saw(np.full(len(q),hz(k)*1.004),10))),80,900+900,2)*np.sin(np.pi*q/10)**2*.4) for k in m]
piece(48,'music_battle',P,.28,.62)
# the cult's place
P=[(0,monks(16,[73,73,78,73],1)*1.2),(15,monks(16,[73,69,73,65],20)*1.2),(30,monks(16,[73,78,82,73],40)*1.2)]+[(i*8,pad(m,12,.6,.01)*.7) for i,m in enumerate((37,38,37,36,37,40))]+[(i*11.3+4,bell(4.5,[311,294,277,330][i])*.22) for i in range(4)]
piece(47,'music_cult',P,.55,.55)
S_=json.load(open(R+'sounds.json'))
for k in('safe','travel','battle','cult'): S_['music_'+k]=dict(sounds=[dict(name='doctor_nowhere:music_'+k,stream=True)])
json.dump(S_,open(R+'sounds.json','w'),separators=(',',':'));print([ (k,os.path.getsize(OUT+f'music_{k}.ogg')//1024) for k in('safe','travel','battle','cult')])
