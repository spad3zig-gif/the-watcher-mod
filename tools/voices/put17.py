"""Files the recorded orders: put17.py <folder with rec.json and rec/>"""
import json,sys,os,shutil
D=sys.argv[1];R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../src/main/resources/assets/doctor_nowhere/');d=json.load(open(D+'/rec.json'));v=json.load(open(R+'voices.json'));s=json.load(open(R+'sounds.json'));n=0
for k in list(v):
    if '.order_' in k:v.pop(k);s.pop('voice.'+k,None)
for k,r in sorted(d.items()):
    if 'error' in r:continue
    f=k.replace('.','_');shutil.copy(f'{D}/rec/{f}.ogg',R+f'sounds/voice/{f}.ogg');v[k]=dict(text=r['text'],ticks=r['ticks']);far='order_help' in k or 'order_come' in k
    s['voice.'+k]=dict(sounds=[dict(name='doctor_nowhere:voice/'+f,stream=False,attenuation_distance=24 if far else 70)]);n+=1
json.dump(v,open(R+'voices.json','w'),separators=(',',':'),ensure_ascii=False);json.dump(s,open(R+'sounds.json','w'),separators=(',',':'));print(n,'orders filed')
