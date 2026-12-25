#!/usr/bin/env python3
"""Home pressed over and over with Home Button Override on: whether Plasma or the TV's own Home ends up in front,
and what Android did in between where it's the TV's. Once as the emulator is, and once with its processor kept
busy, as a slower TV.  presses.py <package> <abi> <name>=<apk>..."""
import re, subprocess, sys, time

PKG, ABI = sys.argv[1:3]
APKS = [a.split("=", 1) for a in sys.argv[3:]]
MAIN = f"{PKG}/ca.gureet.plasma.MainActivity"
OVERRIDE = f"{PKG}/ca.gureet.plasma.launcher.HomeButtonService"
SETTINGS = "am start -a android.settings.SETTINGS"
BEGAN = time.time()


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


def front():
    said = sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity:' | head -1")
    found = re.search(r"(\S+)/(\S+) t\d+", said)
    return found[1] if found else said


def ready(settle):
    """Plasma's Home in front, with nothing left going on."""
    for _ in range(4):
        if front() == PKG: break
        sh(f"am start -n {MAIN}")
        time.sleep(3)
    time.sleep(settle)


def timeline(since):
    wanted = r"wm_(set_resumed|resume_activity|restart|on_resume|on_top_resumed|pause|on_paused|stop|on_stop|new_intent|task_to_front|create|finish)|am_(proc_start|kill|freeze)"
    for line in adb("logcat", "-d", "-b", "events", "-v", "time", "-t", since).splitlines():
        if re.search(wanted, line) and re.search(r"plasma|launcher", line): print("      ", re.sub(r"\(\s*\d+\)", "", line)[:200])


def now():
    return sh("date '+%m-%d %H:%M:%S.000'")


def presses(times, gap):
    """Presses of Home, gap seconds apart, and when each was sent."""
    return sh(f"; sleep {gap}; ".join(["date +%T.%N; input keyevent 3"] * times) + "; date +%T.%N").replace("\n", " ")


def series(name, what, times, gap, wait=4, rounds=6):
    global shown
    good = 0
    for _ in range(rounds):
        ready(2.5)
        since = now(); sent = presses(times, gap); time.sleep(wait)
        ended = front()
        good += ended == PKG
        if ended != PKG and shown < 3:
            shown += 1
            say(f"{what} ({sent}) ends on {ended}:"); timeline(since)
            sh("input keyevent 3"); time.sleep(wait)
            say("  after another press:", front())
    said = f"{name}: {what}: {good} of {rounds} end on Plasma"
    say("RESULT", said); summary.append(said)


def opened_after(name, delay, rounds=4):
    """Home pressed in an app, and another app opened as soon as Plasma is up: it stays."""
    good = 0
    for _ in range(rounds):
        ready(1); sh(SETTINGS); time.sleep(3)
        sh(f"input keyevent 3")
        for _ in range(40):
            if front() == PKG: break
        time.sleep(delay)
        sh(SETTINGS); time.sleep(4)
        good += front() != PKG and "launcher" not in front()
    said = f"{name}: an app opened {delay} s after Home has Plasma up: stays {good} of {rounds}"
    say("RESULT", said); summary.append(said)


say(sh("getprop ro.build.fingerprint"), "| double tap of Home:", sh("cmd overlay lookup android android:integer/config_doubleTapOnHomeBehavior"), "| long:", sh("cmd overlay lookup android android:integer/config_longPressOnHomeBehavior"))
sh("settings put secure immersive_mode_confirmations confirmed; settings put system screen_off_timeout 1800000; svc power stayon true")
adb("logcat", "-G", "16M")
summary = []
# The emulator's own setup is its Home until it's done, and Android then asks which app Home should be.
for _ in range(40):
    home = sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1")
    if "setup" not in home and "Resolver" not in home: break
    time.sleep(5)
say("Home before Plasma:", home)
STOCK = home
for name, apk in APKS:
    shown = 0
    say("=====", name, apk)
    adb("uninstall", PKG)
    say(adb("install", "--abi", ABI, apk, timeout=300)[-60:])
    sh(f"am start -W -n {MAIN}"); time.sleep(12)
    for key in (22, 22, 23): sh(f"input keyevent {key}"); time.sleep(0.8)
    time.sleep(5)
    sh(f"cmd package set-home-activity --user 0 {STOCK}")
    sh(f"settings put secure enabled_accessibility_services {OVERRIDE}; settings put secure accessibility_enabled 1")
    time.sleep(3)
    say(sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1"), "|", re.sub(r"\s+", " ", sh("dumpsys accessibility | grep -iE 'Bound services|Enabled services' | head -4"))[:300])
    series(name, "once", 1, 0)
    for gap in (0.05, 0.1, 0.2, 0.4, 0.8, 1.5): series(name, f"twice, {gap} s apart", 2, gap)
    series(name, "five times, 0.2 s apart", 5, 0.2, rounds=4)
    opened_after(name, 0); opened_after(name, 0.5)
    # A slower TV: more to do than the processor can.
    busy = subprocess.Popen(["adb", "shell", "for i in 1 2 3 4 5 6 7 8 9 10; do timeout 900 sh -c 'while :; do :; done' & done; wait"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(5)
    say("busy:", re.sub(r"\s+", " ", sh("cat /proc/loadavg")))
    slow = f"{name}, busy"
    series(slow, "once", 1, 0, wait=7)
    for gap in (0.05, 0.2, 0.4, 0.8, 1.5, 2.5): series(slow, f"twice, {gap} s apart", 2, gap, wait=7)
    series(slow, "five times, 0.2 s apart", 5, 0.2, wait=7, rounds=4)
    opened_after(slow, 0)
    sh("pkill -f 'while :; do :; done'"); busy.terminate()
    time.sleep(3)
    sh("settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0")
crashes = adb("logcat", "-d", "-b", "crash", "-v", "time")
say("crashes:", "none" if "plasma" not in crashes.lower() else crashes[:3000])
print("===== results")
print("\n".join(summary))
print("END")
