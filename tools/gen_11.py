"""Sounds of the war: guns, shells, engines, bells, and what the new ones sound like. Appends to sounds.json."""
import os,json,numpy as np
HERE=os.path.dirname(os.path.abspath(__file__));S07=open(HERE+'/gen_07.py').read();exec(S07.split('NEW=dict(')[0].replace("os.path.dirname(os.path.abspath(__file__))","HERE"))
exec("OUT=R+'sounds/'\n"+S07[S07.index("t=lambda s:"):S07.index("save('gun_pistol'")])
G=np.random.default_rng(77);N={}
def put(n,x,peak=.8,dist=16,sub=None,var=None):
    save(n,np.asarray(x,float),peak);k=var or n;N.setdefault(k,dict(subtitle='subtitles.doctor_nowhere.'+(sub or k),sounds=[]))['sounds'].append(dict(name='doctor_nowhere:'+n,attenuation_distance=dist))
def at(n,*p):
    o=np.zeros(int(n*SR))
    for s,x in p: i=int(s*SR);l=min(len(x),len(o)-i);o[i:i+l]+=x[:l] if l>0 else 0
    return o
def nrm(x): return x/(abs(x).max()+1e-9)
def saw(fr,n): # fr: hz array
    p=np.cumsum(fr)/SR;return 2*(p%1)-1
def lfo(n,r,s=0): # slow random wander
    k=int(n*r)+3;q=np.random.default_rng(s).normal(0,1,k);return np.interp(t(n),np.linspace(0,n,k),q)
# guns
put('gun_smg',shot(.6,120,95,16),.85,64,'gun');put('gun_mg',shot(.9,82,70,9),.92,96,'gun')
q=t(2.2);x=noise(2.2,120,5000)*np.minimum(1,q/.05)*np.exp(-q*1.5)+shot(2.2,50,20,4)[:len(q)]*.6;put('gun_rocket',verb(np.tanh(2*x),1.2,.25),.92,96,'gun')
q=t(1.6);x=noise(1.6,400,7000)*np.exp(-q*3)*.6+np.sin(2*np.pi*np.cumsum(300+500*np.exp(-q*4))/SR)*np.exp(-q*8)+shot(1.6,90,40,8)[:len(q)]*.5;put('gun_flare',verb(x,1.4,.3),.85,64,'gun')
q=t(1.1);x=noise(1.1,150,3800)*(.7+.3*lfo(1.1,30,3))*np.minimum(1,q/.05)*np.minimum(1,(1.1-q)/.3);put('gun_flame',x,.7,32,'gun_flame')
q=t(.35);put('gun_quiet',verb(noise(.35,300,3200)*np.exp(-q*34)+np.sin(2*np.pi*140*q)*np.exp(-q*40)*.7,.3,.1),.5,20,'gun_quiet')
# shells
def boom(n,lo,tail,seed): 
    q=t(n);x=np.sin(2*np.pi*np.cumsum(lo*(.45+.55*np.exp(-q*5)))/SR)*np.exp(-q*2.2)*1.6+noise(n,30,900)*np.exp(-q*tail)*1.3+noise(n,300,8000)*np.exp(-q*14)*.9
    for _ in range(26): i=G.uniform(.25,min(n-.2,2.2));l=.05;x[int(i*SR):int(i*SR)+int(l*SR)]+=(noise(l,500,6000)*np.exp(-t(l)*70)*G.uniform(.05,.3))[:max(0,len(x)-int(i*SR))]
    return np.tanh(2.2*x)
for i in(1,2,3): put(f'blast{i}',verb(boom(3.2,58+6*i,1.7+.2*i,i),2.2,.3),.98,160,'blast','blast')
for i in(1,2,3): x=boom(3.6,40+4*i,1.1,i);put(f'blast_far{i}',verb(f(x,None,260+40*i,2),3.2,.5),.75,400,'blast_far','blast_far')
x=boom(3.4,72,1.4,9);put('cannon',verb(np.tanh(1.4*x),2.6,.35),.98,320,'cannon')
q=t(3);put('ringing',(np.sin(2*np.pi*3150*q)+.5*np.sin(2*np.pi*4210*q)+.3*np.sin(2*np.pi*2480*q))*np.minimum(1,q/.05)*np.exp(-q*1.1)*.7+f(noise(3,40,200),None,180,2)*np.exp(-q)*.6,.35,16)
q=t(7.6);fr=np.interp(q,[0,1.9,3.2,5.1,6.2,7.6],[180,480,480,210,470,150]);x=saw(fr,7.6)+.6*saw(fr*1.004,7.6)+.4*np.sin(2*np.pi*np.cumsum(fr*2)/SR);put('air_raid',verb(f(np.tanh(1.5*x),160,2600,2)*np.minimum(1,np.minimum(q/.8,(7.6-q)/1.2)),3.4,.5),.8,400,'air_raid')
# engines, a few seconds each
def engine(n,hz,rough,lo,hi,seed,puff=0):
    q=t(n);fr=hz*(1+.02*lfo(n,3,seed));p=np.cumsum(fr)/SR;x=sum(np.sin(2*np.pi*p*k+k*k)/k**.8 for k in(1,2,3,4,5,7));x=np.tanh(2*x)+rough*noise(n,lo,hi)*(.6+.4*np.sin(2*np.pi*p*.5))
    if puff: x*=(.55+.45*np.clip(np.sin(2*np.pi*np.cumsum(np.full(len(q),puff))/SR),-.2,1))
    return x*np.minimum(1,np.minimum(q/.25,(n-q)/.35))
x=engine(3.2,31,.5,60,1400,1)+at(3.2,*[(.16*i,noise(.05,900,3600)*np.exp(-t(.05)*80)*.7) for i in range(19)]);put('engine_tank',verb(x,.6,.15),.9,96,'engine')
q=t(3.2);chop=np.clip(np.sin(2*np.pi*10.5*q),0,1)**3;x=f(G.normal(0,1,len(q)),40,900,2)*(chop*1.6+.12)+np.sin(2*np.pi*42*q)*chop*1.2+.14*saw(np.full(len(q),610.),3.2)*np.minimum(1,1);put('engine_heli',verb(x*np.minimum(1,np.minimum(q/.3,(3.2-q)/.4)),.8,.2),.92,160,'engine')
q=t(5.2);fr=np.interp(q,[0,2.4,3.0,5.2],[128,138,96,86]);amp=np.interp(q,[0,2.5,3.0,5.2],[.1,1,.9,.08]);p=np.cumsum(fr)/SR;x=sum(np.sin(2*np.pi*p*k+k)/k**.7 for k in(1,2,3,4,6,8));put('engine_plane',verb((np.tanh(1.8*x)+.5*noise(5.2,200,2600))*amp,1.8,.3),.95,300,'engine')
put('engine_truck',verb(engine(3,44,.35,80,1200,5),.4,.12),.75,48,'engine');put('engine_generator',engine(3,36,.3,100,1600,6,9),.55,24,'engine')
q=t(5);x=at(5,*[(b+o,(noise(.16,60,900)*np.exp(-t(.16)*26)+np.sin(2*np.pi*70*t(.16))*np.exp(-t(.16)*24))*1.4) for b in np.arange(0,4.8,.62) for o in(0,.13)])+.35*noise(5,40,500)*np.minimum(1,q)+.22*saw(np.full(len(q),92.)*(1+.01*lfo(5,2,4)),5);put('engine_train',verb(x*np.minimum(1,np.minimum(q/.4,(5-q)/.7)),1.6,.35),.92,128,'engine_train')
# bells, phone, battle over
def bell(n,hz,k=1.): q=t(n);return sum(a*np.sin(2*np.pi*hz*r*q+i)*np.exp(-q*d*k) for i,(r,a,d) in enumerate(((.5,.6,.5),(1,1,.7),(1.19,.5,1),(1.5,.35,1.3),(2,.6,1.5),(2.74,.3,2.4),(3.76,.2,3.4),(5.1,.12,5))))+noise(n,1500,6000)*np.exp(-q*60)*.3
put('bells',verb(at(7,*[(1.35*i+(.06 if i%2 else 0),bell(3.4,[164,146][i%2])) for i in range(4)]),3.6,.5),.85,320)
ring=lambda n:(np.sin(2*np.pi*1180*t(n))+np.sin(2*np.pi*1490*t(n))+.5*np.sin(2*np.pi*2950*t(n)))*(np.sin(2*np.pi*22*t(n))>0)*np.minimum(1,np.minimum(t(n)/.01,(n-t(n))/.05));put('phone_ring',verb(f(at(4,(.0,ring(.9)),(1.15,ring(.9))),300,6000,2),.8,.25),.6,48)
h=lambda hz,n:(np.tanh(1.6*(np.sin(2*np.pi*hz*t(n))+.6*np.sin(4*np.pi*hz*t(n))+.4*np.sin(6.02*np.pi*hz*t(n)))))*np.minimum(1,np.minimum(t(n)/.12,(n-t(n))/.4));put('battle_won',verb(at(4.4,(0,h(147,1.1)),(.95,h(196,1.0)),(1.8,h(220,2.3)),(1.8,h(147,2.3)*.7)),2.6,.4),.75,128);put('battle_lost',verb(at(5,(0,h(147,1.6)),(1.4,h(139,1.6)),(2.8,h(98,2.2)),(2.8,h(104,2.2)*.6)),3,.45),.75,128)
# people
def voicebox(fr,forms,n,br=.15,seed=1): 
    x=saw(fr*(1+.03*lfo(n,24,seed)),n)+br*G.normal(0,1,int(n*SR));return sum(a*f(x,max(60,c-w),c+w,2) for c,w,a in forms)
for i,(hz,n) in enumerate(((330,1.5),(410,1.2),(290,1.8)),1):
    q=t(n);fr=hz*np.interp(q/n,[0,.12,.6,1],[.8,1.35,1.2,.7]);x=voicebox(fr,((820,160,1),(1250,160,.8),(2700,300,.5),(3500,400,.25)),n,.35,i);put(f'cry{i}',verb(np.tanh(2.6*nrm(x))*np.interp(q/n,[0,.05,.7,1],[0,1,.8,0]),.9,.22),.8,48,'cry','cry')
q=t(3.4);x=noise(3.4,120,1500)*(.5+.5*np.clip(lfo(3.4,5,8),0,1))+at(3.4,*[(s,noise(.12,300,2600)*np.exp(-t(.12)*30)) for s in(.5,1.4,2.2,2.9)]);put('drag',verb(x*np.minimum(1,np.minimum(q/.2,(3.4-q)/.4)),.7,.25),.7,24)
def monks(n,seq,seed): 
    o=np.zeros(int(n*SR))
    for v in range(7):
        fr=np.repeat(np.array(seq,float),int(np.ceil(n*SR/len(seq))))[:len(o)]*(.5 if v%3==0 else 1)*(1+G.normal(0,.006));fr=np.interp(np.arange(len(o)),np.arange(0,len(o),600),fr[::600]);o+=voicebox(fr,((430,110,1),(820,130,.5),(2300,300,.12)),n,.06,seed+v)*G.uniform(.6,1)
    return o*np.minimum(1,np.minimum(t(n)/.8,(n-t(n))/1.2))
put('chant',verb(monks(7,[98,98,104,98,92,98],3),4,.55),.8,48);put('oath',verb(monks(7.5,[110,123,110,131,123,110,98],30)*.8+at(7.5,(.2,bell(3,220)*.5),(4,bell(3,196)*.5)),3.6,.5),.7,48)
# the table: what you hear, not what you see
hb=lambda k:np.sin(2*np.pi*52*t(.3))*np.exp(-t(.3)*14)*k
put('table1',verb(at(6,(0,noise(6,60,400)*.08),*[(.7*i,hb(1)) for i in range(8)],*[(.7*i+.22,hb(.7)) for i in range(8)],(1.1,noise(.5,2500,8000)*np.exp(-t(.5)*6)*.35),(2.4,bell(.8,1900,4)*.12),(3.3,noise(.7,2500,9000)*np.exp(-t(.7)*5)*.35),(4.6,bell(.7,2300,4)*.1)),1.2,.35),.8,24,'table')
wet=lambda n:noise(n,200,2200)*np.clip(lfo(n,28,5),0,1)*np.exp(-t(n)*3)
put('table2',verb(at(6,*[(.52*i,hb(1.1)) for i in range(11)],*[(.52*i+.17,hb(.8)) for i in range(11)],(.6,wet(1.)*.8),(2.2,wet(1.2)*.9),(4.1,wet(1.1)*.9),(2.1,saw(np.full(int(1.2*SR),86.),1.2)*noise(1.2,400,3000)*.4)),1.1,.35),.85,24,'table')
q=t(6);x=sum(np.sin(2*np.pi*np.cumsum(hz*(1+.02*q/6*k))/SR) for k,hz in((1,55),(-1,58.3),(1,82.4),(-1,87.3),(1,116.5)));put('eye',verb(np.tanh(x*.6)*np.interp(q,[0,2.8,3,6],[0,1,.35,0])+at(6,(2.8,boom(2.6,36,1.2,4)*.8)),4,.5),.85,64)
# the new ones
q=t(3.6);x=f(saw(np.interp(q,[0,1.2,1.4,3.6],[62,70,118,54])*(1+.05*lfo(3.6,18,2)),3.6),200,2400,2)*np.clip(lfo(3.6,7,9)+.4,0,1);put('usher',verb(x+at(3.6,(2.2,noise(.2,300,3000)*np.exp(-t(.2)*20)*.8)),2,.45),.75,32)
def growl(n,hz,seed): q=t(n);return voicebox(hz*(1+.12*lfo(n,14,seed)),((380,120,1),(760,160,.7),(1700,300,.35)),n,.5,seed)*(.45+.55*np.abs(np.sin(2*np.pi*(17+seed)*q)))
for i in(1,2,3):
    n=2.6;bark=lambda hz:voicebox(np.interp(t(.24),[0,.06,.24],[hz,hz*1.8,hz*.8]),((520,160,1),(1100,220,.8),(2400,400,.4)),.24,.6,i)*np.exp(-t(.24)*9);x=nrm(growl(n,74,i))*.6+nrm(growl(n,96,i+5))*.5+at(n,*[(G.uniform(.1,2.1),nrm(bark(G.uniform(150,260)))) for _ in range(3+i)]);put(f'kennel{i}',verb(np.tanh(1.8*x)*np.minimum(1,np.minimum(t(n)/.15,(n-t(n))/.4)),.8,.2),.9,48,'kennel','kennel')
for i in(1,2):
    n=4.4;q=t(n);x=nrm(engine(n,24,.6,50,900,i))*.8+nrm(f(saw(np.interp(q,[0,1,2.4,n],[210,260,190,150])*(1+.03*lfo(n,9,i)),n),500,3000,2)*np.clip(lfo(n,4,i+3),0,1))*.55+nrm(voicebox(np.interp(q,[0,1.4,3,n],[260,340,300,220]),((760,150,1),(1200,160,.7),(2800,300,.3)),n,.3,i))*np.interp(q,[0,1,1.6,3.4,n],[0,0,.6,.5,0]);put(f'widow{i}',verb(np.tanh(1.5*x),2,.35),.92,80,'widow','widow')
S=json.load(open(R+'sounds.json'));S.update(N);json.dump(S,open(R+'sounds.json','w'),indent=1);print(sorted(N))
