import json,urllib.request,urllib.parse,sys
UA={'User-Agent':'spad3zig-gif/the-watcher-mod ci'}
def get(p): return json.load(urllib.request.urlopen(urllib.request.Request('https://api.modrinth.com/v2/'+p,headers=UA)))
done={};skip=[]
def add(s,why):
    try:
        p=get('project/'+s)
        if p['id'] in done or p['slug']=='fabric-api': return
        q=urllib.parse.urlencode({'loaders':'["fabric"]','game_versions':'["1.21.11"]'})
        v=sorted(get(f"project/{s}/version?{q}"),key=lambda x:(x['version_type']=='release',x['date_published']),reverse=True)[0]
    except Exception as e: skip.append((s,why,repr(e)[:80]));return
    f=next((x for x in v['files'] if x['primary']),v['files'][0])
    done[p['id']]=dict(slug=p['slug'],title=p['title'],version=v['version_number'],vid=v['id'],why=why,path='mods/'+f['filename'],hashes=f['hashes'],size=f['size'],url=f['url'],client=p['client_side'],server=p['server_side'])
    for d in v['dependencies']:
        if d['dependency_type']=='required' and d.get('project_id'): add(d['project_id'],'needed by '+p['slug'])
for s in open('.github/scripts/mods.txt').read().split(): add(s,'pack')
json.dump(dict(mods=list(done.values()),skipped=skip),open('out/mods.json','w'),indent=1)
for m in done.values(): print(m['slug'],m['version'],'('+m['why']+')',file=sys.stderr)
print('SKIPPED',skip,file=sys.stderr)
print(','.join(f"maven.modrinth:{m['slug']}:{m['vid']}" for m in done.values()))
