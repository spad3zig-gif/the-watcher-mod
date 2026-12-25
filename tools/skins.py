"""Second coat for the monsters, on the shapes and the layout they already have: twice the resolution, relief of skin, cloth, bone and bark, and light
baked by Blender. skins.py out <dir>  ->  tools/skins_blender.py  ->  skins.py in <dir>. The same for vehicles with machines-out and machines-in."""
import sys,os,struct,json,numpy as np
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))); import sculpt as S
from PIL import Image
TEX=1024; A=S.A; MI=S.MI
def mesh(p):
    b=open(p,'rb').read(); nb,nv,nf=struct.unpack('>iii',b[:12]); o=12
    for _ in range(nb): k=struct.unpack('>H',b[o:o+2])[0]; o+=2+k+16
    a=np.frombuffer(b,'>f4',nv*8,o).reshape(nv,8).astype(float); o+=nv*32+nv*8; F=np.frombuffer(b,'>i4',nf*3,o).reshape(nf,3).astype(np.int64); return a[:,:3],a[:,3:6],a[:,6:8],F
def cells(X,f,seed=0.):      # distance to the nearest of many scattered points: pores, scales, pits
    Q=X*f; i=np.floor(Q); d=np.full(len(X),9.); e=d.copy()
    for a in (-1,0,1):
        for b in (-1,0,1):
            for c in (-1,0,1):
                j=i+np.array([a,b,c]); h=np.sin(j@np.array([[127.1,269.5,113.5],[311.7,183.3,271.9],[74.7,246.1,124.6]])+seed)*43758.5453; p=j+(h-np.floor(h)); r=((Q-p)**2).sum(1); n=r<d; e=np.where(n,d,np.minimum(e,r)); d=np.where(n,r,d)
    return np.sqrt(d),np.sqrt(e)
def ridge(X,f,o,sc=(1,1,1),seed=0): return 1-np.abs(S.fbm(X*np.array(sc,float)+seed,f,o))*2.6
def height(X,M,name):
    """How far each point stands out, in the units of the model."""
    big,mid=S.fbm(X,2.2,4),S.fbm(X,9,4); W=X+.10*np.stack([mid,S.fbm(X+7,9,3),big],1); is_=lambda *k:np.isin(M,[MI[q] for q in k]); h=np.zeros(len(X))
    s=is_('skin','gum')
    if s.any():
        x=W[s]; d,_=cells(X[s],150); wr=np.clip(ridge(x,13,3,(1,3.4,1)),0,1)**2.2; fine=np.clip(ridge(X[s],55,2,(1,1.7,1),3),0,1)**2; v=np.exp(-(S.fbm(X[s]+.13*np.stack([mid[s],big[s],mid[s]],1)*.3,7,2)/.05)**2); h[s]=.0042*wr+.0016*fine-.0013*np.clip(.42-d,0,1)/.42+.0036*v+.0012*S.fbm(X[s],24,3)
    s=is_('cloth')
    if s.any(): x=X[s]; h[s]=.0011*(np.sin(x[:,1]*520+np.sin(x[:,0]*37)*.6)*np.sin((x[:,0]+x[:,2])*520))+.0075*np.clip(ridge(W[s],6.5,3,(1.6,.55,1.6)),0,1)**2+.002*S.fbm(x,40,2)
    s=is_('bone','shell','claw')
    if s.any(): d,e=cells(W[s],16,2.); h[s]=-.0045*np.exp(-((e-d)/.045)**2)+.0028*S.fbm(X[s]*np.array([1,.35,1]),46,3)-.0016*np.clip(.35-cells(X[s],95)[0],0,1)/.35
    s=is_('tooth'); h[s]=.0014*np.sin(X[s][:,0]*300+4*mid[s])+.0016*S.fbm(X[s],60,2) if s.any() else h[s]
    s=is_('bark','ember')
    if s.any(): d,e=cells(W[s]*np.array([1,.30,1]),17); h[s]=.012*np.clip((e-d)*2.2,0,1)+.004*S.fbm(X[s],38,3)
    s=~is_('skin','gum','cloth','bone','shell','claw','tooth','bark','ember','glow'); h[s]=.0026*S.fbm(X[s],30,3)
    return h
def layout(name):
    fn,scale,pal=S.SPEC[name]; s=fn(); V,N,UV,F=mesh(A+f'meshes/{name}.bin'); V=V/scale; pos=np.zeros((TEX,TEX,3)); nor=np.zeros((TEX,TEX,3)); own=np.zeros((TEX,TEX),bool); S.raster_uv(UV*TEX,F,V,N,pos,nor,own); X=pos[own]; n=nor[own]; n/=np.linalg.norm(n,axis=1,keepdims=True).clip(1e-9); M,G,AO=S.probe(X,n,np.array(s.p,float),s.D,.0035,.035); return V,N,UV,F,own,X,n,M,G,AO,{**S.BASE,**pal}
def machine(name):
    V,N,UV,F=mesh(A+f'meshes/vehicles/{name}.bin'); pos=np.zeros((TEX,TEX,3)); nor=np.zeros((TEX,TEX,3)); own=np.zeros((TEX,TEX),bool); S.raster_uv(UV*TEX,F,V,N,pos,nor,own); n=nor[own]; return V,N,UV,F,own,pos[own],n/np.linalg.norm(n,axis=1,keepdims=True).clip(1e-9)
def steel(X): return .007*S.fbm(X,2.6,3)-.0022*np.clip(ridge(X,9,2,(1,1,1),5),0,1)**24-.0016*np.clip(ridge(X*np.array([1,3,1]),21,2,(1,1,1),9),0,1)**18+.0009*S.fbm(X,70,2)-.004*np.clip(S.fbm(X+3,12,4)-.42,0,1)
def relief(X,n,h,k,e=.0022): h0=h(X); g=np.stack([(h(X+e*np.eye(3)[i])-h0)/e for i in range(3)],1); g-=(g*n).sum(1,keepdims=True)*n; q=n-k*g; return q/np.linalg.norm(q,axis=1,keepdims=True),h0
def machines(way,D,names):
    P=A+'textures/entity/vehicles/'; os.makedirs(D,exist_ok=True)
    for name in names or sorted(f[:-4] for f in os.listdir(A+'meshes/vehicles')):
        V,N,UV,F,own,X,n=machine(name)
        if way=='out': q,h0=relief(X,n,steel,1.3); im=np.zeros((TEX,TEX,3),np.float32); im[own]=q; np.savez_compressed(f'{D}/{name}.npz',V=V.astype(np.float32),N=N.astype(np.float32),UV=UV.astype(np.float32),F=F.astype(np.int32),nor=(S.bleed(im,own,None)*32767).astype(np.int16),soft=np.zeros((TEX,TEX),np.uint8)); continue
        c=np.array(Image.open(P+name+'.png').convert('RGB').resize((TEX,TEX),Image.BICUBIC)).astype(float)[own]; L=np.load(f'{D}/{name}_light.npy').astype(float)[own].mean(1); L=(L/np.percentile(L,80)).clip(0,1.3)**.62; lum=c.mean(1,keepdims=True); lit=lum[:,0]>34
        chip=np.clip((S.fbm(X+8,15,4)-.50)*9,0,1)[:,None]*lit[:,None]; run=np.clip(S.fbm(X*np.array([1,.07,1])+2,19,3)*2.2-.35,0,1)[:,None]*np.clip(1.15-np.abs(n[:,1:2]),0,1); low=np.clip(1-(X[:,1:2]-V[:,1].min())/(.32*np.ptp(V[:,1])+.15),0,1)*np.clip(S.fbm(X+6,5,4)*1.3+.55,0,1)[:,None]; scr=np.clip(ridge(X,9,2,(1,1,1),5),0,1)[:,None]**24
        c=c*(1-.75*chip)+chip*.75*np.array((92,74,60)); c=c*(1-.42*run*np.array((.75,.95,1.1))); c=c*(1-.55*low)+.55*low*np.array((74,62,46)); c=c+scr*lit[:,None]*26; c=c*(1+.07*S.fbm(X,33,3))[:,None]*(.10+.90*L)[:,None]*1.06
        t=np.zeros((TEX,TEX,3)); t[own]=c.clip(0,255); Image.fromarray(S.bleed(t,own,None).clip(0,255).astype(np.uint8)).save(P+name+'.png',optimize=True); print(name,flush=True)
if sys.argv[1:2] and sys.argv[1].startswith('machines-'): machines(sys.argv[1][9:],sys.argv[2],sys.argv[3:]); sys.exit()
if __name__=='__main__':
    D=sys.argv[2]; names=sys.argv[3:] or list(S.SPEC)
    for name in names:
        V,N,UV,F,own,X,n,M,G,AO,pal=layout(name)
        if sys.argv[1]=='out':
            e=.0022; h0=height(X,M,name); g=np.stack([(height(X+e*np.eye(3)[i],M,name)-h0)/e for i in range(3)],1); g-=(g*n).sum(1,keepdims=True)*n; q=n-1.25*g; q/=np.linalg.norm(q,axis=1,keepdims=True); im=np.zeros((TEX,TEX,3),np.float32); im[own]=q; im=S.bleed(im,own,None)
            soft=np.zeros((TEX,TEX),np.uint8); soft[own]=np.isin(M,[MI[k] for k in ('skin','gum')])*255
            np.savez_compressed(f'{D}/{name}.npz',V=V.astype(np.float32),N=N.astype(np.float32),UV=UV.astype(np.float32),F=F.astype(np.int32),nor=(im*32767).astype(np.int16),soft=soft); np.save(f'{D}/{name}_h.npy',h0.astype(np.float32)); print(name,own.mean().round(2),flush=True)
        else:
            L=np.load(f'{D}/{name}_light.npy').astype(float)[own]; h0=np.load(f'{D}/{name}_h.npy'); lum=L@np.array([.3,.55,.15]); L=(.45*L+.55*lum[:,None])/np.percentile(lum,86); L=np.where(L>1,1+.35*(L-1),L).clip(0,1.35)**1.12
            col=np.array([pal[k] for k in S.MATS],float)[M]; big,mid,fine=S.fbm(X,2.2,4),S.fbm(X,9,4),S.fbm(X,42,3); is_=lambda *k:np.isin(M,[MI[q] for q in k])[:,None]; f=1+.16*big+.13*mid+.10*fine; cav=(h0-np.median(h0))/(h0.std()+1e-6)
            for gore,suf in ((1,''),(0,'_clean')):
                c,_=S.paint(name,pal,X,M,G*0,AO*0+1,col*f[:,None],big,mid,fine,is_,gore); c=c/.806; c=c*(1+.10*np.clip(cav,-2,1.5))[:,None]; c=c*(.15+.85*L)*(.22+.78*AO**.9)[:,None]; g_=c.mean(1,keepdims=True); c=np.where(is_('skin','cloth','bone'),g_+(c-g_)*.86,c)*np.array([.97,1,.99]); ey=is_('glow')[:,0]; c[ey]=np.array((7,6,8.))+np.clip(G[ey]@np.array([.3,.8,-.52])-.9,0,1)[:,None]*260
                t=np.zeros((TEX,TEX,3)); t[own]=c.clip(0,255); Image.fromarray(S.bleed(t,own,None).clip(0,255).astype(np.uint8)).save(A+f'textures/entity/{name}{suf}.png',optimize=True)
            print(name,'done',flush=True)
