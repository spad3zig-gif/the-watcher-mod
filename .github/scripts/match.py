"""Finds each installed file on Modrinth by its exact name, and says whether the size matches too."""
import json,re,time,urllib.request,urllib.parse
UA={'User-Agent':'spad3zig-gif/the-watcher-mod ci'}
def get(p):
    for i in range(5):
        try:
            time.sleep(.21);return json.load(urllib.request.urlopen(urllib.request.Request('https://api.modrinth.com/v2/'+p,headers=UA),timeout=30))
        except urllib.error.HTTPError as e:
            if e.code==429: time.sleep(20);continue
            if e.code==404: return None
            time.sleep(3)
        except Exception: time.sleep(3)
cache={}
def versions(pid):
    if pid not in cache: cache[pid]=get(f'project/{pid}/version?include_changelog=false&loaders=%5B%22fabric%22%5D') or []
    return cache[pid]
norm=lambda s:re.sub(r'[^a-z0-9]','',s.lower())
out=[]
for l in open('.github/scripts/installed.txt').read().split('\n'):
    if not l: continue
    name,size=l.rsplit('|',1);size=int(size);clean=re.sub(r' \(\d+\)(?=\.jar)','',name)
    stem=re.split(r'[-+_ ]?(?:v|mc)?\d',re.sub(r'(?i)[-_ (]*(fabric|\.jar)','',clean),1)[0].strip('-_+ (');words=re.sub(r'(?<=[a-z])(?=[A-Z])',' ',stem.replace('_',' ').replace('-',' '))
    hits=[]
    for q in dict.fromkeys([words,stem,stem.replace('_','-').lower()]):
        r=get('search?limit=12&facets=%5B%5B%22categories%3Afabric%22%5D%5D&query='+urllib.parse.quote(q)) or {'hits':[]};hits+=[h['project_id'] for h in r['hits']]
        s=get('project/'+urllib.parse.quote(q.replace(' ','-').lower())); hits=([s['id']] if s else [])+hits
    found=None
    for pid in dict.fromkeys(hits):
        for v in versions(pid):
            for f in v['files']:
                if norm(f['filename'])==norm(clean) and (found is None or f['size']==size): found=(pid,v,f)
        if found and found[2]['size']==size: break
    if found:
        pid,v,f=found;p=get('project/'+pid)
        out.append(dict(file=name,size=size,status='exact' if f['size']==size else 'SIZE DIFFERS',real=f['size'],slug=p['slug'],title=p['title'],vid=v['id'],hashes=f['hashes'],url=f['url'],fname=f['filename'],client=p['client_side'],server=p['server_side'],mc=v['game_versions'][-3:]))
    else: out.append(dict(file=name,size=size,status='not found'))
    print(out[-1]['status'],name,out[-1].get('slug',''),out[-1].get('real',''),flush=True)
json.dump(out,open('out/match.json','w'),indent=1)
