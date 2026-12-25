#!/usr/bin/env python3
"""Checks a release's files against each other: the sums, update.json, and what each APK says it is.
draft.py <folder of the new release> <folder of the one before> <notes file>"""
import glob, hashlib, json, os, re, subprocess, sys

new, before, notes = sys.argv[1:4]
tools = sorted(glob.glob(os.environ["ANDROID_HOME"] + "/build-tools/*/"), key=lambda p: [int(n) for n in re.findall(r"\d+", os.path.basename(p[:-1]))])[-1]
bad = 0


def check(what, ok, facts=""):
    global bad
    bad += not ok
    print("OK " if ok else "BAD", what, f"| {facts}" if facts else "", flush=True)


def sha(path):
    return hashlib.sha256(open(path, "rb").read()).hexdigest()


def signers(apk):
    said = subprocess.run([tools + "apksigner", "verify", "--print-certs", apk], capture_output=True, text=True).stdout
    return sorted(set(re.findall(r"certificate SHA-256 digest: (\S+)", said)))


def badging(apk):
    said = subprocess.run([tools + "aapt2", "dump", "badging", apk], capture_output=True, text=True).stdout
    first = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", said)
    return (first.groups() if first else ("?", "0", "?")) + (re.search(r"(?:minSdkVersion|sdkVersion):'(\d+)'", said)[1], re.search(r"targetSdkVersion:'(\d+)'", said)[1], (re.search(r"native-code: (.*)", said) or [0, ""])[1])


print("the files:", *sorted(f"{f} ({os.path.getsize(os.path.join(new, f)):,})" for f in os.listdir(new)), sep="\n  ")
check("The same files as the release before, but for the version in the mapping's name", sorted(re.sub(r"\d+\.\d+\.\d+", "x", f) for f in os.listdir(new)) == sorted(re.sub(r"\d+\.\d+\.\d+", "x", f) for f in os.listdir(before)))
sums = dict(reversed(line.split()) for line in open(os.path.join(new, "SHA256SUMS")))
apks = sorted(glob.glob(new + "/*.apk"))
check("Three APKs", len(apks) == 3)
check("SHA256SUMS is right for each", {k.lstrip("*"): v for k, v in sums.items()} == {os.path.basename(a): sha(a) for a in apks})
key = signers(sorted(glob.glob(before + "/*.apk"))[0])
for apk in apks:
    check(f"{os.path.basename(apk)} is signed as the release before", len(key) == 1 and signers(apk) == key, key[0][:16] + "…")
    old, now = badging(os.path.join(before, os.path.basename(apk))), badging(apk)
    check("  and is its update", now[0] == old[0] and int(now[1]) > int(old[1]) and now[3] == old[3], f"{old} to {now}")
update = json.load(open(os.path.join(new, "update.json")))
print(json.dumps({k: v for k, v in update.items() if k not in ("apks", "profiles")}, indent=1))
said = next(line.strip() for line in open(notes, encoding="utf-8") if re.match(r"[^#\s]", line))
check("update.json says what the notes' first line does", update["notes"] == said)
check("  and the APKs' version", (str(update["versionCode"]), update["versionName"], str(update["minSdk"])) == (now[1], now[2], now[3]))
for part in update["apks"] + update["profiles"]:
    name = part["url"].rsplit("/", 1)[-1]
    check(f"  and {name}'s address and sum", part["url"] == f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/releases/download/v{update['versionName']}/{name}" and part["sha256"] == sha(os.path.join(new, name)), part["url"])
print("RESULT", "all good" if not bad else f"{bad} BAD")
sys.exit(bool(bad))
