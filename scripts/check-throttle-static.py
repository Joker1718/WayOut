#!/usr/bin/env python3
"""Static gates for the WayOut throttle feature (W1-W3 in GATES.md)."""

import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENGINE = os.path.join(ROOT, "app", "src", "main", "java", "app", "wayout", "engine")
TEST = os.path.join(ROOT, "app", "src", "test", "java", "app", "wayout")
MAIN = os.path.join(ROOT, "app", "src", "main", "java", "app", "wayout")

THROTTLE = os.path.join(ENGINE, "Throttle.kt")
SPEEDTEST = os.path.join(ENGINE, "SpeedTest.kt")
TESTFILE = os.path.join(TEST, "ThrottleTest.kt")
MAINACT = os.path.join(MAIN, "MainActivity.kt")


def read(path):
    with open(path, encoding="utf-8") as fh:
        return fh.read()


def cmd_detector():
    fail = []
    if not os.path.isfile(THROTTLE):
        fail.append("Throttle.kt missing")
    else:
        text = read(THROTTLE)
        if "package app.wayout.engine" not in text:
            fail.append("Throttle.kt wrong package")
        if re.search(r"^import android", text, re.M):
            fail.append("Throttle.kt imports android (must stay pure JVM)")
        if "object Throttle" not in text:
            fail.append("Throttle object missing")
        if "fun analyze(" not in text:
            fail.append("Throttle.analyze missing")
    if not os.path.isfile(TESTFILE):
        fail.append("ThrottleTest.kt missing")
    else:
        test = read(TESTFILE)
        thr = read(THROTTLE) if os.path.isfile(THROTTLE) else ""
        for sym in sorted(set(re.findall(r"Throttle\.([A-Za-z_][A-Za-z0-9_]*)", test))):
            if sym not in thr:
                fail.append("test references Throttle.%s not found in Throttle.kt" % sym)
        if "@Test" not in test:
            fail.append("ThrottleTest.kt carries no @Test")
    if fail:
        print("detector static FAILED:")
        for item in fail:
            print(" ", item)
        return 1
    print("detector static ok")
    return 0


def cmd_wiring():
    fail = []
    text = read(SPEEDTEST)
    if "Throttle.analyze(" not in text:
        fail.append("SpeedTest never calls Throttle.analyze")
    if not re.search(r"throttle:\s*Throttle\.Verdict\?", text):
        fail.append("State carries no throttle: Throttle.Verdict? field")
    if "loadedRtts" not in text:
        fail.append("speed test does not collect loaded-probe RTTs")
    if fail:
        print("wiring static FAILED:")
        for item in fail:
            print(" ", item)
        return 1
    print("wiring static ok")
    return 0


def cmd_mitigation():
    fail = []
    text = read(MAINACT)
    if "renderThrottle" not in text:
        fail.append("MainActivity has no renderThrottle path")
    if "Tap to switch exit" not in text:
        fail.append("no tap-to-switch affordance")
    start = text.find("fun renderThrottle")
    end = text.find("var firstRender", start)
    region = text[start:end] if start >= 0 and end > start else ""
    if "Engine.nextExit()" not in region:
        fail.append("mitigation does not call Engine.nextExit()")
    if "Throttle" not in text:
        fail.append("MainActivity does not reference Throttle")
    if fail:
        print("mitigation static FAILED:")
        for item in fail:
            print(" ", item)
        return 1
    print("mitigation static ok")
    return 0


def main():
    cmd = sys.argv[1] if len(sys.argv) > 1 else ""
    table = {"detector": cmd_detector, "wiring": cmd_wiring, "mitigation": cmd_mitigation}
    if cmd not in table:
        print("usage: check-throttle-static.py {detector|wiring|mitigation}")
        return 2
    return table[cmd]()


if __name__ == "__main__":
    sys.exit(main())
