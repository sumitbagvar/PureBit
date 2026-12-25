"""Bakes the 3D sound's ear and room responses into app/src/main/res/raw/space.bin.

Usage: python3 make_space.py <SADIE DFC 48K_24bit folder> <output file>
Ears: SADIE subject 2, diffuse-field compensated (Apache 2.0, via google/resonance-audio).
Rooms: early reflections of a studio, a theatre and a concert hall, each arriving through the
measured ear response of the direction it comes from. The long tail is made in the app.
"""
import glob, os, re, sys
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, sosfilt, minimum_phase

SRC, OUT = sys.argv[1], sys.argv[2]
FS, DIRECT, ROOM = 48000, 256, 1792
grid = {}
for f in glob.glob(SRC + "/azi_*_ele_*_DFC.wav"):
    a, e = re.search(r"azi_([\d.,-]+)_ele_([\d.,-]+)_DFC", f).groups()
    grid[(float(a.replace(",", ".")), float(e.replace(",", ".")))] = f
keys = np.array(list(grid)); az, el = np.radians(keys[:, 0]), np.radians(keys[:, 1])
units = np.c_[np.cos(el) * np.cos(az), np.cos(el) * np.sin(az), np.sin(el)]  # x front, y left, z up

def load(v):
    k = tuple(keys[np.argmax(units @ (v / np.linalg.norm(v)))])
    _, x = wavfile.read(grid[k]); x = x.astype(float)
    return x / 2**31  # left ear, right ear

def ears(v):
    """Near and far ear for a source; both sides of the head averaged so left and right match."""
    v = np.asarray(v, float); a = load(v); b = load(v * [1, -1, 1])
    return (a[:, 0] + b[:, 1]) / 2, (a[:, 1] + b[:, 0]) / 2

def aim(azimuth, elevation=0.0, r=1.0):
    a, e = np.radians(azimuth), np.radians(elevation)
    return r * np.array([np.cos(e) * np.cos(a), np.cos(e) * np.sin(a), np.sin(e)])

n0, f0 = ears(aim(90)); print("near/far energy at 90 deg: %.1f dB" % (10 * np.log10((n0**2).sum() / (f0**2).sum())))
ONSET = min(np.argmax(np.abs(ears(aim(d))[0]) > 0.15 * np.abs(ears(aim(d))[0]).max()) for d in (30, 60, 90, 110)) - 4

def even(pair, strength):
    """Pulls a direction's broad tone towards neutral, keeping the differences between the ears."""
    n = 4096; H = [np.fft.rfft(p, n) for p in pair]; f = np.fft.rfftfreq(n, 1 / FS)
    p = sum(abs(h)**2 for h in H); s = np.empty_like(p)
    c = np.r_[0, np.cumsum(p)]
    for i, x in enumerate(f):
        lo, hi = np.searchsorted(f, [x / 1.3, x * 1.3]); hi = max(hi, lo + 1); s[i] = (c[hi] - c[lo]) / (hi - lo)
    ref = s[(f > 300) & (f < 3000)].mean()
    g = np.clip(np.sqrt(ref / s), 0.4, 2.5) ** strength; g[f < 150] = g[np.searchsorted(f, 150)]
    ir = minimum_phase(np.fft.irfft(np.r_[g], n)[np.r_[-n // 2:n // 2]][1:], method="homomorphic", half=False)[:160]
    return [np.convolve(p, ir)[:len(p) + 100] for p in pair]

def direct(v, tone=0.25):
    a, b = even([x[ONSET:] for x in ears(v)], tone); out = np.zeros((2, DIRECT))
    fade = np.r_[np.ones(DIRECT - 48), np.cos(np.linspace(0, np.pi / 2, 48))**2]
    for i, x in enumerate((a, b)): m = min(DIRECT, len(x)); out[i, :m] = x[:m]
    return out * fade

dark = butter(1, 6000, fs=FS, output="sos"); thin = butter(1, 160, "high", fs=FS, output="sos")
def room(v, size, me, dist, keep):
    size, me = np.array(size), np.array(me)
    src = me + v / np.linalg.norm(v) * dist; out = np.zeros((2, ROOM)); rng = range(-2, 3)
    for i in rng:
        for j in rng:
            for k in rng:
                order = abs(i) + abs(j) + abs(k)
                if not 1 <= order <= 3: continue
                p = np.array([(n * L + (L - s if n % 2 else s)) for n, L, s in zip((i, j, k), size, src)]) - me
                r = np.linalg.norm(p); t = int((r - dist) / 343 * FS)
                if t >= ROOM - 64: continue
                a, b = ears(p); g = dist / r * keep**order
                for e, x in enumerate((a, b)):
                    y = x.copy()
                    for _ in range(order): y = sosfilt(dark, y)
                    y = y[ONSET:] * g; m = min(len(y), ROOM - t); out[e, t:t + m] += y[:m]
    out = sosfilt(thin, out, axis=1); out[:, -300:] *= np.linspace(1, 0, 300)
    return out

def mix(*parts):
    """Several directions at once, each a little later than the last so they do not fuse."""
    d = np.zeros((2, ROOM))
    for v, gain, ms in parts:
        x = direct(v); lag = int(ms * FS / 1000); d[:, lag:lag + DIRECT] += gain * x
    return d

ROOMS = {
    # name: size, seat, distance to the stage, how lively, front angle, what surrounds the listener
    "studio": ((5.2, 4.2, 2.7), (2.1, 1.75, 1.2), 1.9, 0.66, 35,
               [(aim(105), .8, 0), (aim(140, 35), .5, 7)]),
    "theatre": ((9, 7.5, 4.6), (4.6, 3.3, 1.3), 3.2, 0.80, 50,
                [(aim(95), .62, 0), (aim(145), .62, 9), (aim(60, 45), .5, 5), (aim(130, 45), .5, 13)]),
    "concert": ((15, 12, 8), (6.5, 5.2, 1.5), 5.0, 0.86, 60,
                [(aim(85, 20), .55, 0), (aim(120), .6, 6), (aim(160, 20), .55, 15), (aim(90, 60), .55, 11)]),
}
unit = np.sqrt((direct(aim(35))**2).sum()); bank = []
for name, (size, seat, dist, keep, angle, around) in ROOMS.items():
    middle = [size[0] and seat[0], size[1] / 2, seat[2]]
    centre = (direct(aim(0)), room(aim(0), size, seat, dist, keep))
    centre[0][:] = centre[0].mean(0)
    front = (direct(aim(angle)), room(aim(angle), size, middle, dist, keep))
    surround = (np.zeros((2, DIRECT)), mix(*around) + 0.7 * room(aim(110), size, middle, dist * .7, keep))
    for part, (d, r) in (("centre", centre), ("front", front), ("around", surround)):
        d, r = d / unit, r / unit; bank += [d.ravel(), r.ravel()]
        lr = 10 * np.log10((r[0]**2).sum() / (r[1]**2).sum())
        print("%-8s %-7s direct %5.1f dB  room %5.1f dB  room near/far %+.1f dB" % (name, part, *(10 * np.log10(max((x**2).sum(), 1e-9)) for x in (d, r)), lr))
np.concatenate(bank).astype("<f4").tofile(OUT); print("floats", sum(map(len, bank)))
