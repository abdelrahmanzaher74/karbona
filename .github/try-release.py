"""Installs the small release build on the emulator and does a whole visit in airplane mode, like a person would.

The other phone tests run the debug build. Only this one can notice when shrinking the app removed something that it
needs. It also takes the real screenshots, with photos from the emulator's own camera app.
"""
import glob, os, re, secrets, subprocess, sys, time
import xml.etree.ElementTree as ET

APP = "io.github.abdelrahmanzaher74.karbona"
SCREENS = "release-screens"
code = sys.argv[1]


def adb(*args, check=True):
    done = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=120)
    if check and done.returncode:
        raise SystemExit(f"adb {' '.join(args[:3])} failed: {done.stdout}{done.stderr}")
    return done.stdout


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    text = adb("exec-out", "cat", "/sdcard/ui.xml", check=False)
    adb("shell", "rm", "-f", "/sdcard/ui.xml", check=False)
    try:
        return [n.attrib for n in ET.fromstring(text).iter("node")]
    except ET.ParseError:
        return []  # the screen was still moving


def words(node):
    return f"{node['text']} {node['content-desc']}"


def picture(name):
    os.makedirs(SCREENS, exist_ok=True)
    with open(f"{SCREENS}/{name}.png", "wb") as file:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=file, timeout=60)


def give_up(why, seen):
    picture("failed")
    raise SystemExit(f"{why}. On the screen: {[words(n) for n in seen if words(n).strip()]}")


def wait(text, seconds=60, scroll=False):
    end = time.time() + seconds
    seen = []
    while time.time() < end:
        seen = nodes()
        for node in seen:
            if text in words(node):
                print("saw:", text, flush=True)
                return node
        if scroll:
            adb("shell", "input", "swipe", "540", "1300", "540", "800", "400")
        time.sleep(1)
    give_up(f"never saw {text!r}", seen)


def box(node):
    return list(map(int, re.findall(r"\d+", node["bounds"])))


def tap(node):
    left, top, right, bottom = box(node)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
    time.sleep(1)


def fill(label, text, scroll=False):
    tap(wait(label, scroll=scroll))
    adb("shell", "input", "text", text)
    time.sleep(1)
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")  # closes the keyboard
        time.sleep(1)


def take_photo(button):
    """Presses the buttons of the emulator's camera app, whatever it asks first."""
    tap(wait(button, scroll=True))
    end = time.time() + 150
    seen, presses, next_press = [], 0, 0
    while time.time() < end:
        seen = nodes()
        if any(n["package"] == APP for n in seen):
            return

        def button_called(*names):
            return next((n for name in names for n in seen if n["resource-id"].endswith("/" + name) and n["enabled"] == "true"), None)

        answer = button_called("done_button", "permission_allow_foreground_only_button", "permission_allow_button", "permission_deny_button", "button2")
        answer = answer or next((n for n in seen if words(n).strip().upper() in ("NEXT", "DENY", "OK", "GOT IT")), None)
        if answer:
            tap(answer)
        elif button_called("shutter_button") and time.time() > next_press:
            # One photo takes a slow emulator some seconds, and a second press would start it again
            if presses % 2 == 0:
                tap(button_called("shutter_button"))
            else:
                adb("shell", "input", "keyevent", "KEYCODE_CAMERA")
            presses += 1
            next_press = time.time() + 15
        time.sleep(1)
    log = adb("logcat", "-d", "-t", "3000", check=False).splitlines()
    print("\n".join([line for line in log if "CAM" in line or "amera" in line][-50:]))
    give_up(f"the camera did not come back after {presses} presses", seen)


def prepare_camera():
    """The camera app of Android 8 forgets who asked for the photo while it asks for its own permissions. So it gets them first."""
    for package in re.findall(r"package:(\S*camera\S*)", adb("shell", "pm", "list", "packages")):
        for permission in ("CAMERA", "RECORD_AUDIO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"):
            adb("shell", "pm", "grant", package, f"android.permission.{permission}", check=False)


def airplane(on):
    if int(adb("shell", "getprop", "ro.build.version.sdk")) >= 30:
        adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if on else "disable")
    else:
        adb("root")
        adb("wait-for-device")
        adb("shell", "settings", "put", "global", "airplane_mode_on", "1" if on else "0")
        adb("shell", "am", "broadcast", "-a", "android.intent.action.AIRPLANE_MODE", "--ez", "state", "true" if on else "false")
    end = time.time() + 60
    while time.time() < end:
        none = "Active default network: none" in adb("shell", "dumpsys", "connectivity")
        if none == on:
            print("airplane mode is", "on" if on else "off", flush=True)
            return
        time.sleep(1)
    raise SystemExit("the network did not follow airplane mode")


def start():
    adb("shell", "am", "start", "-W", "-n", f"{APP}/.MainActivity")


def sign_and_install():
    apksigner = sorted(glob.glob(os.path.join(os.environ["ANDROID_HOME"], "build-tools", "*", "apksigner")))[-1]
    # A key that exists only for this run. Without one, Android refuses to install the app
    password = secrets.token_hex(8)
    subprocess.run(["keytool", "-genkeypair", "-keystore", "try.jks", "-storepass", password, "-alias", "try",
                    "-keyalg", "RSA", "-keysize", "2048", "-dname", "CN=try"], check=True)
    subprocess.run([apksigner, "sign", "--ks", "try.jks", "--ks-pass", f"pass:{password}", "--out", "release.apk",
                    "app/build/outputs/apk/release/app-release-unsigned.apk"], check=True)
    adb("uninstall", APP, check=False)
    adb("install", "release.apk")


sign_and_install()
prepare_camera()
adb("logcat", "-c", check=False)
airplane(True)
start()

wait("افتح الشركة التجريبية")
picture("1-welcome")
tap(wait("افتح الشركة التجريبية"))
wait("أ. سامح فؤاد")
tap(wait("أ. سامح فؤاد"))
wait("محمود السيد")
picture("2-visit")
tap(wait("أنا في الطريق"))
tap(wait("وصلت، نبدأ الشغل"))
for step in ("غسيل الفلاتر", "غسيل الوحدة الداخلية", "غسيل الوحدة الخارجية", "تسليك الصرف", "قياس ضغط الفريون"):
    tap(wait(f"{step}: تمام", scroll=True))
picture("3-steps")
take_photo("صوّر قبل الشغل")
wait("قبل الشغل 1")
take_photo("صوّر بعد الشغل")
wait("بعد الشغل 1", scroll=True)
picture("4-photos")
fill("أجرة الشغل", "300", scroll=True)
tap(wait("خلصت، العميل يمضي"))
tap(wait("اتدفع كله"))
left, top, right, bottom = box(wait("الإمضا هنا بالصباع", scroll=True))
pad = [n for n in nodes() if "الإمضا هنا بالصباع" in n["content-desc"]]
if pad:
    left, top, right, bottom = box(pad[0])
across, down = right - left, bottom - top
for x1, y1, x2, y2 in ((0.2, 0.6, 0.45, 0.3), (0.45, 0.3, 0.5, 0.7), (0.5, 0.7, 0.8, 0.4)):
    adb("shell", "input", "swipe", *(str(int(v)) for v in (left + across * x1, top + down * y1, left + across * x2, top + down * y2)), "400")
picture("5-signature")
tap(wait("احفظ وخلّص الزيارة"))
wait("في التقرير")
picture("6-report")
tap(wait("رجوع"))
tap(wait("رجوع"))
wait("لسه ماوصلش المكتب")
picture("7-today-offline")

# The phone is restarted in the customer's basement: the work is still there, and still waiting
adb("shell", "am", "force-stop", APP)
start()
wait("هيتبعت لوحده لما النت يرجع")
airplane(False)
wait("كله وصل المكتب", seconds=90)
picture("8-today-sent")

# The small build also has to understand a real office
tap(wait("الإعدادات"))
tap([wait("هيتمسح كل اللي اتكتب", scroll=True), [n for n in nodes() if words(n).strip() == "اقفل التجربة"][-1]][1])
tap(wait("معايا كود من المكتب"))
fill("عنوان المكتب", "10.0.2.2:8080")
fill("الكود", code)
tap([n for n in nodes() if words(n).strip() == "دخول"][-1])
wait("أ. سامح فؤاد")
wait("خلصت")  # the visit that the other test finished on "another phone"
picture("9-real-office")

if f"Process: {APP}" in adb("logcat", "-d", "-s", "AndroidRuntime:E", check=False):
    raise SystemExit("the app crashed")
print("The release build does a whole visit without a network and sends it later.")
