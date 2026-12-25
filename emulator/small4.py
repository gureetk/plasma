#!/usr/bin/env python3
"""A playing channel moved to the small window and back, over and over: whether Plasma goes on answering, whether the
picture plays in both places, and where its threads are when it stands still.
small4.py <package> <abi> <rounds> <Video Decoding> <name>=<apk>...   The first APK gets the source; the others are put over it."""
import base64, glob, os, re, subprocess, sys, time, traceback, urllib.parse
import xml.etree.ElementTree as ET

PKG, ABI, ROUNDS, DECODING = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]
APKS = [a.split("=", 1) for a in sys.argv[5:]]
OTHER = "other/other.apk"
MAIN, HOME = f"{PKG}/ca.gureet.plasma.MainActivity", f"{PKG}/ca.gureet.plasma.HomeActivity"
BEGAN = time.time()
os.makedirs("shots", exist_ok=True)
summary = []


def say(*what):
    print(f"[{time.time() - BEGAN:6.1f} {time.strftime('%H:%M:%S', time.gmtime())}]", *what, flush=True)


def adb(*args, timeout=180):
    try:
        done = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
        return (done.stdout + done.stderr).decode("utf-8", "replace").strip()
    except subprocess.TimeoutExpired:
        return f"(no answer in {timeout} s)"


def sh(command, timeout=60):
    return adb("shell", command, timeout=timeout)


KEYS = dict(up=19, down=20, left=21, right=22, ok=23, back=4, home=3)


def press(*keys, gap=0.35, after=1.2):
    codes = []
    for key in keys:
        name, _, times = key.partition("*")
        codes += [KEYS[name]] * int(times or 1)
    sh(f"; sleep {gap}; ".join(f"input keyevent {c}" for c in codes))
    time.sleep(after)


def grab(name, keep):
    number = f"{len(glob.glob('shots/*.jpg')) + 1:02d}"
    raw = f"/tmp/{name}.png"
    with open(raw, "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
    if keep:
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", raw, "-vf", "scale=640:-2", "-q:v", "6", f"shots/{number}-{name}.jpg"])
        say("   picture", number, name)
    return raw


def moving(name, keep=False, seconds=1.5):
    """How much of the screen changes in a moment, in thousandths."""
    from PIL import Image, ImageChops
    try:
        a = Image.open(grab(name, keep)).convert("L").resize((960, 540)); time.sleep(seconds)
        b = Image.open(grab(name + "-later", False)).convert("L").resize((960, 540))
        return sum(ImageChops.difference(a, b).point(lambda v: 255 if v > 24 else 0).histogram()[255:]) * 1000 / (a.width * a.height)
    except Exception as failed:
        say("   no picture:", failed)
        return -1.0


def tree():
    for _ in range(3):
        said = sh("rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml; echo; cat /data/local/tmp/ui.xml", timeout=40)
        at = said.find("<?xml")
        if at >= 0:
            try:
                return ET.fromstring(said[at:said.rindex(">") + 1])
            except ET.ParseError:
                pass
        time.sleep(1)
    return ET.Element("none")


def words(node):
    own = [t for t in (node.get("content-desc"), node.get("text")) if t]
    return own or [w for child in node for w in words(child)]


def look(name):
    root = tree()
    focused = [n for n in root.iter("node") if n.get("focused") == "true"]
    focus = " / ".join(words(focused[-1]))[:120] if focused else "(nothing)"
    seen = " · ".join(dict.fromkeys(words(root)))
    package = next((n.get("package") for n in root.iter("node")), "?")
    say(f"   {name}: [{package}] focus on “{focus}”: {seen[:400]}")
    return seen, focus, package


def front():
    said = sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity:' | head -1")
    found = re.search(r"(\S+)/(\S+) t\d+", said)
    return f"{found[1]}/{found[2]}" if found else said


def ask(address, request):
    host, port = address.split(":")
    packed = base64.b64encode(request.encode()).decode()
    return sh(f"echo {packed} | base64 -d > /data/local/tmp/request; nc -w 10 {host} {port} < /data/local/tmp/request")


def add_provider():
    press("ok", after=2); press("ok", after=4)
    seen, *_ = look("add-source")
    code = next(w for w in seen.split(" · ") if re.fullmatch(r"[A-Z0-9]{3} [A-Z0-9]{3}", w)).replace(" ", "")
    address = re.search(r"\d+\.\d+\.\d+\.\d+:\d+", seen)[0]
    page = ask(address, f"GET /pair?code={code}&type=xtream HTTP/1.1\r\nHost: {address}\r\nConnection: close\r\n\r\n")
    token = re.search(r'name="csrf" value="([^"]+)"', page)[1]
    form = urllib.parse.urlencode(dict(code=code, csrf=token, type="xtream", name="Sample Provider", server="http://10.0.2.2:9100", username="viewer", password="s3cret"))
    ask(address, f"POST /pair HTTP/1.1\r\nHost: {address}\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: {len(form)}\r\nConnection: close\r\n\r\n{form}")
    time.sleep(2); press("ok", after=3)
    for _ in range(20):
        seen, focus, _ = look("loading")
        if focus.startswith("Done") and "Loading" not in seen: break
        time.sleep(2)
    press("ok", after=2)
    sh(f"am force-stop {PKG}")


def to(label, key="down", most=40):
    """Presses key until what has focus starts with label."""
    for _ in range(most):
        root = tree()
        focused = [n for n in root.iter("node") if n.get("focused") == "true"]
        focus = " / ".join(words(focused[-1])) if focused else ""
        if focus.startswith(label): return True
        press(key, after=0.5)
    say("BAD never got to", label, "but to", focus)
    return False


def decode_with(name):
    """Settings > Playback > Video Decoding, set with the remote."""
    sh(f"am start -n {MAIN}"); time.sleep(8)
    press("home", after=2); press("home", after=2); press("up*3")
    to("Settings", "right", 12); press("ok", after=3)
    to("Playback"); press("ok", after=3)
    to("Video Decoding"); press("ok", after=2)
    look("the choices")
    to(name, "down", 4); press("ok", after=2)
    seen, focus, _ = look("chosen")
    say("Video Decoding:", focus)
    press("back*2", after=2)
    sh(f"am force-stop {PKG}")


def own_log():
    """Plasma's own log, which root can read."""
    adb("root"); time.sleep(3); adb("wait-for-device")
    said = sh(f"cat /data/data/{PKG}/files/logs/plasma-*.log | tail -150", timeout=60)
    print("---- Plasma's own log"); print("\n".join(line[:260] for line in said.splitlines()))


def stood_still():
    """How often Android has found Plasma not answering."""
    return len(re.findall(rf"ANR in {re.escape(PKG)}", adb("logcat", "-d", "-b", "system,main", "-v", "brief")))


def where(pid):
    """Where Plasma's threads are, in Java and in its libraries."""
    say("    root:", adb("root")); time.sleep(3); adb("wait-for-device")
    native = sh(f"debuggerd -b {pid}", timeout=90)
    latest = sh("cat /data/anr/$(ls -t /data/anr | head -1)", timeout=90)
    java = re.split(r"\n\n", latest)
    print("---- its main thread, in Java, as Android found it standing still")
    for block in java:
        if block.startswith('"main"'): print("\n".join(line[:190] for line in block.splitlines()[:70]))
    print("---- its threads in libraries, now")
    shown = 0
    for thread in re.split(r'\n(?="[^"\n]*" sysTid=)', native):
        lines = [l.rstrip() for l in thread.splitlines()]
        head = lines[0]
        if not re.search(r"libmpv|libplayer|libav|MediaCodec|mediandk|libEGL|libGLES", thread) and "plasma" not in head: continue
        shown += 1
        if shown > 40: break
        print(head[:120])
        for l in [l for l in lines[1:] if l.strip().startswith("#")][:26]: print("  " + re.sub(r"\s+pc [0-9a-f]+\s+", " ", l.strip())[:170])


def become_home():
    sh(f"cmd package set-home-activity --user 0 {HOME}"); time.sleep(2)


def rounds_of(name):
    stuck, small, back, went = 0, 0, 0, 0
    for i in range(ROUNDS):
        try:
            press("home", after=2); press("home", after=4)
            if front().startswith("android/"): become_home(); press("back", after=1); press("home", after=5)
            before = moving(f"{name}-{i}-home", keep=i == 0)
            press("down*7", after=2)
            if i == 0: look("apps row")
            still = stood_still()
            press("ok", after=8)
            activities = sh("dumpsys activity activities | grep -E 'PipPlayerActivity' | head -1")
            in_front = front()
            hung = stood_still() > still
            share = moving(f"{name}-{i}-small", keep=i == 0 or hung)
            went += "PipPlayerActivity" in activities
            if not hung: small += share > 0.5
            press("home", after=5)
            hung_back = not hung and stood_still() > still
            again = moving(f"{name}-{i}-back", keep=i == 0 or hung_back)
            if not hung and not hung_back: back += again > 5
            say(f"  {name} round {i}: before {before:.1f}, small window {'up' if 'PipPlayerActivity' in activities else 'not up'} {share:.1f} with {in_front} in front, back {again:.1f} (thousandths of the screen moving)", "STOOD STILL opening it" if hung else "STOOD STILL coming back" if hung_back else "")
            if hung or hung_back:
                stuck += 1
                if stuck <= 2: where(sh(f"pidof {PKG}").split(" ")[0])
                sh(f"am force-stop {PKG}"); time.sleep(1)
                become_home(); press("home", after=12)
        except Exception:
            say("BAD round", i, traceback.format_exc()[-600:])
    said = f"{name}: {ROUNDS} moves: small window up {went}, picture moving in it {small}, back on Home {back}, stood still {stuck}"
    say("RESULT", said); summary.append(said)


say(sh("getprop ro.build.fingerprint"), "takes", sh("getprop ro.product.cpu.abilist"), "| small windows:", "yes" if "picture_in_picture" in sh("pm list features") else "no")
adb("logcat", "-G", "32M"); adb("logcat", "-c")
sh("settings put secure immersive_mode_confirmations confirmed; settings put system screen_off_timeout 1800000; svc power stayon true; settings put global hide_error_dialogs 1")
for at, (name, apk) in enumerate(APKS):
    say("=====", name, apk)
    if at == 0:
        say(adb("install", "--abi", ABI, apk, timeout=300)[-80:])
        sh(f"am start -W -n {MAIN}"); time.sleep(12)
        for _ in range(20):
            if look("first screen")[1].startswith("Set Up"): break
            time.sleep(3)
        time.sleep(3)
        add_provider()
    else:
        sh(f"am force-stop {PKG}")
        say(adb("install", "-r", "-d", "--abi", ABI, apk, timeout=300)[-160:])
    say(sh(f"dumpsys package {PKG} | grep -E 'versionName|primaryCpuAbi' | head -2").replace("\n", " "))
    if at == 0:
        say("another app:", adb("install", OTHER, timeout=120)[-60:], sh("pm disable-user --user 0 com.android.traceur"))
        if DECODING != "Hardware": become_home(); decode_with(DECODING)
    become_home(); sh(f"am force-stop {PKG}"); press("home", after=12)
    adb("logcat", "-c")
    rounds_of(name)
    log = adb("logcat", "-d", "-v", "brief")
    print(f"---- {name}: Plasma's log, each line once")
    counted = {}
    for line in log.splitlines():
        if not re.search(r"plasma|/mpv|ffmpeg|libmpv|ANR in|c2\.|OMX|goldfish|MediaCodec|SurfaceView", line, re.I): continue
        if re.search(r"chatty|InputDispatcher|uiautomator|AccessibilityNodeInfoDumper|MediaProvider|format \d returned error property", line): continue
        line = re.sub(r"\(\s*\d+\)", "", line)[:210]
        line = re.sub(r"0x[0-9a-f]+|\b\d{5,}\b", "#", line)
        counted[line] = counted.get(line, 0) + 1
    for line, times in list(counted.items())[:170]: print(f"{times:4d} {line}")
    own_log()
    print("   decoders:", dict((k, log.count(k)) for k in sorted(set(re.findall(r"(?:allocate|Created component)[^\n]{0,4}\[?\(?([a-zA-Z0-9.]*(?:h264|avc)[a-zA-Z0-9.]*)", log)))))
    print("   mpv:", *[f"{log.count(k)}× {k}" for k in ("Software decoding fallback is disabled", "event: seek", "event: video-reconfig")], sep=" ")
crashes = adb("logcat", "-d", "-b", "crash", "-v", "time")
say("crashes:", "none" if "plasma" not in crashes.lower() else crashes[:4000])
print("===== results")
print("\n".join(summary))
print("===== pictures")
for path in sorted(glob.glob("shots/*.jpg")):
    data = base64.b64encode(open(path, "rb").read()).decode()
    print("PICTURE", os.path.basename(path), len(data))
    for i in range(0, len(data), 8000): print(data[i:i + 8000])
print("END")
