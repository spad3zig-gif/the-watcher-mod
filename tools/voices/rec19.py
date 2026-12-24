"""Orders for every side: python rec19.py <shard> <shards>. Runs inside the folder with the models."""
import sys,os
sys.path.insert(0,'/home/claude/the-watcher-mod/tools/voices')
os.chdir('/home/claude/tts2')
import rec3
from rec3 import *
OUT17='/home/claude/voice19/rec/';os.makedirs(OUT17,exist_ok=True);rec3.OUT=OUT17
MOOD=dict(yes='firm',no='worried',down='worried',seen='loud')
SOFTER=dict(forsaken=dict(yes='soft',no='soft',down='soft',seen='hushed'),hearthless=dict(yes='soft',no='soft',down='soft',seen='hushed'),
 alder_rangers=dict(yes='hushed',no='calm',down='hushed',seen='hushed'),glass_eye=dict(yes='calm',no='worried',down='calm',seen='calm'),
 vesper_institute=dict(yes='calm',no='worried',down='worried',seen='calm'),collectors=dict(yes='calm',no='calm'),pale_road=dict(yes='calm',seen='worried'),salt_republic=dict(no='firm'))
def orders():
    w=None;o={}
    for l in open('/home/claude/voice19/orders.txt'):
        l=l.strip()
        if not l or l[0]=='#':continue
        if l[0]=='@':w=l[1:];continue
        c,m,g=l.split('|');o[f'people_{w}.order_{c}1m']=m;o[f'people_{w}.order_{c}1f']=g
    return o
def how17(k):
    who,cat=k.split('.');who=who[7:];c=cat[6:-2];sex='mf'.index(cat[-1]);v=P[who][sex];mood=SOFTER.get(who,{}).get(c,MOOD[c]);sh=SHIFT.get(who);far=False
    def fx(x):
        if sh:x=throat(x,sh)
        if who=='forsaken':x=slow(x,.84)
        elif who=='hearthless':x=slow(x,.92)
        if far:return radio(x,.03)
        if who=='collectors':return mask(x)
        if who=='forsaken':return room(close(level(x)),.05,.12)
        if who=='hollow_crown':return room(level(x),.13,.45)
        return near(x)
    return v,mood,fx,who not in FORMAL
def one17(j):
    k,s=j;v,mood,fx,talk=how17(k);t=spoken(s) if talk else s
    try:
        if newv.T is None:newv.T=pocket(1)
        r,x=best(t,v,mood,1);x=loud(fx(x),LOUDNESS[mood]);return k,dict(text=t,ticks=save(k.replace('.','_'),x),right=round(r,2),mood=mood)
    except Exception as e:return k,dict(error=repr(e))
if __name__=='__main__':
    J=sorted(orders().items(),key=lambda j:how17(j[0])[:2])
    done=json.load(open('/home/claude/voice19/rec.json')) if os.path.exists('/home/claude/voice19/rec.json') else {}
    J=[j for j in J if j[0] not in done or 'error' in done[j[0]] or done[j[0]].get('right',1)<float(sys.argv[1] if len(sys.argv)>1 else 0)]
    need={how17(k)[:2] for k,_ in J}
    for v,m in sorted(need):ref(v,m)
    newv.K=None;print(len(J),'lines',len(need),'references',flush=True);t0=time.time()
    with mp.get_context('fork').Pool(2) as p:
        for i,(k,r) in enumerate(p.imap_unordered(one17,J,chunksize=4)):
            if k not in done or r.get('right',0)>=done[k].get('right',0):done[k]=r
            if i%20==0 or 'error' in r:
                print(i,k,{a:r[a] for a in r if a!='text'},round(time.time()-t0),flush=True);json.dump(done,open('/home/claude/voice19/rec.json','w'))
    json.dump(done,open('/home/claude/voice19/rec.json','w'));print('DONE',len(done),'errors',sum('error' in r for r in done.values()),'worst',sorted((r.get('right',0),k) for k,r in done.items())[:10])
