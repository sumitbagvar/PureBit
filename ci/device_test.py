"""Installs the APK on an emulator, uses it like a listener would, and keeps screenshots."""
import re, subprocess, sys, time, os, xml.etree.ElementTree as ET
OUT = "shots"; os.makedirs(OUT, exist_ok=True); PKG = "com.sumitbagvar.purebit"; fails = []

def sh(*a, check=False):
    r = subprocess.run(["adb", "shell", *a], capture_output=True, text=True, timeout=120)
    return r.stdout + r.stderr

def shot(n):
    time.sleep(1.2)
    open(f"{OUT}/{n}.png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)

def nodes():
    for _ in range(4):
        m = sh("uiautomator", "dump", "/sdcard/u.xml")
        if "dumped" not in m: print("DUMP", m.strip()[:200], flush=True)
        x = subprocess.run(["adb", "exec-out", "cat", "/sdcard/u.xml"], capture_output=True).stdout.decode("utf8", "ignore")
        try: return list(ET.fromstring(x).iter("node"))
        except ET.ParseError: time.sleep(1)
    return []

def box(n): return list(map(int, re.findall(r"\d+", n.get("bounds"))))

def find(t, exact=True):
    for n in nodes():
        for k in ("text", "content-desc"):
            v = n.get(k) or ""
            if (v == t) if exact else (t in v): return box(n)

def tap(t, exact=True, scroll=0):
    for i in range(scroll + 1):
        b = find(t, exact)
        if b and b[3] - b[1] > 20:
            sh("input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(1.2); return True
        if i < scroll: sh("input", "swipe", "30", "1700", "30", "900", "500"); time.sleep(0.8)
    ok(f"found '{t}'", False); return False

def ok(name, good, detail=""):
    print(("PASS " if good else "FAIL ") + name, detail, flush=True)
    if not good: fails.append(name)

def effects():
    d = sh("dumpsys", "media.audio_flinger")
    part = d.split("Effect Chains")[1:] if "Effect Chains" in d else []
    return d, [l for x in part for l in x.splitlines() if "ynamics" in l or "Session" in l]

def back(): sh("input", "keyevent", "4"); time.sleep(1)

sh("settings", "put", "system", "screen_off_timeout", "1800000")
time.sleep(30)  # a fresh emulator is still mounting storage and starting its launcher
for f in sorted(os.listdir("media")):
    for _ in range(10):
        sh("mkdir", "-p", "/sdcard/Music/Test")
        if subprocess.run(["adb", "push", f"media/{f}", "/sdcard/Music/Test/"]).returncode == 0: break
        time.sleep(5)
sh("content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary"); time.sleep(4)
r = subprocess.run(["adb", "install", "-r", sys.argv[1]], capture_output=True, text=True); ok("install", "Success" in r.stdout, r.stdout + r.stderr)
for p in ("READ_MEDIA_AUDIO", "POST_NOTIFICATIONS"): sh("pm", "grant", PKG, "android.permission." + p)
sh("settings", "put", "global", "hide_error_dialogs", "1")
for _ in range(6):
    if not find("Wait"): break
    tap("Wait"); time.sleep(10)
sh("logcat", "-c")
sh("am", "start", "-W", "-n", PKG + "/.MainActivity"); time.sleep(6)
shot("01-sound")
print("SEEN", [n.get("text") for n in nodes()][:40], flush=True)
ok("app opened", find("अपनी पसंद") is not None or find("साउंड इंजन", False) is not None)
sw = [n for n in nodes() if n.get("checkable") == "true"]
if sw and sw[0].get("checked") != "true":
    b = box(sw[0]); sh("input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(3)
shot("02-sound-on")
d, e = effects(); ok("engine attached to whole phone", bool(e), " | ".join(x.strip() for x in e[:3]))
open(f"{OUT}/flinger-on.txt", "w").write(d)
tap("गर्म"); shot("03-warm"); tap("साफ़"); shot("03b-pure"); tap("मेरी"); shot("03c-mine"); tap("मज़ेदार")
sh("input", "swipe", "30", "1900", "30", "500", "400"); shot("04-sound-lower")
sh("input", "swipe", "30", "1900", "30", "500", "400"); shot("05-sound-end")
tap("बारीक EQ", scroll=6); shot("06-eq")
g = find("आवाज़ की ट्यूनिंग का ग्राफ़")
if g:
    x = g[0] + int((g[2] - g[0]) * 0.23); y = (g[1] + g[3]) // 2 - 25
    sh("input", "swipe", str(x), str(y), str(x), str(y - 170), "500"); shot("07-eq-dragged")
    ok("EQ handle moves", find("सब शून्य") is not None); tap("सब शून्य")
back()
if tap("आवाज़ का रास्ता", scroll=6): shot("08-path-empty"); back()
if tap("ईयरफ़ोन और असर", scroll=6): shot("09-reach"); tap("असर जाँचें"); shot("10-muffled"); time.sleep(5); shot("11-asked"); back()
for _ in range(4): sh("input", "swipe", "30", "500", "30", "1900", "200")
tap("3D आवाज़", scroll=8); shot("11b-3d"); ok("3D turned on", find("घेराव") is not None)
sh("input", "swipe", "30", "1500", "30", "1000", "400"); shot("11c-3d-rooms")
tap("गाने"); time.sleep(3); shot("12-songs")
tap("Lossless 24-96"); time.sleep(4); shot("13-playing-list")
s = sh("dumpsys", "media_session"); ok("own player plays", "state=PLAYING" in s or "state=3" in s)
d, e = effects(); open(f"{OUT}/flinger-own.txt", "w").write(d)
trk = [l.strip() for l in d.splitlines() if re.search(r"\b96000\b", l)]
ok("96 kHz stream reaches Android", bool(trk), " | ".join(trk[:3]))
tap("प्लेयर खोलें", False) if find("प्लेयर खोलें", False) else sh("input", "tap", "400", "2060")
time.sleep(2); shot("14-player")
if find("अगला गाना"):
    tap("अगला गाना"); time.sleep(3); shot("15-next"); tap("आगे के गाने"); shot("16-queue"); back()
    tap("सोने का टाइमर"); shot("17-sleep"); back()
    b = find("kHz", False)
    if b: sh("input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); shot("17b-path"); back()
back()
tap("गाने") if not find("एल्बम") else None
tap("एल्बम"); time.sleep(1); shot("18-albums")
tap("प्लेलिस्ट"); shot("19-playlists")
tap("रेडियो"); shot("20-radio"); tap("Main Mix"); time.sleep(14); shot("21-radio-on")
s = sh("dumpsys", "media_session"); ok("radio plays", "state=PLAYING" in s or "state=3" in s)
sh("input", "tap", "500", "2060"); time.sleep(2); shot("21b-radio-player"); tap("गाने के बोल"); time.sleep(6); shot("21c-lyrics"); back()
tap("आवाज़"); [sh("input", "swipe", "30", "500", "30", "1900", "200") for _ in range(4)]
tap("कान से चुनकर ट्यून करें", scroll=6); shot("22-ear-test")
for i in range(8): tap("A अच्छी" if i % 2 else "B अच्छी")
time.sleep(1); shot("23-ear-done"); ok("ear tuning finishes", find("हो गया, यह आपकी आवाज़ है") is not None)
back()
def lanes(d):
    """Which output each app's track and each effect ended up on."""
    out = []; cur = None
    for l in d.splitlines():
        m = re.match(r"Output thread \S+, name (\S+), .*type \d+ \((\w+)\)", l)
        if m: cur = m.group(1); continue
        if l.startswith("Input thread") or "Historical" in l: cur = None
        if cur and re.match(r"\s+(F|)\s*\d+\s+yes\s", l): out.append(cur + " TRACK " + " ".join(l.split()[:16]))
        if cur and re.search(r"\d+ Effect Chains", l) and not l.strip().startswith("0"): out.append(cur + " CHAINS " + l.strip())
        if cur and "Session State" in l: out.append(cur + " EFFECT")
    return out
def everywhere(name, setup):
    setup(); sh("logcat", "-c"); tap("चालू करें", scroll=3); time.sleep(3)
    print("OTHER", sh("am", "start", "-W", "-a", "android.intent.action.VIEW", "-d", "content://media/external/audio/media/" + mid.group(1), "-t", "audio/flac").replace("\n", " ")[:120])
    time.sleep(13); d = sh("dumpsys", "media.audio_flinger"); open(f"{OUT}/flinger-{name}.txt", "w").write(d)
    lg = [l for l in sh("logcat", "-d", "-v", "brief").splitlines() if "PureBit" in l and ("everywhere" in l or "mute" in l)]
    for l in lg[-6:] + lg[:2]: print("EVERY", name, l[:200])
    for l in lanes(d): print("LANE", name, l)
    print("VOL", name, [l.strip() for l in sh("dumpsys", "audio").splitlines() if "streamVolume" in l][:12:1])
    lv = [(int(m.group(1)), int(m.group(2))) for l in lg for m in [re.search(r"in=(-?\d+)dB out=(-?\d+)dB", l)] if m]
    ok(f"3D for other apps: {name}", any(a > -60 and b > -70 for a, b in lv), str(lv[-3:]))
    shot("25-" + name); back(); time.sleep(1); sh("am", "start", "-n", PKG + "/.MainActivity"); time.sleep(2)
    tap("बंद करें", scroll=2)
sh("input", "keyevent", "127"); time.sleep(1)
mid = re.search(r"_id=(\d+)", sh("content", "query", "--uri", "content://media/external/audio/media", "--projection", "_id"))
sh("pm", "grant", PKG, "android.permission.RECORD_AUDIO"); sh("appops", "set", PKG, "PROJECT_MEDIA", "allow")
for _ in range(4): sh("input", "swipe", "30", "500", "30", "1900", "200")
tap("सभी ऐप में 3D", scroll=8); shot("24b-everywhere")
everywhere("lanes", lambda: None)
def second():
    tap("चालू करें", scroll=2); time.sleep(3); print("HUSH", [l[:160] for l in sh("logcat", "-d", "-v", "brief").splitlines() if "everywhere start" in l][-1:]); shot("25-first-way"); tap("बंद करें", scroll=2); time.sleep(2)
everywhere("volume", second)
v = re.search(r"STREAM_MUSIC:.*?streamVolume:(\d+)", sh("dumpsys", "audio"), re.S); ok("media volume given back", bool(v) and v.group(1) != "0", v.group(1) if v else "")
def third():
    sh("pm", "grant", PKG, "android.permission.DUMP"); time.sleep(3); tap("इसी तरीके से चलाएँ", scroll=4); time.sleep(1)
    for _ in range(3): sh("input", "swipe", "30", "500", "30", "1900", "200")
everywhere("apps", third)
sh("pm", "revoke", PKG, "android.permission.DUMP"); time.sleep(1)
sh("am", "start", "-n", PKG + "/.MainActivity"); time.sleep(3); shot("26-after")
if find("सभी ऐप में 3D") and not find("आवाज़"): back()
tap("English", scroll=8); shot("23b-english-end")
[sh("input", "swipe", "30", "500", "30", "1900", "200") for _ in range(4)]; time.sleep(1); shot("23c-english")
hindi = [n.get("text") for n in nodes() if re.search("[\u0900-\u097f]", (n.get("text") or ""))]
ok("English everywhere on the sound screen", not hindi, str(hindi)); tap("Songs"); shot("23d-english-songs"); tap("Radio"); shot("23e-english-radio")
cpu = sh("top", "-b", "-n", "1", "-p", sh("pidof", PKG).strip()); print("CPU", cpu.strip().splitlines()[-1][:120])
sh("input", "keyevent", "127"); time.sleep(2)
mid = re.search(r"_id=(\d+)", sh("content", "query", "--uri", "content://media/external/audio/media", "--projection", "_id"))
if mid:
    print("OTHER", sh("am", "start", "-W", "-a", "android.intent.action.VIEW", "-d", "content://media/external/audio/media/" + mid.group(1), "-t", "audio/flac").replace("\n", " ")[:300])
    time.sleep(8); shot("24-other-app"); d, e = effects(); open(f"{OUT}/flinger-other.txt", "w").write(d)
    m = re.search(r"Session State Registered Enabled Suspended:\s*\n\s*00000\s+(\d+)\s+(\w)\s+(\w)\s+(\w)", d)
    ok("effect enabled for other apps", bool(m) and m.group(3) == "y", m.group(0).split("\n")[-1].strip() if m else "")
log = sh("logcat", "-d", "-v", "brief"); open(f"{OUT}/logcat.txt", "w").write(log)
crash = [l for l in log.splitlines() if "FATAL EXCEPTION" in l or (PKG in l and "ANR in" in l)]
[print("LOG2", l[:200]) for l in log.splitlines() if "AndroidRuntime" in l and "E/" in l][:20]
ok("no crash", not crash, " ".join(crash[:3]))
for l in log.splitlines():
    if "PureBit" in l or "AndroidRuntime" in l and "E/" in l: print("LOG", l[:300])
print("RESULT", "failed: " + ", ".join(fails) if fails else "all passed"); open(f"{OUT}/result.txt", "w").write("\n".join(fails)); sys.exit(bool(fails))
