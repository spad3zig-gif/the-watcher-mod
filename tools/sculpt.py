"""Sculpts every creature as a smooth, skinned mesh with a baked texture and a glow map.
Bodies are signed-distance sculptures (blended tapered limbs, carved mouths and sockets, hard teeth and claws), meshed,
simplified, unwrapped and painted per texel. Units are blocks, y up, facing -z. Usage: sculpt.py [preview.png] [names...]"""
import numpy as np, struct, sys, os, math, json
from numba import njit, prange
from skimage.measure import marching_cubes
import fast_simplification, xatlas
from PIL import Image
ROOT=os.path.abspath(os.path.join(os.path.dirname(__file__),'..')); A=ROOT+'/src/main/resources/assets/doctor_nowhere/'
TEX=512
# op: 0 blended union, 1 carve, 2 hard union
@njit(fastmath=True,cache=True)
def cone(px,py,pz,q):
    ax,ay,az,bx,by,bz,r1,r2=q[0],q[1],q[2],q[3],q[4],q[5],q[6],q[7]
    dx,dy,dz=bx-ax,by-ay,bz-az; L=dx*dx+dy*dy+dz*dz
    t=0. if L<1e-12 else min(1.,max(0.,((px-ax)*dx+(py-ay)*dy+(pz-az)*dz)/L))
    x,y,z=(px-ax-t*dx)/q[11],py-ay-t*dy,(pz-az-t*dz)/q[12]
    return (math.sqrt(x*x+y*y+z*z)-(r1+t*(r2-r1)))*min(1.,q[11],q[12])
@njit(fastmath=True,cache=True)
def h3(i,j,k):
    n=(i*374761393+j*668265263+k*1274126177)&0xffffffff; n=((n^(n>>13))*1274126177)&0xffffffff
    return ((n^(n>>16))&0xffff)/65535.
@njit(fastmath=True,cache=True)
def noise(x,y,z):
    i,j,k=math.floor(x),math.floor(y),math.floor(z); f,g,h=x-i,y-j,z-k; i,j,k=int(i),int(j),int(k)
    f=f*f*(3-2*f);g=g*g*(3-2*g);h=h*h*(3-2*h); v=0.
    for a in range(2):
        for b in range(2):
            for c in range(2): v+=(f if a else 1-f)*(g if b else 1-g)*(h if c else 1-h)*h3(i+a,j+b,k+c)
    return v*2-1
@njit(fastmath=True,cache=True)
def sdf(x,y,z,P,D):
    d=1e9;m=0;thick=1.
    for i in range(P.shape[0]):
        q=P[i]
        if q[10]!=0: continue
        e=cone(x,y,z,q);k=q[8]
        if e<d: m=int(q[9]);thick=min(1.,(max(q[6],q[7])/.075)**2)
        hh=max(k-abs(d-e),0.)/k; d=min(d,e)-hh*hh*k*.25
    # surface relief: broad lumps, then fold lines
    if d<.25: d+=thick*(D[0]*noise(x*D[1],y*D[1],z*D[1])+D[2]*abs(noise(x*D[3],y*D[3]*D[4],z*D[3])))
    for i in range(P.shape[0]):
        q=P[i]
        if q[10]!=1: continue
        e=-cone(x,y,z,q);k=q[8]
        if e>d-k*.35: m=int(q[9])
        hh=max(k-abs(d-e),0.)/k; d=max(d,e)+hh*hh*k*.25
    for i in range(P.shape[0]):
        q=P[i]
        if q[10]!=2: continue
        e=cone(x,y,z,q)
        if e<d: d=e;m=int(q[9])
    return d,m
@njit(parallel=True,fastmath=True,cache=True)
def grid(lo,s,n,P,D):
    o=np.empty((n[0],n[1],n[2]),np.float32)
    for i in prange(n[0]):
        for j in range(n[1]):
            for k in range(n[2]): o[i,j,k]=sdf(lo[0]+i*s,lo[1]+j*s,lo[2]+k*s,P,D)[0]
    return o
@njit(parallel=True,fastmath=True,cache=True)
def probe(V,N,P,D,e,R):
    n=len(V);M=np.empty(n,np.int32);G=np.empty((n,3));AO=np.empty(n)
    for i in prange(n):
        x,y,z=V[i]; 
        for _ in range(3): # settle on the true surface so detail is sharper than the mesh
            d,m=sdf(x,y,z,P,D); x-=N[i,0]*d*.8;y-=N[i,1]*d*.8;z-=N[i,2]*d*.8
        M[i]=m
        g0=sdf(x+e,y,z,P,D)[0]-sdf(x-e,y,z,P,D)[0];g1=sdf(x,y+e,z,P,D)[0]-sdf(x,y-e,z,P,D)[0];g2=sdf(x,y,z+e,P,D)[0]-sdf(x,y,z-e,P,D)[0]
        L=math.sqrt(g0*g0+g1*g1+g2*g2)+1e-9;G[i,0]=g0/L;G[i,1]=g1/L;G[i,2]=g2/L
        o=0.;w=1.
        for a in range(1,6):
            t=R*a; o+=w*max(0.,t-sdf(x+G[i,0]*t,y+G[i,1]*t,z+G[i,2]*t,P,D)[0]);w*=.72
        AO[i]=max(0.,1-o/(R*4.2))
    return M,G,AO
@njit(parallel=True,fastmath=True,cache=True)
def fbm(V,f,o):
    r=np.empty(len(V))
    for i in prange(len(V)):
        a=1.;s=0.;q=f
        for _ in range(o): s+=a*noise(V[i,0]*q+3.1,V[i,1]*q+7.7,V[i,2]*q+1.3);a*=.5;q*=2.07
        r[i]=s
    return r
MATS=['skin','cloth','blood','dark','tooth','claw','glow','bone','bark','gum','shell','ember']; MI={m:i for i,m in enumerate(MATS)}
class Body:
    def __init__(s,relief=(.012,7,.012,16,.5)): s.p=[];s.b=[];s.bones=[];s.D=np.array(relief,float)
    def bone(s,n,par,x,y,z): s.bones.append((n,par,(x,y,z)));return s
    def pair(s,n,par,x,y,z,pl=None):
        for t,k in(('l',1),('r',-1)): s.bone(n+'_'+t,(pl+'_'+t) if pl else par,x*k,y,z)
    def add(s,bone,a,b,r1,r2=None,mat='skin',k=.08,op=0,sx=1,sz=1):
        s.p.append([*a,*b,r1,r1 if r2 is None else r2,max(k,1e-3),MI[mat],op,sx,sz]);s.b.append(bone);return s
    def both(s,bone,a,b,*r,**kw):
        for t,k in(('l',1),('r',-1)): s.add(bone+'_'+t,(a[0]*k,*a[1:]),(b[0]*k,*b[1:]),*r,**kw)
        return s
    def path(s,bone,pts,rs,**kw):
        for i in range(len(pts)-1): s.add(bone,pts[i],pts[i+1],rs[i],rs[i+1],**kw)
        return s
    def hand(s,bone,x,y,z,L,r=.022,n=4,mat='skin',claw='claw',fwd=-.15,spread=.03):
        for t,k in(('l',1),('r',-1)):
            for i in range(n):
                o=(i-(n-1)/2)*spread; l=L*(1-.12*abs(i-1.3)); a=(k*x,y,z+o); m=(k*(x+.02),y-l*.5,z+o*1.7+fwd*.3*l); e=(k*(x-.01),y-l,z+o*2+fwd*l)
                s.add(bone+'_'+t,a,m,r,r*.85,mat=mat,k=.03).add(bone+'_'+t,m,e,r*.85,r*.6,mat=mat,k=.012)
                s.add(bone+'_'+t,e,(e[0],e[1]-l*.28,e[2]+fwd*l*.35),r*.6,.003,mat=claw,op=2)
    def ribs(s,bone,cx,y0,y1,n,w,d,r=.018,mat='skin',z=0):
        for i in range(n):
            y=y0+(y1-y0)*i/(n-1);q=w*(1-.25*abs(i/(n-1)-.45))
            for k in(1,-1):
                pts=[(cx+k*q*math.sin(a),y-.05*math.sin(a),z-d*math.cos(a)) for a in np.linspace(.25,2.7,6)]
                s.path(bone,pts,[r]*6,mat=mat,k=.035)
    def ring(s,bone,c,rx,ry,n,L,r,axis=(0,0,-1),mat='tooth',jit=.25,seed=0,tilt=.55,skip=0):
        g=np.random.default_rng(seed)
        for i in range(n):
            a=2*math.pi*i/n
            if skip and abs(math.sin(a))<skip: continue
            x,y=c[0]+rx*math.cos(a),c[1]+ry*math.sin(a);l=L*(1+jit*g.uniform(-1,1))
            s.add(bone,(x,y,c[2]),(x-math.cos(a)*l*tilt,y-math.sin(a)*l*tilt,c[2]+axis[2]*l*.75),r,.002,mat=mat,op=2)
def humanoid(s,hip,chest,neck,head,sh,el,wr,hipx,knee,ank):
    s.bone('body',None,0,hip,0).bone('chest','body',0,chest,0).bone('neck','chest',0,neck,0).bone('head','neck',0,head,0)
    s.pair('arm','chest',*sh);s.pair('fore',None,*el,pl='arm');s.pair('hand',None,*wr,pl='fore');s.pair('leg',None,hipx,hip,0);s.pair('shin',None,*knee,pl='leg')
def pale_witness():
    s=Body((.01,5,.022,9,.22)); humanoid(s,1.75,2.3,2.72,3.0,(.27,2.62,0),(.42,1.97,.02),(.52,1.33,-.06),.13,(.14,.95,-.02),(.14,.1,0))
    s.add('chest',(0,1.75,0),(0,2.6,.02),.17,.2,mat='cloth',k=.15,sx=1.15,sz=.8).both('arm',(.05,2.66,0),(.29,2.6,0),.1,.085,mat='cloth',k=.12)
    for i in range(11): # robe folds
        a=2*math.pi*i/11; s.add('body',(.13*math.sin(a),2.0,.1*math.cos(a)),((.3+.05*(i%2))*math.sin(a),.32+.12*((i*5)%3),(.27+.05*(i%2))*math.cos(a)),.07,.055,mat='cloth',k=.16)
    s.add('body',(0,1.8,0),(0,.5,0),.17,.25,mat='cloth',k=.15)
    s.both('arm',(.29,2.6,0),(.42,1.97,.02),.075,.05,mat='cloth',k=.06);s.both('fore',(.42,1.97,.02),(.52,1.33,-.06),.05,.032,mat='blood',k=.04);s.hand('hand',.52,1.33,-.06,.42,r=.021,mat='blood')
    s.both('leg',(.13,1.6,0),(.14,.95,-.02),.07,.05);s.both('shin',(.14,.95,-.02),(.14,.08,0),.05,.035,k=.05);s.both('shin',(.14,.06,.03),(.15,.03,-.2),.04,.022,k=.05)
    s.path('neck',[(0,2.6,0),(0,2.8,.02),(0,3.02,-.01)],[.085,.055,.06],k=.08)
    for k in(1,-1): s.path('neck',[(k*.07,2.66,-.03),(k*.035,3.0,-.05)],[.014,.012],k=.03)
    s.path('head',[(0,3.06,-.03),(0,3.3,-.01),(0,3.6,.03)],[.105,.15,.125],k=.12)
    s.both_=None
    for k in(1,-1): s.add('head',(k*.062,3.36,-.17),(k*.07,3.33,-.18),.034,.03,mat='skin',op=1,k=.07)
    s.path('head',[(0,3.62,-.17),(.012,3.42,-.185),(-.008,3.24,-.175),(.004,3.05,-.15)],[.01,.026,.034,.018],mat='gum',op=1,k=.03)
    g=np.random.default_rng(4)
    for i in range(15):
        y=3.07+.5*i/14
        for k in(1,-1): s.add('head',(k*.032,y,-.135),(-k*.004,y+.012*g.uniform(-1,1),-.16),.0085,.003,mat='tooth',op=2)
    return s
def hollow_swarm():
    s=Body((.01,9,.012,20,1)); s.bone('body',None,0,.95,0).bone('abdomen','body',0,1.05,.3).bone('neck','body',0,1.05,-.35).bone('head','neck',0,1.02,-.62).bone('jaw','head',0,.95,-.66)
    s.add('body',(0,.95,.12),(0,1.02,-.3),.17,.14,mat='shell',k=.1,sx=1.2)
    for i in range(4): s.add('body',(0,1.1+.02*i,.12-.13*i),(0,1.17+.02*i,.16-.13*i),.05,.01,mat='shell',k=.05)
    s.path('abdomen',[(0,1.0,.3),(0,1.15,.62),(0,1.05,1.05),(0,.8,1.4)],[.12,.27,.24,.05],mat='shell',k=.14)
    g=np.random.default_rng(5)
    for i in range(46):
        a=g.uniform(-2.3,2.3);t=g.uniform(0,1);R=.265-.1*abs(t-.35);c=(R*1.02*math.sin(a),1.13-.18*t*t+R*math.cos(a),.5+.72*t); r=g.uniform(.03,.066); s.add('abdomen',c,c,r,mat='dark',op=1,k=.03)
        if i%4==0: q=[c[0]*.86,1.13-.18*t*t+R*.84*math.cos(a),c[2]]; s.add('abdomen',q,q,r*.5,mat='glow',op=2)
    s.path('neck',[(0,1.0,-.3),(0,1.08,-.45),(0,1.05,-.6)],[.09,.055,.07],k=.06,mat='shell')
    s.path('head',[(0,1.04,-.58),(0,1.1,-.72),(0,.96,-.86)],[.1,.125,.07],k=.09,mat='bone')
    s.add('head',(0,1.0,-.86),(0,.98,-.7),.062,.07,mat='gum',op=1,k=.03,sx=1.15);s.ring('head',(0,1.0,-.87),.066,.056,16,.055,.0085,seed=1)
    for k in(1,-1):
        for j,(x,y,z,r) in enumerate(((.075,1.14,-.8,.034),(.1,1.09,-.72,.024),(.05,1.2,-.76,.018))): s.add('head',(k*x,y,z),(k*x,y,z),r,mat='dark',op=1,k=.03);s.add('head',(k*x*.88,y-.004,z+.018),(k*x*.88,y-.004,z+.018),r*.45,mat='glow',op=2)
        s.path('jaw',[(k*.06,.95,-.78),(k*.15,.88,-.95),(k*.03,.8,-1.1)],[.026,.02,.003],mat='claw',k=.02)
        s.path('head',[(k*.05,1.2,-.7),(k*.16,1.55,-.85),(k*.3,1.72,-1.25)],[.014,.009,.004],mat='shell',k=.02)
    for i,(z,o) in enumerate(((-.24,-.5),(-.05,.05),(.12,.62))):
        n=f'leg{i}';s.pair(n,'body',.16,.95,z);s.pair(n+'b',None,.72,1.42,z+o*.55,pl=n)
        s.both(n,(.14,.95,z),(.4,1.18,z+o*.25),.05,.036,mat='shell',k=.05);s.both(n,(.4,1.18,z+o*.25),(.72,1.42,z+o*.55),.036,.042,mat='shell',k=.02)
        s.both(n+'b',(.72,1.42,z+o*.55),(1.0,.75,z+o*.85),.038,.024,mat='shell',k=.02);s.both(n+'b',(1.0,.75,z+o*.85),(1.12,.0,z+o),.024,.005,mat='claw',k=.02)
        for j in range(4): t=j/4; q=(.76+.24*t,1.3-.5*t,z+o*(.57+.25*t)); s.both(n+'b',q,(q[0]+.07,q[1]+.05,q[2]),.01,.002,mat='claw',k=.01)
    return s
def the_remnant():
    s=Body((.02,6,.024,11,.35)); humanoid(s,.98,1.35,1.62,1.72,(.23,1.56,.02),(.31,1.13,.04),(.3,.72,-.02),.11,(.12,.52,-.02),(.12,.05,0))
    s.path('chest',[(0,.95,0),(0,1.25,.03),(0,1.52,.06)],[.13,.14,.17],k=.12,sx=1.2,sz=.85,mat='cloth');s.both('arm',(.06,1.55,.05),(.24,1.54,.03),.09,.075,k=.1,mat='cloth')
    s.both('arm',(.24,1.54,.03),(.31,1.13,.04),.065,.045,k=.06,mat='cloth');s.both('fore',(.31,1.13,.04),(.3,.72,-.02),.045,.03,k=.04);s.hand('hand',.3,.72,-.02,.24,r=.016,spread=.024)
    s.both('leg',(.11,.98,0),(.12,.52,-.02),.095,.06,k=.08,mat='cloth');s.both('shin',(.12,.52,-.02),(.12,.12,0),.06,.03,k=.06,mat='cloth')
    g=np.random.default_rng(8)
    for i in range(16): # body coming apart into strands
        a=g.uniform(0,6.28);r=.13+.05*g.random();y=g.uniform(.5,1.0); s.add('body',(r*math.sin(a),y,r*.8*math.cos(a)),(r*1.35*math.sin(a),y-g.uniform(.25,.5),r*1.2*math.cos(a)),.024,.003,mat='cloth',k=.05)
    s.path('neck',[(0,1.5,.04),(0,1.68,0)],[.07,.06],k=.06)
    s.path('head',[(0,1.74,-.03),(0,1.86,0),(0,1.92,.02)],[.085,.125,.12],k=.09,mat='bone')
    s.path('head',[(0,1.9,-.16),(0,1.8,-.15)],[.082,.062],mat='dark',op=1,k=.05) # the face is a hole
    s.add('head',(0,1.86,-.06),(0,1.86,-.02),.07,.05,mat='dark',op=1,k=.03);s.add('head',(.026,1.875,-.035),(.026,1.875,-.035),.018,mat='glow',op=2)
    for i in range(7): a=.4+i*.75; s.path('head',[(.085*math.sin(a),1.85+.1*math.cos(a),-.115),(.04*math.sin(a),1.85+.05*math.cos(a),-.1)],[.009,.003],mat='gum',k=.02,op=2)
    return s
def skybound():
    s=Body((.015,6,.03,7,.12)); u=lambda *p:tuple(p)
    humanoid(s,1.75,2.4,2.85,3.12,(.25,2.72,0),(.36,1.75,.05),(.33,.82,-.03),.12,(.17,.92,-.08),(.14,.05,0))
    s.path('chest',[(0,1.72,0),(.03,2.1,.03),(0,2.65,.03)],[.1,.075,.14],mat='bark',k=.12,sx=1.15);s.ribs('chest',0,2.25,2.62,5,.16,.12,r=.014,mat='bark',z=.02)
    s.both('arm',(.03,2.72,.02),(.25,2.72,0),.08,.06,mat='bark',k=.08)
    for a,(p,q,r1,r2) in(('arm',((.25,2.72,0),(.36,1.75,.05),.055,.035)),('fore',((.36,1.75,.05),(.33,.82,-.03),.042,.024))): s.both(a,p,q,r1,r2,mat='bark',k=.04)
    s.hand('hand',.33,.82,-.03,.4,r=.015,n=4,mat='bark',spread=.035)
    s.both('leg',(.12,1.72,0),(.17,.92,-.08),.065,.045,mat='bark',k=.06);s.both('shin',(.17,.92,-.08),(.14,.06,.02),.05,.035,mat='bark',k=.04)
    for i in range(4): a=-.9+i*.6; s.both('shin',(.14,.07,.0),(.14+.17*math.sin(a),.01,-.17*math.cos(a)),.028,.006,mat='bark',k=.04)
    s.path('neck',[(0,2.7,.02),(.02,2.95,.05),(0,3.12,-.02)],[.06,.04,.045],mat='bark',k=.05)
    s.path('head',[(0,3.1,-.07),(0,3.3,-.03),(0,3.42,.02)],[.07,.105,.07],mat='bark',k=.09)
    s.add('head',(0,3.13,-.15),(0,3.17,-.09),.036,.045,mat='dark',op=1,k=.05,sx=.8)
    for k,y in((1,3.31),(-1,3.285)): s.add('head',(k*.05,y,-.13),(k*.045,y,-.09),.03,.025,mat='dark',op=1,k=.03);s.add('head',(k*.047,y,-.092),(k*.047,y,-.092),0.016,mat='glow',op=2)
    g=np.random.default_rng(2)
    for i in range(9):
        a=i*2.4;b=(.05*math.sin(a),3.4,.04*math.cos(a));m=(b[0]+.16*math.sin(a),3.62+.1*g.random(),b[2]+.12*math.cos(a));e=(m[0]+.12*math.sin(a+.6),m[1]+.25+.1*g.random(),m[2]+.1*math.cos(a+.6)); s.path('head',[b,m,e],[.024,.014,.003],mat='bark',k=.03);s.add('head',m,(m[0]-.1*math.cos(a),m[1]+.2,m[2]+.1*math.sin(a)),.01,.002,mat='bark',k=.02)
    for i in range(10): a=g.uniform(0,6.3);y=g.uniform(1.9,2.8);c=(.1*math.sin(a),y,.1*math.cos(a)); s.add('chest',c,(c[0]*1.3,y-g.uniform(.15,.4),c[2]*1.3),.011,.002,mat='cloth',k=.03)
    return s
def daystar():
    s=Body((.012,8,.026,13,.3)); humanoid(s,1.45,2.0,2.4,2.62,(.2,2.3,0),(.42,1.72,.03),(.5,1.12,-.04),.1,(.11,.78,-.04),(.1,.05,0))
    s.path('chest',[(0,1.42,0),(0,1.72,.03),(0,2.25,.01)],[.1,.065,.125],mat='ember',k=.1,sx=1.15);s.ribs('chest',0,1.84,2.24,6,.15,.11,r=.015,mat='ember')
    s.both('arm',(.03,2.32,0),(.2,2.3,0),.06,.05,mat='ember',k=.07);s.both('arm',(.2,2.3,0),(.42,1.72,.03),.045,.03,mat='ember',k=.04);s.both('fore',(.42,1.72,.03),(.5,1.12,-.04),.034,.02,mat='ember',k=.03);s.hand('hand',.5,1.12,-.04,.3,r=.012,mat='ember',claw='glow',spread=.03)
    s.both('leg',(.1,1.42,0),(.11,.78,-.04),.055,.034,mat='ember',k=.05);s.both('shin',(.11,.78,-.04),(.1,.06,0),.036,.022,mat='ember',k=.03);s.both('shin',(.1,.05,.02),(.1,.02,-.15),.025,.01,mat='ember',k=.03)
    s.path('neck',[(0,2.25,0),(0,2.62,0)],[.045,.035],mat='ember',k=.05)
    s.path('head',[(0,2.68,-.03),(0,2.86,0),(0,2.98,.01)],[.09,.135,.115],mat='bone',k=.1)
    s.path('head',[(-.12,2.84,-.14),(0,2.825,-.17),(.12,2.84,-.14)],[.012,.022,.012],mat='glow',op=1,k=.012)
    for i in range(5): x=-.05+.025*i; s.path('head',[(x,2.8,-.15),(x*1.3,2.66-.03*(i%2),-.13)],[.006,.003],mat='glow',op=1,k=.008)
    return s
def the_maw():
    s=Body((.014,8,.02,14,.5)); s.bone('body',None,0,1.0,.45).bone('chest','body',0,1.05,-.1).bone('neck','chest',0,1.05,-.42).bone('head','neck',0,1.08,-.72).bone('jaw_l','head',.03,1.05,-.72).bone('jaw_r','head',-.03,1.05,-.72)
    s.pair('arm','chest',.24,1.05,-.28);s.pair('fore',None,.5,1.3,-.2,pl='arm');s.pair('hand',None,.52,.12,-.55,pl='fore');s.pair('leg','body',.16,1.0,.5);s.pair('shin',None,.4,1.1,.3,pl='leg');s.pair('foot',None,.38,.3,.75,pl='shin')
    s.path('body',[(0,1.0,.55),(0,1.12,.28)],[.14,.09],k=.1);s.path('chest',[(0,1.12,.28),(0,1.14,0),(0,1.08,-.3)],[.085,.15,.17],k=.12,sx=1.1);s.ribs('chest',0,1.02,1.02,2,.0,.0,r=.001)
    for i in range(7):
        z=-.3+.085*i;w=.185-.012*abs(i-2)
        for k in(1,-1): s.path('chest',[(k*w*math.sin(a),1.09+w*1.15*math.cos(a),z+.05*math.sin(a)) for a in np.linspace(.2,2.6,6)],[.016]*6,k=.03)
    for i in range(11): z=-.42+.1*i;y=1.27-.05*abs(i-4)*.5+(.0 if i<8 else -.05); s.add('chest' if i<7 else 'body',(0,y-.03,z),(0,y+.055,z+.035),.03,.006,mat='bone',k=.035)
    s.path('neck',[(0,1.1,-.35),(0,1.16,-.55),(0,1.1,-.75)],[.11,.075,.09],k=.08)
    s.path('head',[(0,1.12,-.74),(0,1.17,-.86)],[.11,.09],k=.08)
    for t,k in(('l',1),('r',-1)): # a skull that opens sideways like a trap
        s.path('jaw_'+t,[(k*.06,1.12,-.8),(k*.17,1.13,-1.02),(k*.19,1.08,-1.26),(k*.1,1.02,-1.45)],[.1,.075,.055,.025],k=.06)
        s.path('jaw_'+t,[(k*.05,1.0,-.78),(k*.13,.98,-1.0),(k*.17,1.02,-1.24)],[.07,.05,.03],k=.06)
        for i in range(12):
            q=i/11;z=-.84-.56*q;x=k*(.075+.075*math.sin(min(1,q*1.5)*1.57)-.06*max(0,q-.7)/.3); 
            for y,o in((1.12,0),(1.03,.02)): s.add('jaw_'+t,(x,y-.05*q*(y>1.1),z-o),(x-k*(.075+.035*(i%2)),y-.03-.05*q,z-o-.02),.0135,.002,mat='tooth',op=2)
        s.add('jaw_'+t,(k*.13,1.2,-.9),(k*.155,1.2,-.93),.026,mat='dark',op=1,k=.03);s.add('jaw_'+t,(k*.135,1.193,-.905),(k*.135,1.193,-.905),.019,mat='glow',op=2)
    s.path('head',[(0,1.08,-.78),(0,1.07,-.95)],[.055,.02],mat='gum',k=.03);s.path('head',[(0,1.05,-.85),(.03,.95,-1.1),(-.02,.78,-1.2),(.02,.66,-1.13)],[.03,.024,.018,.004],mat='gum',k=.02)
    s.both('arm',(.1,1.12,-.27),(.26,1.08,-.27),.09,.07,k=.08);s.both('arm',(.26,1.08,-.27),(.5,1.3,-.2),.062,.05,k=.05);s.both('fore',(.5,1.3,-.2),(.53,.72,-.42),.05,.042,k=.03);s.both('fore',(.53,.72,-.42),(.52,.1,-.55),.042,.026,k=.04)
    for i in range(4):
        o=(i-1.5)*.05
        s.both('hand',(.52+o*.5,.1,-.55),(.52+o*1.6,.09,-.72),.02,.016,k=.03);s.both('hand',(.52+o*1.6,.09,-.72),(.52+o*2,.01,-.86),.016,.004,mat='claw',k=.01)
    s.both('leg',(.1,1.02,.52),(.4,1.1,.3),.095,.058,k=.07);s.both('shin',(.4,1.1,.3),(.38,.3,.75),.056,.032,k=.04);s.both('foot',(.38,.3,.75),(.38,.03,.5),.032,.024,k=.03)
    for i in range(3): s.both('foot',(.38,.04,.5),(.32+.06*i,.01,.34),.018,.004,mat='claw',k=.02)
    return s
def face(s,bone,c,r,seed,tilt=0):
    """A sunken, screaming face pushed out of the flesh, pointing away from the middle of the body."""
    x,y,z=c;a=math.atan2(x,-z);f=np.array([math.sin(a),0,-math.cos(a)]);u=np.array([math.cos(a),0,math.sin(a)]);v=np.array([0,1.,0]);C=np.array(c); ct,st=math.cos(tilt),math.sin(tilt);u,v=u*ct+v*st,v*ct-u*st
    P=lambda p,q,w:tuple(C+u*p*r+v*q*r+f*w*r)
    s.path(bone,[P(0,-.55,.1),P(0,.35,.15)],[r*.7,r*.85],k=r*.8)
    for k in(1,-1): s.add(bone,P(k*.36,.42,1.02),P(k*.34,.36,.8),r*.2,r*.17,mat='dark',op=1,k=r*.2);s.add(bone,P(k*.34,.36,.78),P(k*.34,.36,.78),r*.085,mat='glow',op=2)
    s.path(bone,[P(0,-.28,.95),P(0,-.75,.85)],[r*.27,r*.25],mat='gum',op=1,k=r*.16);s.path(bone,[P(0,-.3,.6),P(0,-.7,.55)],[r*.24,r*.2],mat='dark',op=1,k=r*.1)
    for i in range(7):
        q=(i-3)/3; s.add(bone,P(q*.24,-.08-.1*q*q,.8),P(q*.22,-.24-.1*q*q,.86),r*.045,r*.012,mat='tooth',op=2);s.add(bone,P(q*.22,-.98+.1*q*q,.68),P(q*.2,-.83+.1*q*q,.76),r*.045,r*.012,mat='tooth',op=2)
def the_choir():
    s=Body((.022,4,.026,9,.6)); s.bone('body',None,0,1.0,0).bone('chest','body',0,1.6,0).bone('head','chest',0,2.35,-.1);s.pair('arm','chest',.45,1.95,0);s.pair('fore',None,.78,1.3,-.05,pl='arm');s.pair('hand',None,.74,.62,-.2,pl='fore')
    s.path('chest',[(0,.95,.05),(.04,1.45,.05),(-.03,2.0,.05)],[.3,.42,.38],k=.25,sx=1.1,sz=.9)
    s.path('chest',[(.2,2.1,.12),(-.12,2.35,.15)],[.24,.2],k=.2)
    for b,c,r,t in(('head',(0,2.42,-.22),.2,0),('chest',(.27,1.92,-.33),.17,-.35),('chest',(-.27,1.98,-.28),.16,.4),('chest',(0,1.5,-.42),.19,.12),('chest',(-.38,1.45,-.2),.14,-.5),('chest',(.42,1.42,-.12),.145,.5),('chest',(.17,1.08,-.33),.15,-.2),('chest',(-.2,1.05,-.3),.14,.3),('chest',(.4,1.95,.14),.14,.2),('chest',(-.42,1.75,.15),.14,0),('chest',(.05,1.75,.45),.17,.1)): face(s,b,c,r,1,t)
    s.path('chest',[(0,2.1,0),(0,2.35,-.08)],[.16,.13],k=.12)
    s.both('arm',(.3,2.0,.02),(.5,1.93,0),.14,.09,k=.1);s.both('arm',(.5,1.93,0),(.78,1.3,-.05),.075,.055,k=.05);s.both('fore',(.78,1.3,-.05),(.74,.62,-.2),.055,.034,k=.04);s.hand('hand',.74,.62,-.2,.34,r=.02,spread=.036)
    for i in range(7): # carried on far too many legs
        a=2*math.pi*(i+.5)/7;n=f'limb{i}';x,z=math.sin(a),math.cos(a); s.bone(n,'body',.22*x,.95,.2*z).bone(n+'b',n,.52*x,.62,.48*z); s.path(n,[(.18*x,1.0,.16*z),(.52*x,.62,.48*z)],[.09,.05],k=.08);s.path(n+'b',[(.52*x,.62,.48*z),(.46*x,.05,.44*z)],[.052,.026],k=.03)
        for j in(-1,0,1): s.add(n+'b',(.46*x,.05,.44*z),(.46*x+.13*math.sin(a+j*.5),.01,.44*z+.13*math.cos(a+j*.5)),.017,.005,k=.02)
    return s
def the_tenant():
    s=Body((.012,7,.016,15,.4)); humanoid(s,1.3,1.8,2.2,2.2,(.24,2.12,0),(.52,1.62,.22),(.42,.95,-.12),.11,(.16,.72,-.14),(.13,.05,.02)); s.bone('jaw','head',0,2.32,-.08)
    s.path('chest',[(0,1.28,0),(.02,1.6,.05),(0,2.05,.03)],[.115,.085,.15],k=.1,sx=1.2,sz=.85);s.ribs('chest',0,1.68,2.05,6,.165,.125,r=.014)
    for i in range(8): s.add('chest',(0,1.4+.09*i,.15+.02*math.sin(i)),(0,1.42+.09*i,.2),.022,.008,mat='bone',k=.03)
    s.both('arm',(.05,2.13,.02),(.24,2.12,0),.085,.065,k=.08);s.both('arm',(.24,2.12,0),(.52,1.62,.22),.055,.038,k=.05);s.both('fore',(.52,1.62,.22),(.42,.95,-.12),.04,.026,k=.02);s.hand('hand',.42,.95,-.12,.46,r=.018,n=5,spread=.03,mat='blood')
    s.both('leg',(.11,1.28,0),(.16,.72,-.14),.075,.05,k=.06);s.both('shin',(.16,.72,-.14),(.13,.07,.03),.048,.03,k=.03);s.both('shin',(.13,.05,.05),(.13,.025,-.18),.03,.016,k=.04)
    # neck folds over and the head hangs upside down in front of the chest
    s.path('neck',[(0,2.05,.02),(0,2.36,.02),(0,2.46,-.12),(0,2.36,-.25)],[.075,.052,.055,.065],k=.06)
    s.path('head',[(0,2.3,-.27),(0,2.12,-.27),(0,2.0,-.25)],[.085,.125,.12],k=.09)
    s.path('head',[(.105,2.26,-.33),(.06,2.21,-.385),(0,2.195,-.4),(-.06,2.21,-.385),(-.105,2.26,-.33)],[.014,.03,.036,.03,.014],mat='gum',op=1,k=.02)
    for i in range(17):
        a=(i-8)/8;x=.1*a;y=2.2+.055*a*a;z=-.372+.06*a*a
        s.add('head',(x,y+.034,z),(x,y+.002,z-.006),.0078,.004,mat='tooth',op=2);s.add('head',(x+.005,y-.034,z),(x+.005,y-.004,z-.006),.0078,.004,mat='tooth',op=2)
    for k in(1,-1): s.add('head',(k*.055,2.075,-.385),(k*.05,2.08,-.34),.036,.032,mat='dark',op=1,k=.035);s.add('head',(k*.05,2.08,-.342),(k*.05,2.08,-.342),.016,mat='glow',op=2)
    g=np.random.default_rng(6)
    for i in range(26): a=g.uniform(0,6.28);x,z=.09*math.sin(a),-.25+.09*math.cos(a);s.path('head',[(x,1.93,z),(x*1.15,1.75,z),(x*1.2+.02*g.uniform(-1,1),1.62-.12*g.random(),z)],[.012,.008,.002],mat='dark',k=.02)
    return s
def the_stitcher():
    s=Body((.012,7,.018,13,.4)); humanoid(s,1.35,1.9,2.32,2.5,(.27,2.18,.02),(.62,1.74,.12),(.56,1.02,-.3),.11,(.17,.74,-.12),(.13,.05,.02))
    s.pair('armb','chest',.21,1.9,.04);s.pair('foreb',None,.74,2.12,.2,pl='armb');s.pair('handb',None,.86,1.36,-.28,pl='foreb')
    s.path('chest',[(0,1.3,0),(.02,1.66,.06),(0,2.12,.04)],[.12,.1,.17],k=.12,sx=1.2,sz=.85);s.ribs('chest',0,1.72,2.1,6,.175,.13,r=.014)
    # a hide of other people's clothes, sewn on
    for i in range(12):
        a=2*math.pi*i/12;s.add('body',(.13*math.sin(a),1.52,.11*math.cos(a)),((.19+.03*(i%2))*math.sin(a),.92+.1*((i*5)%4),(.17+.03*(i%2))*math.cos(a)),.05,.016,mat='cloth',k=.09)
    s.path('chest',[(-.2,2.2,.02),(-.05,1.9,-.15),(.13,1.55,-.12)],[.05,.045,.03],mat='cloth',k=.05)
    for i in range(9): # the seam down its front
        y=1.5+.075*i;s.add('chest',(-.05,y+.014*(i%2),-.165+.012*abs(i-4)),(.05,y+.03-.014*(i%2),-.165+.012*abs(i-4)),.0075,.0075,mat='dark',op=2)
    s.both('arm',(.05,2.17,.02),(.27,2.18,.02),.085,.065,k=.08);s.both('arm',(.27,2.18,.02),(.62,1.74,.12),.05,.036,k=.05);s.both('fore',(.62,1.74,.12),(.56,1.02,-.3),.038,.024,k=.02)
    s.both('armb',(.04,1.92,.04),(.21,1.9,.04),.07,.05,k=.07);s.both('armb',(.21,1.9,.04),(.74,2.12,.2),.044,.032,k=.04);s.both('foreb',(.74,2.12,.2),(.86,1.36,-.28),.034,.022,k=.02)
    for b,x,y,z,L in(('hand',.56,1.02,-.3,.62),('handb',.86,1.36,-.28,.55)): # three needles each, no fingers
        for i in range(3):
            o=(i-1)*.034
            s.both(b,(x,y,z+o),(x+o*.4,y-.1,z-.05+o*1.5),.02,.013,k=.02,mat='blood');s.both(b,(x+o*.4,y-.1,z-.05+o*1.5),(x+o*1.2,y-L,z-.26+o*2.6),.0125,.0025,mat='bone',op=2)
    s.both('leg',(.11,1.34,0),(.17,.74,-.12),.078,.05,k=.06);s.both('shin',(.17,.74,-.12),(.13,.07,.03),.048,.028,k=.03);s.both('shin',(.13,.05,.05),(.13,.025,-.17),.03,.014,k=.04)
    s.path('neck',[(0,2.15,.04),(0,2.36,.03),(0,2.52,-.03)],[.085,.055,.06],k=.07)
    s.path('head',[(0,2.56,-.07),(0,2.72,-.05),(.012,2.92,.0)],[.1,.135,.125],k=.11)
    for k in(1,-1):
        s.add('head',(k*.062,2.755,-.19),(k*.06,2.75,-.13),.036,.034,mat='dark',op=1,k=.05)
        for j in(-1,1): s.add('head',(k*.062-.032,2.755-j*.03,-.172),(k*.062+.032,2.755+j*.03,-.172),.005,.005,mat='cloth',op=2) # crossed out
    s.path('head',[(-.085,2.61,-.155),(0,2.59,-.19),(.085,2.61,-.155)],[.013,.019,.013],mat='gum',op=1,k=.025)
    for i in range(9):
        q=(i-4)/4;z=-.186+.034*q*q;s.add('head',(q*.078+.007,2.565+.015*q*q,z),(q*.078-.007,2.63+.015*q*q,z),.0065,.0065,mat='dark',op=2)
    g=np.random.default_rng(12)
    for i in range(7): # loose thread
        x=.8*g.uniform(-.1,.1);s.path('head',[(x,2.58,-.17),(x*1.3,2.44,-.2),(x*1.5+.02*g.uniform(-1,1),2.28-.1*g.random(),-.17)],[.005,.0045,.003],mat='dark',op=2)
    return s
def the_mourner():
    s=Body((.01,5,.022,8,.2)); humanoid(s,1.05,1.5,1.82,1.95,(.2,1.68,0),(.5,1.4,.02),(.8,1.1,-.02),.1,(.11,.55,-.02),(.11,.05,0))
    s.path('chest',[(0,1.02,0),(0,1.35,.03),(0,1.66,.05)],[.14,.13,.15],mat='cloth',k=.13,sx=1.15,sz=.85)
    for i in range(14): # a long dress that has dragged through something
        a=2*math.pi*i/14;s.add('body',(.11*math.sin(a),1.22,.1*math.cos(a)),((.29+.05*(i%2))*math.sin(a),.02+.05*((i*3)%3),(.27+.05*(i%2))*math.cos(a)),.06,.045,mat='cloth',k=.13)
    s.add('body',(0,1.1,0),(0,.15,0),.14,.24,mat='cloth',k=.14)
    s.both('arm',(.04,1.67,.02),(.2,1.68,0),.08,.06,mat='cloth',k=.08);s.both('arm',(.2,1.68,0),(.5,1.4,.02),.056,.042,mat='cloth',k=.05);s.both('fore',(.5,1.4,.02),(.8,1.1,-.02),.036,.024,k=.03)
    for i in range(5): # long fingers
        o=(i-2)*.022;s.both('hand',(.8,1.1,-.02+o),(.9,.99,-.02+o*1.9),.014,.012,k=.03);s.both('hand',(.9,.99,-.02+o*1.9),(1.0-.01*abs(i-2),.9+.01*abs(i-2),-.03+o*2.4),.012,.004,k=.012)
    s.path('neck',[(0,1.62,.04),(0,1.84,.01)],[.065,.05],k=.05)
    s.path('head',[(0,1.86,-.05),(0,1.99,-.03),(0,2.1,.0)],[.075,.112,.105],k=.09)
    # eyes cried out, and a mouth that never shut again
    for k in(1,-1):
        s.add('head',(k*.045,2.01,-.15),(k*.042,2.0,-.1),.036,.032,mat='dark',op=1,k=.04)
        s.path('head',[(k*.047,1.975,-.128),(k*.052,1.92,-.12),(k*.048,1.86,-.105)],[.009,.007,.004],mat='dark',op=1,k=.012)
    s.path('head',[(0,1.925,-.145),(0,1.83,-.13)],[.034,.03],mat='gum',op=1,k=.04);s.path('head',[(0,1.92,-.1),(0,1.84,-.095)],[.03,.026],mat='dark',op=1,k=.02)
    # the veil, thin and torn, hung from the crown
    s.path('head',[(0,2.13,.02),(0,2.03,.1),(0,1.8,.15)],[.112,.1,.085],mat='bone',k=.06,sx=1.12)
    g=np.random.default_rng(3)
    for i in range(20):
        a=.95+(2*math.pi-1.9)*i/19;x,z=math.sin(a),-math.cos(a);L=g.uniform(.3,.52);s.path('head',[(.1*x,2.12,.02+.1*z),(.15*x,1.85,.03+.15*z),(.2*x,1.9-L,.06+.23*z)],[.03,.026,.006],mat='bone',k=.045)
    for i in range(5): x=(i-2)*.042;s.path('head',[(x,2.16,-.09),(x*1.25,2.05,-.152),(x*1.4,1.97-.09*(i%2),-.16)],[.008,.006,.002],mat='bone',k=.012)
    return s
def the_usher():
    s=Body((.008,5,.016,9,.2)); humanoid(s,1.45,2.0,2.42,2.58,(.23,2.3,0),(.33,1.78,.05),(.2,1.42,-.24),.1,(.11,.78,-.03),(.1,.06,0))
    s.path('chest',[(0,1.42,0),(0,1.75,.02),(0,2.24,.03)],[.12,.1,.17],mat='cloth',k=.12,sx=1.2,sz=.8)
    s.path('chest',[(0,2.3,-.115),(0,1.95,-.13),(0,1.62,-.105)],[.075,.055,.035],mat='bone',k=.03,sx=.9) # shirt front
    s.path('chest',[(-.055,2.33,-.15),(0,2.325,-.17),(.055,2.33,-.15)],[.026,.012,.026],mat='blood',op=2) # a red bow tie
    for i in range(3): s.add('chest',(0,2.18-.14*i,-.19),(0,2.18-.14*i,-.195),.011,mat='claw',op=2)
    for k in(1,-1): # tails
        s.path('body',[(k*.07,1.45,.08),(k*.1,1.0,.13),(k*.09,.5,.16)],[.09,.075,.02],mat='cloth',k=.07,sz=.5)
    s.both('arm',(.05,2.32,.01),(.23,2.3,0),.09,.07,mat='cloth',k=.08);s.both('arm',(.23,2.3,0),(.33,1.78,.05),.062,.048,mat='cloth',k=.05);s.both('fore',(.33,1.78,.05),(.2,1.42,-.24),.048,.036,mat='cloth',k=.04)
    s.both('hand',(.2,1.42,-.24),(.16,1.36,-.31),.03,.03,mat='bone',k=.03)
    for i in range(4): s.both('hand',(.16+.013*(i-1.5),1.36,-.31),(.1+.012*(i-1.5),1.27-.01*i,-.38),.012,.008,mat='bone',k=.015)
    s.both('leg',(.09,1.45,0),(.11,.78,-.03),.08,.056,mat='cloth',k=.07);s.both('shin',(.11,.78,-.03),(.1,.1,0),.055,.04,mat='cloth',k=.04);s.both('shin',(.1,.045,.04),(.1,.035,-.17),.042,.032,mat='dark',k=.04)
    s.path('neck',[(0,2.26,.02),(0,2.5,0)],[.075,.052],k=.06)
    s.path('head',[(0,2.55,-.02),(0,2.74,-.01),(0,2.92,.01)],[.082,.112,.108],k=.1,sx=.92) # no eyes, no nose
    s.path('head',[(-.075,2.63,-.095),(-.04,2.6,-.125),(.04,2.6,-.125),(.075,2.63,-.095)],[.006,.012,.012,.006],mat='gum',op=1,k=.012)
    for i in range(11): q=(i-5)/5;s.add('head',(q*.06,2.615+.012*q*q,-.112+.02*q*q),(q*.06,2.592+.012*q*q,-.114+.02*q*q),.0055,.004,mat='tooth',op=2)
    s.path('head',[(0,2.95,.03),(-.03,2.96,.06)],[.105,.1],mat='dark',k=.03)
    return s
def dog(s,bone,c,yaw,r,open_=.5,seed=0):
    """One dog's head, pushing out of the rest."""
    a=yaw;f=np.array([math.sin(a),0,-math.cos(a)]);u=np.array([math.cos(a),0,math.sin(a)]);v=np.array([0,1.,0]);C=np.array(c);P=lambda p,q,w:tuple(C+u*p*r+v*q*r+f*w*r)
    s.path(bone,[P(0,-.2,-1.2),P(0,.1,-.2),P(0,.25,.35)],[r*.75,r*.62,r*.55],k=r*.7)
    s.path(bone,[P(0,.22,.6),P(0,.1,1.5)],[r*.36,r*.22],k=r*.3);s.path(bone,[P(0,-.25,.5),P(0,-.35-open_,1.25)],[r*.26,r*.13],k=r*.25)
    for k in(1,-1):
        s.path(bone,[P(k*.42,.55,.1),P(k*.62,1.05,-.15)],[r*.2,r*.04],k=r*.14);s.add(bone,P(k*.3,.42,.62),P(k*.28,.4,.5),r*.13,r*.11,mat='dark',op=1,k=r*.1);s.add(bone,P(k*.29,.4,.5),P(k*.29,.4,.5),r*.075,mat='glow',op=2)
        for i in range(5): w=.75+.16*i;s.add(bone,P(k*.17,.0-.02*i,w),P(k*.15,-.24-.03*(i%2),w+.02),r*.045,r*.008,mat='tooth',op=2);s.add(bone,P(k*.12,-.28-open_*(w-.5),w),P(k*.11,-.08-open_*(w-.5),w),r*.04,r*.007,mat='tooth',op=2)
    s.add(bone,P(0,.17,1.62),P(0,.13,1.66),r*.09,mat='dark',op=2);s.path(bone,[P(0,-.2,.7),P(0,-.32-open_*.6,1.3)],[r*.13,r*.05],mat='gum',k=.01)
def the_kennel():
    s=Body((.016,9,.024,18,.6)); s.bone('body',None,0,1.0,.45).bone('chest','body',0,1.02,-.05).bone('neck','chest',0,1.1,-.4).bone('head','neck',0,1.15,-.62).bone('head2','chest',.3,1.15,-.35).bone('head3','chest',-.32,.95,-.3).bone('head4','body',.24,1.25,.35)
    s.pair('arm','chest',.24,.95,-.3);s.pair('fore',None,.3,.5,-.24,pl='arm');s.pair('leg','body',.22,.95,.5);s.pair('shin',None,.3,.55,.62,pl='leg');s.pair('mid','body',.3,.9,.1);s.pair('midb',None,.44,.48,.12,pl='mid')
    s.path('body',[(0,1.0,.62),(.02,1.05,.25)],[.22,.24],k=.16);s.path('chest',[(.02,1.05,.25),(-.03,1.03,-.1),(0,1.08,-.35)],[.24,.28,.2],k=.16);s.ribs('chest',0,.98,1.02,2,.0,.0,r=.001)
    for i in range(6):
        z=-.25+.11*i
        for k in(1,-1): s.path('chest' if i<4 else 'body',[(k*.29*math.sin(a),1.02+.27*math.cos(a),z+.04*math.sin(a)) for a in np.linspace(.3,2.4,6)],[.017]*6,k=.035)
    dog(s,'head',(0,1.2,-.72),0,.2,.7);dog(s,'head2',(.33,1.18,-.5),.65,.165,.35);dog(s,'head3',(-.36,.98,-.42),-.8,.17,.5);dog(s,'head4',(.24,1.36,.3),1.7,.14,.2);dog(s,'chest',(-.2,1.32,.05),-1.4,.13,.15)
    s.path('neck',[(0,1.08,-.32),(0,1.18,-.6)],[.17,.14],k=.12)
    for b,b2,a,m,e in(('arm','fore',(.2,.98,-.3),(.3,.5,-.24),(.29,.06,-.34)),('mid','midb',(.24,.92,.1),(.44,.48,.12),(.42,.06,.02)),('leg','shin',(.18,.98,.52),(.3,.55,.62),(.27,.06,.5))):
        s.both(b,a,m,.095,.05,k=.08);s.both(b2,m,e,.046,.028,k=.04)
        for i in range(3): s.both(b2,(e[0],.05,e[2]),(e[0]+.04*(i-1),.015,e[2]-.11),.022,.012,k=.02);s.both(b2,(e[0]+.04*(i-1),.02,e[2]-.1),(e[0]+.045*(i-1),.008,e[2]-.15),.009,.002,mat='claw',op=2)
    s.path('body',[(0,1.05,.8),(.05,1.2,1.0),(.02,1.32,1.22)],[.05,.035,.008],k=.05);s.path('body',[(-.1,1.0,.8),(-.2,.9,1.05),(-.22,.7,1.15)],[.045,.03,.006],k=.05)
    for i in range(3): s.path('chest',[(-.3+.02*i,1.12-.1*i,-.2),(-.34,1.0-.1*i,-.1)],[.014,.014],mat='cloth',op=2) # what is left of a collar
    g=np.random.default_rng(4)
    for i in range(34): a=g.uniform(-1.3,1.3);z=g.uniform(-.35,.7);c=(.27*math.sin(a),1.05+.26*math.cos(a),z);s.add('chest' if z<.25 else 'body',c,(c[0]*1.18,c[1]+.05*math.cos(a),z+.09),.012,.002,mat='shell',k=.02)
    return s
def the_understudy():
    s=Body((.006,5,.01,10,.3)); humanoid(s,.92,1.32,1.6,1.7,(.19,1.5,0),(.27,1.17,.03),(.3,.86,-.05),.09,(.1,.5,-.02),(.1,.05,0))
    s.path('chest',[(0,1.0,0),(0,1.14,.01),(0,1.44,.02)],[.118,.12,.155],mat='cloth',k=.12,sx=1.18,sz=.78);s.add('body',(0,.91,0),(0,.96,0),.122,.124,mat='shell',k=.05,sx=1.12,sz=.8);s.path('body',[(.15*math.sin(a),.995,-.105*math.cos(a)) for a in np.linspace(0,6.29,14)],[.014]*14,mat='dark',op=2)
    s.both('arm',(.04,1.5,.01),(.19,1.5,0),.075,.062,mat='cloth',k=.07);s.both('arm',(.19,1.5,0),(.27,1.17,.03),.056,.046,mat='cloth',k=.04);s.both('fore',(.27,1.17,.03),(.3,.86,-.05),.036,.027,k=.03)
    s.hand('hand',.3,.86,-.05,.15,r=.011,n=5,spread=.018,claw='skin')
    s.both('leg',(.085,.9,0),(.1,.5,-.02),.082,.058,mat='shell',k=.07);s.both('shin',(.1,.5,-.02),(.1,.1,0),.056,.045,mat='shell',k=.04);s.both('shin',(.1,.045,.03),(.1,.035,-.14),.042,.034,mat='dark',k=.03)
    s.path('neck',[(0,1.48,.02),(0,1.64,0)],[.06,.05],k=.04)
    s.path('head',[(0,1.64,-.035),(0,1.74,-.01),(0,1.84,.01)],[.074,.1,.102],k=.09)
    # a face done from memory: everything there, nothing quite where it goes
    for k,y,q in((1,1.755,.021),(-1,1.738,.026)): s.add('head',(k*.042,y,-.118),(k*.04,y,-.088),.024,.022,mat='dark',op=1,k=.022);s.add('head',(k*.041,y,-.092),(k*.041,y,-.092),q*.72,mat='glow',op=2)
    s.path('head',[(.006,1.74,-.1),(.012,1.695,-.128)],[.016,.018],k=.03)
    s.path('head',[(-.052,1.655,-.092),(-.02,1.645,-.112),(.03,1.652,-.11),(.062,1.675,-.088)],[.007,.011,.012,.007],mat='gum',op=1,k=.012)
    for i in range(9): q=(i-4)/4;s.add('head',(q*.045+.004,1.66+.01*q,-.1+.014*q*q),(q*.045+.004,1.643+.01*q,-.101+.014*q*q),.0052,.004,mat='tooth',op=2)
    s.path('head',[(0,1.86,.03),(0,1.84,.07)],[.104,.092],mat='bark',k=.03)
    for y in(1.05,1.2,1.35): s.add('chest',(-.004,y,-.125),(.004,y,-.127),.009,mat='bone',op=2)
    for k in(1,-1): s.path('head',[(k*.098,1.76,.0),(k*.104,1.72,.0)],[.02,.014],k=.02) # the ears are on backwards
    for i in range(6): a=.3+i*.42;s.add('neck',(.052*math.sin(a),1.605+.003*(i%2),-.052*math.cos(a)),(.056*math.sin(a),1.625,-.056*math.cos(a)),.005,.005,mat='dark',op=2) # where the head goes on
    return s
def the_widow_machine():
    s=Body((.006,6,.007,20,.4)); s.bone('body',None,0,.9,0).bone('chest','body',0,1.35,.1).bone('neck','chest',0,1.7,.1).bone('head','neck',0,1.95,-.02).bone('gun','chest',0,1.45,-.55)
    s.pair('arm','chest',.5,1.35,-.2);s.pair('fore',None,1.15,1.55,-.45,pl='arm');s.pair('hand',None,1.3,.6,-1.0,pl='fore');s.pair('leg','body',.75,.6,.6);s.pair('shin',None,1.3,.85,.95,pl='leg')
    s.path('body',[(0,.74,1.05),(0,.78,.2),(0,.7,-.95)],[.34,.36,.24],mat='shell',k=.1,sx=2.1) # the hull
    for i in range(4): s.add('body',(-.6+.4*i,.98-.02*(i%2),-.62),(-.45+.4*i,.98,-.6),.05,.05,mat='claw',op=2)
    for k in(1,-1):
        s.path('body',[(k*.82,.62,1.2),(k*.82,.68,0),(k*.82,.55,-1.2)],[.2,.2,.18],mat='claw',k=.06,sx=.7)
        for i in range(7): z=1.05-.35*i;s.add('body',(k*.95,.3,z),(k*1.0,.3,z),.17,.17,mat='claw',k=.03);s.add('body',(k*1.06,.3,z),(k*1.08,.3,z),.06,.05,mat='bone',op=2)
        loop=[(1.22+.24*math.sin(a),.33-.25*math.cos(a)) for a in np.linspace(0,math.pi,6)]+[(-1.24-.24*math.sin(a),.33+.25*math.cos(a)) for a in np.linspace(0,math.pi,6)];loop.append(loop[0])
        for q in(-1,0,1): s.path('body',[(k*(.93+.075*q),y,z) for z,y in loop],[.05]*len(loop),mat='dark',op=2 if q==-1 else 0,k=.03) # the track, all the way round
    s.path('chest',[(0,1.2,.45),(0,1.24,-.2)],[.34,.3],mat='shell',k=.12,sx=1.75)
    s.path('gun',[(0,1.3,-.5),(.03,1.33,-1.3),(.1,1.22,-2.0)],[.1,.07,.06],mat='claw',k=.04);s.add('gun',(.1,1.22,-2.0),(.11,1.2,-2.12),.085,.09,mat='claw',op=2);s.add('gun',(.11,1.2,-2.05),(.12,1.18,-2.2),.045,mat='dark',op=1,k=.01)
    s.path('chest',[(.27*math.sin(q),1.5,.12+.25*math.cos(q)) for q in np.linspace(0,6.28,10)],[.055]*10,mat='claw',k=.02);s.add('chest',(.42,1.56,.42),(.5,1.86,.5),.19,.19,mat='claw',op=2,sz=.2) # the hatch they welded
    # her
    s.path('neck',[(0,1.4,.12),(0,1.62,.1),(0,1.8,.02)],[.2,.13,.075],k=.1);s.ribs('neck',0,1.5,1.72,3,.15,.12,r=.016,z=.08)
    s.path('head',[(0,1.82,-.04),(0,1.98,-.04),(0,2.12,.02)],[.085,.125,.12],k=.09)
    for k in(1,-1): s.add('head',(k*.05,2.0,-.175),(k*.048,1.99,-.12),.04,.034,mat='dark',op=1,k=.04);s.add('head',(k*.048,1.99,-.125),(k*.048,1.99,-.125),.017,mat='glow',op=2)
    s.path('head',[(0,1.88,-.15),(0,1.72,-.12)],[.045,.04],mat='gum',op=1,k=.03)
    for i in range(9): q=(i-4)/4;s.add('head',(q*.04,1.925-.01*q*q,-.14),(q*.038,1.895-.01*q*q,-.145),.0075,.004,mat='tooth',op=2)
    g=np.random.default_rng(8)
    for i in range(18): a=.8+(2*math.pi-1.6)*i/17;x,z=math.sin(a),-math.cos(a);s.path('head',[(.1*x,2.14,.02+.1*z),(.16*x,1.92,.03+.16*z),(.2*x,1.62-.2*g.random(),.05+.2*z)],[.024,.018,.004],mat='dark',k=.03)
    # everyone else who was inside, coming out of the ports
    s.both('arm',(.3,1.3,-.1),(.5,1.35,-.2),.12,.085,k=.08);s.both('arm',(.5,1.35,-.2),(1.15,1.55,-.45),.075,.055,k=.05);s.both('fore',(1.15,1.55,-.45),(1.3,.6,-1.0),.055,.036,k=.04);s.hand('hand',1.3,.6,-1.0,.5,r=.024,spread=.05)
    s.both('leg',(.55,.75,.6),(.75,.62,.6),.1,.08,k=.06);s.both('leg',(.75,.62,.6),(1.3,.85,.95),.07,.05,k=.05);s.both('shin',(1.3,.85,.95),(1.42,.06,1.1),.05,.03,k=.04)
    for i in range(4): s.both('shin',(1.42,.05,1.1),(1.42+.06*(i-1.5),.015,.95),.018,.006,k=.02)
    for k,z in((1,-.95),(-1,-.9),(1,.9)): s.path('body',[(k*.35,.8,z),(k*.42,1.02,z-.22),(k*.36,.92,z-.42)],[.045,.034,.02],k=.03);[s.add('body',(k*.36,.92,z-.42),(k*.36+.03*(j-1),.86,z-.54),.012,.004,k=.01) for j in range(3)]
    return s
def the_quiet():
    s=Body((.008,4,.014,8,.2)); humanoid(s,1.3,1.8,2.2,2.36,(.21,2.05,0),(.34,1.55,.04),(.3,1.02,-.08),.09,(.1,.68,0),(.1,.05,0))
    s.path('chest',[(0,1.3,0),(0,1.62,.02),(0,2.02,.03)],[.12,.1,.15],mat='cloth',k=.12,sx=1.15,sz=.85)
    for i in range(16): # felt, all the way down
        a=2*math.pi*i/16;s.add('body',(.12*math.sin(a),1.5,.11*math.cos(a)),((.24+.035*(i%2))*math.sin(a),.015,(.22+.035*(i%2))*math.cos(a)),.06,.05,mat='cloth',k=.12)
    s.add('body',(0,1.4,0),(0,.12,0),.14,.2,mat='cloth',k=.14)
    s.both('arm',(.04,2.05,.02),(.21,2.05,0),.085,.066,mat='cloth',k=.08);s.both('arm',(.21,2.05,0),(.34,1.55,.04),.06,.046,mat='cloth',k=.05);s.both('fore',(.34,1.55,.04),(.3,1.02,-.08),.044,.03,mat='cloth',k=.04);s.hand('hand',.3,1.02,-.08,.36,r=.014,n=4,spread=.026,mat='bone')
    s.path('neck',[(0,2.0,.03),(0,2.26,0)],[.075,.05],k=.05)
    s.path('head',[(0,2.3,-.02),(0,2.5,0),(0,2.72,.01)],[.085,.125,.1],mat='bone',k=.1)
    for k in(1,-1): # ears sewn flat, eyes shut the same way
        for j in range(4): s.add('head',(k*.098,2.42+.035*j,-.04),(k*.112,2.435+.035*j,.03),.0055,.0055,mat='dark',op=2)
        s.path('head',[(k*.03,2.52,-.118),(k*.075,2.525,-.098)],[.006,.006],mat='dark',op=1,k=.008)
        for j in range(4): x=.034+.012*j;s.add('head',(k*x,2.535,-.12+.012*j),(k*x,2.505,-.121+.012*j),.0035,.0035,mat='dark',op=2)
    s.path('head',[(-.045,2.375,-.092),(0,2.37,-.106),(.045,2.375,-.092)],[.007,.008,.007],mat='gum',op=1,k=.01)
    for i in range(7): x=-.04+.0133*i;s.add('head',(x+.005,2.395,-.104),(x-.005,2.35,-.104),.004,.004,mat='dark',op=2)
    s.path('head',[(0,2.76,.02),(0,2.66,.1),(0,2.3,.13)],[.1,.105,.12],mat='cloth',k=.05,sx=1.15);s.path('head',[(-.13,2.5,.05),(0,2.8,.0),(.13,2.5,.05)],[.03,.03,.03],mat='cloth',k=.06)
    return s
def the_steeple():
    """Fifteen blocks of somebody who has been carrying the church for a very long time. The bell is where the heart was."""
    s=Body((.012,5,.016,11,.4)); humanoid(s,1.55,2.05,2.62,2.70,(.44,2.42,.02),(.66,1.62,.06),(.62,.78,-.10),.17,(.22,.82,-.06),(.20,.06,.02))
    s.bone('bell','chest',0,2.18,-.02)
    # a back bent under the weight, and a chest that is mostly open
    s.path('chest',[(0,1.55,.04),(0,1.9,.14),(0,2.3,.2),(0,2.55,.10)],[.13,.10,.12,.15],k=.14)
    s.path('body',[(-.17,1.55,0),(0,1.6,.03),(.17,1.55,0)],[.11,.13,.11],k=.12)
    for i in range(6):
        y=1.86+.115*i;w=.31-.05*abs(i-2.6)*.5
        for k in(1,-1): s.path('chest',[(k*w*math.sin(q),y-.10*math.sin(q),.17-.36*(1-math.cos(q))*.62) for q in np.linspace(.15,2.45,7)],[.034,.032,.03,.028,.026,.022,.014],mat='bone',k=.035)
    # the bell, on what is left of its rope
    s.path('bell',[(0,2.42,0),(0,2.24,-.02)],[.012,.03],mat='shell',op=2);s.path('bell',[(0,2.23,-.02),(0,2.14,-.02),(0,2.0,-.02),(0,1.93,-.02)],[.05,.085,.115,.15],mat='shell',op=2)
    s.add('bell',(0,1.90,-.02),(0,1.955,-.02),.115,.09,mat='dark',op=1,k=.01);s.path('bell',[(0,2.0,-.02),(0,1.86,-.02)],[.012,.03],mat='gum',op=2)
    # what it carries: the roof of a tower grown into its shoulders, and a few boards of the rest
    for i in range(4):
        q=math.pi/4+i*math.pi/2;x,z=.27*math.sin(q),.25+.24*math.cos(q); s.add('chest',(x,2.35,z),(x*.94,3.02,z*.96+.01),.035,.032,mat='bark',op=2)
        s.add('chest',(x*1.22,3.0,.25+(z-.25)*1.22),(0,3.72,.27),.05,.02,mat='shell',k=.05)
    s.add('chest',(0,3.05,.25),(0,3.62,.27),.27,.03,mat='shell',k=.06);s.path('chest',[(0,3.68,.27),(.02,3.98,.29)],[.016,.012],mat='claw',op=2);s.path('chest',[(-.08,3.86,.28),(.12,3.84,.29)],[.013,.011],mat='claw',op=2)
    for k,y,l in((1,2.5,.5),(-1,2.62,.42),(1,2.8,.3),(-1,2.38,.36)): s.add('chest',(k*.2,y,.3),(k*(.2+l),y-.16,.38),.028,.022,mat='bark',op=2)
    # a head that has had to grow forward to see past it
    s.path('neck',[(0,2.5,.08),(0,2.62,-.12),(0,2.66,-.3)],[.13,.085,.09],k=.08)
    s.path('head',[(0,2.68,-.3),(0,2.74,-.42),(0,2.62,-.55)],[.125,.135,.09],k=.10)
    for k in(1,-1): s.add('head',(k*.062,2.77,-.545),(k*.055,2.75,-.47),.036,.03,mat='dark',op=1,k=.03);s.add('head',(k*.056,2.752,-.478),(k*.056,2.752,-.478),.017,mat='glow',op=2)
    s.path('head',[(-.06,2.585,-.60),(0,2.56,-.63),(.06,2.585,-.60)],[.02,.034,.02],mat='gum',op=1,k=.03);s.ring('head',(0,2.575,-.61),.062,.034,15,.034,.007,seed=8)
    for k in(1,-1): s.path('head',[(k*.09,2.8,-.36),(k*.13,2.45,-.33),(k*.11,2.05,-.36)],[.02,.013,.004],mat='cloth',k=.03)
    # arms that reach the ground when it bends
    s.both('arm',(.08,2.5,.08),(.44,2.42,.02),.15,.115,k=.12);s.both('arm',(.44,2.42,.02),(.66,1.62,.06),.10,.068,k=.07);s.both('fore',(.66,1.62,.06),(.62,.78,-.10),.075,.045,k=.05);s.hand('hand',.62,.78,-.10,.46,r=.032,spread=.05)
    s.both('leg',(.17,1.55,0),(.22,.82,-.06),.12,.075,k=.10);s.both('shin',(.22,.82,-.06),(.20,.08,.03),.08,.05,k=.05);s.path('shin_l',[(.20,.07,.06),(.21,.035,-.18)],[.055,.035],k=.05);s.path('shin_r',[(-.20,.07,.06),(-.21,.035,-.18)],[.055,.035],k=.05)
    g=np.random.default_rng(12)
    for i in range(12): q=g.uniform(-1.3,1.3);y=g.uniform(1.45,1.62); s.path('body',[(.17*math.sin(q),y,-.13*math.cos(q)),(.21*math.sin(q),y-g.uniform(.25,.55),-.17*math.cos(q))],[.03,.008],mat='cloth',k=.05)
    return s
def the_ditcher():
    """No legs worth the name. It pulls itself along on two arms like excavators, and what it pulls itself through is walls."""
    s=Body((.016,5,.02,10,.5)); s.bone('body',None,0,.72,.75).bone('chest','body',0,.95,.15).bone('neck','chest',0,1.12,-.35).bone('head','neck',0,1.08,-.62).bone('jaw','head',0,1.0,-.62)
    s.pair('arm','chest',.5,1.12,-.12);s.pair('fore',None,1.02,1.28,-.30,pl='arm');s.pair('hand',None,1.0,.30,-.72,pl='fore');s.pair('leg','body',.2,.62,.95);s.pair('shin',None,.34,.34,1.35,pl='leg')
    s.path('chest',[(0,1.05,-.32),(0,1.1,0),(0,.95,.35)],[.30,.36,.28],k=.24,sx=1.2)
    s.path('body',[(0,.95,.35),(0,.72,.8),(0,.42,1.25)],[.28,.24,.15],k=.20,sx=1.1)
    # the back is open from end to end: that is the only soft thing about it
    for i in range(11):
        z=-.22+.135*i;y=1.47-.055*max(0,i-2)-.012*max(0,i-5)**1.6; b='chest' if i<5 else 'body'
        s.add(b,(0,y-.06,z),(0,y+.06,z+.05),.05,.012,mat='bone',k=.03)
        for k in(1,-1): s.path(b,[(k*.05,y-.03,z),(k*.20,y-.05,z+.02),(k*.31,y-.20,z+.03)],[.028,.026,.012],mat='bone',k=.03)
        if i<10: s.add(b,(0,y-.0,z+.067),(0,y-.05,z+.067),.055,.06,mat='gum',k=.05)
    # shoulders like a yoke
    s.both('arm',(.12,1.18,-.12),(.5,1.14,-.12),.26,.24,k=.18);s.both('arm',(.5,1.12,-.12),(1.02,1.28,-.30),.20,.15,k=.09);s.both('fore',(1.02,1.28,-.30),(1.03,.72,-.55),.155,.14,k=.06);s.both('fore',(1.03,.72,-.55),(1.0,.28,-.72),.14,.12,k=.06)
    for t,k in(('l',1),('r',-1)): # hands that have become shovels
        s.path('hand_'+t,[(k*1.0,.30,-.70),(k*.98,.14,-.95)],[.15,.13],k=.08,sx=1.5,sz=.7)
        for i in range(4): o=(i-1.5)*.115; s.add('hand_'+t,(k*(.98+o),.13,-.98),(k*(.97+o*1.25),.03,-1.32),.055,.02,mat='claw',op=2)
        for i in range(5): z=-.38-.06*i;s.add('fore_'+t,(k*1.15,1.0-.14*i,z),(k*1.30,1.04-.14*i,z+.05),.035,.006,mat='bone',k=.03)
        s.path('leg_'+t,[(k*.14,.62,.9),(k*.34,.36,1.32)],[.11,.06],k=.08);s.path('shin_'+t,[(k*.34,.34,1.35),(k*.30,.07,1.72)],[.055,.03],k=.04)
    s.path('neck',[(0,1.14,-.28),(0,1.12,-.55)],[.22,.17],k=.12)
    s.path('head',[(0,1.14,-.56),(0,1.20,-.74),(0,1.10,-.92)],[.19,.18,.11],k=.13,sx=1.1)
    for k in(1,-1):
        for x,y,z,r in((.095,1.235,-.89,.036),(.155,1.19,-.80,.026)): s.add('head',(k*x,y,z),(k*x*.9,y-.01,z+.07),r,r*.8,mat='dark',op=1,k=.03);s.add('head',(k*x*.9,y-.008,z+.05),(k*x*.9,y-.008,z+.05),r*.5,mat='glow',op=2)
    s.path('jaw',[(0,.98,-.58),(0,.90,-.80),(0,.93,-1.0)],[.15,.14,.10],k=.08,sx=1.2)
    s.add('head',(0,1.02,-1.02),(0,1.02,-.70),.085,.09,mat='gum',op=1,k=.03,sx=1.5)
    for i in range(9): q=(i-4)/4; s.add('jaw',(q*.13,.97,-1.05+.10*q*q),(q*.125,1.06,-1.07+.10*q*q),.018,.004,mat='tooth',op=2);s.add('head',(q*.12,1.075,-1.0+.10*q*q),(q*.115,.985,-1.03+.10*q*q),.016,.004,mat='tooth',op=2)
    g=np.random.default_rng(3)
    for i in range(16): # posts and wire it has been through
        k=g.choice((1,-1));x=g.uniform(.12,.42)*k;z=g.uniform(-.25,.9);y=1.32-.2*max(0,z)-.35*abs(x); s.add('chest' if z<.35 else 'body',(x,y,z),(x*1.35+g.uniform(-.1,.1),y+g.uniform(.12,.34),z+g.uniform(-.1,.2)),.016,.012,mat='bark',op=2)
    return s
SPEC=dict(the_steeple=(the_steeple,4.35,dict(skin=(150,138,122),bone=(172,162,140),shell=(58,62,60),bark=(66,52,38),cloth=(60,54,46),claw=(40,38,36),gum=(88,16,20),glow=(255,255,255))),
 the_ditcher=(the_ditcher,4.6,dict(skin=(128,112,98),bone=(168,154,128),bark=(70,54,38),gum=(124,22,26),claw=(62,58,54),glow=(255,255,255))),
 the_stitcher=(the_stitcher,1.06,dict(skin=(176,160,140),cloth=(84,70,58),bone=(188,184,176),blood=(98,20,20),gum=(80,14,18),glow=(255,255,255))),
 the_mourner=(the_mourner,1.05,dict(skin=(170,166,160),cloth=(30,28,32),bone=(128,124,122),gum=(66,12,16),glow=(255,255,255))),
 the_usher=(the_usher,1.0,dict(skin=(196,186,172),cloth=(24,20,26),bone=(206,200,188),blood=(120,14,20),gum=(70,10,14),glow=(255,255,255))),
 the_kennel=(the_kennel,1.18,dict(skin=(122,88,74),shell=(40,30,24),cloth=(110,24,20),gum=(120,20,26),glow=(255,255,255))),
 the_understudy=(the_understudy,1.0,dict(skin=(206,164,138),cloth=(70,92,120),shell=(52,50,62),bark=(54,36,24),bone=(220,214,200),gum=(110,34,36),glow=(255,255,255))),
 the_widow_machine=(the_widow_machine,1.15,dict(skin=(166,150,136),shell=(74,78,52),claw=(44,42,38),bone=(120,104,84),gum=(80,12,16),glow=(255,255,255))),
 the_quiet=(the_quiet,1.0,dict(skin=(190,184,176),cloth=(66,64,70),bone=(210,206,198),gum=(60,20,24),glow=(255,255,255))),
 pale_witness=(pale_witness,1.05,dict(skin=(205,196,182),cloth=(142,134,118),blood=(96,14,16),gum=(74,10,14),glow=(255,60,40))),
 hollow_swarm=(hollow_swarm,1.0,dict(shell=(52,46,28),bone=(112,100,66),gum=(66,18,16),glow=(255,190,60),claw=(24,18,12))),
 the_remnant=(the_remnant,1.0,dict(skin=(58,54,58),cloth=(36,34,40),bone=(120,112,108),glow=(235,235,255),gum=(70,48,50))),
 skybound=(skybound,2.05,dict(bark=(58,60,46),cloth=(54,72,40),glow=(214,255,170),claw=(30,28,22))),
 daystar=(daystar,1.08,dict(ember=(24,18,16),bone=(244,236,212),glow=(255,206,110))),
 the_maw=(the_maw,1.12,dict(skin=(150,112,102),bone=(176,158,134),gum=(116,16,22),glow=(255,240,200))),
 the_choir=(the_choir,1.12,dict(skin=(146,122,108),gum=(98,18,22),glow=(255,244,214))),
 the_tenant=(the_tenant,1.08,dict(skin=(168,160,142),bone=(150,142,124),blood=(78,20,20),gum=(82,10,14),glow=(255,255,255))))
BASE=dict(skin=(180,170,160),cloth=(90,88,84),blood=(110,16,18),dark=(7,5,6),tooth=(206,190,150),claw=(34,26,22),glow=(255,255,255),bone=(190,176,150),bark=(60,56,44),gum=(96,16,20),shell=(60,54,34),ember=(26,20,18))
def bake(name):
    """Paints twice: soaked, and a clean version for the 'less gore' setting."""
    fn,scale,pal=SPEC[name];s=fn();P=np.array(s.p,float);D=s.D;pal={**BASE,**pal}
    a=np.minimum(P[:,0:3],P[:,3:6]).min(0)-.3;b=np.maximum(P[:,0:3],P[:,3:6]).max(0)+.3
    h=max(.0085,((b-a).prod()/16e6)**(1/3)); solid=P[:,10]!=1; P[solid,6:8]=np.maximum(P[solid,6:8],h*.95)
    n=np.ceil((b-a)/h).astype(int);g=grid(a,h,n,P,D);V,F,_,_=marching_cubes(g,0);V=V*h+a
    import trimesh
    m=trimesh.Trimesh(V,F,process=False);cc=trimesh.graph.connected_components(m.face_adjacency,nodes=np.arange(len(F)),min_len=30);big_=max(map(len,cc));F=F[np.concatenate([q for q in cc if len(q)>30])];m=trimesh.Trimesh(V,F,process=True);m.remove_unreferenced_vertices()
    target=11000 if scale>3 else 6000;V,F=fast_simplification.simplify(m.vertices.astype(np.float32),m.faces.astype(np.int32),target_count=target,agg=4)
    m=trimesh.Trimesh(V,F,process=True);
    if m.volume<0: m.invert()
    at=xatlas.Atlas();at.add_mesh(m.vertices.astype(np.float32),m.faces.astype(np.uint32));po=xatlas.PackOptions();po.resolution=TEX;po.padding=2;co=xatlas.ChartOptions();co.max_cost=8;at.generate(co,po);vm,F,UV=at[0];V=np.asarray(m.vertices)[vm]
    N=np.asarray(m.vertex_normals)[vm]
    # painting
    pos=np.zeros((TEX,TEX,3));nor=np.zeros((TEX,TEX,3));own=np.zeros((TEX,TEX),bool);raster_uv(UV*TEX,F.astype(np.int64),V,N,pos,nor,own)
    X=pos[own];M,G,AO=probe(X,nor[own]/np.linalg.norm(nor[own],axis=1,keepdims=True).clip(1e-9),P,D,.0035,.035)
    col=np.array([pal[k] for k in MATS],float)[M]; big,mid,fine=fbm(X,2.2,4),fbm(X,9,4),fbm(X,42,3)
    is_=lambda *k:np.isin(M,[MI[q] for q in k])[:,None]
    f=1+.16*big+.13*mid+.13*fine
    looks={}
    for gore in(1,0):
      looks[gore]=paint(name,pal,X,M,G,AO,col*f[:,None],big,mid,fine,is_,gore)
    c,gl=looks[1];clean=looks[0][0]
    tex=np.zeros((TEX,TEX,4));tex[own]=np.c_[c.clip(0,255),np.full(len(c),255)];tame=np.zeros((TEX,TEX,4));tame[own]=np.c_[clean.clip(0,255),np.full(len(c),255)];glow=np.zeros((TEX,TEX,4));glow[own]=gl
    tex=bleed(tex,own,pal);tame=bleed(tame,own,pal)
    B={q[0]:i for i,q in enumerate(s.bones)};W=weights(V,P,np.array([B[q] for q in s.b]),len(B),s)
    return dict(V=V*scale,N=N,UV=UV,F=F,W=W,bones=[(n,-1 if p is None else B[p],tuple(np.array(v)*scale)) for n,p,v in s.bones],tex=tex.clip(0,255).astype(np.uint8),clean=tame.clip(0,255).astype(np.uint8),glow=glow.clip(0,255).astype(np.uint8))
def paint(name,pal,X,M,G,AO,c,big,mid,fine,is_,gore):
    flesh=is_('skin','bone','gum')
    vein=np.exp(-(fbm(X+.13*np.stack([mid,big,mid],1)*.3,7,2)/.045)**2)[:,None]; sore=np.clip(fbm(X+5,3.4,4)*2.2-.35,0,1)[:,None]*(1 if gore else .25)
    if name!='daystar': c=np.where(is_('skin'),c*(1-.42*vein*np.array([.55,.9,.6]))*(1-sore*np.array([.12,.52,.5])),c)
    stain=np.clip(fbm(X+11,2.7,5)*2-(.4 if gore else .75),0,1)[:,None]*(1 if gore else .3)
    if name=='the_understudy': stain=stain*np.clip((X[:,1:2]-1.2)*5,0,1)
    c=np.where(is_('cloth'),c*(1-stain*np.array([.35,.8,.82])),c)
    if name in('pale_witness','the_tenant','the_maw','the_choir','the_stitcher'): c=np.where(is_('bone','skin'),c*(1-.6*stain*np.array([.4,1,1])),c)
    if gore and name not in('daystar','skybound','the_mourner','the_usher','the_understudy','the_quiet'):
        soft=is_('skin','cloth','bone','shell')
        # open wounds: raw edge, wet dark middle, and what runs out of them
        q=fbm(X*np.array([1,.62,1])+21,4.3,3);wound=np.clip((q-.36)*7,0,1)[:,None];edge=np.exp(-((q-.36)/.045)**2)[:,None];fib=(.75+.35*np.sin(X[:,1]*260+fine*5))[:,None]
        c=np.where(soft,c*(1-wound)+wound*np.array((104,14,16))*fib,c);c=np.where(soft,c*(1-.75*edge)+.75*edge*np.array((176,62,52)),c)
        run=(fbm(X*np.array([1,.07,1])+4,15,2)>.33)&(fbm(X+31,1.9,2)>-.12);c=np.where(soft&run[:,None],c*.35+np.array((86,5,8))*.75,c)
        low=np.clip(1.1-X[:,1:2]/.45,0,1)*(fbm(X+9,6,3)>-.15)[:,None];c=np.where(soft|is_('claw'),c*(1-.8*low)+low*.8*np.array((82,6,9)),c)
    c=np.where(is_('claw','tooth'),c*(1-(.5*np.clip(fbm(X+2,9,2)*2+.4,0,1)[:,None]*np.array((.45,1,1)) if gore else 0)),c)
    gr=np.clip(1-X[:,1:2]/(X[:,1].max()*.3),0,1); c*=1-.45*gr
    if name in('skybound',): c=np.where(is_('bark'),c*(1+.45*np.sign(fbm(X*np.array([1,.13,1]),24,2))[:,None]*.5)+np.clip(fbm(X+3,3,3)*2-.3,0,1)[:,None]*np.array([6,26,4]),c)
    c=np.where(is_('tooth'),c*np.clip(1.05-.5*np.clip(fine+mid,0,1),.4,1)[:,None],c)
    lamb=.72+.28*np.clip(G@np.array([.25,.85,-.46]),-.4,1)
    c*=(AO**1.05*.88+.12)[:,None]*(lamb*1.12)[:,None]; c=np.where(is_('gum','dark'),c*.9,c)
    gl=np.zeros((len(X),4)); gm=is_('glow')[:,0]; c[gm]=np.array((7,6,8.))+np.clip(G[gm]@np.array([.3,.8,-.52])-.9,0,1)[:,None]*260 # wet black eyes, never lit
    if name=='daystar':
        cr=np.exp(-(fbm(X,5.5,3)/.05)**2)*(M==MI['ember'])*np.clip(.65+big,0,1); gl[:,:3]=np.where((cr>.12)[:,None],np.array((255,140,50)),gl[:,:3]);gl[:,3]=np.maximum(gl[:,3],cr*235*(cr>.12));c=c*(1-cr[:,None])+cr[:,None]*np.array((255,150,60))
        w=(M==MI['bone']);gl[w]=np.c_[c[w].clip(0,255),np.full(w.sum(),110)]
    return c,gl
@njit(cache=True)
def raster_uv(U,F,V,N,pos,nor,own):
    H=own.shape[0]
    for f in F:
        a,b,c=U[f[0]],U[f[1]],U[f[2]];d=(b[0]-a[0])*(c[1]-a[1])-(c[0]-a[0])*(b[1]-a[1])
        if abs(d)<1e-12: continue
        for y in range(max(0,int(min(a[1],b[1],c[1])-1)),min(H-1,int(max(a[1],b[1],c[1])+1))+1):
            for x in range(max(0,int(min(a[0],b[0],c[0])-1)),min(H-1,int(max(a[0],b[0],c[0])+1))+1):
                px,py=x+.5,y+.5;v=((px-a[0])*(c[1]-a[1])-(c[0]-a[0])*(py-a[1]))/d;w=((b[0]-a[0])*(py-a[1])-(px-a[0])*(b[1]-a[1]))/d;u=1-v-w;e=-.0001
                if u<e or v<e or w<e:
                    if own[y,x] or u<-.6 or v<-.6 or w<-.6: continue
                    u,v,w=max(u,0.),max(v,0.),max(w,0.);t=u+v+w;u/=t;v/=t;w/=t
                    if pos[y,x,0]!=0: continue
                    pos[y,x]=u*V[f[0]]+v*V[f[1]]+w*V[f[2]];nor[y,x]=u*N[f[0]]+v*N[f[1]]+w*N[f[2]]
                    continue
                own[y,x]=True;pos[y,x]=u*V[f[0]]+v*V[f[1]]+w*V[f[2]];nor[y,x]=u*N[f[0]]+v*N[f[1]]+w*N[f[2]]
def bleed(t,own,pal):
    from scipy.ndimage import distance_transform_edt
    i=distance_transform_edt(~own,return_distances=False,return_indices=True);return t[i[0],i[1]]
def weights(V,P,pb,nb,s):
    d=np.full((len(V),nb),1e3)
    for q,b in zip(P,pb):
        if q[10]==1: continue
        a,e=q[:3],q[3:6];L=((e-a)**2).sum();t=np.clip(((V-a)@(e-a))/L,0,1) if L>1e-12 else np.zeros(len(V));D=np.linalg.norm(V-a-t[:,None]*(e-a),axis=1)-(q[6]+t*(q[7]-q[6]));d[:,b]=np.minimum(d[:,b],D)
    near=d.min(1,keepdims=True);w=np.exp(-(d-near)/.022)
    # only blend a bone with its own neighbours, so an arm never drags the ribs
    B={q[0]:i for i,q in enumerate(s.bones)};adj=np.eye(nb,dtype=bool)
    for n,p,_ in s.bones:
        if p: adj[B[n],B[p]]=adj[B[p],B[n]]=True
    w*=adj[d.argmin(1)]; o=np.argsort(-w,1)[:,:4]; ww=np.take_along_axis(w,o,1);ww/=ww.sum(1,keepdims=True); return o.astype(np.uint8),ww
def write(name,m):
    for d in('meshes','textures/entity'): os.makedirs(A+d,exist_ok=True)
    o,w=m['W'];q=np.floor(w*255).astype(int);q[:,0]+=255-q.sum(1)
    with open(A+f'meshes/{name}.bin','wb') as f:
        f.write(struct.pack('>iii',len(m['bones']),len(m['V']),len(m['F'])))
        for n,p,v in m['bones']: e=n.encode();f.write(struct.pack('>H',len(e))+e+struct.pack('>ifff',p,*v))
        f.write(np.concatenate([m['V'],m['N'],m['UV']],1).astype('>f4').tobytes());f.write(o.tobytes());f.write(q.astype(np.uint8).tobytes());f.write(m['F'].astype('>i4').tobytes())
        ga=m['glow'][...,3]>0;u=(m['UV'][m['F']]*TEX);lo=np.clip(np.floor(u.min(1)),0,TEX-1).astype(int);hi=np.clip(np.ceil(u.max(1)),0,TEX).astype(int)
        f.write(np.array([ga[a[1]:b[1]+1,a[0]:b[0]+1].any() for a,b in zip(lo,hi)],np.uint8).tobytes()) # which triangles the glow pass needs
    os.makedirs(ROOT+'/models',exist_ok=True)
    with open(ROOT+f'/models/{name}.obj','w') as f: # for Blockbench or Blender
        for v in m['V']: f.write('v %.4f %.4f %.4f\n'%tuple(v))
        for v in m['UV']: f.write('vt %.5f %.5f\n'%(v[0],1-v[1]))
        for t in m['F']+1: f.write('f %d/%d %d/%d %d/%d\n'%(t[0],t[0],t[1],t[1],t[2],t[2]))
    Image.fromarray(m['tex']).convert('RGB').save(A+f'textures/entity/{name}.png');Image.fromarray(m['clean']).convert('RGB').save(A+f'textures/entity/{name}_clean.png');Image.fromarray(m['glow']).save(A+f'textures/entity/{name}_glow.png')
    for q in('','_clean','_glow'): json.dump({"texture":{"blur":True}},open(A+f'textures/entity/{name}{q}.png.mcmeta','w'))
@njit(cache=True)
def draw(S,Z,F,UV,T,G,L,img,zb):
    H,W=zb.shape
    for f in F:
        a,b,c=S[f[0]],S[f[1]],S[f[2]];d=(b[0]-a[0])*(c[1]-a[1])-(c[0]-a[0])*(b[1]-a[1])
        if abs(d)<1e-9: continue
        for y in range(max(0,int(min(a[1],b[1],c[1]))),min(H-1,int(max(a[1],b[1],c[1]))+1)+1):
            for x in range(max(0,int(min(a[0],b[0],c[0]))),min(W-1,int(max(a[0],b[0],c[0]))+1)+1):
                v=((x-a[0])*(c[1]-a[1])-(c[0]-a[0])*(y-a[1]))/d;w=((b[0]-a[0])*(y-a[1])-(x-a[0])*(b[1]-a[1]))/d;u=1-v-w
                if u<0 or v<0 or w<0: continue
                z=u*Z[f[0]]+v*Z[f[1]]+w*Z[f[2]]
                if z>=zb[y,x]: continue
                zb[y,x]=z;p=u*UV[f[0]]+v*UV[f[1]]+w*UV[f[2]];i=min(T.shape[0]-1,int(p[1]*T.shape[0]));j=min(T.shape[0]-1,int(p[0]*T.shape[0]));l=u*L[f[0]]+v*L[f[1]]+w*L[f[2]];g=G[i,j,3]/255.
                for k in range(3): img[y,x,k]=min(255.,T[i,j,k]*l*(1-g)+G[i,j,k]*g)
def view(m,yaw,S,W,H,cy=None,z=1.):
    a=math.radians(yaw);c,s=math.cos(a),math.sin(a);V=m['V'];x=V[:,0]*c+V[:,2]*s;zz=-V[:,0]*s+V[:,2]*c;N=m['N'];nz=-N[:,0]*s+N[:,2]*c;nx=N[:,0]*c+N[:,2]*s
    img=np.zeros((H,W,3))+np.array((58,62,70.));zb=np.full((H,W),1e9);L=.62+.5*np.clip(-nz*.65+N[:,1]*.5+nx*.35,0,1)
    top=H-18 if cy is None else H/2+cy*S; draw(np.c_[W/2+x*S,top-V[:,1]*S],zz,m['F'].astype(np.int64),m['UV'].astype(float),m['tex'].astype(float),m['glow'].astype(float),L,img,zb);return img
if __name__=='__main__':
    names=sys.argv[2:] or list(SPEC);R=[]
    for n in names:
        m=bake(n);write(n,m);V=m['V'];h=V[:,1].max();print(n,'verts',len(V),'tris',len(m['F']),'size',np.round(np.ptp(V,axis=0),2),'low',round(V[:,1].min(),2),flush=True)
        w=max(np.ptp(V[:,0]),np.ptp(V[:,2]));S=min(560/h,370/w);hb=[b for b in m['bones'] if b[0]=='head'][0][2]
        img=np.vstack([view(m,0,S,380,600),view(m,38,S,380,600)]) if len(sys.argv)>1 else None
        z=view(m,18,430/ (1.15 if n!='the_choir' else 1.4),380,380,cy=hb[1]+.12);R.append(np.vstack([img,z]))
    Image.fromarray(np.hstack(R).clip(0,255).astype(np.uint8)).save(sys.argv[1])
