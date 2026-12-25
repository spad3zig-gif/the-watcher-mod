"""The sounds of loading a gun, from recordings in tgstation (CC BY-SA 3.0). gen_loading.py <folder with gh/tg>"""
import sys, os, json, re; import real_sounds as q
W = 'items/weapons/gun/'; r = q.r; mix = q.mix; A = q.A; R = os.path.join(A, '..')
cloth = lambda k, v=.35: (r('items/handling/cloth/cloth_pickup%d' % k, .9, hi=6000), 0, v)
S = dict(
 load_out=lambda: mix(.62, (r(W + 'general/magazine_remove_full', .92), .05, 1), cloth(1)), load_in=lambda: mix(.75, (r(W + 'general/magazine_insert_full', .95), .02, 1)),
 load_bolt=lambda: mix(.85, (r(W + 'general/bolt_rack', 1.0), 0, 1)), load_pistol_out=lambda: mix(.6, (r(W + 'pistol/mag_release', 1), 0, 1)), load_pistol_in=lambda: mix(.7, (r(W + 'pistol/mag_insert', 1, 0, .8), 0, 1)),
 load_slide=lambda: mix(.55, (r(W + 'pistol/slide_drop', 1), 0, 1)), load_belt=lambda: mix(.8, (r(W + 'l6/l6_rack', .9), 0, 1)), load_shell=lambda: mix(.3, (r(W + 'shotgun/insert_shell', 1), 0, 1)),
 load_round=lambda: mix(.4, (r(W + 'general/mag_bullet_insert', .95), 0, 1)), load_pump=lambda: mix(.65, (r(W + 'shotgun/rack', 1), 0, 1)), load_sniper=lambda: mix(.95, (r(W + 'rifle/bolt_out', 1), 0, 1), (r(W + 'rifle/bolt_in', 1), .36, 1)),
 load_break=lambda: mix(.7, (r(W + 'revolver/load_bullet', .85), 0, 1)))
P = R + '/sounds.json'; d = json.load(open(P)); L = R + '/lang/en_us.json'; l = json.load(open(L))
for n, f in S.items():
    x = f(); x = x / abs(x).max() * .8
    q.subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'f32le', '-ar', str(q.SR), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '3', A + n + '.ogg'], input=x.astype('<f4').tobytes(), check=True)
    d[n] = {'subtitle': 'subtitles.doctor_nowhere.loading', 'sounds': [{'name': 'doctor_nowhere:' + n}]}
l['subtitles.doctor_nowhere.loading'] = 'A gun is loaded'; json.dump(d, open(P, 'w'), ensure_ascii=False); json.dump(l, open(L, 'w'), indent=1, ensure_ascii=False)
