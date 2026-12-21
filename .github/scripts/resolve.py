"""Pins each mod to the exact file version in the user's own instance. Anything named in drop.txt is left out."""
import json,os,re,sys,time,urllib.request
UA={'User-Agent':'spad3zig-gif/the-watcher-mod ci'}
def get(p):
    for i in range(6):
        try: time.sleep(.2);return json.load(urllib.request.urlopen(urllib.request.Request('https://api.modrinth.com/v2/'+p,headers=UA),timeout=30))
        except Exception as e: err=e;time.sleep(6)
    raise err
norm=lambda s:re.sub(r'[^a-z0-9]','',s.lower())
drop=set(open('.github/scripts/drop.txt').read().split()) if os.path.exists('.github/scripts/drop.txt') else set()
out=[];bad=[]
for l in open('.github/scripts/pins.txt').read().split('\n'):
    if not l: continue
    slug,name,size,vid=l.split('|');size=int(size)
    if slug in drop: continue
    vs=[get('version/'+vid)] if vid else get(f'project/{slug}/version?include_changelog=false')
    hit=next(((v,f) for v in vs for f in v['files'] if norm(f['filename'])==norm(name) and f['size']==size),None)
    if not hit: bad.append(slug);continue
    v,f=hit;p=get('project/'+v['project_id'])
    out.append(dict(slug=p['slug'],title=p['title'],version=v['version_number'],vid=v['id'],path='mods/'+f['filename'],hashes=f['hashes'],size=f['size'],url=f['url'],client=p['client_side'],server=p['server_side'],primary=f['primary']))
json.dump(dict(mods=out,unresolved=bad,dropped=sorted(drop)),open('out/mods.json','w'),indent=1)
print(len(out),'mods; unresolved',bad,'dropped',sorted(drop),file=sys.stderr)
os.makedirs('compat-mods',exist_ok=True)
import hashlib
for m in out:
    if m['slug']=='fabric-api': continue
    d=urllib.request.urlopen(urllib.request.Request(m['url'],headers=UA),timeout=300).read()
    assert hashlib.sha512(d).hexdigest()==m['hashes']['sha512'],m['slug']
    open('compat-mods/'+m['path'][5:],'wb').write(d)
