"""Puts The Watcher and every tested mod inside one jar. Fabric loads nested jars as ordinary mods; none of them are altered."""
import glob,json,os,re,sys,zipfile
out,jars=sys.argv[1],sorted(sys.argv[2:],key=lambda p:os.path.basename(p).lower())
names=[re.sub(r'[^A-Za-z0-9._+-]','_',os.path.basename(p)) for p in jars];assert len(set(names))==len(names)
meta=dict(schemaVersion=1,id='watcher_all_in_one',version='0.4.0',name='The Watcher + my mods',description=f'The Watcher and {len(jars)-1} other mods in one file. For personal use: each mod belongs to its own author.',environment='*',depends={'fabricloader':'>=0.18.0','minecraft':'~1.21.11'},jars=[{'file':'META-INF/jars/'+n} for n in names])
with zipfile.ZipFile(out,'w',zipfile.ZIP_STORED) as z:
    z.writestr('fabric.mod.json',json.dumps(meta,indent=1))
    for p,n in zip(jars,names): z.write(p,'META-INF/jars/'+n)
print(len(jars),'jars,',os.path.getsize(out)//10**6,'MB')
