"""What an old camcorder sounds like from the inside: hiss, a motor, and the tape slipping. Usage: gen_tape.py"""
import os, json, subprocess, numpy as np
A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/doctor_nowhere/'); SR = 44100; g = np.random.default_rng(1996)

def noise(n, lo, hi, tilt=0.0):
    f = np.fft.rfftfreq(n, 1 / SR); a = np.zeros(len(f)); m = (f > lo) & (f < hi); a[m] = f[m] ** tilt
    x = np.fft.irfft(a * np.exp(2j * np.pi * g.random(len(f))), n); return x / np.abs(x).max()

def save(name, x):
    x = np.clip(x, -1, 1); subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-f', 's16le', '-ar', str(SR), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '4', A + 'sounds/' + name + '.ogg'], input=(x * 32000).astype('<i2').tobytes(), check=True)

n = SR * 6; t = np.arange(n) / SR  # everything in it fits into six seconds a whole number of times, so the loop has no seam
hiss = noise(n, 1800, 12500, -0.25) * (0.36 + 0.03 * np.sin(2 * np.pi * t / 3)) + noise(n, 90, 900, -0.8) * 0.16
motor = sum(np.sin(2 * np.pi * f * t + p) * a for f, a, p in ((60, .10, 0), (120, .07, 1), (180, .03, 2), (357, .018, 0), (714, .012, 1)))
reel = noise(n, 300, 2600, -0.3) * (0.5 + 0.5 * np.sin(2 * np.pi * t * 2.5)) ** 8 * 0.10
save('tape_hiss', (hiss + motor + reel) * 0.8)
for k, s in enumerate((0.42, 0.62, 0.30)):
    n = int(SR * s); t = np.arange(n) / SR; x = noise(n, 700, 9000, -0.3) * 0.8
    gate = np.repeat(g.random(n // 380 + 1) > 0.42, 380)[:n].astype(float); gate = np.convolve(gate, np.ones(40) / 40, 'same')
    warble = np.sin(2 * np.pi * np.cumsum(420 + 900 * np.abs(np.sin(t * 31 + k))) / SR) * 0.22
    env = np.minimum(1, t / 0.004) * np.minimum(1, (s - t) / 0.05)
    thump = np.sin(2 * np.pi * 70 * t) * np.exp(-t * 26) * 0.7
    save(f'tape_glitch{k + 1}', ((x + warble) * gate * 0.75 + thump) * env)
p = A + 'sounds.json'; d = json.load(open(p))
d['tape_hiss'] = {'sounds': [{'name': 'doctor_nowhere:tape_hiss'}]}
d['tape_glitch'] = {'sounds': [{'name': f'doctor_nowhere:tape_glitch{k}'} for k in (1, 2, 3)]}
json.dump(d, open(p, 'w'), separators=(',', ':'), ensure_ascii=False)
