"""Paints the dream-world blocks, blood, remains and wall writing, and writes their block states and models."""
import numpy as np,json,os
from PIL import Image,ImageDraw,ImageFont
from scipy.ndimage import gaussian_filter
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','src/main/resources/assets/doctor_nowhere/')
for d in('textures/block','textures/gui','blockstates','models/block'): os.makedirs(R+d,exist_ok=True)
g=np.random.default_rng(77)
def nz(n,s,m=1): x=gaussian_filter(g.normal(0,1,(n,n*m)),s,mode='wrap');return x/abs(x).max()
def save(n,rgb,a=None):
    rgb=np.clip(rgb,0,255);o=np.dstack([rgb,np.full(rgb.shape[:2],255.) if a is None else a]).astype(np.uint8);Image.fromarray(o).save(R+f'textures/block/{n}.png')
def J(p,o): json.dump(o,open(R+p+'.json','w'),indent=1)
def cube(n): J('models/block/'+n,{"parent":"minecraft:block/cube_all","textures":{"all":f"doctor_nowhere:block/{n}"}});J('blockstates/'+n,{"variants":{"":{"model":f"doctor_nowhere:block/{n}"}}})
N=32;Y,X=np.mgrid[0:N,0:N];C=lambda *c:np.ones((N,N,1))*np.array(c,float)
# faded yellow wallpaper: soft stripes with little chevrons
w=C(196,180,104)*(1+.05*nz(N,.7)[...,None]+.07*nz(N,5)[...,None]);w[:,(X[0]%16)<2]*=.88;ch=((X%16-8)%16+abs((Y%8)-4))%16==4;w[ch]*=.84;save('dream_wallpaper',w)
c=C(150,132,82)*(1+.18*nz(N,.5)[...,None]+.1*nz(N,3)[...,None]);save('dream_carpet',c)
t=C(206,200,178)*(1+.03*nz(N,.6)[...,None]);t[(X%16==0)|(Y%16==0)]*=.72
for _ in range(60): t[g.integers(N),g.integers(N)]*=.8
save('dream_ceiling',t)
l=C(255,252,232);l[(X<2)|(X>29)|(Y<2)|(Y>29)]=(170,166,148);l[(Y%8==0)&(X>1)&(X<30)]*=.94;save('dream_lamp',l);l=C(112,110,98);l[(X<2)|(X>29)|(Y<2)|(Y>29)]=(84,82,72);save('dream_lamp_off',l)
t=C(214,232,230)*(1+.02*nz(N,.8)[...,None]);q=((X//8)*7+(Y//8)*13)%5;t*=(1-.035*q)[...,None];t[(X%8==0)|(Y%8==0)]=(168,196,196);save('dream_tile',t)
n=nz(64,7)*.6+nz(64,3)*.35;k=np.clip((n+.05)*3.2,0,1)[...,None];sk=np.ones((64,64,1))*np.array((142,196,240.));save('dream_sky',sk*(1-k)+np.array((252,250,246))*k)
gr=C(92,168,72)*(1+.17*nz(N,.5)[...,None]);save('dream_turf',gr)
f=C(128,34,34)*(1+.35*nz(N,3)[...,None]+.12*nz(N,.7)[...,None]);v=np.exp(-(nz(N,2.4)/.07)**2)[...,None];f=f*(1-v*.55)+np.array((214,120,104))*v*.5;save('flesh',f)
f2=f.copy();rr=np.hypot(X-15.5,Y-15.5);lid=rr<11;f2[lid]=(60,8,10);eye=np.hypot(X-15.5,(Y-15.5)*1.35)<9.5;f2[eye]=np.array((226,214,196))*(1-.02*rr[eye][:,None]);f2[eye&(nz(N,1.3)>.42)]=(190,60,56);f2[rr<4.6]=(92,120,96);f2[rr<2.4]=(8,8,8);f2[13,13]=(255,255,255);save('flesh_eye',f2)
d=C(20,18,24);z=np.clip(1-abs(X-15.5)/15.5,0,1)[...,None];d=np.array((255,250,226))*(.55+.45*z)*(1+.03*nz(N,2)[...,None]);save('way_out',d)
for n in('dream_wallpaper','dream_carpet','dream_ceiling','dream_lamp','dream_lamp_off','dream_tile','dream_sky','dream_turf','flesh','flesh_eye','way_out'): cube(n)
# ---- blood: thick dark middle, brighter rim, wet highlights
M=64
# lights that look lit, whatever the room is doing
for n in('dream_lamp','way_out'): J('models/block/'+n,{"parent":"minecraft:block/block","textures":{"particle":f"doctor_nowhere:block/{n}","all":f"doctor_nowhere:block/{n}"},"elements":[{"from":[0,0,0],"to":[16,16,16],"shade":False,"light_emission":15,"faces":{f:{"texture":"#all","cullface":f} for f in('up','down','north','south','east','west')}}]})
def blood(mask,seed=0):
    h=gaussian_filter(mask.astype(float),2.2);c=np.array((74,4,8.))*np.ones((M,M,1));c=c+np.array((78,8,8.))*np.clip(1-h*1.25,0,1)[...,None];s=nz(M,1.2);c=c*(1+.18*s[...,None]);c[(h>.75)&(nz(M,1.6)>.5)]=(168,44,44);return c,mask*255.
y,x=np.mgrid[0:M,0:M]
def drops(m,k,cx=32,cy=32,sp=26):
    for _ in range(k):
        a=g.uniform(0,6.28);d=abs(g.normal(0,sp*.6))+6;r=max(.7,3.2-d*.07+g.uniform(-.6,1));m|=np.hypot(x-cx-d*np.cos(a),y-cy-d*np.sin(a))<r
def pool(i):
    if i<2: m=np.hypot(x-32,y-32)<(19+6*i)+13*nz(M,6);drops(m,26)
    elif i==2: # dragged
        m=abs(y-32-4*np.sin(x/11))<7+5*nz(M,3);m&=nz(M,1.1,1)>-.28+.0*x;m|=(abs(y-32+6*np.sin(x/9))<1.6);drops(m,10)
    else: m=np.zeros((M,M),bool);drops(m,60,sp=30);m|=np.hypot(x-30,y-34)<6+4*nz(M,4)
    return m
def hand(cx,cy,s,fl,sm):
    m=np.hypot((x-cx)/1.05,y-cy)<7.2*s
    for i,(o,l) in enumerate(((-6,11),(-2.4,14.5),(1.6,14),(5.4,11.5))):
        for t in np.linspace(0,1,22): m|=np.hypot(x-(cx+(o+o*.45*t)*s*fl),y-(cy-(5+l*t)*s))<2.05*s
    for t in np.linspace(0,1,16): m|=np.hypot(x-(cx+(5+8*t)*s*fl),y-(cy+(2-6*t)*s))<2.2*s
    m&=nz(M,1.1)>-.42
    if sm:
        for o in(-6,-2,2,6):
            L=int(g.integers(8,60-cy if cy<50 else 9));m|=(abs(x-cx-o*s)<1.2)&(y>cy)&(y<cy+L)&(g.random((M,M))>.18)
    return m
FT='/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
def words(lines):
    im=Image.new('L',(M,M));dr=ImageDraw.Draw(im);h=52//len(lines)
    for i,s in enumerate(lines):
        z=h
        while dr.textlength(s,font=ImageFont.truetype(FT,z))>58: z-=1
        ft=ImageFont.truetype(FT,z);dr.text((32+g.integers(-2,3),4+i*h+h/2),s,fill=255,font=ft,anchor='mm')
    a=np.array(im)/255.;a=gaussian_filter(a,.6)+.22*nz(M,1.3);m=a>.45
    for _ in range(7):
        q=np.argwhere(m)
        if len(q): j=q[g.integers(len(q))];m|=(abs(x-j[1])<1.1)&(y>=j[0])&(y<j[0]+g.integers(6,24))
    return m
for i in range(4): save(f'blood_{i}',*blood(pool(i)))
W=[hand(32,34,1.15,1,True),hand(20,40,.8,-1,True)|hand(45,24,.85,1,False),(lambda m:(drops(m,55,sp=26),m)[1])(np.hypot(x-32,y-22)<9+7*nz(M,4)),None,words(["IT IS","STILL","ME"]),words(["YOU","DIED","HERE"]),words(["NOT","AWAKE"]),words(["DONT","LET IT","IN"])]
m=np.zeros((M,M),bool)
for i in range(9): cx=g.integers(4,60);m|=(abs(x-cx)<g.uniform(1,3.4))&(y<g.integers(14,62))
m|=y<6+5*nz(M,4);W[3]=m
for i,m in enumerate(W): save(f'blood_wall_{i}',*blood(m))
def plane(tex,f): return {"textures":{"particle":tex,"t":tex},"elements":[f]}
for i in range(4): J(f'models/block/blood_{i}',plane(f"doctor_nowhere:block/blood_{i}",{"from":[0,.25,0],"to":[16,.25,16],"shade":False,"faces":{"up":{"uv":[0,0,16,16],"texture":"#t"},"down":{"uv":[0,16,16,0],"texture":"#t"}}}))
J('blockstates/blood',{"variants":{f"variant={i}":[{"model":f"doctor_nowhere:block/blood_{i}","y":r} for r in(0,90,180,270)] for i in range(4)}})
for i in range(8): J(f'models/block/blood_wall_{i}',plane(f"doctor_nowhere:block/blood_wall_{i}",{"from":[0,0,15.75],"to":[16,16,15.75],"shade":False,"faces":{"north":{"uv":[0,0,16,16],"texture":"#t"},"south":{"uv":[16,0,0,16],"texture":"#t"}}}))
J('blockstates/blood_wall',{"variants":{f"facing={f},variant={i}":{"model":f"doctor_nowhere:block/blood_wall_{i}","y":r} for i in range(8) for f,r in(('north',0),('east',90),('south',180),('west',270))}})
# ---- remains: lumps, ribs and long bones on a pool of blood
b=C(206,192,160)*(1+.1*nz(N,.8)[...,None]);b*=(1-.5*np.clip(nz(N,4)*1.6,0,1)[...,None]*np.array((.3,1,1)));save('bone_wet',b)
def box(a,b,t,rot=None):
    e={"from":[round(float(v),2) for v in a],"to":[round(float(v),2) for v in b],"faces":{k:{"uv":[0,0,min(16,max(1,round(abs(p)))),min(16,max(1,round(abs(q))))],"texture":t} for k,p,q in(('up',b[0]-a[0],b[2]-a[2]),('down',b[0]-a[0],b[2]-a[2]),('north',b[0]-a[0],b[1]-a[1]),('south',b[0]-a[0],b[1]-a[1]),('east',b[2]-a[2],b[1]-a[1]),('west',b[2]-a[2],b[1]-a[1]))}}
    if rot: e["rotation"]={"origin":[8,1,8],"axis":rot[0],"angle":rot[1]}
    return e
for v in range(3):
    E=[{"from":[0,.2,0],"to":[16,.2,16],"shade":False,"faces":{"up":{"uv":[0,0,16,16],"texture":"#b"}}}]
    for _ in range((7,4,9)[v]): a=g.uniform(2,10,2);s=g.uniform(2,5.2,2);h=g.uniform(.9,3.4);E.append(box((a[0],.2,a[1]),(a[0]+s[0],h,a[1]+s[1]),"#f",('y',float(g.choice([-45,-22.5,0,22.5,45])))))
    if v!=2:
        for i in range(5): z=3.2+i*2.1;E+=[box((4,.6,z),(4.7,5.2-.5*abs(i-2),z+.7),"#n"),box((11.3,.6,z),(12,5.2-.5*abs(i-2),z+.7),"#n"),box((4,5-.5*abs(i-2),z),(7,5.7-.5*abs(i-2),z+.7),"#n"),box((9,5-.5*abs(i-2),z),(12,5.7-.5*abs(i-2),z+.7),"#n")]
    for _ in range(4): a=g.uniform(1,9,2);E.append(box((a[0],.3,a[1]),(a[0]+g.uniform(4,6.5),1.2,a[1]+.9),"#n",('y',float(g.choice([-45,-22.5,22.5,45])))))
    J(f'models/block/remains_{v}',{"textures":{"particle":"doctor_nowhere:block/flesh","b":f"doctor_nowhere:block/blood_{v}","f":"doctor_nowhere:block/flesh","n":"doctor_nowhere:block/bone_wet"},"elements":E})
J('blockstates/remains',{"variants":{f"variant={i}":[{"model":f"doctor_nowhere:block/remains_{min(i,2)}","y":r} for r in(0,90,180,270)] for i in range(4)}})
# ---- blood on the lens
H,Wd=180,320;yy,xx=np.mgrid[0:H,0:Wd];e=np.minimum(np.minimum(xx,Wd-1-xx)/46,np.minimum(yy,H-1-yy)/30.)
def nn(s): q=gaussian_filter(g.normal(0,1,(H,Wd)),s);return q/abs(q).max()
a=np.clip(1.1-e+.75*nn(7)+.35*nn(2.5),0,1);a=np.where(a>.42,np.clip((a-.36)*1.9,0,1),0)
for _ in range(34): cx,cy,r=g.integers(Wd),g.integers(H),g.uniform(1,7)**1;q=np.hypot(xx-cx,yy-cy)<r+1.2*nn(3);a[q]=np.maximum(a[q],.8)
for _ in range(16): cx=g.integers(Wd);L=g.integers(20,95);q=(abs(xx-cx)<g.uniform(.8,2.6))&(yy<L);a[q]=np.maximum(a[q],.78)
c=np.array((96,3,6.))*(1+.35*nn(4)[...,None])+np.array((70,6,6))*np.clip(1-a*1.3,0,1)[...,None]
Image.fromarray(np.dstack([c.clip(0,255),a*255]).astype(np.uint8)).save(R+'textures/gui/blood.png')
