"""Builds the war's machines from boxes and cylinders, rounds the edges, bakes dirt, rust and shade into one texture each.
Every bone is a rigid piece. Faces that take a side's color are marked, so one model serves all fifteen. Facing -z, y up.
Usage: vehicles.py preview.png [names...]"""
import sys, os, math, json, struct
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
import numpy as np, sculpt as S
from sculpt import njit, prange, marching_cubes, fast_simplification, xatlas, Image, A, fbm, raster_uv, bleed
MAT=dict(paint=0,metal=1,dark=2,rubber=3,wood=4,glass=5,brass=6,canvas=7,rust=8,light=9,bone=10,red=11)
COL=np.array([(150,150,144),(88,90,92),(26,26,28),(34,32,31),(104,78,52),(30,38,44),(150,116,56),(112,106,84),(112,66,40),(236,220,170),(176,168,150),(120,24,22)],float)
@njit(fastmath=True,cache=True)
def one(x,y,z,q):
    # q: kind, c3, axes9 (rows), half3, round, r2
    dx,dy,dz=x-q[1],y-q[2],z-q[3]
    a=dx*q[4]+dy*q[5]+dz*q[6];b=dx*q[7]+dy*q[8]+dz*q[9];c=dx*q[10]+dy*q[11]+dz*q[12]
    r=q[16]
    if q[0]==0:
        u,v,w=abs(a)-q[13]+r,abs(b)-q[14]+r,abs(c)-q[15]+r
        return math.sqrt(max(u,0.)**2+max(v,0.)**2+max(w,0.)**2)+min(max(u,v,w),0.)-r
    # cylinder/cone along c: radius q13 at -q15, q14 at +q15
    t=min(1.,max(0.,(c/q[15]+1)*.5));R=q[13]+(q[14]-q[13])*t
    u=math.sqrt(a*a+b*b)-R+r;w=abs(c)-q[15]+r
    return math.sqrt(max(u,0.)**2+max(w,0.)**2)+min(max(u,w),0.)-r
@njit(fastmath=True,cache=True)
def f(x,y,z,P):
    d=1e9;m=0
    for i in range(P.shape[0]):
        if P[i,18]!=0: continue
        e=one(x,y,z,P[i])
        if e<d: d=e;m=int(P[i,17])
    for i in range(P.shape[0]):
        if P[i,18]!=1: continue
        e=-one(x,y,z,P[i])
        if e>d: d=e;m=int(P[i,17])
    return d,m
@njit(parallel=True,fastmath=True,cache=True)
def grid(lo,s,n,P):
    o=np.empty((n[0],n[1],n[2]),np.float32)
    for i in prange(n[0]):
        for j in range(n[1]):
            for k in range(n[2]): o[i,j,k]=f(lo[0]+i*s,lo[1]+j*s,lo[2]+k*s,P)[0]
    return o
@njit(parallel=True,fastmath=True,cache=True)
def look(V,N,P,Q):
    n=len(V);M=np.empty(n,np.int32);AO=np.empty(n);E=np.empty(n)
    for i in prange(n):
        x,y,z=V[i];a,b,c=N[i];M[i]=f(x-a*.004,y-b*.004,z-c*.004,P)[1];o=0.;w=1.
        for k in range(1,6):
            t=.05*k;o+=w*max(0.,t-f(x+a*t,y+b*t,z+c*t,Q)[0]);w*=.75
        AO[i]=max(0.,1-o/.24);E[i]=f(x-a*.03,y-b*.03,z-c*.03,P)[0]
    return M,AO,E
class V:
    def __init__(s): s.b={};s.piv={};s.par={};s.order=[]
    def bone(s,n,par,x,y,z): s.b[n]=[];s.piv[n]=(x,y,z);s.par[n]=par;s.order.append(n);return s
    def _r(s,yaw,pitch,roll):
        a,b,c=[math.radians(v) for v in(yaw,pitch,roll)];Y=np.array([[math.cos(a),0,math.sin(a)],[0,1,0],[-math.sin(a),0,math.cos(a)]]);X=np.array([[1,0,0],[0,math.cos(b),-math.sin(b)],[0,math.sin(b),math.cos(b)]]);Z=np.array([[math.cos(c),-math.sin(c),0],[math.sin(c),math.cos(c),0],[0,0,1]]);return (Y@X@Z).T
    def box(s,n,c,h,mat='paint',r=.025,op=0,yaw=0,pitch=0,roll=0,both=False):
        for k in((1,-1) if both else(1,)): s.b[n].append([0,c[0]*k,c[1],c[2],*s._r(yaw*k,pitch,roll*k).ravel(),*h,r,MAT[mat],op])
        return s
    def cyl(s,n,a,b,r1,r2=None,mat='metal',r=.012,op=0,both=False):
        for k in((1,-1) if both else(1,)):
            p=np.array((a[0]*k,*a[1:]),float);q=np.array((b[0]*k,*b[1:]),float);w=q-p;l=np.linalg.norm(w);w/=l;u=np.cross(w,(0,1,0) if abs(w[1])<.9 else(1,0,0));u/=np.linalg.norm(u);v=np.cross(w,u)
            s.b[n].append([1,*((p+q)/2),*u,*v,*w,r1,r1 if r2 is None else r2,l/2,min(r,r1*.8),MAT[mat],op])
        return s
    def wheel(s,n,x,y,z,r,w=.12,mat='rubber'): return s.cyl(n,(x-w,y,z),(x+w,y,z),r,mat=mat,r=.03).cyl(n,(x-w-.02,y,z),(x+w+.02,y,z),r*.55,mat='metal',r=.02).cyl(n,(x-w-.05,y,z),(x+w+.05,y,z),r*.18,mat='dark')
def tank():
    s=V().bone('hull',None,0,0,0).bone('turret','hull',0,1.35,.1).bone('barrel','turret',0,1.62,-.75)
    s.box('hull',(0,.82,.1),(.92,.3,1.95),r=.05);s.box('hull',(0,.86,-1.95),(.9,.05,.45),pitch=38,r=.03);s.box('hull',(0,.66,-1.98),(.88,.3,.12),pitch=-24);s.box('hull',(0,1.16,.25),(1.05,.1,1.7),r=.04);s.box('hull',(0,1.28,1.45),(.82,.08,.55),'metal')
    for i in range(6): s.box('hull',(0,1.37,1.08+.14*i),(.7,.015,.035),'dark',r=.008)
    for k in(1,-1):
        s.box('hull',(k*1.28,.98,.05),(.3,.05,2.15),r=.03);s.box('hull',(k*1.55,.82,.05),(.03,.2,1.9),r=.015)
        for i in range(5): s.box('hull',(k*1.585,.82,-1.5+.77*i),(.012,.19,.02),'dark',r=.005)
        for i in range(7): s.wheel('hull',k*1.28,.34,-1.55+.54*i,.27,.2,'metal')
        for i in range(26):
            z=-1.95+.156*i;s.box('hull',(k*1.28,.055,z),(.27,.05,.062),'dark',r=.012);s.box('hull',(k*1.28,.76,z),(.27,.045,.062),'dark',r=.012)
        for e,z0 in((-1,-1.95),(1,1.95)):
            for i in range(7): a=math.pi*(i+.5)/7;s.box('hull',(k*1.28,.41-.355*math.cos(a),z0+e*.36*math.sin(a)),(.27,.05,.075),'dark',r=.012,pitch=(-e*(180/math.pi*a)))
            s.wheel('hull',k*1.28,.42,z0,.3,.2,'metal')
        s.cyl('hull',(k*.72,.98,-2.12),(k*.72,.98,-2.2),.09,mat='light');s.cyl('hull',(k*.95,1.2,1.9),(k*.95,1.35,2.25),.075,mat='rust');s.box('hull',(k*1.28,1.12,1.2),(.24,.09,.4),'canvas',r=.05);s.box('hull',(k*1.28,1.09,-.2),(.24,.07,.5),'metal')
    s.box('turret',(0,1.62,.12),(.78,.27,.92),r=.09);s.box('turret',(0,1.6,-.72),(.62,.22,.3),r=.09);s.box('turret',(.72,1.6,.05),(.12,.2,.75),r=.06,yaw=6,both=True);s.box('turret',(0,1.6,1.2),(.62,.18,.26),'metal',r=.04);s.cyl('turret',(0,1.2,.1),(0,1.46,.1),.74,mat='metal')
    s.cyl('turret',(.32,1.86,.25),(.32,2.0,.25),.27,mat='paint');s.cyl('turret',(.32,2.0,.25),(.32,2.04,.25),.22,mat='metal');s.box('turret',(-.35,1.92,.2),(.22,.05,.26),'metal');s.box('turret',(-.35,2.02,-.05),(.09,.08,.06),'dark');s.box('turret',(0,1.75,1.42),(.55,.1,.1),'canvas',r=.06)
    s.cyl('turret',(-.55,1.85,.8),(-.62,2.9,.95),.012,mat='dark',r=.004);s.cyl('turret',(.32,2.1,.05),(.32,2.12,-.6),.03,mat='dark');s.box('turret',(.32,2.1,.12),(.05,.07,.16),'metal')
    s.box('barrel',(0,1.62,-.98),(.26,.19,.16),'metal',r=.06);s.cyl('barrel',(0,1.62,-1.0),(0,1.62,-3.1),.095,.075,'paint');s.cyl('barrel',(0,1.62,-1.9),(0,1.62,-2.25),.125,mat='paint',r=.04);s.cyl('barrel',(0,1.62,-3.05),(0,1.62,-3.35),.115,mat='metal',r=.03);s.cyl('barrel',(0,1.62,-3.1),(0,1.62,-3.5),.055,mat='dark',op=1);return s
def helicopter():
    s=V().bone('hull',None,0,0,0).bone('rotor','hull',0,2.72,-.1).bone('tail','hull',.2,2.2,3.55)
    s.box('hull',(0,1.32,-.1),(.72,.66,1.35),r=.3);s.box('hull',(0,1.18,-1.45),(.6,.5,.55),r=.34);s.box('hull',(0,1.5,-1.55),(.5,.32,.42),'glass',r=.24);s.box('hull',(0,2.1,.25),(.45,.3,.95),r=.18);s.cyl('hull',(0,2.3,-.1),(0,2.75,-.1),.07);s.cyl('hull',(0,1.75,1.1),(0,2.0,3.6),.36,.13,'paint',r=.05);s.box('hull',(0,2.4,3.65),(.04,.48,.2),pitch=-22);s.box('hull',(0,1.98,3.2),(.75,.03,.16),'paint',r=.015)
    for k in(1,-1):
        s.box('hull',(k*.72,1.35,.05),(.03,.48,.55),'dark',r=.02);s.cyl('hull',(k*.8,.08,-1.3),(k*.8,.08,1.2),.045);[s.cyl('hull',(k*.8,.1,z),(k*.5,.75,z),.035) for z in(-.6,.7)];s.cyl('hull',(k*.8,.09,-1.3),(k*.8,.25,-1.62),.045)
        s.box('hull',(k*.98,1.15,.0),(.3,.035,.16),'metal');s.cyl('hull',(k*1.2,1.05,-.5),(k*1.2,1.05,.45),.15,mat='metal');s.cyl('hull',(k*1.2,1.05,-.56),(k*1.2,1.05,-.48),.1,mat='dark');s.cyl('hull',(k*.42,2.12,1.0),(k*.55,2.12,1.45),.12,mat='rust')
        s.cyl('hull',(k*.28,.78,-1.75),(k*.28,.8,-2.0),.075,mat='light');s.box('hull',(k*.51,1.52,-1.5),(.012,.3,.03),'metal',r=.005)
    s.cyl('hull',(0,.72,-1.55),(0,.66,-2.25),.035,mat='dark');s.box('hull',(0,.75,-1.5),(.13,.1,.16),'metal')
    s.cyl('rotor',(0,2.68,-.1),(0,2.8,-.1),.17,mat='metal')
    for i in range(4): a=i*90;c,z=math.cos(math.radians(a)),math.sin(math.radians(a));s.box('rotor',(c*1.75,2.76,-.1+z*1.75),(1.62,.012,.11),'dark',r=.008,yaw=-a);s.box('rotor',(c*.3,2.76,-.1+z*.3),(.25,.03,.05),'metal',r=.01,yaw=-a)
    s.cyl('tail',(.1,2.2,3.55),(.3,2.2,3.55),.05,mat='metal')
    for i in range(2): s.box('tail',(.26,2.2,3.55),(.015,.5,.045),'dark',r=.008,pitch=90*i)
    return s
def plane():
    s=V().bone('hull',None,0,0,0).bone('rotor','hull',0,.95,-2.35)
    s.cyl('hull',(0,.95,-1.9),(0,.95,-.2),.42,.46,'paint',r=.1);s.cyl('hull',(0,.95,-.3),(0,1.05,3.0),.46,.12,'paint',r=.05);s.cyl('hull',(0,.95,-2.2),(0,.95,-1.75),.4,.44,'metal',r=.08);s.cyl('hull',(0,.95,-2.45),(0,.95,-2.15),.06,.16,'red',r=.03)
    s.box('hull',(0,.75,-.7),(3.1,.05,.52),r=.04);s.box('hull',(0,1.08,2.75),(1.05,.035,.28),r=.025);s.box('hull',(0,1.5,2.8),(.03,.42,.28),pitch=-14,r=.02);s.box('hull',(0,1.38,-.35),(.24,.17,.55),'glass',r=.13);s.box('hull',(0,1.5,-.35),(.25,.02,.03),'metal',r=.008);s.box('hull',(0,1.4,.55),(.18,.13,.55),r=.11)
    for k in(1,-1):
        s.cyl('hull',(k*1.15,.75,-1.15),(k*1.15,.75,-1.65),.03,mat='dark');s.cyl('hull',(k*1.5,.75,-1.15),(k*1.5,.75,-1.6),.03,mat='dark');s.cyl('hull',(k*.8,.52,-1.1),(k*.8,.52,-.2),.12,mat='metal');s.box('hull',(k*.8,.62,-.6),(.03,.1,.2),'metal');s.cyl('hull',(k*1.9,.5,-1.0),(k*1.9,.5,-.3),.1,mat='rust')
        for i in range(3): s.cyl('hull',(k*.4,.85+.1*i,-1.5),(k*.55,.82+.1*i,-1.4),.04,mat='rust')
        s.cyl('hull',(k*2.35,.8,-.75),(k*2.35,.813,-.75),.27,mat='red',r=.004)
        s.box('hull',(k*2.4,.7,-.1),(.6,.02,.1),'metal',r=.01)
    s.cyl('rotor',(0,.95,-2.4),(0,.95,-2.3),.09,mat='metal')
    for i in range(3): s.box('rotor',(-.5*math.sin(math.radians(120*i)),.95+.5*math.cos(math.radians(120*i)),-2.35),(.06,.5,.015),'dark',r=.01,roll=120*i)
    return s
def cab(s,h,z,mat='paint'):
    s.box(h,(0,1.42,z),(.82,.62,.55),mat,r=.09);s.box(h,(0,1.46,z+.02),(.72,.5,.46),'dark',r=.03,op=1);s.box(h,(0,1.64,z-.52),(.66,.25,.2),'dark',r=.03,op=1);s.box(h,(.81,1.64,z-.02),(.2,.23,.32),'dark',r=.03,op=1,both=True);s.box(h,(0,1.66,z+.5),(.3,.14,.2),'dark',r=.03,op=1);s.box(h,(0,1.0,z-.85),(.68,.3,.5),mat,r=.08);s.box(h,(0,.98,z-1.36),(.5,.24,.03),'dark',r=.01)
    for i in range(6): s.box(h,(-.4+.16*i,.98,z-1.4),(.025,.22,.015),'metal',r=.008)
    s.box(h,(0,.66,z-1.42),(.88,.09,.07),'metal',r=.03);s.cyl(h,(.62,1.02,z-1.3),(.62,1.02,z-1.4),.11,mat='light',both=True);s.box(h,(.86,.92,z-.85),(.16,.05,.55),mat,r=.03,both=True);s.box(h,(1.02,1.7,z-.4),(.03,.13,.07),'dark',both=True);s.cyl(h,(.85,1.66,z-.4),(1.0,1.7,z-.4),.012,mat='metal',r=.004,both=True)
def truck():
    s=V().bone('hull',None,0,0,0);s.box('hull',(0,.62,.1),(.45,.1,2.1),'dark');cab(s,'hull',-.75);s.box('hull',(0,.95,1.05),(.98,.06,1.2),'wood');s.box('hull',(.98,1.2,1.05),(.035,.22,1.2),'paint',both=True);s.box('hull',(0,1.2,2.22),(.98,.22,.035),'paint');s.box('hull',(0,1.2,-.12),(.98,.24,.035),'paint')
    for i in range(4): s.box('hull',(.98,1.2,.15+.6*i),(.05,.24,.03),'metal',both=True)
    s.box('hull',(-.45,1.2,.45),(.4,.2,.3),'wood');s.box('hull',(.5,1.16,.5),(.3,.16,.42),'canvas',r=.08);s.cyl('hull',(.55,1.0,1.75),(.55,1.55,1.75),.24,mat='rust');s.box('hull',(-.35,1.1,1.6),(.5,.1,.35),'canvas',r=.07);s.cyl('hull',(-.88,1.0,-.2),(-.88,2.2,-.2),.05,mat='rust')
    for x in(.85,-.85):
        for z in(-1.55,.75,1.65): s.wheel('hull',x,.42,z,.42,.13)
    return s
def gun_truck():
    s=truck();s.bone('turret','hull',0,1.35,1.2).bone('barrel','turret',0,1.95,1.1);s.b['hull']=s.b['hull'][:-0 or None];s.cyl('turret',(0,1.0,1.2),(0,1.75,1.2),.1,mat='metal');s.cyl('turret',(0,1.02,1.2),(0,1.08,1.2),.5,mat='metal');s.box('turret',(0,1.95,.82),(.5,.34,.03),'paint',r=.02);s.box('turret',(.52,1.92,1.0),(.03,.3,.2),'paint',r=.02,yaw=-20,both=True);s.box('turret',(0,1.95,.82),(.09,.13,.05),'dark',op=1)
    s.box('barrel',(0,1.95,1.12),(.09,.11,.36),'metal');s.cyl('barrel',(0,1.97,.8),(0,1.97,-.15),.05,mat='dark');s.cyl('barrel',(0,1.97,-.15),(0,1.97,-.3),.07,mat='metal');s.box('barrel',(-.22,1.92,1.05),(.12,.12,.18),'canvas',r=.03);s.box('barrel',(0,1.95,1.55),(.12,.02,.02),'dark',r=.008);return s
def warship():
    s=V().bone('hull',None,0,0,0).bone('turret','hull',0,1.6,-3.0).bone('barrel','turret',0,2.05,-3.5)
    s.box('hull',(0,.35,.6),(1.55,1.0,4.6),r=.25);s.box('hull',(.72,.4,-4.7),(.9,.95,1.5),r=.2,yaw=26,both=True);s.box('hull',(0,-.4,0),(1.45,.35,5.0),'rust',r=.2);s.box('hull',(0,1.4,.6),(1.45,.06,4.5),'wood')
    s.box('hull',(0,2.2,.9),(.95,.85,1.2),r=.08);s.box('hull',(0,3.35,.6),(.75,.4,.65),r=.07);s.box('hull',(0,3.42,-.06),(.62,.17,.04),'glass',r=.02);s.cyl('hull',(0,3.0,2.0),(0,4.4,2.15),.34,.3,'paint');s.cyl('hull',(0,4.35,2.14),(0,4.55,2.16),.36,mat='dark');s.cyl('hull',(0,3.7,.8),(0,6.0,.9),.06,.03,'metal');s.box('hull',(0,5.2,.87),(.6,.03,.03),'metal',r=.01);s.box('hull',(0,4.6,.8),(.35,.16,.05),'dark')
    for k in(1,-1):
        for i in range(11): s.cyl('hull',(k*1.5,1.4,-3.4+.8*i),(k*1.5,1.95,-3.4+.8*i),.022,mat='metal',r=.006)
        s.box('hull',(k*1.5,1.93,.6),(.018,.018,4.1),'metal',r=.006);s.box('hull',(k*1.2,1.75,2.9),(.24,.2,.75),'canvas',r=.14)
        for i in range(4): s.cyl('hull',(k*.94,2.3,.2+.5*i),(k*.98,2.3,.2+.5*i),.11,mat='brass')
    s.box('hull',(0,1.8,4.2),(.7,.35,.5),'metal',r=.06);s.cyl('hull',(.4,1.45,-4.7),(.4,1.85,-4.7),.13,mat='metal');s.cyl('hull',(-.4,1.45,-4.7),(-.4,1.85,-4.7),.13,mat='metal')
    s.box('turret',(0,2.0,-2.95),(.72,.42,.72),r=.14);s.cyl('turret',(0,1.4,-3),(0,1.65,-3),.8,mat='metal');[s.cyl('barrel',(x,2.05,-3.5),(x,2.05,-5.3),.1,.075,'metal') for x in(.28,-.28)];return s
def gun_nest():
    s=V().bone('hull',None,0,0,0).bone('turret','hull',0,.8,0).bone('barrel','turret',0,1.12,0)
    for a in(90,210,330): s.cyl('hull',(0,.75,0),(.55*math.cos(math.radians(a)),.03,.55*math.sin(math.radians(a))),.035,mat='metal')
    s.box('turret',(0,1.12,-.22),(.42,.3,.025),'paint',r=.02);s.box('turret',(0,1.12,-.22),(.08,.12,.05),'dark',op=1);s.cyl('turret',(0,.72,0),(0,1.05,0),.05,mat='metal');s.box('barrel',(0,1.14,.12),(.075,.09,.34),'metal');s.cyl('barrel',(0,1.16,-.2),(0,1.16,-1.05),.065,mat='dark')
    for i in range(6): s.cyl('barrel',(0,1.16,-.3-.11*i),(0,1.16,-.34-.11*i),.08,mat='metal')
    s.box('barrel',(.17,1.08,.1),(.09,.12,.14),'canvas',r=.03);s.box('barrel',(.09,1.17,.1),(.06,.015,.04),'brass',r=.008);s.box('barrel',(0,1.14,.52),(.12,.018,.018),'dark',r=.008);return s
def mortar():
    s=V().bone('hull',None,0,0,0).bone('turret','hull',0,.1,0).bone('barrel','turret',0,.1,.15);s.cyl('hull',(0,.0,.2),(0,.07,.2),.4,mat='metal');s.box('hull',(.6,.15,.2),(.22,.15,.3),'wood');[s.cyl('hull',(.5+.12*i,.36,.1),(.5+.12*i,.36,.42),.05,.02,'paint') for i in range(3)]
    s.cyl('turret',(.25,.02,-.45),(0,.75,-.2),.03,mat='metal',both=True);s.box('turret',(0,.5,-.3),(.18,.02,.02),'metal',r=.008);s.cyl('barrel',(0,.08,.2),(0,1.05,-.32),.11,mat='paint');s.cyl('barrel',(0,1.0,-.3),(0,1.1,-.35),.125,mat='metal');s.cyl('barrel',(0,.8,-.19),(0,1.2,-.4),.08,mat='dark',op=1);return s
def anti_air():
    s=V().bone('hull',None,0,0,0).bone('turret','hull',0,.5,0).bone('barrel','turret',0,1.25,.1)
    for a in range(0,360,90): c,z=math.cos(math.radians(a+45)),math.sin(math.radians(a+45));s.box('hull',(c*.55,.1,z*.55),(.55,.06,.09),'metal',yaw=-(a+45));s.cyl('hull',(c*1.05,.0,z*1.05),(c*1.05,.1,z*1.05),.17,mat='metal')
    s.cyl('hull',(0,.05,0),(0,.45,0),.3,.2,'paint');s.cyl('turret',(0,.45,0),(0,.6,0),.45,mat='metal');s.box('turret',(.34,.95,.1),(.05,.42,.3),r=.03,both=True);s.box('turret',(0,1.35,-.35),(.7,.42,.03),r=.02);s.box('turret',(0,1.4,-.35),(.3,.15,.06),'dark',op=1);s.box('turret',(0,.72,.75),(.2,.03,.2),'wood');s.cyl('turret',(0,.55,.5),(0,.72,.75),.035)
    for x in(.17,-.17):
        s.box('barrel',(x,1.25,.2),(.09,.1,.45),'metal');s.cyl('barrel',(x,1.27,-.2),(x,1.27,-1.75),.05,.04,'dark');s.cyl('barrel',(x,1.27,-1.7),(x,1.27,-1.95),.06,.085,'metal');s.box('barrel',(x,1.42,.2),(.05,.12,.12),'brass',r=.02)
    return s
def crate():
    s=V().bone('hull',None,0,0,0).bone('chute','hull',0,1,0);s.box('hull',(0,.55,0),(.52,.5,.52),'wood',r=.03)
    for k in(1,-1):
        for y in(.12,.55,.98): s.box('hull',(0,y,k*.54),(.55,.05,.035),'metal',r=.012);s.box('hull',(k*.54,y,0),(.035,.05,.55),'metal',r=.012)
    s.box('hull',(0,1.08,0),(.12,.035,.3),'red',r=.012);s.box('hull',(0,1.085,0),(.3,.035,.12),'red',r=.012)
    n=8;R=1.75
    for i in range(n):
        a=2*math.pi*(i+.5)/n;c,z=math.cos(a),math.sin(a);d=math.degrees(a)
        for j,(r0,y,h,p) in enumerate(((R,3.3,.42,-60),(R*.72,3.78,.42,-32),(R*.3,3.98,.5,-8))): s.box('chute',(c*r0,y,z*r0),(h,.05,r0*math.tan(math.pi/n)+.07),'canvas' if (i+j)%4 else 'red',r=.03,yaw=-d,roll=p)
        if i%2==0: s.cyl('chute',(c*.42,1.0,z*.42),(c*(R+.12),3.0,z*(R+.12)),.028,mat='dark',r=.008)
    return s
def bogie(s,zs,r=.26,x=.42):
    for z in zs:
        s.cyl('hull',(-x-.12,r,z),(x+.12,r,z),.05,mat='dark')
        for k in(1,-1): s.cyl('hull',(k*(x-.05),r,z),(k*(x+.05),r,z),r,mat='metal',r=.02);s.cyl('hull',(k*(x+.02),r,z),(k*(x+.09),r,z),r*.45,mat='dark',r=.02)
def frame(s,l,w=.95):
    s.box('hull',(0,.62,0),(w*.55,.09,l),'dark');s.box('hull',(0,.74,0),(w,.05,l),'metal',r=.015)
    for e in(1,-1):
        s.box('hull',(0,.62,e*l),(w*.9,.1,.05),'dark',r=.02);s.cyl('hull',(.5,.66,e*l),(.5,.66,e*(l+.2)),.045,mat='metal',both=True);s.cyl('hull',(.5,.66,e*(l+.18)),(.5,.66,e*(l+.24)),.13,mat='metal',both=True);s.box('hull',(0,.6,e*(l+.12)),(.05,.06,.14),'metal',r=.02)
def loco():
    s=V().bone('hull',None,0,0,0);frame(s,3.3);bogie(s,(-1.5,-.7,.1,.9),.34);bogie(s,(-2.6,2.3),.22)
    s.cyl('hull',(0,1.52,-3.0),(0,1.52,1.1),.66,mat='paint',r=.03);s.cyl('hull',(0,1.52,-3.18),(0,1.52,-3.0),.6,mat='dark',r=.05);s.cyl('hull',(0,1.52,-3.26),(0,1.52,-3.16),.16,mat='metal',r=.03)
    for z in(-2.4,-1.5,-.6,.3): s.cyl('hull',(0,1.52,z),(0,1.52,z+.05),.685,mat='metal',r=.01)
    s.cyl('hull',(0,2.1,-2.5),(0,2.75,-2.5),.17,.24,'dark',r=.02);s.cyl('hull',(0,2.7,-2.5),(0,2.8,-2.5),.28,mat='dark',r=.02);s.cyl('hull',(0,2.1,-1.2),(0,2.42,-1.2),.24,.18,'metal',r=.06);s.cyl('hull',(0,2.1,-.1),(0,2.36,-.1),.2,mat='brass',r=.07)
    s.box('hull',(0,1.7,2.0),(.98,.98,.95),'paint',r=.05);s.box('hull',(0,1.75,2.1),(.86,.85,.9),'dark',op=1,r=.03);s.box('hull',(0,2.05,1.3),(.55,.2,.4),'dark',op=1,r=.02);s.box('hull',(.98,1.95,2.0),(.2,.3,.42),'dark',op=1,both=True,r=.02);s.box('hull',(0,2.74,2.05),(1.08,.05,1.1),'metal',r=.03);s.box('hull',(0,1.5,1.25),(.5,.5,.12),'dark')
    s.box('hull',(.93,1.0,-.9),(.04,.26,2.2),'paint',r=.02,both=True) # plates over the wheels
    for z in(-2.6,-1.6,-.6,.4): s.box('hull',(.975,1.0,z),(.012,.24,.03),'metal',r=.004,both=True)
    s.box('hull',(.44,.42,-3.42),(.46,.3,.05),'metal',yaw=32,pitch=20,both=True,r=.02);s.cyl('hull',(0,2.32,-3.0),(0,2.32,-3.2),.15,mat='light',r=.03);s.box('hull',(0,2.18,-3.05),(.1,.06,.1),'metal')
    s.cyl('hull',(.72,.98,-2.75),(.72,.98,-2.2),.17,mat='metal',both=True,r=.04);s.cyl('hull',(.72,.66,-2.2),(.72,.5,.8),.035,mat='metal',both=True);s.cyl('hull',(.62,2.0,-2.6),(.62,2.0,1.0),.025,mat='brass',both=True,r=.006);return s
def tender():
    s=V().bone('hull',None,0,0,0);frame(s,1.75);bogie(s,(-1.2,-.4,.4,1.2),.26);s.box('hull',(0,1.35,0),(.95,.58,1.65),'paint',r=.05);s.box('hull',(0,1.7,-.1),(.8,.4,1.3),'dark',op=1,r=.04)
    g=np.random.default_rng(4)
    for i in range(46): x,z=g.uniform(-.68,.68),g.uniform(-1.25,1.05);s.box('hull',(x,1.62+.2*(1-abs(x))*g.random(),z),(.13,.1,.13),'dark',yaw=g.uniform(0,90),roll=g.uniform(-30,30),r=.03)
    for z in(-1.1,0,1.1): s.box('hull',(.965,1.35,z),(.015,.55,.035),'metal',r=.005,both=True)
    return s
def boxcar():
    s=V().bone('hull',None,0,0,0);frame(s,2.6);bogie(s,(-1.9,-1.2,1.2,1.9));s.box('hull',(0,1.62,0),(.95,.82,2.5),'wood',r=.03);s.cyl('hull',(0,1.72,-2.6),(0,1.72,2.6),1.18,mat='dark',r=.02) if False else None
    s.box('hull',(0,2.5,0),(1.02,.05,2.6),'metal',r=.03);s.box('hull',(0,2.58,0),(.6,.05,2.55),'metal',r=.03);s.box('hull',(.97,1.6,0),(.025,.75,.62),'paint',r=.012,both=True);s.box('hull',(.99,2.36,0),(.03,.03,1.3),'metal',r=.01,both=True)
    for z in(-2.4,-1.6,-.8,.8,1.6,2.4): s.box('hull',(.965,1.62,z),(.018,.82,.04),'metal',r=.006,both=True)
    for y in(1.05,1.35,1.65,1.95,2.2): s.box('hull',(.956,y,0),(.004,.012,2.45),'dark',r=.002,both=True)
    s.box('hull',(1.0,1.6,.5),(.02,.1,.03),'dark',both=True);return s
def coach():
    s=V().bone('hull',None,0,0,0);frame(s,3.0);bogie(s,(-2.3,-1.6,1.6,2.3));s.box('hull',(0,1.62,0),(.95,.84,2.9),'paint',r=.05);s.box('hull',(0,1.66,0),(.86,.7,2.8),'wood',op=1,r=.03)
    for z in(-2.1,-1.4,-.7,0,.7,1.4,2.1): s.box('hull',(.95,1.86,z),(.1,.27,.22),'dark',op=1,both=True,r=.02)
    s.box('hull',(0,1.7,3.0),(.32,.62,.3),'dark',op=1);s.box('hull',(0,1.7,-3.0),(.32,.62,.3),'dark',op=1);s.box('hull',(0,2.53,0),(1.02,.06,3.05),'metal',r=.04);s.box('hull',(0,2.63,0),(.62,.06,2.9),'metal',r=.04)
    s.box('hull',(0,.84,0),(.86,.03,2.8),'wood',r=.01)
    for z in(-2.1,-1.0,.1,1.2,2.2): s.box('hull',(.55,1.1,z),(.28,.05,.22),'wood',r=.015,both=True);s.box('hull',(.55,1.36,z+.2),(.28,.24,.03),'wood',r=.015,both=True)
    return s
def flatcar():
    s=V().bone('hull',None,0,0,0);frame(s,2.4);bogie(s,(-1.7,-1.0,1.0,1.7));s.box('hull',(0,.82,0),(.95,.04,2.35),'wood',r=.012)
    for i in range(3): s.box('hull',(-.45+.12*i,.92+.0*i,0),(.035,.05,2.1),'rust',r=.01)
    for i in range(9): s.box('hull',(.42,.93+.13*(i//3),-1.4+1.0*(i%3)+.04*(i//3)),(.42,.06,.1),'wood',yaw=3*(i%2),r=.015)
    for z in(-2.2,-.7,.7,2.2): s.box('hull',(.93,1.0,z),(.03,.2,.04),'metal',r=.01,both=True)
    s.box('hull',(-.35,1.02,1.5),(.3,.16,.4),'canvas',r=.07);return s
def gunwagon():
    s=V().bone('hull',None,0,0,0).bone('turret','hull',0,2.0,-1.0).bone('barrel','turret',0,2.25,-1.5);frame(s,3.0);bogie(s,(-2.3,-1.6,1.6,2.3))
    s.box('hull',(0,1.32,0),(.95,.55,2.9),'paint',r=.03);s.box('hull',(.8,2.0,1.2),(.05,.3,1.5),'paint',r=.02,roll=-16,both=True);s.box('hull',(0,1.95,1.2),(.72,.36,1.45),'paint',r=.05);s.box('hull',(0,2.34,1.2),(.74,.04,1.5),'metal',r=.02);s.box('hull',(0,1.32,0),(.98,.03,2.93),'metal',r=.01)
    for z in(-2.2,-1.2,-.2,.8,1.8,2.5): s.box('hull',(.965,1.32,z),(.014,.53,.035),'metal',r=.005,both=True)
    for z in(.3,1.1,1.9): s.box('hull',(.86,2.0,z),(.12,.05,.2),'dark',op=1,both=True);s.cyl('hull',(.8,1.98,z),(1.25,1.98,z),.03,mat='dark',both=True)
    s.cyl('hull',(.35,2.35,2.1),(.35,2.62,2.1),.2,mat='paint');s.cyl('hull',(-.5,2.3,.4),(-.5,3.3,.4),.012,mat='dark',r=.004)
    s.cyl('turret',(0,1.85,-1.0),(0,2.0,-1.0),.8,mat='metal');s.cyl('turret',(0,1.98,-1.0),(0,2.5,-1.0),.74,.66,'paint',r=.05);s.cyl('turret',(.25,2.5,-.8),(.25,2.62,-.8),.2,mat='metal');s.box('barrel',(0,2.25,-1.7),(.2,.17,.14),'metal',r=.05);s.cyl('barrel',(0,2.25,-1.75),(0,2.25,-3.4),.085,.065,'paint');s.cyl('barrel',(0,2.25,-3.35),(0,2.25,-3.6),.1,mat='metal',r=.02);s.cyl('barrel',(0,2.25,-3.4),(0,2.25,-3.7),.045,mat='dark',op=1);return s
def handcar():
    s=V().bone('hull',None,0,0,0).bone('barrel','hull',0,1.35,0);frame(s,.95,.8);bogie(s,(-.55,.55),.24);s.box('hull',(0,.82,0),(.8,.04,.95),'wood',r=.012);s.box('hull',(.09,1.05,0),(.03,.32,.08),'metal',both=True);s.box('barrel',(0,1.36,0),(.05,.04,.8),'metal',r=.015);s.cyl('barrel',(-.32,1.36,.78),(.32,1.36,.78),.025,mat='wood');s.cyl('barrel',(-.32,1.36,-.78),(.32,1.36,-.78),.025,mat='wood');s.box('hull',(.5,.92,.6),(.2,.1,.2),'canvas',r=.04);return s
def train():
    s=V().bone('hull',None,0,0,0);s.box('hull',(0,.72,0),(1.05,.14,4.0),'dark');s.box('hull',(0,1.0,0),(1.2,.09,4.2),'metal');s.box('hull',(0,1.9,.2),(1.18,.85,3.7),r=.09);s.box('hull',(0,2.85,.2),(1.1,.14,3.75),'metal',r=.1);s.box('hull',(0,1.9,.2),(1.4,.62,1.2),'dark',op=1,r=.02);s.box('hull',(0,1.1,.2),(1.16,.04,1.3),'wood')
    for k in(1,-1):
        for z in(-2.7,-1.9,2.3,3.1): s.box('hull',(k*1.18,2.05,z),(.02,.3,.26),'glass',r=.012)
        for z in(-3.2,-2.3,2.3,3.2): s.wheel('hull',k*.95,.4,z,.4,.07,'metal')
        s.box('hull',(k*.7,1.2,-4.15),(.14,.14,.05),'light',r=.04)
    s.cyl('hull',(0,1.7,-3.5),(0,1.7,-3.95),.6,mat='dark');s.cyl('hull',(0,1.7,-3.9),(0,1.7,-4.0),.3,mat='light');s.cyl('hull',(0,2.9,-3.0),(0,3.35,-3.0),.17,.24,'dark');s.box('hull',(0,.5,-4.25),(1.0,.2,.1),'metal',pitch=30);return s
def parked():
    s=V().bone('hull',None,0,0,0);s.box('hull',(0,.42,.1),(.42,.08,1.95),'dark');s.box('hull',(0,.78,0),(.86,.27,2.0),'paint',r=.13);s.box('hull',(0,1.22,.3),(.72,.26,.95),'paint',r=.18);s.box('hull',(0,1.24,-.62),(.6,.18,.04),'glass',r=.02,pitch=32);s.box('hull',(0,1.24,1.2),(.6,.16,.04),'glass',r=.02,pitch=-28);s.box('hull',(.72,1.24,.3),(.03,.16,.72),'glass',r=.02,both=True);s.box('hull',(0,.78,-1.98),(.5,.12,.04),'dark')
    s.cyl('hull',(.62,.82,-1.95),(.62,.82,-2.02),.12,mat='light',both=True);s.box('hull',(0,.55,-2.05),(.85,.06,.06),'metal');s.box('hull',(0,.55,2.05),(.85,.06,.06),'metal');s.box('hull',(.66,.85,1.99),(.13,.07,.03),'red',both=True);s.box('hull',(.45,1.05,-1.2),(.3,.02,.45),'rust',r=.01)
    for x in(.78,-.78):
        for z in(-1.25,1.3): s.wheel('hull',x,.32 if (x,z)!=(.78,1.3) else .24,z,.32,.1)
    return s
def steamer():
    s=V().bone('hull',None,0,0,0)
    s.box('hull',(0,.62,.4),(2.3,1.3,6.9),r=.22);s.box('hull',(0,-.55,.4),(2.24,.5,7.0),'rust',r=.2)
    s.box('hull',(1.02,.72,-8.0),(1.18,1.4,2.45),r=.16,yaw=26,both=True);s.box('hull',(1.0,-.55,-7.9),(1.14,.5,2.35),'rust',r=.16,yaw=26,both=True);s.box('hull',(0,.95,-10.1),(.16,1.75,.16),'metal',r=.06,pitch=-8)
    s.cyl('hull',(0,-.6,7.2),(0,1.92,7.2),2.28,mat='paint',r=.12);s.cyl('hull',(0,-1.0,7.2),(0,-.35,7.2),2.2,mat='rust',r=.1)
    s.box('hull',(0,1.96,.3),(2.18,.05,7.6),'wood',r=.02);s.box('hull',(0,2.0,-7.6),(1.05,.05,1.6),'wood',r=.02);s.box('hull',(0,2.12,-7.3),(1.5,.16,.08),'metal',r=.03)
    for k in(1,-1):
        s.box('hull',(k*2.24,2.2,.3),(.05,.24,7.2),r=.03);s.box('hull',(k*1.06,2.26,-8.05),(.05,.28,2.4),r=.03,yaw=26*k);s.box('hull',(k*2.32,1.52,.4),(.03,.05,6.9),'metal',r=.01)
        for i in range(12): s.cyl('hull',(k*2.29,1.05,-5.6+1.05*i),(k*2.33,1.05,-5.6+1.05*i),.13,mat='brass');s.cyl('hull',(k*2.31,1.05,-5.6+1.05*i),(k*2.34,1.05,-5.6+1.05*i),.09,mat='dark')
        s.box('hull',(k*1.72,4.25,4.5),(.34,.2,1.0),'canvas',r=.17);s.cyl('hull',(k*1.55,3.9,3.7),(k*1.95,4.75,3.7),.035);s.cyl('hull',(k*1.55,3.9,5.3),(k*1.95,4.75,5.3),.035);s.cyl('hull',(k*1.9,.55,-8.7),(k*1.55,1.35,-9.1),.07,mat='metal');s.cyl('hull',(k*1.3,2.0,1.4),(k*1.3,2.85,1.4),.13,mat='metal');s.cyl('hull',(k*1.3,2.85,1.48),(k*1.3,2.85,1.2),.21,.17,'red')
    for z in(-4.6,-1.2):
        s.box('hull',(0,2.2,z),(1.25,.24,1.3),'metal',r=.04);s.box('hull',(0,2.47,z),(1.2,.06,1.25),'canvas',r=.05)
        for i in range(4): s.box('hull',(0,2.54,z-.9+.6*i),(1.27,.03,.04),'wood',r=.01)
    s.box('hull',(0,2.95,4.1),(1.55,.98,2.3),r=.06);s.box('hull',(0,3.95,4.1),(1.75,.05,2.5),'metal',r=.03);s.box('hull',(0,4.5,2.75),(1.25,.52,.85),'wood',r=.05);s.box('hull',(0,4.62,1.9),(1.05,.2,.04),'glass',r=.02);s.box('hull',(1.25,4.62,2.7),(.03,.2,.55),'glass',r=.02,both=True);s.box('hull',(0,5.08,2.75),(1.42,.05,1.0),'metal',r=.03)
    for k in(1,-1):
        for i in range(4): s.box('hull',(k*1.56,3.1,2.6+.95*i),(.02,.17,.2),'glass',r=.02)
    s.cyl('hull',(0,3.95,4.9),(0,7.0,5.15),.56,mat='paint',r=.05);s.cyl('hull',(0,6.3,5.09),(0,6.65,5.12),.585,mat='red',r=.02);s.cyl('hull',(0,6.7,5.12),(0,7.1,5.16),.575,mat='dark',r=.02);s.cyl('hull',(0,6.6,5.12),(0,7.3,5.17),.42,mat='dark',op=1)
    for z,h,b in((-2.9,8.2,1),(6.6,7.4,0)):
        s.cyl('hull',(0,1.9,z),(0,h,z),.1,.06,'wood');s.cyl('hull',(-.75,h-1.2,z),(.75,h-1.2,z),.045,mat='wood')
        if b:
            for e in(-1,1): s.cyl('hull',(.18*e,2.6,z+.1*e),(.75*e,6.3,z+2.6*e),.055,mat='wood');s.cyl('hull',(.75*e,6.3,z+2.6*e),(0,h-.5,z),.018,mat='dark',r=.006)
    for e in(1,-1): s.cyl('hull',(0,8.0,-2.9),(2.15*e,2.35,-3.4),.016,mat='dark',r=.005);s.cyl('hull',(0,7.2,6.6),(2.1*e,2.35,6.9),.016,mat='dark',r=.005)
    s.cyl('hull',(0,8.0,-2.9),(0,2.5,-9.6),.016,mat='dark',r=.005);s.cyl('hull',(0,8.0,-2.9),(0,7.2,6.6),.014,mat='dark',r=.005)
    s.box('hull',(-1.35,2.3,-6.1),(.4,.3,.4),'wood',r=.03);s.box('hull',(1.3,2.25,-6.3),(.35,.25,.5),'wood',r=.03);s.cyl('hull',(.4,2.0,-6.4),(.4,2.65,-6.4),.27,mat='rust');s.cyl('hull',(-.5,2.2,-8.2),(.5,2.2,-8.2),.2,mat='metal');s.cyl('hull',(0,2.0,8.3),(0,3.4,8.7),.03,mat='wood')
    return s
def patrol():
    s=V().bone('hull',None,0,0,0).bone('turret','hull',0,1.0,-1.75).bone('barrel','turret',0,1.5,-1.8)
    s.box('hull',(0,.3,.7),(1.12,.52,2.6),r=.16);s.box('hull',(0,-.18,.7),(1.02,.25,2.6),'rust',r=.14);s.box('hull',(.52,.38,-2.6),(.6,.56,1.45),r=.12,yaw=24,both=True);s.box('hull',(.5,-.16,-2.5),(.52,.24,1.35),'rust',r=.1,yaw=24,both=True)
    s.box('hull',(0,.84,.5),(1.06,.04,2.75),'wood',r=.02);s.box('hull',(0,.86,-2.9),(.5,.04,.95),'wood',r=.02);s.box('hull',(1.1,.95,.7),(.03,.12,2.5),r=.02,both=True)
    s.box('hull',(0,1.32,.55),(.72,.46,.8),r=.06);s.box('hull',(0,1.52,-.27),(.6,.17,.03),'glass',r=.02,pitch=-14);s.box('hull',(.72,1.5,.5),(.02,.15,.5),'glass',r=.02,both=True);s.box('hull',(0,1.82,.6),(.8,.04,.9),'metal',r=.02);s.cyl('hull',(0,1.8,1.1),(0,3.5,1.15),.035,mat='metal');s.cyl('hull',(-.4,2.9,1.13),(.4,2.9,1.13),.018,mat='metal');s.cyl('hull',(.42,2.0,.2),(.42,2.0,-.02),.13,mat='metal');s.cyl('hull',(.42,2.0,-.0),(.42,2.0,-.05),.11,mat='light')
    for k in(1,-1):
        s.cyl('hull',(k*.62,1.05,2.0),(k*.62,1.05,2.75),.2,mat='rust');s.box('hull',(k*.62,.92,2.38),(.24,.06,.42),'metal',r=.02);s.cyl('hull',(k*.4,.42,3.25),(k*.4,.42,3.42),.09,mat='dark')
    s.box('hull',(0,1.0,1.75),(.34,.16,.3),'wood',r=.03)
    s.cyl('turret',(0,.86,-1.75),(0,1.02,-1.75),.42,mat='metal');s.cyl('turret',(0,1.0,-1.75),(0,1.42,-1.75),.08);s.box('turret',(0,1.5,-1.98),(.44,.3,.025),'paint',r=.02);s.box('turret',(0,1.52,-1.98),(.08,.12,.05),'dark',op=1)
    s.box('barrel',(0,1.52,-1.72),(.08,.09,.32),'metal');s.cyl('barrel',(0,1.54,-1.95),(0,1.54,-2.95),.04,mat='dark');s.cyl('barrel',(0,1.54,-2.95),(0,1.54,-3.1),.06,mat='metal');s.box('barrel',(.16,1.46,-1.7),(.08,.11,.13),'canvas',r=.03)
    return s
SPEC=dict(tank=(tank,7400),helicopter=(helicopter,4200),plane=(plane,3200),gun_truck=(gun_truck,4600),warship=(warship,5600),truck=(truck,4200),gun_nest=(gun_nest,1800),mortar=(mortar,1200),anti_air=(anti_air,2200),train=(train,3400),crate=(crate,4200),loco=(loco,6200),tender=(tender,2600),boxcar=(boxcar,3000),coach=(coach,4200),flatcar=(flatcar,3000),gunwagon=(gunwagon,5000),handcar=(handcar,1800),steamer=(steamer,8200),patrol=(patrol,3400))
def bake(name):
    import trimesh
    fn,tris=SPEC[name];s=fn();all_=np.array([q for n in s.order for q in s.b[n]],float);Vs=[];Fs=[];Bs=[];off=0;parts={};vol=0
    for n in s.order: P=np.array(s.b[n],float);ext=np.maximum(P[:,13:16],0).max(1) if len(P) else 0;parts[n]=P
    tot=sum(len(p) for p in parts.values())
    for bi,n in enumerate(s.order):
        P=parts[n]
        if not len(P): continue
        R=np.sqrt((np.where(P[:,0:1]==0,P[:,13:16],np.c_[np.maximum(P[:,13],P[:,14])*1.42,np.zeros(len(P)),P[:,15]])**2).sum(1));add=P[:,18]==0
        a=(P[add,1:4]-R[add,None]).min(0)-.06;b=(P[add,1:4]+R[add,None]).max(0)+.06;h=max(.0125,((b-a).prod()/26e6)**(1/3))
        nn=np.ceil((b-a)/h).astype(int);g=grid(a,h,nn,P);v,f_,_,_=marching_cubes(g,0);v=v*h+a
        m=trimesh.Trimesh(v,f_,process=True);want=max(160,int(tris*len(P)/tot*(1.0 if len(s.order)==1 else 1.0)));v,f_=fast_simplification.simplify(m.vertices.astype(np.float32),m.faces.astype(np.int32),target_count=want,agg=4)
        for k in range(4):
            if len(f_)>want*1.6 and n=='chute': v,f_=fast_simplification.simplify(np.asarray(v,np.float32),np.asarray(f_,np.int32),target_count=max(want,len(f_)//4),agg=5+k)
        m=trimesh.Trimesh(v,f_,process=True)
        if m.volume<0: m.invert()
        Vs.append(np.asarray(m.vertices));Fs.append(np.asarray(m.faces)+off);Bs.append(np.full(len(m.vertices),bi));off+=len(m.vertices)
    Vv=np.vstack(Vs);F=np.vstack(Fs);B=np.concatenate(Bs);TEX=512
    # hard edges: split vertices where faces turn sharply
    m=trimesh.Trimesh(Vv,F,process=False);fn_=m.face_normals;corner=F.ravel();N0=np.repeat(fn_,3,0);A_=np.repeat(m.area_faces,3)
    order=np.argsort(corner,kind='stable');newN=np.zeros((len(corner),3));st=np.r_[0,np.flatnonzero(np.diff(corner[order]))+1,len(order)]
    for i in range(len(st)-1):
        q=order[st[i]:st[i+1]];d=N0[q]@N0[q].T>.62;newN[q]=(d*A_[q][None])@N0[q]
    newN/=np.linalg.norm(newN,axis=1,keepdims=True).clip(1e-9);key=np.round(np.c_[corner,newN*24],0);u,ix,inv=np.unique(key,axis=0,return_index=True,return_inverse=True);V2=Vv[corner[ix]];N2=newN[ix];B2=B[corner[ix]];F2=inv.reshape(-1,3)
    at=xatlas.Atlas();at.add_mesh(V2.astype(np.float32),F2.astype(np.uint32),N2.astype(np.float32));po=xatlas.PackOptions();po.resolution=TEX;po.padding=1;co=xatlas.ChartOptions();co.max_cost=6;at.generate(co,po);vm,F3,UV=at[0];V3,N3,B3=V2[vm],N2[vm],B2[vm]
    pos=np.zeros((TEX,TEX,3));nor=np.zeros((TEX,TEX,3));own=np.zeros((TEX,TEX),bool);raster_uv(UV*TEX,F3.astype(np.int64),V3.astype(float),N3.astype(float),pos,nor,own);X=pos[own];G=nor[own]/np.linalg.norm(nor[own],axis=1,keepdims=True).clip(1e-9)
    # which bone owns each texel: nearest by material lookup in its own part
    face_of=np.zeros((TEX,TEX),int);c=np.zeros((len(X),3));M=np.zeros(len(X),int);AO=np.ones(len(X));idb=np.zeros((TEX,TEX,3));raster_uv(UV*TEX,F3.astype(np.int64),np.c_[B3,B3,B3].astype(float)+1,N3.astype(float),idb,np.zeros((TEX,TEX,3)),np.zeros((TEX,TEX),bool));own_b=np.round(idb[own][:,0]).astype(int)-1
    for bi,n in enumerate(s.order):
        q=own_b==bi
        if q.any() and len(parts[n]): M[q],AO[q],_=look(X[q],G[q],parts[n],all_)
    c=COL[M].copy();big,mid,fine=fbm(X,1.1,4),fbm(X,5,4),fbm(X,26,3);c*=(1+.10*big+.12*mid+.09*fine)[:,None]
    hard=np.isin(M,[0,1,6,11]);chip=(fbm(X+9,9,4)>.50)&hard;c[chip]=c[chip]*.5+np.array((72,58,48.))*.5;rust=np.clip(fbm(X*np.array([1,.45,1])+17,3.2,5)*2.0-.55,0,1)*hard;c=c*(1-.7*rust[:,None])+.7*rust[:,None]*np.array((104,58,34.))
    seam=np.zeros(len(X),bool)
    for ax,o in((0,2),(2,0)): seam|=(np.abs(((X[:,ax]+.21)%.62)-.31)<.0075)&(np.abs(G[:,ax])<.5)
    seam|=(np.abs(((X[:,1]+.1)%.55)-.27)<.007)&(np.abs(G[:,1])<.5);c[seam&(M==0)]*=.55
    riv=(((X[:,0]+.21)%.62-.36)**2+((X[:,2]+.03)%.155-.077)**2<.00016)&(np.abs(G[:,1])>.6)|(((X[:,2]+.21)%.62-.36)**2+((X[:,1]+.03)%.155-.077)**2<.00016)&(np.abs(G[:,0])>.6);c[riv&(M==0)]*=1.35
    mud=np.clip(1.05-X[:,1]/.75,0,1)*np.clip(mid+.75,0,1)*(name not in('plane','helicopter','warship'));mud=np.where(M==9,0,mud);c=c*(1-.75*mud[:,None])+.75*mud[:,None]*np.array((70,54,38.))
    if name=='warship': weed=np.clip(1-(X[:,1]+.3)/.7,0,1)*np.clip(mid+.6,0,1);c=c*(1-.7*weed[:,None])+.7*weed[:,None]*np.array((38,48,34.))
    if name=='parked': c[M==0]*=.8
    shade=(.7+.3*np.clip(G@np.array([.25,.85,-.4]),-.6,1))*(AO*.75+.25);shade=np.where(M==9,1,shade);c*=shade[:,None]*1.12
    if (M==5).any(): g=M==5;c[g]+=np.clip(np.sin((X[g,1]+X[g,0]*.6+X[g,2]*.5)*9),.75,1)[:,None]*60-45
    t=np.zeros((TEX,TEX,4));t[own]=np.c_[c.clip(0,255),np.full(len(c),255)];t=bleed(t,own,None).clip(0,255).astype(np.uint8)
    cen=V3[F3].mean(1);fnn=np.cross(V3[F3[:,1]]-V3[F3[:,0]],V3[F3[:,2]]-V3[F3[:,0]]);fnn/=np.linalg.norm(fnn,axis=1,keepdims=True).clip(1e-12);paint=np.zeros(len(F3),np.uint8)
    for bi,n in enumerate(s.order):
        q=B3[F3[:,0]]==bi
        if q.any(): paint[q]=look(cen[q].astype(float),fnn[q].astype(float),parts[n],all_)[0]==0
    os.makedirs(A+'meshes/vehicles',exist_ok=True);os.makedirs(A+'textures/entity/vehicles',exist_ok=True)
    with open(A+f'meshes/vehicles/{name}.bin','wb') as fh:
        fh.write(struct.pack('>iii',len(s.order),len(V3),len(F3)))
        for n in s.order: e=n.encode();fh.write(struct.pack('>H',len(e))+e+struct.pack('>ifff',-1 if s.par[n] is None else s.order.index(s.par[n]),*s.piv[n]))
        fh.write(np.concatenate([V3,N3,UV],1).astype('>f4').tobytes());fh.write(np.c_[B3,np.zeros((len(B3),3))].astype(np.uint8).tobytes());fh.write(np.c_[np.full(len(B3),255),np.zeros((len(B3),3))].astype(np.uint8).tobytes());fh.write(F3.astype('>i4').tobytes());fh.write(paint.tobytes())
    Image.fromarray(t).convert('RGB').save(A+f'textures/entity/vehicles/{name}.png');json.dump({"texture":{"blur":True}},open(A+f'textures/entity/vehicles/{name}.png.mcmeta','w'))
    return dict(V=V3,N=N3,UV=UV,F=F3,tex=t,glow=np.zeros((TEX,TEX,4),np.uint8),paint=paint)
if __name__=='__main__':
    R=[]
    for n in sys.argv[2:] or list(SPEC):
        m=bake(n);print(n,'verts',len(m['V']),'tris',len(m['F']),'painted',int(m['paint'].sum()),'size',np.round(np.ptp(m['V'],axis=0),2),flush=True);w=max(np.ptp(m['V'][:,0]),np.ptp(m['V'][:,2]));k=330/w;m['V']=m['V']-np.array([0,m['V'][:,1].min(),0]);R.append(np.vstack([S.view(m,35,k*.85,360,300),S.view(m,-140,k*.85,360,300)]))
    w=4;rows=[np.hstack(R[i:i+w]+[np.zeros_like(R[0])]*((w-len(R[i:i+w])) if len(R)>w else 0)) for i in range(0,len(R),w)];Image.fromarray(np.vstack(rows).clip(0,255).astype(np.uint8)).save(sys.argv[1])
