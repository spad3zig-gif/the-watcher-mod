"""0.8 additions: Stitcher, Mourner, Collectors and the Intake: voices, sounds, scare faces, skins, eggs, names. Usage: gen_08.py [sound] [faces] [art]"""
import os,sys,json,numpy as np
HERE=os.path.dirname(os.path.abspath(__file__));sys.path.insert(0,HERE);DO=sys.argv[1:] or['sound','faces','art']
A=os.path.join(HERE,'..','src/main/resources/assets/doctor_nowhere/')
if 'sound' in DO:
    exec(open(HERE+'/gen_07.py').read().split('NEW=dict(')[0].replace("os.path.dirname(os.path.abspath(__file__))","HERE"))
    G=np.random.default_rng(2008)
    def stitcher(s): x=tts(s,'en-us+whisper',128,20,30,2);y=tts(s,'en-us+m3',128,16,10,2);return broadcast(mix((0,x),(int(.02*SR),speed(y,.86))),.6)
    def mourner(s): a=tts(s,'en-us+f5',104,72,60,5);t_=np.arange(len(a))/SR;return verb(broadcast(a*(1+.45*np.sin(2*np.pi*5.5*t_)),.35),1.9,.4)
    def collector(s): return f(broadcast(tts(s,'en-us+m7',150,18,6,1),.7),300,1900)
    def intake(s): return verb(broadcast(tts(s,'en-us+f2',126,46,5,5),.3),2.0,.35)
    K=['idle1','idle2','idle3','idle4','hunt1','hunt2','who','why','where','leave','hello','other','window1','window2']
    NEW=dict(
     the_stitcher=(stitcher,dict(zip(K,["Loose. You are coming loose.","I have a pocket for you.","Hold still. Holding still is the hard part.","I keep the best pieces on the outside.","Come here. You are on the end of it.","Pull. Pull. Pull.","I am mostly other people.","You have such straight seams.","Under the needle.","The thread goes with you.","Hello, spare parts.","I sewed mine shut. It helped.","The glass is in the way of the needle.","I could close that window. And you."]))),
     the_mourner=(mourner,dict(zip(K,["I looked for you. I looked everywhere.","They told me you were dead. They told me.","Please do not look at my face.","It was such a small coffin.","You are not him! You are not him!","Give him back! Give him back!","I was somebody's mother.","Because nobody came to the funeral.","Next to the place they put you.","Everyone leaves.","You sound like him.","Shh. He is sleeping.","I can see his room from here.","You left his light on."]))),
     collector=(collector,dict(line1="Sector clear. Nobody lived here.",line2="Count them again. The number is wrong.",line3="Masks stay on. It is in the breathing.",line4="Do not use their names.",hunt1="Subject in sight. Subject is running.",hunt2="Stop. You are already on the list.",hunt3="Alive, if possible. It does not need to be possible.",hunt4="Hold the line on it. Fire.",
        notice1="Residents. You are being collected for your own safety.",notice2="Come outside with your hands empty. Leave the children asleep.",notice3="This area does not exist. Neither do you. Please remain still.",notice4="We counted everyone in this place last night. There is one too many.")),
     intake=(intake,dict(enter1="Subject has regained consciousness. Please return to your cell.",enter2="Welcome to the intake. You have already signed the form.",idle1="Would the person in the ceiling please come down.",idle2="Surgery is running late. Your number will be called.",idle3="All exits are decorative.")))
    S=json.load(open(R+'sounds.json'));T=json.load(open(R+'voices.json'))
    for who,(fx,lines) in NEW.items():
        for k,s in lines.items():
            n=f'{who}_{k}';T[f'{who}.{k}']=dict(text=s,ticks=save(n,fx(s)));S[f'voice.{who}.{k}']=dict(sounds=[dict(name='doctor_nowhere:voice/'+n,stream=False,attenuation_distance=64 if 'notice' in k else 44)])
    OUT=R+'sounds/'
    t=lambda s:np.arange(int(s*SR))/SR
    N=lambda s,lo,hi:f(G.normal(0,1,int(s*SR)),lo,hi,2)
    # needles against each other, and a thread drawn through
    q=t(1.9);tick=sum(np.pad(np.sin(2*np.pi*p*t(.12))*np.exp(-t(.12)*60),(o,len(q)-o-len(t(.12)))) for o,p in zip((np.cumsum(G.uniform(.05,.16,12))*SR).astype(int),G.uniform(2600,5200,12)));save('stitcher',verb(tick+.5*N(1.9,1500,6000)*np.sin(np.pi*q/1.9)**2*(1+.8*np.sin(2*np.pi*23*q)),.8,.25),.75)
    def sob(s,base):
        q=t(s);h=np.clip(np.sin(2*np.pi*1.5*q),0,1)**.7*np.sin(np.pi*q/s)**.5;ph=2*np.pi*np.cumsum(base*(1+.22*h+.02*np.sin(2*np.pi*6*q)))/SR;x=sum(np.sin(k*ph)/k**1.2 for k in range(1,9));return f(x*h+.25*h*G.normal(0,1,len(q)),240,3400,2)
    save('mourner1',verb(sob(4.0,310),2.2,.45),.6);save('mourner2',verb(sob(3.4,275),2.2,.45),.6)
    q=t(2.0);ph=2*np.pi*np.cumsum(620*(1+.7*np.minimum(1,q*3))*(1+.05*np.sin(2*np.pi*29*q))*(1-.18*q/2))/SR;save('mourner_scream',verb(np.tanh(3*(np.sin(ph)+.6*np.sin(1.503*ph)+.4*np.sin(2.01*ph)))*np.sin(np.pi*np.clip(q/2,0,1))**.3+.4*N(2.0,900,7000)*np.exp(-q),1.4,.3),.92)
    q=t(5.0);fr=190+150*np.clip(np.sin(2*np.pi*.4*q-1.2),-1,1);ph=2*np.pi*np.cumsum(fr)/SR;save('collector_siren',verb(f(np.tanh(2*(np.sin(ph)+.5*np.sin(2*ph)+.4*np.sin(3.01*ph))),120,2200,2)*np.minimum(1,np.minimum(q/.6,(5-q)/.9)),2.6,.4),.8)
    for k,files,a,sub in(('stitcher',['stitcher'],40,'Needles clicking'),('mourner',['mourner1','mourner2'],44,'Someone is crying'),('mourner_scream',['mourner_scream'],64,'The Mourner screams'),('collector_siren',['collector_siren'],128,'A siren, not a real one')):
        S[k]=dict(subtitle='subtitles.doctor_nowhere.'+k,sounds=[dict(name='doctor_nowhere:'+n,attenuation_distance=a) for n in files])
    json.dump(S,open(R+'sounds.json','w'),indent=1);json.dump(T,open(R+'voices.json','w'),indent=1);print(len(T),'lines')
if 'faces' in DO:
    import sculpt as C;from PIL import Image
    g=np.random.default_rng(14);W,H=640,360;yy,xx=np.mgrid[0:H,0:W]
    for n,yaw,zoom,cy in(('the_stitcher',8,760,2.86),('the_mourner',-6,820,2.06)):
        m=C.bake(n);C.write(n,m);im=C.view(m,yaw,zoom,W,H,cy=cy);im[(abs(im-np.array((58,62,70.))).sum(2)<1)]=0
        r=np.hypot((xx-W/2)/(W*.44),(yy-H*.5)/(H*.62));v=np.clip(1.25-r**2,0,1)[...,None];o=np.clip((im/255)**1.12*2.1,0,1)*255*v*np.array((1.0,.92,.88));o+=g.normal(0,9,(H,W,1))*(o.mean(2,keepdims=True)>4)
        o=np.dstack([np.roll(o[...,0],3,1),o[...,1],np.roll(o[...,2],-3,1)]);Image.fromarray(o.clip(0,255).astype(np.uint8)).save(C.A+f'textures/gui/scare_{n}.png');print(n)
if 'art' in DO:
    from PIL import Image;import random;random.seed(8)
    def person(name,coat,coat2,trousers,boots,skin,head,extra):
        S=Image.new('RGBA',(64,64),(0,0,0,0));p=S.load()
        def fill(x0,y0,w,h,c,n=9,spot=None):
            for x in range(x0,x0+w):
                for y in range(y0,y0+h):
                    d=random.randint(-n,n);k=spot if spot and random.random()<.07 else c;p[x,y]=tuple(max(0,min(255,v+d)) for v in k)+(255,)
        fill(0,0,32,16,skin,6);head(p,fill);fill(16,16,24,16,coat,8,coat2)
        for ax,ay in((40,16),(32,48)):
            fill(ax,ay,16,16,coat,8,coat2);fill(ax,ay+13,16,3,skin if name!='collector' else (22,22,24),5);fill(ax+8,ay,4,4,skin if name!='collector' else (22,22,24),5)
        for lx,ly in((0,16),(16,48)): fill(lx,ly,16,16,trousers,7);fill(lx,ly+12,16,4,boots,5);fill(lx+8,ly,4,4,boots,5)
        extra(p,fill);S.save(A+f'textures/entity/{name}.png')
    def face(p,hair=None):
        for x in(9,10,13,14): p[x,12]=(238,238,232,255)
        for x in(10,13): p[x,12]=(40,44,40,255)
        for x in range(9,15): p[x,11]=(92,70,52,255) if x not in(11,12) else p[x,11]
        for x in range(11,13): p[x,14]=(120,72,62,255)
    def h1(p,fill): # woollen hat, three-day beard
        face(p);fill(0,8,32,3,(122,58,40),6);fill(8,0,8,8,(122,58,40),6)
        for x in range(8,16):
            for y in(14,15):
                if random.random()<.55: p[x,y]=(84,64,48,255)
    def e1(p,fill): fill(20,16,8,2,(150,62,44),6);fill(16,20,24,2,(150,62,44),7);[p.__setitem__((23,y),(60,46,34,255)) for y in range(22,32)];fill(16,28,24,1,(58,42,30),4)
    def h2(p,fill): face(p);fill(8,13,8,3,(52,62,48),5);fill(0,13,8,3,(52,62,48),5);fill(16,13,8,3,(52,62,48),5);fill(32,0,32,12,(78,84,70),6);[p.__setitem__((x,y),(0,0,0,0)) for x in range(40,48) for y in range(11,16)]
    def e2(p,fill): fill(19,20,10,9,(58,62,50),6);fill(32,20,8,9,(58,62,50),6);[p.__setitem__((x,24),(36,38,30,255)) for x in range(19,29)];fill(20,29,3,3,(94,78,52),5);fill(25,29,3,3,(94,78,52),5)
    def h3(p,fill): # gas mask: round black lenses, a filter, no skin anywhere
        fill(0,0,32,16,(40,42,42),5);fill(8,10,8,6,(28,29,30),3)
        for cx in(9,13):
            for x in(cx,cx+1):
                for y in(11,12): p[x,y]=(6,6,8,255)
            p[cx,11]=(120,126,124,255)
        for x in range(10,14):
            for y in(14,15): p[x,y]=(74,76,70,255) if (x+y)%2 else (56,58,54,255)
        fill(32,0,32,16,(26,27,28),4);[p.__setitem__((x,y),(0,0,0,0)) for x in range(40,48) for y in range(9,16)]
    def e3(p,fill): fill(19,19,10,8,(24,25,26),4);[p.__setitem__((x,28),(150,24,22,255)) for x in range(16,40)];fill(21,21,3,2,(168,166,158),4);fill(25,29,3,3,(18,18,20),3);[p.__setitem__((x,18),(150,24,22,255)) for x in list(range(40,56))+[]]
    person('survivor',(98,84,60),(78,66,48),(64,66,74),(46,36,28),(206,162,132),h1,e1);person('survivor_guard',(82,86,66),(64,68,52),(58,56,48),(38,32,26),(196,152,122),h2,e2);person('collector',(48,50,52),(40,42,44),(36,37,40),(18,18,20),(40,42,42),h3,e3)
    egg=Image.open(A+'textures/item/the_maw_spawn_egg.png').convert('RGBA')
    for n,b,s in(('the_stitcher',(180,164,142),(90,20,20)),('the_mourner',(36,34,40),(150,148,146)),('collector',(50,52,54),(170,24,22))):
        im=egg.copy();q=im.load()
        for y in range(16):
            for x in range(16):
                r,g_,bl,a=q[x,y]
                if a: l=(r+g_+bl)/765;c=b if (x*7+y*3)%5 else s;q[x,y]=tuple(min(255,int(v*(.5+l*.7))) for v in c)+(a,)
        im.save(A+f'textures/item/{n}_spawn_egg.png');k=n+'_spawn_egg';json.dump({"parent":"minecraft:item/generated","textures":{"layer0":"doctor_nowhere:item/"+k}},open(A+f'models/item/{k}.json','w'));json.dump({"model":{"type":"minecraft:model","model":"doctor_nowhere:item/"+k}},open(A+f'items/{k}.json','w'))
    L=json.load(open(A+'lang/en_us.json'))
    for k,v in(('the_stitcher','Stitcher'),('the_mourner','Mourner'),('collector','Collector')): L['entity.doctor_nowhere.'+k]=v;L[f'item.doctor_nowhere.{k}_spawn_egg']=v+' Spawn Egg'
    L['doctor_nowhere.raid_collectors']='A siren. The Collectors are here.'
    for k,v in(('stitcher','Needles click'),('mourner','Someone is crying'),('mourner_scream','A scream'),('collector_siren','A siren, far off')): L['subtitles.doctor_nowhere.'+k]=v
    json.dump(L,open(A+'lang/en_us.json','w'),indent=2,ensure_ascii=False)
