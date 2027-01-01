#!/usr/bin/env python3
"""The optimized build (as in a release) on a running emulator, used like a rider does: by the texts on its screen.

The other device tests run in the debug build. What the optimizer (R8) takes out is only missed here: version look16 saved no
change of a setting, because the listener for it was gone. Started by tools/device-tests.sh; the app is installed and removed.
Chooses a real sync folder with Android's own window, changes settings and reads the settings file from the shared storage.
"""
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "io.github.duc985.northstar"
ACTIVITY = f"{APP}/app.northstar.MainActivity"
CELSIUS, FAHRENHEIT = 1, 2  # as Settings stores them
FOLDER = "/sdcard/Documents/ns-test"
adb_path, serial, apk = sys.argv[1:4]


def adb(*args, check=True):
    r = subprocess.run([adb_path, "-s", serial, *args], capture_output=True, text=True, timeout=120)
    if check and r.returncode:
        raise RuntimeError(f"adb {args}: {r.stdout}{r.stderr}")
    return r.stdout


def shell(cmd, check=True):
    return adb("shell", cmd, check=check)


def screen():
    """All texts with the middle of their place, in the order on the screen."""
    for _ in range(6):
        out = adb("exec-out", "uiautomator dump /dev/tty", check=False)
        start, end = out.find("<?xml"), out.rfind("</hierarchy>")
        if start >= 0 and end > start:
            found = []
            for n in ET.fromstring(out[start:end + len("</hierarchy>")]).iter("node"):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                for t in {n.get("text"), n.get("content-desc")} - {"", None}:
                    found.append((t, (x1 + x2) // 2, (y1 + y2) // 2))
            return found
        time.sleep(1)
    raise RuntimeError("the screen cannot be read: " + out[:200])


def find(pattern, seconds=30, optional=False):
    end = time.time() + seconds
    while True:
        seen = screen()
        for t, x, y in seen:
            if re.fullmatch(pattern, t):
                return x, y
        if time.time() > end:
            if optional:
                return None
            raise AssertionError(f"not on the screen: {pattern}; there is {[t for t, _, _ in seen]}")
        time.sleep(0.5)


def tap(pattern, seconds=30):
    x, y = find(pattern, seconds)
    shell(f"input tap {x} {y}")
    time.sleep(1)


def tap_below(pattern, across):
    """Like [tap], scrolled into sight; [across]: where on the screen's width the list is."""
    for _ in range(8):
        at = find(pattern, 2, optional=True)
        if at:
            shell(f"input tap {at[0]} {at[1]}")
            time.sleep(1)
            return
        w, h = sorted(map(int, re.findall(r"\d+", shell("wm size").splitlines()[-1])), reverse=True)  # lies on its side
        x = int(w * across)
        shell(f"input swipe {x} {int(h * 0.75)} {x} {int(h * 0.4)} 600")
        time.sleep(1)
    tap(pattern, 0)


def start():
    shell(f"am start -W -n {ACTIVITY}")


def install():
    adb("uninstall", APP, check=False)
    adb("install", apk)
    for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"):
        shell(f"pm grant {APP} android.permission.{p}", check=False)


def choose_folder():
    """First start: the question for the sync folder, then Android's window."""
    shell("pm clear com.android.documentsui", check=False)
    start()
    tap("Choose folder", 60)
    # It opens in the device's storage, or in the folder used last
    if find("ns-test", 5, optional=True) is None:
        tap("Documents")
    tap("ns-test")
    find("(?i)Files in ns-test|No items|(?i)use this folder")
    tap("(?i)use this folder")
    tap("(?i)allow")


def settings_file():
    names = shell(f"ls {FOLDER}/northstar/*.json 2>/dev/null", check=False).splitlines()
    if not names:
        return None
    assert len(names) == 1, f"more than one file: {names}"
    try:
        return json.loads(shell(f"cat '{names[0]}'"))
    except ValueError:
        return None  # being written


def units():
    return ((settings_file() or {}).get("ui", {}).get("temperatureUnits") or {}).get("v")


def saved(value, seconds):
    end = time.time() + seconds
    while time.time() < end:
        if units() == value:
            return True
        time.sleep(0.5)
    return False


def collect_garbage():
    """As it happens by itself sooner or later: takes away what nobody holds any more."""
    pid = shell(f"pidof {APP}").split()[0]
    shell(f"su root kill -10 {pid}")
    time.sleep(2)


def open_units():
    tap("Settings")
    tap_below("System", 0.08)
    find("Distance and speed")


def main():
    shell("settings put secure immersive_mode_confirmations confirmed")  # Android's "Viewing full screen" would lie over the app
    shell(f"rm -rf {FOLDER}; mkdir -p {FOLDER}")
    install()
    choose_folder()
    end = time.time() + 30
    while settings_file() is None:
        assert time.time() < end, "no settings file after the folder was chosen"
        time.sleep(1)
    print("ok: the file is there once the folder is chosen")

    open_units()
    collect_garbage()
    tap_below("°C", 0.6)
    assert saved(CELSIUS, 20), f"a change is not saved, the file has {units()}"
    print("ok: a change is saved by itself")

    x, y = find("°F")
    shell(f"input tap {x} {y}; input keyevent KEYCODE_HOME; sleep 3; am force-stop {APP}")
    assert units() == FAHRENHEIT, f"a change right before leaving the app is not saved, the file has {units()}"
    print("ok: a change right before leaving the app is saved")

    install()
    choose_folder()
    time.sleep(15)  # finds its file, restarts with it
    assert units() == FAHRENHEIT, f"the file was written over after a reinstall: {units()}"
    start()
    open_units()
    tap("km")  # saving this one shows what the app has for the temperature
    time.sleep(8)
    assert units() == FAHRENHEIT, f"the settings did not come back after a reinstall: {units()}"
    print("ok: the settings come back after a reinstall")


try:
    main()
except Exception as e:  # noqa: BLE001 – whatever it was, show the screen
    print(f"FAILED: {e}")
    try:
        print("screen:", [t for t, _, _ in screen()])
    except Exception as e2:  # noqa: BLE001
        print(e2)
    sys.exit(1)
finally:
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {FOLDER}", check=False)
