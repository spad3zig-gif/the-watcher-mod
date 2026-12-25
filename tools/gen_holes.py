"""Bullet holes, a burn, and the smoke that stands over a town. python3 tools/gen_holes.py"""
import os, numpy as np
from PIL import Image
T = os.path.join(os.path.dirname(__file__), '../src/main/resources/assets/doctor_nowhere/textures/entity/')
R = np.random.default_rng(28)

def noise(w, h, cell, wrapy=True):
    gx, gy = max(1, w // cell) + 1, max(1, h // cell)
    g = R.random((gy + 1, gx + 1))
    if wrapy: g[-1] = g[0]
    y, x = np.mgrid[0:h, 0:w]
    fx, fy = x / w * (gx - 1 + 1e-9), y / h * gy
    ix, iy = np.minimum(fx.astype(int), gx - 1), np.minimum(fy.astype(int), gy - 1)
    tx, ty = fx - ix, fy - iy
    tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
    return (g[iy, ix] * (1 - tx) + g[iy, ix + 1] * tx) * (1 - ty) + (g[iy + 1, ix] * (1 - tx) + g[iy + 1, ix + 1] * tx) * ty

def fbm(w, h, cell):
    out, a, t = np.zeros((h, w)), 1.0, 0
    while cell >= 2:
        out += noise(w, h, cell) * a; t += a; a *= 0.55; cell //= 2
    return out / t

def step(a, b, v):
    t = np.clip((v - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)

def ring(ang, n):
    """A ragged edge, the same at both ends of the circle."""
    r = np.zeros_like(ang)
    for k in range(2, 9): r += np.sin(ang * k + R.random() * 6.28) * R.random() / k
    return r

def hole(kind):
    S = 32; y, x = np.mgrid[0:S, 0:S]; x = (x + .5) / S * 2 - 1; y = (y + .5) / S * 2 - 1
    r, a = np.hypot(x, y), np.arctan2(y, x)
    g, al = np.ones((S, S)), np.zeros((S, S))
    e = ring(a, 0)
    if kind == 'stone':  # a dark middle in a shallow pale bowl with cracks running out of it
        bowl = 0.60 + 0.16 * e
        al = 1 - step(bowl - .10, bowl + .06, r)
        g = 0.80 + 0.35 * (y * 0.7 - x * 0.35) + 0.16 * (R.random((S, S)) - .5)
        core = 0.20 + 0.05 * e; g *= step(core - .05, core + .16, r) * .95 + .05
        for _ in range(R.integers(2, 5)):
            t = R.random() * 6.28; d = np.abs(np.angle(np.exp(1j * (a - t + 0.25 * np.sin(r * 7 + t))))) * r
            c = (d < .035) & (r > .3) & (r < .62 + .3 * R.random()); al = np.where(c, .75, al); g = np.where(c, .12, g)
    elif kind == 'wood':  # a round hole, splinters up and down along the grain
        core = 0.27 + 0.03 * e; al = 1 - step(core, core + .10, r); g = step(core - .10, core + .03, r) * .45 + .04
        for _ in range(9):
            t, l, s = R.uniform(-.24, .24), R.uniform(.35, .85), R.choice([-1, 1])
            c = (np.abs(x - t - .06 * np.sin(y * 5 + t * 9)) < .045 * (1 - np.abs(y) / l)) & (y * s > .05) & (np.abs(y) < l)
            al = np.where(c, .9, al); g = np.where(c & (r > core), R.uniform(.75, 1.05), g)
    elif kind == 'earth':  # a soft little crater with the dark, damp soil from below thrown round it
        core = 0.30 + 0.08 * e; g = .30 + .25 * R.random((S, S)) + .25 * step(core, core + .3, r)
        g *= step(core - .3, core + .1, r) * .75 + .25
        al = (1 - step(.35, .95, r + .22 * (R.random((S, S)) - .5))) * .95
    elif kind == 'metal':  # punched: black, with a bright bent rim and scorched paint
        core = 0.30 + 0.03 * e; al = 1 - step(.42, .85, r + .05 * e)
        al *= .55; g = np.full((S, S), .28)
        rim = np.exp(-((r - core - .08) / .07) ** 2); g = np.maximum(g, rim * (1.05 + .45 * (-y))); al = np.maximum(al, rim)
        c = 1 - step(core - .04, core + .03, r); g *= 1 - .96 * c; al = np.maximum(al, c)
    else:  # cloth: a small dark hole and a few threads
        core = 0.24 + 0.07 * e; al = 1 - step(core, core + .07, r); g = np.full((S, S), .05)
        for _ in range(8):
            t = R.random() * 6.28; d = np.abs(np.angle(np.exp(1j * (a - t)))) * r; c = (d < .03) & (r > core * .6) & (r < .5)
            al = np.where(c, .8, al); g = np.where(c, .9, g)
    al = np.where(r > .98, 0, al)
    v = np.clip(g * 255, 0, 255).astype(np.uint8)
    return np.dstack([v, v, v, np.clip(al * 255, 0, 255).astype(np.uint8)])

S = 256; sheet = np.zeros((S, 2 * S, 4), np.uint8)
y, x = np.mgrid[0:S, 0:S]; x = (x + .5) / S * 2 - 1; y = (y + .5) / S * 2 - 1; r, a = np.hypot(x, y), np.arctan2(y, x)
rays = sum(np.sin(a * k + R.random() * 6.28) * R.random() for k in (5, 7, 11, 17, 23, 31)) / 3
n = fbm(S, S, 64)
burn = np.clip(1.25 - r * 1.35 + (n - .5) * 1.1 + rays * .22 * r, 0, 1) * (1 - step(.80, .99, r))
burn = burn * (.72 + .28 * fbm(S, S, 16)); ash = step(.55, .75, fbm(S, S, 32)) * (1 - step(.1, .5, r)) * .32
v = np.clip((.035 + ash) * 255, 0, 255)
sheet[:, :S] = np.dstack([v * 1.05, v * .98, v * .92, np.clip(burn * 1.15, 0, 1) * 255]).clip(0, 255).astype(np.uint8)
for i, k in enumerate(['stone'] * 4 + ['wood'] * 4 + ['earth'] * 4 + ['metal'] * 2 + ['cloth'] * 2):
    h = np.asarray(Image.fromarray(hole(k)).resize((64, 64), Image.NEAREST)); sheet[i // 4 * 64:i // 4 * 64 + 64, S + i % 4 * 64:S + i % 4 * 64 + 64] = h
Image.fromarray(sheet).save(T + 'holes.png')
W, H = 128, 256; n = fbm(W, H, 64); m = fbm(W, H, 32)
u = np.abs((np.mgrid[0:H, 0:W][1] + .5) / W * 2 - 1)
puff = np.clip((n - .16) * 2.3, 0, 1); side = 1 - step(.35, 1.0, u + (m - .5) * .8); side[u > .97] = 0
g = np.clip(.62 + (m - .5) * 1.3 + (n - .5) * .5, 0, 1)
Image.fromarray(np.dstack([g * 255] * 3 + [puff * side * 255]).clip(0, 255).astype(np.uint8)).save(T + 'smoke_column.png')
