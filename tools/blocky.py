"""Everybody in the war, made of blocks: one body and one head per side, ordinary people, a doctor, an official. Bodies and
heads share a skeleton, so they can be mixed. Only the monsters are sculpted. Usage: blocky.py preview.png"""
import sys, os, json, struct, zlib
import numpy as np
from PIL import Image
A=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../src/main/resources/assets/doctor_nowhere/')
PX=.05625 # one pixel of a player
BONES=[('body',-1,(0,12,0)),('chest',0,(0,12.6,0)),('neck',1,(0,24,0)),('head',2,(0,24,0)),('arm_l',1,(6,22,0)),('arm_r',1,(-6,22,0)),('fore_l',4,(6,18,0)),('fore_r',5,(-6,18,0)),
 ('hand_l',6,(6,12.6,0)),('hand_r',7,(-6,12.6,0)),('leg_l',0,(2,12,0)),('leg_r',0,(-2,12,0)),('shin_l',10,(2,6,0)),('shin_r',11,(-2,6,0))]
IX={b[0]:i for i,b in enumerate(BONES)}
def seed(s): return np.random.default_rng(zlib.crc32(s.encode()))
def C(h): return np.array([h>>16&255,h>>8&255,h&255],float) if isinstance(h,int) else np.array(h,float)
class Face:
    """One side of a box, painted from its top left corner as somebody looking at it would see it."""
    def __init__(s,w,h): s.w,s.h=w,h; s.c=np.zeros((h,w,4))
    def fill(s,c,x0=0,y0=0,x1=None,y1=None,a=255):
        x1=s.w if x1 is None else x1; y1=s.h if y1 is None else y1; s.c[max(0,y0):max(0,y1),max(0,x0):max(0,x1),:3]=C(c); s.c[max(0,y0):max(0,y1),max(0,x0):max(0,x1),3]=a; return s
    def dot(s,c,*p):
        for x,y in p:
            x,y=int(x),int(y)
            if 0<=x<s.w and 0<=y<s.h: s.c[y,x,:3]=C(c); s.c[y,x,3]=255
        return s
    def cut(s,*p):
        for x,y in p:
            if 0<=x<s.w and 0<=y<s.h: s.c[y,x]=0
        return s
class Box:
    def __init__(s,bone,at,size,grow=0.,low=None,name='',cap=True):
        """at: the corner with the smallest x, y, z in pixels, y up, the front at -z. low: the bone the lower half follows."""
        s.bone,s.at,s.size,s.grow,s.low,s.name,s.cap=bone,np.array(at,float),size,grow,low,name,cap; w,h,d=[int(np.ceil(v)) for v in size]; s.f={k:Face(*q) for k,q in dict(front=(w,h),back=(w,h),left=(d,h),right=(d,h),top=(w,d),bottom=(w,d)).items()}
    def all(s,fn,sides=('front','back','left','right','top','bottom')):
        for k in sides: fn(s.f[k])
        return s
    def cloth(s,c,noise=9,fold=.10,sides=('front','back','left','right','top','bottom'),y0=0,y1=None,ends=True):
        """Fabric: a little lighter on top, darker below, with a few folds and no two pixels quite alike."""
        g=seed(s.name+s.bone+str(c)+str(y0))
        for k in sides:
            f=s.f[k]; flat=k in('top','bottom'); a=0 if flat else y0; b=f.h if flat or y1 is None else y1
            for y in range(a,b):
                for x in range(f.w):
                    t=(y-a)/max(1,b-a-1); v=1.06-.17*t if not flat else (1.1 if k=='top' else .72); v*=1-fold*((x*7+y*3+len(s.name))%5==0)-fold*.6*((x+y*5)%7==0)
                    if k in('left','right'): v*=.93
                    if k=='back': v*=.96
                    if ends and not flat and (x==0 or x==f.w-1): v*=.95
                    f.c[y,x,:3]=np.clip(C(c)*v+g.normal(0,noise*.45),0,255); f.c[y,x,3]=255
        return s
    def band(s,c,y,h=1,sides=('front','back','left','right'),noise=4):
        g=seed(s.name+str(c)+str(y))
        for k in sides:
            f=s.f[k]
            for yy in range(y,min(f.h,y+h)):
                for x in range(f.w): f.c[yy,x,:3]=np.clip(C(c)*(1 if k in('front','back') else .92)+g.normal(0,noise),0,255); f.c[yy,x,3]=255
        return s
    def blood(s,amount=.12,c=0x5E0A0C,sides=('front','left','right')):
        g=seed(s.name+'blood')
        for k in sides:
            f=s.f[k]
            for _ in range(int(f.w*f.h*amount*.5)):
                x,y=g.integers(f.w),g.integers(f.h)
                for i in range(g.integers(1,4)):
                    if y+i<f.h and f.c[y+i,x,3]>0: f.c[y+i,x,:3]=f.c[y+i,x,:3]*.25+C(c)*.75*g.uniform(.8,1.15)
        return s
    def dirt(s,amount=.5,c=0x4A3B2A,rows=4):
        g=seed(s.name+'dirt')
        for k in('front','back','left','right'):
            f=s.f[k]
            for y in range(max(0,f.h-rows),f.h):
                for x in range(f.w):
                    q=amount*(y-(f.h-rows)+1)/rows*g.random()*1.3
                    if f.c[y,x,3]>0: f.c[y,x,:3]=f.c[y,x,:3]*(1-q)+C(c)*q
        return s
    def rag(s,rows=3,chance=.45):
        g=seed(s.name+'rag')
        for k in('front','back','left','right'):
            f=s.f[k]
            for x in range(f.w):
                n=g.integers(0,rows+1) if g.random()<chance+.3 else 0
                for y in range(max(0,f.h-n),f.h): f.c[y,x]=0
        return s
    def no(s,*sides):
        for k in sides: s.f[k].c[:]=0
        return s

# ------------------------------------------------------------------ the plain body everybody starts from
def person(top,leg,hand,boot=0x2B2622,sleeve=None,boots=4,slim=False,bare=0,gloves=2):
    """bare: how many rows of the arm, from the hand up, show skin."""
    B={}; aw=3 if slim else 4; sleeve=top if sleeve is None else sleeve
    B['torso']=Box('chest',(-4,12,-2),(8,12,4),name='torso').cloth(top)
    for k,sd in(('l',1),('r',-1)):
        x=4 if sd>0 else -4-aw; a=Box('arm_'+k,(x,12,-2),(aw,12,4),low='fore_'+k,name='arm'+k).cloth(sleeve)
        if bare: a.cloth(hand,5,.03,('front','back','left','right'),12-bare,12)
        a.cloth(hand,5,.03,('front','back','left','right'),12-gloves,12); a.cloth(hand,5,.03,('bottom',)); B['arm_'+k]=a
        l=Box('leg_'+k,(0 if sd>0 else -4,0,-2),(4,12,4),low='shin_'+k,name='leg'+k).cloth(leg)
        if boots: l.cloth(boot,6,.05,('front','back','left','right'),12-boots,12); l.cloth(np.array(C(boot))*.6,3,.02,('bottom',)); l.band(C(boot)*.62,11)
        l.dirt(.45); B['leg_'+k]=l
    return B
def over(B,part,c=None,grow=.27,**k):
    """A second layer, the way a jacket sits over a shirt."""
    b=B[part]; o=Box(b.bone,b.at,b.size,b.grow+grow,b.low,name=part+'over',cap=False); o.no('top','bottom') if False else None
    if c is not None: o.cloth(c,**k)
    B[part+'_o']=o; return o
def coat(B,c,length=6,open_=True,arms=True,noise=8,c2=None):
    """Down over the thighs, open at the front."""
    t=over(B,'torso',c,noise=noise)
    if open_:
        for y in range(12): t.f['front'].cut((3,y),(4,y))
        for y in range(3): t.f['front'].cut((2-y//2,y),(5+y//2,y))
        for y in range(12): t.f['front'].dot(C(c)*.72,(2,y),(5,y)) if y>2 else None
    if length:
        for k in'lr':
            o=over(B,'leg_'+k,None,grow=.31); o.cloth(c2 if c2 is not None else c,noise,sides=('front','back','left','right'),y0=0,y1=length)
            if open_:
                for y in range(length): o.f['front'].cut((0,y) if k=='l' else (3,y))
    if arms:
        for k in'lr': o=over(B,'arm_'+k,None,grow=.25); o.cloth(c,noise,sides=('front','back','left','right'),y0=0,y1=9); o.cloth(c,noise,sides=('top',))
    return t
def belt(B,c=0x3A2A1C,y=10,buckle=0xB8A060):
    b=B.get('torso_o') or B['torso']; b.band(c,y); b.f['front'].fill(c,0,y,8,y+1); b.f['front'].dot(buckle,(3,y),(4,y)); return b
def strap(B,c=0x4A3824,left=True):
    b=over(B,'torso') if 'torso_o' not in B else B['torso_o']
    for i in range(8): x=i if left else 7-i; y=1+i; b.f['front'].dot(c,(x,y),(x,y+1)); b.f['back'].dot(c,(7-x,y),(7-x,y+1))
def bag(B,at,size,c,bone='chest',name='bag',noise=6,flap=None):
    b=Box(bone,at,size,name=name+str(at)).cloth(c,noise)
    if flap is not None: b.band(flap,0); b.f['front'].dot(C(c)*.6,(size[0]//2,1)); b.f['back'].dot(C(c)*.6,(size[0]//2,1))
    B[name+str(at)]=b; return b
def pouches(B,c,xs=(-3.5,-1.2,1.4),y=12.4,z=-3.3): 
    for x in xs: bag(B,(x,y,z),(2,2.4,1.2),c,'chest','pouch',flap=C(c)*.8)
def plates(B,c,trim=None):
    t=over(B,'torso',None,grow=.55); t.cloth(c,7,.05,('front','back'),1,9); t.cloth(c,7,.05,('left','right'),4,8)
    for f in('front','back'):
        for y in(3,6): t.f[f].fill(C(c)*.78,0,y,8,y+1)
        t.f[f].fill(C(c)*1.15,0,1,8,2)
        for x in(1,6): t.f[f].dot(trim if trim is not None else C(c)*.6,(x,0),(x,1))
    return t
def scarf(B,c,tail=True):
    B['scarf']=Box('chest',(-3.4,22.4,-2.7),(7,2.2,5.4),name='scarf').cloth(c,10,.16)
    if tail: bag(B,(1,17.5,-3.1),(2,5,1),c,name='tail')
def shoulders(B,c,h=3,noise=7,grow=.6):
    for k in'lr':
        a=B['arm_'+k]; o=Box(a.bone,a.at+np.array([0,12-h,0]),(a.size[0],h,4),grow,name='sh'+k).cloth(c,noise,.05); o.band(C(c)*.72,h-1); B['sh_'+k]=o
def armband(B,c,k='l',mark=None):
    a=B['arm_'+k]; o=Box(a.bone,a.at+np.array([0,7.6,0]),(a.size[0],2,4),.34,name='band').cloth(c,5,.03); B['armband']=o
    if mark: 
        for f in('left','right','front','back'): o.f[f].dot(mark,(1,0),(2,1))

BODY={}; HEAD={}
def body(fn): BODY[fn.__name__[2:]]=fn; return fn
def head(fn): HEAD[fn.__name__[2:]]=fn; return fn
SK=[0xD9A988,0xC08A66,0x8A5A3E,0xE6BFA2]; PALE=0xB9B0A6
@body
def b_collectors():
    B=person(0x25272B,0x202226,0x17181A,0x141414,boots=5,gloves=3); t=coat(B,0x2A2C31,7); belt(B,0x111111); strap(B,0x111111); armband(B,0xA51E1E,'l',0xE8E0D0)
    for y in(4,6,8): t.f['front'].dot(0x8C8C84,(5,y))
    bag(B,(-2.5,15,2.2),(5,7,2.4),0x3B3E42,name='tank'); b=bag(B,(-1.8,14.4,4.2),(1.6,7,1.2),0x8C1C1C,name='tube'); return B
@body
def b_forsaken():
    B=person(0x4A4438,0x3C382F,PALE,0x8E8577,sleeve=0x57503F,boots=2,bare=4); t=coat(B,0x4E4940,8,False,True); t.blood(.10); belt(B,0x8C744A,buckle=0x6E5A38)
    for k in'lr': B['leg_%s_o'%k].rag(4,.6); B['arm_%s_o'%k].rag(3,.6).dirt(.4,0x2E2820)
    for x in range(8): t.f['front'].dot(0xCFC6AE,(x,1+min(x,7-x)//1)) if x not in(3,4) else t.f['front'].dot(0xD8D0B8,(x,4),(x,5)) # a string of teeth
    bag(B,(-3.6,8,-2.9),(1,4,1),0x8C744A,'body','rope'); return B
@body
def b_free_camps():
    B=person(0x7A6A4A,0x4B4F59,SK[0],0x4A3522,boots=3); t=coat(B,0x5C6B3C,3); scarf(B,0xA8472E); belt(B); bag(B,(-3.5,13.5,2.2),(7,9,3),0x6E5434,flap=0x57402A,name='pack'); bag(B,(-4,21.6,2.4),(8,2.4,2.6),0x7C8552,name='roll')
    t.f['front'].fill(0x8C7A48,6,6,8,8); B['leg_r'].f['front'].fill(0x6A5A44,1,3,3,5); B['arm_l_o'].f['left'].fill(0x7F4B34,1,5,3,7); return B
@body
def b_ninth_division():
    B=person(0x5F6236,0x55582F,SK[0],0x2F241A,boots=4); over(B,'torso',None); plates(B,0x474A2A,0x2A2C18); pouches(B,0x6B6440); belt(B,0x3A3420); shoulders(B,0x4C4F2C,3)
    bag(B,(-3,14,2.6),(6,7,2.4),0x4F5230,flap=0x3D4024,name='radio'); b=bag(B,(-2.8,21,3.6),(.7,9,.7),0x1C1C1A,name='aerial')
    for k in'lr': o=Box('leg_'+k,B['leg_'+k].at+np.array([0,5,-.1]),(4,3,1),.35,name='knee').cloth(0x3E4126,5); B['knee'+k]=o
    return B
@body
def b_lantern_guard():
    B=person(0xCFC8B4,0xC4BCA6,0xB9A98A,0x5A4228,boots=4,gloves=3); t=coat(B,0xE6E0CF,8); belt(B,0x5A4228,buckle=0xE8C14A); scarf(B,0xD9A92E); shoulders(B,0xD9A92E,1,5,.45)
    for y in(4,6,8): t.f['front'].dot(0xE8C14A,(2,y),(5,y))
    for k in'lr': B['leg_%s_o'%k].band(0xD9A92E,7); B['arm_%s_o'%k].band(0xD9A92E,8)
    l=bag(B,(-6.2,8,-1.5),(3,4,3),0xFFD978,'body','lamp'); l.band(0x3A3026,0); l.band(0x3A3026,3); [l.f[s].dot(0x3A3026,(0,1),(0,2),(2,1),(2,2)) for s in('front','back','left','right')]; [l.f[s].dot(0xFFF4C8,(1,1),(1,2)) for s in('front','back','left','right')]; return B
@body
def b_salt_republic():
    B=person(0xE3DBC6,0xD5CCB4,SK[1],0x6B4A2C,boots=2); t=coat(B,0xEAE3D0,9,False); B['torso_o'].band(0x2FA8A0,9,2); strap(B,0x2FA8A0); scarf(B,0x2FA8A0,False)
    for k in'lr': B['leg_%s_o'%k].band(0x2FA8A0,8); B['arm_%s_o'%k].band(0xC9A24A,8)
    bag(B,(1.5,7,-2.9),(2.2,5,1),0x2FA8A0,'body','sash'); bag(B,(-5.6,9.4,-1),(2,3,2.4),0x7A5632,'body','purse',flap=0xC9A24A); return B
@body
def b_hollow_crown():
    B=person(0x7A1F3D,0x5A1730,0x8E8E92,0x77777C,sleeve=0x8A8A90,boots=6,gloves=4); t=over(B,'torso',0x7A1F3D); t.f['front'].fill(0xC9A24A,3,1,5,9); t.f['front'].fill(0xC9A24A,1,3,7,5); t.f['front'].dot(0x5A1730,(3,4),(4,4)); belt(B,0x4A3018,buckle=0xE8C14A)
    shoulders(B,0x9A9AA2,4,6,.75)
    for k in'lr': B['sh_'+k].band(0xC9A24A,3); o=over(B,'leg_'+k,None,.33); o.cloth(0x7A1F3D,sides=('front','back','left','right'),y0=0,y1=5); o.band(0xC9A24A,4); B['leg_'+k].cloth(0x85858B,6,.04,('front','back','left','right'),5,12)
    bag(B,(-4,9,2.2),(8,14,.8),0x651A34,name='cape'); return B
@body
def b_vesper_institute():
    B=person(0xAFC4D2,0x6F8696,0x9CC7D8,0x2A2E33,boots=2,gloves=3); t=coat(B,0xEDF1F2,8); t.f['front'].fill(0x5E2B2E,3,1,5,2,0); t.f['front'].fill(0x9FB2BE,0,4,2,6); t.f['front'].dot(0x2F6FA0,(0,3)); t.f['front'].dot(0xB02A2A,(1,3)); t.blood(.03)
    bag(B,(5.0,14,-2.6),(0,0,0),0) if 0 else None; o=bag(B,(-3.2,3.5,-2.75),(6.4,12,.6),0xC6D6DA,'body','apron'); o.blood(.10); return B
@body
def b_ironmouth_union():
    B=person(0x6B3E1E,0x3F3A34,0x4A3626,0x2A241E,sleeve=0x7A4A24,boots=5,gloves=4); t=over(B,'torso',None); t.cloth(0x4A2F1C,10,.12,('front',),2,12); belt(B,0x2A1C10,buckle=0xB5651D)
    [t.f['front'].dot(0x2A1C10,(1,y),(6,y)) for y in(0,1)]; [t.f['back'].dot(0x4A2F1C,(1,y),(6,y)) for y in range(10)]; bag(B,(-3.3,3,-2.75),(6.6,9.5,.7),0x4A2F1C,'body','apron',10); shoulders(B,0x8E8E88,3,8,.7)
    for x in(-3.2,.4): b=bag(B,(x,13,2.2),(2.8,9,2.8),0xB5651D,name='oxy'); b.band(0x3A3A38,0); b.band(0xD8D0B8,4)
    for b in B.values(): b.dirt(.35,0x1A1614,6)
    return B
@body
def b_drowned_fleet():
    B=person(0x1F3E5E,0x1B344F,0x6B4A2C,0x3B4A40,boots=5,gloves=3); t=coat(B,0x264C72,4,False); belt(B,0x5A4228); [t.f['front'].dot(0xC9A24A,(5,y)) for y in(2,4,6,8)]
    b=Box('chest',(-4.6,21.5,-3),(9,2.6,6),name='collar').cloth(0x9A7034,8,.08); b.band(0x6E4E22,2); B['collar']=b; bag(B,(-1.2,14.4,-3.3),(2.4,3,1),0x8C8C84,name='weight')
    bag(B,(-3,13,2.2),(6,8.5,3),0x9A7034,name='air').band(0x5A4228,3); bag(B,(3.6,8.4,-1.6),(1.6,4.5,3.2),0xB8A27A,'body','rope'); return B
@body
def b_pale_road():
    B=person(0x8C7450,0x6E5A40,SK[1],0x4A3522,boots=5); t=coat(B,0xB59C70,9); belt(B); strap(B,0x4A3522,False); scarf(B,0xB5562A,False); b=Box('chest',(-4.7,18,-2.7),(9.4,5.6,5.4),name='cape').cloth(0xC4AB7E,10,.14); b.rag(2,.4); B['cape']=b
    bag(B,(-3.5,12,2.8),(7,7,2.6),0x6E5434,flap=0x57402A,name='pack'); [x.dirt(.5,0x9A8258,7) for x in B.values()]; return B
@body
def b_hearthless():
    B=person(0x5B4636,0x4A4038,SK[3],0x2E2620,boots=3,bare=5); t=over(B,'torso',None); belt(B,0x2A1C14,buckle=0x7A7A74); a=bag(B,(-3.4,2.5,-2.75),(6.8,15,.7),0xA89880,'body','apron',9); a.blood(.5); a.rag(2,.5)
    B['torso'].rag(0); B['torso'].blood(.12); [B['arm_'+k].blood(.35) for k in'lr']; [bag(B,(x,9.2,2.2),(.8,3,.8),0x8C8C84,'body','hook') for x in(-3,-1,1)]
    bag(B,(3.7,7.5,-1),(1,5,2),0xA8A8A2,'body','cleaver'); return B
@body
def b_black_orchard():
    B=person(0xD8D2BC,0x2E5E2E,0x8C7A4A,0x26301E,boots=5,gloves=3); t=over(B,'torso',None); t.cloth(0x2E5E2E,9,.1,('front','back'),4,12); t.cloth(0x2E5E2E,9,.1,('left','right'),7,12)
    for f in('front','back'): [t.f[f].dot(0x2E5E2E,(1,y),(6,y)) for y in range(4)]
    t.f['front'].dot(0xC9A24A,(1,4),(6,4)); t.f['front'].fill(0x3E7240,2,6,6,9); belt(B,0x4A3522)
    for x in(-3.1,.4): bag(B,(x,13,2.2),(2.7,8.5,2.8),0x8FA33A,name='spray').band(0x3A3A30,0)
    bag(B,(-5.6,8.6,-1.2),(1.8,3.4,2.4),0x4A3522,'body','pouch'); return B
@body
def b_alder_rangers():
    B=person(0x4A5236,0x5A4C36,SK[0],0x3E2E1E,boots=4); t=coat(B,0x3E6B4F,0,False); strap(B,0x5A4228); belt(B,0x4A3522); c=bag(B,(-4.4,4,2.2),(8.8,19,1),0x3A6246,name='cloak',noise=16); c.rag(4,.6); b=Box('chest',(-4.7,18.6,-2.7),(9.4,5,5.4),name='mantle').cloth(0x457355,16,.2); b.rag(2,.6); B['mantle']=b
    bag(B,(-1.4,13,3.2),(3,9.5,2),0x5A4228,name='quiver'); [bag(B,(x,22,3.6),(.7,3.4,.7),0xD8CDB2,name='arrow') for x in(-1.2,0,1)]; [bag(B,(x,15.6,-3),(.8,1.8,.8),0xD8CDB2,name='bone') for x in(-2,-.6,.8)]; return B
@body
def b_glass_eye():
    B=person(0xDADAD6,0x4A525C,SK[0],0x1A1A1C,boots=2); t=coat(B,0x59626D,7); belt(B,0x2A2C30,buckle=0x9AA2AC); B['torso'].f['front'].fill(0x7A1E24,3,1,5,10); B['torso'].f['front'].dot(0x8E262C,(3,1),(4,3),(3,6)); [t.f['front'].dot(0x3A4048,(2,y),(5,y)) for y in range(2,6)]; t.f['front'].dot(0xE8E4D8,(6,3)); t.f['front'].dot(0xC0C8D0,(1,6)); bag(B,(4.2,7,-1.6),(1.4,4.6,3.6),0x3A2A1C,'body','file',flap=0xB8A060); return B
@body
def b_civ_a():
    B=person(0x9A4A34,0x3E4756,SK[0],0x3E2E20,boots=2); t=coat(B,0x5A4632,2); B['torso'].f['front'].fill(0xD8D0BC,3,0,5,2); [B['torso'].f['front'].dot(0x6E3222,(3,y),(4,y+1)) for y in(3,6,9)]; return B
@body
def b_civ_b():
    B=person(0x7E5A72,0x6A5048,SK[3],0x4A3426,boots=2,slim=True,bare=3); t=over(B,'torso',0x86617A); t.f['front'].fill(0xDCD2BE,2,0,6,1); belt(B,0x4A3426)
    s=Box('body',(-4.4,4.2,-2.7),(8.8,8.4,5.4),name='skirt').cloth(0x70546A,10,.2); s.band(0x5A4256,8); B['skirt']=s; return B
@body
def b_civ_c():
    B=person(0xC8BFA6,0x4E4636,SK[1],0x3A2C1E,boots=3,bare=5); t=over(B,'torso',None); t.cloth(0x6A4A2C,8,.1,('front',),3,12); [t.f['front'].dot(0x4A3320,(1,y),(6,y)) for y in range(3)]; belt(B,0x3A2818); bag(B,(-3.3,4,-2.75),(6.6,8.6,.7),0x6A4A2C,'body','apron'); [B['torso'].f['front'].dot(0xA89E84,(x,y)) for x,y in((2,1),(5,2),(3,0))]; return B
@body
def b_civ_d():
    B=person(0x4F6E63,0x5B4B40,SK[0],0x3A2C22,boots=3); t=over(B,'torso',0x567A6E,noise=12); [t.band(0xC9B98E,y,1) for y in(4,6)]; t.band(0x3E5A50,11); scarf(B,0xA39A86,False); [B['arm_'+k].band(0xC9B98E,4) for k in'lr']; return B
@body
def b_doctor():
    B=person(0xB7C7C2,0x5A6A72,SK[0],0x2E2E30,boots=2); t=coat(B,0xF0F0EA,8); t.f['front'].fill(0xB02A2A,0,3,2,6); t.f['front'].fill(0xF0F0EA,0,3,1,4); t.f['front'].fill(0xF0F0EA,0,5,1,6); t.blood(.05); armband(B,0xF0F0EA,'l'); o=B['armband']
    for f in('front','back','left','right'): o.f[f].dot(0xB02A2A,(1,0),(1,1),(2,0),(2,1))
    b=B['torso']; [b.f['front'].dot(0x26282C,(x,y)) for x,y in((2,0),(2,1),(3,2),(4,2),(5,1),(5,0),(4,3),(4,4))]; bag(B,(-6.4,8,-2),(2,4,4),0xE8E4DA,'body','case',flap=0xB02A2A); return B
@body
def b_official():
    B=person(0xE4E0D6,0x24262C,SK[3],0x141416,boots=2); t=coat(B,0x2A2D35,5); B['torso'].f['front'].fill(0x14161A,3,1,5,9); [t.f['front'].dot(0xC9A24A,(5,y)) for y in(5,7)]; t.f['front'].dot(0xC9A24A,(1,3)); t.f['front'].dot(0xB02A2A,(0,3)); strap(B,0x8C1C2C); shoulders(B,0x2A2D35,1,4,.5); [B['sh_'+k].all(lambda f:f.dot(0xC9A24A,(1,0),(2,0))) for k in'lr']; return B
@body
def b_prisoner():
    B=person(0xC2A68E,0x77705E,0xC2A68E,0xB08E76,boots=2,bare=10); t=over(B,'torso',0x8A8371); t.rag(6,.8); t.blood(.12); [B['torso'].f['front'].fill(0xA0826C,1,y,7,y+1) for y in(6,8,10)]
    for k in'lr': c=Box('fore_'+k,B['arm_'+k].at+np.array([0,1.6,0]),(4,1,4),.45,name='cuff').cloth(0x6E6E6A,5); B['cuff'+k]=c; B['leg_'+k].rag(0); B['leg_'+k].blood(.05)
    return B
# ------------------------------------------------------------------ heads
def skull(sk,hair=None,style='short',eye=0x3A2A1E,beard=None,brow=None,mouth=True,eyes=True,name='h',lips=None):
    H={}; h=Box('head',(-4,24,-4),(8,8,8),name=name).cloth(sk,6,.02); f=h.f['front']; s=C(sk)
    for y in range(8):
        for x in(0,7): f.c[y,x,:3]*=.93
    if eyes:
        for x,w in((1,2),(5,2)): f.fill(0xE9E6DF,x,4,x+w,5)
        f.dot(eye,(2,4),(5,4)); f.dot(C(eye)*.35,(2,4),(5,4)) if eye==0 else None
        for x in(1,2,5,6): f.dot(s*.80,(x,5))
    f.dot(s*.86,(3,5),(4,5)); f.dot(s*.78,(3,6),(4,6)) if not mouth else None
    if mouth: f.fill(lips if lips is not None else s*.62,3,6,5,7); f.dot(s*.8,(2,6),(5,6))
    hc=hair
    h.face=dict(skin=s,eye=C(eye),brow=C(brow if brow is not None else hair if hair is not None else 0x3A2C20)*.85,lips=C(lips) if lips is not None else s*.62,mouth=mouth,eyes=eyes)
    if hc is not None:
        bc=C(brow if brow is not None else hc); [f.dot(bc*.85,(x,3)) for x in(1,2,5,6)]
        rows={'short':(2,4,5),'messy':(2,5,6),'long':(2,8,8),'bun':(2,5,6),'bob':(2,8,8),'bald':(0,5,6),'buzz':(1,3,4)}[style]
        h.cloth(hc,9,.12,('top',)) if style!='bald' else None; h.cloth(hc,9,.12,('front',),0,rows[0]) if rows[0] else None
        for sd,face in(('left',0),('right',7)):
            for y in range(rows[1]):
                for x in range(8):
                    ff=x if sd=='left' else 7-x # the end next to the face
                    if y<rows[0] or ff>(2 if y<4 else 3 if style not in('long','bob') else 1): h.f[sd].dot(C(hc)*(1 if (x+y)%3 else .85),(x,y))
        if style=='bald': [h.f[sd].dot(s,(x,y)) for sd in('left','right') for y in range(3) for x in range(8)]
        h.cloth(hc,9,.12,('back',),3 if style=='bald' else 0,rows[2])
        if style in('messy','long','bob','bun','short'):
            o=Box('head',(-4,24,-4),(8,8,8),.45,name=name+'hair',cap=False); o.cloth(hc,11,.16,('top','back')); g=seed(name)
            for y in range(rows[2],8): o.f['back'].c[y]=0
            for x in range(8): 
                n=[1,2,1,2,2,1,2,1][x] if style!='messy' else int(g.integers(1,4)); [o.f['front'].dot(C(hc)*(1.05 if y%2 else .92),(x,y)) for y in range(n)]
            for sd in('left','right'):
                for y in range(rows[1]):
                    for x in range(8):
                        ff=x if sd=='left' else 7-x
                        if y<2 or ff>(3 if style in('short','messy','bun') else 1): o.f[sd].dot(C(hc)*(1.05 if (x*3+y)%4 else .86),(x,y))
            H['hair']=o
        if style=='bun': H['bun']=Box('head',(-1.6,29,4),(3.2,3.2,2.4),name='bun').cloth(hc,9,.14)
        if style=='long': H['fall']=Box('head',(-4,19.6,2.4),(8,6,2),name='fall').cloth(hc,10,.16).rag(2,.5)
    if beard is not None:
        f.fill(beard,1,6,7,8); f.fill(beard,2,5,6,6); f.dot(s*.55,(3,6),(4,6)); f.dot(C(beard)*.85,(1,7),(4,7),(6,6)); f.dot(s*.86,(3,5),(4,5)); [h.f[sd].fill(beard,0 if sd=='left' else 6,5,2 if sd=='left' else 8,8) for sd in('left','right')]
    H['skull']=h; return H
def hat(H,c,grow=1.,rows=4,front=3,name='hat',noise=6):
    o=Box('head',(-4,24,-4),(8,8,8),grow,name=name,cap=False).cloth(c,noise,.05,('top',)); o.cloth(c,noise,.05,('left','right','back'),0,rows); o.cloth(c,noise,.05,('front',),0,front); H[name]=o; return o
def brim(H,c,r=7,y=29.3,h=1,name='brim',noise=6): H[name]=Box('head',(-r,y,-r),(2*r,h,2*r),name=name).cloth(c,noise,.05); return H[name]
def crown_(H,c,w=8.6,y=30.2,h=3,name='crown',noise=6): H[name]=Box('head',(-w/2,y,-w/2),(w,h,w),name=name).cloth(c,noise,.07); return H[name]
def goggles(H,lens=0x1C2A30,c=0x4A3A28,y=27,z=-4.9):
    for x in(-3.6,.6): b=Box('head',(x,y,z),(3,2.4,1.2),name='gog').cloth(c,4); b.f['front'].fill(lens,1,0,3 if False else 2,2) ; b.f['front'].dot(C(lens)*1.9+25,(1,0)); H['gog'+str(x)]=b
@head
def h_collectors():
    H={'skull':Box('head',(-4,24,-4),(8,8,8),name='mask').cloth(0x26282B,5,.04)}; f=H['skull'].f['front']
    for x in(1,5): f.fill(0x5E6468,x,3,x+2,5); f.dot(0x9AA6AA,(x,3))
    o=Box('head',(-2,23.6,-6.2),(4,3.4,2.4),name='filter').cloth(0x3A3D40,5); [o.f['front'].dot(0x151617,(x,y)) for x in range(4) for y in range(3) if (x+y)%2]; H['filter']=o; hat(H,0x1D1F22,.95,5,2); H['stripe']=Box('head',(-1,31.9,-5.1),(2,1.3,10.2),name='stripe').cloth(0x8C1C1C,4); return H
@head
def h_forsaken():
    H={'skull':Box('head',(-4,24,-4),(8,8,8),name='pale').cloth(0xB4AB9E,8,.05)}; f=H['skull'].f['front']
    for x in(1,5): f.fill(0x0C0A0A,x,3,x+2,5); f.dot(0x6A2A26,(x,5),(x+1,5)); f.dot(0x5A1E1C,(x+(x==5),6))
    f.fill(0x5A1A1A,2,6,6,7); [f.dot(0x1A1010,(x,5),(x,7)) for x in(2,4)]; [f.dot(0x1A1010,(x,6)) for x in(2,4,5)]
    o=hat(H,0x5B5648,.62,8,2,'hood',10); [o.f['front'].dot(C(0x5B5648)*.8,(x,y)) for x in(0,7) for y in range(8)]; H['peak']=Box('head',(-3,31.6,-3.2),(6,1.7,8.4),name='peak').cloth(0x5B5648,10,.12); H['drape']=Box('chest',(-4.6,21,-2.6),(9.2,3.4,5.6),name='drape').cloth(0x534E41,10,.15).rag(1,.5); return H
@head
def h_free_camps(): H=skull(SK[0],0x4A3220,'short',beard=0x4A3220,name='fc'); o=hat(H,0x5C6B3C,.75,3,2,'wool',12); [o.band(0xA8472E,2)]; o.f['front'].fill(0xA8472E,0,1,8,2); H['bob']=Box('head',(-1.2,32.5,-1.2),(2.4,1.8,2.4),name='bob').cloth(0xA8472E,12); return H
@head
def h_ninth_division():
    H=skull(SK[0],0x3A2C1E,'buzz',name='nd'); hat(H,0x4B4E2C,1.05,3,2,'helmet',7); brim(H,0x43462A,5.5,28.9,1); H['strap']=Box('head',(-4,24,-4),(8,8,8),.18,name='strap',cap=False); [H['strap'].f[s].dot(0x2A2416,(x,y)) for s,x in(('left',2),('right',5)) for y in range(3,8)]; H['strap'].f['front'].fill(0x2A2416,0,7,8,8); goggles(H,0x23302E,0x2A2416,30.2,-6.2); return H
@head
def h_lantern_guard(): H=skull(SK[3],0xA08A5E,'short',beard=0xA08A5E,name='lg'); brim(H,0xE0D8C2,7,29.6,1); c=crown_(H,0xE6E0CF); c.band(0xD9A92E,2); b=Box('head',(-1,30.6,-5),(2,2,.8),name='badge').cloth(0xE8C14A,3); H['badge']=b; return H
@head
def h_salt_republic():
    H=skull(SK[1],0x1E1814,'short',mouth=False,name='sr'); H['skull'].f['front'].fill(0xEAE3D0,0,5,8,8); [H['skull'].f[s].fill(0xEAE3D0,0,5,8,8) for s in('left','right','back')]; H.pop('hair'); H['veil']=Box('head',(-4,24,-4),(8,3,8),.4,name='veil').cloth(0xE3DBC6,7,.12)
    H['t1']=Box('head',(-4.8,29,-4.8),(9.6,2.2,9.6),name='t1').cloth(0x2FA8A0,9,.16); H['t2']=Box('head',(-4.3,31,-4.3),(8.6,1.8,8.6),name='t2').cloth(0xEAE3D0,8,.16); H['t3']=Box('head',(-3.2,32.6,-3.2),(6.4,1.2,6.4),name='t3').cloth(0x2FA8A0,9,.16); H['gem']=Box('head',(-.8,30,-5.4),(1.6,1.6,.8),name='gem').cloth(0xE8C14A,3); H['tail']=Box('head',(-1.5,21,4.2),(3,9,1),name='tail').cloth(0x2FA8A0,9,.15); return H
@head
def h_hollow_crown():
    H={'skull':Box('head',(-4,24,-4),(8,8,8),.3,name='helm').cloth(0x8C8C94,8,.05)}; f=H['skull'].f['front']; f.fill(0x101012,0,3,8,4); f.fill(0x5E5E66,3,2,5,8); [f.dot(0x26262A,(x,y)) for x in(1,6,2,5) for y in(5,7) if (x+y)%2]; o=hat(H,0x9A9AA2,.8,2,2,'cap')
    for x in(-4.6,-1.1,2.4): 
        for z,n in((-5,'f'),(3.9,'b')): H['p%s%s'%(x,n)]=Box('head',(x,32.4,z),(2.2,2.4 if x!=-1.1 else 3.4,1.1),name='pt').cloth(0xD0A63E,6)
    for z in(-1.5,): H['pl']=Box('head',(-5,32.4,z),(1.1,2.4,2.6),name='pt').cloth(0xD0A63E,6); H['pr']=Box('head',(3.9,32.4,z),(1.1,2.4,2.6),name='pt').cloth(0xD0A63E,6)
    H['ring']=Box('head',(-5,31,-5),(10,1.6,10),name='ring').cloth(0xC9A24A,6,.04); H['ring'].f['front'].dot(0x9A1E30,(4,0),(5,0)); return H
@head
def h_vesper_institute(): H=skull(SK[3],0x8A7A5A,'short',mouth=False,name='vi'); H.pop('hair'); H['m']=Box('head',(-4,24,-4),(8,3.4,8),.35,name='m').cloth(0xBFD9E4,4,.08); H['cap']=Box('head',(-4,29,-4),(8,3,8),.5,name='cap').cloth(0xA9CBD9,5,.08); goggles(H,0x9FE0F0,0x40484E,27.2); H['lamp']=Box('head',(-1.2,29.8,-5.6),(2.4,2.4,1.2),name='lamp').cloth(0xD8DCDE,3); H['lamp'].f['front'].fill(0xFFFFF0,1,1,2,2); return H
@head
def h_ironmouth_union():
    H=skull(SK[1],0x2A2018,'buzz',mouth=False,name='iu'); H['skull'].dirt(.5,0x1A1410,8); r=Box('head',(-3.2,23.8,-5.6),(6.4,3.6,2.4),name='resp').cloth(0x7E7E78,8); [r.f['front'].dot(0x1C1C1A,(x,y)) for x in(1,3,5) for y in(1,2)]; H['resp']=r
    for x in(-5,3.4): H['can%s'%x]=Box('head',(x,23.8,-4.6),(1.6,2.6,2.6),name='can').cloth(0x5A5A56,5)
    hat(H,0xB5651D,1.05,3,2,'hard',7); brim(H,0x9A5418,5.7,28.9,.9); H['ridge']=Box('head',(-.8,32.8,-5),(1.6,1,10),name='ridge').cloth(0x8E4C14,5); l=Box('head',(-1.4,29.8,-6.6),(2.8,2.8,1.6),name='lamp').cloth(0x5A5A56,4); l.f['front'].fill(0xFFE9A8,1,1,2,2); H['lamp']=l; return H
@head
def h_drowned_fleet():
    H={'skull':Box('head',(-5,23.6,-5),(10,9.6,10),name='dive').cloth(0x9A7034,9,.06)}; b=H['skull']; [b.band(0x6E4E22,y) for y in(0,9)]; f=b.f['front']; f.fill(0x5E4420,2,2,8,8); f.fill(0x0E1A20,3,3,7,7); f.dot(0x3E6A7A,(3,3),(4,3),(3,4)); [f.dot(0x5E4420,(5,y)) for y in range(3,7)]
    for s in('left','right'): b.f[s].fill(0x5E4420,3,3,7,7); b.f[s].fill(0x0E1A20,4,4,6,6)
    H['top']=Box('head',(-2,33,-2),(4,1.4,4),name='top').cloth(0x6E4E22,6); H['hose']=Box('head',(1.6,20,5),(1.8,9,1.8),name='hose').cloth(0x24282A,5); return H
@head
def h_pale_road(): H=skull(SK[1],0x3A2A1C,'short',mouth=False,name='pr'); H['band']=Box('head',(-4,24,-4),(8,3.2,8),.4,name='band').cloth(0xB5562A,9,.14); brim(H,0x8A6E46,7.4,29.5,1); c=crown_(H,0x957850,8.4,30.4,3.4); c.band(0x4A3522,3 if c.f['front'].h>3 else 2); goggles(H,0x2A2620,0x5A4228,27); return H
@head
def h_hearthless():
    H={'skull':Box('head',(-4,24,-4),(8,8,8),name='hl').cloth(0xCDBFA0,8,.05)}; f=H['skull'].f['front']
    for x in(1,5): f.fill(0x120C0A,x,3,x+2,5)
    f.fill(0x4A1614,1,6,7,8); [f.dot(0xE4DCC4,(x,6 if x%2 else 7)) for x in range(1,7)]; f.dot(0x2A1A14,(3,0),(3,1),(4,2),(3,5),(4,5)); H['skull'].blood(.10); [H['skull'].f[s].fill(0x3A2A20,6 if s=='left' else 0,0,8 if s=='left' else 2,8) for s in('left','right')]; H['skull'].cloth(0x3A2A20,9,.15,('back','top'))
    for x in(-4.6,2.6): H['ear%s'%x]=Box('head',(x,31.6,-.6),(2,2.4,1.6),name='horn').cloth(0xBFAF8E,7)
    return H
@head
def h_black_orchard():
    H={'skull':Box('head',(-4,24,-4),(8,8,8),name='bo').cloth(0x2A2A20,6,.04)}; f=H['skull'].f['front']; [f.fill(0x4E5A3A,x,3,x+2,5) for x in(1,5)]; brim(H,0xCDBE86,7.4,29.4,1); c=crown_(H,0xD8CA94,8.4,30.3,2.8); c.band(0x2E5E2E,2)
    v=Box('head',(-5.4,22.6,-5.4),(10.8,7,10.8),name='net',cap=False)
    for s in('front','back','left','right'):
        for y in range(7):
            for x in range(11):
                if (x+y)%2: v.f[s].dot(0x24281C,(x,y))
    v.no('top','bottom'); H['net']=v; return H
@head
def h_alder_rangers():
    H={'skull':Box('head',(-4,24,-4),(8,8,8),name='ar').cloth(0x3A4A34,6,.05)}; m=Box('head',(-3.4,24.4,-5),(6.8,7,1.4),name='mask').cloth(0xD9CFB6,7,.04); f=m.f['front']; [f.fill(0x14100C,x,2,x+2,4) for x in(1,4)]; f.dot(0x5A4A38,(3,5),(3,6)); f.dot(0xB0A488,(2,6),(4,6)); H['mask']=m; H['snout']=Box('head',(-1.6,24.4,-6.8),(3.2,3,2),name='snout').cloth(0xD2C6AA,6); H['snout'].f['front'].dot(0x2A2018,(1,1),(2,1))
    hat(H,0x3E6B4F,.62,8,1,'hood',16); H['mantle']=Box('chest',(-4.5,21.6,-2.6),(9,2.8,5.4),name='m2').cloth(0x3A6246,14,.2)
    for s in(1,-1):
        for i,(x,y,w,h) in enumerate(((3,31.6,1,4),(4,34.4,2.6,1),(6,35,1,2.4),(3,35.2,1,2.6))): H['an%d%d'%(s,i)]=Box('head',(x if s>0 else -x-w,y,-2),(w,h,1),name='antler').cloth(0xCBBE9E,6)
    return H
@head
def h_glass_eye():
    H=skull(SK[3],0x2A2622,'short',name='ge'); brim(H,0x3A4048,6.2,29.6,.9); c=crown_(H,0x434A53,8.4,30.4,3); c.band(0x22262C,2); b=Box('head',(.4,26.7,-4.9),(3,2.6,1),name='lens').cloth(0x9AA2AC,3); b.f['front'].fill(0xDCE8F2,1,0,2,2); b.f['front'].dot(0xFFFFFF,(1,0)); H['lens']=b; return H
@head
def h_officer(): H=skull(SK[0],0x6A6058,'short',beard=None,name='of'); H['skull'].f['front'].fill(0x6A6058,2,5,6,6); H['c1']=Box('head',(-4.4,29.6,-4.4),(8.8,1.8,8.8),name='c1').cloth(0x1E1E1C,4); H['c2']=Box('head',(-5,31.2,-5),(10,1.8,10),name='c2').cloth(0x4A4C34,7,.06); H['visor']=Box('head',(-3.6,29.4,-6.6),(7.2,.8,2.6),name='visor').cloth(0x121210,3); H['b']=Box('head',(-1,30.6,-5.6),(2,2,.8),name='b').cloth(0xD0A63E,3); return H
@head
def h_wrong(): # everything is where it should be, nearly
    H=skull(0xD6B49A,0x3A2C20,'short',eye=0x0A0808,name='wr'); f=H['skull'].f['front']; s=C(0xD6B49A); [f.dot(s,(x,y)) for y in(3,4,5) for x in range(8)]; f.fill(0xEDEAE4,0,4,2,5); f.fill(0xEDEAE4,5,3,8,5); f.dot(0x0A0808,(1,4),(6,3),(6,4)); f.fill(0x4A1E1C,1,6,8,7); [f.dot(0xE8E2D4,(x,6)) for x in(2,3,4,5,6)]; f.dot(0x4A1E1C,(0,5),(7,5)); return H
@head
def h_sack():
    H={'skull':Box('head',(-4,24,-4),(8,8,8),.4,name='sack').cloth(0x9A8258,14,.18)}; f=H['skull'].f['front']; [f.dot(C(0x9A8258)*.6,(x,y)) for x,y in((2,3),(5,3),(3,5),(4,5))]; H['skull'].blood(.10); H['tie']=Box('head',(-4,24,-4),(8,1,8),.75,name='tie').cloth(0x6E5A38,8); H['knot']=Box('head',(-2,32,-2),(4,1.2,4),name='knot').cloth(0x8C744A,12); return H
def face(n,sk,hr,st,**k):
    def f(): return skull(sk,hr,st,name=n,**k)
    HEAD[n]=f
face('m0',SK[0],0x3A2618,'short',eye=0x3E5A7A); face('m1',SK[1],0x1E1612,'messy',beard=0x1E1612); face('m2',SK[2],0x14100E,'buzz',eye=0x2A1A10); face('m3',SK[3],0x9A9690,'bald',beard=0x9A9690,eye=0x4A5A4A)
face('f0',SK[3],0x7A3E1E,'long',eye=0x3E6A4A,lips=0xA85A50); face('f1',SK[1],0x1C1410,'bun',lips=0x8A3E38); face('f2',SK[2],0x16100E,'bob',eye=0x2A1A10,lips=0x6A2E2A); face('f3',SK[0],0xB8AFA0,'bun',eye=0x5A6A7A,lips=0xA06A60)
# ------------------------------------------------------------------ what they are feeling
MOODS=['blink','open']+[m+o for m in('happy','angry','scared','hurt','sad','tired') for o in('','_open')]
def feel(H,mood):
    """The same head with something going on in it. Only pixels of the face change, so the mesh is the same. None if it cannot be seen on this one."""
    h=H.get('skull'); q=getattr(h,'face',None)
    if q is None: return None
    f=h.f['front']; sk,eye,brow,lips=q['skin'],q['eye'],q['brow'],q['lips']; m,_,op=mood.partition('_'); was=f.c.copy(); white=C(0xE9E6DF); dark=C(0x2A0E0E); teeth=C(0xDAD4C6); E=(1,2,5,6)
    hairline={x:f.c[2,x].copy() for x in E}
    def clear(rows): [f.dot(sk,(x,y)) for y in rows for x in E]
    def eyes(whites=white,y=4,under=.80): [f.dot(whites,(x,y)) for x in(1,6)]; f.dot(eye,(2,y),(5,y)); [f.dot(sk*under,(x,5)) for x in E]
    if q['eyes']:
        if m=='blink': [f.dot(sk*.74,(x,4)) for x in E]
        elif m=='happy': clear((3,)); f.dot(brow,(1,3),(2,3),(5,3),(6,3)); eyes(under=.90); f.dot(sk*1.06,(1,5),(6,5))
        elif m=='angry': f.dot(brow*.8,*[(x,3) for x in E]); f.dot(brow*.8,(2,4),(5,4)) if False else None; eyes(whites=C(0xD8CFC4)); f.dot(brow*.55,(2,3),(5,3)); f.dot(sk*.66,(3,3),(4,3)); f.dot(sk*.72,(3,4),(4,4)); f.dot(brow*.9,(1,4),(6,4)) if False else None; f.dot(C(eye)*.7,(2,4),(5,4))
        elif m=='scared':
            f.dot(brow,(2,2),(5,2),(1,2),(6,2)); [f.dot(white,(x,y)) for x in E for y in(3,4)]; f.dot(eye*.6,(2,4),(5,4)); [f.dot(sk*.86,(x,5)) for x in E]
        elif m=='hurt': clear((3,4)); f.dot(brow,(1,3),(6,3)); f.dot(brow,(2,3),(5,3)); f.dot(sk*.55,(1,4),(2,4),(5,4),(6,4)); f.dot(sk*.62,(3,3),(4,3)); f.dot(sk*.74,(1,5),(6,5))
        elif m=='sad': clear((3,)); f.dot(brow,(2,2),(5,2),(1,3),(6,3)); eyes(whites=C(0xCFC8C0),under=.74); f.dot(C(0x9FB6C4)*.95+sk*.05,(1,5)) # one tear
        elif m=='tired': f.dot(brow*1.05,*[(x,3) for x in E]); eyes(whites=C(0xB8AEA2),under=.62); f.dot(sk*.80,(1,4),(6,4))
    if q['mouth']:
        def shut(): f.dot(sk,(2,6),(5,6),(3,7),(4,7))
        if m=='open': f.dot(dark,(3,6),(4,6)); f.dot(lips,(3,7),(4,7))
        elif m=='happy': shut(); f.dot(lips*.8,(2,5),(5,5)); f.dot(teeth if op else lips,(3,6),(4,6)); f.dot(lips,(2,6),(5,6)); f.dot(dark,(3,7),(4,7)) if op else None
        elif m=='angry': shut(); f.dot(teeth if op else lips*.7,(3,6),(4,6)); f.dot(lips*.7,(2,6),(5,6)); f.dot(dark,(3,7),(4,7),(2,7),(5,7)) if op else f.dot(lips*.8,(2,7),(5,7))
        elif m=='scared': shut(); f.dot(dark,(3,6),(4,6)); f.dot(dark if op else lips,(3,7),(4,7)); f.dot(lips,(2,6),(5,6)) if op else None
        elif m=='hurt': shut(); f.dot(teeth,(3,6),(4,6)) ; f.dot(teeth*.8,(2,6),(5,6)); f.dot(dark,(2,7),(3,7),(4,7),(5,7)) if op else None
        elif m=='sad': shut(); f.dot(lips*.85,(3,6),(4,6)); f.dot(lips*.7,(2,7),(5,7)); f.dot(dark,(3,7),(4,7)) if op else None
        elif m=='tired': shut(); f.dot(lips*.8,(3,6),(4,6)); f.dot(dark,(3,7),(4,7)) if op else None
    if not q['mouth']: f.c[5:]=was[5:] # a veil or a mask covers the rest
    return H if np.abs(f.c-was).max()>3 else None
# ------------------------------------------------------------------ into the game
def mesh(parts,out,kind,only=None):
    boxes=[b for b in parts.values() if b is not None]; shapes=[]
    for b in boxes:
        for k,f in b.f.items():
            if f.c[...,3].max()>0 and f.w and f.h: shapes.append((b,k,f))
    shapes.sort(key=lambda q:-q[2].h); W=128; x=y=row=0; place=[]
    for b,k,f in shapes:
        if x+f.w+1>W: x=0; y+=row+1; row=0
        place.append((x,y)); x+=f.w+1; row=max(row,f.h)
    Hh=1
    while Hh<y+row: Hh*=2
    Hh=max(32,Hh); T=np.zeros((Hh,W,4)); V=[];N=[];U=[];Bo=[];We=[];F=[]
    for (b,k,f),(tx,ty) in zip(shapes,place):
        T[ty:ty+f.h,tx:tx+f.w]=f.c; g=b.grow; a=b.at-g; z=b.at+np.array(b.size,float)+g; X0,Y0,Z0=a; X1,Y1,Z1=z
        # corners as somebody looking at the face sees them: top left, top right, bottom right, bottom left. The front is -z, +x is their right hand side seen from behind.
        q={'front':((X0,Y1,Z0),(X1,Y1,Z0),(X1,Y0,Z0),(X0,Y0,Z0),(0,0,-1)),'back':((X1,Y1,Z1),(X0,Y1,Z1),(X0,Y0,Z1),(X1,Y0,Z1),(0,0,1)),
           'left':((X1,Y1,Z0),(X1,Y1,Z1),(X1,Y0,Z1),(X1,Y0,Z0),(1,0,0)),'right':((X0,Y1,Z1),(X0,Y1,Z0),(X0,Y0,Z0),(X0,Y0,Z1),(-1,0,0)),
           'top':((X0,Y1,Z1),(X1,Y1,Z1),(X1,Y1,Z0),(X0,Y1,Z0),(0,1,0)),'bottom':((X0,Y0,Z0),(X1,Y0,Z0),(X1,Y0,Z1),(X0,Y0,Z1),(0,-1,0))}[k]
        n=q[4]; e=.02; tl,tr,br,bl=[np.array(p,float) for p in q[:4]]; u0,u1,v0,v1=(tx+e)/W,(tx+f.w-e)/W,(ty+e)/Hh,(ty+f.h-e)/Hh
        cuts=[0,1]
        if b.low and k not in('top','bottom'): cuts=[0,.5,1] # an elbow, or a knee
        for i in range(len(cuts)):
            t=cuts[i]
            for p,q2,u in((tl,bl,u0),(tr,br,u1)):
                V.append((p+(q2-p)*t)*PX); N.append(n); U.append((u,v0+(v1-v0)*t))
                if b.low: w=(k=='bottom')*1. if k in('top','bottom') else (0,.5,1)[i] if len(cuts)==3 else 0; Bo.append((IX[b.bone],IX[b.low],0,0)); We.append((int(round(255*(1-w))),255-int(round(255*(1-w))),0,0))
                else: Bo.append((IX[b.bone],0,0,0)); We.append((255,0,0,0))
        s=len(V)-2*len(cuts)
        for i in range(len(cuts)-1): a0=s+2*i; F+=[(a0,a0+2,a0+3),(a0,a0+3,a0+1)]
    if only: Image.fromarray(T.clip(0,255).astype(np.uint8)).save(A+f'textures/entity/people/{out}_{only}.png',optimize=True); return
    V,N,U=np.array(V),np.array(N,float),np.array(U); F=np.array(F)
    # what a limb is made of decides which limb it belongs to: the first bone is the one it hangs from
    os.makedirs(A+'meshes/people',exist_ok=True); os.makedirs(A+'textures/entity/people',exist_ok=True)
    with open(A+f'meshes/people/{out}.bin','wb') as f:
        f.write(struct.pack('>iii',len(BONES),len(V),len(F)))
        for n,p,v in BONES: e=n.encode(); f.write(struct.pack('>H',len(e))+e+struct.pack('>ifff',p,*[c*PX for c in v]))
        f.write(np.concatenate([V,N,U],1).astype('>f4').tobytes()); f.write(np.array(Bo,np.uint8).tobytes()); f.write(np.array(We,np.uint8).tobytes()); f.write(F.astype('>i4').tobytes()); f.write(bytes(len(F)))
    Image.fromarray(T.clip(0,255).astype(np.uint8)).save(A+f'textures/entity/people/{out}.png',optimize=True)
    return V,N,U,F,T
def show(ms,path,yaws=(20,200),S=190,H=300,cy=17*PX,span=36*PX):
    """A quick look, drawn without the game."""
    rows=[]
    for yaw in yaws:
        cells=[]
        for group in ms:
            im=np.zeros((H,S,3))+np.array((96,100,104)); zb=np.full((H,S),1e9); a=np.radians(yaw); R=np.array([[np.cos(a),0,np.sin(a)],[0,1,0],[-np.sin(a),0,np.cos(a)]]); pit=np.radians(8); R=np.array([[1,0,0],[0,np.cos(pit),-np.sin(pit)],[0,np.sin(pit),np.cos(pit)]])@R; k=H/span
            for V,N,U,F,T in group:
                P=(V-np.array([0,cy,0]))@R.T; M=N@R.T; X=S/2-P[:,0]*k; Y=H/2-P[:,1]*k; Z=P[:,2]
                for t in F:
                    n=M[t[0]]; x,y,z=X[t],Y[t],Z[t]; x0,x1,y0,y1=int(max(0,x.min())),int(min(S-1,x.max()+1)),int(max(0,y.min())),int(min(H-1,y.max()+1)); d=(y[1]-y[2])*(x[0]-x[2])+(x[2]-x[1])*(y[0]-y[2])
                    if abs(d)<1e-6 or x1<=x0 or y1<=y0: continue
                    gx,gy=np.meshgrid(np.arange(x0,x1+1)+.5,np.arange(y0,y1+1)+.5); a0=((y[1]-y[2])*(gx-x[2])+(x[2]-x[1])*(gy-y[2]))/d; a1=((y[2]-y[0])*(gx-x[2])+(x[0]-x[2])*(gy-y[2]))/d; a2=1-a0-a1; ok=(a0>=-1e-6)&(a1>=-1e-6)&(a2>=-1e-6)
                    zz=a0*z[0]+a1*z[1]+a2*z[2]; u=a0*U[t[0],0]+a1*U[t[1],0]+a2*U[t[2],0]; v=a0*U[t[0],1]+a1*U[t[1],1]+a2*U[t[2],1]; tx=(u*T.shape[1]).astype(int).clip(0,T.shape[1]-1); ty=(v*T.shape[0]).astype(int).clip(0,T.shape[0]-1); c=T[ty,tx]; ok&=(c[...,3]>10)&(zz<zb[y0:y1+1,x0:x1+1])
                    l=.62+.38*max(0,n@np.array([.35,.75,-.56])); im[y0:y1+1,x0:x1+1][ok]=(c[...,:3]*l)[ok]; zb[y0:y1+1,x0:x1+1][ok]=zz[ok]
            cells.append(im)
        rows.append(np.hstack(cells))
    return np.vstack(rows)
if __name__=='__main__':
    for d in('meshes','textures/entity'):
        for f in os.listdir(A+d+'/people'):
            if f!='stump.png': os.remove(A+d+'/people/'+f)
    Bs={n:mesh(f(),'body_'+n,'b') for n,f in BODY.items()}; Hs={n:mesh(f(),'head_'+n,'h') for n,f in HEAD.items()}
    seen=0
    for n,f in HEAD.items():
        for m in MOODS:
            H=feel(f(),m)
            if H: mesh(H,'head_'+n,'h',m); seen+=1
    print(seen,'faces with something on them')
    print(len(Bs),'bodies',len(Hs),'heads, most triangles',max(len(m[3]) for m in list(Bs.values())+list(Hs.values())))
    sides=[n for n in Bs if n in Hs]; R=[show([(Bs[n],Hs[n]) for n in sides[:8]],''),show([(Bs[n],Hs[n]) for n in sides[8:]]+[(Bs['official'],Hs['officer'])],''),show([(Bs[b],Hs[h]) for b,h in(('civ_a','m0'),('civ_b','f0'),('civ_c','m1'),('civ_d','f1'),('doctor','m3'),('prisoner','sack'),('civ_a','wrong'),('civ_b','f2'))],'')]
    Image.fromarray(np.vstack(R).clip(0,255).astype(np.uint8)).save(sys.argv[1])
