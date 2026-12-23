"""0.8.2: the sniper's shot. Appends to sounds.json."""
import os,json,numpy as np
HERE=os.path.dirname(os.path.abspath(__file__));src=open(HERE+'/gen_07.py').read();exec(src.split('NEW=dict(')[0].replace("os.path.dirname(os.path.abspath(__file__))","HERE"))
exec("OUT=R+'sounds/'\n"+src[src.index("t=lambda s:"):src.index("save('gun_pistol'")])
x=shot(2.6,44,95,2.6);d=int(.34*SR);e=np.zeros(len(x)+d);e[:len(x)]=x/abs(x).max();e[d:]+=f(x/abs(x).max(),None,1300,2)*.45
save('gun_sniper',e,.97);S=json.load(open(R+'sounds.json'));S['gun_sniper']=dict(subtitle='subtitles.doctor_nowhere.gun',sounds=[dict(name='doctor_nowhere:gun_sniper',attenuation_distance=128)]);json.dump(S,open(R+'sounds.json','w'),indent=1)
