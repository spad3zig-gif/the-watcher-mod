"""Light for the skins: blender --background --factory-startup --python skins_blender.py -- <dir> [names]. Writes <name>_light.npy (RGB, no colour in it)."""
import bpy,sys,os,time,glob,numpy as np,traceback
a=sys.argv[sys.argv.index('--')+1:]; D=a[0]; names=a[1:] or [os.path.basename(p)[:-4] for p in sorted(glob.glob(os.path.join(D,'*.npz')))]; LOG=os.path.join(D,'log.txt'); T=1024
say=lambda *s: open(LOG,'a').write(' '.join(map(str,s))+'\n')
try:
    for name in names:
        t0=time.time(); bpy.ops.wm.read_factory_settings(use_empty=True); S=bpy.context.scene; P=bpy.context.preferences.addons['cycles'].preferences; P.compute_device_type='OPTIX'; P.refresh_devices()
        for d in P.devices: d.use=d.type=='OPTIX'
        S.render.engine='CYCLES'; S.cycles.device='GPU'; S.cycles.samples=192; S.cycles.max_bounces=4; S.cycles.diffuse_bounces=3; S.cycles.sample_clamp_indirect=3
        m=np.load(os.path.join(D,name+'.npz')); V,F,UV=m['V'],m['F'],m['UV']; me=bpy.data.meshes.new(name); me.from_pydata(V.tolist(),[],F.tolist()); L=me.uv_layers.new(name='u'); L.data.foreach_set('uv',UV[F.ravel()].ravel().astype(np.float32)); me.validate(); me.shade_smooth()
        if not os.environ.get('PLAIN'): me.normals_split_custom_set_from_vertices(m['N'].tolist())
        me.update(); o=bpy.data.objects.new(name,me); S.collection.objects.link(o); bpy.context.view_layer.objects.active=o; o.select_set(True)
        def img(n,rgb): i=bpy.data.images.new(n,T,T,alpha=False,float_buffer=True,is_data=True); b=np.ones((T,T,4),np.float32); b[...,:3]=rgb; i.pixels.foreach_set(b.ravel()); i.update(); return i
        ni=img('nor',m['nor'].astype(np.float32)/65534+.5); si=img('soft',(m['soft'].astype(np.float32)/255)[...,None]); out=img('light',0)
        mt=bpy.data.materials.new('m'); mt.use_nodes=True; me.materials.append(mt); n,l=mt.node_tree.nodes,mt.node_tree.links; b=n['Principled BSDF']; b.inputs['Base Color'].default_value=(.62,.62,.62,1); b.inputs['Roughness'].default_value=.7; b.inputs['Specular IOR Level'].default_value=0
        size=float(np.ptp(V[:,1])); b.inputs['Subsurface Radius'].default_value=(1,.32,.18); b.inputs['Subsurface Scale'].default_value=.018*max(1,size/2)
        def tex(i): t=n.new('ShaderNodeTexImage'); t.image=i; return t
        t=tex(ni); q=n.new('ShaderNodeNormalMap'); q.space='OBJECT'; l.new(t.outputs[0],q.inputs['Color']); l.new(q.outputs[0],b.inputs['Normal']); t=tex(si); k=n.new('ShaderNodeMath'); k.operation='MULTIPLY'; k.inputs[1].default_value=.55; l.new(t.outputs[0],k.inputs[0]); l.new(k.outputs[0],b.inputs['Subsurface Weight']); t=tex(out); n.active=t; t.select=True
        W=bpy.data.worlds.new('w'); S.world=W; W.use_nodes=True; n,l=W.node_tree.nodes,W.node_tree.links; bg=n.get('Background') or n.new('ShaderNodeBackground'); c=n.new('ShaderNodeTexCoord'); s=n.new('ShaderNodeSeparateXYZ'); r=n.new('ShaderNodeMapRange'); r.inputs[1].default_value=-1; r.inputs[2].default_value=1; r.inputs[3].default_value=.16; r.inputs[4].default_value=1.0; l.new(c.outputs['Generated'],s.inputs[0]); l.new(s.outputs[1],r.inputs[0]); l.new(r.outputs[0],bg.inputs[1])
        from mathutils import Vector
        for v,e,ang in (((.25,.85,-.55),1.5,40),((-.6,.25,-.75),.5,70)): u=bpy.data.lights.new('s','SUN'); u.energy=e; u.angle=np.radians(ang); w=bpy.data.objects.new('s',u); S.collection.objects.link(w); w.rotation_mode='QUATERNION'; w.rotation_quaternion=(-Vector(v)).to_track_quat('-Z','Y')
        bpy.ops.object.bake(type='DIFFUSE',pass_filter={'DIRECT','INDIRECT'},margin=6,use_clear=True); x=np.empty(T*T*4,np.float32); out.pixels.foreach_get(x); np.save(os.path.join(D,name+'_light.npy'),x.reshape(T,T,4)[...,:3].astype(np.float16)); say(name,round(time.time()-t0,1),'s',np.round(np.percentile(x.reshape(-1,4)[:,1],(5,50,95)),2))
    say('done')
except Exception: say(traceback.format_exc())
