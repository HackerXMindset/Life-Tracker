# Windows app, phase 1, step 1: what can be reused

> [!NOTE]
> A count of the phone app's source files, made by a script on 19 December 2026. No code was moved or changed. The numbers are rough where it says so.

## The short answer

About a third of the phone app's logic can go to Windows exactly as it is. Another third can go once the database classes (the entities) go with it. The rest is tied to Android and has to be written again for the PC. The screens are the biggest part, and they can be reused only where they do not touch Android.

## The numbers

468 Kotlin files in total: 284 in `data` (the logic), 170 in `ui` (the screens), 14 elsewhere.

### `data` (284 files)

| Group | Files | What it means |
| --- | --- | --- |
| Plain logic, depends on nothing from Android or Room | 51 (6,934 lines) | Reusable as is. Habit calendar and rules, pauses, reminders, sleep and workout maths, pie and day maths, Gpx, replay rules, streak import, the Money range helpers. |
| Plain logic that uses the database classes | 50 | Reusable once the entities are shared too. Trips, places, streaks, focus timer, sleep schedule, food stats, day layout. |
| Plain logic whose names match something Android-bound | 43 | Needs a look file by file. The match is by class name, so it over-counts: names like `Metric`, `Summary`, `Done` and `Check` appear in several places. A second pass found 6 that look fine (Money categories, tags, calendar, stats, budgets and `AiHealth`). The rest are unclear. |
| Database classes and DAOs (Room) | 17 files | Reusable if Room works on the PC (see below). |
| Tied to Android | 123 files (23,104 lines) | Rewrite or replace. |

What ties those 123 files to Android, by number of files: `Context` 113, `androidx.core` about 80, Health Connect 25, `Intent` 26, `Uri` 20, `PendingIntent` 16, WorkManager 12, Google libraries 33. **OkHttp (10 files) works on the PC as it is.**

That is the whole of the tracking side that is phone only: Health Connect, calls, charging, usage access, sensors, alarms and reminders, widgets. It does not come to the PC. The PC gets its own versions where they make sense (reminders as Windows notifications, background work as a background service).

### The database

- 37 tables, 22 files with entities, 21 with DAOs.
- **420 DAO functions: 341 are `suspend`, 79 return `Flow`, none are blocking.** This matters: on desktop, Room only allows `suspend` and `Flow`, so the DAOs fit without a rewrite.
- Raw SQL outside Room (`openHelper`, `execSQL`) is in 5 files: `MoneyTables`, `Database`, `PlaceCategories`, `ActivityTypes`, `Nutrients`. These need touching.
- 42 migrations, written against Android's migration type. A new PC database starts at version 43 with no old data, so the old migrations do not need to come along; only future ones.
- Version 43 today. Android Room is 2.6.1, Kotlin 2.0.21.

Android's own page on Room for Kotlin Multiplatform says desktop (JVM) works, with the bundled SQLite driver, and that every non-Android DAO function must be `suspend` or `Flow`. Its example uses a newer Room line (`androidx.room3`) than the phone app uses. Whether it works with this app's Kotlin version has **not** been tried. That is step 2.

### `ui` (170 files)

| | Files |
| --- | --- |
| No Android-only import (plain Compose) | 51 |
| Mention `Context` | 94 |
| Use `activity-compose` (file pickers, permission launchers) | 66 |
| Use the Android map library | 61 |
| Use Google libraries | 61 |
| Use `AndroidViewModel` | 26 |

Plain Compose (the paper theme, cards, buttons, lists) moves to Compose for Desktop with little change. The 26 screens on `AndroidViewModel` need their state holders rewritten. The map screens (61) need a different map for Windows, with an offline option as the phone has. Pickers and launchers need replacing.

## Two ways to share the code

**A. One shared module.** Move the reusable files into a module that both the phone and the PC use. One copy, no drift. The cost: it changes how the Android app is built, and a mistake there breaks the phone app. CI is the only compiler.

**B. Mirror.** Leave the Android app alone and copy the reusable files into the desktop module with a script. A CI check fails if a mirrored file differs from its phone original. The cost: two copies of the files, kept equal by the check.

**Recommendation: B first.** It follows the rule that the Android app is never broken for the PC. If the number of mirrored files grows large, move them to a shared module (A) later, once the PC app is working. Your call.

## What is not known yet

- Whether Room runs on the PC with this Kotlin version (step 2).
- Whether Compose for Desktop's version lines up with the phone app's Compose version, so the 51 plain screens compile unchanged.
- The 43 unclear logic files, until they are read one by one.
- Which map to use on Windows.

## Next

Step 2: choose the PC database. Compare Room for desktop against plain SQLite, try the smallest example that builds in CI, and report.
