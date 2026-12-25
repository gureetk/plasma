#!/usr/bin/env python3
"""Drives Plasma on an emulator with a remote's keys, and says what it saw: the text on screen, where focus
is, and pictures of the screen, all in the job's log.  app.py <flow> <package> <new.apk> [old.apk] [abi]"""
import base64, glob, os, re, subprocess, sys, time, traceback, urllib.parse
import xml.etree.ElementTree as ET

flow, PKG, NEW = sys.argv[1:4]
OLD = sys.argv[4] if len(sys.argv) > 4 else ""
ABI = sys.argv[5] if len(sys.argv) > 5 else ""
MAIN, HOME = f"{PKG}/ca.gureet.plasma.MainActivity", f"{PKG}/ca.gureet.plasma.HomeActivity"
OVERRIDE = f"{PKG}/ca.gureet.plasma.launcher.HomeButtonService"
BEGAN = time.time()
os.makedirs("shots", exist_ok=True)
results, stock = [], []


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


def check(what, ok, facts=""):
    results.append((what, bool(ok)))
    say("OK " if ok else "BAD", what, f"| {facts}" if facts else "")


KEYS = dict(up=19, down=20, left=21, right=22, ok=23, back=4, home=3, menu=82, chup=166, chdown=167, playpause=85)


def press(*keys, gap=0.35, after=1.2):
    """Presses the remote's keys: "down", or "down*3"."""
    codes = []
    for key in keys:
        name, _, times = key.partition("*")
        codes += [KEYS[name]] * int(times or 1)
    sh(f"; sleep {gap}; ".join(f"input keyevent {c}" for c in codes))
    time.sleep(after)


def shot(name):
    number = f"{len(glob.glob('shots/*.jpg')) + 1:02d}"
    with open("shots/raw.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
    out = f"shots/{number}-{name}.jpg"
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", "shots/raw.png", "-vf", "scale=960:-2", "-q:v", "6", out])
    say("   picture", number, name)
    return out


def tree():
    """What's on the screen as Android's accessibility has it: its nodes, and the one with focus."""
    for _ in range(3):
        said = sh("rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml; echo; cat /data/local/tmp/ui.xml", timeout=40)
        at = said.find("<?xml")
        if at >= 0:
            try:
                return ET.fromstring(said[at:said.rindex(">") + 1])
            except ET.ParseError as failed:
                say("   ", failed)
        time.sleep(1)
    say("    no tree:", said[:200])
    return ET.Element("none")


def words(node):
    own = [t for t in (node.get("content-desc"), node.get("text")) if t]
    return own or [w for child in node for w in words(child)]


def look(name, picture=True):
    """Says what's on the screen and what has focus, and gives them back."""
    if picture: shot(name)
    root = tree()
    focused = [n for n in root.iter("node") if n.get("focused") == "true"]
    focus = " / ".join(words(focused[-1]))[:120] if focused else "(nothing)"
    where = focused[-1].get("bounds") if focused else ""
    seen = " · ".join(dict.fromkeys(words(root)))
    package = next((n.get("package") for n in root.iter("node")), "?")
    say(f"   {name}: [{package}] focus on “{focus}” {where}")
    say(f"      {seen[:900]}")
    return seen, focus, where, package


def front():
    said = sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity:' | head -2")
    return re.sub(r"\s+", " ", said)


def install(apk, update=False):
    said = adb("install", *(["-r"] if update else []), *(["--abi", ABI] if ABI else []), apk, timeout=300)
    check(("Update to " if update else "Install ") + apk, "Success" in said, said[-200:])
    say("   ", sh(f"dumpsys package {PKG} | grep -E 'versionName|versionCode|primaryCpuAbi' | head -3").replace("\n", " "))


def start(wait=8):
    say("   ", sh(f"am start -W -n {MAIN} | grep -E 'Status|TotalTime|Error'").replace("\n", " "))
    time.sleep(wait)


def alive():
    return sh(f"pidof {PKG}")


def moving(name, seconds=2):
    """Two pictures a little apart: whether what's on the screen moves, as a playing channel does."""
    from PIL import Image, ImageChops
    a = Image.open(shot(name)).convert("L")
    time.sleep(seconds)
    b = Image.open(shot(name + "-later")).convert("L")
    changed = sum(ImageChops.difference(a, b).point(lambda v: 255 if v > 24 else 0).histogram()[255:]) / (a.width * a.height)
    return changed


def ask(address, request):
    """Sends an HTTP request to Plasma's page for phones from the TV itself, and gives back the answer."""
    host, port = address.split(":")
    packed = base64.b64encode(request.encode()).decode()
    return sh(f"echo {packed} | base64 -d > /data/local/tmp/request; nc -w 10 {host} {port} < /data/local/tmp/request")


def add_provider():
    """First-time setup up to a source, sent from "a phone": the TV's own page, asked from the TV."""
    look("setup-welcome")
    press("ok", after=2)
    look("setup-service", picture=False)
    press("ok", after=4)
    seen, *_ = look("setup-add-source")
    code = next((w for w in seen.split(" · ") if re.fullmatch(r"[A-Z0-9]{3} [A-Z0-9]{3}", w)), None)
    address = re.search(r"\d+\.\d+\.\d+\.\d+:\d+", seen)
    if not code or not address: raise RuntimeError("no code or address on the screen")
    code, address = code.replace(" ", ""), address[0]
    page = ask(address, f"GET /pair?code={code}&type=xtream HTTP/1.1\r\nHost: {address}\r\nConnection: close\r\n\r\n")
    token = re.search(r'name="csrf" value="([^"]+)"', page)
    if not token: raise RuntimeError("no form: " + page[:300])
    form = urllib.parse.urlencode(dict(code=code, csrf=token[1], type="xtream", name="Sample Provider", server="http://10.0.2.2:9100", username="viewer", password="s3cret"))
    sent = ask(address, f"POST /pair HTTP/1.1\r\nHost: {address}\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: {len(form)}\r\nConnection: close\r\n\r\n{form}")
    check("The phone's form is taken", " 200 " in sent[:20], sent[:60].replace("\r\n", " | "))
    time.sleep(2)
    look("setup-sent")
    press("ok", after=3)
    for _ in range(20):
        seen, focus, *_ = look("setup-loading", picture=False)
        if focus.startswith("Done") and "Loading" not in seen: break
        time.sleep(2)
    look("setup-loaded")
    press("ok", after=2)
    look("setup-after")
    sh(f"am force-stop {PKG}")


def skip_setup():
    press("right*2", after=0.8)
    look("welcome-skip", picture=False)
    press("ok", after=5)


def launchers():
    homes = sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
    return [line.strip() for line in homes.splitlines() if "/" in line and "plasma" not in line and "settings" not in line.lower()]


def home_is():
    return sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1")


def become_home():
    """Plasma as the TV's Home: its launcher turned off on a TV, as Replace Google TV Home does, or chosen as the Home app."""
    global stock
    stock = launchers()
    say("    the launchers:", stock)
    if any("tv" in s.lower() for s in stock):
        for s in stock: say("   ", sh(f"pm disable-user --user 0 {s.split('/')[0]}"))
    else:
        say("   ", sh(f"cmd package set-home-activity --user 0 {HOME}"))
    time.sleep(3)
    check("Plasma is the Home app", PKG in home_is(), home_is())


def give_home_back():
    for s in stock:
        sh(f"pm enable {s.split('/')[0]}")
    if stock: say("   ", sh(f"cmd package set-home-activity --user 0 {stock[0]}"))
    time.sleep(3)
    say("    the Home app:", home_is())


def tasks():
    """Plasma's screens as Android has them: their tasks, to tell one brought back from a new one."""
    return " ".join(re.findall(r"ActivityRecord\{\S+ \S+ \S*plasma\S*/\S+ t\d+[^}]*\}", sh("dumpsys activity activities | grep ActivityRecord")))[:400]


def home_button(prefix, resets=True):
    """Home pressed on Plasma's Home resets it; the first press, from elsewhere, brings it back as it was."""
    press("home", after=2)
    press("home", after=3)
    _, top_focus, top_where, _ = look(prefix + "-home")
    press("down*2", "right*3", after=1.5)
    moved = look(prefix + "-home-moved")
    check("The keys moved focus on Home", moved[1] != top_focus, f"{top_focus!r} to {moved[1]!r}")
    if resets:
        press("home", after=2)
        reset = look(prefix + "-home-reset")
        check("Home on Home goes back to how it opens", reset[1] == top_focus and reset[2] == top_where, f"{reset[1]!r} {reset[2]} for {top_focus!r} {top_where}")
        press("down*2", "right*2", after=1.5)
        moved = look(prefix + "-home-moved-again", picture=False)
    say("    before:", tasks())
    say("   ", sh("am start -a android.settings.SETTINGS | tail -1"))
    time.sleep(4)
    say("    in front:", front())
    shot(prefix + "-settings-in-front")
    say("    behind Settings:", tasks())
    press("home", after=2.5)
    say("    after Home:", tasks())
    back = look(prefix + "-home-from-settings")
    check("Home from another app brings Home back as it was left", back[1] == moved[1] and back[2] == moved[2], f"{back[1]!r} for {moved[1]!r}")
    if resets:
        press("home", after=2)
        reset = look(prefix + "-home-reset-again", picture=False)
        check("The next press resets it", reset[1] == top_focus and reset[2] == top_where, f"{reset[1]!r} for {top_focus!r}")


def tab(name):
    """To a tab of the top bar, from Home's start."""
    press("home", after=2)
    press("home", after=2)
    press("up*3")
    for _ in range(8):
        _, focus, *_ = look(f"tab-{name}", picture=False)
        if focus.startswith(name): break
        press("right", after=0.6)
    press("ok", after=3)


def titles(prefix):
    for name in ("Movies", "Series"):
        tab(name)
        look(f"{prefix}-{name}")
        press("down", after=0.3)
        shot(f"{prefix}-{name}-just-moved")
        time.sleep(2)
        look(f"{prefix}-{name}-grid")
        press("down*3", "right*2", after=3)
        look(f"{prefix}-{name}-moved")
        press("ok", after=3)
        look(f"{prefix}-{name}-page")
        press("back", after=2)
        look(f"{prefix}-{name}-back", picture=False)
    press("home", after=2)


def watch(prefix):
    """A channel on the whole screen: its picture moves, and quick channel changes go on playing."""
    press("home", after=2)
    press("home", after=3)
    share = moving(prefix + "-home-preview")
    look(prefix + "-home-preview", picture=False)
    say(f"    Home's preview: {share:.1%} of the screen changed")
    press("ok", after=5)
    look(prefix + "-live-tv")
    press("ok", after=6)
    look(prefix + "-live-tv-ok")
    press("ok", after=6)
    share = moving(prefix + "-full-screen")
    look(prefix + "-full-screen-tree", picture=False)
    check("The channel's picture moves", share > 0.02, f"{share:.1%} of the screen changed")
    press("chup*3", gap=0.5, after=8)
    share = moving(prefix + "-after-channel-up")
    look(prefix + "-after-channel-up", picture=False)
    check("After three quick channel changes, it still moves", share > 0.02, f"{share:.1%}")
    say("   ", re.sub(r"\s+", " ", sh("dumpsys media.metrics | grep -iE 'codec|mime' | tail -4"))[:500])


def small_window(prefix):
    """A channel playing behind Home, and another app opened from it: it goes on in the small window."""
    press("home", after=2)
    press("home", after=4)
    press("down*7", after=2)
    _, app, *_ = look(prefix + "-apps-row")
    press("ok", after=6)
    say("    in front:", front())
    share = moving(prefix + "-small-window")
    say(f"    with {app!r} opened: {share:.2%} of the screen changed")
    windows = re.sub(r"\s+", " ", sh("dumpsys activity activities | grep -iE 'pinned|pip' | head -5"))[:400]
    say("   ", windows)
    if "picture_in_picture" in sh("pm list features"):
        check("The channel goes on in the small window", "PipPlayerActivity" in windows and share > 0.0005, f"{share:.2%} of the screen changed")
    press("home", after=5)
    share = moving(prefix + "-back-from-small-window")
    check("Back on Home, the channel plays on there", share > 0.005, f"{share:.1%} of the screen changed")


def override(prefix):
    """The Home Button Override, with the TV's own launcher as the Home app."""
    give_home_back()
    sh(f"settings put secure enabled_accessibility_services {OVERRIDE}; settings put secure accessibility_enabled 1")
    time.sleep(3)
    sh("am start -a android.settings.SETTINGS")
    time.sleep(4)
    press("home", after=4)
    shot(prefix + "-override-home")
    check("With the override, Home from another app opens Plasma", PKG in front(), front())
    press("home", after=4)
    press("down*2", "right*3", after=1.5)
    shot(prefix + "-override-moved")
    sh("am start -a android.settings.SETTINGS")
    time.sleep(4)
    press("home", after=4)
    shot(prefix + "-override-as-left")
    press("home", after=4)
    check("Home on Plasma's Home stays on Plasma", PKG in front(), front())
    shot(prefix + "-override-reset")
    for gap in (0.2, 0.6, 1.2, 2.0):
        press("home*2", gap=gap, after=4)
        check(f"Home twice, {gap} s apart, ends on Plasma", PKG in front(), front())
    shot(prefix + "-override-twice")
    sh("settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0")


def step(what, *args):
    say("=====", what.__name__, *args)
    try:
        return what(*args)
    except Exception:
        results.append((what.__name__, False))
        say("BAD", what.__name__, "stopped:", traceback.format_exc()[-900:])
        shot("stopped-" + what.__name__)


say(sh("getprop ro.build.fingerprint"), "takes", sh("getprop ro.product.cpu.abilist"), sh("wm size"), sh("wm density"))
adb("logcat", "-G", "16M")
adb("logcat", "-c")
sh("settings put secure immersive_mode_confirmations confirmed; settings put system screen_off_timeout 1800000; svc power stayon true")
step(install, OLD or NEW)
start(12)
if flow == "sample":
    step(skip_setup)
    step(become_home)
    if OLD:
        step(home_button, "old", False)
        step(install, NEW, True)
        start()
    step(home_button, "new")
    step(titles, "new")
    step(override, "new")
else:
    step(add_provider)
    step(become_home)
    start()
    if OLD:
        step(watch, "old")
        step(install, NEW, True)
        start(10)
        look("updated")
    step(watch, "new")
    step(titles, "new")
    step(home_button, "new")
    step(small_window, "new")

say("Plasma is running:", alive())
say("===== crashes")
crashes = adb("logcat", "-d", "-b", "crash", "-v", "time")
print("\n".join(line[:240] for line in crashes.splitlines()[:120]))
check("No crash of Plasma's", "plasma" not in crashes.lower(), "")
log = adb("logcat", "-d", "-v", "time")
stood = re.findall(rf"(\S+ \S+) E/ActivityManager\(\s*\d+\): ANR in {re.escape(PKG)}", log)
check("Plasma never stood still", not stood, "; ".join(stood))
said = [re.sub(r"^\S+ \S+ ", "", l)[:200] for l in log.splitlines() if re.search(r"plasma|/mpv|ffmpeg|ANR in|libmpv", l, re.I) and not re.search(r"chatty|InputDispatcher|I/ActivityTaskManager|uiautomator|AccessibilityNodeInfoDumper|MediaProvider|PhoneSwitcher|NetworkFactory|GmsAppManager", l)]
counted = {}
for line in said:
    line = re.sub(r"\(\s*\d+\)", "", line)
    counted[line] = counted.get(line, 0) + 1
print("===== Android's log on Plasma,", len(said), "lines")
for line, times in list(counted.items())[:160]: print(f"{times:4d} {line}")
print("===== Plasma's screens, as Android made and closed them")
events = adb("logcat", "-d", "-b", "events", "-v", "time")
for line in [l for l in events.splitlines() if "plasma" in l and re.search(r"[aw]m_(create|new_intent|finish|destroy|restart|relaunch|proc|kill|crash|anr|focused)", l)][-90:]: print(line[:230])
print("===== results")
for what, ok in results: print("OK " if ok else "BAD", what)
print("===== pictures")
for path in sorted(glob.glob("shots/*.jpg")):
    data = base64.b64encode(open(path, "rb").read()).decode()
    print("PICTURE", os.path.basename(path), len(data))
    for i in range(0, len(data), 8000): print(data[i:i + 8000])
print("END")
