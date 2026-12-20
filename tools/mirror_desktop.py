#!/usr/bin/env python3
"""Keeps the Windows app's copies of the phone app's files equal to the originals.

  python tools/mirror_desktop.py          copy the originals over the copies
  python tools/mirror_desktop.py --check  fail if any copy differs (CI runs this)

Edit the phone's file, then run this. Never edit a copy by hand.
"""
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
PHONE = ROOT / "app/src/main/java/com/lifetracker/app/data"
PC = ROOT / "desktop/src"

# file in the phone's data folder -> source set of the Windows app that holds the copy
MIRRORED = {
    "Tables.kt": "commonMain",
    "HabitCalendar.kt": "desktopMain",
    "HabitRules.kt": "desktopMain",
    "HabitSteps.kt": "desktopMain",
    "HabitTicks.kt": "desktopMain",
    "HabitStats.kt": "desktopMain",
}


def copy_of(name: str) -> pathlib.Path:
    return PC / MIRRORED[name] / "kotlin/com/lifetracker/app/data" / name


def main() -> int:
    check = "--check" in sys.argv
    bad = []
    for name in MIRRORED:
        src, dst = PHONE / name, copy_of(name)
        if not src.exists():
            bad.append(f"{name}: the phone's original is missing")
        elif check:
            if not dst.exists() or dst.read_bytes() != src.read_bytes():
                bad.append(f"{name}: the Windows copy differs from the phone's file. Run: python tools/mirror_desktop.py")
        else:
            dst.parent.mkdir(parents=True, exist_ok=True)
            dst.write_bytes(src.read_bytes())
    for line in bad:
        print("MIRROR:", line)
    if not check:
        print(f"copied {len(MIRRORED)} files")
    return 1 if bad else 0


sys.exit(main())
