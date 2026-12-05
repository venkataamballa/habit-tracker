#!/usr/bin/env python3
"""Walk the debug APK on a real Android emulator: first run, log, stats, settings, developer mode,
time travel to a comeback ritual, history, widgets picker. Saves screenshots to emu/ and fails on any crash.
Finds elements through `uiautomator dump` (Compose text is visible to accessibility)."""
import os, re, subprocess, sys, time

OUT = "emu"
PKG = "app.heartbeat.habit"
os.makedirs(OUT, exist_ok=True)
log = []


def sh(*args, check=False):
    r = subprocess.run(["adb", *args], capture_output=True, text=True)
    if check and r.returncode != 0:
        raise RuntimeError(r.stderr)
    return r.stdout


def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    log.append(f"shot {name}")


def nodes():
    sh("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = sh("shell", "cat", "/sdcard/ui.xml")
    out = []
    for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        t, d, x1, y1, x2, y2 = m.groups()
        out.append((t, d, (int(x1) + int(x2)) // 2, (int(y1) + int(y2)) // 2))
    return out


def find(text, exact=True):
    for t, d, x, y in nodes():
        for s in (t, d):
            if (s == text) if exact else (text.lower() in s.lower()):
                return x, y
    return None


def wait(text, timeout=20, exact=True):
    end = time.time() + timeout
    while time.time() < end:
        p = find(text, exact)
        if p:
            return p
        time.sleep(1)
    return None


def tap_text(text, timeout=20, exact=True, required=True):
    p = wait(text, timeout, exact)
    if not p:
        log.append(f"MISSING {text}")
        if required:
            shot("missing-" + re.sub(r"[^a-z0-9]+", "-", text.lower()))
            raise RuntimeError(f"not found: {text}")
        return False
    sh("shell", "input", "tap", str(p[0]), str(p[1]))
    log.append(f"tap {text}")
    time.sleep(1.5)
    return True


def size():
    m = re.search(r"(\d+)x(\d+)", sh("shell", "wm", "size"))
    return int(m.group(1)), int(m.group(2))


def crashed():
    out = sh("logcat", "-d", "-b", "crash")
    return "FATAL EXCEPTION" in out and PKG in out, out


def back():
    sh("shell", "input", "keyevent", "4")
    time.sleep(1.5)


def main():
    w, h = size()
    sh("logcat", "-c")
    sh("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    sh("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
    time.sleep(4)
    shot("01-first-run")

    # First run: the habit name.
    p = wait("Habit") or wait("e.g. Read 10 pages")
    if p:
        sh("shell", "input", "tap", str(p[0]), str(p[1]))
        time.sleep(1)
        sh("shell", "input", "text", "Read%s10%spages")
        sh("shell", "input", "keyevent", "111")  # escape: hide keyboard
        time.sleep(1)
    shot("02-name-typed")
    # One question per screen: Next, then skip the three optional questions, then Start.
    tap_text("Next")
    for i in (2, 3, 4):
        wait("Skip for now")
        shot(f"02-setup-q{i}")
        tap_text("Skip for now")
    wait("Start")
    shot("02-setup-q5")
    tap_text("Start")
    time.sleep(2)
    shot("03-first-beat")
    # Hold 1.5 s on the flat line, then let go: the first beat fires and curls into the ring.
    sh("shell", "input", "swipe", str(w // 2), str(int(h * 0.5)), str(w // 2), str(int(h * 0.5)), "1500")
    time.sleep(0.6)
    shot("03b-first-beat-fires")
    time.sleep(4)
    shot("04-day1-logged")

    # Stats (top-left icon), back; Settings (top-right icon).
    sh("shell", "input", "tap", str(int(w * 0.07)), str(int(h * 0.06)))
    time.sleep(2)
    shot("05-stats")
    back()
    sh("shell", "input", "tap", str(int(w * 0.93)), str(int(h * 0.06)))
    time.sleep(2)
    shot("06-settings")

    # Developer mode: scroll to the version, tap it 7 times, switch on (restarts the app).
    for _ in range(4):
        sh("shell", "input", "swipe", str(w // 2), str(int(h * 0.8)), str(w // 2), str(int(h * 0.2)), "300")
        time.sleep(0.5)
    shot("07-settings-bottom")
    v = wait("Heartbeat 0.", exact=False, timeout=5)
    if v:
        for _ in range(7):
            sh("shell", "input", "tap", str(v[0]), str(v[1]))
            time.sleep(0.25)
        time.sleep(1)
        shot("08-dev-switch")
        d = wait("Developer mode", timeout=5)
        if d:
            sh("shell", "input", "tap", str(int(w * 0.88)), str(d[1] + int(h * 0.01)))
            log.append("tap developer mode switch")
        else:
            log.append("MISSING Developer mode row")
        time.sleep(6)
        sh("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
        time.sleep(4)
        shot("09-dev-mode-on")
    else:
        log.append("MISSING version row")

    if tap_text("DEV", required=False):
        shot("10-dev-panel")
        # Fill a history with 3 missed days: today should be a comeback ritual day.
        tap_text("Missed 3", required=False)
        time.sleep(2)
        tap_text("Close", required=False)
        time.sleep(2)
        shot("11-dev-missed3-orbit")
        if tap_text("Bring your heart back", required=False):
            time.sleep(2)
            shot("12-ritual")
            tap_text("Got it", required=False)
            shot("13-ritual-card-closed")
            tap_text("Just log today", required=False)
            time.sleep(4)
            shot("14-after-ritual")
        # Missed 10: Ember.
        tap_text("DEV", required=False)
        tap_text("Missed 10", required=False)
        tap_text("Close", required=False)
        time.sleep(2)
        shot("15-missed10-orbit")
        # Comment + export.
        tap_text("DEV", required=False)
        for _ in range(4):
            sh("shell", "input", "swipe", str(w // 2), str(int(h * 0.8)), str(w // 2), str(int(h * 0.2)), "300")
            time.sleep(0.4)
        tap_text("Comment on this screen", required=False)
        time.sleep(2)
        shot("16-comment-editor")
        sh("shell", "input", "swipe", str(w // 3), str(h // 2), str(2 * w // 3), str(int(h * 0.6)), "400")
        tap_text("Save", required=False)
        time.sleep(1)
        tap_text("DEV", required=False)
        for _ in range(6):
            sh("shell", "input", "swipe", str(w // 2), str(int(h * 0.8)), str(w // 2), str(int(h * 0.2)), "300")
            time.sleep(0.4)
        shot("17-dev-panel-bottom")
        tap_text("Export report", required=False)
        time.sleep(3)
        shot("18-share-sheet")
        back()
        files = sh("shell", "run-as", PKG, "ls", "-R", "cache/dev-export", "files/dev-comments")
        log.append("dev files:\n" + files)
    else:
        log.append("MISSING DEV bubble")

    # Dark/light: switch the system to light mode and reopen.
    sh("shell", "cmd", "uimode", "night", "no")
    sh("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
    time.sleep(3)
    shot("19-system-light")
    sh("shell", "cmd", "uimode", "night", "yes")

    bad, text = crashed()
    with open(f"{OUT}/walk.log", "w") as f:
        f.write("\n".join(log) + "\n\n" + text)
    with open(f"{OUT}/logcat.txt", "w") as f:
        f.write(sh("logcat", "-d", "-t", "3000"))
    print("\n".join(log))
    if bad:
        print(text)
        sys.exit(1)


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        log.append(f"ERROR {e}")
        with open(f"{OUT}/walk.log", "w") as f:
            f.write("\n".join(log))
        bad, text = crashed()
        print("\n".join(log))
        if bad:
            print(text)
        sys.exit(1)
