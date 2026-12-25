"""The models of the railway track: eight heights of the bed, straight and across. python3 tools/track.py"""
import json,os,math
import numpy as np
from PIL import Image
R=os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),'src/main/resources/assets/doctor_nowhere')
G=.42*16
def box(a,b,tex,rot=None,uv=None):
    f={}
    w,h,l=b[0]-a[0],b[1]-a[1],b[2]-a[2]
    def clip(x,y):return [0,0,round(min(16,x),3),round(min(16,y),3)]
    for n,(x,y) in dict(up=(w,l),north=(w,h),south=(w,h),east=(l,h),west=(l,h)).items(): f[n]={"uv":clip(x,y),"texture":tex}
    if uv: f['up']['uv']=uv
    e={"from":[round(v,3) for v in a],"to":[round(v,3) for v in b],"faces":f,"shade":True}
    if rot: e["rotation"]=rot
    return e
def model(r,diag):
    h=r*2;E=[]
    cx,cz,l=(4,12,16*math.sqrt(.5)) if diag else (8,8,16)
    rot={"origin":[cx,0,cz],"axis":"y","angle":45} if diag else None
    z0,z1=cz-l/2,cz+l/2;d=.06 if diag else 0
    top=h+1.2+d
    # stones: the middle, and the shoulders a little lower
    E.append(box((cx-8,0,z0),(cx+8,top,z1),'#stones',rot,[0,0,16,l]))
    if h>0 or not diag or True:
        s=max(.35,top-1.1)
        E.append(box((cx-13.5,0,z0),(cx-8,s,z1),'#stones',rot,[0,0,5.5,l]));E.append(box((cx+8,0,z0),(cx+13.5,s,z1),'#stones',rot,[10.5,0,16,l]))
    for i,z in enumerate((z0+l*.25,z0+l*.75) if not diag else (z0+l*.25,z0+l*.75)):
        w=1.7 if not diag else 1.45
        E.append(box((cx-11,h+.4,z-w),(cx-.0,h+2.7,z+w),'#wood',rot,[i*4,0,i*4+3.4,11]));E.append(box((cx,h+.4,z-w),(cx+11,h+2.7,z+w),'#wood',rot,[i*4+8,0,i*4+11.4,11]))
        for f in (E[-1],E[-2]): f['faces']['up']['rotation']=90
    for k in(-1,1):
        x=cx+k*G
        E.append(box((x-1.1,h+2.7,z0),(x+1.1,h+3.0,z1),'#rail',rot,[0,0,4,16]))  # the foot
        E.append(box((x-.28,h+3.0,z0),(x+.28,h+4.7,z1),'#rail',rot,[5,0,6,16]))  # the web
        E.append(box((x-.55,h+4.6,z0),(x+.55,h+5.5,z1),'#rail',rot,[8,0,11,16])) # the head
    return {"ambientocclusion":False,"textures":{"particle":"minecraft:block/gravel","stones":"minecraft:block/gravel","wood":"minecraft:block/dark_oak_log","rail":"doctor_nowhere:block/rail_steel"},"elements":E}
def main():
    os.makedirs(R+'/models/block',exist_ok=True)
    for r in range(8):
        for d,n in((False,'track'),(True,'track_across')): json.dump(model(r,d),open(f'{R}/models/block/{n}_{r}.json','w'),separators=(',',':'))
    V={}
    for r in range(8):
        for s,(n,y) in dict(ns=('track',0),ew=('track',90),sw=('track_across',0),nw=('track_across',90),ne=('track_across',180),se=('track_across',270)).items():
            v={"model":f"doctor_nowhere:block/{n}_{r}"}
            if y: v["y"]=y
            V[f"rise={r},shape={s}"]=v
    json.dump({"variants":V},open(R+'/blockstates/track.json','w'),separators=(',',':'))
    g=np.random.default_rng(5);im=np.zeros((16,16,3))
    im[:,:4]=(92,66,50);im[:,4:8]=(78,62,54);im[:,8:12]=(158,160,166);im[:,12:]=(100,72,54)
    im+=g.normal(0,7,(16,16,1));im[:,9]+=22;im[g.integers(0,16,14),g.integers(0,8,14)]*=.75
    Image.fromarray(im.clip(0,255).astype('uint8')).save(R+'/textures/block/rail_steel.png')
    # the thing in the hand
    t=Image.new('RGBA',(16,16));p=t.load()
    for i in range(4):
        for x in range(2,14):
            for y in(3+i*3,4+i*3): p[x,y]=(74-6*(y%2),52-4*(y%2),34,255)
    for y in range(1,15):
        for x,c in((4,(120,122,128)),(5,(176,178,184)),(10,(120,122,128)),(11,(176,178,184))): p[x,y]=(*c,255)
    t.save(R+'/textures/item/track.png')
    json.dump({"parent":"minecraft:item/generated","textures":{"layer0":"doctor_nowhere:item/track"}},open(R+'/models/item/track.json','w'))
    json.dump({"model":{"type":"minecraft:model","model":"doctor_nowhere:item/track"}},open(R+'/items/track.json','w'))
main()
