"""Puts what guns.py has baked where the game finds it, and writes the small files that go with guns and magazines."""
import json, os, sys, glob, shutil, subprocess, numpy as np
from PIL import Image
S = sys.argv[1]; R = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src/main/resources'); A = R + '/assets/doctor_nowhere'
for d in ('meshes/guns', 'textures/entity/guns', 'textures/item/guns'): os.makedirs(f'{A}/{d}', exist_ok=True)
js = lambda p, o: (os.makedirs(os.path.dirname(p), exist_ok=True), json.dump(o, open(p, 'w'), separators=(',', ':')))
for f in glob.glob(S + '/b/*.bin'):
    n = os.path.basename(f)[:-4]; shutil.copy(f, f'{A}/meshes/guns/{n}.bin'); shutil.copy(f[:-4] + '.json', f'{A}/meshes/guns/{n}.json'); subprocess.run(['pngquant', '--force', '--quality', '55-88', '--speed', '1', '160', '-o', f'{A}/textures/entity/guns/{n}.png', f[:-4] + '.png'], check=True)
MAGS = dict(pistol_magazine=('Pistol magazine', 'rounds', [' I', ' I', ' N']), smg_magazine=('Submachine gun magazine', 'rounds', ['I ', 'IN', 'I ']), rifle_magazine=('Rifle magazine', 'rounds', ['II', 'II', 'N ']), sniper_magazine=('Sniper magazine', 'sniper_rounds', ['II', 'IN']), belt_box=('Belt box', 'rounds', ['III', 'ICI', 'INI']))
L = A + '/lang/en_us.json'; lang = json.load(open(L)); lang['key.doctor_nowhere.reload'] = 'Load the gun'
for f in glob.glob(S + '/i/*.png'):
    n = os.path.basename(f)[:-4]; shutil.copy(f, f'{A}/textures/item/guns/{n}.png'); m = n in MAGS
    js(f'{A}/models/item/{n}{"" if m else "_icon"}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'doctor_nowhere:item/guns/{n}'}})
    js(f'{A}/items/{n}.json', {'model': {'type': 'minecraft:model', 'model': f'doctor_nowhere:item/{n}'}} if m else {'model': {'type': 'minecraft:select', 'property': 'minecraft:display_context', 'cases': [{'when': 'gui', 'model': {'type': 'minecraft:model', 'model': f'doctor_nowhere:item/{n}_icon'}}], 'fallback': {'type': 'minecraft:model', 'model': f'doctor_nowhere:item/{n}'}}})
for n, (t, r, p) in MAGS.items():
    lang['item.doctor_nowhere.' + n] = t; js(f'{R}/data/doctor_nowhere/recipe/{n}.json', {'type': 'minecraft:crafting_shaped', 'category': 'equipment', 'key': {k: v for k, v in dict(I='minecraft:iron_ingot', N='minecraft:iron_nugget', C='minecraft:leather').items() if any(k in q for q in p)}, 'pattern': p, 'result': {'id': 'doctor_nowhere:' + n, 'count': 1, 'components': {'minecraft:custom_data': {'r': 0}}}})
json.dump(lang, open(L, 'w'), indent=1, ensure_ascii=False)
# fire at the muzzle: a star, a tongue, something plain for brass, and a round dot
T = 128; y, x = np.mgrid[0:64, 0:64] / 31.5 - 1; r = np.hypot(x, y); t = np.arctan2(y, x); rs = np.random.RandomState(4); im = np.zeros((T, T, 4), np.float32)
star = sum(np.exp(-np.abs(((t - a + np.pi) % (2 * np.pi)) - np.pi) * k) * w for a, k, w in [(rs.rand() * 6.28, 5 + rs.rand() * 9, .5 + rs.rand() * .7) for _ in range(9)]); e = np.clip(1.25 * np.exp(-r * 3.2) + star * np.clip(1 - r, 0, 1) ** 1.4 * .85 - .05, 0, 1) * (r < 1)
def fire(e): h = np.clip(e * 1.6, 0, 1); return np.dstack([np.ones_like(e), .42 + .58 * h ** 1.2, .10 + .85 * np.clip(e * 1.5 - .45, 0, 1), np.clip(e * 1.5, 0, 1)])
im[:64, :64] = fire(e); v = (np.mgrid[0:64, 0:64][0]) / 63; tongue = np.clip(np.exp(-np.abs(x) * (3 + 9 * (1 - v))) * v ** .8 * 1.25 - .06, 0, 1); im[:64, 64:] = fire(tongue); im[64:, :] = 1; im[96:, 96:] = 0; y2, x2 = np.mgrid[0:32, 0:32] / 15.5 - 1; im[96:, 96:] = np.dstack([np.ones((32, 32))] * 3 + [np.clip(1.6 - np.hypot(x2, y2) * 1.7, 0, 1)])
Image.fromarray((im * 255).astype(np.uint8), 'RGBA').save(f'{A}/textures/entity/guns/flash.png')
os.makedirs(f'{A}/meshes/guns/far', exist_ok=True)
for f in glob.glob(S + '/far/*.bin'): shutil.copy(f, f'{A}/meshes/guns/far/')
print(sum(os.path.getsize(f) for f in glob.glob(f'{A}/textures/entity/guns/*') + glob.glob(f'{A}/meshes/guns/*')) // 1024, 'KB')
