"""Single source of truth for the five creatures.
Emits: Java model geometry, 128x128 textures, editable .bbmodel files and a preview sheet.
Space: 1 unit = 1/16 block, x centred on 0, y up from the ground, front = -z (same as Blockbench)."""
import numpy as np, json, base64, io, uuid, sys, os
from PIL import Image
ROOT=os.path.abspath(os.path.join(os.path.dirname(__file__),'..')); T=128
# part: name,parent,pivot(x,y,z),rot(deg x,y,z),[boxes (x0,y0,z0,x1,y1,z1,style)]
def limb(n,side,parent,px,py,pz,w,l1,l2,s1,s2,rot=(0,0,0),rot2=(0,0,0),fing=0,fs='claw'):
    x=side*px; h=w/2
    a=[(f'{n}',parent,(x,py,pz),rot,[(x-h,py-l1,pz-h,x+h,py,pz+h,s1)])]
    y=py-l1; b=[(x-h,y-l2,pz-h,x+h,y,pz+h,s2)]
    for i in range(fing): b.append((x-h+i*(w/max(1,fing)) ,y-l2-fing-1+(i%2),pz-h,x-h+i*(w/max(1,fing))+1,y-l2,pz-h+1,fs))
    return a+[(f'{n}_lower',n,(x,y,pz),rot2,b)]
E={}
E['pale_witness']=dict(scale=(1.45,1.55,1.45),parts=[
 ('body',None,(0,18,0),(3,0,0),[(-3,17,-2,3,29,2,'linen')]),
 ('shroud','body',(0,18,0),(-3,0,0),[(-4,3,-3,4,18,3,'hem')]),
 ('neck','body',(0,29,0),(0,0,0),[(-1,29,-1,1,33,1,'skin')]),
 ('head','neck',(0,33,0),(0,0,0),[(-2,33,-2,2,41,2,'blank')]),
 *limb('left_arm',1,'body',4,28,0,2,12,12,'linen','stain',(0,0,2),(-6,0,0),2,'red'),
 *limb('right_arm',-1,'body',4,28,0,2,12,12,'linen','stain',(0,0,-2),(-6,0,0),2,'red'),
 *limb('left_leg',1,None,1.6,18,0,2,9,9,'skin','skin'),*limb('right_leg',-1,None,1.6,18,0,2,9,9,'skin','skin')])
def bug(n,s,z,yaw,l1,l2):
    return [(n,'thorax',(s*2,12,z),(0,yaw*s,s*32),[((2 if s>0 else -2-l1),11.5,z-.5,(2+l1 if s>0 else -2),12.5,z+.5,'chitin')]),
            (n+'_lower',n,(s*(2+l1),12,z),(0,0,-s*82),[((2+l1 if s>0 else -2-l1-l2),11.5,z-.5,(2+l1+l2 if s>0 else -2-l1),12.5,z+.5,'chitinlight')])]
E['hollow_swarm']=dict(scale=(1.5,1.5,1.5),parts=[
 ('thorax',None,(0,12,0),(-18,0,0),[(-2,9,-3,2,14,2,'chitin'),(-3,13,-2,3,15,2,'chitinlight')]),
 ('abdomen','thorax',(0,12,2),(28,0,0),[(-3,9,2,3,15,8,'holes'),(-2,10,8,2,14,12,'holes')]),
 ('neck','thorax',(0,13,-3),(20,0,0),[(-1,12,-6,1,14,-3,'chitin')]),
 ('head','neck',(0,13,-6),(0,0,0),[(-2,11,-9,2,15,-6,'hollow')]),
 ('mandible_left','head',(1,11.5,-9),(0,0,0),[(1,10,-11,2,11,-8,'claw')]),
 ('mandible_right','head',(-1,11.5,-9),(0,0,0),[(-2,10,-11,-1,11,-8,'claw')]),
 ('left_antenna','head',(1,15,-8),(-35,0,14),[(.5,15,-8.5,1.5,24,-7.5,'chitinlight')]),
 ('right_antenna','head',(-1,15,-8),(-35,0,-14),[(-1.5,15,-8.5,-.5,24,-7.5,'chitinlight')]),
 *bug('left_front_leg',1,-2,28,8,15),*bug('right_front_leg',-1,-2,28,8,15),
 *bug('left_mid_leg',1,0,0,8,15),*bug('right_mid_leg',-1,0,0,8,15),
 *bug('left_rear_leg',1,2,-30,9,16),*bug('right_rear_leg',-1,2,-30,9,16)])
E['the_remnant']=dict(scale=(1.12,1.16,1.12),parts=[
 ('body',None,(0,11,0),(8,0,0),[(-4,10,-2,4,22,2,'ash'),(-4.5,9,-2.5,4.5,13,2.5,'ashrag')]),
 ('head','body',(0,22,0),(14,0,0),[(-3,22,-3,3,29,3,'gone')]),
 *limb('left_arm',1,'body',5.5,21,0,3,7,8,'ash','fade',(0,0,1),(-10,0,0)),
 *limb('right_arm',-1,'body',5.5,21,0,3,7,8,'ash','fade',(0,0,-1),(-10,0,0)),
 *limb('left_leg',1,None,2,11,0,3,6,5,'ash','fade'),*limb('right_leg',-1,None,2,11,0,3,6,5,'ash','fade')])
def twig(n,s,x,z,r): return (n,'head',(s*x,44,z),(r,0,s*24),[(s*x-.5,43,z-.5,s*x+.5,53,z+.5,'bark')])
E['skybound']=dict(scale=(2.3,2.55,2.3),parts=[
 ('body',None,(0,24,0),(5,0,0),[(-2,23,-2,2,37,2,'bark'),(-3,31,-2.5,3,36,2.5,'moss')]),
 ('neck','body',(0,37,0),(10,0,0),[(-1,36,-1,1,41,1,'bark')]),
 ('head','neck',(0,41,0),(-12,0,0),[(-2,40,-2,2,45,2,'knot')]),
 twig('twig_left',1,1,0,-8),twig('twig_right',-1,1,0,-8),twig('twig_back_left',1,1,1.4,-30),twig('twig_back_right',-1,1,1.4,-30),
 *limb('left_arm',1,'body',4,35,0,2,15,14,'bark','bark',(0,0,3),(-5,0,0),2,'bark'),
 *limb('right_arm',-1,'body',4,35,0,2,15,14,'bark','bark',(0,0,-3),(-5,0,0),2,'bark'),
 *limb('left_leg',1,None,1.5,24,0,2,12,12,'bark','moss'),*limb('right_leg',-1,None,1.5,24,0,2,12,12,'bark','moss')])
E['daystar']=dict(scale=(1.35,1.5,1.35),parts=[
 ('body',None,(0,14,0),(0,0,0),[(-2,14,-1.5,2,26,1.5,'char'),(-3,22,-1,3,26,1,'char')]),
 ('neck','body',(0,26,0),(0,0,0),[(-.5,26,-.5,.5,30,.5,'char')]),
 ('head','neck',(0,30,0),(0,0,0),[(-2,29.5,-2,2,35.5,2,'white')]),
 *limb('left_arm',1,'body',3.5,25.5,0,1,11,10,'char','ember',(0,0,14),(0,0,-6),1,'glow'),
 *limb('right_arm',-1,'body',3.5,25.5,0,1,11,10,'char','ember',(0,0,-14),(0,0,6),1,'glow'),
 *limb('left_leg',1,None,1.3,14,0,1,7,7,'char','ember'),*limb('right_leg',-1,None,1.3,14,0,1,7,7,'char','ember')])
rng=np.random.default_rng(7)
PAL=dict(linen=(150,146,136),hem=(136,130,120),stain=(150,142,130),coat=(38,36,42),skin=(214,210,198),blank=(226,223,212),red=(104,16,22),chitin=(48,50,32),chitinlight=(122,112,60),holes=(70,70,42),hollow=(58,58,36),claw=(26,22,16),
 ash=(50,48,54),ashrag=(82,78,80),fade=(30,29,34),gone=(92,86,84),bark=(34,42,32),moss=(66,82,54),knot=(44,50,38),char=(24,20,18),ember=(46,32,24),glow=(238,214,150),white=(250,240,206))
def paint(style,w,h,face):
    w=max(1,int(np.ceil(w)));h=max(1,int(np.ceil(h))); c=np.array(PAL[style],float)
    n=rng.normal(0,1,(h,w,1)); coarse=np.kron(rng.normal(0,1,(h//3+1,w//2+1)),np.ones((3,2)))[:h,:w,None]
    img=c*(1+.07*n+.09*coarse); a=np.full((h,w),255.)
    Y,X=np.mgrid[0:h,0:w]; v=Y/max(1,h-1)
    def px(x,y,col):
        if 0<=x<w and 0<=y<h: img[y,x]=col
    if style in('coat','char','ember','ash'): img*=(1-.25*v)[...,None]
    if style=='coat':
        for x in range(w):
            if rng.random()<.35: img[:,x]*=.8
    if style in('linen','hem','stain'):
        for x in range(w):
            if rng.random()<.4: img[:,x]*=.82
    if style=='hem':
        img*=(1-.45*v**2)[...,None]; a=255*(rng.random((h,w))>np.clip((v-.72)*2.6,0,1))
    if style=='stain':
        m=rng.random((h,w))<np.clip(v*1.35-.25,0,1); img[m]=np.array(PAL['red'])*(.8+.4*rng.random((m.sum(),1)))
    if style=='red': img*=(1-.5*v)[...,None]
    if style=='bark':
        for x in range(w):
            img[:,x]*=rng.choice([.65,.9,1.15])
        for _ in range(h//5): px(rng.integers(w),rng.integers(h),np.array((92,104,78)))
    if style=='moss': img[rng.random((h,w))<.25]=np.array((30,38,28))
    if style=='chitin' or style=='chitinlight': img[(X+Y)%4==0]*=.7
    if style=='holes':
        for _ in range(max(1,w*h//11)):
            x,y=rng.integers(w),rng.integers(h); px(x,y,np.array((8,7,5))); px(x+1,y,np.array((20,18,12)))
    if style=='blank':
        img*=(1-.14*v)[...,None]
        if face=='front': # skin pressed inward where a face should be
            for x,y,k in((0,2,.80),(1,2,.70),(w-2,2,.70),(w-1,2,.80),(0,3,.88),(w-1,3,.88),(1,5,.84),(2,5,.84),(1,6,.9)): 
                if x<w and y<h: img[y,x]*=k
            for y in range(h): px(1+(y//3)%2,y,np.array((112,30,32) if y%2 else (150,120,112)))  # stitched seam
    if style=='hollow' and face=='front':
        img[1:h,1:w-1]=np.array((6,6,4)); px(0,1,np.array((196,180,96))); px(w-1,1,np.array((196,180,96)))
    if style=='gone' and face=='front':
        img[:]=img*.55
        for y in range(1,h-1):
            for x in range(1,w-1): img[y,x]=np.array((9,8,11))*(1+rng.random())
        px(1,3,np.array((150,140,134)))
    if style=='knot' and face=='front':
        for x,y in((0,1),(3,1),(1,3),(2,3),(1,4),(2,4)): px(x,y,np.array((6,8,6)))
        px(0,1,np.array((176,188,150)));px(3,2,np.array((176,188,150)))
    if style=='white':
        img[:]=np.array((255,248,222))
        if face=='front':
            for x in range(w): px(x,h//2,np.array((20,14,10)))
            px(0,h//2+1,np.array((190,150,84)));px(w-1,h//2+1,np.array((190,150,84)))
    if style=='ember': img[rng.random((h,w))<.12]=np.array((196,112,44))
    if style in('fade',): a=255*(rng.random((h,w))>.75*v**1.4)
    if style=='ashrag': a=255*(rng.random((h,w))>.6*v)
    if style in('coat','skin','ash') : 
        for _ in range(w*h//60): px(rng.integers(w),rng.integers(h),np.array((70,14,16)))
    return np.dstack([np.clip(img,0,255),a]).astype(np.uint8)
def build(name,d):
    tex=np.zeros((T,T,4),np.uint8); boxes=[]
    for p in d['parts']:
        for b in p[4]: boxes.append((p,b))
    order=sorted(boxes,key=lambda q:-(np.ceil(q[1][5]-q[1][2])+np.ceil(q[1][4]-q[1][1])))
    x=y=row=0; uv={}
    for p,b in order:
        w,h,dd=[int(np.ceil(b[i+3]-b[i])) for i in range(3)]; W=2*(w+dd);H=h+dd
        if x+W>T: x=0;y+=row;row=0
        assert y+H<=T,name
        uv[id(b)]=(x,y,w,h,dd); s=b[6]
        def put(ox,oy,ww,hh,f):
            if ww and hh: tex[y+oy:y+oy+hh,x+ox:x+ox+ww]=paint(s,ww,hh,f)
        put(dd,0,w,dd,'top');put(dd+w,0,w,dd,'bottom');put(0,dd,dd,h,'right');put(dd,dd,w,h,'front');put(dd+w,dd,dd,h,'left');put(2*dd+w,dd,w,h,'back')
        x+=W;row=max(row,H)
    return tex,uv
def R(r):
    a,b,c=np.radians(r); cx,sx,cy,sy,cz,sz=np.cos(a),np.sin(a),np.cos(b),np.sin(b),np.cos(c),np.sin(c)
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
def world(d):
    M={}
    for n,par,pv,rot,_ in d['parts']:
        pm=M.get(par,np.eye(4)); t=np.eye(4);t[:3,3]=pv; r=np.eye(4);r[:3,:3]=R(rot); ti=np.eye(4);ti[:3,3]=-np.array(pv,float)
        M[n]=pm@t@r@ti
    return M
def render(d,tex,uv,yaw,S,W,H):
    M=world(d);img=np.zeros((H,W,3))+np.array((74,80,86)); zb=np.full((H,W),1e9); V=R((0,yaw,0)); P=R((-8,0,0))@V; sc=np.array(d['scale'])
    for n,par,pv,rot,bs in d['parts']:
        for b in bs:
            u,v,w,h,dd=uv[id(b)]; x0,y0,z0,x1,y1,z1=b[:6]
            # viewed from front (-z): texture left = entity's right... x0 side
            F=[((x0,y1,z0),(x1,y1,z0),(x0,y0,z0),u+dd,v+dd,w,h,(0,0,-1)),((x1,y1,z1),(x0,y1,z1),(x1,y0,z1),u+2*dd+w,v+dd,w,h,(0,0,1)),
               ((x0,y1,z1),(x0,y1,z0),(x0,y0,z1),u,v+dd,dd,h,(-1,0,0)),((x1,y1,z0),(x1,y1,z1),(x1,y0,z0),u+dd+w,v+dd,dd,h,(1,0,0)),
               ((x0,y1,z1),(x1,y1,z1),(x0,y1,z0),u+dd,v,w,dd,(0,1,0))]
            for A,B,C,tu,tv,tw,th,nn in F:
                Q=[(P@((M[n]@np.array([*q,1.]))[:3]*sc)) for q in(A,B,C)]; a,e1,e2=Q[0],Q[1]-Q[0],Q[2]-Q[0]
                N=P@(M[n][:3,:3]@np.array(nn,float)); 
                if N[2]>=0: continue
                sh=.62+.38*max(0,(-N[2]*.7+N[1]*.5+N[0]*.2)); k=int(max(np.linalg.norm(e1),np.linalg.norm(e2))*S*1.6)+2
                g=(np.arange(k)+.5)/k; U,VV=np.meshgrid(g,g); p=a+U[...,None]*e1+VV[...,None]*e2
                sx=(W/2+p[...,0]*S).astype(int);sy=(H-24-p[...,1]*S).astype(int); ok=(sx>=0)&(sx<W)&(sy>=0)&(sy<H)
                t=tex[np.clip(tv+(VV*th).astype(int),0,T-1),np.clip(tu+(U*tw).astype(int),0,T-1)]
                ok&=t[...,3]>20
                for X,Y,Z,c in zip(sx[ok],sy[ok],p[...,2][ok],t[ok]):
                    if Z<zb[Y,X]: zb[Y,X]=Z; img[Y,X]=c[:3]*sh
    return img.clip(0,255).astype(np.uint8)
def ground(d):
    M=world(d); lo=min((M[n]@np.array([x,y,z,1.]))[1] for n,_,_,_,bs in d['parts'] for b in bs for x in(b[0],b[3]) for y in(b[1],b[4]) for z in(b[2],b[5]))
    d['parts']=[(n,p,(v[0],v[1]-lo,v[2]),r,[(b[0],b[1]-lo,b[2],b[3],b[4]-lo,b[5],b[6]) for b in bs]) for n,p,v,r,bs in d['parts']]
    return lo
def jf(v): return f'{float(v):.3f}'.rstrip('0').rstrip('.')+'F'
java=['package com.doctornowhere.client.model;','','import net.minecraft.client.model.*;','',
'/** GENERATED by tools/gen_models.py - edit the generator, not this file. */','public final class CreatureGeometry {','\tprivate CreatureGeometry() {}','']
sheet=[]
os.makedirs(ROOT+'/src/main/resources/assets/doctor_nowhere/textures/entity',exist_ok=True)
for name,d in E.items():
    if name=='hollow_swarm': print('swarm lowered by',ground(d))
    tex,uv=build(name,d); Image.fromarray(tex).save(f'{ROOT}/src/main/resources/assets/doctor_nowhere/textures/entity/{name}.png')
    java+=[f'\tpublic static TexturedModelData {name}() {{','\t\tModelData data = new ModelData();','\t\tModelPartData root = data.getRoot();']
    piv={None:(0,24.,0)}
    bio=io.BytesIO();Image.fromarray(tex).save(bio,'PNG'); els=[];grp={}
    for n,par,pv,rot,bs in d['parts']:
        s='ModelPartBuilder.create()'
        # bb(y up) -> model(y down): y'=24-y. x is mirrored by the renderer, so x'=-x keeps left/right honest.
        P0=(-pv[0],24-pv[1],pv[2])
        for b in bs:
            u,v,w,h,dd=uv[id(b)]
            s+=f'.uv({u}, {v}).cuboid({jf(-b[3]-P0[0])}, {jf(24-b[4]-P0[1])}, {jf(b[2]-P0[2])}, {jf(b[3]-b[0])}, {jf(b[4]-b[1])}, {jf(b[5]-b[2])})'
            e=dict(name=n,box_uv=True,**{'from':[b[0]+0,b[1],b[2]],'to':[b[3],b[4],b[5]]},origin=list(pv),uv_offset=[u,v],type='cube',uuid=str(uuid.uuid5(uuid.NAMESPACE_DNS,f'{name}{n}{b}')),color=0,autouv=0)
            els.append(e); grp.setdefault(n,[]).append(e['uuid'])
        q=piv[par]; o=(P0[0]-(q[0] if par else 0),P0[1]-(q[1] if par else 0),P0[2]-(q[2] if par else 0)); piv[n]=P0
        r=np.radians((-rot[0]*-1,-rot[1],rot[2]))  # x'=-x,y'=-y: rotation about z keeps sign, x/y flip
        r=np.radians((-rot[0],-rot[1],rot[2]))
        java.append(f'\t\tModelPartData {n} = {par or "root"}.addChild("{n}", {s}, ModelTransform.of({", ".join(jf(k) for k in (*o,*r))}));')
    java+=[f'\t\treturn TexturedModelData.of(data, {T}, {T});','\t}','']
    G={n:dict(name=n,origin=list(pv),rotation=list(rot),uuid=str(uuid.uuid5(uuid.NAMESPACE_URL,name+n)),export=True,isOpen=True,visibility=True,children=list(grp[n])) for n,par,pv,rot,_ in d['parts']}
    out=[]
    for n,par,*_ in d['parts']: (G[par]['children'] if par else out).append(G[n])
    json.dump(dict(meta=dict(format_version='4.10',model_format='modded_entity',box_uv=True),name=name,resolution=dict(width=T,height=T),elements=els,outliner=out,textures=[dict(name=name+'.png',id='0',uuid=str(uuid.uuid5(uuid.NAMESPACE_URL,name)),source='data:image/png;base64,'+base64.b64encode(bio.getvalue()).decode())]),open(f'{ROOT}/blockbench/{name}.bbmodel','w'))
    if len(sys.argv)>1: sheet.append(np.vstack([render(d,tex,uv,180+0,4.0 if name!='skybound' else 3.4,300,520)*0+render(d,tex,uv,0,4.0 if name!='skybound' else 3.4,300,520),render(d,tex,uv,38,4.0 if name!='skybound' else 3.4,300,520)]))
java.append('}'); p=ROOT+'/src/client/java/com/doctornowhere/client/model'; os.makedirs(p,exist_ok=True)
open(p+'/CreatureGeometry.java','w').write('\n'.join(java)+'\n')
open(ROOT+'/tools/scales.json','w').write(json.dumps({k:v['scale'] for k,v in E.items()}))
if sheet: Image.fromarray(np.hstack(sheet)).save(sys.argv[1])
