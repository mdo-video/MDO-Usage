#!/usr/bin/env bash
set -euo pipefail
adb shell settings put global hide_error_dialogs 1 || true
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r fixture/build/outputs/apk/debug/fixture-debug.apk
adb shell am start -W -n it.mdovideo.usage/.MainActivity
# Reproduce the reported device-dependent displacement before the service
# first attaches. The debug build adds 24dp down and 7dp left.
adb shell am broadcast -a it.mdovideo.usage.TEST_ORIGIN -n it.mdovideo.usage/.OverlayProbe >/dev/null
adb shell settings put secure enabled_accessibility_services it.mdovideo.usage/it.mdovideo.usage.UsageService
adb shell settings put secure accessibility_enabled 1
sleep 3
# The emulator sometimes shows a Pixel Launcher ANR over our fixture during
# cold boot. Stop that unrelated background launcher before the synthetic run.
adb shell am force-stop com.google.android.apps.nexuslauncher || true
adb shell am start -S -W -n mdotest.usagefixture/.FixtureActivity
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
adb shell am start -S -W -n mdotest.usagefixture/.QuotaFixtureActivity
sleep 6
# Reading the official quota settings must not require showing the popup over it.
popup_bounds() { adb exec-out screencap | python3 tests/popup_bounds.py; }
assert_popup_hidden() {
  local error
  if error=$(popup_bounds 2>&1); then
    echo "Unexpected visible popup on $1: $error"; exit 1
  fi
  if [[ "$error" != "No visible popup" ]]; then
    echo "Could not verify hidden popup on $1: $error"; exit 1
  fi
  echo "Popup hidden on $1."
}
assert_popup_hidden "quota settings"
adb shell am start -S -W -n mdotest.usagefixture/.QuotaFixtureActivity --ez settings true
sleep 3
assert_popup_hidden "settings search"
adb shell am start -S -W -n mdotest.usagefixture/.FixtureActivity
sleep 4
# The debug-only marker comes from measured native TextViews, not a mockup.
adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q 'compact_layout_valid=true'
echo 'Two-row popup: measured text fits and baselines align.'
# Capture just the native test overlay, never user content. The unique solid
# background makes the crop independent of screen resolution and placement.
capture_popup() {
  adb exec-out screencap > /tmp/mdo-popup-screen.raw
  python3 - "$1" <<'PYSHOT'
import sys, base64, struct, zlib, binascii
# Android screencap uncompressed RGBA/RGBX; no third-party image library.
raw=open('/tmp/mdo-popup-screen.raw','rb').read()
if len(raw)<12:
    print('Visual preview unavailable: empty capture.')
    raise SystemExit(0)
w,h,fmt=struct.unpack_from('<III',raw)
if not (0<w<=8192 and 0<h<=8192 and fmt in (1,2) and len(raw)-w*h*4 in (12,16)):
    print('Visual preview unavailable: unexpected raw format.')
    raise SystemExit(0)
pixels=raw[-w*h*4:]
xs=[];ys=[]
for y in range(h):
    line=pixels[y*w*4:(y+1)*w*4]
    for x in range(w):
        if line[x*4:x*4+3]==bytes((23,36,31)):
            xs.append(x);ys.append(y)
if not xs:
    print('No solid popup pixels visible in screenshot.')
    raise SystemExit(0)
x,y,X,Y=max(0,min(xs)-3),max(0,min(ys)-3),min(w,max(xs)+4),min(h,max(ys)+4)
cw,ch=X-x,Y-y
if cw>w//2 or ch>h//4:
    print('Popup crop not isolated.')
    raise SystemExit(0)
def chunk(kind,data):
    return struct.pack('!I',len(data))+kind+data+struct.pack('!I',binascii.crc32(kind+data)&0xffffffff)
scan=b''.join(b'\0'+pixels[(j*w+x)*4:(j*w+X)*4] for j in range(y,Y))
png=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('!IIBBBBB',cw,ch,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(scan))+chunk(b'IEND',b'')
print('MDO_PREVIEW_'+sys.argv[1]+'='+base64.b64encode(png).decode())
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
# A second observed quota snapshot must refresh the visible remaining percentages.
adb shell am start -S -W -n mdotest.usagefixture/.QuotaFixtureActivity --ei shortPercent 74 --ei weekPercent 64
sleep 6
assert_popup_hidden "quota settings after update"
adb shell am start -S -W -n mdotest.usagefixture/.FixtureActivity
sleep 4
adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q 'compact_percent_update_valid=true'
adb exec-out run-as it.mdovideo.usage cat shared_prefs/settings.xml > /tmp/usage-delta.xml
python3 - <<'PYDELTA'
import xml.etree.ElementTree as ET
vals={e.attrib['name']:e.attrib.get('value') for e in ET.parse('/tmp/usage-delta.xml').getroot()}
assert vals.get('quota_SHORT_left')=='74' and vals.get('quota_SHORT_drop')=='3', vals
assert vals.get('quota_WEEKLY_left')=='64' and vals.get('quota_WEEKLY_drop')=='1', vals
print('Updated percentages displayed without delta labels; quota readings persisted.')
PYDELTA
capture_popup delta
# Independently verify the real window's geometry by screen pixels.
read -r ax ay bx by sw sh < <(popup_bounds)
read -r gapleft gapright rowcenter < <(adb logcat -d -s MDOFixtureDock:I '*:S' | awk '/MDOFixtureDock:/{print $(NF-2),$(NF-1),$NF}' | tail -1)
python3 - "$ax" "$ay" "$bx" "$by" "$gapleft" "$gapright" "$rowcenter" <<'PYDOCK'
import sys
x,y,X,Y,L,R,C=map(int,sys.argv[1:])
assert x>=L-3 and X<=R+3, (x,X,L,R)
assert abs((x+X)/2-(L+R)/2)<=3 and abs((y+Y)/2-C)<=3, (x,y,X,Y,L,R,C)
print('Default magnetic anchor aligned to toolbar center within 3 pixels despite injected ROM offset.')
PYDOCK
adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q 'compact_origin_calibrated'
# Reproduce the reported instability rather than merely checking settled
# geometry: animate accessible header bounds and inject quota/date updates
# while the compact overlay stays on screen. Compare every capture.
assert_stationary() {
  local x y X Y w h
  read -r x y X Y w h < <(popup_bounds)
  python3 - "$ax" "$ay" "$bx" "$by" "$x" "$y" "$X" "$Y" <<'PYLOCK'
import sys
a=list(map(int,sys.argv[1:]))
assert max(abs(x-y) for x,y in zip(a[:4],a[4:]))<=1, ('Popup moved or resized',a)
PYLOCK
}
MOTION=$(coords_for 'Oscillate toolbar')
adb shell input tap $MOTION
sleep 1
for probe in 1 2 3 4 5; do
  case "$probe" in
    1) ap=100; bp=9 ;;
    2) ap=8; bp=100 ;;
    3) ap=50; bp=3 ;;
    4) ap=99; bp=88 ;;
    5) ap=74; bp=64 ;;
  esac
  adb shell am broadcast -a it.mdovideo.usage.TEST_QUOTAS -n it.mdovideo.usage/.OverlayProbe --ei probe "$probe" --ei shortPercent "$ap" --ei weekPercent "$bp" >/dev/null
  sleep 1
  assert_stationary
  sleep .5
  assert_stationary
  adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q "compact_probe_valid=$probe$"
done
adb shell input tap $MOTION
sleep 1
assert_stationary
echo 'Fixed popup: 11 identical screen-space bounds during changing toolbar, percentages, renewal formats and sync state.'
# The keyboard must not move or resize the anchored window either.
COORDS=$(coords_for 'Synthetic composer')
adb shell input tap $COORDS
sleep 2
assert_stationary
adb shell input keyevent 4
sleep 2
assert_stationary
echo 'Fixed popup: keyboard open/close preserves identical bounds.'
# Test a genuine high-importance SystemUI heads-up banner rather than a
# synthetic rectangle. Notification content is never inspected by MDO Usage.
adb shell settings put global heads_up_notifications_enabled 1
adb shell pm grant mdotest.usagefixture android.permission.POST_NOTIFICATIONS
adb shell am broadcast -a mdotest.usagefixture.SHOW_BANNER -n mdotest.usagefixture/.NotificationProbe >/dev/null
HIDDEN=false
for attempt in {1..10}; do
  sleep .25
  if message=$(popup_bounds 2>&1); then continue; fi
  if [[ "$message" == "No visible popup" ]] && adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q 'system_priority_hidden'; then HIDDEN=true; break; fi
done
if [[ "$HIDDEN" != "true" ]]; then
  echo 'Notification did not suppress the overlapping popup.'
  adb shell dumpsys window windows | grep -E 'NotificationShade|StatusBar|HeadsUp' | head -20 || true
  exit 1
fi
adb shell am broadcast -a mdotest.usagefixture.CANCEL_BANNER -n mdotest.usagefixture/.NotificationProbe >/dev/null
sleep 2
assert_stationary
adb logcat -d -s MDOUsageLayout:I '*:S' | grep -q 'system_priority_restored'
echo 'System notification has priority; popup disappears during overlap and returns at identical coordinates.'

# Move slightly away from the anchor; release within its magnetic radius.
anchorx=$(((ax+bx)/2)); anchory=$(((ay+by)/2))
adb shell input swipe "$anchorx" "$anchory" $((anchorx+sw/28)) $((anchory+sh/65)) 500
sleep 2
read -r dx dy ex ey sw sh < <(popup_bounds)
python3 - "$ax" "$ay" "$bx" "$by" "$dx" "$dy" "$ex" "$ey" <<'PYSNAP'
import sys
v=list(map(int,sys.argv[1:]))
assert max(abs(x-y) for x,y in zip(v[:4],v[4:]))<=3, v
print('Nearby drop snaps back to the toolbar anchor.')
PYSNAP
target_x=$((sw*28/100)); target_y=$((sh*72/100))
adb shell input swipe $(((ax+bx)/2)) $(((ay+by)/2)) "$target_x" "$target_y" 550
sleep 2
read -r mx my nx ny sw sh < <(popup_bounds)
python3 - "$mx" "$my" "$nx" "$ny" "$target_x" "$target_y" <<'PYDRAG'
import sys
x,y,X,Y,tx,ty=map(int,sys.argv[1:])
assert abs((x+X)/2-tx)<45 and abs((y+Y)/2-ty)<45, (x,y,X,Y,tx,ty)
print('Compact popup drag follows the finger to a new position.')
PYDRAG
adb shell input tap $(((mx+nx)/2)) $(((my+ny)/2))
sleep 2
read -r ex ey fx fy sw sh < <(popup_bounds)
python3 - "$ex" "$ey" "$fx" "$fy" "$sw" "$sh" "$mx" "$nx" <<'PYCENTER'
import sys
x,y,X,Y,w,h,m,n=map(int,sys.argv[1:])
assert X-x>n-m, (x,X,m,n)
assert abs((x+X)/2-w/2)<w*.045 and abs((y+Y)/2-h/2)<h*.06, (x,y,X,Y,w,h)
print('Expanded popup centered horizontally and vertically.')
PYCENTER
# Tap the actual expanded header to collapse without relying on private UI data.
adb shell input tap $(((ex+fx)/2)) $((ey+sh/40))
sleep 2
read -r rx ry sx sy sw sh < <(popup_bounds)
python3 - "$mx" "$my" "$nx" "$ny" "$rx" "$ry" "$sx" "$sy" <<'PYRESTORE'
import sys
a=list(map(int,sys.argv[1:]))
assert max(abs(x-y) for x,y in zip(a[:4],a[4:]))<=3, a
print('Collapse restores exactly the previously dragged position.')
PYRESTORE
# Opening the same app's navigation drawer must hide the overlay even
# when the conversation remains in the background. Returning to the chat
# restores its exact dragged anchor.
adb shell input tap $((gapleft/2)) "$rowcenter"
sleep 2
assert_popup_hidden "navigation drawer"
adb shell input tap $((gapleft/2)) "$rowcenter"
sleep 2
read -r rx ry sx sy sw sh < <(popup_bounds)
python3 - "$mx" "$my" "$nx" "$ny" "$rx" "$ry" "$sx" "$sy" <<'PYDRAWER'
import sys
a=list(map(int,sys.argv[1:]))
assert max(abs(x-y) for x,y in zip(a[:4],a[4:]))<=3, a
print('Returning from navigation restores the dragged position.')
PYDRAWER
# Switching apps removes the overlay; reopening restores the saved anchor.
adb shell am start -W -n it.mdovideo.usage/.MainActivity
sleep 2
adb shell am start -S -W -n mdotest.usagefixture/.FixtureActivity
sleep 4
read -r rx ry sx sy sw sh < <(popup_bounds)
python3 - "$mx" "$my" "$nx" "$ny" "$rx" "$ry" "$sx" "$sy" <<'PYPERSIST'
import sys
a=list(map(int,sys.argv[1:]))
assert max(abs(x-y) for x,y in zip(a[:4],a[4:]))<=3, a
print('Dragged position persists after leaving and reopening the target app.')
PYPERSIST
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
