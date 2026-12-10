import re, glob, os

root = "SimpleDialer/app"
main_kt = glob.glob(root + "/src/main/**/MainActivity.kt", recursive=True)[0]
src = open(main_kt).read()
pkg = re.search(r'^package\s+([\w.]+)', src, re.M).group(1)
dst = os.path.dirname(main_kt)


def put(name):
    code = open(name).read()
    code = re.sub(r'^package .*$', 'package ' + pkg, code, count=1, flags=re.M)
    open(os.path.join(dst, name), "w").write(code)


# 1) copia InCall.kt e la nuova MainActivity.kt con il package giusto
put("InCall.kt")
if os.path.exists("MainActivity.kt"):
    put("MainActivity.kt")
    src = open(main_kt).read()

# 2) se la MainActivity non chiede il ruolo di app Telefono, lo aggiunge
if "requestDialerRole" not in src:
    src = re.sub(r'(super\.onCreate\([^)]*\)[^\n]*\n)',
                 r'\1        requestDialerRole()\n', src, count=1)
    open(main_kt, "w").write(src)

# 3) Manifest
mp = root + "/src/main/AndroidManifest.xml"
m = open(mp).read()
if "MyInCallService" not in m:
    comp = f'''
    <service android:name="{pkg}.MyInCallService"
        android:permission="android.permission.BIND_INCALL_SERVICE" android:exported="true">
        <meta-data android:name="android.telecom.IN_CALL_SERVICE_UI" android:value="true"/>
        <meta-data android:name="android.telecom.IN_CALL_SERVICE_RINGING" android:value="true"/>
        <intent-filter><action android:name="android.telecom.InCallService"/></intent-filter>
    </service>
    <activity android:name="{pkg}.InCallActivity" android:exported="true" android:launchMode="singleTask"/>
'''
    m = m.replace("</application>", comp + "</application>")
    i = m.find("MainActivity")
    j = m.find("</activity>", i)
    dial = '''<intent-filter>
                <action android:name="android.intent.action.DIAL"/>
                <category android:name="android.intent.category.DEFAULT"/>
                <data android:scheme="tel"/>
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.DIAL"/>
                <category android:name="android.intent.category.DEFAULT"/>
            </intent-filter>
        '''
    m = m[:j] + dial + m[j:]

# 4) Permessi (aggiunti solo se mancano)
for p in ["CALL_PHONE", "READ_PHONE_STATE", "READ_CONTACTS", "WRITE_CONTACTS", "VIBRATE", "WAKE_LOCK"]:
    if "android.permission." + p + '"' not in m:
        m = re.sub(r'(<manifest[^>]*>)',
                   r'\1\n    <uses-permission android:name="android.permission.' + p + '"/>', m, count=1)
# 5) Nome dell'app
m = re.sub(r'android:label="[^"]*"', 'android:label="Telefono"', m)
if 'android:label=' not in m:
    m = m.replace('<application', '<application android:label="Telefono"', 1)
open(mp, "w").write(m)
print("Patch OK, package:", pkg)
