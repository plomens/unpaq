#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026, Unbolt Inc.

"""Sweep Unpaq across screen sizes and densities on a running emulator.

The point is the UI, not the hardware: for every size this sets `wm size`/`wm density`,
relaunches the app, drives the mapped surface (every destination, every mapped
control) and keeps a screenshot. A size fails when a destination will not open, a
control disappears, the app leaves the foreground or the crash buffer gains an entry.

    tools/size-sweep.py -s emulator-5556 --out /tmp/size-sweep
    tools/size-sweep.py -s emulator-5556 --sizes 720x1280@320,1440x2560@560

Unpaq is the only suite app with x86_64 ABIs, so it is the only one an AOSP
emulator can run at all; the arm64-only apps need real hardware.
"""
from __future__ import annotations

import argparse
import atexit
import json
import os
import re
import signal
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG = "com.unbolt.unpaq"

DEFAULT_SIZES = [
    "720x1280@320",     # small phone
    "968x2376@420",     # test handset
    "1080x1920@420",    # common 16:9
    "1080x2400@420",    # tall phone
    "1440x2560@560",    # large phone
    "1768x2208@420",    # foldable inner
    "1600x2560@320",    # 10" tablet
    "2560x1600@320",    # tablet landscape
]


def adb(serial: str, *args: str, timeout: int = 90) -> str:
    return subprocess.run(["adb"] + (["-s", serial] if serial else []) + list(args),
                          capture_output=True, text=True, timeout=timeout).stdout


def display_reset(serial: str) -> None:
    """Put the panel back exactly as the phone shipped with it.

    A sweep that is killed (Ctrl-C, SIGTERM, a dropped USB cable) used to leave the
    override applied — the test handset sat at a 1600x2560 / 320 dpi tablet
    layout until it was reset by hand (2026-12-12). The override is also persisted
    by the framework, so the reset has to run on every exit path, not just success.
    """
    for args in (("shell", "wm", "size", "reset"),
                 ("shell", "wm", "density", "reset"),
                 ("shell", "settings", "put", "system", "font_scale", "1.0")):
        try:
            adb(serial, *args, timeout=30)
        except Exception:
            pass


def guarded(serial: str) -> None:
    """Restore on any exit: normal return, exception, or a signal we can catch."""
    atexit.register(display_reset, serial)

    def on_signal(signum, _frame):
        display_reset(serial)
        raise SystemExit(128 + signum)

    for sig in (signal.SIGINT, signal.SIGTERM, signal.SIGHUP):
        try:
            signal.signal(sig, on_signal)
        except (ValueError, OSError):
            pass


def main() -> int:
    ap = argparse.ArgumentParser(description="Sweep Unpaq across screen sizes")
    ap.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL", "emulator-5556"))
    ap.add_argument("--sizes", default=",".join(DEFAULT_SIZES))
    ap.add_argument("--out", default="/tmp/size-sweep")
    ap.add_argument("--quick", action="store_true", help="screenshot + crash check only")
    args = ap.parse_args()

    guarded(args.serial)
    # Two sweeps at once fight over `wm size`, and each one's reset undoes the other's
    # step — that is how one run reported five impossible destination failures and a
    # second one kept re-applying the tablet override (2026-12-12).
    lock = open(os.path.join("/tmp", "unpaq-size-sweep.lock"), "w")
    try:
        import fcntl
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            print("another size sweep is already running against this panel — refusing")
            return 1
    except ImportError:
        pass
    os.makedirs(args.out, exist_ok=True)
    rows, failures = [], 0
    harness = os.path.join(ROOT, "tools", "harness-unpaq.py")

    for spec in [s for s in args.sizes.split(",") if s.strip()]:
        size, _, density = spec.partition("@")
        adb(args.serial, "shell", "wm", "size", size)
        adb(args.serial, "shell", "wm", "density", density or "420")
        adb(args.serial, "shell", "am", "force-stop", PKG)
        # logcat -c can block on a busy buffer; best effort.
        try:
            subprocess.run(["adb", "-s", args.serial, "logcat", "-c"], capture_output=True, timeout=10)
        except subprocess.TimeoutExpired:
            pass
        adb(args.serial, "shell", "am", "start", "-n", PKG + "/.MainActivity")
        time.sleep(6)

        shot = os.path.join(args.out, "store-%s.png" % size)
        with open(shot, "wb") as fh:
            fh.write(subprocess.run(["adb", "-s", args.serial, "exec-out", "screencap", "-p"],
                                    capture_output=True, timeout=90).stdout)

        if args.quick:
            class R: returncode = 0; stdout = ""
            run = R()
        else:
            run = subprocess.run([sys.executable, harness, "-s", args.serial],
                                 capture_output=True, text=True, timeout=600)
        crash = "FATAL EXCEPTION" in adb(args.serial, "shell", "logcat", "-d", "-b", "crash")
        ok = run.returncode == 0 and not crash
        detail = ""
        if not ok:
            failures += 1
            tail = [l for l in run.stdout.splitlines() if "FAIL" in l or "SKIPPED" in l][:3]
            detail = " · ".join(tail) or ("crash buffer has a FATAL" if crash else "harness failed")
        rows.append({"size": spec, "ok": ok, "screenshot": shot, "detail": detail})
        print("%-16s %s%s" % (spec, "PASS" if ok else "FAIL", ("  " + detail) if detail else ""))

    adb(args.serial, "shell", "wm", "size", "reset")
    adb(args.serial, "shell", "wm", "density", "reset")
    adb(args.serial, "shell", "settings", "put", "system", "font_scale", "1.0")
    with open(os.path.join(args.out, "sweep.json"), "w", encoding="utf-8") as fh:
        json.dump(rows, fh, indent=2)
    print("\nSIZE SWEEP: %s (%d/%d)" % ("PASS" if failures == 0 else "FAIL",
                                       len(rows) - failures, len(rows)))
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
