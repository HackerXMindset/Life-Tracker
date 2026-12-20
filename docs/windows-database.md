# Windows app, phase 1, step 2: the database

> [!NOTE]
> A test ran on a real Windows machine in CI (GitHub's `windows-latest`). It passed. This page says what was tried and what it means.

## The decision

**The Windows app uses Room, the same database library as the phone.** Plain SQLite was not needed.

## What was tried

A small separate project in `desktop/` (its own Gradle build, so the Android build never sees it) with:

- Kotlin Multiplatform 2.0.21 and KSP 2.0.21-1.0.28, the same Kotlin as the phone.
- Room 2.7.2 with the bundled SQLite driver (`androidx.sqlite:sqlite-bundled` 2.5.2), which ships SQLite inside the app so it does not depend on what Windows has.
- **The phone's own files, copied byte for byte:** `Tables.kt` (7 entities and 3 DAOs: habits, completions, categories, to-dos, notes, imports), plus the habit rules, calendar, steps, ticks and streak files.
- 5 tests on a real database file: a habit is saved and read back; a Flow sees what was written; saved completions feed the phone's own streak rule and give the right answer; a file reopens with its data; a query that deletes works.

Result: it compiled and all 5 tests passed on Windows. No change was needed to any phone file.

## Why Room and not plain SQLite

- The phone's entity and DAO files work on the PC **unchanged**. That is 22 entity files and 21 DAO files, 420 query functions. With plain SQLite every one of those would be rewritten and kept in step by hand.
- The audit found all 420 DAO functions are already `suspend` or `Flow`, the only kinds Room allows on the PC. This test confirms it for the habit DAOs.
- The same entities mean the phone's backup file can be read into the PC database without a translation layer.

## What does not carry over

- **`Database.kt` itself.** It uses Android's startup hooks and a `Context`. The PC gets its own `@Database` class that lists the same entities. A CI check will fail if the two lists differ.
- **The 42 old migrations.** They are written for Android's migration type. A new PC database starts at the phone's current version (43) with no old data, so it does not need them. Future migrations are written once for each side.
- **Raw SQL.** 5 files use it (`MoneyTables`, `Database`, `PlaceCategories`, `ActivityTypes`, `Nutrients`). They are adapted when those tables come over.
- **`org.json`.** Android has it built in. The PC adds the library (`org.json:json`).

## How copies stay equal

`tools/mirror_desktop.py` copies the listed files from the phone's `data` folder into `desktop/`. The Windows CI job runs it with `--check` first and fails if any copy differs from its original. Rule: change the phone's file, run the script, never edit a copy.

Files mirrored so far: `Tables.kt`, `HabitCalendar.kt`, `HabitRules.kt`, `HabitSteps.kt`, `HabitStats.kt`, `HabitTicks.kt`.

## Not tried yet

- Compose for Desktop next to this (step 3).
- The full 37-table database, with a backup loaded into it.
- Speed with years of data.
- Anything on a real screen. CI cannot show a window.

## Next

Step 3: project set-up. A Windows window with the paper theme and the sidebar, building in CI.
