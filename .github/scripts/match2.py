import re,sys
src=open('.github/scripts/match.py').read().split("norm=lambda")[0];exec(src)
norm=lambda s:re.sub(r'[^a-z0-9]','',s.lower())
S={}
for l in open('.github/scripts/installed.txt'):
    if '|' in l: n,s=l.strip().rsplit('|',1);S[n]=int(s)
G='''autotext auto-text|bettermounthud better-mount-hud|betternarratorerror better-narrator-error|betterscreens better-screens|betterstats better-stats better-stats-screen|blackbarconcealer black-bar-concealer|blockhighlight block-highlight|c2me-fabric c2me|confirmdisconnect confirm-disconnect|cwb connected-window-blocks cwb|fastblocks fast-block-placement fastblocks|fastershadowmapper faster-shadow-mapper|ForgeConfigAPIPort-v21 forge-config-api-port|ForgeConfigAPIPort-v26 forge-config-api-port|helditemtweaks held-item-tweaks|logcleaner log-cleaner logcleaner|NBTac nbt-autocomplete nbtac|NoChatRestrictions no-chat-restrictions|notenoughanimations not-enough-animations|numericalenchantments numerical-enchantments|smoothskies smooth-skies|smoothswapping smooth-swapping|streamhider stream-hider nick-hider|voicechat simple-voice-chat|waveycapes wavey-capes'''
for g in G.split('|'):
    pre,*sl=g.split(); name=next(n for n in S if n.startswith(pre)); done=False
    ids=list(sl)
    for q in sl: ids+=[h['slug'] for h in (get('search?limit=15&query='+urllib.parse.quote(q.replace('-',' '))) or {'hits':[]})['hits']]
    near=[]
    for i in dict.fromkeys(ids):
        for v in get(f'project/{i}/version?include_changelog=false') or []:
            for f in v['files']:
                if norm(f['filename'])==norm(name): print('exact' if f['size']==S[name] else 'SIZE DIFFERS',name,i,'installed',S[name],'official',f['size'],v['game_versions'],flush=True);done=True
                elif f['size']==S[name]: near.append((i,f['filename']))
        if done: break
    if not done: print('not found',name,S[name],'same-size:',near,flush=True)
