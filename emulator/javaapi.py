"""javaapi.py: the java.* and javax.* part of the SDK's api-versions.xml, packed, for the job's log."""
import base64, glob, gzip, os, re
import xml.etree.ElementTree as ET
files = glob.glob(os.path.join(os.environ["ANDROID_HOME"], "platforms/android-*/data/api-versions.xml"))
number = lambda p: int(re.search(r"android-(\d+)", p)[1])
print("PLATFORMS", sorted(os.path.basename(os.path.dirname(os.path.dirname(f))) for f in files))
best = max(files, key=number)
root = ET.parse(best).getroot()
print("ROOT", root.tag, root.attrib, "from", best)
for c in list(root):
    if c.tag != "class" or not c.get("name", "").startswith(("java/", "javax/")): root.remove(c)
data = base64.b64encode(gzip.compress(ET.tostring(root), 9)).decode()
print("API XML", len(root), "classes,", len(data))
for i in range(0, len(data), 8000): print("DATA", data[i:i + 8000])
print("API XML END")
