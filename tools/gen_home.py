"""Everything 0.4 added: hanging flesh, smudged hand prints, faces for the jump scares and the desktop, sounds around the house and the lines said through its windows.
Run after gen_voices.py and gen_world.py. Usage: gen_home.py [art] [sound] [faces]"""
import os,sys,re,json,numpy as np
HERE=os.path.dirname(os.path.abspath(__file__));sys.path.insert(0,HERE);DO=sys.argv[1:] or['art','sound','faces']
if 'art' in DO:
    src=open(HERE+'/gen_world.py').read().split('# faded yellow wallpaper')[0];ns={'__file__':HERE+'/gen_world.py'};exec(src,ns);nz,save,J=ns['nz'],ns['save'],ns['J']
    from scipy.ndimage import gaussian_filter
    M=64;y,x=np.mgrid[0:M,0:M];g=np.random.default_rng(404)
    for v in range(4): # strands that hang, thin out and drip
        a=np.zeros((M,M));c=np.zeros((M,M,3));n=(5,4,3,6)[v]
        for i in range(n):
            cx=g.uniform(8,56);L=g.uniform(30,63);w0=g.uniform(2.6,5.6);ph=g.uniform(0,6);bone=v==2 and i==0
            cen=cx+2.6*np.sin(y/9+ph);w=np.where(y<L,w0*(1-.62*y/L)+1.3*np.exp(-((y-L+4)/3.2)**2)+.7*np.sin(y/3.3+ph),0);d=abs(x-cen);m=(d<w)&(y<=L)
            sh=1-.62*(d/np.maximum(w,.1))**2;base=np.array((206,190,158.)) if bone else np.array((142,30,32.))*(1 if i%2 else .8)
            t=base*(sh*(1+.22*nz(M,1.1)))[...,None];t[(d<w*.32)&(nz(M,1.3)>.25)]=(214,112,100);c[m]=t[m];a[m]=255
        cap=(y<5+4*nz(M,3));c[cap]=(np.array((96,14,17.))*(1+.3*nz(M,1.4))[...,None])[cap];a[cap]=255
        save(f'hanging_{v}',c,a);J(f'models/block/hanging_{v}',{"parent":"minecraft:block/cross","textures":{"cross":f"doctor_nowhere:block/hanging_{v}"}})
    J('blockstates/hanging',{"variants":{f"variant={i}":{"model":f"doctor_nowhere:block/hanging_{i}"} for i in range(4)}})
    hand=re.search(r"def hand\(.*?\n    return m\n",open(HERE+'/gen_world.py').read(),re.S)[0];h={'np':np,'nz':nz,'x':x,'y':y,'M':M,'g':g};exec(hand,h)
    for i in range(4):
        m=h['hand'](*((32,34,1.15,1,False),(24,38,1.,-1,False),(40,30,.95,1,False),(32,36,1.35,1,False))[i]).astype(float)
        if i==1: m=np.maximum(m,h['hand'](46,26,.9,1,False))
        k=gaussian_filter(m,.5);save(f'print_{i}',np.ones((M,M,1))*np.array((196,204,206.))*(1+.12*nz(M,1.5))[...,None],np.where(k>.45,255,0.));f=f"doctor_nowhere:block/print_{i}"
        J(f'models/block/print_{i}',{"textures":{"particle":f,"t":f},"elements":[{"from":[0,0,15.75],"to":[16,16,15.75],"shade":False,"faces":{"north":{"uv":[0,0,16,16],"texture":"#t"},"south":{"uv":[16,0,0,16],"texture":"#t"}}}]})
    J('blockstates/print',{"variants":{f"facing={f},variant={i}":{"model":f"doctor_nowhere:block/print_{i&3}","y":r} for i in range(8) for f,r in(('north',0),('east',90),('south',180),('west',270))}})
    # a tear: pale light in the middle, a glimpse of somewhere sunnier, a dark ragged lip
    Y,X=np.mgrid[0:128,0:64];t=np.sin(np.pi*np.clip((Y-3)/122,0,1))**.75;w=t*(13+3*nz(64,3,2).T[:,:64].repeat(1,0)[:128] if False else 13)+2.2*np.sin(Y/5.3)+1.6*np.sin(Y/2.1+1);d=abs(X-31.5-3*np.sin(Y/17))
    m=d<w;core=np.clip(1-d/np.maximum(w,.1),0,1);c=np.zeros((128,64,3));sky=np.array((150,196,246.))*(1+.12*np.sin(X/3+Y/7))[...,None];cl=(np.sin(X/4.0+np.sin(Y/9)*2)+np.sin(Y/6.0))>1.1;sky[cl]=(246,246,250)
    c=sky*(1-core[...,None]**3)+np.array((255,250,255.))*core[...,None]**3;rim=m&(d>w-2.2);c[rim]=(40,8,60);c=c*m[...,None]
    for i in range(2): save(f'rift_{i}',c[(1-i)*64:(2-i)*64],np.where(m,255.,0)[(1-i)*64:(2-i)*64]);f=f"doctor_nowhere:block/rift_{i}";J(f'models/block/rift_{i}',{"textures":{"particle":f,"t":f},"elements":[{"from":[0,0,8],"to":[16,16,8],"shade":False,"light_emission":15,"faces":{"north":{"uv":[0,0,16,16],"texture":"#t"},"south":{"uv":[16,0,0,16],"texture":"#t"}}}]})
    J('blockstates/rift',{"variants":{f"facing={f},variant={i}":{"model":f"doctor_nowhere:block/rift_{i&1}","y":r} for i in range(8) for f,r in(('north',0),('east',90),('south',180),('west',270))}})
if 'sound' in DO:
    src=open(HERE+'/gen_voices.py').read();head=src.split("S=json.load(open(R+'sounds.json'))")[0];tail=src.split('# creature noises for the new three\n')[1].split("OLD=OUT;")[0]
    ns={'__file__':HERE+'/gen_voices.py'};exec(head,ns);exec(tail,ns);N=ns;R,SR,f,verb,mix,t,shriek=(N[k] for k in('R','SR','f','verb','mix','t','shriek'));G=N['G']=np.random.default_rng(2604)
    N['G']=G;S=json.load(open(R+'sounds.json'));T=json.load(open(R+'voices.json'));FX={k:v[0] for k,v in N['LINES'].items()}
    SAY=dict(
     pale_witness=["You left the curtains open. I counted you.","This window faces you. All of them do."],
     hollow_swarm=["Warm light. Warm light. We see the warm light.","Glass is thin. Glass is very thin."],
     the_remnant=["You look so comfortable in my house.","I used to stand where you are standing."],
     skybound=["Little box.","I see in."],
     daystar=["Your lamps are very small.","I can see every room from here."],
     the_maw=["Glass tastes like nothing.","You are fogging up the window. No. That is me."],
     the_choir=["We can all see you. All of us can see you.","Open the window. Only one of us needs to fit."],
     the_tenant=["You forgot to lock this one.","Go back to sleep. I will watch the house."])
    for who,ls in SAY.items():
        for i,s in enumerate(ls):
            n=f'{who}_window{i+1}';k=f'{who}.window{i+1}';T[k]=dict(text=s,ticks=N['save'](n,FX[who](s)));S['voice.'+k]=dict(sounds=[dict(name='doctor_nowhere:voice/'+n,stream=False,attenuation_distance=40)])
    N['OUT']=R+'sounds/';save=N['save'];ns['OUT']=R+'sounds/'
    q=t(.22)
    def tap(p): return (np.sin(2*np.pi*p*q)+.6*np.sin(2*np.pi*p*2.76*q)+.35*np.sin(2*np.pi*p*5.4*q))*np.exp(-q*46)+f(G.normal(0,1,len(q)),1500,7000,2)*np.exp(-q*190)*.9
    save('glass_tap1',verb(mix(*[(int(o*SR),tap(1180+G.uniform(-60,60))*a) for o,a in((0,1),(.31,.8),(.6,1))]),.5,.22),.6)
    save('glass_tap2',verb(mix(*[(int(o*SR),tap(1040+G.uniform(-60,60))*a) for o,a in((0,.7),(.16,.8),(.3,.7),(.44,.9),(.95,1.))]),.5,.22),.6)
    def scr(s,b):
        z=t(s);r=np.cumsum(b*(1+.5*np.sin(np.pi*z/s))+20*f(G.normal(0,1,len(z)),None,9,2)/.02*.05)/SR;p=np.diff(np.floor(r),prepend=0);h=np.arange(int(.02*SR))/SR
        return f(np.convolve(p,np.sin(2*np.pi*1900*h)*np.exp(-h*300))[:len(z)]+.12*G.normal(0,1,len(z)),500,6200,2)*np.sin(np.pi*z/s)**.6
    save('scratch1',verb(mix(*[(int(o*SR),scr(d,140)) for o,d in((0,.7),(.85,.55),(1.6,1.1))]),.6,.22),.6);save('scratch2',verb(mix(*[(int(o*SR),scr(d,95)) for o,d in((0,1.5),(1.8,.4),(2.3,.4))]),.6,.22),.6)
    z=t(.75);save('beat',sum(np.where(z>=o,a*np.sin(2*np.pi*50*(z-o)*(1-.3*(z-o)))*np.exp(-(z-o)*19),0) for o,a in((0,1),(.2,.72)))+0*z,.9)
    a=shriek(1.5,520,.8,37);b=shriek(1.5,233,1.1,23);z=t(1.5);save('scare',verb(mix((0,a),(0,b),(0,np.tanh(3*f(G.normal(0,1,len(z)),40,900,2)*np.exp(-z*4)*6))),.8,.22),.95)
    def dread(s,fs,seed):
        z=t(s);r=np.random.default_rng(seed);x=sum(np.sin(2*np.pi*np.cumsum(q*(1+.012*np.sin(2*np.pi*z*r.uniform(.05,.16)+i)))/SR)*(.5+.5*np.sin(2*np.pi*z*r.uniform(.04,.12)+i*2)) for i,q in enumerate(fs));w=f(r.normal(0,1,len(z)),180,700,2)*(.5+.5*np.sin(2*np.pi*.09*z+1))
        return verb((x/len(fs)+.9*w/abs(w).max()*.5)*np.sin(np.pi*z/s)**.8,2.4,.4)
    save('dread1',dread(13,(41.2,43.6,61.7,65.4,123.5),1),.5);save('dread2',dread(15,(36.7,55,58.3,77.8,155.6),2),.5)
    z=t(14);far=sum(np.where((z>o)&(z<o+2.2),np.sin(2*np.pi*np.cumsum(p*(1-.09*np.clip((z-o)/2.2,0,1)))/SR)*np.sin(np.pi*np.clip((z-o)/2.2,0,1))**2,0) for o,p in((1,311),(5.2,293),(9.6,330)));save('dread3',verb(f(far+.25*np.sin(2*np.pi*41.2*z)*np.sin(np.pi*z/14),None,900,2),3.5,.72),.45)
    save('crawl',verb(mix(*[(int(o*SR),np.convolve(G.normal(0,1,int(.05*SR))*np.exp(-np.arange(int(.05*SR))/420),np.ones(30)/30)*G.uniform(.4,1)) for o in np.cumsum(G.uniform(.05,.2,26))]),.4,.2),.6)
    for k,n,d,sub in(('glass_tap',2,28,'Tapping on glass'),('scratch',2,28,'Scratching'),('beat',0,16,'Heartbeat'),('scare',0,32,'IT'),('dread',3,48,'Dread'),('crawl',0,28,'Something crawls')):
        S[k]=dict(subtitle='subtitles.doctor_nowhere.'+k,sounds=[dict(name='doctor_nowhere:'+k+(str(i+1) if n else ''),attenuation_distance=d) for i in range(max(1,n))])
        L=json.load(open(R+'lang/en_us.json'));L['subtitles.doctor_nowhere.'+k]=sub;L['block.doctor_nowhere.hanging']='Hanging Flesh';L['block.doctor_nowhere.print']='Hand Print';json.dump(L,open(R+'lang/en_us.json','w'),indent=2,ensure_ascii=False)
    json.dump(S,open(R+'sounds.json','w'),indent=1);json.dump(T,open(R+'voices.json','w'),indent=1)
if 'faces' in DO:
    import sculpt as C;from PIL import Image
    g=np.random.default_rng(13);W,H=640,360;yy,xx=np.mgrid[0:H,0:W];OUT=C.A+'textures/gui/';os.makedirs(OUT,exist_ok=True)
    def cut(m,yaw,zoom,w,h,cy):
        im=C.view(m,yaw,zoom,w,h,cy=cy);bg=(abs(im-np.array((58,62,70.))).sum(2)<1);im[bg]=0;return im,~bg
    for n,yaw,zoom,cy in(('pale_witness',14,700,3.5),('the_maw',0,760,1.12),('the_choir',-5,640,2.74),('the_tenant',10,760,2.2)):
        m=C.bake(n);im,_=cut(m,yaw,zoom,W,H,cy);r=np.hypot((xx-W/2)/(W*.44),(yy-H*.5)/(H*.62));v=np.clip(1.25-r**2,0,1)[...,None]
        o=np.clip((im/255)**1.12*2.1,0,1)*255*v*np.array((1.0,.92,.88));o+=g.normal(0,9,(H,W,1))*(o.mean(2,keepdims=True)>4);o=np.dstack([np.roll(o[...,0],3,1),o[...,1],np.roll(o[...,2],-3,1)])
        Image.fromarray(o.clip(0,255).astype(np.uint8)).save(OUT+f'scare_{n}.png');print(n)
    # cut-outs that stand on the desktop: dim, with black eyes
    os.makedirs(C.A+'desktop',exist_ok=True)
    for n,yaw,zoom,h,cy in(('pale_witness',-8,150,640,2.0),('the_remnant',0,300,640,1.0),('the_tenant',12,220,640,1.38)):
        m=C.bake(n);im,on=cut(m,yaw,zoom,320,h,cy);o=im*.62;Image.fromarray(np.dstack([o.clip(0,255),on*255.]).astype(np.uint8)).save(C.A+f'desktop/{n}.png')
    from PIL import ImageDraw,ImageFont
    FT='/usr/share/fonts/truetype/dejavu/DejaVuSerif-BoldItalic.ttf'
    for i,(a,b) in enumerate((("look","behind you"),("I followed you","out"),("you can close","the game"),("who is","typing?"),("I am still","in here"))):
        im=Image.new('L',(480,200));dr=ImageDraw.Draw(im)
        for q,s in enumerate((a,b)):
            x0=60+g.integers(0,40)
            for ch in s: dr.text((x0,58+q*72+g.integers(-5,6)),ch,fill=255,font=ImageFont.truetype(FT,int(g.integers(46,58))),anchor='lm');x0+=dr.textlength(ch,font=ImageFont.truetype(FT,50))*1.02
        k=np.array(im)/255.;pp=np.array((16,15,17.))+g.normal(0,3,(200,480,1));o=pp*(1-k[...,None])+k[...,None]*np.array((214,206,190.))*(.82+.18*g.random((200,480,1)))
        Image.fromarray(np.dstack([o.clip(0,255),np.full((200,480),255.)]).astype(np.uint8)).save(C.A+f'desktop/note_{i}.png')
