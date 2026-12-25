"""Cuts digits off the numbers in the meshes that nobody can see (a quarter of a millimetre on a man), so that the jar gets smaller."""
import struct, sys, glob, numpy as np, zlib
def cut(a, bits):  # rounds to this many bits after the leading one
    i = np.frombuffer(a.astype('>f4').tobytes(), '>u4').astype(np.uint64); d = 23 - bits
    r = ((i + (1 << (d - 1))) >> d) << d; return np.frombuffer(r.astype('>u4').tobytes(), '>f4').astype(np.float32)
b0 = b1 = 0
for f in glob.glob(sys.argv[1] + '/**/*.bin', recursive=True):
    d = open(f, 'rb').read(); bones, verts, faces = struct.unpack('>iii', d[:12]); p = 12
    for _ in range(bones): n = struct.unpack('>H', d[p:p + 2])[0]; p += 2 + n + 16
    e = p + verts * 32
    if len(d) != e + verts * 8 + faces * 13: print('left alone', f); continue
    v = np.frombuffer(d[p:e], '>f4').astype(np.float32).reshape(-1, 8).copy(); w = v.copy()
    fixed = lambda a, s: np.round(a * s) / s
    step = 16384 if '/guns/' in f else 4096
    v[:, :3] = fixed(v[:, :3], step); v[:, 3:6] = fixed(v[:, 3:6], 128); v[:, 6:] = fixed(v[:, 6:], 8192); v += 0.0
    n = d[:p] + v.astype('>f4').tobytes() + d[e:]; b0 += len(zlib.compress(d, 6)); b1 += len(zlib.compress(n, 6)); open(f, 'wb').write(n)
print(b0 >> 10, 'KB to', b1 >> 10, 'KB')
