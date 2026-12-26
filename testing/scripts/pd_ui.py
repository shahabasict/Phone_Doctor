#!/usr/bin/env python3
"""Minimal UI automation via `uiautomator dump` (no extra packages).

  python3 pd_ui.py tap <id-or-text>      tap the element (exit 1 if missing)
  python3 pd_ui.py exists <id-or-text>   exit 0 if on screen, 1 if not
  python3 pd_ui.py wait <id-or-text> <s> wait up to s seconds for it
  python3 pd_ui.py texts                 print every visible text

Element ids are the Compose test tags (e.g. nav_charging, run_storage, enable_monitor).
"""
import re, subprocess, sys, time

def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True)

def ui_xml():
    adb("shell", "uiautomator", "dump", "/sdcard/pd_ui.xml")
    return adb("exec-out", "cat", "/sdcard/pd_ui.xml").stdout.decode("utf-8", "replace")

def nodes(xml):
    for m in re.finditer(r"<node [^>]*>", xml):
        n = m.group(0)
        get = lambda k: (re.search(k + r'="([^"]*)"', n) or [None, ""])[1]
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        yield get("resource-id"), get("text"), get("content-desc"), (tuple(map(int, b.groups())) if b else None)

def find(target, xml):
    for rid, text, desc, bounds in nodes(xml):
        if bounds and (rid == target or rid.endswith("/" + target) or text == target or desc == target):
            x1, y1, x2, y2 = bounds
            return (x1 + x2) // 2, (y1 + y2) // 2
    return None

def main():
    if len(sys.argv) < 2:
        print(__doc__); return 2
    cmd = sys.argv[1]
    if cmd == "texts":
        for _, text, desc, _ in nodes(ui_xml()):
            if text or desc:
                print(text or desc)
        return 0
    target = sys.argv[2]
    if cmd == "exists":
        return 0 if find(target, ui_xml()) else 1
    if cmd == "wait":
        end = time.time() + float(sys.argv[3])
        while time.time() < end:
            if find(target, ui_xml()):
                return 0
            time.sleep(1)
        return 1
    if cmd == "tap":
        p = find(target, ui_xml())
        if not p:
            print("NOT FOUND: " + target); return 1
        adb("shell", "input", "tap", str(p[0]), str(p[1]))
        time.sleep(1.2)
        return 0
    print(__doc__); return 2

if __name__ == "__main__":
    sys.exit(main())
