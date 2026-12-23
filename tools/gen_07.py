"""0.7 additions: survivor and Forsaken voices, more broadcasts, guns, the horn, kill sounds. Appends to sounds.json and voices.json."""
import os, json, numpy as np
src=open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'gen_voices.py')).read().split('KEYS=')[0]
exec(src)
def save(n,x,peak=.72):
    x=x-x.mean();x=x/abs(x).max()*peak;x[:200]*=np.linspace(0,1,200);x[-600:]*=np.linspace(1,0,600)
    subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-ar','22050','-c:a','libvorbis','-q:a','3',OUT+n+'.ogg'],input=x.astype('<f4').tobytes(),check=True);return round(len(x)/SR*20)
G=np.random.default_rng(2007)
def survivor(s):  # a tired man on a handheld radio
    x=tts(s,'en-us+m2',138,30,14,3);return broadcast(x,.55)
def forsaken(s):  # many low voices, not quite together
    v=[('en-us+m3',14),('en-us+croak',22),('en-us',8),('en-us+m1',18)]
    return verb(mix(*[(int(G.uniform(0,.12)*SR),speed(tts(s,q,104,p,4,5),.92)) for q,p in v]),1.4,.35)
NEW=dict(
 survivor=(survivor,dict(
  radio1="If anyone can hear this, the camp by the river is still standing. Bring ammunition. Do not bring anyone who stopped talking.",
  radio2="Day forty. We lost the night watch. He walked into the trees and waved at us.",
  radio3="Stay out of the empty villages. The lights are on, but nobody is home.",
  radio4="Forsaken to the north. They are singing again. Everybody inside.",
  radio5="If something knocks with your mother's voice, do not answer it.",
  radio6="This is the last camp still transmitting. Please. Anyone.",
  trade1="Keep it quiet. They can hear trading.",
  trade2="Emeralds. Not stories. Everybody has stories.",
  trade3="Aim for whatever is looking at you.",
  trade4="Rounds are hard to find. Make them count.")),
 forsaken=(forsaken,dict(
  line1="The village is ours. The village was always ours.",
  line2="Open the doors. Open the doors.",
  line3="We are the ones who stayed outside.",
  line4="Give us the warm ones.",
  line5="Nobody is coming. We came instead.",
  line6="Sing with us, little survivor.")),
 broadcast=(eas,dict(
  line10="A curfew is now in effect. Anyone outside after dark will be counted.",
  line11="Survivor camps are not safe. Survivor camps are not safe.",
  line12="The cities are empty. Do not go to the cities.",
  line13="If you hear singing, you are already too close.")))
S=json.load(open(R+'sounds.json'));T=json.load(open(R+'voices.json'))
for who,(fx,lines) in NEW.items():
    for k,s in lines.items():
        n=f'{who}_{k}';T[f'{who}.{k}']=dict(text=s,ticks=save(n,fx(s)));S[f'voice.{who}.{k}']=dict(sounds=[dict(name='doctor_nowhere:voice/'+n,stream=False,attenuation_distance=48 if who!='forsaken' else 64)])
OUT=R+'sounds/'
t=lambda s:np.arange(int(s*SR))/SR
def env(s,k): return np.exp(-t(s)*k)
def noise(s,lo,hi): return f(G.normal(0,1,int(s*SR)),lo,hi,2)
def shot(s,body,crack,tail):
    q=t(s);x=noise(s,200,9000)*env(s,crack)*1.0+np.sin(2*np.pi*body*q*(1-.4*q))*env(s,18)*1.4+noise(s,80,900)*env(s,tail)*.8
    return verb(np.tanh(2.5*x),1.2,.28)
save('gun_pistol',shot(1.1,95,60,9),.9);save('gun_shotgun',shot(1.5,70,32,6),.95);save('gun_rifle',shot(1.9,60,80,4),.95)
q=t(.12);save('gun_empty',np.r_[noise(.03,1500,8000)*env(.03,160),np.zeros(int(.03*SR)),noise(.05,900,6000)*env(.05,90)],.5)
q=t(4.2);fh=np.cumsum(98+6*np.sin(2*np.pi*.3*q)+(q>2.6)*(-14))/SR
horn=(np.sin(2*np.pi*fh)+.6*np.sin(4*np.pi*fh+.3)+.35*np.sin(6*np.pi*fh)+.25*np.sin(8.02*np.pi*fh))*np.minimum(1,np.minimum(q/.5,(4.2-q)/1.0))
save('forsaken_horn',verb(np.tanh(1.8*horn)+.08*noise(4.2,100,1200),3.0,.45),.85)
save('thud',verb(np.sin(2*np.pi*48*t(.7)*(1-.5*t(.7)))*env(.7,7)*1.6+noise(.7,60,700)*env(.7,14),.5,.2),.95)
save('crunch',verb(sum(np.pad(noise(.09,700,5000)*env(.09,45),(o,int(.8*SR)-o-int(.09*SR))) for o in (G.uniform(0,.65,9)*SR).astype(int)),.3,.15),.8)
for k,a in(('gun_pistol',64),('gun_shotgun',64),('gun_rifle',96)): S[k]=dict(subtitle='subtitles.doctor_nowhere.gun',sounds=[dict(name='doctor_nowhere:'+k,attenuation_distance=a)])
S['gun_empty']=dict(subtitle='subtitles.doctor_nowhere.gun_empty',sounds=['doctor_nowhere:gun_empty'])
S['forsaken_horn']=dict(subtitle='subtitles.doctor_nowhere.forsaken_horn',sounds=[dict(name='doctor_nowhere:forsaken_horn',attenuation_distance=128)])
S['thud']=dict(subtitle='subtitles.doctor_nowhere.thud',sounds=['doctor_nowhere:thud']);S['crunch']=dict(subtitle='subtitles.doctor_nowhere.crunch',sounds=['doctor_nowhere:crunch'])
json.dump(S,open(R+'sounds.json','w'),indent=1);json.dump(T,open(R+'voices.json','w'),indent=1);print(len(T),'lines')
