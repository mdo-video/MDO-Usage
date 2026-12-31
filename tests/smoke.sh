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
adb shell am start -W -n it.mdovideo.usage/.MainActivity
sleep 2
adb shell am force-stop it.mdovideo.usage
adb exec-out run-as it.mdovideo.usage cat databases/usage.db > /tmp/usage-test.db
python3 - <<'PY'
import sqlite3
c=sqlite3.connect('/tmp/usage-test.db')
rows=c.execute('SELECT model,method FROM requests').fetchall()
assert len(rows)==1, rows
assert rows[0][0]=='THINKING', rows
assert c.execute('SELECT SUM(millis) FROM activity').fetchone()[0]>0
print('Synthetic Android smoke: one send, Thinking, active time recorded.')
PY
adb shell settings delete secure enabled_accessibility_services || true
adb shell settings put secure accessibility_enabled 0 || true
