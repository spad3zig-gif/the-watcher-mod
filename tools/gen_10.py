"""Guns, tools, armor, machines you can place, and the paper the screens are drawn on. Everything solid is made of small
boxes cut from one sheet of materials. Usage: gen_10.py preview.png"""
import json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
R=os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','src/main/resources'))+'/assets/doctor_nowhere/'
T=R+'textures/';rng=np.random.default_rng(11)
def js(p,o): os.makedirs(os.path.dirname(R+p),exist_ok=True);json.dump(o,open(R+p,'w'),separators=(',',':'))
def noise(h,w,s,seed,o=4):
    g=np.random.default_rng(seed);out=np.zeros((h,w));a=1.
    for i in range(o):
        n=max(2,int(s*2**i));q=g.random((n+1,n+1));y=np.linspace(0,n,h,endpoint=False);x=np.linspace(0,n,w,endpoint=False);yi,xi=y.astype(int),x.astype(int);fy,fx=(y-yi)[:,None],(x-xi)[None];fy=fy*fy*(3-2*fy);fx=fx*fx*(3-2*fx)
        out+=a*((q[yi][:,xi]*(1-fx)+q[yi][:,xi+1]*fx)*(1-fy)+(q[yi+1][:,xi]*(1-fx)+q[yi+1][:,xi+1]*fx)*fy);a*=.5
    return out/(2-.5**(o-1))*2-1
def img(a,p,mode='RGB'): os.makedirs(os.path.dirname(T+p),exist_ok=True);Image.fromarray(np.clip(a,0,255).astype(np.uint8),mode).save(T+p)
MATS=dict(gun=(66,68,73),black=(33,33,36),steel=(146,150,156),wood=(116,76,44),dwood=(70,46,29),brass=(184,142,64),olive=(82,86,56),tan=(154,132,94),red=(146,36,30),cloth=(214,208,196),bone=(198,186,158),rust=(126,74,44),glass=(62,96,118),flesh=(134,42,42),screen=(104,158,96),rubber=(46,44,42))
MI={m:i for i,m in enumerate(MATS)}
def sheet():
    a=np.zeros((128,128,3))
    for m,c in MATS.items():
        i=MI[m];y,x=i//4*32,i%4*32;n=noise(32,32,3,i+3);f=noise(32,32,10,i+40,2);s=1+.10*n+.08*f
        if m in('wood','dwood'): s=1+.13*np.sin(np.arange(32)[:,None]*1.1+n*3)+.05*f
        if m in('cloth','tan','olive'): s=s*(1+.05*((np.arange(32)[:,None]+np.arange(32)[None])%2))
        q=np.array(c,float)[None,None]*s[...,None]
        if m in('gun','steel','olive','rust','black'): w=(noise(32,32,6,i+80)>.42);q[w]=q[w]*.8+np.array((92,66,48))*.2 if m!='rust' else q[w]*.75
        if m=='glass': q+=np.clip(np.sin((np.arange(32)[:,None]+np.arange(32)[None])*.3),.6,1)[...,None]*60-36
        if m=='screen': q*=(.82+.18*(np.arange(32)%2))[:,None,None]
        a[y:y+32,x:x+32]=q
    img(a,'item/parts.png');img(a,'block/parts.png');return a
SH=sheet()
class M:
    def __init__(s): s.e=[]
    def b(s,m,x0,y0,z0,x1,y1,z1,rot=None,glow=0):
        q=dict(m=m,f=[min(x0,x1),min(y0,y1),min(z0,z1)],t=[max(x0,x1),max(y0,y1),max(z0,z1)]);s.e.append(q)
        if rot: q['r']=rot # (axis, angle, origin)
        if glow: q['g']=glow
        return s
    def c(s,m,w,y0,y1,z0,z1,x=8,rot=None): return s.b(m,x-w/2,y0,z0,x+w/2,y1,z1,rot) # centered on x
    def tube(s,m,r,y,z0,z1,x=8): # a round thing along z: two crossed boxes
        k=r*.42;s.b(m,x-r,y-k,z0,x+r,y+k,z1);s.b(m,x-k,y-r,z0,x+k,y+r,z1);k=r*.75;return s.b(m,x-k,y-k,z0,x+k,y+k,z1)
    def up(s,m,r,x,z,y0,y1): k=r*.42;s.b(m,x-r,y0,z-k,x+r,y1,z+k);s.b(m,x-k,y0,z-r,x+k,y1,z+r);k=r*.75;return s.b(m,x-k,y0,z-k,x+k,y1,z+k)
    def json(s,display=None,particle='doctor_nowhere:item/parts',parent=None):
        out=[]
        for i,q in enumerate(s.e):
            a,b=np.clip(q['f'],-16,32),np.clip(q['t'],-16,32);d=b-a;k=MI[q['m']];u0,v0=k%4*4,k//4*4;fc={}
            for n,w,h in(('north',d[0],d[1]),('south',d[0],d[1]),('east',d[2],d[1]),('west',d[2],d[1]),('up',d[0],d[2]),('down',d[0],d[2])):
                w,h=min(4,max(.25,w*.5)),min(4,max(.25,h*.5));o=((i*7)%5*.25*(4-w)/1.25,(i*3)%4*.25*(4-h));fc[n]=dict(uv=[round(u0+o[0],3),round(v0+o[1],3),round(u0+o[0]+w,3),round(v0+o[1]+h,3)],texture='#p')
            e={'from':[round(float(v),3) for v in a],'to':[round(float(v),3) for v in b],'faces':fc}
            if 'r' in q: e['rotation']=dict(axis=q['r'][0],angle=q['r'][1],origin=list(q['r'][2]))
            if 'g' in q: e['light_emission']=q['g']
            out.append(e)
        j=dict(textures=dict(p='doctor_nowhere:item/parts',particle=particle),elements=out)
        if display: j['display']=display;j['gui_light']='side'
        if parent: j['parent']=parent
        return j
    def span(s): a=np.min([q['f'] for q in s.e],0);b=np.max([q['t'] for q in s.e],0);return a,b
def show_gun(m):
    a,b=m.span();L=b[2]-a[2];c=(a+b)/2;g=min(1.4,15.5/max(L*.93,1));yaw=112;return dict(
     thirdperson_righthand=dict(rotation=[0,0,0],translation=[0,2.2,-.5],scale=[.72]*3),thirdperson_lefthand=dict(rotation=[0,0,0],translation=[0,2.2,-.5],scale=[.72]*3),
     firstperson_righthand=dict(rotation=[0,3,0],translation=[-1.2,3.4,-1.5],scale=[.78]*3),firstperson_lefthand=dict(rotation=[0,-3,0],translation=[-1.2,3.4,-1.5],scale=[.78]*3),
     ground=dict(rotation=[0,0,90],translation=[0,1,0],scale=[.55]*3),fixed=dict(rotation=[0,90,0],translation=[round(float((c[2]-8)*.7),2),round(float((8-c[1])*.7),2),0],scale=[.7]*3),
     gui=dict(rotation=[24,yaw,0],translation=center(m,(24,yaw,0),g),scale=[round(g,3)]*3))
def show_thing(m,yaw=145,pitch=24,hand=.5,flat=False):
    a,b=m.span();r=max(np.linalg.norm((b-a)[[0,2]]),b[1]-a[1]+2);g=min(2.4,15/r)
    return dict(thirdperson_righthand=dict(rotation=[60,0,0] if not flat else [0,0,0],translation=[0,2.5,1],scale=[hand]*3),firstperson_righthand=dict(rotation=[0,-20,0],translation=[1.1,3.2,1],scale=[hand*1.3]*3),
     ground=dict(translation=[0,3,0],scale=[.5]*3),fixed=dict(rotation=[0,180,0],scale=[.8]*3),head=dict(scale=[.8]*3),gui=dict(rotation=[pitch,yaw,0],translation=center(m,(pitch,yaw,0),g),scale=[round(g,3)]*3))
def rot3(r):
    x,y,z=[math.radians(v) for v in r];X=np.array([[1,0,0],[0,math.cos(x),-math.sin(x)],[0,math.sin(x),math.cos(x)]]);Y=np.array([[math.cos(y),0,math.sin(y)],[0,1,0],[-math.sin(y),0,math.cos(y)]]);Z=np.array([[math.cos(z),-math.sin(z),0],[math.sin(z),math.cos(z),0],[0,0,1]]);return X@Y@Z
def center(m,r,g):
    a,b=m.span();c=rot3(r)@(((a+b)/2)-8)*g;return [round(float(-c[0]),2),round(float(-c[1]),2),0]
GUNS={}
def gun(n):
    def d(f): m=M();f(m);GUNS[n]=m;return f
    return d
def grip(m,z=10,mat='black',y=7,deep=4.2): m.c(mat,1.5,y-deep,y,z,z+2,rot=('x',-22.5,(8,y,z+1)))
def trig(m,z=8.5,y=7): m.c('black',.5,y-2.1,y-1.7,z-1.4,z+1.6);m.c('black',.5,y-2,y,z-1.7,z-1.3);m.c('steel',.35,y-1.4,y,z,z+.4)
def sights(m,y,z0,z1): m.c('black',.4,y,y+1.1,z0,z0+.5);m.c('black',1.4,y,y+.7,z1,z1+.6);m.c('steel',.5,y+.3,y+.75,z1-.05,z1+.65)
def scope(m,y,z0,z1,r=1.1): m.tube('black',r*.8,y,z0+1,z1-1);m.tube('black',r*1.25,y,z0,z0+2);m.tube('black',r*1.1,y,z1-1.6,z1);m.tube('glass',r*.95,y,z0-.06,z0+.3);m.tube('glass',r*.8,y,z1-.2,z1+.06);m.c('gun',.9,y-r-1.1,y-r*.5,z0+3,z0+3.8);m.c('gun',.9,y-r-1.1,y-r*.5,z1-3.4,z1-2.6);m.b('black',7.6,y+.7,(z0+z1)/2-.4,8.4,y+1.7,(z0+z1)/2+.4)
@gun('pistol')
def _(m): m.c('gun',1.6,8,9.7,2.5,10.5);m.c('black',1.5,7,8,3.5,10.2);m.tube('black',.45,8.9,2.1,2.7);grip(m,8,'black',7.4,4.6);m.c('dwood',1.7,4,6.6,8.4,9.9,rot=('x',-22.5,(8,7.4,9)));trig(m,6.6,7.2);sights(m,9.7,2.8,9.6);[m.c('black',1.68,8.3,9.4,8.4+.5*i,8.6+.5*i) for i in range(4)]
@gun('shotgun')
def _(m): m.tube('gun',.75,9.3,-12,5);m.tube('black',.6,8,-9.5,5);m.c('wood',2.1,7.2,8.6,-6,-.5);[m.c('dwood',2.2,7.3,8.5,-5.4+1.1*i,-5+1.1*i) for i in range(5)];m.c('gun',1.7,7.2,10,5,11);m.c('black',1.75,8.3,9.2,6.5,9);trig(m,8.8,7.2);m.c('wood',1.5,5.6,8.8,11,14,rot=('x',-22.5,(8,8,11)));m.c('wood',1.6,4.6,8.3,13.4,20);m.c('black',1.7,4.5,8.4,20,20.6);m.c('steel',.4,10,10.5,-11.8,-11.3)
@gun('rifle')
def _(m): m.tube('gun',.5,9,-13,0);m.tube('black',.75,9,-14.6,-12.8);m.c('black',2,8,10.2,-6,1);[m.c('gun',2.1,8.4+.7*(i%2),8.8+.7*(i%2),-5.6+1.1*i,-5+1.1*i) for i in range(6)];m.c('gun',1.8,7.2,10,1,11);m.c('black',1,10,10.5,-5,10);m.c('black',1.3,1.8,7.2,3.4,6,rot=('x',22.5,(8,7.2,4.7)));grip(m,9);trig(m,7.8,7.2);m.c('black',1.1,8,9,11,14);m.c('black',1.6,5.4,9.4,13.6,18.6);m.c('rubber',1.7,5.2,9.6,18.6,19.2);sights(m,10.5,-4.6,8.6);m.c('brass',.3,8.4,9.2,5.6,7,x=8.95)
@gun('sniper')
def _(m): m.tube('gun',.55,8.8,-16,0);m.tube('black',.85,8.8,-16,-13.4);m.c('olive',2,7,9,-4,12);m.c('gun',1.6,8.6,10,0,10);scope(m,12.2,-1.5,9.5);m.c('black',1.1,4.6,7,3,5.6);trig(m,8,7.1);m.c('olive',1.6,4.2,7.6,9,11,rot=('x',-22.5,(8,7,10)));m.c('olive',1.7,5,8.8,12,20);m.c('tan',1.8,8.4,9.8,14,18.4);m.c('rubber',1.8,4.8,9,20,20.7);m.b('steel',8.8,8.8,7,10.6,9.3,7.5);m.b('steel',10.3,8.3,6.9,11,9,7.6);[m.b('black',8+k*.6,3.2,-3.4,8+k*1.1,7.4,-3,('z',k*22.5,(8,7.2,-3))) for k in(1,-1)]
@gun('smg')
def _(m): m.tube('black',.55,9,-4,1);m.c('gun',1.8,7.8,10.2,0,10);m.c('black',1.9,8,9,-1.4,1.6);m.c('black',1.1,1.4,7.8,2,4);grip(m,7.4,'black',7.8);trig(m,6,7.8);m.c('steel',.5,9.2,9.6,10,16,x=7.3);m.c('steel',.5,9.2,9.6,10,16,x=8.7);m.c('black',2,6.4,9.8,16,16.6);sights(m,10.2,.6,8.6);m.c('steel',.6,9.3,9.8,3,4,x=9.1)
@gun('machine_gun')
def _(m): m.tube('gun',.65,9,-14,0);m.tube('black',.95,9,-15.6,-13.6);[m.tube('gun',.95,9,-11+1.5*i,-10.4+1.5*i) for i in range(6)];m.c('olive',2.4,7.2,10.2,-1,11.5);m.c('black',2.1,10.2,10.9,1,8);m.c('olive',3.4,2.6,7,1.6,6.2,x=8.4);[m.b('brass',6.2+.1*(i%2),7.4+.35*i,2.6+.1*i,7,7.7+.35*i,4.6) for i in range(5)];grip(m,9.2,'black',7.2);trig(m,8,7.2);m.c('dwood',1.7,5.2,9,11.5,18.4);m.c('rubber',1.8,5,9.2,18.4,19);m.c('steel',.6,11.6,12.2,1,6);m.c('steel',.5,10.8,12,1,1.6);m.c('steel',.5,10.8,12,5.4,6);[m.b('steel',8+k*.8,2.6,-10.2,8+k*1.3,8.4,-9.7,('z',k*22.5,(8,8.4,-10))) for k in(1,-1)];sights(m,10,-13,2)
@gun('rocket_launcher')
def _(m): m.tube('olive',1.7,10,-10,15);m.tube('black',2.1,10,15,18);m.tube('black',2,10,-10.8,-9);m.tube('red',1.1,10,-13,-10.4);m.tube('steel',.5,10,-14.4,-13);grip(m,3,'black',8.2);trig(m,1.8,8.2);grip(m,-3.6,'black',8.2,3.4);m.c('black',1.2,11.6,13.8,0,2.6,x=6.2);m.c('glass',.9,12,13.4,-.1,.2,x=6.2);m.c('tan',3.6,9,11,8,9.2);m.c('tan',3.6,9,11,-5.4,-4.6);m.c('dwood',1.6,7.4,8.4,6,11)
@gun('flare_gun')
def _(m): m.tube('red',1.25,9,1.5,8);m.tube('black',1.4,9,.9,2);m.tube('black',.9,9,.8,1.2);m.c('red',1.7,7.4,10,7.4,10.5);grip(m,8.2,'red',7.6,4.6);trig(m,6.8,7.6);m.c('black',.7,10,11,9.6,10.6)
@gun('sawn_off')
def _(m): m.tube('gun',.8,9.4,-3,6,x=7.25);m.tube('gun',.8,9.4,-3,6,x=8.75);m.tube('black',.5,9.4,-3.1,-2.8,x=7.25);m.tube('black',.5,9.4,-3.1,-2.8,x=8.75);m.c('dwood',2.6,7.6,8.8,-.5,5);m.c('gun',2.4,7.4,10,6,9.6);trig(m,8.4,7.4);m.c('dwood',1.7,3.6,8.4,9,11.4,rot=('x',-22.5,(8,8,10)));m.c('tan',1.9,5,6,9.4,11.8,rot=('x',-22.5,(8,8,10)));m.c('black',.5,10,11,9,9.8,x=7.4);m.c('black',.5,10,11,9,9.8,x=8.6)
@gun('marksman')
def _(m): m.tube('gun',.5,9,-15,1);m.tube('black',.8,9,-16,-14);m.c('olive',2,7.8,9.9,-6,2);m.c('gun',1.8,7.2,10,2,11);m.c('black',1,9.9,10.4,-5,10);scope(m,12,0,8.4,.95);m.c('black',1.2,3.2,7.2,3.6,6.2);grip(m,9);trig(m,7.8,7.2);m.c('olive',1.6,5.6,9.6,11,18.8);m.c('black',1.7,9,10,13,17);m.c('rubber',1.7,5.4,9.7,18.8,19.4)
@gun('flare_rifle')
def _(m): m.tube('brass',1.05,9.2,-9,2);m.tube('red',1.3,9.2,-10,-8.4);m.c('wood',2,7.3,8.7,-6,1);m.c('gun',1.9,7.2,10.2,2,9);m.tube('brass',1.9,8.6,3,6.6);[m.tube('red',.4,8.6+1.15*math.sin(a),2.8,3.1,x=8+1.15*math.cos(a)) for a in np.linspace(0,6.28,7)[:-1]];trig(m,8.2,6.9);m.c('wood',1.6,5.4,9,9,12,rot=('x',-22.5,(8,8,9)));m.c('wood',1.6,4.8,8.4,11.4,18);m.c('brass',1.7,4.7,8.5,18,18.5);m.c('cloth',1.75,6,8,13,14.4)
@gun('long_glass')
def _(m): m.tube('black',.55,8.8,-16,1);m.c('brass',.5,9.2,10,-15.8,-15.2);m.c('wood',1.9,7,8.8,-8,12);[m.c('brass',2,6.9,8.9,z,z+.6) for z in(-7.4,-1,5)];m.c('gun',1.5,8.6,9.8,1,10);m.tube('brass',1.15,12,-6,11);m.tube('brass',1.6,12,-7,-4.6);m.tube('glass',1.25,12,-7.08,-6.8);m.tube('black',1.3,12,10,12);[m.c('brass',.9,9.6,11.2,z,z+.8) for z in(-2,7)];trig(m,8,7);m.c('wood',1.5,5.6,8,11.4,14,rot=('x',-22.5,(8,7.6,11.6)));m.c('wood',1.6,4.6,8,13.4,20);m.c('cloth',1.9,6,8.4,-4,-2.6)
@gun('lance_gun')
def _(m): [m.tube('steel',.55,y,-10,4,x=x) for x,y in((7.3,9),(8.7,9),(8,10.2))];m.c('brass',2.8,8,11,-6,-5);m.c('brass',2.8,8,11,1,2);m.c('steel',.5,8.6,9.8,-16,-9);m.c('steel',.3,8.2,10.2,-14.6,-10);m.c('dwood',2.2,7,9,2,10);m.c('steel',2,8.6,10.6,3.6,9);trig(m,8,7);m.c('dwood',1.7,4.4,8.4,10,17.6);m.c('brass',1.8,4.3,8.5,17.6,18.2);m.c('red',1.85,5.2,7.4,12,13.4)
@gun('syringe_rifle')
def _(m): m.tube('steel',.4,9,-12,0);m.tube('steel',.15,9,-15.4,-12);m.c('cloth',1.9,7.6,10.2,0,10);m.tube('screen',1.1,11.4,1,7);m.tube('steel',1.25,11.4,.4,1.2);m.tube('steel',1.25,11.4,6.8,7.6);m.c('steel',.3,9.8,10.6,3,5,x=9);grip(m,8.6,'cloth',7.6);trig(m,7.2,7.6);m.c('cloth',1.3,6,9.4,10,17);m.c('glass',2,8,9.6,-1.4,.4);m.c('steel',1.4,5.8,9.6,17,17.5)
@gun('flamethrower')
def _(m): m.tube('gun',.7,9,-9,2);m.tube('rust',1.15,9,-11,-7.6);m.tube('black',.7,9,-11.2,-10.8);m.c('brass',.4,7,7.5,-10.6,0);m.c('red',.5,6.8,7.8,-11.2,-10.4);m.c('gun',2,7.4,10.2,1,9);m.up('rust',1.5,6.4,5,1.4,7.4);m.up('rust',1.5,9.6,5,1.4,7.4);m.up('brass',.6,6.4,5,7.4,8);grip(m,8,'black',7.4);trig(m,6.8,7.2);grip(m,-4.5,'black',8.4,3.2);m.tube('black',.55,8.6,9,14);m.c('steel',1.5,10.2,11,3,4)
@gun('harpoon')
def _(m): m.tube('gun',.8,9,-8,4);m.tube('steel',.3,9,-15,-8);m.c('steel',.3,8.2,9.8,-15.6,-14.4);m.c('steel',2.2,8.85,9.15,-14,-13);m.c('dwood',2.1,7,8.6,-5,9);m.c('gun',1.9,8.4,10.2,3,9);m.tube('tan',1.3,6,-3,0);m.c('gun',3.4,5.6,6.4,-1.8,-1.2);trig(m,8,7);m.c('dwood',1.7,4.6,8.4,9,16.4);m.c('rubber',1.8,4.4,8.6,16.4,17);m.c('steel',.4,10,11,-7.4,-7)
@gun('repeater')
def _(m): m.tube('gun',.6,9.4,-11,3);m.tube('gun',.45,8.2,-9,3);m.c('wood',1.9,7.3,9,-4,2);m.c('brass',1.7,7.2,10.2,2,9.4);m.c('steel',.4,4,4.5,6,10.4);m.c('steel',.4,4,7.2,6,6.5);m.c('steel',.4,4,7.2,10,10.5);m.c('wood',1.5,5.6,8.6,9.4,12,rot=('x',-22.5,(8,8,9.6)));m.c('wood',1.6,4.6,8.2,11.6,18.6);m.c('brass',1.7,4.5,8.3,18.6,19.1);sights(m,10.1,-10.6,3);m.c('steel',.5,10,11,9,9.7);m.c('tan',1.8,5.6,7.6,13,16)
@gun('gas_launcher')
def _(m): m.tube('olive',1.5,9.4,-7,2);m.tube('black',1.7,9.4,-7.6,-6.2);m.tube('black',1.1,9.4,-7.7,-7.4);m.c('gun',2.1,7.4,10.4,2,9);m.tube('olive',2.3,8.4,3,7.4);[m.tube('screen',.55,8.4+1.4*math.sin(a),2.9,3.1,x=8+1.4*math.cos(a)) for a in np.linspace(0,6.28,6)[:-1]];grip(m,8.6,'black',7.2);trig(m,8.4,6.6);grip(m,-3.6,'black',8,3.4);m.c('black',1.2,7,9,9,15);m.c('rubber',1.8,5,9.6,15,15.8)
@gun('quiet_bow')
def _(m): m.c('dwood',1.3,7.4,8.8,-6,8);m.c('wood',1.6,6.6,8.2,2,7);grip(m,7,'dwood',7.4,4);trig(m,5.8,7);m.c('dwood',1.3,6.4,8.6,8,14);m.b('bone',8,7.8,-5.4,13.6,8.6,-4.4,('y',-22.5,(8,8,-5)));m.b('bone',2.4,7.8,-5.4,8,8.6,-4.4,('y',22.5,(8,8,-5)));m.b('cloth',8,8.15,-2.4,13,8.3,-2.25,('y',22.5,(13,8.2,-2.6)));m.b('cloth',3,8.15,-2.4,8,8.3,-2.25,('y',-22.5,(3,8.2,-2.6)));m.tube('steel',.18,8.95,-9,1);m.c('steel',.5,8.7,9.2,-10,-8.8);m.c('red',.9,8.8,9.4,-.2,1);m.c('black',.8,8.8,9.6,1,2)
@gun('whisper')
def _(m): m.tube('black',1.05,9.2,-10,0);[m.tube('gun',1.12,9.2,-9+2*i,-8.7+2*i) for i in range(5)];m.c('gun',1.7,7.6,10.2,0,8.6);m.c('black',1.05,3,7.6,2.4,4.6);grip(m,6.4,'black',7.6);trig(m,5.2,7.6);m.c('steel',.4,9.4,9.8,8.6,13.6,x=7.4);m.c('steel',.4,9.4,9.8,8.6,13.6,x=8.6);m.c('black',1.8,6.8,10,13.6,14.2);m.c('black',1.2,10.2,11.6,2,4.4);m.c('red',.5,10.7,11.2,1.95,2.1)
@gun('stunner')
def _(m): m.c('cloth',2.2,7.8,10.4,0,9);m.c('black',2.3,8.4,9.6,1,4);[m.c('brass',.4,8.8,9.4,-2.6,0,x=x) for x in(7.2,8.8)];[m.c('steel',.7,8.7,9.5,-2.9,-2.4,x=x) for x in(7.2,8.8)];m.c('glass',1.4,10.4,11.4,3,7);grip(m,6.8,'black',7.8,4.6);trig(m,5.6,7.8);m.c('red',.8,9,9.8,8.9,9.3);[m.c('brass',2.4,8,8.3,4.6+1.1*i,5+1.1*i) for i in range(4)]
ITEMS={}
def item(n,**kw):
    def d(f): m=M();f(m);ITEMS[n]=(m,kw);return f
    return d
@item('rockets')
def _(m): m.up('olive',1.6,8,8,3,10);m.up('red',1.4,8,8,10,12);m.up('steel',.8,8,8,12,13.4);[m.b('black',8-3*(a=='x')-.2*(a=='z'),2,8-3*(a=='z')-.2*(a=='x'),8+3*(a=='x')+.2*(a=='z'),5,8+3*(a=='z')+.2*(a=='x')) for a in 'xz'];m.up('brass',1.7,8,8,5.6,6.2)
@item('flares')
def _(m): [ (m.up('red',.9,x,z,3,10.6),m.up('cloth',.95,x,z,5,6.4),m.up('black',.5,x,z,10.6,11.4)) for x,z in((6.6,8),(9.4,7.4),(8,9.6))];m.b('tan',5.4,7.4,6.4,10.6,8.2,10.8)
@item('fuel')
def _(m): m.b('red',4,2,6,12,12,10);m.b('red',4.6,12,6.6,8,12.8,9.4);m.b('black',8.6,12,7.2,11.2,14,8.8);m.b('black',4.4,13.6,7.4,8,14.4,8.6);m.b('black',4.4,12.6,7.4,5.2,14,8.6);m.b('steel',9.2,14,7.4,10.8,14.6,8.6);m.b('rust',3.9,2,5.9,12.1,3,10.1);[m.b('rust',5+k*3,5,5.9,5.8+k*3,10,6) for k in range(2)]
@item('scope')
def _(m): scope(m,8,1,15,1.6);m.c('gun',2.2,4.2,5,4,12)
@item('red_dot')
def _(m): m.c('gun',4,5,6.4,4,12);m.c('black',4.4,6.4,11.4,5,5.8,x=8);m.c('glass',3.2,7,10.8,4.9,5.9);m.c('red',.5,8.6,9.1,4.8,4.95);m.c('black',2,6.4,7.6,9,11.4);m.c('brass',.8,6,6.8,8,9,x=10.2)
@item('ext_mag')
def _(m): m.c('gun',3,2,12.6,5.4,10.4,rot=('x',22.5,(8,8,8)));m.c('black',3.3,1.4,2.4,5,10.8,rot=('x',22.5,(8,8,8)));m.c('brass',1.6,12.4,13.6,5.8,10,rot=('x',22.5,(8,8,8)));[m.c('black',3.1,4+2.4*i,4.4+2.4*i,5.3,10.5,rot=('x',22.5,(8,8,8))) for i in range(4)]
@item('grip')
def _(m): m.c('gun',3,11,12.4,3.6,12.4);m.up('rubber',1.7,8,8,3,11);[m.up('black',1.85,8,8,4+1.6*i,4.6+1.6*i) for i in range(4)];m.up('black',2,8,8,2.4,3.2)
@item('gun_light')
def _(m): m.tube('black',1.5,8,3,13);m.tube('black',2.3,8,1.6,5);m.tube('cloth',1.9,8,1.5,1.8);m.c('gun',2,9.6,11.4,6,11);m.c('red',.8,8,9,12.9,13.4)
@item('suppressor')
def _(m): m.tube('black',2,8,1,15);[m.tube('gun',2.1,8,2.4+2.4*i,2.9+2.4*i) for i in range(5)];m.tube('gun',.8,8,.9,1.1);m.tube('steel',1.2,8,15,16)
@item('scrap_metal')
def _(m): m.b('rust',3,3,4,11,4,12,('y',22.5,(8,3,8)));m.b('steel',5,4,5,12.6,4.8,10,('y',-22.5,(8,4,8)));m.b('gun',4,4.8,6,9,6.2,11,('z',22.5,(6,5,8)));m.b('rust',8.6,4.6,4.4,12,7.4,5.2,('x',22.5,(10,5,5)));m.up('steel',.7,6.4,9.4,5,9)
@item('kevlar_fiber')
def _(m): m.b('tan',3,3,4,13,5,12);m.b('olive',3.4,5,4.4,12.6,6.6,11.6);m.b('tan',3.8,6.6,4.8,12.2,8,11.2);m.b('brass',7.4,2.9,3.9,8.6,8.2,12.1);[m.b('bone',12.4,4+i*1.1,5+i*2,14.4,4.4+i*1.1,5.4+i*2) for i in range(3)]
@item('ceramic_plate')
def _(m): m.b('cloth',3.4,2.6,7,12.6,13.4,8.6);m.b('bone',4.2,3.4,6.6,11.8,12.6,7);m.b('black',3.2,7.6,6.5,12.8,8.2,8.8);m.b('red',9.6,4,6.5,11.2,5,6.7)
@item('composite_core')
def _(m): m.b('black',4,3,4,12,11,12);[m.b('screen',3.9,4.4+2.2*i,5+i*.6,12.1,5+2.2*i,11-i*.6) for i in range(3)];m.b('steel',3.6,2.6,3.6,12.4,3.6,12.4);m.b('steel',3.6,10.4,3.6,12.4,11.4,12.4);m.b('screen',6,11.4,6,10,12,10,glow=10)
@item('gun_parts')
def _(m): m.tube('gun',.9,4.4,2,13,x=5.4);m.b('gun',7,3,5,12,5.6,8);m.b('black',7.6,3,9,10,6.6,10.6);[m.b('steel',10.6+.5*math.cos(i),3+.5*i,11+.5*math.sin(i),11.4+.5*math.cos(i),3.3+.5*i,11.8+.5*math.sin(i)) for i in range(7)];m.b('brass',8.4,5.6,5.6,10.4,6.4,7.4)
@item('bandage')
def _(m): m.tube('cloth',3,6,4,12);m.tube('bone',1.2,6,3.9,12.1);m.b('cloth',8,2.9,4.2,13.6,3.4,11.8);m.b('red',7,8.7,6.6,9,9.1,9.4)
@item('splint')
def _(m): m.b('wood',5,2,6.4,6.8,14,7.6);m.b('wood',9.2,2,6.4,11,14,7.6);[m.b('cloth',4.6,3.4+3.6*i,6,11.4,5+3.6*i,8) for i in range(3)]
@item('painkillers')
def _(m): m.up('red',2.5,8,8,3,10.4);m.up('cloth',2.55,8,8,4.6,8.4);m.up('cloth',2.7,8,8,10.4,12.6);m.b('red',7.6,5.2,5.3,8.4,7.8,5.5);m.b('red',6.8,6.1,5.3,9.2,6.9,5.5)
@item('pliers')
def _(m): [ (m.b('red',8+k*1,2,7.4,8+k*2.4,8,8.6,('z',k*22.5,(8,8,8))),m.b('steel',8+k*.1,8,7.3,8+k*1.7,10,8.7),m.b('steel',8+k*.15,10,7.5,8+k*1.1,14,8.5)) for k in(1,-1)];m.b('gun',7.3,8.2,7,8.7,9.6,9)
@item('war_map',pitch=70,yaw=0)
def _(m): m.b('tan',2,6,2,8,6.4,14,('z',22.5,(8,6,8)) if 0 else None);m.b('tan',8,6,2,14,6.4,14);m.b('bone',2.4,6.4,2.4,13.6,6.55,13.6);[m.b(c,x,6.55,z,x+1.2,6.8,z+1.2) for c,x,z in(('red',4,4.4),('olive',10,5),('glass',6.6,9),('black',11,11),('red',4.4,11.4))];[m.b('dwood',4.6+.9*i,6.55,5.6+.55*i,5.2+.9*i,6.62,5.8+.55*i) for i in range(6)];m.b('dwood',7.9,6.5,2.2,8.1,6.66,13.8)
@item('radio')
def _(m): m.b('olive',2.4,3,5,13.6,11,10);m.b('black',3.2,4,4.7,8,10,5.1);[m.b('gun',3.4,4.4+1.1*i,4.6,7.8,4.8+1.1*i,4.8) for i in range(5)];m.b('screen',8.8,7.8,4.7,12.8,9.6,5.1,glow=6);[m.b('steel',9+1.9*i,4.6,4.4,10.2+1.9*i,5.8,5.1) for i in range(2)];m.b('steel',12.4,11,8,12.8,17,8.4,('z',-22.5,(12.6,11,8.2)));m.b('black',4,11,7,12,11.9,8);m.b('brass',2.3,10.4,4.9,13.7,10.8,10.1)
@item('camcorder')
def _(m): m.b('gun',5.4,5,4,10.6,10,12.4);m.tube('black',1.9,7.6,.8,4.2);m.tube('glass',1.4,7.6,.7,1);m.b('black',10.6,5.6,6,11.2,9.4,12);m.b('screen',11.2,6,6.4,11.4,9,11.6,glow=8);m.b('black',6.4,10,4.6,9.6,11.6,10.6);m.b('red',5.2,8.8,4.4,5.5,9.4,5);m.b('black',4.8,5.4,6.6,5.4,9.4,11.4);m.tube('black',.9,9.4,12.4,13.8,x=9);m.b('cloth',5.3,5.6,8,5.42,6.6,11)
@item('walkie_talkie')
def _(m): m.b('olive',5.4,2,6.4,10.6,11.6,9.6);m.b('black',9,11.6,7.4,10,17.4,8.4);m.b('black',6,3,6.1,10,6.6,6.5);[m.b('gun',6.2,3.4+.9*i,6,9.8,3.7+.9*i,6.2) for i in range(4)];m.b('screen',6.4,7.6,6.1,9.6,9,6.5,glow=5);m.b('red',10.5,7,7.2,11,9.4,8.8);m.b('steel',6,11.6,7.4,7.2,12.4,8.6)
@item('note',pitch=62,yaw=12)
def _(m): m.b('bone',4,6,2.6,12,6.2,13.4);[m.b('dwood',5,6.2,4+1.3*i,11-(i*7%4)*.6,6.24,4.3+1.3*i) for i in range(7)];m.b('red',9.4,6.2,11.4,11.4,6.26,12.6);m.b('tan',11,6.05,2.5,12.1,6.3,3.6)
@item('tape',pitch=50,yaw=20)
def _(m): m.b('black',2.6,5.4,4.4,13.4,7,11.6);m.b('cloth',3.6,7,5,12.4,7.1,8.6);[m.up('steel',1.1,x,9.4,6.9,7.2) for x in(5.6,10.4)];[m.b('dwood',4.4,7.1,5.6+.9*i,11.4-i,7.14,5.8+.9*i) for i in range(3)];m.b('gun',6.4,7,8.9,9.6,7.12,10.2)
@item('bone_pick')
def _(m): m.b('bone',7.3,2,7.3,8.7,9.6,8.7);m.b('bone',6.8,1.4,6.8,9.2,3,9.2);m.b('bone',7.6,9.6,7.6,8.4,14.6,8.4);m.b('bone',8.4,13.6,7.6,9.8,14.4,8.4);m.b('flesh',7.2,5,7.2,8.8,6,8.8)
@item('nest_piece')
def _(m): m.b('flesh',4.6,3,4.6,11.4,8,11.4);m.b('flesh',5.4,8,5.4,10.2,10.4,10.4,('y',22.5,(8,8,8)));m.b('bone',7.4,10,7.4,8.4,14,8.4,('z',22.5,(8,10,8)));m.b('bone',5,7,9,5.8,11.6,9.8,('z',-22.5,(5.4,7,9.4)) if 0 else None);[m.b('black',a,b,4.5,a+1.3,b+1.1,4.7) for a,b in((5.6,4.6),(8.8,5.8))];[m.b('flesh',3+3.4*i,2,4+2*i,4.2+3.4*i,3.6,5.6+2*i) for i in range(3)]
@item('uniform')
def _(m): m.b('olive',4,3,6,12,6,10);m.b('olive',4.4,6,6.4,11.6,8.4,9.6);m.b('black',7.4,2.9,5.9,8.6,8.6,10.1);m.b('brass',7.3,5.4,5.7,8.7,6.4,6);m.b('red',4.2,6.6,6.2,5.8,7.6,6.5);[m.b('brass',9.4+.8*i,7,6.2,9.8+.8*i,7.4,6.5) for i in range(2)]
@item('charge')
def _(m): [m.b('tan',3.6+3*i,4,5,6.4+3*i,11,8) for i in range(3)];m.b('black',3.2,6,4.8,12.8,7,8.2);m.b('gun',5.4,7.6,3.6,10.6,10.8,5);m.b('screen',6.2,8.4,3.4,9.8,10,3.7,glow=8);m.b('red',10.4,10.8,5.6,11,13,6.2,('z',-22.5,(10.6,10.8,6)));m.b('cloth',4.6,10.8,5.6,5.2,12.6,6.2)
@item('molotov')
def _(m): m.up('glass',2.3,8,8,2,9);m.up('rust',2.1,8,8,2.4,6.6);m.up('glass',1.1,8,8,9,12.6);m.b('cloth',7.2,12,7.2,8.8,14.4,8.8);m.b('cloth',8,13.6,7.4,10.6,14.6,8.6,('z',-22.5,(8,14,8)));m.b('red',10,12.8,7.5,11,14,8.5,glow=12)
@item('dog_whistle')
def _(m): m.tube('brass',1.2,8,3,12);m.b('brass',7,8.8,8.6,9,9.6,10.4);m.b('black',7.3,9,5.6,8.7,9.4,7);[m.b('black',8+2.4*math.cos(a)-.3,7+2.4*math.sin(a),12.4,8+2.4*math.cos(a)+.3,7.6+2.4*math.sin(a),12.9) for a in np.linspace(0,6.28,9)[:-1]]
@item('truck')
def _(m): m.b('olive',5,4,6.4,11,9,14);m.b('olive',4.8,4,1.6,11.2,7.4,6.4);m.b('olive',5.2,7.4,3.4,10.8,10.4,7);m.b('glass',5.6,8,3.2,10.4,10,3.6);m.b('wood',5.4,8.8,7.4,10.6,9.2,13.6);[m.tube('black',0,0,0,0) if 0 else (m.b('rubber',x,2,z,x+1.6,5.4,z+3.4),m.b('steel',x-.1,3.2,z+1.2,x+1.7,4.2,z+2.2)) for x in(4,10.4) for z in(2,10)];[m.b('cloth',x,5.6,1.4,x+1.2,6.8,1.7) for x in(5.2,9.6)];m.b('black',6.8,5,1.3,9.2,6.8,1.7)
def tool(m): return show_thing(m)
TOOLS={}
def toolm(n):
    def d(f): m=M();f(m);TOOLS[n]=m;return f
    return d
@toolm('combat_knife')
def _(m): m.b('black',7.3,1,7.2,8.7,6,8.8);[m.b('rubber',7.2,1.6+1.1*i,7.1,8.8,2+1.1*i,8.9) for i in range(4)];m.b('gun',6.8,6,6.4,9.2,6.7,9.6);m.b('steel',7.75,6.7,7.2,8.25,14,8.9);m.b('steel',7.8,14,7.6,8.2,15,8.9);m.b('gun',7.7,7,8.5,8.3,12.6,9);m.b('steel',7.8,15,8.1,8.2,15.8,8.9)
@toolm('cleaver')
def _(m): m.b('dwood',7.2,0,7.1,8.8,6,8.9);[m.b('brass',7.1,1.4+1.8*i,7.7,8.9,1.9+1.8*i,8.2) for i in range(3)];m.b('steel',7.7,6,5.2,8.3,15,10.4);m.b('steel',7.85,6.4,4.4,8.15,15,5.2);m.b('flesh',7.65,9.4,4.6,8.35,14,6.4);m.b('black',7.6,13.2,9.2,8.4,14,9.9)
@toolm('hook_axe')
def _(m): m.b('dwood',7.3,-6,7.3,8.7,15,8.7);m.b('tan',7.1,-4,7.1,8.9,1,8.9);m.b('gun',7.2,12,6.6,8.8,15.4,9.4);m.b('steel',7.6,11,2.6,8.4,16,6.6);m.b('steel',7.8,10.4,2,8.2,16.6,2.6);m.b('steel',7.6,14,9.4,8.4,15,13);m.b('steel',7.6,11,12.2,8.4,15,13);m.b('steel',7.6,11,10.6,8.4,11.8,13);m.b('flesh',7.5,11.4,2.4,8.5,14,3.4)
ARM={}
TIER=dict(scrap=('rust','steel','dwood'),kevlar=('black','olive','tan'),plated=('olive','gun','black'),heavy=('gun','black','red'))
for t,(a,b,c) in TIER.items():
    m=M();m.b(a,3,6,3,13,13,13);m.b(a,4,13,4,12,14.4,12);m.b(b,2.6,5.4,2.6,13.4,6.4,13.4) if t!='heavy' else (m.b(b,2.8,2.6,2.8,13.2,7,13.2),m.b('glass',4,7.4,2.6,12,10,3));m.b(c,2.9,8,5,3,9,11);m.b(b,7.2,6,2.7,8.8,14.6,13.2) if t=='scrap' else None;m.b(c,5,9.6,2.5,11,11.2,3) if t in('kevlar','plated') else None;ARM[t+'_helmet']=m
    m=M();m.b(a,3.4,2,5.6,12.6,12,10.4);m.b(a,3.4,12,5.8,6.2,14,10.2);m.b(a,9.8,12,5.8,12.6,14,10.2);m.b(b,4.4,6.6,4.8,11.6,11.6,5.6);m.b(c,3.2,3.4,5.4,12.8,4.8,10.6);[m.b(b if t!='kevlar' else c,4.2+2.7*i,2.6,4.6,6.4+2.7*i,5.8,5.6) for i in range(3)];(m.b(b,1.6,10.6,5.4,4,14.2,10.6),m.b(b,12,10.6,5.4,14.4,14.2,10.6)) if t in('plated','heavy') else None;m.b('red',10,10,4.7,11,11,4.85) if t=='heavy' else None;ARM[t+'_vest']=m
    m=M();[(m.b(a,x,2,6,x+3.6,12,10),m.b(b,x+.3,5,5.4,x+3.3,8.4,6),m.b(c,x-.1,9.6,5.8,x+3.7,10.4,10.2)) for x in(3.8,8.6)];m.b(a,3.8,11,5.8,12.2,14,10.2);m.b(c,3.6,12,5.6,12.4,13,10.4);ARM[t+'_leg_guards']=m
    m=M();[(m.b(a,x,3,6,x+3.6,10,10.4),m.b(a,x,3,3,x+3.6,6,6),m.b('rubber',x-.1,2,2.8,x+3.7,3.2,10.6),m.b(b,x+.2,6.4,5.6,x+3.4,9.4,6.1),m.b(b,x+.3,5.6,2.9,x+3.3,6.4,5) if t!='kevlar' else m.b(c,x+.4,6,4,x+3.2,6.5,6)) for x in(3.6,8.8)];ARM[t+'_boots']=m
for n,m in GUNS.items(): js(f'models/item/{n}.json',m.json(show_gun(m)));js(f'items/{n}.json',dict(model=dict(type='minecraft:model',model=f'doctor_nowhere:item/{n}')))
for n,(m,kw) in ITEMS.items():
    d=show_thing(m,**{k:v for k,v in kw.items()})
    js(f'models/item/{n}.json',m.json(d));js(f'items/{n}.json',dict(model=dict(type='minecraft:model',model=f'doctor_nowhere:item/{n}')))
for n,m in ARM.items(): js(f'models/item/{n}.json',m.json(show_thing(m)));js(f'items/{n}.json',dict(model=dict(type='minecraft:model',model=f'doctor_nowhere:item/{n}')))
for n,m in TOOLS.items():
    a,b=m.span();L=b[1]-a[1];g=round(15/L*1.12,3);d=dict(thirdperson_righthand=dict(rotation=[0,0,0],translation=[0,4,.5],scale=[.85]*3),firstperson_righthand=dict(rotation=[-20,0,8],translation=[1.13,3.2,1.13],scale=[.7]*3),ground=dict(translation=[0,2,0],scale=[.5]*3),fixed=dict(rotation=[0,90,0],scale=[.8]*3),gui=dict(rotation=[0,90,-45] if 0 else [0,-90,0],translation=center(m,(0,-90,0),g*.9),scale=[round(g*.9,3)]*3))
    js(f'models/item/{n}.json',m.json(d));js(f'items/{n}.json',dict(model=dict(type='minecraft:model',model=f'doctor_nowhere:item/{n}')))
# ---------------------------------------------------------------- blocks
def tex(n,a,mode='RGB'): img(a,f'block/{n}.png',mode)
g_=np.arange(32)
def fill(c,seed,amp=.12,s=4): n=noise(32,32,s,seed);f=noise(32,32,14,seed+9,2);return np.array(c,float)[None,None]*(1+amp*n+amp*.6*f)[...,None]
sb=np.zeros((32,32,3))
for r in range(4):
    for c in range(3):
        y0=r*8;x0=(c*16-8*(r%2));yy,xx=np.mgrid[0:32,0:32];d=((xx-x0-7.5)/8.4)**4+((yy-y0-3.5)/4.3)**4;k=d<1;sh=1.12-.5*np.clip(d,0,1);n=noise(32,32,8,r*3+c);col=np.array((168,148,106.))*(1+.1*n)[...,None]*sh[...,None];sb[k]=col[k]
sb[sb.sum(2)==0]=(62,52,36);tex('sandbags',sb)
fl=fill((104,30,32),5,.25);v=np.exp(-(noise(32,32,3,77)/.09)**2);fl=fl*(1-.45*v[...,None])+np.array((44,8,16.))*.45*v[...,None];h=noise(32,32,5,78)>.5;fl[h]=fl[h]*1.25+14;tex('nest_flesh',fl)
fr=[]
for i in range(8):
    p=.5+.5*math.cos(i/8*2*math.pi);yy,xx=np.mgrid[0:32,0:32];d=np.hypot(xx-15.5,yy-15.5);a=fl.copy()*(.8+.35*p);r=7+2.6*p;core=np.clip((r-d)/4,0,1)[...,None];a=a*(1-core)+core*np.array((196,34,30.));ring=np.exp(-((d-r-2)/1.4)**2)[...,None];a=a*(1-.6*ring)+ring*.6*np.array((30,4,10.));fr.append(a)
tex('nest_heart',np.vstack(fr));json.dump(dict(animation=dict(frametime=3,interpolate=True)),open(T+'block/nest_heart.png.mcmeta','w'))
fr=[]
for i in range(16):
    yy,xx=np.mgrid[0:32,0:32];n=np.sin(xx*.5+np.sin(yy*.35+i/16*6.283)*1.6)+np.sin(yy*.45-i/16*6.283);a=np.array((22,7,8.))[None,None]*(1+.45*n)[...,None];c=(n>1.35)[...,None];fr.append(np.where(c,np.array((120,26,18.)),a))
tex('cult_door',np.vstack(fr));json.dump(dict(animation=dict(frametime=2,interpolate=True)),open(T+'block/cult_door.png.mcmeta','w'))
def boards(seed,paper=False):
    im=Image.new('RGB',(32,32));d=ImageDraw.Draw(im);g=np.random.default_rng(seed)
    a=np.zeros((32,32,3))
    for r in range(4): n=noise(8,32,2,seed+r);a[r*8:r*8+8]=np.array((122,86,54.))*(1+.12*np.sin(np.arange(8)[:,None]*1.7+n*4)+.05*g.random((8,32)))[...,None]*(.9+.06*r);a[r*8]*=.45
    if paper:
        for x,y,w,h,c in((3,4,9,12,(214,204,180)),(14,3,7,8,(196,180,146)),(23,6,7,11,(222,214,196)),(5,18,10,9,(188,166,128)),(17,14,5,7,(150,40,32)),(17,22,12,7,(210,200,174))):
            a[y:y+h,x:x+w]=np.array(c)*(1+.05*g.random((h,w,1)));a[y+h-1,x:x+w]*=.7;[a.__setitem__((slice(q,q+1),slice(x+1,x+w-1-(q%3))),np.array((80,64,50.))) for q in range(y+3,y+h-1,2) if c[0]>160];a[y,x+w//2]=(140,24,20)
        a[:2]*=.5;a[-2:]*=.5;a[:,:2]*=.5;a[:,-2:]*=.5
    return a
tex('town_board',boards(3,True));tex('town_board_side',boards(8))
w=np.zeros((32,32,4))
for k in range(3):
    for x in range(32):
        y=8+8*k+3*math.sin(x*.62+k*2);
        for q in(0,1): w[int(y+q)%32,x]=(118+20*q,104+16*q,92+14*q,255)
        if x%5==k: [w.__setitem__((int(y+j)%32,(x+j//2)%32),(150,140,130,255)) for j in(-3,-2,-1,2,3,4)]
tex('barbed_wire',w,'RGBA')
B={}
m=B['payphone']=M();m.b('gun',4,0,9,12,2,15);m.b('gun',6.6,2,11,9.4,5,14);m.b('glass',3.4,5,7.6,12.6,16,14.6);m.b('black',4,5.6,7,12,15.4,8);m.b('steel',7.4,9.4,6.6,11.4,13.4,7.2);[m.b('black',7.8+1.2*i,9.8+1.2*j,6.4,8.6+1.2*i,10.6+1.2*j,6.7) for i in range(3) for j in range(3)];m.b('black',4.6,6.6,5.8,6.2,14.4,7);m.b('black',4.4,12.6,5.2,6.4,14.8,7);m.b('black',4.4,6.2,5.2,6.4,8.2,7);m.b('screen',7.4,13.8,6.6,11.4,14.8,7.1,glow=8);[m.b('steel',5+.3*(i%2),1.6+.8*i,7.4,5.5+.3*(i%2),2.4+.8*i,7.9) for i in range(6)]
m=B['gun_nest']=M();[m.b('steel',7.4,0,7.4,8.6,9,8.6,(a,k*22.5,(8,9,8))) for a,k in(('x',1),('x',-1),('z',1),('z',-1))];m.b('gun',6,8.6,6,10,10,10);m.b('gun',6.8,10,3,9.2,12.6,12);m.tube('black',.7,11.4,-6,3);m.b('olive',2.6,9,2.4,6.8,14,3);m.b('olive',9.2,9,2.4,13.4,14,3)
m=B['tunnel_hatch']=M();m.b('gun',0,0,0,16,3,16);m.b('rust',1.6,3,1.6,14.4,4,14.4);[m.b('steel',2+4*i,4,2,2.8+4*i,4.4,14) for i in range(4)];m.b('steel',5,4.6,6,11,5.4,6.8);m.b('steel',5,4,6,5.8,5,6.8);m.b('steel',10.2,4,6,11,5,6.8);m.b('red',12,3.9,12,13.6,4.6,13.6);m.b('black',.4,3,.4,1.6,4.6,1.6);m.b('black',14.4,3,14.4,15.6,4.6,15.6)
m=B['landmine']=M();m.up('olive',5,8,8,0,1.4);m.up('gun',2.4,8,8,1.4,2);m.up('red',.7,8,8,2,2.3)
def trap(shut):
    m=M();m.b('rust',1,0,7.2,15,.8,8.8);m.b('gun',5.4,.2,5.4,10.6,1,10.6)
    for k in(1,-1):
        z=8+k*5.4 if not shut else 8+k*.7;y=.4 if not shut else 6;m.b('rust',2,y-.4,z-.5,14,y+.6,z+.5);[m.b('rust',x,.2,min(8,z),x+.8,y+.4 if shut else 1,max(8,z)) for x in(2,13.2)];[m.b('steel',2.6+1.7*i,y+(.6 if not shut else -.2),z-.3,3.4+1.7*i,y+(2.4 if not shut else 1.6),z+.3) for i in range(7)]
    [m.b('gun',14+1.1*i,0,7.6+.4*(i%2),15.4+1.1*i,.5,8.2+.4*(i%2)) for i in range(2)];return m
B['bear_trap']=trap(False);B['bear_trap_shut']=trap(True)
m=B['generator']=M();m.b('gun',1,0,2,15,1.4,14);m.b('rust',2,1.4,3,10,9,13);m.b('olive',2.4,9,3.6,9.6,12.6,12.4);m.b('black',10,2,4,14,8,12);[m.b('gun',10.4+.9*i,2.4,3.8,10.8+.9*i,7.6,12.2) for i in range(4)];m.b('steel',1.4,1.4,2.4,1.9,13.6,2.9);m.b('steel',14.1,1.4,2.4,14.6,13.6,2.9);m.b('steel',1.4,1.4,13.1,1.9,13.6,13.6);m.b('steel',14.1,1.4,13.1,14.6,13.6,13.6);m.b('steel',1.4,13.4,2.4,14.6,14,2.9);m.b('steel',1.4,13.4,13.1,14.6,14,13.6);m.b('red',4,12.6,6,6,13.4,8);m.b('screen',10.6,8.2,3.9,13.4,10.4,4.2,glow=4);m.up('rust',.8,12,10,8,13)
def flood(on): m=M();m.b('gun',4,0,4,12,1,12);[m.b('steel',7.5,.6,7.5,8.5,10,8.5,None)];m.b('gun',6.6,9.4,6.6,9.4,10.6,9.4);m.b('black',2.6,10,6,13.4,16,10.6);m.b('cloth' if on else 'glass',3.4,10.8,5.7,12.6,15.2,6.1,glow=15 if on else 0);[m.b('gun',3,11+1.3*i,10.6,13,11.5+1.3*i,11.4) for i in range(4)];return m
B['floodlight']=flood(False);B['floodlight_on']=flood(True)
m=B['alarm_bell']=M();m.b('dwood',7,0,7,9,12,9);m.b('dwood',3,11,7,13,12.4,9);m.up('brass',2.8,8,5,5,8);m.up('brass',2,8,5,8,9.6);m.up('brass',3.3,8,5,4.2,5);m.b('gun',7.6,9.6,4.6,8.4,11,8);m.b('black',7.5,3.4,4.5,8.5,5,5.5);m.b('tan',7.8,.6,4.8,8.2,3.6,5.2)
m=B['boards']=M();[m.b('wood',-.4 if i%2 else .2,1+5*i,14+.2*i,16.2 if i%2 else 15.8,4.4+5*i,15.2+.2*i,('z',[4,-3,5][i]*0+(22.5 if 0 else 0),(8,3+5*i,15)) if 0 else None) for i in range(3)];m.b('dwood',2,0,15.2,4,16,16);m.b('dwood',12,0,15.2,14,16,16);m.b('wood',6.6,-1,13.4,9.4,17,14.2,('z',22.5,(8,8,14)));[m.b('steel',2.7+x,2.4+5*i,13.8+.2*i,3.3+x,3+5*i,14.1+.2*i) for i in range(3) for x in(0,10)]
BD=dict(thirdperson_righthand=dict(rotation=[75,45,0],translation=[0,2.5,0],scale=[.375]*3),firstperson_righthand=dict(rotation=[0,45,0],scale=[.4]*3),ground=dict(translation=[0,3,0],scale=[.25]*3),fixed=dict(scale=[.5]*3),gui=dict(rotation=[30,205,0],scale=[.62]*3))
def on_blocks(j): j['textures']={k:v.replace('item/parts','block/parts') for k,v in j['textures'].items()};return j
for n,m in B.items(): js(f'models/block/{n}.json',on_blocks(m.json({**BD,'gui':dict(rotation=[28,205,0],translation=center(m,(28,205,0),.62 if n not in('landmine','bear_trap') else .8),scale=[.62 if n not in('landmine','bear_trap') else .8]*3)})))
cube=lambda t,**k:dict(parent='minecraft:block/cube_all',textures=dict(all='doctor_nowhere:block/'+t))
for n in('sandbags','nest_flesh','nest_heart','cult_door'): js(f'models/block/{n}.json',cube(n))
js('models/block/town_board.json',dict(parent='minecraft:block/orientable',textures=dict(top='doctor_nowhere:block/town_board_side',side='doctor_nowhere:block/town_board',front='doctor_nowhere:block/town_board',particle='doctor_nowhere:block/town_board_side')))
js('models/block/barbed_wire.json',dict(ambientocclusion=False,textures=dict(w='doctor_nowhere:block/barbed_wire',particle='doctor_nowhere:block/barbed_wire'),elements=[{'from':[0,0,z],'to':[16,12,z],'shade':False,'faces':dict(north=dict(uv=[0,0,16,12],texture='#w'),south=dict(uv=[0,0,16,12],texture='#w'))} for z in(4,12)]+[{'from':[x,0,0],'to':[x,12,16],'shade':False,'faces':dict(east=dict(uv=[0,2,16,14],texture='#w'),west=dict(uv=[0,2,16,14],texture='#w'))} for x in(4,12)]))
one=lambda n:dict(variants={'':dict(model='doctor_nowhere:block/'+n)})
for n in('payphone','gun_nest','tunnel_hatch','landmine','alarm_bell','sandbags','nest_flesh','nest_heart','cult_door','town_board','barbed_wire'): js(f'blockstates/{n}.json',one(n))
js('blockstates/bear_trap.json',dict(variants={'shut=false':dict(model='doctor_nowhere:block/bear_trap'),'shut=true':dict(model='doctor_nowhere:block/bear_trap_shut')}))
js('blockstates/generator.json',one('generator'))
F=dict(north=0,east=90,south=180,west=270)
js('blockstates/floodlight.json',dict(variants={f'facing={f},lit={l}':dict(model='doctor_nowhere:block/floodlight'+('_on' if l=='true' else ''),y=y) for f,y in F.items() for l in('true','false')}))
js('blockstates/boards.json',dict(variants={f'facing={f}':dict(model='doctor_nowhere:block/boards',y=y) for f,y in F.items()}))
for n in('sandbags','barbed_wire','landmine','bear_trap','generator','floodlight','alarm_bell','boards','gun_nest','payphone','town_board','nest_flesh'):
    if n=='barbed_wire': js('models/item/barbed_wire.json',dict(parent='minecraft:item/generated',textures=dict(layer0='doctor_nowhere:block/barbed_wire')))
    js(f'items/{n}.json',dict(model=dict(type='minecraft:model',model='doctor_nowhere:'+('item/' if n=='barbed_wire' else 'block/')+n)))
# ---------------------------------------------------------------- what armor looks like when worn: 128x64, twice vanilla size
def worn(t):
    a,b,c=[np.array(MATS[q],float) for q in TIER[t]];k=2;outs=[]
    for legs in(False,True):
        im=np.zeros((64,128,4));
        def box(u,v,w,h,d,f):
            for n,(x,y,ww,hh) in dict(right=(u,v+d,d,h),front=(u+d,v+d,w,h),left=(u+d+w,v+d,d,h),back=(u+2*d+w,v+d,w,h),top=(u+d,v,w,d),bottom=(u+d+w,v,w,d)).items():
                q=f(n,ww*k,hh*k)
                if q is not None: im[y*k:(y+hh)*k,x*k:(x+ww)*k]=q
        def base(col,w,h,seed,edge=True):
            q=np.zeros((h,w,4));q[...,:3]=col*(1+.13*noise(h,w,4,seed)+.06*noise(h,w,9,seed+5,2))[...,None];q[...,3]=255
            if edge: q[0,:,:3]*=1.2;q[-1,:,:3]*=.6;q[:,0,:3]*=.8;q[:,-1,:3]*=.8
            if t=='scrap' and w>4: [q.__setitem__((slice(None),slice(x,x+1),slice(0,3)),q[:,x:x+1,:3]*.55) for x in range(5,w,7)];q[1::5,2::7,:3]=170
            return q
        def helmet(n,w,h):
            if n=='bottom': return None
            q=base(a,w,h,3)
            if n in('front','back','left','right'):
                cut=dict(scrap=9,kevlar=8,plated=8,heavy=16)[t] if n=='front' else 12 if t!='heavy' else 16;q[cut:]=0
                if t=='heavy' and n=='front': q[6:10,2:14,:3]=(40,60,74);q[6:10,2:14,3]=235;q[11:,:,:3]*=.8;q[12:15:2,4:12,:3]=(20,20,22)
                elif n=='front': q[cut-2:cut,:,:3]=b
                else: q[min(h,cut)-2:min(h,cut),:,:3]=b
                if t in('kevlar','plated') and n!='front': q[4:6,:,:3]=c*.8
                if t=='plated' and n=='front': q[2:5,5:11,:3]=c
            return q
        def chest(n,w,h):
            if n=='bottom': return None
            q=base(a,w,h,7)
            if n=='front':
                q[3:12,2:w-2,:3]=(b*(1+.08*noise(9,w-4,3,9))[...,None]);q[3,2:w-2,:3]*=1.25;q[11,2:w-2,:3]*=.6
                for i in range(3): q[14:20,1+5*i:5+5*i,:3]=c*(1.1 if i%2 else .95);q[14,1+5*i:5+5*i,:3]*=1.25;q[19,1+5*i:5+5*i,:3]*=.6
                if t=='heavy': q[5:7,10:12,:3]=(170,30,24)
            if n=='back': q[4:15,3:w-3,:3]*=.75;q[12:14,:,:3]=c
            if n in('left','right'): q[8:11,:,:3]=c;q[15:18,:,:3]=c
            if h>20: q[22:]=0
            return q
        def arm(n,w,h):
            if n=='bottom': return None
            cut=dict(scrap=9,kevlar=6,plated=11,heavy=22)[t];q=base(b if t in('plated','heavy') else a,w,h,13)
            if n=='top': return q
            q[cut:]=0;q[max(0,cut-1):cut,:,:3]*=.5
            if t=='heavy': q[11:14]=0
            return q
        def boot(n,w,h):
            if n=='top': return None
            q=base(a,w,h,17)
            if n=='bottom': q[...,:3]=(30,28,26);return q
            q[:13]=0;q[13:14,:,:3]=c;q[h-3:,:,:3]=(34,32,30)
            if n=='front': q[16:20,2:w-2,:3]=b
            return q
        def waist(n,w,h):
            if n in('top','bottom'): return None
            q=base(a,w,h,19);q[:14]=0;q[14:17,:,:3]=c;(q.__setitem__((slice(14,17),slice(w//2-2,w//2+2),slice(0,3)),np.array((180,140,70.))) if n=='front' else None);return q
        def leg(n,w,h):
            if n=='bottom': return None
            q=base(a,w,h,23)
            if n=='top': return q
            q[18:]=0
            if n=='front': q[7:13,1:w-1,:3]=b;q[7,1:w-1,:3]*=1.25;q[12,1:w-1,:3]*=.6
            if n in('left','right'): q[3:5,:,:3]=c
            return q
        if not legs: box(0,0,8,8,8,helmet);box(16,16,8,12,4,chest);box(40,16,4,12,4,arm);box(0,16,4,12,4,boot)
        else: box(16,16,8,12,4,waist);box(0,16,4,12,4,leg)
        outs.append(im)
    img(outs[0],f'entity/equipment/humanoid/{t}.png','RGBA');img(outs[1],f'entity/equipment/humanoid_leggings/{t}.png','RGBA');js(f'equipment/{t}.json',dict(layers=dict(humanoid=[dict(texture='doctor_nowhere:'+t)],humanoid_leggings=[dict(texture='doctor_nowhere:'+t)])))
for t in TIER: worn(t)
# ---------------------------------------------------------------- screens
n1,n2,n3=noise(256,256,3,1,6),noise(256,256,40,2,2),noise(256,256,6,3,5);y,x=np.mgrid[0:256,0:256];e=np.minimum(np.minimum(x,255-x),np.minimum(y,255-y));p=np.array((206,186,146.))[None,None]*(1+.10*n1+.05*n2)[...,None]
edge=np.clip(1-(e+6*n3)/26,0,1)[...,None];p=p*(1-.55*edge)+np.array((92,62,34.))*.55*edge
for q in(64,128,192): p[q-1:q+1]*=.88;p[:,q-1:q+1]*=.88;p[q+1:q+3]*=1.05;p[:,q+1:q+3]*=1.05
r=np.hypot(x-186,y-64);ring=np.exp(-((r-23-2*n3)/1.8)**2)[...,None]*.28;p=p*(1-ring)+ring*np.array((92,54,26.));a=np.where(e+7*n3>1.5,255,0);img(np.dstack([p,a]),'gui/paper.png','RGBA')
p=np.array((30,27,25.))[None,None]*(1+.22*noise(128,256,4,8,5)+.12*noise(128,256,60,9,2))[...,None];y,x=np.mgrid[0:128,0:256];e=np.minimum(np.minimum(x,255-x),np.minimum(y,127-y));p[e<1]=(84,74,62);p[e==1]=(14,12,11);img(np.dstack([p,np.full((128,256),236)]),'gui/plate.png','RGBA')
y,x=np.mgrid[0:256,0:256];w=(np.sin(x*1.57)*.5+.5)*(np.sin(y*1.57)*.5+.5);p=np.array((62,46,28.))[None,None]*(.35+.9*w)[...,None]*(1+.35*noise(256,256,3,12,4))[...,None];h=(noise(256,256,60,13,2)>.55);img(np.dstack([p*.55,np.where(h,215,253)]),'gui/sack.png','RGBA')
im=Image.new('L',(256,512),0);d=ImageDraw.Draw(im);d.ellipse((104,14,152,86),fill=255);d.polygon([(118,78),(138,78),(140,104),(186,122),(196,300),(186,392),(178,392),(178,250),(170,170),(164,300),(168,506),(140,508),(130,320),(124,320),(116,508),(88,506),(92,300),(86,170),(78,250),(78,392),(70,392),(60,300),(70,122),(116,104)],fill=255);im=im.filter(ImageFilter.GaussianBlur(5));m=np.asarray(im,float);img(np.dstack([np.full((512,256,3),7),m]),'gui/figure.png','RGBA')
# what is wrong with you, nine small pictures
im=Image.new('RGBA',(144*4,64),(0,0,0,0));d=ImageDraw.Draw(im);O=lambda i:i*64
def drop(i,x,y,s,c): d.polygon([(O(i)+x,y-s*1.5),(O(i)+x+s,y+s*.2),(O(i)+x-s,y+s*.2)],fill=c);d.ellipse((O(i)+x-s,y-s*.6,O(i)+x+s,y+s*1.4),fill=c)
drop(0,32,34,17,(20,4,4,255));drop(0,32,34,13,(176,20,18,255));d.ellipse((24,36,30,44),fill=(226,90,80,255))
d.polygon([(O(1)+10,46),(O(1)+30,14),(O(1)+54,20),(O(1)+34,52)],fill=(20,4,4,255));d.polygon([(O(1)+15,44),(O(1)+31,19),(O(1)+48,23),(O(1)+33,47)],fill=(140,18,18,255));[d.line((O(1)+20+i*8,34-i*4,O(1)+28+i*8,44-i*5),fill=(232,220,200,255),width=3) for i in range(3)]
def bone(i,brk=True):
    for q,c in((5,(20,16,14,255)),(0,(226,216,192,255))):
        d.line((O(i)+16,48,O(i)+29,34),fill=c,width=10+q*2);d.line((O(i)+36,28,O(i)+48,16),fill=c,width=10+q*2)
        for x,y in((14,44),(20,51),(44,13),(51,20)): d.ellipse((O(i)+x-6-q,y-6-q,O(i)+x+6+q,y+6+q),fill=c)
    d.line((O(i)+27,24,O(i)+38,38),fill=(170,24,20,255),width=4)
bone(2);d.rectangle((O(2)+4,52,O(2)+18,60),fill=(226,216,192,255));bone(3);d.ellipse((O(3)+4,48,O(3)+16,60),fill=(226,216,192,255))
for q,c in((4,(20,16,14,255)),(0,(226,216,192,255))): d.line((O(4)+32,10,O(4)+32,54),fill=c,width=5+q*2);[d.arc((O(4)+10,y,O(4)+54,y+20),0 if 0 else 200,340,fill=c,width=5+q*2) for y in(14,26,38)]
d.line((O(4)+40,20,O(4)+50,34),fill=(190,26,20,255),width=4);d.ellipse((O(5)+12,12,O(5)+52,52),fill=(20,4,4,255));d.ellipse((O(5)+16,16,O(5)+48,48),fill=(122,20,18,255));d.ellipse((O(5)+24,24,O(5)+40,40),fill=(198,152,70,255));d.ellipse((O(5)+29,27,O(5)+35,33),fill=(250,224,160,255))
d.ellipse((O(6)+10,10,O(6)+54,54),outline=(20,16,14,255),width=9);d.ellipse((O(6)+12,12,O(6)+52,52),outline=(214,206,150,255),width=4);d.arc((O(6)+20,20,O(6)+44,44),0,280,fill=(214,206,150,255),width=4);d.ellipse((O(6)+29,29,O(6)+35,35),fill=(214,206,150,255))
d.ellipse((O(7)+4,16,O(7)+60,48),fill=(12,10,12,255));d.ellipse((O(7)+8,20,O(7)+56,44),fill=(206,200,192,255));d.ellipse((O(7)+22,20,O(7)+42,44),fill=(20,16,18,255));[d.line((O(7)+x,30,O(7)+x+6*k,24+4*i),fill=(170,30,26,255),width=2) for x,k in((22,-1),(42,1)) for i in range(3)]
for q,c in((5,(16,6,6,255)),(0,(150,22,20,255))): d.arc((O(8)+12,12,O(8)+52,52),0,360,fill=c,width=5+q);d.line((O(8)+32,8,O(8)+32,56),fill=c,width=5+q);d.line((O(8)+18,40,O(8)+46,40),fill=c,width=5+q)
im.resize((288,32),Image.LANCZOS).save(T+'gui/body.png')
st=np.array((104,14,16.))[None,None]*(1+.5*noise(32,32,5,31))[...,None];st[noise(32,32,9,32)>.55]=(196,170,150);img(st,'entity/people/stump.png')
sh=np.zeros((32,32,3));sh[:8]=np.array((104,98,78.));sh[8:16]=np.array((74,112,70.));sh[16:24]=np.array((214,110,40.));sh[24:]=np.array((255,120,90.));sh*=(1+.12*noise(32,32,6,33))[...,None];sh[:8,:3]=(40,38,36);sh[:8,20:22]=(150,40,30);img(sh,'entity/shell.png')
# the eye that hangs where the new moon should be
y,x=np.mgrid[0:128,0:128]/63.5-1;r=np.hypot(x,y);lid=np.abs(y)-(.62*np.sqrt(np.clip(1-(x/.95)**2,0,1)));a=np.zeros((128,128,3));w=np.clip(-lid*14,0,1);veins=np.exp(-(noise(128,128,5,41,5)/.05)**2)*np.clip(r-.3,0,1);sc=np.array((196,178,168.))[None,None]*(1.05-.55*r)[...,None];sc=sc*(1-veins[...,None])+veins[...,None]*np.array((150,20,18.));ir=np.clip((.40-r)*14,0,1)[...,None];an=np.arctan2(y,x);ic=np.array((132,30,20.))[None,None]*(.7+.4*np.sin(an*38+noise(128,128,8,42)*4)*.5+.4*(r/.4))[...,None];sc=sc*(1-ir)+ir*ic;pu=np.clip((.17-r)*18,0,1)[...,None];sc=sc*(1-pu);gl=np.exp(-(((x+.13)**2+(y+.15)**2)/.0035))[...,None];sc=sc+gl*150;a=sc*w[...,None]
os.makedirs(R+'../minecraft/textures/environment/celestial/moon',exist_ok=True);Image.fromarray(np.dstack([a.clip(0,255),w*255]).astype(np.uint8),'RGBA').resize((64,64),Image.LANCZOS).save(R+'../minecraft/textures/environment/celestial/moon/new_moon.png')
# ---------------------------------------------------------------- a look at all of it
def render(m,rot,g,S=96):
    im=Image.new('RGB',(S,S),(74,72,70));d=ImageDraw.Draw(im);R_=rot3(rot);tr=np.array(center(m,rot,g));F=[];
    for q in m.e:
        a,b=np.array(q['f'],float),np.array(q['t'],float);C=np.array([[a[0] if not i&1 else b[0],a[1] if not i&2 else b[1],a[2] if not i&4 else b[2]] for i in range(8)])
        if 'r' in q: ax,an,o=q['r'];o=np.array(o,float);C=(C-o)@rot3([an*(ax==k) for k in 'xyz']).T+o
        P=((C-8)@R_.T)*g+tr;col=SH[MI[q['m']]//4*32:MI[q['m']]//4*32+32,MI[q['m']]%4*32:MI[q['m']]%4*32+32].mean((0,1))
        for f in((0,1,3,2),(4,6,7,5),(0,2,6,4),(1,5,7,3),(0,4,5,1),(2,3,7,6)):
            v=P[list(f)];n=np.cross(v[1]-v[0],v[2]-v[0]);n=-n if ((v.mean(0)-P.mean(0))@n)<0 else n;n/=np.linalg.norm(n)+1e-9
            if n[2]<=0: continue
            l=.5+.5*max(0,n@np.array([-.35,.75,.55]));F.append((v[:,2].mean(),[(S/2+p[0]*S/16,S/2-p[1]*S/16) for p in v],tuple(int(min(255,c*l*1.15)) for c in col)))
    for z,p,c in sorted(F,key=lambda t:t[0]): d.polygon(p,fill=c)
    return im
if __name__=='__main__' and len(sys.argv)>1:
    L=[]
    for n,m in GUNS.items(): g=show_gun(m)['gui'];L.append((n,render(m,g['rotation'],g['scale'][0])))
    for n,(m,kw) in ITEMS.items(): g=show_thing(m,**kw)['gui'];L.append((n,render(m,g['rotation'],g['scale'][0])))
    for n,m in TOOLS.items(): a,b=m.span();g=15/(b[1]-a[1])*1.0;L.append((n,render(m,(0,-90,0),g)))
    for n,m in ARM.items(): g=show_thing(m)['gui'];L.append((n,render(m,g['rotation'],g['scale'][0])))
    for n,m in B.items(): L.append((n,render(m,(28,205,0),.62)))
    w=13;h=(len(L)+w-1)//w;im=Image.new('RGB',(w*98,h*98),(40,40,40));[im.paste(q,(i%w*98,i//w*98)) for i,(n,q) in enumerate(L)];im.save(sys.argv[1]);print(len(L),'pictures')
    T2=[Image.open(T+p).convert('RGBA').resize(s,Image.NEAREST) for p,s in(('gui/paper.png',(256,256)),('gui/plate.png',(256,128)),('gui/sack.png',(128,128)),('gui/figure.png',(128,256)),('gui/body.png',(576,64)),('block/sandbags.png',(96,96)),('block/town_board.png',(96,96)),('block/nest_flesh.png',(96,96)),('block/barbed_wire.png',(96,96)),('entity/equipment/humanoid/heavy.png',(256,128)),('entity/equipment/humanoid/kevlar.png',(256,128)))]+[Image.open(R+'../minecraft/textures/environment/celestial/moon/new_moon.png').resize((128,128))]
    im=Image.new('RGB',(1200,640),(90,90,110));x=y=hh=0
    for t in T2:
        if x+t.width>1200: x=0;y+=hh+4;hh=0
        im.paste(t,(x,y),t);x+=t.width+4;hh=max(hh,t.height)
    im.save(sys.argv[1].replace('.png','_t.png'))
