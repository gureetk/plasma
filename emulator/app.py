#!/usr/bin/env python3
"""Drives Plasma on an emulator with a remote's keys, and says what it saw: the text on screen, where focus
is, and pictures of the screen, all in the job's log.  app.py <flow> <package> <new.apk> [old.apk] [abi]"""
import base64, glob, os, re, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET

flow, PKG, NEW = sys.argv[1:4]
OLD = sys.argv[4] if len(sys.argv) > 4 else ""
ABI = sys.argv[5] if len(sys.argv) > 5 else ""
MAIN, HOME = f"{PKG}/ca.gureet.plasma.MainActivity", f"{PKG}/ca.gureet.plasma.HomeActivity"
OVERRIDE = f"{PKG}/ca.gureet.plasma.launcher.HomeButtonService"
BEGAN = time.time()
os.makedirs("shots", exist_ok=True)
results = []


def say(*what):
    print(f"[{time.time() - BEGAN:6.1f}]", *what, flush=True)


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


def add_provider():
    """First-time setup up to a source, sent from "a phone": the TV's own page, asked from the TV."""
    seen, *_ = look("setup-welcome")
    press("ok", after=2)
    look("setup-service")
    press("ok", after=4)
    seen, *_ = look("setup-add-source")
    code = re.search(r"\b([A-Z0-9]{3}) ?([A-Z0-9]{3})\b(?=[^:]*$)", " ".join(w for w in seen.split(" · ") if re.fullmatch(r"[A-Z0-9]{3} ?[A-Z0-9]{3}", w)))
    address = re.search(r"\d+\.\d+\.\d+\.\d+:\d+", seen)
    if not code or not address: raise RuntimeError("no code or address on the screen")
    code, address = code[1] + code[2], address[0]
    page = sh(f"curl -s -m 20 'http://{address}/pair?code={code}&type=xtream'")
    token = re.search(r'name="csrf" value="([^"]+)"', page)
    if not token: raise RuntimeError("no form: " + page[:300])
    form = dict(code=code, csrf=token[1], type="xtream", name="Sample Provider", server="http://10.0.2.2:9100", username="viewer", password="s3cret")
    sent = sh(f"curl -s -m 20 -o /dev/null -w '%{{http_code}}' " + " ".join(f"--data-urlencode '{k}={v}'" for k, v in form.items()) + f" http://{address}/pair")
    check("The phone's form is taken", sent == "200", sent)
    time.sleep(2)
    look("setup-sent")
    press("ok", after=3)
    for _ in range(20):
        seen, focus, *_ = look("setup-loading", picture=False)
        if "Done" in focus and "movies" in seen.lower(): break
        time.sleep(2)
    look("setup-loaded")
    press("ok", after=2)
    look("setup-after")
    sh(f"am force-stop {PKG}")


def home_button(prefix):
    """Home pressed on Plasma's Home resets it; the first press, from elsewhere, brings it back as it was."""
    start()
    seen, top_focus, top_where, _ = look(prefix + "-home-first")
    said = sh(f"cmd package set-home-activity --user 0 {HOME}")
    say("    Plasma as the Home app:", said)
    press("home", after=2)
    look(prefix + "-home-as-app")
    press("down*2", "right*3")
    moved = look(prefix + "-home-moved")
    check("The keys moved focus on Home", moved[2] != top_where, f"{top_focus!r} to {moved[1]!r}")
    press("home", after=2)
    reset = look(prefix + "-home-reset")
    check("Home on Home goes back to how it opens", reset[1] == top_focus and reset[2] == top_where, f"{reset[1]!r} {reset[2]} for {top_focus!r} {top_where}")
    press("down*2", "right*2")
    moved = look(prefix + "-home-moved-again", picture=False)
    say("   ", sh("am start -a android.settings.SETTINGS | tail -1"))
    time.sleep(4)
    say("    in front:", front())
    shot(prefix + "-settings-in-front")
    press("home", after=2.5)
    back = look(prefix + "-home-from-settings")
    check("Home from another app brings Home back as it was left", back[1] == moved[1] and back[2] == moved[2], f"{back[1]!r} for {moved[1]!r}")
    press("home", after=2)
    reset = look(prefix + "-home-reset-again")
    check("The next press resets it", reset[1] == top_focus and reset[2] == top_where, f"{reset[1]!r} for {top_focus!r}")
    return top_focus, top_where


def tab(name):
    """To a tab of the top bar, from Home's start."""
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
        press("down*2", after=2.5)
        look(f"{prefix}-{name}-grid")
        press("right*2", "down", after=3)
        look(f"{prefix}-{name}-moved")
        press("ok", after=3)
        look(f"{prefix}-{name}-page")
        press("back", after=2)
        look(f"{prefix}-{name}-back", picture=False)
    press("home", after=2)


def watch(prefix):
    """A channel on the whole screen: its picture moves, and quick channel changes go on playing."""
    press("home", after=2)
    press("home", after=2)
    look(prefix + "-before-live")
    press("ok", after=4)
    look(prefix + "-live-tv")
    press("ok", after=4)
    look(prefix + "-live-tv-ok")
    press("ok", after=6)
    share = moving(prefix + "-full-screen")
    look(prefix + "-full-screen-tree", picture=False)
    check("The channel's picture moves", share > 0.02, f"{share:.1%} of the screen changed")
    press("chup*3", gap=0.5, after=7)
    share = moving(prefix + "-after-channel-up")
    check("After three quick channel changes, it still moves", share > 0.02, f"{share:.1%}")
    say("   ", sh(f"dumpsys media.audio_flinger | grep -E 'Standby|tracks' | head -6").replace("\n", " "))


def override(prefix):
    """The Home Button Override, with the TV's own launcher as the Home app."""
    homes = sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
    stock = [line.strip() for line in homes.splitlines() if "/" in line and "plasma" not in line and "settings" not in line.lower()]
    say("    the TV's launchers:", stock)
    if not stock: return
    say("   ", sh(f"cmd package set-home-activity --user 0 {stock[0]}"))
    sh(f"settings put secure enabled_accessibility_services {OVERRIDE}; settings put secure accessibility_enabled 1")
    time.sleep(3)
    sh("am start -a android.settings.SETTINGS")
    time.sleep(4)
    press("home", after=4)
    say("    in front:", front())
    shot(prefix + "-override-home")
    check("With the override, Home from another app opens Plasma", PKG in front(), front())
    press("down*2", "right*3", after=1.5)
    shot(prefix + "-override-moved")
    press("home", after=4)
    check("Home on Plasma's Home stays on Plasma", PKG in front(), front())
    shot(prefix + "-override-reset")
    for gap in (0.2, 0.6, 1.2, 2.0):
        press("home*2", gap=gap, after=4)
        check(f"Home twice, {gap} s apart, ends on Plasma", PKG in front(), front())
    shot(prefix + "-override-twice")
    sh("settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0")
    sh(f"cmd package set-home-activity --user 0 {HOME}")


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
if flow == "sample":
    step(install, NEW)
    start(12)
    look("welcome")
    press("right*2", after=0.8)
    look("welcome-skip", picture=False)
    press("ok", after=5)
    step(home_button, "sample")
    step(titles, "sample")
    step(override, "sample")
else:
    step(install, OLD or NEW)
    start(12)
    step(add_provider)
    if OLD:
        start()
        look("old-home")
        step(watch, "old")
        step(install, NEW, True)
    step(home_button, "own")
    step(watch, "own")
    step(titles, "own")
    step(override, "own")

say("Plasma is running:", alive())
say("===== crashes")
crashes = adb("logcat", "-d", "-b", "crash", "-v", "time")
print("\n".join(line[:240] for line in crashes.splitlines()[:120]))
check("No crash of Plasma's", "plasma" not in crashes.lower(), "")
log = adb("logcat", "-d", "-v", "time")
said = [re.sub(r"^\S+ \S+ ", "", l)[:200] for l in log.splitlines() if re.search(r"plasma|/mpv|ffmpeg|ANR in|libmpv", l, re.I) and not re.search(r"chatty|InputDispatcher|I/ActivityTaskManager|uiautomator", l)]
counted = {}
for line in said:
    line = re.sub(r"\(\s*\d+\)", "", line)
    counted[line] = counted.get(line, 0) + 1
print("===== Android's log on Plasma,", len(said), "lines")
for line, times in list(counted.items())[:160]: print(f"{times:4d} {line}")
print("===== results")
for what, ok in results: print("OK " if ok else "BAD", what)
print("===== pictures")
for path in sorted(glob.glob("shots/*.jpg")):
    data = base64.b64encode(open(path, "rb").read()).decode()
    print("PICTURE", os.path.basename(path), len(data))
    for i in range(0, len(data), 8000): print(data[i:i + 8000])
print("END")
