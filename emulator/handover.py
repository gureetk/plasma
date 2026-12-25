#!/usr/bin/env python3
"""Plasma as the TV's Home, opened as an app as well, over and over: whether the channel at the top of Home plays on as
one of its two screens gives way to the other, after an update too, and whether it stops once Plasma is left.
handover.py <package> <abi> <rounds> <name>=<apk>...   The first APK gets the source; the others are put over it, as an update."""
import base64, glob, os, re, subprocess, sys, time, traceback, urllib.parse
import xml.etree.ElementTree as ET

PKG, ABI, ROUNDS = sys.argv[1], sys.argv[2], int(sys.argv[3])
APKS = [a.split("=", 1) for a in sys.argv[4:]]
OTHER = "ca.gureet.other/android.app.Activity"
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


def own_log():
    """Plasma's own log, which root can read."""
    adb("root"); time.sleep(3); adb("wait-for-device")
    said = sh(f"cat /data/data/{PKG}/files/logs/plasma-*.log | grep -vE 'ffmpeg|The line before' | tail -120", timeout=60)
    print("---- Plasma's own log"); print("\n".join(line[:260] for line in said.splitlines()))


def stood_still():
    """How often Android has found Plasma not answering."""
    return len(re.findall(rf"ANR in {re.escape(PKG)}", adb("logcat", "-d", "-b", "system,main", "-v", "brief")))


def become_home():
    """Plasma as the TV's Home: its launchers turned off on a TV, as Replace Google TV Home does, or chosen as the Home app."""
    homes = sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
    others = sorted({w.split("/")[0] for w in homes.split() if "/" in w and not w.startswith((PKG + "/", "com.android.settings/", "com.android.tv.settings/"))})
    if TV:
        for package in others: sh(f"pm disable-user --user 0 {package}")
    sh(f"cmd package set-home-activity --user 0 {HOME}"); time.sleep(3)
    say("   Home is", sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1"), "| the others:", others)


def first_screen():
    """Set Up Plasma with focus, however long the first start takes."""
    for _ in range(20):
        _, focus, _ = look("first screen")
        if focus.startswith("Set Up"): return time.sleep(3)
        time.sleep(3)


def sound():
    """How many of Plasma's players are playing, as Android counts them."""
    uid = re.search(r"(?:userId|appId)=(\d+)", sh(f"dumpsys package {PKG} | grep -E 'userId=|appId=' | head -1"))[1]
    return len(re.findall(rf"u/pid:{uid}/\d+ state:started", sh("dumpsys audio")))


def plays(name, keep=False):
    """How much of the screen moves now and five seconds on, and whether Plasma is standing still."""
    first = moving(name, keep); time.sleep(5); later = moving(name + "-on", False)
    return first, later


def verdict(name, what, tries):
    good = sum(1 for first, later in tries if min(first, later) > 1)
    said = f"{name}: {what}: the picture plays on {good} of {len(tries)} times (thousandths of the screen moving: " + ", ".join(f"{a:.0f} and {b:.0f}" for a, b in tries) + ")"
    say("RESULT", said); summary.append(said)


def opened_first_as_an_app():
    """Plasma started afresh as an app, as it is after an update, with another app in front before it."""
    sh(f"am start -n {OTHER}"); time.sleep(4)
    sh(f"am force-stop {PKG}"); time.sleep(3)
    sh(f"am start -n {MAIN}"); time.sleep(12)
    return front().split(".")[-1]


def as_an_app(name):
    """Opened as an app, and Home pressed: the screen as the TV's Home takes over from the one as an app."""
    opened, home = [], []
    for i in range(ROUNDS):
        first = opened_first_as_an_app()
        opened.append(plays(f"{name}-{i}-app", i == 0))
        press("home", after=6)
        home.append(plays(f"{name}-{i}-home", i == 0))
        say(f"  {name} round {i}: {first} {opened[-1]}, then {front().split('.')[-1]} {home[-1]}")
    verdict(name, "opened as an app", opened)
    verdict(name, "Home pressed after that", home)


def from_full_screen(name):
    """The channel full screen in Plasma opened as an app, and Home pressed."""
    full, home = [], []
    for i in range(2):
        first = opened_first_as_an_app()
        to("Live TV", "down", 3); press("ok", after=4); press("ok", after=6)
        full.append(plays(f"{name}-{i}-full", i == 0))
        press("home", after=6)
        home.append(plays(f"{name}-{i}-from-full", i == 0))
        say(f"  {name} full screen {i}: {first} {full[-1]}, then {front().split('.')[-1]} {home[-1]}")
    verdict(name, "full screen as an app", full)
    verdict(name, "Home pressed from full screen", home)


def left(name):
    """Another app opened over Home, and over Plasma as an app that takes over from it: the channel stops."""
    said = []
    for i in range(2):
        press("home", after=2); press("home", after=5)
        if i: sh(f"am start -n {MAIN}"); time.sleep(5)
        here = sound()
        sh("am start -a android.settings.SETTINGS"); time.sleep(6)
        said.append(f"{here} playing on Plasma, {sound()} once Settings is open")
    said = f"{name}: Plasma left: " + "; ".join(said)
    say("RESULT", said); summary.append(said)


def updated(name, apk):
    """The new version put over the old one. Its updater then opens it as an app; here, this does. Then Home."""
    sh(f"am start -n {OTHER}"); time.sleep(4)
    say(adb("install", "-r", "-d", "--abi", ABI, apk, timeout=300)[-160:]); time.sleep(6)
    sh(f"am start -n {MAIN}"); time.sleep(14)
    first = front().split(".")[-1]
    after = plays(f"{name}-updated", True)
    press("home", after=6)
    home = plays(f"{name}-updated-home", True)
    say(f"  after the update: {first}, then {front().split('.')[-1]}")
    verdict(name, "after the update", [after])
    verdict(name, "Home pressed after the update", [home])


TV = "leanback" in sh("pm list features")
say(sh("getprop ro.build.fingerprint"), "takes", sh("getprop ro.product.cpu.abilist"), "| a TV:", TV)
adb("logcat", "-G", "32M"); adb("logcat", "-c")
sh("settings put secure immersive_mode_confirmations confirmed; settings put system screen_off_timeout 1800000; svc power stayon true; settings put global hide_error_dialogs 1")
for at, (name, apk) in enumerate(APKS):
    say("=====", name, apk)
    if at == 0:
        say(adb("install", "--abi", ABI, apk, timeout=300)[-80:])
        sh(f"am start -W -n {MAIN}"); time.sleep(12)
        first_screen()
        add_provider()
        say("another app:", adb("install", "other/other.apk", timeout=120)[-60:])
        become_home(); sh(f"am force-stop {PKG}"); press("home", after=14)
    else:
        updated(name, apk)
    say(sh(f"dumpsys package {PKG} | grep -E 'versionName|versionCode|primaryCpuAbi' | head -3").replace("\n", " "))
    as_an_app(name)
    from_full_screen(name)
    left(name)
    print("---- Plasma's screens, as Android made and closed them")
    for line in adb("logcat", "-d", "-b", "events", "-v", "time").splitlines():
        if re.search(r"wm_(create|finish|destroy)_activity|am_(proc_start|kill|anr|crash)", line) and "plasma" in line: print("  ", re.sub(r"\(\s*\d+\)", "", line)[:190])
    adb("logcat", "-b", "events", "-c")
    own_log()
crashes = adb("logcat", "-d", "-b", "crash", "-v", "time")
say("crashes:", "none" if "plasma" not in crashes.lower() else crashes[:4000])
say("stood still:", stood_still())
print("===== results")
print("\n".join(summary))
print("===== pictures")
for path in sorted(glob.glob("shots/*.jpg")):
    data = base64.b64encode(open(path, "rb").read()).decode()
    print("PICTURE", os.path.basename(path), len(data))
    for i in range(0, len(data), 8000): print(data[i:i + 8000])
print("END")
