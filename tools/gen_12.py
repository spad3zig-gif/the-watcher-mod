"""Names, recipes, drops, spawn eggs, and the finished voice recordings. Safe to run again."""
import json,os,sys,re
from PIL import Image
ROOT=os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','src/main/resources'));A=ROOT+'/assets/doctor_nowhere/';D=ROOT+'/data/doctor_nowhere/'
def js(p,o): os.makedirs(os.path.dirname(p),exist_ok=True);json.dump(o,open(p,'w'),separators=(',',':'))
L=json.load(open(A+'lang/en_us.json'));nice=lambda s:s.replace('_',' ').capitalize()
NAMES=dict(smg='Submachine gun',machine_gun='Machine gun',rocket_launcher='Rocket launcher',flare_gun='Flare gun',sawn_off='Sawn-off',marksman="Marksman's rifle",flare_rifle='Lamplighter',long_glass='Long Glass',lance_gun='Lance gun',syringe_rifle='Syringe rifle',flamethrower='Cutting torch',harpoon='Harpoon gun',repeater='Road repeater',gas_launcher='Orchard launcher',quiet_bow='Quiet bow',whisper='Whisper',stunner='Collection stunner',
 red_dot='Red dot sight',ext_mag='Extended magazine',grip='Foregrip',gun_light='Weapon light',ceramic_plate='Ceramic plate',truck='Truck',charge='Demolition charge',war_map='War map',bone_pick='Bone lockpick',nest_piece='Piece of a nest',uniform='Uniform',combat_knife='Combat knife',tape='Cassette tape',note='Note',walkie_talkie='Walkie-talkie')
ids=[l for l in open(ROOT+'/../java/com/doctornowhere/item/ModItems.java').read().split() if 0]
for f in sorted(os.listdir(A+'items')):
    n=f[:-5];k='item.doctor_nowhere.'+n
    if n.endswith('_spawn_egg') or os.path.exists(A+f'blockstates/{n}.json'): continue
    if n in NAMES or k not in L: L[k]=NAMES.get(n,nice(n))
for t,q in(('scrap','Scrap'),('kevlar','Kevlar'),('plated','Plated'),('heavy','Heavy')):
    for p,r in(('helmet','helmet'),('vest','vest'),('leg_guards','leg guards'),('boots','boots')): L[f'item.doctor_nowhere.{t}_{p}']=f'{q} {r}'
for f in sorted(os.listdir(A+'blockstates')):
    n=f[:-5];L.setdefault('block.doctor_nowhere.'+n,nice(n))
L.update({'block.doctor_nowhere.gun_nest':'Mounted machine gun','block.doctor_nowhere.cult_door':'The way up','block.doctor_nowhere.boards':'Boards','block.doctor_nowhere.tunnel_hatch':'Tunnel hatch','block.doctor_nowhere.town_board':'Notice board','itemGroup.doctor_nowhere.war':'The Watcher: war'})
NEW=dict(the_usher='Usher',the_kennel='Kennel',the_understudy='Understudy',the_widow_machine='Widow Machine',the_quiet='Quiet');EGG=dict(the_usher=((30,26,34),(150,20,26)),the_kennel=((122,88,74),(40,28,22)),the_understudy=((206,164,138),(70,92,120)),the_widow_machine=((74,78,52),(140,20,20)),the_quiet=((190,184,176),(66,64,70)))
egg=Image.open(A+'textures/item/the_maw_spawn_egg.png').convert('RGBA');px=[p for p in egg.getdata()];lum=lambda p:sum(p[:3])/3
sp=sorted({p[:3] for p in px if p[3]},key=lambda c:c[0]-c[2]);
for n,(a,b) in EGG.items():
    im=Image.new('RGBA',egg.size);mid=sorted(lum(p) for p in px if p[3]);mx=mid[-1];md=mid[len(mid)*3//5]
    im.putdata([(0,0,0,0) if not p[3] else tuple(int(min(255,c*(.45+.7*lum(p)/mx))) for c in (b if lum(p)<md else a))+(255,) for p in px]);im.save(A+f'textures/item/{n}_spawn_egg.png')
    js(A+f'models/item/{n}_spawn_egg.json',dict(parent='minecraft:item/generated',textures=dict(layer0=f'doctor_nowhere:item/{n}_spawn_egg')));js(A+f'items/{n}_spawn_egg.json',dict(model=dict(type='minecraft:model',model=f'doctor_nowhere:item/{n}_spawn_egg')))
    L['entity.doctor_nowhere.'+n]=NEW[n];L[f'item.doctor_nowhere.{n}_spawn_egg']=NEW[n]+' Spawn Egg'
L.update({'entity.doctor_nowhere.soldier':'Soldier','entity.doctor_nowhere.corpse':'Body','entity.doctor_nowhere.gib':'Remains','entity.doctor_nowhere.shell':'Shell','entity.doctor_nowhere.vehicle':'Vehicle'})
for t,(a,b) in dict(bullet=('%1$s was shot','%1$s was shot by %2$s'),mauled=('%1$s was torn apart','%1$s was torn apart by %2$s'),bled=('%1$s bled to death','%1$s bled to death'),shell=('%1$s was blown to pieces','%1$s was blown to pieces by %2$s')).items():
    for k in(f'death.attack.{t}',f'death.attack.doctor_nowhere.{t}'): L[k]=a;L[k+'.player']=b;L[k+'.item']=b
SUB=dict(gun='Gunfire',gun_flame='Fire hisses',gun_quiet='Something is loosed',blast='Explosion',blast_far='Shelling, far off',cannon='A tank fires',ringing='Ears ring',air_raid='Air raid siren',engine='An engine',engine_train='A train under the ground',bells='Bells',phone_ring='A telephone rings',battle_won='A horn, triumphant',battle_lost='A horn, falling',cry='Somebody screams',drag='Something is dragged',chant='Chanting',oath='Chanting',table='Breathing, close',eye='The sky groans',usher='A door that is not there',kennel='Dogs, all at once',widow='Metal and weeping')
for k,v in SUB.items(): L['subtitles.doctor_nowhere.'+k]=v
json.dump(L,open(A+'lang/en_us.json','w'),indent=1)
# ---- recipes
import shutil;shutil.rmtree(D+'recipe',ignore_errors=True)
m=lambda s:s if ':' in s else 'minecraft:'+s;w=lambda s:'doctor_nowhere:'+s
def shaped(n,pat,key,count=1,cat='equipment',name=None): js(D+f'recipe/{name or n}.json',dict(type='minecraft:crafting_shaped',category=cat,key={k:m(v) for k,v in key.items()},pattern=pat,result=dict(id=m(n) if ':' in n else w(n),count=count)))
def mixed(n,ing,count=1,cat='misc',name=None): js(D+f'recipe/{name or n}.json',dict(type='minecraft:crafting_shapeless',category=cat,ingredients=[m(i) for i in ing],result=dict(id=m(n) if ':' in n else w(n),count=count)))
S,K,C,X,P=w('scrap_metal'),w('kevlar_fiber'),w('ceramic_plate'),w('composite_core'),w('gun_parts')
shape=dict(helmet=['###','# #'],vest=['# #','###','###'],leg_guards=['###','# #','# #'],boots=['# #','# #'])
for p,q in shape.items():
    shaped('scrap_'+p,q,{'#':S});shaped('kevlar_'+p,q,{'#':K});shaped('plated_'+p,['#P#','#A#'] if p in('helmet','boots') else ['#P#','#A#','#P#'],{'#':C,'P':S,'A':w('kevlar_'+p)});shaped('heavy_'+p,['CXC','CAC'],{'C':C,'X':X,'A':w('plated_'+p)})
mixed('bandage',['white_wool','string'],3);shaped('splint',['S S','BSB'] if 0 else ['SBS','SBS'],{'S':'stick','B':w('bandage')},2,'misc');shaped('pliers',['# #',' # ','L L'],{'#':'iron_ingot','L':'leather'});mixed('painkillers',['glass_bottle','sugar','fermented_spider_eye'])
mixed('rounds',['copper_ingot','gunpowder','iron_nugget'],12,name='rounds');mixed('shells',['paper','gunpowder','iron_nugget','iron_nugget'],8);mixed('sniper_rounds',['copper_ingot','copper_ingot','gunpowder','gunpowder','iron_ingot'],6);shaped('rockets',[' I ','GGG',' S '],{'I':'iron_ingot','G':'gunpowder','S':S},2,'misc');mixed('flares',['paper','gunpowder','glowstone_dust'],3);mixed('fuel',['coal','coal','coal','slime_ball'],2) ;mixed('fuel',['coal','coal','coal','kelp'],1,name='fuel_from_kelp')
shaped('pistol',['IP',' W'],{'I':'iron_ingot','P':P,'W':'dark_oak_planks'});shaped('shotgun',['IIP','WW '],{'I':'iron_ingot','P':P,'W':'spruce_planks'});shaped('rifle',['IIP','PSW'],{'I':'iron_ingot','P':P,'S':S,'W':'spruce_planks'});shaped('sawn_off',['GF'],{'G':w('shotgun'),'F':'iron_axe'});shaped('smg',['IPP',' SI'],{'I':'iron_ingot','P':P,'S':S});shaped('sniper',['GIP','PPW'],{'G':'spyglass','I':'iron_block','P':P,'W':'spruce_planks'})
shaped('scope',['GPG'],{'G':'glass_pane','P':P});shaped('red_dot',['G','R','P'],{'G':'glass_pane','R':'redstone','P':P});shaped('ext_mag',['S','P','S'],{'S':S,'P':P});shaped('grip',['P','L','L'],{'P':P,'L':'leather'});shaped('gun_light',['PRG'],{'P':P,'R':'redstone','G':'glowstone_dust'});shaped('suppressor',['SWS'] if 0 else ['SPS','WWW'],{'S':S,'P':P,'W':'black_wool'})
mixed('gun_parts',[S,S,'iron_nugget','iron_nugget'],1);mixed('minecraft:iron_ingot',[S]*4,1,name='iron_from_scrap')
shaped('war_map',['PPP','PCP','PPP'],{'P':'paper','C':'compass'},1,'misc');shaped('radio',['  I','SRS','SCS'],{'I':'iron_ingot','S':S,'R':'redstone','C':'copper_ingot'},1,'misc');shaped('walkie_talkie',['I','R','S'],{'I':'iron_nugget','R':'redstone','S':S},2,'misc');shaped('camcorder',['SSG','RCS'],{'S':S,'G':'glass_pane','R':'redstone','C':'copper_ingot'},1,'misc');shaped('dog_whistle',['CB'],{'C':'copper_ingot','B':'bone'},1,'misc')
mixed('molotov',['glass_bottle',w('fuel'),'white_wool'],2);shaped('charge',['GRG','GSG'],{'G':'gunpowder','R':'redstone','S':S},1,'misc');shaped('combat_knife',['I','S'],{'I':'iron_ingot','S':S});shaped('cleaver',['II','IS',' W'],{'I':'iron_ingot','S':S,'W':'stick'});shaped('hook_axe',['IIS',' W ',' W '],{'I':'iron_ingot','S':S,'W':'stick'})
shaped('sandbags',['SSS','WWW'],{'S':'sand','W':'brown_wool'},6,'building');shaped('barbed_wire',['N N',' S ','N N'],{'N':'iron_nugget','S':S},6,'misc');shaped('landmine',[' P ','SGS'],{'P':'heavy_weighted_pressure_plate','S':S,'G':'gunpowder'},2,'misc');shaped('bear_trap',['S S','SCS'],{'S':S,'C':'iron_ingot'},1,'misc');shaped('generator',['SSS','SPS','IRI'],{'S':S,'P':P,'I':'iron_ingot','R':'redstone'},1,'misc');shaped('floodlight',['SGS',' R ',' S '],{'S':S,'G':'glowstone','R':'redstone'},2,'misc');shaped('alarm_bell',['W','B'],{'W':'stick','B':'copper_ingot'},1,'misc');shaped('boards',['PNP','PNP'],{'P':'oak_planks','N':'iron_nugget'},4,'building');shaped('gun_nest',['SGS',' I ','I I'],{'S':S,'G':w('machine_gun'),'I':'iron_ingot'},1,'misc')
for n in('sandbags','barbed_wire','landmine','bear_trap','generator','floodlight','alarm_bell','boards','gun_nest','payphone','town_board','nest_flesh'): js(D+f'loot_table/blocks/{n}.json',dict(type='minecraft:block',pools=[dict(rolls=1,entries=[dict(type='minecraft:item',name=w(n))],conditions=[dict(condition='minecraft:survives_explosion')])]))
# ---- voices
V='/home/claude/voice/';S=json.load(open(A+'sounds.json'));T=json.load(open(A+'voices.json'))
if os.path.exists(V+'index.json'):
    I=json.load(open(V+'index.json'));old=json.load(open(V+'old.json'));T={**old,**I};S={k:v for k,v in S.items() if not k.startswith('voice.')};gone=[]
    for k in list(T):
        f='voice/'+k.replace('.','_')
        if not os.path.exists(A+f'sounds/{f}.ogg'): gone.append(k);del T[k];continue
        who=k.split('.')[0];S['voice.'+k]=dict(sounds=[dict(name='doctor_nowhere:'+f,stream=False,attenuation_distance=80 if who=='skybound' else 64 if who in('forsaken','horde') else 40)])
    keep={k.replace('.','_') for k in T};extra=[f for f in os.listdir(A+'sounds/voice') if f[:-4] not in keep]
    print(len(T),'lines,',len(gone),'without a recording',gone[:5],'; recordings nobody uses:',len(extra),extra[:5])
json.dump(S,open(A+'sounds.json','w'),separators=(',',':'));json.dump(T,open(A+'voices.json','w'),separators=(',',':'))
# ---- is anything missing?
bad=[]
def model(n,seen=()):
    if n.startswith('minecraft:') or ':' not in n: return
    p=A+'models/'+n.split(':')[1]+'.json'
    if not os.path.exists(p): bad.append('model '+n);return
    j=json.load(open(p));[bad.append('texture '+t) for t in j.get('textures',{}).values() if t.startswith('doctor_nowhere:') and not os.path.exists(A+'textures/'+t.split(':')[1]+'.png')];model(j.get('parent','minecraft:x'))
for f in os.listdir(A+'items'): model(json.load(open(A+'items/'+f))['model']['model'])
for f in os.listdir(A+'blockstates'):
    for v in json.load(open(A+'blockstates/'+f)).get('variants',{}).values(): [model(q['model']) for q in (v if isinstance(v,list) else [v])]
for k,v in S.items():
    for q in v['sounds']:
        n=q['name'] if isinstance(q,dict) else q
        if n.startswith('doctor_nowhere:') and not os.path.exists(A+'sounds/'+n.split(':')[1]+'.ogg'): bad.append('sound '+n)
    if 'subtitle' in v and v['subtitle'] not in L: bad.append('subtitle '+v['subtitle'])
J=''.join(open(os.path.join(r,f)).read() for r,_,fs in os.walk(ROOT+'/../java') for f in fs if f.endswith('.java'))
for i in re.findall(r'item\("([a-z_]+)"',J): os.path.exists(A+f'items/{i}.json') or bad.append('item '+i)
for i in re.findall(r'register\("([a-z_]+)", ',J)+re.findall(r'dream\("([a-z_]+)"',J): os.path.exists(A+f'blockstates/{i}.json') or bad.append('block '+i)
print('missing:',sorted(set(bad)) or 'nothing')
