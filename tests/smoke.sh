#!/usr/bin/env bash
set -euo pipefail
adb shell settings put global hide_error_dialogs 1 || true
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r fixture/build/outputs/apk/debug/fixture-debug.apk
adb shell am start -W -n it.mdovideo.usage/.MainActivity
adb shell settings put secure enabled_accessibility_services it.mdovideo.usage/it.mdovideo.usage.UsageService
adb shell settings put secure accessibility_enabled 1
sleep 3
adb shell am start -W -n mdotest.usagefixture/.FixtureActivity
sleep 4
adb shell uiautomator dump /sdcard/mdo-fixture.xml
adb pull /sdcard/mdo-fixture.xml /tmp/mdo-fixture.xml
COORDS=$(python3 - <<'PY'
import re,xml.etree.ElementTree as ET
root=ET.parse('/tmp/mdo-fixture.xml')
for n in root.iter('node'):
    if (n.get('text') or '').strip().lower()=='send message':
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds')))
        print((a+c)//2,(b+d)//2)
        break
else:
    print(ET.tostring(root.getroot(),encoding='unicode'),file=__import__('sys').stderr)
    raise SystemExit('Fixture send control not visible')
PY
)
adb shell input tap $COORDS
sleep 5
# A second control has no send/stop label; a composer clear plus adjacent tap
# must register one additional request, and typing by itself must not register.
coords_for() {
  local name="$1"
  adb shell uiautomator dump /sdcard/mdo-fixture.xml >/dev/null
  adb pull /sdcard/mdo-fixture.xml /tmp/mdo-fixture.xml >/dev/null
  python3 - "$name" <<'PYCOORD'
import re,sys,xml.etree.ElementTree as ET
root=ET.parse('/tmp/mdo-fixture.xml')
for n in root.iter('node'):
    if n.get('package')=='mdotest.usagefixture' and ((n.get('text') or '').strip()==sys.argv[1] or (n.get('content-desc') or '').strip()==sys.argv[1]):
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds')))
        print((a+c)//2,(b+d)//2)
        break
else: raise SystemExit('Missing synthetic control: '+sys.argv[1])
PYCOORD
}
COORDS=$(coords_for 'Synthetic composer')
adb shell input tap $COORDS
adb shell input text 'example'
sleep 1
adb shell input keyevent 4
sleep 2
COORDS=$(coords_for '→')
adb shell input tap $COORDS
sleep 4
# Verify that a real accessibility scan reads the synthetic Usage page.
# uiautomator can temporarily suppress another accessibility service; do not
# use its own dump to prove the live service heartbeat.
adb shell am start -W -n mdotest.usagefixture/.QuotaFixtureActivity
sleep 6
# The debug-only marker comes from measured native TextViews, not a mockup.
adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q 'compact_layout_valid=true'
echo 'Two-row popup: measured text fits and baselines align.'
# Capture just the native test overlay, never user content. The unique solid
# background makes the crop independent of screen resolution and placement.
capture_popup() {
  adb exec-out screencap -p > /tmp/mdo-popup-screen.png
  python3 - "$1" <<'PYSHOT'
import sys, io, base64
try:
    from PIL import Image, ImageChops
except ImportError:
    print('Visual preview unavailable: Pillow not installed.')
    raise SystemExit(0)
im=Image.open('/tmp/mdo-popup-screen.png').convert('RGB')
mask=ImageChops.difference(im,Image.new('RGB',im.size,(23,36,31))).convert('RGB')
r,g,b=mask.split()
match=ImageChops.lighter(ImageChops.lighter(r,g),b).point(lambda x:255 if x==0 else 0)
bounds=match.getbbox()
if not bounds:
    print('No solid popup pixels visible in screenshot.')
    raise SystemExit(0)
x,y,X,Y=bounds
crop=im.crop((max(0,x-3),max(0,y-3),min(im.width,X+3),min(im.height,Y+3)))
if crop.width>im.width//2 or crop.height>im.height//4:
    print('Popup crop not isolated.')
    raise SystemExit(0)
buf=io.BytesIO();crop.save(buf,format='PNG')
print('MDO_PREVIEW_'+sys.argv[1]+'='+base64.b64encode(buf.getvalue()).decode())
PYSHOT
}
capture_popup normal
adb exec-out run-as it.mdovideo.usage cat shared_prefs/settings.xml > /tmp/usage-settings.xml
python3 - <<'PYQUOTA'
import xml.etree.ElementTree as ET
root=ET.parse('/tmp/usage-settings.xml')
vals={e.attrib['name']:e.attrib.get('value') for e in root.getroot()}
assert vals.get('quota_SHORT_left')=='77', vals
assert vals.get('quota_WEEKLY_left')=='65', vals
assert int(vals['quota_SHORT_reset'])>int(vals['quota_SHORT_seen'])
assert int(vals['quota_WEEKLY_reset'])>int(vals['quota_WEEKLY_seen'])
print('Synthetic quota page: both percentages and reset times persisted.')
PYQUOTA
# A second observed quota snapshot must persist a real drop and show it in the popup.
adb shell am start -S -W -n mdotest.usagefixture/.QuotaFixtureActivity --ei shortPercent 74 --ei weekPercent 64
sleep 6
adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q 'compact_delta_layout_valid=true'
adb exec-out run-as it.mdovideo.usage cat shared_prefs/settings.xml > /tmp/usage-delta.xml
python3 - <<'PYDELTA'
import xml.etree.ElementTree as ET
vals={e.attrib['name']:e.attrib.get('value') for e in ET.parse('/tmp/usage-delta.xml').getroot()}
assert vals.get('quota_SHORT_left')=='74' and vals.get('quota_SHORT_drop')=='3', vals
assert vals.get('quota_WEEKLY_left')=='64' and vals.get('quota_WEEKLY_drop')=='1', vals
print('Observed percentage drops persisted; compact delta layout verified.')
PYDELTA
capture_popup delta
adb shell am start -W -n it.mdovideo.usage/.MainActivity
sleep 2
adb shell settings delete secure enabled_accessibility_services
adb shell settings put secure accessibility_enabled 0
sleep 3
adb shell uiautomator dump /sdcard/mdo-health.xml
adb pull /sdcard/mdo-health.xml /tmp/mdo-health.xml
grep -q 'Accessibilità non autorizzata' /tmp/mdo-health.xml || { cat /tmp/mdo-health.xml; exit 1; }
echo 'Disabled permission correctly reflected in dashboard.'
python3 - <<'PYVIEW'
import xml.etree.ElementTree as ET,re
root=ET.parse('/tmp/mdo-health.xml')
nodes=list(root.iter('node'))
assert any(n.get('text')=='Quota disponibile' for n in nodes), 'Quota must be prominent'
assert any(n.get('text')=='74%' for n in nodes), 'Stored short-period quota must be visible'
assert not any(n.get('text')=='Invii osservati' for n in nodes), 'Counts belong on Activity tab'
n=next(n for n in nodes if n.get('package')=='it.mdovideo.usage' and n.get('text')=='Attività')
a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds')))
open('/tmp/activity-tap','w').write(f'{(a+c)//2} {(b+d)//2}')
print('Quota-first dashboard and saved percentage verified.')
PYVIEW
adb shell input tap $(cat /tmp/activity-tap)
sleep 2
adb shell uiautomator dump /sdcard/mdo-activity.xml
adb pull /sdcard/mdo-activity.xml /tmp/mdo-activity.xml
grep -q 'Invii osservati' /tmp/mdo-activity.xml
echo 'Activity tab isolates local count.'
adb shell am force-stop it.mdovideo.usage
adb exec-out run-as it.mdovideo.usage cat databases/usage.db > /tmp/usage-test.db
python3 - <<'PY'
import sqlite3
c=sqlite3.connect('/tmp/usage-test.db')
rows=c.execute('SELECT model,method FROM requests').fetchall()
assert len(rows)==2, rows
assert rows[0][0]=='THINKING', rows
assert rows[1][1]=='composer', rows
assert c.execute('SELECT SUM(millis) FROM activity').fetchone()[0]>0
print('Synthetic Android smoke: two sends, labelled and composer-correlated, active time recorded.')
PY
adb shell settings delete secure enabled_accessibility_services || true
adb shell settings put secure accessibility_enabled 0 || true
