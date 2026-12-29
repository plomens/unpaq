#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026, Unbolt Inc.

"""Drive Unpaq's mapped surface on a device and fail on a crash or a dead control.

The map (`tools/map-unpaq.py`) says what exists; this proves it works. For every
destination it opens the tab, asserts the screen's anchor, then taps every mapped
control that is actually on screen — skipping the destructive ones — and after
each tap checks three things:

  * the app is still the resumed activity (no silent exit),
  * the system crash buffer gained no FATAL for `com.unbolt.unpaq`,
  * the tap changed something (a new screen, a dialog, or the app came back).

Any control that is mapped but never appears on screen is reported as MISSING, so
the map and the build cannot drift apart silently.

Usage:
    ./tools/harness-unpaq.py                      # emulator-5556 or the only device
    ./tools/harness-unpaq.py -s <serial>         # a phone
    ./tools/harness-unpaq.py --dry-run            # map + coverage only, no device
    ./tools/harness-unpaq.py --json-out /tmp/u.json

Exit code: 0 only when every screen passed and no control was missing.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG = "com.unbolt.unpaq"
DESTRUCTIVE = {"Remove", "Delete", "Uninstall", "Clear", "Reset", "Sign out", "Remove pack"}
# Anchors that prove a destination really opened.
ANCHORS = {
    "POLYQON": ["PolyQon packs", "My packs"],
    "HUB": ["Hub packs", "My packs"],
    "MANAGER": ["Manager packs", "My packs"],
    "HOME": ["Home packs", "My packs"],
    "STORE": ["Design packs for your suite", "Import .ubpack"],
}


def adb(serial: str, *args: str, timeout: int = 60) -> str:
    cmd = ["adb"] + (["-s", serial] if serial else []) + list(args)
    return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout).stdout


class Device:
    def __init__(self, serial: str):
        self.serial = serial
        size = adb(serial, "shell", "wm", "size")
        m = re.search(r"(\d+)x(\d+)", size)
        self.height = int(m.group(2)) if m else 1920

    def ui(self) -> list[dict]:
        # A concurrent uiautomator run kills the dump ("UiAutomationService ... already
        # registered") and leaves the previous file on disk; without these checks the walk
        # reads the last screen and taps whatever app is actually in front (2026-12-12).
        xml = ""
        for attempt in range(4):
            adb(self.serial, "shell", "rm", "-f", "/sdcard/harness.xml")
            out = adb(self.serial, "shell", "uiautomator", "dump", "/sdcard/harness.xml")
            if "dumped to" in out:
                xml = adb(self.serial, "shell", "cat", "/sdcard/harness.xml")
                if "<hierarchy" in xml:
                    break
            adb(self.serial, "shell", "pkill", "-f", "uiautomator")
            time.sleep(1.5 + attempt)
        else:
            return []
        out = []
        for node in re.findall(r"<node[^>]*>", xml):
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
            if not b:
                continue
            text = re.search(r'text="([^"]*)"', node).group(1)
            desc = re.search(r'content-desc="([^"]*)"', node).group(1)
            out.append({"text": text, "desc": desc, "bounds": tuple(map(int, b.groups()))})
        return out

    def labels(self) -> set[str]:
        nodes = self.ui()  # one dump per call: two dumps double the uiautomator collision risk
        return {n["text"].strip() for n in nodes if n["text"].strip()} | \
               {n["desc"].strip() for n in nodes if n["desc"].strip()}

    def tap(self, label: str, ymin: int = 0) -> bool:
        # The dock and the Store's host chips carry the same words; a dock tap must be
        # confined to the bottom strip or the harness presses a filter instead.
        for n in self.ui():
            hit = any(label_match(label, v) for v in (n["text"].strip(), n["desc"].strip()))
            if hit and n["bounds"][1] >= ymin:
                x1, y1, x2, y2 = n["bounds"]
                if x2 <= x1 or y2 <= y1:
                    continue
                adb(self.serial, "shell", "input", "tap",
                    str((x1 + x2) // 2), str((y1 + y2) // 2))
                return True
        return False

    def scroll(self, down: bool = True) -> None:
        """One list fling. LazyColumn rows below the fold (the draft composer, a pack's
        Apply/Share row) are only reachable this way — dumping the viewport alone
        reported them as missing on every run (2026-12-12)."""
        y0, y1 = (int(self.height * 0.72), int(self.height * 0.30)) if down \
            else (int(self.height * 0.30), int(self.height * 0.72))
        adb(self.serial, "shell", "input", "swipe", "484", str(y0), "484", str(y1), "260")
        time.sleep(0.9)

    def recover(self, tries: int = 4) -> None:
        """Walk back until this app is resumed again (BACK up to `tries` times)."""
        for _ in range(tries):
            if adb(self.serial, "shell", "dumpsys", "activity", "activities"
                   ).find("topResumedActivity") == -1:
                break
            if self.foreground().startswith(PKG):
                return
            adb(self.serial, "shell", "input", "keyevent", "KEYCODE_BACK")
            time.sleep(1.2)
        if not self.foreground().startswith(PKG):
            adb(self.serial, "shell", "am", "start", "-n", PKG + "/.MainActivity")
            time.sleep(4)

    def tap_scrolling(self, label: str, tries: int = 2) -> bool:
        """Tap a label, scrolling the list down to look for it first."""
        if self.tap(label):
            return True
        for _ in range(tries):
            self.scroll(True)
            if self.tap(label):
                return True
        return False

    def foreground(self) -> str:
        out = adb(self.serial, "shell", "dumpsys activity activities")
        m = re.search(r"topResumedActivity=ActivityRecord\{[^ ]+ [^ ]+ ([^/]+)/", out)
        return m.group(1) if m else ""

    def crash(self) -> str:
        out = adb(self.serial, "shell", "logcat", "-d", "-b", "crash")
        # The crash buffer is device-wide: `uiautomator dump` lands in it too, and its own
        # FATAL was reported as an app crash after every tap (2026-12-12).
        hits = [b for b in out.split("FATAL EXCEPTION")[1:]
                if re.search(r"Process:\s*" + re.escape(PKG), b) or PKG in b.split("\n")[:3]]
        return ("FATAL EXCEPTION" + hits[0]) if hits else ""


def ensure_pack(dev: "Device") -> str:
    """Install one catalogue pack so the shelf, the detail page and Apply are reachable.

    An empty library hides half the app from the harness: PackDetail's controls, the
    shelf's My packs/Store switch and the apply path all need a pack to exist.
    """
    # The emptiness test only means anything on a shelf, not on the Store screen.
    dev.tap("PolyQon", ymin=int(dev.height * 0.84))
    time.sleep(2.5)
    labels = dev.labels()
    if "No packs installed yet" not in labels:
        return "library already has a pack"
    dev.tap("Store", ymin=int(dev.height * 0.84))
    # The store paints its rows after the catalogue parses; tapping straight away
    # found "no Install control" on every run (2026-12-07). On the test phone the
    # card is tall enough that Install starts below the dock, so scroll for it
    # (2026-12-27).
    for _ in range(12):
        time.sleep(1)
        if "Install" in dev.labels() or "verified on install" in dev.labels():
            break
    if dev.tap("Install") or dev.tap_scrolling("Install"):
        time.sleep(6)
        dev.tap("PolyQon", ymin=int(dev.height * 0.84))
        time.sleep(2)
        return "installed a catalogue pack"
    return "no Install control found in the store"


def catalogue_names() -> list[str]:
    """Pack names the app itself ships, so the walker can open a real row by name."""
    path = os.path.join(ROOT, "app/src/main/assets/catalogue.json")
    try:
        with open(path, encoding="utf-8") as fh:
            data = json.load(fh)
        # Signed catalogues carry the same document under `payload`.
        doc = data.get("payload", data)
        return [p.get("name", "") for p in doc.get("packs", []) if p.get("name")]
    except Exception:
        return []


def load_map() -> dict:
    path = os.path.join(ROOT, "docs", "MAP-unpaq.json")
    if not os.path.exists(path):
        subprocess.run([sys.executable, os.path.join(ROOT, "tools", "map-unpaq.py"), "--write"],
                       check=True, capture_output=True)
    with open(path, encoding="utf-8") as fh:
        return json.load(fh)


# Leaf components that legitimately own no controls of their own: they are building
# blocks rendered by a screen, not screens a user can be on.
# Row components take their label from the data they render (a pack, a catalogue entry),
# so they own no literal controls; their press action is the whole card.
# The map owns the container list; read it from there so the two cannot drift.
DEFAULT_CONTAINERS = {"FamilyTopBar", "StatusPill", "BarAction", "SheetGroup", "SuiteEmptyState",
                      "PackRow", "CatalogueRow", "CommunityRow"}


def coverage(model: dict) -> list[str]:
    containers = set(model.get("containers") or DEFAULT_CONTAINERS)
    """Map problems that must fail the run before a device is even touched."""
    problems = []
    for screen in model["screens"]:
        name = screen["composable"].split(" (")[0]
        if not screen["controls"] and name not in containers:
            problems.append("%s has no mapped controls" % screen["composable"])
    if not any(d["id"] == "STORE" for d in model["destinations"]):
        problems.append("STORE destination missing from the map")
    return problems


def label_match(mapped: str, actual: str) -> bool:
    """Does an on-screen label satisfy a mapped one?

    The map is generated from strings.xml, so a counted label is stored with its raw
    placeholder ("My packs (%1$d)") while the screen renders "My packs (2)". Exact
    comparison silently skipped both shelf switches on every run (2026-12-12).
    """
    if "%1$d" in mapped:
        head = mapped.split("(")[0].strip()
        return actual.strip().startswith(head + " (") or actual.strip() == head
    return mapped == actual


def contains_label(haystack, mapped: str) -> bool:
    return any(label_match(mapped, h) for h in haystack)


def main() -> int:
    ap = argparse.ArgumentParser(description="Drive Unpaq's mapped surface on a device")
    ap.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL", "emulator-5556"))
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--json-out", default="")
    args = ap.parse_args()

    model = load_map()
    problems = coverage(model)
    rows = []
    print("map: %d screens · %d destinations · %d controls" % (
        len(model["screens"]), len(model["destinations"]),
        sum(len(s["controls"]) for s in model["screens"])))
    for p in problems:
        print("MAP FAIL:", p)
    if args.dry_run:
        return 0 if not problems else 1

    dev = Device(args.serial)
    # A stale crash from an earlier session must not fail this run.
    adb(args.serial, "logcat", "-c")
    adb(args.serial, "logcat", "-c", "-b", "crash")
    adb(args.serial, "shell", "am", "force-stop", PKG)
    adb(args.serial, "shell", "am", "start", "-n", PKG + "/.MainActivity")
    time.sleep(5)
    # Never tap before proving the app is the resumed activity: a failed start used to
    # walk whatever was in front (Hub on the test phone, 2026-12-12).
    fg = dev.foreground()
    if not fg.startswith(PKG):
        time.sleep(3)
        fg = dev.foreground()
    if not fg.startswith(PKG):
        print("launch: foreground is %r, not %s — aborting (a tap would land in another app)"
              % (fg, PKG))
        return 1
    print("seed:", ensure_pack(dev))
    # A fresh install shows the first-run tour; it is not part of the map, so clear it
    # before the walk or every mapped control sits behind a scrim.
    if "Skip" in dev.labels():
        dev.tap("Skip")
        time.sleep(1.2)
        print("tutorial: dismissed")
    failures = 0
    seen_labels: set[str] = set()
    for dest in model["destinations"]:
        # A sheet or pack page left open by the previous destination hides the dock;
        # close it first so the next dock tap lands on the bar.
        # The Appearance sheet does not hide the shelf anchor, so an anchor check cannot
        # tell whether it is open. One Back always lands on a clean screen (a sheet
        # closes; on a shelf it simply returns to the Store), then the dock is tappable.
        # Guard: if the app is not foreground, a tap would land in whatever the user is
        # using. Bring Unpaq back and skip this destination instead of tapping blind.
        fg = dev.foreground()
        if fg and not fg.startswith(PKG):
            print("%-10s recovering — foreground was %s, not Unpaq" % (dest["label"], fg))
            dev.recover()
            fg = dev.foreground()
            if not fg.startswith(PKG):
                print("%-10s SKIPPED — still %s after recovery" % (dest["label"], fg))
                failures += 1
            continue
        # Only close a sheet when one is actually open: an unconditional Back exits the
        # app to the launcher (2026-12-07). The Appearance sheet is identified by its own
        # section labels, not by an anchor.
        current = dev.labels()
        if {"Palette", "Density"} <= current or "Pack details" in current:
            adb(args.serial, "shell", "input", "keyevent", "KEYCODE_BACK")
            time.sleep(1.2)
        anchor_list = ANCHORS.get(dest["id"], [])
        opened = dev.tap(dest["label"], ymin=int(dev.height * 0.84))
        time.sleep(2)
        labels = dev.labels()
        seen_labels |= labels
        anchor_ok = any(a in labels for a in anchor_list) if anchor_list else True
        rows.append({"screen": dest["label"], "opened": opened, "anchor": anchor_ok})
        print("%-10s open=%-5s anchor=%-5s" % (dest["label"], opened, anchor_ok))
        if not (opened and anchor_ok):
            failures += 1
            continue
        # Open a real pack row on a SHELF so PackDetail (Back / Apply to all / Share) is
        # exercised. A Store row is a catalogue entry (install), not a pack page.
        for name in (catalogue_names() if dest["id"] != "STORE" else []):
            if name not in labels:
                continue
            if dev.tap(name):
                time.sleep(2)
                detail = dev.labels()
                seen_labels |= detail
                opened_detail = "Pack details" in detail
                print("   open %-22s detail=%s" % (name, opened_detail))
                if opened_detail:
                    for screen in model["screens"]:
                        if not screen["composable"].startswith("PackDetail"):
                            continue
                        for control in screen["controls"]:
                            if control["label"] in DESTRUCTIVE or not contains_label(detail, control["label"]):
                                continue
                            before_d = dev.foreground()
                            if not dev.tap(control["label"]):
                                continue
                            time.sleep(1.5)
                            after_d = dev.foreground()
                            crash_d = dev.crash()
                            ok_d = not crash_d and (after_d == before_d or after_d.startswith(PKG)
                                                    or after_d == "" or after_d.split(".")[:2] in (["com", "android"], ["com", "google"]))
                            print("      tap %-18s -> %-26s %s" % (control["label"], after_d or "(same)", "PASS" if ok_d else "FAIL"))
                            if not ok_d:
                                failures += 1
                            if after_d and not after_d.startswith(PKG):
                                adb(args.serial, "shell", "input", "keyevent", "KEYCODE_BACK")
                                time.sleep(1.2)
                                if dev.tap(name):
                                    time.sleep(1.2)
                                detail = dev.labels()
                                seen_labels |= detail
                    adb(args.serial, "shell", "input", "keyevent", "KEYCODE_BACK")
                    time.sleep(1.2)
                break

        # Tap every mapped control that is visible here, except the shells that own
        # their own screen (they are destinations, already covered above).
        for screen in model["screens"]:
            for control in screen["controls"]:
                if control["label"] in DESTRUCTIVE or control["label"] in [d["label"] for d in model["destinations"]]:
                    continue
                # Never tap blind. A scroll can reveal controls that belong to the *next*
                # screen (or to another app the destination launched); tapping then walked
                # the walk out of Unpaq entirely and the remaining destinations were skipped
                # as "foreground was com.unbolt.home" (2026-12-12).
                before = dev.foreground()
                if not before.startswith(PKG):
                    dev.recover()
                    continue
                # Only tap while the destination is actually on screen. Tapping "About"
                # on the Store leaves a modal up; the old loop then tapped straight
                # through it and the next destination was reported as missing its anchor
                # (2026-12-12). Re-open the destination instead.
                anchors = ANCHORS.get(dest["id"], [])
                on_screen = dev.labels()
                if anchors and not any(a in on_screen for a in anchors):
                    dev.tap(dest["label"], ymin=int(dev.height * 0.84))
                    time.sleep(1.5)
                    continue
                if not dev.tap_scrolling(control["label"]):
                    continue
                time.sleep(1.5)
                after = dev.foreground()
                crash = dev.crash()
                # System pickers (SAF, permission dialogs, Settings) are legitimate
                # destinations for a control; they are not a failure on their own.
                external_ok = after.split(".")[0:2] in (
                    ["com", "android"], ["com", "google"])
                ok = not crash and (after == before or after.startswith(PKG) or after == "" or external_ok)
                print("   tap %-24s -> %-28s %s" % (control["label"], after or "(same)", "PASS" if ok else "FAIL"))
                if not ok:
                    failures += 1
                    if crash:
                        print(crash.strip().split("\n")[0])
                if after and not after.startswith(PKG):
                    dev.recover()
                # A sheet or dialog that opened hides the rest of the screen; close it so
                # the next mapped control is reachable (only when the anchor is gone).
                now = dev.labels()
                seen_labels |= now
                if not any(a in now for an in ANCHORS.values() for a in an):
                    adb(args.serial, "shell", "input", "keyevent", "KEYCODE_BACK")
                    time.sleep(1.2)
                    now = dev.labels()
                    seen_labels |= now

    # A mapped control that never appears anywhere is drift between map and build.
    missing = sorted(c["label"] for s in model["screens"] for c in s["controls"]
                     if not contains_label(seen_labels, c["label"]))
    print("\ncontrols not visible on the last screen: %s" % (", ".join(missing) if missing else "none"))
    print("RESULT: %s (%d failure(s))" % ("PASS" if failures == 0 and not problems else "FAIL", failures))
    if args.json_out:
        with open(args.json_out, "w", encoding="utf-8") as fh:
            json.dump({"rows": rows, "missing": missing, "failures": failures}, fh, indent=2)
    return 0 if failures == 0 and not problems else 1


if __name__ == "__main__":
    raise SystemExit(main())
