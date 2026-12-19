# The Windows app: plan

> [!NOTE]
> This is a plan, not code. Nothing here is built yet. Each phase starts only when you say "continue".

## What you asked for

A Windows version of Life Tracker, with its own data on the PC, that does everything the Android app does, **and tracks what you do on the PC**: which programs you use and which websites you visit (in Brave), shown on a Timeline like the phone's.

Decided:

- **Language: Kotlin**, with **Compose Multiplatform for Desktop**. Same language and the same way of building screens as the phone app, so the paper look can be recreated and the plain-logic parts reused.
- **Browser: Brave.** Brave is built on Chromium, so a normal Chrome-style extension works. The extension talks to the PC app over a connection that never leaves your computer.
- **No sync with the phone for now.** The PC has its own data. The one bridge is the backup file: the PC can open a backup made by the phone, and make one the phone can open. Real two-way sync is a later job (the earlier two-phone plan is the starting point).

Not chosen, and why: Rust (nothing reusable from the phone app, young window toolkits), C# (every rule rewritten and kept in step by hand), Anthropic's new Rattle language (research preview, Linux only).

## What a PC can and cannot do

| On the phone | On the PC |
| --- | --- |
| Timeline, entries, to-dos, notes | Yes, all of it |
| Habits (rules, streaks, reminders, focus timer) | Yes |
| Food (database, photos, AI, water, weight) | Yes |
| Money | Yes |
| Stats | Yes, and with PC programs and websites too |
| Phone usage, calls, charging | No, only the phone can record them. They show up on the PC when you open a phone backup. |
| GPS, places, trips | Same: only from a phone backup |
| Steps, sleep, band data | Same: only from a phone backup |
| Programs and websites on the PC | New, PC only |

## How it is built (one idea per line)

- The Android app stays as it is and must never break. Its CI tests keep running on every pull request.
- A new `desktop` module holds the Windows app. Logic that has no Android in it is shared, not copied, once phase 1 shows it is safe. A first rough count: 141 of the 275 files in the phone's `data` folder import nothing from Android or Room. That count is only a start; phase 1 checks it properly.
- GitHub's own Windows machines build it. CI is the only compiler, as now.
- No admin rights needed, and everything stays on the PC.

---

## Phase 1: Foundations

Goal: an empty Windows app that builds, installs and opens, with the paper look.

1. **Audit.** List which logic files can be shared as they are, which need small changes, and which are Android only. Short report, no code moved yet.
2. **Pick the storage.** Compare Room's desktop support and plain SQLite for the PC database. Choose one, say why. The PC database must be able to hold what a phone backup holds.
3. **Project set-up.** Add the `desktop` module (and a shared one if the audit says yes). Windows window opens with a title and nothing else.
4. **CI on Windows.** A new workflow builds the app on a Windows machine and runs the tests.
5. **Installer and portable zip.** A normal installer with a Start menu icon, and a zip you can unzip and run anywhere. The release page gets both next to the Android APK.
6. **Paper theme.** Colours, fonts, cards, buttons, pills, dialogs, recreated for the desktop. A sidebar with the same tabs as the phone: Timeline, Food, Habits, Money, Stats, Settings.
7. **Window basics.** Remembers its size and position. Starts minimized to the tray if you choose.

Done when: you download the installer, it opens, and every tab shows an empty page in the paper look.

## Phase 2: Tracking programs on the PC

Goal: the app notices which program you are using, all day, quietly.

1. **Active window.** Every second or two, read which window is in front: program name, program icon, window title.
2. **Idle.** When there has been no mouse or keyboard for a few minutes, stop counting. Locked screen and sleep also stop it.
3. **Sessions.** Join readings into blocks ("Visual Studio Code, 09:14 to 10:02"), the way the phone joins app use. Short flicks between windows are folded in.
4. **Runs by itself.** Tray icon, optional start with Windows, keeps tracking when the window is closed. Uses very little memory and battery.
5. **Control.** One switch to pause. A list of programs to ignore. Window titles can be switched off (some titles show private things).
6. **Storage and tests.** Sessions saved in the PC database. The joining, idle and ignore rules are plain logic with unit tests.

Done when: after a day, the app can list every program you used and for how long, and the numbers match what you remember.

## Phase 3: The Brave extension

Goal: websites, with time on each, linked to the app.

1. **Look at how others do it.** ActivityWatch's browser watcher is the main one. Check its licence and its approach. Ideas only; the code is written fresh.
2. **The connection.** The PC app listens on `127.0.0.1` only (never the network) with a one-time pairing code, so no other program or website can feed it fake data.
3. **The extension.** A Manifest V3 extension: the tab in front, its address and title, and when you switch tab, window or go idle. Private windows are **not** recorded unless you switch that on.
4. **What is kept.** A setting chooses full address, or only the site name. A list of sites to never record (banks, health, anything you add).
5. **Matching programs and sites.** While Brave is in front, the block shows the site, not just "brave.exe".
6. **Install guide.** Step by step for Brave: load it, pair it, check it works. Packaging for the Chrome Web Store is optional and later.
7. **Backup route.** If the extension is not installed, read Brave's history file instead (visit times only, no durations), clearly labelled as less exact.

Done when: a day in Brave shows up as sites with minutes, and private windows leave nothing.

## Phase 4: The PC Timeline and Stats

Goal: see the PC day the way you see the phone day.

1. **Timeline day view.** Strip and pie of the day with program and site blocks, in the phone's style. Day picker, week and month moves.
2. **Categories.** Rules turn programs and sites into categories (Work, Study, Social, Games...). Same idea as the phone's app categories; your own rules, editable.
3. **Fix and merge.** Change a block's category, hide it, join periods, with the original data never touched.
4. **Stats.** Totals by day or any range: top programs, top sites, time per category, longest focus stretch, a simple trend.
5. **Focus.** A focus timer that blocks counting distractions (reports only; no blocking of sites).
6. **Tests.** Block joining, category rules and totals with unit tests.

Done when: you can open yesterday and read it at a glance, and change what is wrong.

## Phase 5: The rest of the app

Goal: everything else the phone does. Each tab is its own small pull requests, in this order.

1. **Entries, to-dos, notes** and the manual Timeline log.
2. **Habits.** The rules (schedules, streaks, pauses, notes, reminders as Windows notifications, focus timer). Classic cards only. Streak's own Windows idea of reminders that work with the window closed is the model.
3. **Food.** The food list and photos, meals, water, weight, vitamins, goals, fasting. The AI parts (photo, barcode, describe) use your own keys, same rule as the phone: calories come from the food database first, the AI never invents them.
4. **Money.** Income, spending, monthly items, quick-log, categories.
5. **Backup, both ways.** Open a phone backup on the PC (this brings in phone usage, calls, places, trips, steps and sleep to look at). Make a PC backup the phone can open. A format check so neither side breaks the other.
6. **Settings.** Every switch, goal and rule, and every feature switchable off, with off meaning really off.
7. **Agent / AI helper.** Last, once the data is all there.

Done when: you can open a phone backup on the PC and every tab has what the phone has, except what only a phone can record.

## Phase 6: Polish and release

Goal: something you can live with daily.

1. **Speed and memory.** A fixed budget: the tracker stays small while idle, and a day with years of history still opens quickly. Measure, fix, measure again.
2. **Keyboard and mouse.** Shortcuts, right-click menus (as Streak did), drag to reorder, search everywhere.
3. **Reliability.** Survives sleep, a crash, a full disk, a changed screen size, and Brave being closed mid-visit. Nothing is lost or counted twice.
4. **Privacy check.** A screen that lists exactly what is recorded and where it is stored, one button to delete a range, nothing leaves the PC.
5. **Updates.** A "new version available" notice with a link, no silent installing.
6. **Release.** CI builds the installer and portable zip on every release, with plain release notes. The README gets the Windows download and a short guide.
7. **Your test sheet.** Ten steps for a real day on your PC, since I cannot run Windows myself.

Done when: you have used it for a full week and the list of things to fix is short.

---

## Rules for this project

1. One phase is many small pull requests, always from fresh `main`, never stacked.
2. After each pull request: a short report (what came out, one next step), then wait for "continue".
3. Every step looks at open-source apps first and says what it found, then writes its own code.
4. Every pull request has unit tests for its rules and says plainly what was **not** verified. A Windows screen can only be checked by you, since CI cannot look at it.
5. The Android app is never broken to make the PC app work.
6. Nothing is recorded without a visible switch, and switching it off stops it fully.
7. No keys or passwords in the code, the logs or the chat.

## What you will have to do

- Try each build on your PC and tell me what looks or works wrong.
- Install the Brave extension yourself in phase 3 (I will write the exact steps).
- Tell me if Windows asks for permissions or a firewall prompt.

## Not in this plan

- Live sync between phone and PC (later; the backup file is the bridge until then).
- macOS and Linux.
- Reading the PC's data from the phone.
- Blocking websites or programs. This is tracking only.
