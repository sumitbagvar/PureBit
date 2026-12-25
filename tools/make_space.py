"""Bakes the 3D sound's ear and room responses into app/src/main/res/raw/space.bin.

Usage: python3 make_space.py <SADIE DFC 48K_24bit folder> <output file>
Ears: SADIE subject 2, diffuse-field compensated (Apache 2.0, via google/resonance-audio).
Room: first and second reflections of a small, furnished listening room, each arriving through
the measured ear response of the direction it comes from.
"""
import glob, os, re, sys
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, sosfilt, minimum_phase

SRC, OUT = sys.argv[1], sys.argv[2]
FS, DIRECT, ROOM = 48000, 256, 2048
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

def direct(v, tone=0.6):
    a, b = even([x[ONSET:] for x in ears(v)], tone); out = np.zeros((2, DIRECT))
    fade = np.r_[np.ones(DIRECT - 48), np.cos(np.linspace(0, np.pi / 2, 48))**2]
    for i, x in enumerate((a, b)): m = min(DIRECT, len(x)); out[i, :m] = x[:m]
    return out * fade

SIZE, ME = np.array([5.2, 4.2, 2.7]), np.array([2.1, 2.1, 1.2])
dark = butter(1, 5200, fs=FS, output="sos"); thin = butter(1, 180, "high", fs=FS, output="sos")
def room(v, dist=1.9, soak=0.62, me=ME):
    ME = me; src = ME + v / np.linalg.norm(v) * dist; out = np.zeros((2, ROOM)); rng = range(-1, 2)
    for i in rng:
        for j in rng:
            for k in rng:
                order = abs(i) + abs(j) + abs(k)
                if not 1 <= order <= 2: continue
                p = np.array([(n * L + (L - s if n % 2 else s)) for n, L, s in zip((i, j, k), SIZE, src)]) - ME
                r = np.linalg.norm(p); t = int((r - dist) / 343 * FS)
                a, b = ears(p); g = dist / r * soak**order
                for e, x in enumerate((a, b)):
                    y = x.copy()
                    for _ in range(order): y = sosfilt(dark, y)
                    y = y[ONSET:] * g; m = min(len(y), ROOM - t)
                    if m > 0: out[e, t:t + m] += y[:m]
    out = sosfilt(thin, out, axis=1); out[:, -400:] *= np.linspace(1, 0, 400)
    return out

sources = {"centre": aim(0), "front30": aim(30), "front45": aim(45), "front60": aim(60)}
bank = []
for name, v in sources.items():
    # The singer's reflections come from a seat slightly off the middle: that small difference
    # between the ears is what moves a centred voice out of the head.
    d, r = direct(v), room(v, me=ME - [0, 0.45, 0] if name == "centre" else ME)
    if name == "centre":  # both ears get the same thing, so the singer stays exactly in the middle
        d[:] = d.mean(0); r[:] = r  # reflections keep their left/right differences
    bank.append((d, r))
d = np.zeros((2, ROOM)); side, high = direct(aim(110)), direct(aim(140, 35))
d[:, :DIRECT] += 0.8 * side; lag = int(0.007 * FS); d[:, lag:lag + DIRECT] += 0.55 * high
r = room(aim(110)); bank.append((np.zeros((2, DIRECT)), r * 0.8 + d))
out = np.concatenate([np.concatenate([d.ravel(), r.ravel()]) for d, r in bank]).astype("<f4")
unit = np.sqrt((bank[1][0]**2).sum() / 2); out /= unit * np.sqrt(2)
out.tofile(OUT); print("onset", ONSET, "floats", out.size, "peak", abs(out).max())
for name, (d, r) in zip(list(sources) + ["surround"], bank):
    print("%-9s direct %.1f dB  room %.1f dB" % (name, *(10 * np.log10(max((x**2).sum(), 1e-9) / unit**2 / 2) for x in (d, r))))
