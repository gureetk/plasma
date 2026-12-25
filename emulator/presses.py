#!/usr/bin/env python3
"""Home pressed twice, over and over, with Home Button Override on: whether Plasma or the TV's own Home ends up in
front, and what Android did in between where it's the TV's.  presses.py <package> <abi> <name>=<apk>..."""
import re, subprocess, sys, time

PKG, ABI = sys.argv[1:3]
APKS = [a.split("=", 1) for a in sys.argv[3:]]
MAIN = f"{PKG}/ca.gureet.plasma.MainActivity"
OVERRIDE = f"{PKG}/ca.gureet.plasma.launcher.HomeButtonService"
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
    wanted = r"wm_(set_resumed|resume_activity|restart|on_resume|on_top_resumed|pause|on_paused|stop|on_stop|new_intent|task_to_front|create|finish)|input_focus|am_(proc_start|kill|freeze)"
    for line in adb("logcat", "-d", "-b", "events", "-v", "time", "-t", since).splitlines():
        if re.search(wanted, line) and re.search(r"plasma|launcher|focus", line): print("      ", re.sub(r"\(\s*\d+\)", "", line)[:200])


def now():
    return sh("date '+%m-%d %H:%M:%S.000'")


def pair(gap):
    """Two presses, gap seconds apart, and when each was sent."""
    return sh(f"date +%T.%N; input keyevent 3; sleep {gap}; date +%T.%N; input keyevent 3; date +%T.%N").replace("\n", " ")


say(sh("getprop ro.build.fingerprint"), "| double tap of Home:", sh("cmd overlay lookup android android:integer/config_doubleTapOnHomeBehavior"), "| long:", sh("cmd overlay lookup android android:integer/config_longPressOnHomeBehavior"))
sh("settings put secure immersive_mode_confirmations confirmed; settings put system screen_off_timeout 1800000; svc power stayon true")
adb("logcat", "-G", "16M")
told, summary = {}, []
for name, apk in APKS:
    say("=====", name, apk)
    adb("uninstall", PKG)
    say(adb("install", "--abi", ABI, apk, timeout=300)[-60:])
    sh(f"am start -W -n {MAIN}"); time.sleep(12)
    for key in (22, 22, 23): sh(f"input keyevent {key}"); time.sleep(0.8)
    time.sleep(5)
    sh(f"settings put secure enabled_accessibility_services {OVERRIDE}; settings put secure accessibility_enabled 1")
    time.sleep(3)
    say(sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1"), "|", re.sub(r"\s+", " ", sh("dumpsys accessibility | grep -iE 'Bound services|Enabled services' | head -4"))[:300])
    # One press at a time first.
    good = 0
    for i in range(6):
        ready(2.5)
        since = now(); sh("input keyevent 3"); time.sleep(3.5)
        good += front() == PKG
        if i == 0: say("One press:"); timeline(since)
    say(f"RESULT {name}: one press: {good} of 6 end on Plasma"); summary.append(f"{name}: one press: {good} of 6")
    for gap in (0.05, 0.15, 0.25, 0.4, 0.6, 0.8, 1.0, 1.4, 2.0):
        good, shown = 0, 0
        for i in range(6):
            ready(2.5)
            since = now(); sent = pair(gap); time.sleep(4)
            ended = front()
            good += ended == PKG
            if ended != PKG and shown < 1:
                shown += 1
                say(f"{gap} s apart ({sent}) ends on {ended}:"); timeline(since)
                # Whether another press gets it back.
                sh("input keyevent 3"); time.sleep(4)
                say("  after another press:", front())
            elif ended == PKG and gap in (0.25, 0.8) and i == 0:
                say(f"{gap} s apart ({sent}) ends on Plasma:"); timeline(since)
        say(f"RESULT {name}: twice, {gap} s apart: {good} of 6 end on Plasma"); summary.append(f"{name}: twice, {gap} s apart: {good} of 6")
    sh("settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0")
crashes = adb("logcat", "-d", "-b", "crash", "-v", "time")
say("crashes:", "none" if "plasma" not in crashes.lower() else crashes[:3000])
print("===== results")
print("\n".join(summary))
print("END")
