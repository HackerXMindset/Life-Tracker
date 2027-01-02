#!/usr/bin/env python3
"""Keeps the Windows app's copies of the phone app's files equal to the originals.

  python tools/mirror_desktop.py          copy the originals over the copies
  python tools/mirror_desktop.py --check  fail if any copy differs (CI runs this)

Edit the phone's file, then run this. Never edit a copy by hand.
"""
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
KOTLIN = "app/src/main/java/com/lifetracker/app"
DESKTOP = "desktop/src"
PKG = "kotlin/com/lifetracker/app"

# (phone path from the repo root, where the copy goes under desktop/src)
MIRRORED = [(f"{KOTLIN}/data/{n}", f"{s}/{PKG}/data/{n}") for n, s in {
    "Tables.kt": "commonMain",
    "Entries.kt": "commonMain",
    "FoodTables.kt": "commonMain",
    "Nutrients.kt": "commonMain",
    "ActivityTable.kt": "desktopMain",
    "FoodExtras.kt": "desktopMain",
    "SavedMealItems.kt": "desktopMain",
    "HabitNotes.kt": "desktopMain",
    "HabitEditor.kt": "desktopMain",
    "HabitReminders.kt": "desktopMain",
    "HabitAuto.kt": "desktopMain",
    "HabitDeletes.kt": "desktopMain",
    "HabitPauses.kt": "desktopMain",
    "HabitOrder.kt": "desktopMain",
    "FoodLibrary.kt": "desktopMain",
    "FoodLogic.kt": "desktopMain",
    "FoodSource.kt": "desktopMain",
    "FoodStats.kt": "desktopMain",
    "OpenFoodFactsRead.kt": "desktopMain",
    "FoodAiRead.kt": "desktopMain",
    "AiWire.kt": "desktopMain",
    "OpenRouterAi.kt": "desktopMain",
    "AiHealth.kt": "desktopMain",
    "FoodFields.kt": "desktopMain",
    "FoodGrounding.kt": "desktopMain",
    "PhotoMeal.kt": "desktopMain",
    "FocusCredit.kt": "desktopMain",
    "HabitCalendar.kt": "desktopMain",
    "HabitRules.kt": "desktopMain",
    "HabitSteps.kt": "desktopMain",
    "HabitTicks.kt": "desktopMain",
    "HabitStats.kt": "desktopMain",
    "DayPieMath.kt": "desktopMain",
    "FocusTimer.kt": "desktopMain",
    "MoneyTables.kt": "desktopMain",
    "MoneyStats.kt": "desktopMain",
    "MoneyRange.kt": "desktopMain",
    "MoneyCategories.kt": "desktopMain",
    "MoneyTags.kt": "desktopMain",
    "BcCalc.kt": "desktopMain",
    "MoneyViews.kt": "desktopMain",
    "MoneyBudgets.kt": "desktopMain",
    "MoneyCalendar.kt": "desktopMain",
    "BackupRows.kt": "desktopMain",
    "SyncTables.kt": "desktopMain",
    "RowSync.kt": "desktopMain",
    "DayFile.kt": "desktopMain",
    "DayStore.kt": "desktopMain",
    "DayOutbox.kt": "desktopMain",
    "SharedSettings.kt": "desktopMain",
    "AgentArgs.kt": "desktopMain",
    "BudgetAlerts.kt": "desktopMain",
    "FocusSessions.kt": "desktopMain",
    "streak/StreakModels.kt": "desktopMain",
    "streak/StreakParser.kt": "desktopMain",
    "streak/StreakBackupWriter.kt": "desktopMain",
    "streak/StreakMerge.kt": "desktopMain",
    "streak/StreakDays.kt": "desktopMain",
}.items()] + [(f"{KOTLIN}/ui/theme/{n}", f"desktopMain/{PKG}/ui/theme/{n}") for n in (
    "PaperColors.kt",
    "ThemeMode.kt",
    "TallyMath.kt",
    "Wobble.kt",
)] + [(f"{KOTLIN}/ui/IconSets.kt", f"desktopMain/{PKG}/ui/IconSets.kt"),
      ("app/src/main/res/raw/icon_paths.txt", "desktopMain/resources/icon_paths.txt")
] + [(f"app/src/main/assets/fonts/{n}", f"desktopMain/resources/fonts/{n}") for n in (
    "SpaceMono-Regular.ttf",
    "SpaceMono-Bold.ttf",
)]


def main() -> int:
    check = "--check" in sys.argv
    bad = []
    for phone, pc in MIRRORED:
        src, dst = ROOT / phone, ROOT / DESKTOP / pc
        name = pathlib.Path(phone).name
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
