"""apilevels.py: every java.* and javax.* class, method and field Android got after 8.0 (API 26), from the SDK's own list."""
import glob, os, sys, xml.etree.ElementTree as ET
files = sorted(glob.glob(os.path.join(os.environ["ANDROID_HOME"], "platforms/android-*/data/api-versions.xml")), key=lambda p: [int(x) if x.isdigit() else 0 for x in p.split("android-")[-1].split("/")[0].replace("-", ".").split(".")])
print("API LEVELS from", files[-1])
level = lambda text: float(text) if text else 0.0
for c in ET.parse(files[-1]).getroot():
    name = c.get("name", "")
    if not name.startswith(("java/", "javax/")): continue
    own = level(c.get("since")) or 1
    if own > 26: print("API", name, c.get("since"))
    for m in c:
        if m.tag in ("method", "field") and level(m.get("since")) > 26: print("API", f"{name}.{m.get('name')}", m.get("since"))
print("API LEVELS END")
