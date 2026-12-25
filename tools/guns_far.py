"""The same guns with far fewer faces, for in the hands of other people. guns_far.py <folder with .bin> <out> [faces]"""
import bpy, struct, sys, glob, os, math, numpy as np
FACES = int(sys.argv[3]) if len(sys.argv) > 3 else 1300
for f in sorted(glob.glob(sys.argv[1] + '/*.bin')):
    n = os.path.basename(f)[:-4]
    if n.startswith(('hand_', 'att_')): continue
    d = open(f, 'rb').read(); bones, V, F = struct.unpack('>iii', d[:12]); p = 12
    for _ in range(bones): k = struct.unpack('>H', d[p:p + 2])[0]; p += 2 + k + 16
    head = d[12:p]; v = np.frombuffer(d[p:p + V * 32], '>f4').reshape(-1, 8).astype(float); p += V * 32; bone = np.frombuffer(d[p:p + V * 4], 'u1').reshape(-1, 4)[:, 0]; p += V * 8; t = np.frombuffer(d[p:p + F * 12], '>i4').reshape(-1, 3)
    key = np.c_[np.round(v[:, :3] * 1e5), bone].astype(np.int64); u, first, back = np.unique(key, axis=0, return_index=True, return_inverse=True); back = back.ravel(); tri = back[t]; ok = (tri[:, 0] != tri[:, 1]) & (tri[:, 1] != tri[:, 2]) & (tri[:, 0] != tri[:, 2]); tri = tri[ok]; tt = t[ok]
    bpy.ops.wm.read_factory_settings(use_empty=True); me = bpy.data.meshes.new(n); me.from_pydata((v[first, :3] * 100).tolist(), [], tri.tolist()); uv = me.uv_layers.new(name='uv')
    src = {tuple(sorted(a)): dict(zip(a, b)) for a, b in zip(tri.tolist(), tt.tolist())}
    for q in me.polygons:
        m = src[tuple(sorted(q.vertices))]
        for l in q.loop_indices: uv.data[l].uv = v[m[me.loops[l].vertex_index], 6:]
    o = bpy.data.objects.new(n, me); bpy.context.scene.collection.objects.link(o); bpy.context.view_layer.objects.active = o; o.select_set(True)
    for b in range(bones): g = o.vertex_groups.new(name=str(b)); g.add([int(i) for i in np.nonzero(bone[first] == b)[0]], 1, 'REPLACE')
    m = o.modifiers.new('d', 'DECIMATE'); m.ratio = min(1, FACES / len(tri)); m.use_collapse_triangulate = True; m.delimit = {'UV'} if hasattr(m, 'delimit') and False else m.delimit; bpy.ops.object.modifier_apply(modifier='d')
    bpy.ops.object.shade_smooth_by_angle(angle=math.radians(32)); me = o.data; me.calc_loop_triangles(); nor = me.corner_normals; uv = me.uv_layers[0].data; out, idx, tris = {}, [], []
    gb = [max(x.groups, key=lambda g: g.weight).group if len(x.groups) else 0 for x in me.vertices]
    for q in me.loop_triangles:
        for l in q.loops:
            i = me.loops[l].vertex_index; c = me.vertices[i].co; w = nor[l].vector; a = uv[l].uv; k = (round(c.x / 100, 5), round(c.y / 100, 5), round(c.z / 100, 5), round(w.x, 2), round(w.y, 2), round(w.z, 2), round(a.x, 4), round(a.y, 4), gb[i])
            if k not in out: out[k] = len(out)
            tris.append(out[k])
    ks = list(out); b = np.zeros((len(ks), 4), 'u1'); b[:, 0] = [k[8] for k in ks]; w = np.zeros((len(ks), 4), 'u1'); w[:, 0] = 255
    open(f'{sys.argv[2]}/{n}.bin', 'wb').write(struct.pack('>iii', bones, len(ks), len(tris) // 3) + head + np.array([k[:8] for k in ks], '>f4').tobytes() + b.tobytes() + w.tobytes() + np.array(tris, '>i4').tobytes() + bytes(len(tris) // 3)); print(n, F, '->', len(tris) // 3)
