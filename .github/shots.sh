A=com.decentphone.app
shot(){ adb exec-out screencap -p > /tmp/$1.png; python3 -c "import PIL" 2>/dev/null || pip install -q --break-system-packages pillow; python3 - $1 <<'P'
import sys,base64,io
from PIL import Image
n=sys.argv[1]; im=Image.open(f'/tmp/{n}.png').convert('RGB'); im.thumbnail((420,950)); b=io.BytesIO(); im.save(b,'JPEG',quality=70)
s=base64.b64encode(b.getvalue()).decode()
for i in range(0,len(s),4000): print(f'SHOT {n} {s[i:i+4000]}')
P
}
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; C=$(adb shell cat /sdcard/u.xml | python3 -c "
import sys,re
m=re.search(r'text=\"[^\"]*'+sys.argv[1]+r'[^\"]*\".*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',sys.stdin.read(),re.I)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('')" "$1"); echo "tap $1 -> $C"; [ -n "$C" ] && adb shell input tap $C; sleep 3; }

adb shell appops set $A ACTIVATE_VPN allow; adb shell appops set $A GET_USAGE_STATS allow
adb shell am start -W -n $A/.MainActivity; sleep 3; tap English
tap "Turn on protection"; adb shell input text 4821; tap "^OK|OK"; sleep 2; tap "Cancel"
adb shell settings put secure enabled_accessibility_services $A/$A.ScreenGuard; adb shell settings put secure accessibility_enabled 1; sleep 4; shot n1
tap "Allow warnings"; sleep 1; tap "^Allow|Allow"; sleep 2; shot n2
adb shell input swipe 500 1900 500 500; sleep 2; shot n3
tap "Choose apps"; adb shell input text 4821; tap "OK"; sleep 2; shot n4
tap "Chrome"; tap "OK"; sleep 1
adb shell am start -n com.android.chrome/com.google.android.apps.chrome.Main; sleep 4; shot n5
tap "Go back"; sleep 2; shot n6
adb shell am start -n $A.test/$A.TestScreen --es text Hello; sleep 2
adb shell am start -n $A/.MainActivity; sleep 3
for n in 1 2 3; do adb shell input swipe 500 1900 500 500; sleep 1; done
tap "Find the pop-up app"; adb shell input swipe 500 1500 500 900; sleep 2; shot n7
for n in 1 2 3 4 5; do adb shell input swipe 500 400 500 2000; done; sleep 1; tap "اردو"; sleep 2; shot n8
adb logcat -d -s AndroidRuntime:E DecentPhone | tail -20
