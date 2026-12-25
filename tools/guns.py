"""The guns: shaped from side views and round parts in centimetres, with real edges, then painted and lit in Blender (pip install bpy).
The barrel points to -z, y is up, and 0,0,0 is where the hand closes round the grip.   guns.py sheet|bake|icons <out> [names]"""
import bpy, bmesh, math, sys, os, json, struct, numpy as np
from mathutils import Vector, Matrix
SETS = {}; META = {}
GROUP = []
# name: base colour, second colour, how much edge wear, wear colour, roughness of the grain
MATS = dict(gun=((.040, .042, .046), (.062, .064, .068), .75, (.33, .33, .33), 60), steel=((.095, .097, .10), (.15, .152, .152), .6, (.42, .42, .41), 40), black=((.016, .016, .017), (.028, .028, .029), .35, (.12, .12, .12), 90),
    poly=((.022, .022, .023), (.034, .034, .034), .25, (.09, .09, .088), 160), rubber=((.012, .012, .012), (.02, .02, .02), .1, (.05, .05, .05), 200), olive=((.062, .070, .036), (.092, .098, .052), .6, (.24, .23, .19), 70),
    tan=((.25, .19, .115), (.32, .25, .16), .4, (.42, .36, .27), 90), wood=((.17, .070, .024), (.30, .135, .05), .45, (.42, .24, .12), 5), dwood=((.070, .029, .013), (.15, .064, .026), .4, (.26, .14, .07), 5),
    brass=((.21, .118, .026), (.33, .20, .055), .5, (.60, .42, .16), 30), red=((.20, .016, .010), (.27, .026, .016), .7, (.24, .22, .20), 50), rust=((.15, .062, .025), (.27, .12, .05), .5, (.33, .22, .14), 14),
    cloth=((.19, .165, .12), (.28, .245, .185), .2, (.38, .35, .28), 120), glove=((.050, .037, .027), (.082, .062, .045), .25, (.16, .125, .095), 70), pad=((.018, .018, .018), (.03, .03, .03), .3, (.08, .08, .08), 120), sleeve=((.50, .50, .50), (.62, .62, .62), .15, (.8, .8, .8), 150), bone=((.46, .40, .29), (.62, .56, .44), .2, (.75, .7, .6), 25), glass=((.010, .018, .030), (.03, .05, .075), 0, (.1, .15, .2), 3), dot=((.55, .55, .5), (.6, .6, .55), 0, (1, 1, 1), 3), copper=((.38, .16, .07), (.5, .24, .12), .3, (.6, .4, .25), 30))

def new(me, mat, part, bev, seg=2):
    o = bpy.data.objects.new(mat, me); bpy.context.scene.collection.objects.link(o); o['mat'] = mat; o['part'] = part; o['bev'] = bev; o['seg'] = seg; GROUP.append(o); return o
def P(mat, w, pts, bev=.2, part='body', x=0, seg=2, taper=1):
    """a side view (z, y) with a width"""
    bm = bmesh.new(); a = [bm.verts.new((x - w / 2, y, z)) for z, y in pts]; b = [bm.verts.new((x + w / 2, y, z)) for z, y in pts]; n = len(pts)
    bm.faces.new(a); bm.faces.new(b[::-1])
    for i in range(n): bm.faces.new((a[i], b[i], b[(i + 1) % n], a[(i + 1) % n]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); me = bpy.data.meshes.new('p'); bm.to_mesh(me); return new(me, mat, part, bev, seg)
def B(mat, x0, x1, y0, y1, z0, z1, bev=.12, part='body'): return P(mat, x1 - x0, [(z0, y0), (z1, y0), (z1, y1), (z0, y1)], bev, part, (x0 + x1) / 2)
def C(mat, r, y, z0, z1, part='body', x=0, r2=None, seg=20, bev=.1, axis='z', bore=0):
    bm = bmesh.new(); r2 = r if r2 is None else r2; ring = lambda rr, z: [bm.verts.new((x + rr * math.cos(t), y + rr * math.sin(t), z)) for t in [(i + .5) * 2 * math.pi / seg for i in range(seg)]]
    a, b = ring(r, z0), ring(r2, z1)
    for i in range(seg): j = (i + 1) % seg; bm.faces.new((a[i], a[j], b[j], b[i]))
    if bore:
        c, d = ring(bore, z0), ring(bore * .9, z0 + min(4, abs(z1 - z0) * .5))
        for i in range(seg): j = (i + 1) % seg; bm.faces.new((a[i], c[i], c[j], a[j])); bm.faces.new((c[i], d[i], d[j], c[j]))
        bm.faces.new(d)
    else: bm.faces.new(a)
    bm.faces.new(b); bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    if axis != 'z': # turned about its own middle: 'y' stands up, 'x' goes across
        m = Vector((x, y, (z0 + z1) / 2)); bmesh.ops.rotate(bm, cent=m, matrix=Matrix.Rotation(math.pi / 2, 3, 'X' if axis == 'y' else 'Y'), verts=bm.verts)
    me = bpy.data.meshes.new('c'); bm.to_mesh(me); return new(me, mat, part, bev, 1)
def T(mat, pts, r, part='body', closed=False, seg=8, flat=1):
    """a bent rod through points (x, y, z)"""
    c = bpy.data.curves.new('t', 'CURVE'); c.dimensions = '3D'; c.bevel_depth = r; c.bevel_resolution = seg // 4; s = c.splines.new('POLY'); s.points.add(len(pts) - 1); s.use_cyclic_u = closed; c.use_fill_caps = True
    for q, v in zip(s.points, pts): q.co = (*v, 1)
    o = bpy.data.objects.new('t', c); bpy.context.scene.collection.objects.link(o); d = bpy.context.evaluated_depsgraph_get(); me = bpy.data.meshes.new_from_object(o.evaluated_get(d)); bpy.data.objects.remove(o)
    if flat != 1:
        for v in me.vertices: v.co.x *= flat
    return new(me, mat, part, 0)
def cut(o, *boxes):
    """takes boxes x0 x1 y0 y1 z0 z1 out of a part, or round holes (r, y, z) that go across"""
    for b in boxes:
        n = len(GROUP); k = C('black', b[0], b[1], b[2] - 5, b[2] + 5, seg=16, axis='x') if len(b) == 3 else B('black', *b, bev=0); del GROUP[n:]
        m = o.modifiers.new('b', 'BOOLEAN'); m.operation = 'DIFFERENCE'; m.object = k; m.solver = 'EXACT'; bpy.context.view_layer.objects.active = o; bpy.ops.object.modifier_apply(modifier=m.name); bpy.data.objects.remove(k)
    return o
def arc(c, y0, h, d, lean, bow, n=7):
    """a magazine seen from the side: from the well down, leaning forward and bending"""
    f, b = [], []
    for i in range(n + 1): t = i / n; m = c - lean * t - bow * t * t; f.append((m - d / 2, y0 - h * t + .10 * bow * t)); b.append((m + d / 2, y0 - h * t - .10 * bow * t))
    return f + b[::-1]
def rail(z0, z1, y, mat='gun'):
    B(mat, -1.05, 1.05, y, y + .35, z0, z1, .05); n = int((z1 - z0) / 1.0)
    for i in range(n): B(mat, -1.05, 1.05, y + .3, y + .75, z0 + .25 + i, z0 + .8 + i, 0)
def screw(y, z, x, r=.32, mat='steel'): C(mat, r, y, z - .12, z + .12, x=x, seg=10, bev=.05, axis='x')
def pins(w, *yz):
    for y, z in yz: screw(y, z, w); screw(y, z, -w)
def grip(mat='poly', w=3.0, z=0, y=.6, lean=2.6, h=10.2, d=4.4, ribs=True):
    P(mat, w, [(z - d / 2 - .2, y), (z + d / 2 + .5, y), (z + d / 2 + .9, y - 1.6), (z + d / 2 + lean + .4, y - h + .5), (z + d / 2 + lean - .2, y - h), (z - d / 2 + lean - .2, y - h - .3), (z - d / 2 + lean * .55, y - h * .55), (z - d / 2 + .1, y - 2.2)], .85, seg=3)
    if ribs:
        for i in range(5): t = .30 + i * .12; P('rubber' if mat == 'poly' else mat, w + .12, [(z - .6 + lean * t, y - h * t), (z + 1.9 + lean * t, y - h * t - .1), (z + 1.95 + lean * t, y - h * t - .55), (z - .55 + lean * t, y - h * t - .45)], .1)
def trigger(z=-3.4, y=.5, w=.75, back=0.2, mat='gun', r=.26):
    P('steel', .7, [(z - .5, y), (z + .4, y), (z + .35, y - 1.1), (z - .15, y - 2.3), (z - .55, y - 2.6), (z - .5, y - 1.8), (z - .15, y - 1)], .1, 'trigger')
    f, b = z - 3.2, z + 2.0 + back; T(mat, [(0, y + .1, f), (0, y - 2.4, f + .1), (0, y - 3.1, f + .8), (0, y - 3.3, z), (0, y - 3.0, b - .7), (0, y - 1.2, b + .2)], r, flat=2.4)
def post(z, y0, y1, mat='gun', w=1.5): # front sight, with ears
    P(mat, w, [(z - 1.4, y0), (z + 1.4, y0), (z + .7, y0 + (y1 - y0) * .55), (z - .7, y0 + (y1 - y0) * .55)], .1, 'irons'); B('black', -.12, .12, y0 + .3, y1, z - .15, z + .15, .02, 'irons')
    for s in (-1, 1): P(mat, .28, [(z - .8, y0 + .2), (z + .8, y0 + .2), (z + .45, y1 + .5), (z - .45, y1 + .5)], .06, 'irons', x=s * (w / 2 - .1))
    META['front'] = [0, y1, z]
def notch(z, y0, y1, mat='gun', w=1.9): # rear sight, open
    cut(P(mat, w, [(z - .8, y0), (z + .8, y0), (z + .5, y1 + .25), (z - .3, y1 + .25)], .06, 'irons'), (-.24, .24, y1 - .45, y1 + 2, z - 3, z + 3)); META['sight'] = y1; META['rear'] = z
    for s in (-1, 1): C('dot', .11, y1 - .08, z + .52, z + .62, 'irons', x=s * .55, seg=8, bev=0)
def ring(z, y0, y1, mat='gun', r=.62): # rear sight, a hole to look through
    P(mat, 1.7, [(z - 1, y0), (z + 1, y0), (z + .6, y1 - r), (z - .6, y1 - r)], .1, 'irons'); T(mat, [(r * math.cos(t), y1 + r * math.sin(t), z) for t in [i * 2 * math.pi / 18 for i in range(18)]], .17, 'irons', closed=True); META['sight'] = y1; META['rear'] = z
def scope(z0, z1, y, r=1.5, mat='black'):
    m = (z0 + z1) / 2; C(mat, r * .86, y, z0 + 3, z1 - 2.5); C(mat, r * 1.45, y, z0, z0 + 4.4, r2=r * 1.45, bore=r * 1.28); C(mat, r * 1.45, y, z0 + 4.4, z0 + 6, r2=r * .86); C(mat, r * .86, y, z1 - 5, z1 - 3.6, r2=r * 1.2); C(mat, r * 1.2, y, z1 - 3.7, z1, bore=0)
    C('glass', r * 1.25, y, z0 + .55, z0 + .8, seg=20, bev=0); C('glass', r * 1.05, y, z1 - .05, z1 + .04, bev=0); V('black', r * .62, 0, m, y + r * .7, y + r * 1.5); C('black', r * .6, y, m - .8, m + .8, x=r * 1.25, axis='x'); META['scope'] = y
def V(mat, r, x, z, y0, y1, part='body', seg=16): return C(mat, r, (y0 + y1) / 2, z - (y1 - y0) / 2, z + (y1 - y0) / 2, part, x, seg=seg, axis='y')
def rings(z, y0, y, r):
    for q in z: B('gun', -1, 1, y0, y - r * .6, q - .8, q + .8, .1); C('gun', r * 1.12, y, q - .7, q + .7)
def bullet(x, y, z, l=5.6, r=.55, part='mag', shell='brass', tip='copper'): C(shell, r, y, z - l * .62, z, part, x, seg=10, bev=.04); C(tip, r * .8, y, z - l, z - l * .62, part, x, r2=r * .8, seg=10, bev=0); C(tip, .12, y, z - l * 1.18, z - l, part, x, r2=r * .8, seg=10, bev=0)
def meta(**k): META.update(k)
def gun(n):
    def d(f): SETS[n] = f; return f
    return d

@gun('pistol')
def _():
    s = P('gun', 2.7, [(-15.2, 3.1), (4.2, 3.1), (4.6, 4.4), (4.2, 6.2), (-15.2, 6.2)], .28, 'bolt'); cut(s, (.5, 3, 4.5, 7, -6.4, -1.6))
    for i in range(6): [B('black', x - .06, x + .06, 3.6, 5.7, .4 + i * .55, .65 + i * .55, 0, 'bolt') for x in (-1.36, 1.36)]
    C('steel', .82, 4.75, -15.6, -13.8, bore=.46); B('steel', -.6, 1.05, 4.2, 5.95, -6.3, -1.7, .1); P('poly', 2.5, [(-13.6, 1.5), (-3.9, 1.2), (2.4, 1.1), (4.9, 2.6), (4.3, 3.2), (-13.6, 3.2)], .3); B('poly', -1.1, 1.1, .9, 1.6, -13, -7.4, .1)
    grip('poly', 2.9, .6, 1.6, 2.4, 10.8, 4.7); trigger(-3.7, 1.2); P('black', 2.6, [(.9, -8.3), (5.6, -9), (5.7, -9.9), (1.0, -9.2)], .2, 'mag'); P('steel', 1.9, [(-1.5, 2.6), (2.0, 2.4), (4.4, -8.4), (1.0, -8)], .15, 'mag'); B('gun', 1.25, 1.5, 2.4, 3, -2.6, .8, .05)
    P('gun', .7, [(3.9, 3.4), (5.3, 5.2), (5.0, 5.7), (3.7, 4.4)], .1); B('black', -.13, .13, 6.1, 7.05, -14.4, -13.7, .03, 'bolt'); C('dot', .12, 6.82, -13.72, -13.64, 'bolt', seg=8, bev=0); cut(P('gun', 1.9, [(1.9, 6.1), (3.7, 6.1), (3.5, 7.1), (2.3, 7.1)], .08, 'bolt'), (-.22, .22, 6.62, 9, 0, 6)); [C('dot', .11, 6.85, 3.5, 3.62, 'bolt', x, seg=8, bev=0) for x in (-.5, .5)]
    meta(sight=7.05, muzzle=[0, 4.75, -15.6], port=[1.3, 5.4, -4], left=[-1.2, -4.2, -1.4], hold='pistol', back=2.6, eye=30)
@gun('smg')
def _():
    C('gun', 1.75, 5.2, -13, 9.5, seg=24); cut(GROUP[-1], (.3, 3, 4.5, 6.6, -7.2, -1.4)); B('steel', .2, 1.45, 4.5, 6.3, -7.1, -1.5, .15, 'bolt'); C('steel', .5, 5.2, 1.2, 3.2, 'bolt', x=2.1, axis='x'); C('black', .75, 5.2, -26, -13, bore=.45); s = C('gun', 1.45, 5.2, -23.5, -12.8, seg=20)
    for i in range(5): cut(s, (.42, 5.2, -22 + i * 1.9))
    P('gun', 2.6, [(-9.6, .3), (4.8, .3), (6, 1.4), (6, 4.2), (-9.6, 4.2)], .3); P('gun', 3, [(-12.2, -3), (-7.8, -3), (-7.6, 3.6), (-12.4, 3.6)], .3); grip('poly', 2.9, 1.2, .8, 2.2, 9.8); trigger(-3, .4)
    P('gun', 1.9, arc(-10, 1, 21, 3.1, .3, 0), .2, 'mag'); P('black', 2.3, [(-12.2, -19.6), (-8.4, -19.6), (-8.4, -20.8), (-12.2, -20.8)], .2, 'mag'); [B('black', -1.0, 1.0, -4.5 - 3 * i, -4.2 - 3 * i, -11.65, -8.7, 0, 'mag') for i in range(5)]; bullet(0, 1.5, -8.6, 2.7, .48)
    [T('steel', [(x, 4.4, 5), (x, 4.6, 9), (x, 3.6, 24)], .42) for x in (-1.35, 1.35)]; T('steel', [(-1.35, 3.6, 24), (-1.2, -4.6, 25), (1.2, -4.6, 25), (1.35, 3.6, 24)], .5); B('rubber', -1.5, 1.5, -4.2, 3.4, 24.6, 25.6, .3)
    post(-20.8, 6.4, 8.6, w=1.4); notch(5.4, 6.7, 8.6); pins(1.36, (1.4, 3.6), (2.6, -8)); meta(muzzle=[0, 5.2, -26], port=[1.8, 5.6, -4], left=[-.6, 2.2, -17.5], hold='rifle', back=3, eye=20)
def ar(body='gun', furn='poly', length=0, mag=True):
    P(body, 3.0, [(-13, .5), (4, .5), (5.2, 1.6), (5.2, 3.4), (-13.4, 3.4)], .25); P(body, 3.4, [(-13.4, -3), (-6.4, -2.3), (-6.1, 1.6), (-13.6, 1.6)], .35); u = P(body, 3.4, [(-14.4, 3.2), (5.4, 3.2), (5.6, 5), (4.6, 7.3), (-14.4, 7.3)], .4); cut(u, (.9, 4, 4.3, 6.4, -8.6, -2)); B('steel', .5, 1.62, 4.35, 6.3, -8.5, -2.1, .12, 'bolt'); P('gun', .4, [(-8.4, 3.2), (-2.2, 3.2), (-2.2, 4.1), (-8.4, 4.1)], .08, x=1.85)
    P('black', 3, [(4.6, 6.1), (7.4, 6.1), (7.4, 7.1), (4.6, 7.1)], .15, 'charge'); rail(-14.4, 4.6, 7.2, body); grip(furn, 3.0, 1.0, .9, 2.8, 10.4); trigger(-3.4, .5); C('gun', .5, 2.4, .4, 1.4, x=-1.7, axis='x', seg=10); pins(1.55, (1.4, 3.6), (1.6, -5.2), (2.6, 4.4))
@gun('rifle')
def _():
    ar(); h = C('poly', 2.75, 5.2, -36, -14.2, seg=8, bev=.3)
    for i in range(6): cut(h, (-4, 4, 4.5, 5.9, -34.4 + 3.4 * i, -32.2 + 3.4 * i)); cut(h, (-.6, .6, 0, 10, -34.4 + 3.4 * i, -32.2 + 3.4 * i))
    C('gun', 1.5, 5.2, -36, -14); rail(-36, -14.6, 7.55); C('steel', .92, 5.2, -47, -35); b = C('gun', 1.28, 5.2, -52, -46.4, bore=.5); [cut(b, (-3, 3, 4.9, 5.5, -51 + 1.5 * i, -50.2 + 1.5 * i)) for i in range(3)]; C('gun', 1.4, 5.2, -40.5, -38.4)
    P('poly', 1.95, arc(-9.9, 1.2, 19, 5.6, 1.4, 2.6), .25, 'mag'); [P('poly', 2.12, [(-9.9 - 1.4 * t - 2.6 * t * t + q, 1.2 - 19 * t + (-.2 if q > 0 else .3) + v) for q, v in ((-2.9, 0), (2.9, 0), (2.9, -.6), (-2.9, -.6))], .08, 'mag') for t in (.36, .52, .68)]; P('black', 2.4, [(-17, -17.2), (-10.9, -18.5), (-11.1, -19.6), (-17.2, -18.3)], .25, 'mag'); bullet(-.3, 1.6, -7.4, 5.4)
    C('black', 1.5, 5, 5, 20); P('poly', 3.1, [(10, 6.8), (25, 7), (25.6, -5), (23, -5.4), (16.4, .6), (10.4, 2.8)], .7, seg=3); P('rubber', 3.3, [(24.9, 7.2), (26.6, 7), (27, -5.2), (25.3, -5.4)], .45); cut(GROUP[-2], (-3, 3, 3, 4.2, 19, 23.4))
    post(-33.6, 8.2, 10.9); ring(2.6, 7.9, 10.9); meta(muzzle=[0, 5.2, -52], port=[1.8, 5.4, -5], left=[-.4, 2.0, -24], hold='rifle', back=2.6, eye=14)
@gun('marksman')
def _():
    ar('olive', 'olive'); h = P('olive', 4.2, [(-40, 3), (-14.2, 2.6), (-14.2, 7.5), (-40, 7.3)], .8)
    [cut(h, (-4, 4, 4.4, 5.6, -38 + 4 * i, -35.2 + 4 * i)) for i in range(5)]; C('gun', 1.4, 5.2, -39.5, -14); rail(-40, -14.6, 7.3); C('steel', .98, 5.2, -58, -39); C('gun', 1.45, 5.2, -65, -57.4, bore=.55); [B('black', -1.5, 1.5, 4.9, 5.5, -63.6 + 1.6 * i, -62.9 + 1.6 * i, 0) for i in range(3)]
    P('gun', 1.95, arc(-9.9, 1.2, 15, 5.8, .9, 1.2), .25, 'mag'); P('black', 2.3, [(-15.1, -13.4), (-9.1, -14.2), (-9.2, -15.3), (-15.2, -14.5)], .25, 'mag'); bullet(-.3, 1.6, -7.4, 5.8)
    P('olive', 3.4, [(5, 6.4), (27, 7.2), (27.8, -5), (24.6, -5.4), (15, -.4), (8.4, 1), (5, 2.2)], .8, seg=3); P('dwood', 3, [(11, 7), (22, 7.4), (21.6, 8.8), (11.8, 8.4)], .5); P('rubber', 3.6, [(27, 7.4), (28.8, 7.2), (29.2, -5.2), (27.4, -5.4)], .5)
    rings((-7.5, 1), 7.9, 11.6, 1.4); scope(-16, 9.5, 11.6, 1.45); [T('gun', [(s * .8, 3, -37), (s * 1.8, 1.8, -35), (s * 2, 1.6, -21)], .42) for s in (-1, 1)]; meta(sight=11.6, muzzle=[0, 5.2, -65], port=[1.8, 5.4, -5], left=[-.4, 1.4, -26], hold='rifle', back=3, eye=9, front=[0, 11.6, -60])
@gun('sniper')
def _():
    P('olive', 4.0, [(-34, 1.6), (-12, .6), (-4.6, .5), (5, .7), (8, 2.4), (12, 3.6), (12, 5.4), (3, 5.2), (-34, 5)], .9, seg=3); P('olive', 3.8, [(9, 5.6), (13, 7.2), (30, 7.4), (31, -5.4), (27, -5.8), (13, .6), (9, 2)], .9, seg=3); P('rubber', 4, [(30, 7.6), (32, 7.4), (32.4, -5.8), (30.6, -6)], .5); grip('olive', 3.2, 2.2, 1.4, 3, 9.6, ribs=False)
    C('gun', 1.75, 6, -14, 9, seg=24); cut(GROUP[-1], (.4, 3, 5.5, 8, -6, 1.4)); C('steel', 1.2, 6, -5.8, 12, 'bolt'); T('steel', [(1, 6, 7), (3.6, 5, 7.4), (5, 3.6, 7.8)], .45, 'bolt'); C('black', 1.0, 3.2, 7.0, 8.8, 'bolt', x=5.4, axis='x', seg=14)
    C('gun', 1.25, 6, -62, -14, r2=1.55); b = C('gun', 1.9, 6, -70, -61.6, bore=.6); [cut(b, (-3, 3, 5.4, 6.6, -68.6 + 2.2 * i, -67.4 + 2.2 * i)) for i in range(3)]; trigger(-3.4, .6); P('gun', 2.2, arc(-9.4, 1.6, 7.4, 7.4, .3, .2), .3, 'mag'); P('black', 2.5, [(-13.7, -5.2), (-5.9, -5.4), (-5.9, -6.4), (-13.7, -6.2)], .2, 'mag'); bullet(0, 2.2, -6, 7.8, .7)
    rail(-11, 5, 7.6); rings((-7.6, 2), 8.2, 12, 1.6); scope(-19, 11, 12, 1.7); [T('steel', [(s * .9, 1.8, -31), (s * 1.6, 1.0, -28), (s * 1.8, 1.0, -14)], .5) for s in (-1, 1)]; meta(sight=12, muzzle=[0, 6, -70], port=[1.6, 7, -2], left=[-.5, .2, -22], hold='rifle', back=3.4, eye=9, front=[0, 12, -64])
@gun('machine_gun')
def _():
    P('olive', 4.6, [(-16, .8), (7, .6), (8.4, 2), (8.4, 5.6), (-16, 5.6)], .35); P('gun', 4.8, [(-15, 5.5), (7.6, 5.5), (7.6, 7.2), (5, 8.6), (-13.6, 8.6), (-15, 7.6)], .4); B('steel', 2.1, 2.6, 4.6, 5.8, -9, -3, .1, 'bolt'); C('steel', .6, 3.2, -1, 1.2, 'charge', x=3, axis='x')
    C('gun', 1.5, 5.4, -46, -16, bore=0); [C('gun', 2.15, 5.4, -44 + 2.2 * i, -43 + 2.2 * i) for i in range(12)]; C('gun', 1.15, 5.4, -56, -45); C('gun', 1.9, 5.4, -61, -55, r2=1.3, bore=.8); C('gun', .9, 2.8, -42, -16); T('steel', [(0, 9, -21), (0, 12.6, -20), (0, 12.6, -11.6), (0, 9, -11)], .55); C('poly', .95, 12.6, -19.4, -12.4)
    grip('poly', 3.1, 1.6, 1.0, 2.6, 10.2); trigger(-3, .6); P('olive', 4.4, [(-15.4, 1), (-4.4, 1), (-4.4, -9.4), (-15.4, -9.4)], .6, 'mag', x=-1.0); P('gun', 4.6, [(-15.6, -.2), (-4.2, -.2), (-4.2, .8), (-15.6, .8)], .2, 'mag', x=-1.0); T('gun', [(-3.3, -2, -13), (-4.1, -4.6, -13), (-4.1, -4.6, -7), (-3.3, -2, -7)], .28, 'mag')
    for i in range(7): a = i / 6; bullet(-3.4 + 1.1 * math.sin(a * 1.6) - .6 * (1 - a), 1 + a * 4.9, -6.4, 6.4, .5)
    P('dwood', 4, [(8, 6), (12, 5.6), (30, 7), (31, -6), (27, -6.4), (13, 1.4), (8, 1.6)], .9, seg=3); P('rubber', 4.2, [(30, 7.2), (31.8, 7), (32.4, -6.4), (30.6, -6.6)], .5); [T('steel', [(s * .8, 4.2, -50), (s * 2.2, 1.6, -47), (s * 2.6, 1.4, -26)], .55) for s in (-1, 1)]; B('gun', -1.4, 1.4, 3.6, 7, -51, -49, .2)
    post(-53.4, 6.5, 10.4, w=1.6); notch(4.6, 8.5, 10.4, w=2.2); meta(muzzle=[0, 5.4, -61], port=[2.4, 4, -5], left=[-1.5, 1.6, -22], hold='rifle', back=3.4, eye=16)
@gun('shotgun')
def _():
    P('gun', 3.6, [(-14, 1), (4.4, .8), (7, 2.8), (7, 5.4), (3.4, 7.2), (-14, 7.2)], .5); cut(GROUP[-1], (.9, 4, 3.9, 6.2, -9.4, -2.4)); B('steel', .6, 1.7, 4, 6.1, -9.3, -2.5, .15, 'bolt'); C('gun', 1.15, 5.8, -58, -14, bore=.85); C('gun', 1.25, 3.0, -51, -14); C('steel', 1.4, 3, -53.4, -51); B('gun', -.9, .9, 3, 6, -50, -48.6, .15)
    f = P('wood', 4.1, [(-36, 1.2), (-19, 1.2), (-18.4, 2.4), (-19, 5), (-36, 5), (-36.8, 3)], .9, 'pump', seg=3); [B('dwood', -2.12, 2.12, 1.9, 4.2, -34.6 + 2.2 * i, -34.1 + 2.2 * i, .05, 'pump') for i in range(7)]; [T('steel', [(s * 1.1, 3.2, -19), (s * 1.1, 3.2, -10)], .3, 'pump') for s in (-1, 1)]
    P('wood', 3.7, [(5, 5.8), (9, 5), (13, 4.4), (31, 6.4), (32, -6.4), (28.6, -6.8), (15, -1.4), (9.4, -2), (5.4, -.4), (3.6, 1)], 1.0, seg=3); P('rubber', 3.9, [(31, 6.6), (32.8, 6.4), (33.4, -6.8), (31.6, -7)], .5); trigger(-2.6, .9); pins(1.82, (2, -1), (2.2, 3))
    C('brass', .32, 7.35, -56.6, -55.9, seg=10); B('gun', -.5, .5, 7.1, 7.5, -13, 2.6, .08); cut(P('gun', 1.6, [(1.2, 7.2), (2.8, 7.2), (2.6, 7.9), (1.6, 7.9)], .06), (-.3, .3, 7.55, 9, 0, 4)); meta(sight=7.75, rear=2, front=[0, 7.5, -56], muzzle=[0, 5.8, -58], port=[1.9, 5, -6], left=[-.4, .9, -27], hold='rifle', back=2.6, eye=19, right=[0, -1.8, 5.2])
@gun('sawn_off')
def _():
    for s in (-1, 1): C('steel', 1.18, 5.4, -27, -3, x=s * 1.12, bore=.86)
    B('gun', -.4, .4, 5.6, 6.7, -26.6, -3, .1); P('gun', 4.2, [(-4, 1), (3.6, 1.2), (5.4, 3), (4.4, 5.6), (2, 6.6), (-4, 6.6)], .6, seg=3); [T('steel', [(s, 6, 2.8), (s, 7.4, 4.2), (s * 1.1, 7.3, 5)], .34, 'bolt') for s in (-.8, .8)]; P('wood', 3.9, [(-20, 2.2), (-5, 1.4), (-4.4, 4.2), (-20, 4.6)], .8, seg=3)
    P('dwood', 3.1, [(1.4, 5), (4.6, 5.4), (8, 2.4), (9.6, -4.4), (7.2, -6), (4.4, -4.4), (3, .4), (0, 1.2)], 1.0, seg=3); trigger(-1.4, 1.2); trigger(.3, 1.2); [T('cloth', [(1.7 * math.cos(t), -1.2 - .5 * i + .9 * math.cos(t) * 0, 6.2 + .3 * i + 2.0 * math.sin(t)) for t in [k * .7 for k in range(9)]], .3, closed=True) for i in range(4)]
    C('brass', .28, 6.9, -26, -25.4, seg=10); meta(sight=7.2, rear=2, front=[0, 7.05, -26], muzzle=[0, 5.4, -27], port=[0, 6, 1], left=[-.5, 1.4, -12], hold='rifle', back=3.6, eye=26, right=[0, -.6, 5.4], hinge=[0, 1.6, -4])
@gun('repeater')
def _():
    P('brass', 3.4, [(-12, 1.2), (4, 1), (6.6, 3), (6, 6.8), (-12, 6.8)], .5, seg=3); cut(GROUP[-1], (-.7, .7, 6, 9, -9, -3)); B('steel', -.6, .6, 6.2, 7, -8.6, 2, .1, 'bolt'); C('gun', .98, 6, -52, -12, bore=.5); C('gun', .9, 3.8, -48, -12); [B('gun', -1.2, 1.2, 3.2, 6.8, z, z + 1.1, .2) for z in (-46, -30)]
    P('wood', 3.6, [(-29, 2.2), (-12.2, 1.6), (-12.2, 5), (-29, 5)], .8, seg=3); P('wood', 3.4, [(5, 6), (10, 4.8), (30, 5.6), (31, -6.4), (28, -6.8), (14, -1.6), (5, .8)], .9, seg=3); P('brass', 3.5, [(30, 5.8), (31.2, 5.7), (32.2, -6.8), (30.8, -7)], .2)
    T('steel', [(0, 1.2, -5), (0, -2, -5), (0, -3, -3.6), (0, -2.6, -.6), (0, -2.8, 1), (0, -4.4, 2), (0, -7, 6.6), (0, -7.6, 9.4), (0, -5.6, 10.4), (0, -2.6, 6.4), (0, -.2, 3)], .4, 'lever', flat=1.6); P('steel', .7, [(-2.6, 1), (-1.8, 1), (-1.9, -.6), (-2.5, -1.7), (-2.9, -1)], .1, 'trigger'); T('steel', [(0, 6.4, 5), (0, 8, 6.4), (0, 8.1, 7.4)], .4)
    post(-49.6, 6.8, 8.9, w=1.2); notch(-10.6, 6.8, 8.9); meta(muzzle=[0, 6, -52], port=[0, 7, -6], left=[-.4, 1.6, -21], hold='rifle', back=2.4, eye=24, right=[0, -2.4, 6])
@gun('long_glass')
def _():
    P('dwood', 3.9, [(-44, 3), (-10, 1.4), (5, .8), (9, 3.4), (9, 5.4), (-44, 5.4)], .9, seg=3); P('dwood', 3.7, [(6, 5.4), (11, 5), (30, 6.6), (31.4, -6), (28, -6.6), (15, -1.4), (6, .6)], 1.0, seg=3); C('gun', 1.1, 6, -72, -10, r2=1.5, bore=.6); C('gun', 1.8, 6, -12, 8, seg=24); C('steel', 1.2, 6, -6, 10, 'bolt'); T('steel', [(1, 6, 5), (3.4, 5, 5.2), (4.6, 3.4, 5.4)], .45, 'bolt'); C('steel', .95, 3, 4.6, 6.2, 'bolt', x=5, axis='x', seg=14)
    [C('brass', 2.12, 5, z, z + 1.2, seg=8) for z in (-40, -24)]; trigger(-3.2, .8, mat='brass'); rings((-9, 3), 7.4, 11.4, 1.5); C('brass', 1.35, 11.4, -22, 4); C('brass', 2.0, 11.4, -30, -22, bore=1.75); C('brass', 1.65, 11.4, 4, 12, r2=1.8); [C('dwood', 1.42, 11.4, z, z + 5) for z in (-20, -6)]; C('glass', 1.7, 11.4, -29.4, -29.1, bev=0); C('glass', 1.5, 11.4, 11.9, 12.05, bev=0); P('brass', 3.9, [(30, 6.8), (31.4, 6.6), (32.6, -6.4), (31, -6.8)], .2); bullet(.2, 6.4, 2, 7.6, .7)
    meta(sight=11.4, scope=11.4, muzzle=[0, 6, -72], port=[1.4, 7, -1], left=[-.4, 1.2, -28], hold='rifle', back=3.6, eye=9, right=[0, -2.0, 6], front=[0, 11.4, -60])
@gun('flare_rifle')
def _():
    C('brass', 2.1, 5.4, -42, -6, bore=1.7); C('red', 2.6, 5.4, -46, -41, r2=2.4, bore=2); P('wood', 4.2, [(-32, 2), (-8, 1.4), (-8, 4.6), (-32, 4.8)], .9, seg=3); P('gun', 4, [(-8, 1), (4, .8), (7, 3), (6, 7.6), (-8, 7.6)], .6); P('wood', 3.6, [(5, 6), (10, 4.8), (29, 6), (30, -6), (27, -6.6), (14, -1.6), (5, .6)], 1, seg=3); trigger(-2.4, .9); C('brass', 3.0, 5.4, -11, -7.4); T('steel', [(0, 7, 4.4), (0, 8.8, 5.8)], .45, 'bolt')
    [C('red', 1.0, 6.6 - 2.4 * i, 16, 22, x=2.3, seg=12) for i in range(3)]; [C('brass', 1.02, 6.6 - 2.4 * i, 21.4, 23, x=2.3, seg=12) for i in range(3)]; P('rubber', 3.8, [(29, 6.2), (30.8, 6), (31.4, -6.6), (29.6, -6.8)], .4); post(-39, 7.4, 9.7); notch(-4, 7.6, 9.7); meta(muzzle=[0, 5.4, -46], port=[0, 6, -6], left=[-.4, 1.2, -20], hold='rifle', back=3, eye=22, right=[0, -2, 5.6], hinge=[0, 2, -8])
@gun('lance_gun')
def _():
    for x, y in ((-1.2, 5), (1.2, 5), (0, 7.1)): C('steel', 1.05, y, -48, -4, x=x, bore=.75)
    [C('brass', 2.9, 5.7, z, z + 1.6, seg=16) for z in (-46, -30, -14)]; P('brass', 4.4, [(-4, 1), (4, .8), (7, 3), (6, 8.4), (-4, 8.6)], .8, seg=3); P('dwood', 4.2, [(-30, 1.6), (-4, 1), (-4, 4), (-30, 4)], .9, seg=3); P('dwood', 3.7, [(5, 6.4), (10, 5), (30, 6), (31, -6.4), (28, -7), (14, -1.8), (5, .6)], 1, seg=3); trigger(-2.2, .8, mat='brass'); P('steel', .5, [(-66, 3.0), (-47, 1.7), (-44, 1.7), (-44, 3.4), (-47, 3.4)], .12); B('brass', -1, 1, 1.4, 3.8, -45.6, -43.8, .2)
    T('steel', [(0, 8, 3.6), (0, 9.8, 5)], .45, 'bolt'); C('brass', .3, 8.5, -47, -46.4, seg=10); meta(sight=9.2, rear=2, front=[0, 8.8, -46], muzzle=[0, 5.8, -48], port=[0, 7, 0], left=[-.4, .6, -20], hold='rifle', back=4, eye=22, right=[0, -2, 5.6], hinge=[0, 1.6, -4])
@gun('syringe_rifle')
def _():
    C('steel', .8, 5.6, -50, -6, bore=.5); C('steel', 1.5, 5.6, -58, -50, bore=.9); P('cloth', 3.4, [(-26, 2.2), (-6, 1.2), (4.4, .8), (7, 3), (7, 7), (-10, 7.2), (-26, 6.8)], .6); C('glass', 1.7, 9.6, -12, 2); [C('steel', 1.85, 9.6, z, z + 1) for z in (-12.6, -5.4, 1.6)]; C('red', 1.2, 9.6, -11, -1); grip('cloth', 3, 1, 1, 2.6, 9.8, ribs=False); trigger(-3, .8, mat='steel'); T('steel', [(0, 6, 7), (0, 6, 22), (0, -5, 24), (0, -5, 22), (0, 1, 8)], .6); P('cloth', 3, [(21.6, 7), (23.6, 7), (25, -5.6), (23, -5.6)], .4)
    C('steel', .7, 5.6, -2, 0, 'bolt', x=2.4, axis='x'); T('red', [(1.4, 9, 1), (2.6, 6, 1), (1.6, 4, -1)], .32); post(-47, 6.4, 13.2, 'steel', 1.2); notch(3.2, 7, 13.2, 'steel'); meta(muzzle=[0, 5.6, -58], port=[1.8, 6, -2], left=[-.4, 1.8, -18], hold='rifle', back=1.4, eye=18)
@gun('flamethrower')
def _():
    C('gun', 1.5, 5.4, -34, -4); C('rust', 2.4, 5.4, -41, -31, bore=1.9); [C('black', 2.55, 5.4, -40 + 2.4 * i, -39.2 + 2.4 * i) for i in range(4)]; P('red', 4.6, [(-4, .8), (6, .8), (7, 2), (7, 7.6), (-4, 7.6)], .5); C('brass', .45, 3, -38, -2); T('brass', [(0, 3, -38), (0, 3.6, -41), (0, 4.6, -42)], .35); C('red', 3.0, -3.6, -15, 0, 'mag', r2=3.0, seg=24); C('steel', 1.0, -3.6, 0, 2, 'mag'); C('black', 3.1, -3.6, -11, -10, 'mag', seg=24); T('black', [(1.4, -3, 1.8), (2.8, 0, 4), (2.4, 3, 3)], .5)
    grip('poly', 3, 4.4, 1, 2.2, 9.8); trigger(0, .8); grip('poly', 2.8, -23, 4, .4, 9, 3.6); T('gun', [(0, 7.4, 4), (0, 10, 2), (0, 10, -6), (0, 7, -8)], .5); T('black', [(0, 6, 7), (0, 6, 20), (0, -3, 22)], .7); C('brass', 1.3, 6.4, 2, 2.8, x=2.6, axis='x'); meta(sight=10.8, rear=0, front=[0, 9, -38], muzzle=[0, 5.4, -42], port=[2, 5, 0], left=[-.2, 0, -21], hold='rifle', back=.8, eye=26, right=[0, 0, 4.4], leftgrip=1)
@gun('harpoon')
def _():
    C('gun', 1.7, 5.4, -36, -4, bore=1.1); C('steel', .55, 5.4, -58, -10, 'mag'); P('steel', .7, [(-64, 5.4), (-56, 6.9), (-54, 7.4), (-55.4, 5.4), (-54, 3.4), (-56, 3.9)], .12, 'mag'); [T('steel', [(s * .5, 5.4, -53), (s * 2.2, 5.4, -48.4)], .28, 'mag') for s in (-1, 1)]; [C('rust', 2.0, 5.4, z, z + 1.4) for z in (-35, -20)]; P('dwood', 4, [(-26, 1.8), (4, .8), (6, 3), (6, 7), (-6, 7.4), (-26, 4.6)], .8, seg=3); C('cloth', 2.8, 1.2, -14.6, -11, x=0, axis='x', seg=20); C('steel', 3.2, 1.2, -13.0, -12.6, x=2.1, axis='x', seg=20)
    P('dwood', 3.6, [(5, 6.4), (10, 4.8), (29, 6), (30, -6), (27, -6.6), (13, -1.6), (5, .6)], 1, seg=3); trigger(-1.8, .8); T('cloth', [(.4, 5.6, -40), (1.2, 2.4, -30), (.6, 1.4, -16)], .26, 'mag'); post(-34, 7, 9.3); notch(-3, 7.2, 9.3); meta(muzzle=[0, 5.4, -40], port=[0, 6, -4], left=[-.4, .9, -20.5], hold='rifle', back=3.4, eye=22, right=[0, -2, 5.6])
@gun('quiet_bow')
def _():
    P('dwood', 3, [(-32, 3.2), (-6, 2), (4, .8), (6, 3), (6, 5.4), (-32, 5.2)], .7, seg=3); P('dwood', 3.4, [(5, 5.4), (10, 4.6), (28, 5.8), (29, -5.6), (26, -6), (13, -1.2), (5, .6)], .9, seg=3); trigger(-2, .8)
    for s in (-1, 1): T('bone', [(s * .8, 4.6, -31), (s * 7, 4.8, -31.6), (s * 13, 5, -29), (s * 17.5, 5, -24)], .75); T('cloth', [(s * 17.5, 5, -24), (0, 5.8, -8)], .13, 'string'); [C('cloth', 1.0, 4.7, -31.8, -30.6, x=s * (2.4 + i * .9), axis='x', seg=10) for i in range(2)]
    C('steel', .28, 5.9, -36, -8, 'mag'); P('steel', .5, [(-40, 5.9), (-36.6, 6.8), (-35.6, 5.9), (-36.6, 5)], .08, 'mag'); [P('cloth', .12, [(-13, 5.9), (-8.4, 5.9), (-8.6, 7.2), (-11.4, 7.0)], 0, 'mag')]; P('steel', 1.4, [(-9, 5.2), (-6, 5.2), (-6.6, 7), (-7.6, 7)], .15, 'bolt'); T('steel', [(-1, 3, -33), (-1.4, 0, -38), (1.4, 0, -38), (1, 3, -33)], .4)
    post(-31, 5.2, 9); notch(0, 5.4, 9); meta(muzzle=[0, 5.9, -36], port=[0, 6, -8], left=[-.4, 1.8, -18], hold='rifle', back=.8, eye=22, right=[0, -1.8, 5.4])
@gun('whisper')
def _():
    C('black', 1.95, 5.2, -44, -16, bore=.6, seg=24); [C('gun', 2.02, 5.2, -42.6 + 4 * i, -42.2 + 4 * i, seg=24) for i in range(7)]; P('gun', 3.1, [(-16, .8), (4.6, .6), (6, 2.4), (5.4, 7.2), (-16, 7.2)], .4); cut(GROUP[-1], (.8, 4, 4.4, 6.4, -7, -2)); B('steel', .4, 1.48, 4.45, 6.3, -6.9, -2.1, .12, 'bolt'); P('gun', 2.9, [(-9.2, -1.8), (-4.9, -1.8), (-4.8, 1), (-9.4, 1)], .2); P('steel', 1.9, arc(-7, .6, 13, 3.4, .2, 0), .15, 'mag'); P('black', 2.3, [(-9.2, -11.8), (-5.2, -11.8), (-5.2, -12.9), (-9.2, -12.9)], .2, 'mag')
    rail(-15.6, 4.4, 7.1); grip('dwood', 3.1, 1.4, 1, 2.6, 10); trigger(-2.4, .6); P('dwood', 3.4, [(5, 6), (9, 5), (27, 6), (28, -5.4), (25, -6), (14, -.6), (6, 1.6)], .9, seg=3); P('poly', 3.3, [(-26, 1.6), (-15.4, 1), (-15.4, 3), (-26, 3.4)], .5); post(-40, 7, 10.2); ring(2, 7.8, 10.2); meta(muzzle=[0, 5.2, -44], port=[1.6, 5.4, -4], left=[-.4, 1, -21], hold='rifle', back=1.2, eye=14)
@gun('stunner')
def _():
    P('cloth', 3.4, [(-14, 2.2), (4, 2), (5.4, 4), (4, 7), (-14, 7)], .6); P('black', 3.7, [(-11, 3.4), (-3, 3.4), (-3, 5.6), (-11, 5.6)], .3); [C('brass', .55, 4.6, -19, -13.6, x=x) for x in (-1, 1)]; [C('steel', .3, 4.6, -20.6, -19, x=x) for x in (-1, 1)]; [C('red', .28, 5, 2.4, 2.9, x=x, seg=10) for x in (-.8, .8)]; [T('copper', [(1.7 * math.cos(t), 4.6 + 1.7 * math.sin(t), -13 + t * .28) for t in [k * .5 for k in range(26)]], .2)]
    grip('cloth', 3, .8, 2.2, 2.4, 10.6, 4.6, False); trigger(-3.4, 2); P('black', 2.6, [(1.2, -7.6), (6, -8.4), (6.1, -9.4), (1.3, -8.6)], .2, 'mag'); post(-12.6, 7, 8.4, w=1.2); notch(2.6, 6.9, 8.4); meta(muzzle=[0, 4.6, -20.6], port=[1.6, 5, -2], left=[-1.2, -3.8, -1.2], hold='pistol', back=1.6, eye=30)
@gun('flare_gun')
def _():
    C('red', 2.0, 5, -13, -2, bore=1.6, seg=24); C('black', 2.2, 5, -14, -12.4, bore=1.75, seg=24); P('red', 3, [(-6, 1.6), (3, 1.2), (5, 3.6), (4, 6.2), (-6, 6.6)], .6, seg=3); grip('red', 3, .8, 2, 2.4, 10.2, 4.6); trigger(-3, 1.6); P('steel', .8, [(3, 5), (5, 7.2), (4.4, 7.8), (2.4, 6)], .12, 'bolt'); B('steel', -1.6, 1.6, 4.4, 5.4, -4.6, -3.8, .1); C('dot', .2, 7.4, -13.4, -12.8, seg=8); meta(sight=7.6, rear=2, front=[0, 7.4, -13], muzzle=[0, 5, -14], port=[0, 5, -2], left=[-1.2, -4, -1.2], hold='pistol', back=3.4, eye=30, hinge=[0, 2.4, -5])
@gun('rocket_launcher')
def _():
    C('olive', 4.0, 8, -46, 40, bore=0, seg=28); C('black', 4.5, 8, 40, 50, r2=5.6, seg=28); C('black', 4.5, 8, -48, -45, bore=3.6, seg=28); [C('olive', 4.25, 8, z, z + 1.6, seg=28) for z in (-30, 0, 26)]; C('red', 3.4, 8, -60, -46, 'mag', r2=3.4, seg=24); C('steel', .5, 8, -72, -60, 'mag', r2=3.4, seg=24); C('steel', .5, 8, -74, -72, 'mag'); [P('steel', .3, [(-50, 11), (-46.4, 11), (-46.4, 12.6)], 0, 'mag')]
    grip('poly', 3, 1, 4.2, 2.4, 10.6); B('gun', -1.3, 1.3, 3.4, 4.6, -7, 5, .2); trigger(-3, 3.6); grip('dwood', 3, -20, 4.2, .6, 10, 3.8, False); P('rubber', 5, [(14, 4.6), (24, 4.6), (24, 3), (14, 3)], .6); B('gun', -4.8, -3.6, 8, 14, -13, -10.6, .2); P('gun', .5, [(-12.4, 12), (-11.2, 12), (-11.2, 18), (-12.4, 18)], .1, x=-4.4); B('gun', -4.8, -3.6, 8, 14, 4, 6, .2); P('gun', .5, [(4.4, 12), (5.6, 12), (5.6, 17), (4.4, 17)], .1, x=-4.4); T('gun', [(-4.4 + 1.0 * math.cos(t), 18 + 1.0 * math.sin(t), -11.8) for t in [k * .5 for k in range(13)]], .16)
    meta(sight=18, rear=5, sightx=-4.4, front=[-4.4, 18, -11.8], muzzle=[0, 8, -48], port=[0, 8, 48], left=[-.2, .2, -19], hold='shoulder', back=4, eye=22, right=[0, 1.4, 1], leftgrip=1)
@gun('gas_launcher')
def _():
    C('olive', 3.0, 5.6, -30, -5, bore=2.6, seg=24); C('black', 3.3, 5.6, -31.4, -28.6, bore=2.8, seg=24); C('olive', 4.6, 5.6, -8, 1, 'mag', seg=24); [C('black', 1.35, 5.6 + 2.9 * math.sin(t), -8.3, 1.2, 'mag', x=2.9 * math.cos(t), seg=12) for t in [k * math.pi / 3 for k in range(6)]]; P('gun', 4, [(0, .8), (6, .8), (8, 3), (7, 9), (0, 9.6)], .5); B('gun', -1, 1, 9.4, 11, -26, 5, .2); grip('poly', 3.1, 4.4, 1, 2.6, 10); trigger(.4, .8); grip('dwood', 3, -20, 3, .4, 9, 3.8, False)
    P('poly', 3.4, [(8, 7), (24, 7.4), (25, -4.6), (22, -5), (13, 2), (8, 3)], .8, seg=3); P('rubber', 3.6, [(24, 7.6), (25.8, 7.4), (26.2, -5), (24.4, -5.2)], .4); post(-24, 10.8, 13.4); notch(3, 10.8, 13.4); meta(muzzle=[0, 5.6, -31.4], port=[3, 6, 0], left=[-.2, -1, -19], hold='rifle', back=3.4, eye=20, right=[0, 0, 4.4], leftgrip=1)

# ---------------------------------------------------------------- hands, in gloves, closed round whatever they hold
def limb(chains, voxel=.2, faces=2600, mat='glove'):
    """chains of (x, y, z, radius); melted into one skin"""
    bm = bmesh.new()
    for ch in chains:
        for (a, b) in zip(ch, ch[1:]):
            p, q = Vector(a[:3]), Vector(b[:3]); n = max(2, int((q - p).length / .35))
            for i in range(n + 1): t = i / n; r = a[3] + (b[3] - a[3]) * t; bmesh.ops.create_icosphere(bm, subdivisions=2, radius=r, matrix=Matrix.Translation(p.lerp(q, t)))
    me = bpy.data.meshes.new('h'); bm.to_mesh(me); o = new(me, mat, 'body', 0); bpy.context.view_layer.objects.active = o; bpy.ops.object.select_all(action='DESELECT'); o.select_set(True)
    m = o.modifiers.new('r', 'REMESH'); m.mode = 'VOXEL'; m.voxel_size = voxel; m = o.modifiers.new('s', 'SMOOTH'); m.factor = .5; m.iterations = 5; m = o.modifiers.new('d', 'DECIMATE'); m.ratio = 1
    d = bpy.context.evaluated_depsgraph_get(); k = len(o.evaluated_get(d).data.polygons) * 2; m.ratio = min(1, faces / k); [bpy.ops.object.modifier_apply(modifier=x) for x in ('r', 's', 'd')]; return o
def sleeve(w, e, r0=3.5, r1=5.2, seed=0):
    """from the wrist to the elbow, with folds"""
    w, e = Vector(w), Vector(e); d = (e - w); L = d.length; z = d.normalized(); x = z.cross(Vector((0, 1, 0))).normalized(); y = x.cross(z); bm = bmesh.new(); N, M = 28, 26; rows = []; rnd = np.random.RandomState(seed)
    ph = rnd.rand(6) * 6.28
    for j in range(M + 1):
        t = j / M; r = r0 + (r1 - r0) * t ** .8; row = []
        for i in range(N): a = 2 * math.pi * i / N; f = .16 * math.sin(t * 21 + 1.6 * math.sin(a + ph[0]) + ph[1]) + .12 * math.sin(t * 37 + 2.1 * math.sin(a * 2 + ph[2]) + ph[3]) * (1 - t * .5); row.append(bm.verts.new(w + z * (L * t) + (x * math.cos(a) + y * math.sin(a) * 1.08) * (r + f)))
        rows.append(row)
    for j in range(M):
        for i in range(N): bm.faces.new((rows[j][i], rows[j][(i + 1) % N], rows[j + 1][(i + 1) % N], rows[j + 1][i]))
    bm.faces.new(rows[0]); bm.faces.new(rows[-1]); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); me = bpy.data.meshes.new('s'); bm.to_mesh(me); new(me, 'sleeve', 'sleeve', 0)
def cuff(w, e, r=3.1):
    w, e = Vector(w), Vector(e); z = (w - e).normalized(); bm = bmesh.new(); bmesh.ops.create_cone(bm, cap_ends=True, segments=26, radius1=r * 1.06, radius2=r * .98, depth=3.2, matrix=Matrix.Translation(w + z * .6) @ z.to_track_quat('Z', 'Y').to_matrix().to_4x4()); me = bpy.data.meshes.new('k'); bm.to_mesh(me); new(me, 'pad', 'body', .25)
    bm = bmesh.new(); bmesh.ops.create_cone(bm, cap_ends=True, segments=26, radius1=r * 1.12, radius2=r * 1.12, depth=1.1, matrix=Matrix.Translation(w + z * .7) @ z.to_track_quat('Z', 'Y').to_matrix().to_4x4()); me = bpy.data.meshes.new('k'); bm.to_mesh(me); new(me, 'glove', 'body', .2)
def pads(pts, r=.62):
    for q in pts:
        bm = bmesh.new(); bmesh.ops.create_uvsphere(bm, u_segments=12, v_segments=8, radius=r, matrix=Matrix.Translation(Vector(q[:3]))); me = bpy.data.meshes.new('q'); bm.to_mesh(me); new(me, 'pad', 'body', 0)
def fist(s, trig):
    """round an upright grip that leans back a little: palm behind it, fingers round the front. s: 1 the right hand, -1 the left one"""
    ch = []; W = (1.0 * s, -6.6, 9.4); lean = lambda y: -.26 * y
    for i, y in enumerate((-1.9, -3.9, -5.8, -7.5)):
        if i == 0 and trig: ch.append([(2.7 * s, .2, 3.0, 1.15), (2.75 * s, -.5, .2, 1.0), (2.5 * s, -1.0, -2.0, .92), (1.5 * s, -1.25, -3.6, .84), (.35 * s, -1.3, -4.15, .76)]); continue
        z = lean(y); r = 1.02 - .05 * i; ch.append([(2.7 * s, y + .5, 2.8 + z, r + .12), (2.85 * s, y, -.6 + z, r), (2.2 * s, y - .1, -3.0 + z, r * .96), (0, y - .15, -3.75 + z, r * .93), (-2.0 * s, y - .15, -2.7 + z, r * .88), (-2.35 * s, y - .1, -.7 + z, r * .82)])
    ch.append([(1.5 * s, .3, 4.0, 1.25), (-.6 * s, .5, 3.7, 1.15), (-2.1 * s, -.2, 2.0, 1.02), (-2.5 * s, -.9, -.6, .9)]) # the thumb, over the back
    for x, y, z in ((2.3, .1, 3.6), (2.5, -2.2, 3.9), (2.4, -4.3, 4.2), (2.1, -6.2, 4.6), (1.3, -1.4, 4.7), (1.1, -4.0, 5.3)): ch.append([(x * s, y, z, 1.35), (W[0], W[1] + (y + 3) * .28, W[2] - 2, 1.75), (*W, 2.0)])
    limb(ch); pads([(3.45 * s, y, 2.6 - .26 * y) for y in (.3, -1.6, -3.4, -5.2)], .7); e = (6.2 * s, -21, 34); d = Vector(e) - Vector(W); w = Vector(W) + d.normalized() * 1.6; cuff(w, e); sleeve(w + d.normalized() * 1.2, e, seed=3 if s > 0 else 5)
@gun('hand_r')
def _(): fist(1, True)
@gun('hand_f')
def _(): fist(-1, False)
@gun('hand_l')
def _(): # under the front of a long gun: 0,0,0 is the lowest point of what it carries
    ch = []; W = (-2.6, -4.6, 7.6)
    for i, z in enumerate((-3.3, -1.3, .7, 2.6)):
        r = 1.0 - .04 * abs(i - 1); k = -.5 + .35 * i; ch.append([(-1.2, -1.7, z + .8, r + .25), (1.2, -1.5, z + .2, r + .05), (3.0, -.5, z, r), (3.75, 1.5, z - .2, r * .95), (3.35, 3.4 - .12 * i, z - .4, r * .86)])
    ch.append([(-1.8, -2.0, 4.6, 1.35), (-3.2, -.4, 2.6, 1.2), (-3.75, 1.5, .4, 1.02), (-3.4, 3.1, -1.8, .88)])
    for z in (-2.4, -.4, 1.6, 3.4): ch.append([(-.9, -1.9, z, 1.3), (-1.8, -2.9, 4.6, 1.6), (*W, 1.95)])
    limb(ch); pads([(-1.0 + .1 * i, -3.3, z) for i, z in enumerate((-2.6, -.8, 1.1, 2.9))], .6); e = (-13, -19, 31); d = Vector(e) - Vector(W); w = Vector(W) + d.normalized() * 1.4; cuff(w, e); sleeve(w + d.normalized() * 1.2, e, seed=9)
# things that can be fitted: 0,0,0 is where they sit on the rail, at the muzzle, or under the barrel
@gun('att_red_dot')
def _(): P('black', 2.6, [(-3, 0), (3, 0), (3, 1.1), (-3, 1.1)], .2); cut(P('black', 3.6, [(-1.8, 1), (1.2, 1), (1.6, 4.9), (-1.4, 5.1)], .5), (-1.35, 1.35, 1.5, 4.5, -9, 9)); C('gun', .7, 1.1, -1.4, .2, x=1.7, axis='x', seg=14); META['sight'] = 3.0
@gun('att_scope')
def _(): rings((-3, 3), 0, 3.4, 1.35); scope(-13, 11, 3.4, 1.4)
@gun('att_suppressor')
def _(): C('black', 1.85, 0, -19, 0, bore=.55, seg=24); [C('gun', 1.92, 0, z, z + .5, seg=24) for z in (-18, -3, -1.6)]
@gun('att_gun_light')
def _(): B('black', -1, 1, -.2, 1, -2.6, 2.6, .2); C('black', 1.15, -1.3, -4, 4); C('black', 1.5, -1.3, -6.4, -3.8, bore=1.3); C('dot', 1.2, -1.3, -5.9, -5.7, bev=0)
@gun('att_grip')
def _(): B('gun', -1.1, 1.1, -.6, .6, -2, 2, .2); C('poly', 1.5, -5, -9, -.8, axis='y') if False else V('poly', 1.55, 0, 0, -9.4, -.4); [V('rubber', 1.66, 0, 0, -2.4 - 1.3 * i, -1.9 - 1.3 * i) for i in range(5)]

# ---------------------------------------------------------------- paint and light
def material(name):
    c1, c2, wear, wc, grain = MATS[name]; m = bpy.data.materials.new(name); m.use_nodes = True; n, l = m.node_tree.nodes, m.node_tree.links; b = n['Principled BSDF']; out = n['Material Output']
    def N(t, **k):
        q = n.new(t)
        for a, v in k.items():
            if a.startswith('in_'): q.inputs[a[3:]].default_value = v
            else: setattr(q, a, v)
        return q
    co = N('ShaderNodeTexCoord'); mp = N('ShaderNodeMapping'); l.new(co.outputs['Object'], mp.inputs[0]); wood = name in ('wood', 'dwood'); mp.inputs['Scale'].default_value = (1.2, 1.5, .10) if wood else (.35, .35, .35)
    a = N('ShaderNodeTexNoise', in_Scale=2.2 if wood else 1.1, in_Detail=9, in_Roughness=.62, in_Distortion=1.6 if wood else .3); l.new(mp.outputs[0], a.inputs['Vector']); r = N('ShaderNodeMapRange', in_1=.36, in_2=.64) if False else N('ShaderNodeMapRange'); r.inputs[1].default_value = .36; r.inputs[2].default_value = .66; l.new(a.outputs[0], r.inputs[0])
    mix = N('ShaderNodeMix', data_type='RGBA'); mix.inputs[6].default_value = (*c1, 1); mix.inputs[7].default_value = (*c2, 1); l.new(r.outputs[0], mix.inputs[0]); col = mix.outputs[2]
    g = N('ShaderNodeTexNoise', in_Scale=float(grain) / 3, in_Detail=3); l.new(co.outputs['Object'], g.inputs['Vector']); gm = N('ShaderNodeMapRange'); [setattr(gm.inputs[i], 'default_value', v) for i, v in ((1, .3), (2, .7), (3, .95 if name in ('gun', 'steel', 'black', 'brass', 'copper') else .88), (4, 1.05 if name in ('gun', 'steel', 'black', 'brass', 'copper') else 1.10))]; l.new(g.outputs[0], gm.inputs[0]); mu = N('ShaderNodeMix', data_type='RGBA', blend_type='MULTIPLY'); mu.inputs[0].default_value = 1; l.new(col, mu.inputs[6]); l.new(gm.outputs[0], mu.inputs[7]); col = mu.outputs[2]
    if wear: # worn where hands and holsters touch it: on the edges, and in scratches
        geo = N('ShaderNodeNewGeometry'); bv = N('ShaderNodeBevel', samples=8, in_Radius=.32); d = N('ShaderNodeVectorMath', operation='DOT_PRODUCT'); l.new(geo.outputs['Normal'], d.inputs[0]); l.new(bv.outputs[0], d.inputs[1]); e = N('ShaderNodeMapRange'); [setattr(e.inputs[i], 'default_value', v) for i, v in ((1, .985), (2, .90), (3, 0), (4, 1))]; l.new(d.outputs['Value'], e.inputs[0])
        w = N('ShaderNodeTexNoise', in_Scale=.55, in_Detail=8, in_Roughness=.7); l.new(co.outputs['Object'], w.inputs['Vector']); wr = N('ShaderNodeMapRange'); [setattr(wr.inputs[i], 'default_value', v) for i, v in ((1, .42), (2, .62), (3, 0), (4, wear))]; l.new(w.outputs[0], wr.inputs[0]); k = N('ShaderNodeMath', operation='MULTIPLY'); l.new(e.outputs[0], k.inputs[0]); l.new(wr.outputs[0], k.inputs[1])
        sm = N('ShaderNodeMapping'); sm.inputs['Scale'].default_value = (3, 5, .35); sm.inputs['Rotation'].default_value = (.5, .2, 0); l.new(co.outputs['Object'], sm.inputs[0]); s = N('ShaderNodeTexNoise', in_Scale=2.4, in_Detail=2); l.new(sm.outputs[0], s.inputs['Vector']); sr = N('ShaderNodeMapRange'); [setattr(sr.inputs[i], 'default_value', v) for i, v in ((1, .70), (2, .74), (3, 0), (4, wear * .35))]; l.new(s.outputs[0], sr.inputs[0]); mx = N('ShaderNodeMath', operation='MAXIMUM'); l.new(k.outputs[0], mx.inputs[0]); l.new(sr.outputs[0], mx.inputs[1])
        q = N('ShaderNodeMix', data_type='RGBA'); q.inputs[7].default_value = (*wc, 1); l.new(mx.outputs[0], q.inputs[0]); l.new(col, q.inputs[6]); col = q.outputs[2]
    ao = N('ShaderNodeAmbientOcclusion', samples=12, in_Distance=2.2); ar_ = N('ShaderNodeMapRange'); [setattr(ar_.inputs[i], 'default_value', v) for i, v in ((1, .1), (2, .95), (3, .30), (4, 1))]; l.new(ao.outputs['AO'], ar_.inputs[0]); q = N('ShaderNodeMix', data_type='RGBA', blend_type='MULTIPLY'); q.inputs[0].default_value = 1; l.new(col, q.inputs[6]); l.new(ar_.outputs[0], q.inputs[7]); col = q.outputs[2]
    # the shine that does not move with the eye: brighter where it looks up, a soft line along round things
    geo = N('ShaderNodeNewGeometry'); d = N('ShaderNodeVectorMath', operation='DOT_PRODUCT'); d.inputs[1].default_value = (-.35, .86, .36); bv = N('ShaderNodeBevel', samples=4, in_Radius=.12); l.new(bv.outputs[0], d.inputs[0]); sh = N('ShaderNodeMapRange', interpolation_type='SMOOTHSTEP'); metal = name in ('gun', 'steel', 'black', 'brass', 'copper'); [setattr(sh.inputs[i], 'default_value', v) for i, v in ((1, -.8), (2, .95), (3, .62), (4, 1.45 if metal else 1.22))]; l.new(d.outputs['Value'], sh.inputs[0]); q = N('ShaderNodeMix', data_type='RGBA', blend_type='MULTIPLY'); q.inputs[0].default_value = 1; l.new(col, q.inputs[6]); l.new(sh.outputs[0], q.inputs[7]); col = q.outputs[2]
    if metal:
        pk = N('ShaderNodeMapRange', interpolation_type='SMOOTHSTEP'); [setattr(pk.inputs[i], 'default_value', v) for i, v in ((1, .80), (2, 1.0), (3, 0), (4, .055 if name in ('gun', 'black') else .16))]; l.new(d.outputs['Value'], pk.inputs[0]); q = N('ShaderNodeMix', data_type='RGBA', blend_type='ADD', clamp_result=True); q.inputs[0].default_value = 1; l.new(col, q.inputs[6]); l.new(pk.outputs[0], q.inputs[7]); col = q.outputs[2]
    em = N('ShaderNodeEmission'); l.new(col, em.inputs[0]); l.new(em.outputs[0], out.inputs[0]); return m

def build(name):
    global GROUP, META
    bpy.ops.wm.read_factory_settings(use_empty=True); GROUP = []; META = {}; SETS[name](); mats = {}; parts = []
    for o in GROUP:
        bpy.context.view_layer.objects.active = o; bpy.ops.object.select_all(action='DESELECT'); o.select_set(True)
        if o['bev'] > 0: m = o.modifiers.new('v', 'BEVEL'); m.width = o['bev']; m.segments = o['seg']; m.limit_method = 'ANGLE'; m.angle_limit = math.radians(35); m.use_clamp_overlap = True; bpy.ops.object.modifier_apply(modifier='v')
        me = o.data; me.materials.clear(); k = o['mat']; mats.setdefault(k, None); mats[k] = mats[k] or material(k); me.materials.append(mats[k]); g = o.vertex_groups.new(name=o['part']); g.add(range(len(me.vertices)), 1, 'ADD'); [setattr(p, 'use_smooth', True) for p in me.polygons]
        if o['part'] not in parts: parts.append(o['part'])
    bpy.ops.object.select_all(action='DESELECT'); [o.select_set(True) for o in GROUP]; bpy.context.view_layer.objects.active = GROUP[0]; bpy.ops.object.join(); o = bpy.context.view_layer.objects.active
    m = o.modifiers.new('t', 'TRIANGULATE'); m.keep_custom_normals = True; bpy.ops.object.modifier_apply(modifier='t'); bpy.ops.object.shade_smooth_by_angle(angle=math.radians(38)) if hasattr(bpy.ops.object, 'shade_smooth_by_angle') else None
    return o, parts, dict(META)

def look(o, path, yaw=62, pitch=18, size=(960, 400), samples=16, zoom=1.0, only=None, clear=False, flip=False):
    S = bpy.context.scene; S.render.engine = 'CYCLES'; S.cycles.samples = samples; S.cycles.use_denoising = False; S.render.resolution_x, S.render.resolution_y = size; S.render.film_transparent = clear; S.view_settings.view_transform = 'Standard'
    c = bpy.data.objects.new('c', bpy.data.cameras.new('c')); S.collection.objects.link(c); c.data.type = 'ORTHO'; S.camera = c; v = np.array([w.co[:] for w in o.data.vertices]); mid = Vector((v.min(0) + v.max(0)) / 2); a, b = math.radians(yaw), math.radians(pitch); d = Vector((math.sin(a) * math.cos(b), math.sin(b), math.cos(a) * math.cos(b)))
    c.location = mid + d * 200; z = d.normalized(); x = Vector((0, 1, 0)).cross(z).normalized(); y = z.cross(x); c.rotation_euler = Matrix((x, y, z)).transposed().to_euler(); c.data.clip_end = 1000; q = np.array([[x.dot(Vector(p) - mid), y.dot(Vector(p) - mid)] for p in v]); ext = np.abs(q).max(0) * 2; c.data.ortho_scale = max(ext[0], ext[1] * size[0] / size[1]) * 1.04 / zoom
    w = bpy.data.worlds.new('w'); S.world = w; w.use_nodes = True; w.node_tree.nodes['Background'].inputs[0].default_value = (.35, .38, .42, 1); S.render.filepath = path; bpy.ops.render.render(write_still=True); bpy.data.objects.remove(c)

def bake(o, name, parts, meta_, out, T):
    S = bpy.context.scene; S.render.engine = 'CYCLES'; S.cycles.samples = 20; me = o.data; bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.uv.smart_project(angle_limit=math.radians(50), island_margin=.0025, area_weight=.2, correct_aspect=True); bpy.ops.uv.select_all(action='SELECT')
    bpy.ops.uv.average_islands_scale(); bpy.ops.uv.pack_islands(rotate=True, margin=.0025); bpy.ops.object.mode_set(mode='OBJECT'); img = bpy.data.images.new('bake', T, T, alpha=False)
    for m in me.materials: n = m.node_tree.nodes.new('ShaderNodeTexImage'); n.image = img; m.node_tree.nodes.active = n
    S.render.bake.margin = 5; bpy.ops.object.bake(type='EMIT'); img.filepath_raw = f'{out}/{name}.png'; img.file_format = 'PNG'; img.save()
    g = {i: v.name for i, v in enumerate(o.vertex_groups)}; order = ['body'] + [p for p in parts if p != 'body']; piv = {}
    V = np.array([v.co[:] for v in me.vertices]); of = [order.index(g[v.groups[0].group]) for v in me.vertices]; uv = me.uv_layers.active.data; seen, VV, BB, FF = {}, [], [], []
    for p in order: q = V[np.array(of) == order.index(p)]; piv[p] = (0, 0, 0) if p == 'body' else tuple((q.min(0) + q.max(0)) / 200)
    nor = me.corner_normals
    for p in me.polygons:
        f = []
        for l in p.loop_indices:
            v = me.loops[l].vertex_index; n = nor[l].vector; u = uv[l].uv; k = (v, round(n[0], 2), round(n[1], 2), round(n[2], 2), round(u[0], 4), round(u[1], 4))
            if k not in seen: seen[k] = len(VV); VV.append([*(V[v] / 100), *n, u[0], 1 - u[1]]); BB.append(of[v])
            f.append(seen[k])
        FF.append(f)
    with open(f'{out}/{name}.bin', 'wb') as fh:
        fh.write(struct.pack('>iii', len(order), len(VV), len(FF)))
        for p in order: e = p.encode(); fh.write(struct.pack('>H', len(e)) + e + struct.pack('>ifff', -1 if p == 'body' else 0, *piv[p]))
        fh.write(np.array(VV, '>f4').tobytes()); fh.write(np.array([[b, 0, 0, 0] for b in BB], np.uint8).tobytes()); fh.write(np.array([[255, 0, 0, 0]] * len(BB), np.uint8).tobytes()); fh.write(np.array(FF, '>i4').tobytes()); fh.write(bytes(len(FF)))
    meta_['parts'] = order; json.dump(meta_, open(f'{out}/{name}.json', 'w')); return len(VV)

def icon(o, name, out, part=None):
    from PIL import Image, ImageFilter
    if part: # only the magazine
        bm = bmesh.new(); bm.from_mesh(o.data); d = bm.verts.layers.deform.active; i = o.vertex_groups[part].index; bmesh.ops.delete(bm, geom=[v for v in bm.verts if i not in v[d]], context='VERTS'); bm.to_mesh(o.data); bm.free()
    q = f'{out}/_{name}.png'; look(o, q, 62 if part else 90, 14 if part else 4, (700, 700), 24, clear=True); im = Image.open(q).convert('RGBA'); os.remove(q); im = im.rotate(12 if part else 38, expand=True, resample=Image.BICUBIC); im = im.crop(im.getbbox()); k = 60 / max(im.size); a = np.asarray(im).astype(np.float32) / 255; a[..., :3] = np.clip(a[..., :3] * 1.35 + .02, 0, 1); im = Image.fromarray((a * 255).astype(np.uint8), 'RGBA').resize((max(1, round(im.width * k)), max(1, round(im.height * k))), Image.LANCZOS)
    c = Image.new('RGBA', (64, 64)); c.paste(im, ((64 - im.width) // 2, (64 - im.height) // 2)); al = c.getchannel('A').point(lambda v: 255 if v > 110 else 0); e = al.filter(ImageFilter.MaxFilter(3)); r = Image.new('RGBA', (64, 64), (14, 13, 12, 255)); r.putalpha(e); c.putalpha(al); r.alpha_composite(c); r.save(f'{out}/{name}.png')

def view(name, path, aim, size=(640, 360), hip=(12.5, -14.5, -33)):
    """what the player sees, to get the hands right before the game does it"""
    global GROUP, META
    real = SETS[name]
    def both():
        global GROUP
        real(); m = dict(META); n = len(GROUP); r = m.get('right', [0, 0, 0]); SETS['hand_r'](); stock = 'right' in m and not m.get('leftgrip')
        q = Matrix.Translation(Vector(r)) @ (Matrix.Rotation(math.radians(-38), 4, 'X') if stock else Matrix())
        for o in GROUP[n:]: o.data.transform(q)
        n = len(GROUP); f = m['hold'] == 'pistol' or m.get('leftgrip'); SETS['hand_f' if f else 'hand_l'](); l = Vector(m['left']); q = Matrix.Translation(l) if not (m['hold'] == 'pistol') else Matrix.Translation(Vector((-1.5, 1.4, -1.9))) @ Matrix.Rotation(math.radians(-24), 4, 'Y') @ Matrix.Scale(1.08, 4)
        for o in GROUP[n:]: o.data.transform(q)
        META.clear(); META.update(m)
    SETS['_v'] = both; o, _, m = build('_v'); S = bpy.context.scene; at = Vector((-m.get('sightx', 0), -m['sight'], -(m['eye'] + m.get('rear', 2)))) if aim else Vector(hip)
    o.data.transform(Matrix.Translation(at) @ (Matrix() if aim else Matrix.Rotation(math.radians(3.5), 4, 'Y') @ Matrix.Rotation(math.radians(1.5), 4, 'X')))
    c = bpy.data.objects.new('c', bpy.data.cameras.new('c')); S.collection.objects.link(c); S.camera = c; c.data.sensor_fit = 'VERTICAL'; c.data.angle = math.radians(70); c.data.clip_start = 5; S.render.engine = 'CYCLES'; S.cycles.samples = 16; S.render.resolution_x, S.render.resolution_y = size; S.view_settings.view_transform = 'Standard'
    w = bpy.data.worlds.new('w'); S.world = w; w.use_nodes = True; w.node_tree.nodes['Background'].inputs[0].default_value = (.45, .52, .6, 1); S.render.filepath = path; bpy.ops.render.render(write_still=True)

if __name__ == '__main__':
    what, out = sys.argv[1], sys.argv[2]; names = sys.argv[3:] or [n for n in SETS if not n.startswith(('hand', 'att_'))]; os.makedirs(out, exist_ok=True)
    for n in names:
        if what == 'view': view(n, f'{out}/{n}_hip.png', False); view(n, f'{out}/{n}_aim.png', True); print(n, flush=True); continue
        o, parts, meta_ = build(n); print(n, len(o.data.polygons), 'faces', parts, flush=True)
        if what == 'sheet': look(o, f'{out}/{n}.png')
        if what == 'bake': print(bake(o, n, parts, meta_, out, int(os.environ.get('SIZE', 768))), 'corners', flush=True)
        if what == 'icons': icon(o, n, out)
        if what == 'mags': icon(o, dict(pistol='pistol_magazine', smg='smg_magazine', rifle='rifle_magazine', machine_gun='belt_box', sniper='sniper_magazine')[n], out, 'mag')
