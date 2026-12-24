"""What a side hands out once it can afford it, worn over whatever somebody has on: 1 straps and pouches, 2 plates, 3 everything,
and the scarf and ribbons of people who have been through a lot. Same skeleton as blocky.py. Usage: kits.py preview.png"""
import sys
from blocky import *
IRON,WEB,DARK=0x565A56,0x5E5A44,0x33352F
def base(): return person(0,0,0,boots=0)
def only(B,keep): return {k:v for k,v in B.items() if k not in('torso','arm_l','arm_r','leg_l','leg_r')} if keep else B
def webbing(B,g):
    for x in(-3.4,1.9):
        for z,n in((-2.95-g,'f'),(2.35+g,'b')): B[f'web{x}{n}']=Box('chest',(x,14,z),(1.5,10.2,.6),name=f'web{x}{n}').cloth(WEB,5,.08)
    B['webbelt']=Box('chest',(-4,12.8,-2),(8,1.6,4),.62+g,name='webbelt').cloth(DARK,4,.05); B['webbelt'].f['front'].fill(0x8A8878,3,0,5,2)
def kit1():
    B=base(); webbing(B,0); pouches(B,WEB,(-3.8,1.7),13.2,-4.0); bag(B,(4.9,11.4,-1.4),(1.3,3.2,2.8),WEB,'chest','side'); return only(B,1)
def kit2():
    B=base(); t=plates(B,IRON); t.grow=.95; webbing(B,.75); pouches(B,WEB,(-3.8,-1,1.8),13.0,-4.5)
    for k,x in(('l',.1),('r',-4.1)): B['knee'+k]=Box('shin_'+k,(x,4.9,-2.9),(4,2.4,1),.1,name='knee'+k).cloth(DARK,5,.05)
    return only(B,1)
def kit3():
    B=kit2()
    for k,x in(('l',3.7),('r',-8.7)):
        B['pad'+k]=Box('arm_'+k,(x,20.6,-2.7),(5,3.8,5.4),.18,name='pad'+k).cloth(IRON,6,.05); B['pad'+k].band(C(IRON)*.7,3)
        B['guard'+k]=Box('fore_'+k,(x+.4,13.6,-2.4),(4.2,3.4,4.8),.12,name='guard'+k).cloth(DARK,5,.05)
    for k,x in(('l',-.1),('r',-4.1)): B['shin'+k]=Box('shin_'+k,(x,1.4,-2.7),(4.2,3.4,.9),.08,name='shin'+k).cloth(IRON,6,.05)
    B['pack']=Box('chest',(-3.2,14.6,3.1),(6.4,7.4,2.8),name='pack').cloth(WEB,7,.12); B['pack'].band(DARK,2); B['roll']=Box('chest',(-3.8,21.9,3.2),(7.6,2.2,2.4),name='roll').cloth(0x6A6248,8,.15)
    B['set']=Box('chest',(1.4,19.2,5.7),(1.7,3.2,1.1),name='set').cloth(0x26292A,3); B['aerial']=Box('chest',(2.0,22.3,6.0),(.5,7.5,.5),name='aerial').cloth(0x1A1C1C,2)
    return B
def vet():
    B={}; B['scarf']=Box('chest',(-3.5,22.3,-2.8),(7,2.3,5.6),.75,name='vetscarf').cloth(0x7A1F1C,10,.18); bag(B,(-2.7,16.6,-4.35),(2,6,.7),0x7A1F1C,name='vettail')
    for i,c in enumerate((0xC9A646,0x9FA7AC,0x3E5E8C)): B[f'rib{i}']=Box('chest',(1.1+i*.95,20.2,-3.95),(.8,.9,.4),name=f'rib{i}').cloth(c,3,.02)
    return B
if __name__=='__main__':
    K={n:mesh(f(),'kit_'+n,'k') for n,f in(('1',kit1),('2',kit2),('3',kit3),('vet',vet))}
    print({n:len(k[3]) for n,k in K.items()})
    B={n:mesh(BODY[n](),'body_'+n,'b') for n in('ninth_division','free_camps','hollow_crown','salt_republic')}; H={n:mesh(HEAD[n](),'head_'+n,'h') for n in B}
    im=[show([(B[n],H[n]),(B[n],H[n],K['1']),(B[n],H[n],K['2']),(B[n],H[n],K['3']),(B[n],H[n],K['3'],K['vet'])],'') for n in('ninth_division','free_camps')]
    Image.fromarray(np.vstack(im).clip(0,255).astype(np.uint8)).save(sys.argv[1])
