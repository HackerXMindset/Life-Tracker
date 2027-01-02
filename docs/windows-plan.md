# The Windows app: plan

> [!NOTE]
> This is a plan, not code. Nothing here is built yet. Each phase starts only when you say "continue".

## Progress

✅ done and merged · 🟡 built, waiting to be merged or partly done · ⬜ not started. Each pull request ticks its steps off in this file.

## What you asked for

A Windows version of Life Tracker, with its own data on the PC, that does everything the Android app does, **and tracks what you do on the PC**: which programs you use and which websites you visit (in Brave), shown on a Timeline like the phone's.

Decided:

- **Language: Kotlin**, with **Compose Multiplatform for Desktop**. Same language and the same way of building screens as the phone app, so the paper look can be recreated and the plain-logic parts reused.
- **Browser: Brave.** Brave is built on Chromium, so a normal Chrome-style extension works. The extension talks to the PC app over a connection that never leaves your computer.
- **Folder sync with Syncthing, same method as Streak** (decided 20 December, built in phase 5, step 5). Each device writes small change files into one shared folder, Syncthing copies the folder, the other side merges by "last changed" time. Habits first. See the end of this file.
- **No live sync with the phone for now.** The PC has its own data. The one bridge is the backup file: the PC can open a backup made by the phone, and make one the phone can open. Real two-way sync is a later job (the earlier two-phone plan is the starting point).

Not chosen, and why: Rust (nothing reusable from the phone app, young window toolkits), C# (every rule rewritten and kept in step by hand), Anthropic's new Rattle language (research preview, Linux only).

## What a PC can and cannot do

| On the phone | On the PC |
| --- | --- |
| Timeline, entries, to-dos, notes | Yes, all of it |
| Habits (rules, streaks, reminders, focus timer) | Yes |
| Food (database, photos, AI, water, weight) | Yes |
| Money | Yes |
| Stats | Yes, and with PC programs and websites too |
| Phone usage, calls, charging | No, only the phone can record them. The PC shows them when sync through the shared folder is on. |
| GPS, places, trips | Same: recorded on the phone, shown on the PC through sync |
| Steps, sleep, band data | Same: recorded on the phone, shown on the PC through sync |
| Programs and websites on the PC | New, PC only |

## How it is built (one idea per line)

- The Android app stays as it is and must never break. Its CI tests keep running on every pull request.
- A new `desktop` module holds the Windows app. Logic that has no Android in it is shared, not copied, once phase 1 shows it is safe. The audit in [windows-audit.md](windows-audit.md) counted 51 logic files that import nothing from Android or Room, and 50 more that only need the database classes.
- GitHub's own Windows machines build it. CI is the only compiler, as now.
- No admin rights needed, and everything stays on the PC.

---

## Phase 1: Foundations

Goal: an empty Windows app that builds, installs and opens, with the paper look.

1. ✅ **Audit.** List which logic files can be shared as they are, which need small changes, and which are Android only. Short report, no code moved yet. *Done: [windows-audit.md](windows-audit.md), PR #360.*
2. ✅ **Pick the storage.** Compare Room's desktop support and plain SQLite for the PC database. Choose one, say why. The PC database must be able to hold what a phone backup holds. *Chosen: Room, tested on Windows in CI: [windows-database.md](windows-database.md). PR #362.*
3. ✅ **Project set-up.** Add the `desktop` module (and a shared one if the audit says yes). Windows window opens with a title and nothing else. *Done: `desktop/` opens a Compose window titled "Kairos"; a test checks that it shows its name.*
4. ✅ **CI on Windows.** A new workflow builds the app on a Windows machine and runs the tests. *Done: the `Windows app` workflow runs the copy check, then builds and tests the app on a Windows machine on every change to `desktop/` or the shared logic files.*
5. ✅ **Installer and portable zip.** A normal installer with a Start menu icon, and a zip you can unzip and run anywhere. The release page gets both next to the Android APK. *Done: `Kairos-Windows-Setup.msi` (per-user install, no administrator needed) and `Kairos-Windows-Portable.zip`, about 88 MB each, are built on a Windows machine on every change and published under Releases as "Kairos for Windows (latest)" (main) or a "test build" (other branches). CI starts the portable copy and checks it keeps running. Each build has its own version (0.1.<run number>), so a newer installer replaces an older one without uninstalling. The files are unsigned, so Windows SmartScreen asks you to click "More info", then "Run anyway".*
6. ✅ **Paper theme.** Colours, fonts, cards, buttons, pills, dialogs, recreated for the desktop. A sidebar with the same tabs as the phone: Timeline, Food, Habits, Money, Stats, Settings. *Done: the phone's colours (light and dark), wobbly shapes and Space Mono font are copied byte for byte (checked in CI); cards, buttons, pills, switch, heading and chip are redrawn for Windows in `PaperParts.kt`; the sidebar opens a page per tab (each says what will come, in "Not built yet" cards); Settings has a System / Light / Dark theme choice that works.*
7. ✅ **Window basics.** Remembers its size and position. Starts minimized to the tray if you choose. *Done: size, place and maximized state are saved to `%APPDATA%\Kairos\desktop.json` (a window that was on a screen that is gone is brought back; tiny or huge sizes are pulled into range; a half-written file can never be left). A tray icon with Open, "Start hidden in the tray", "Closing the window keeps it running" and Quit. The same two choices and the theme are on the Settings page. The tray icon is a plain drawn "K" for now.*

Done when: you download the installer, it opens, and every tab shows an empty page in the paper look. **Phase 1 is finished once this is merged.**

## Phase 2: Tracking programs on the PC

Goal: the app notices which program you are using, all day, quietly.

1. ✅ **Active window.** Every second or two, read which window is in front: program name, program icon, window title. *Done: `WindowsReader` asks Windows (through the JNA library) which window is in front, its program and title, and how long since the last key or mouse move. It never throws; CI runs it on a real Windows machine. The program icon is left for later.*
2. ✅ **Idle.** When there has been no mouse or keyboard for a few minutes, stop counting. Locked screen and sleep also stop it. *Done: no key or mouse for 3 minutes (the same limit as ActivityWatch's AFK watcher) ends the block at the moment the limit was crossed; a locked screen (LockApp or LogonUI in front), no window, or a gap in the readings (sleep) ends it too. Watching counts: while Brave is in front and its tab plays sound, no input is not idle (a switch in Settings, like ActivityWatch's audible-tab option).*
3. ✅ **Sessions.** Join readings into blocks ("Visual Studio Code, 09:14 to 10:02"), the way the phone joins app use. Short flicks between windows are folded in. *Done in `SessionBuilder`: a switch to another program counts only after 10 seconds, and then starts at the moment you switched; a block keeps the title it began with; blocks under a second are dropped. 16 unit tests.*
4. 🟡 **Runs by itself.** Tray icon, optional start with Windows, keeps tracking when the window is closed. Uses very little memory and battery. *Done: the tracker starts with the app, keeps running while the window is hidden in the tray, and Settings has a Start with Windows switch. It and keeping running after the window closes are on from the first run. On the Windows build machine it held 142 MB in the tray. Still to do: measure memory use on a real PC.*
5. ✅ **Control.** One switch to pause. A list of programs to ignore. Window titles can be switched off (some titles show private things). *Done and tested: the pause switch, the ignore list editor and the titles switch, in Settings (pause also in the tray). A "Right now" card on the Timeline page shows what is being counted.*
6. ✅ **Storage and tests.** Sessions saved in the PC database. The joining, idle and ignore rules are plain logic with unit tests. *Blocks are saved in `activity.db` (Room) next to the other app files, and website visits in a second table there. A long one is saved while it goes on and lengthened, so a crash loses about a minute.*

Done when: after a day, the app can list every program you used and for how long, and the numbers match what you remember.

## Phase 3: The Brave extension

Goal: websites, with time on each, linked to the app.

1. ✅ **Look at how others do it.** ActivityWatch's browser watcher is the main one. Check its licence and its approach. Ideas only; the code is written fresh. *Looked at aw-watcher-web (MPL-2.0); ideas only.*
2. ✅ **The connection.** The PC app listens on `127.0.0.1` only (never the network) with a one-time pairing code, so no other program or website can feed it fake data. *Done: the app listens while it runs, and Settings shows the pairing code.*
3. ✅ **The extension.** A Manifest V3 extension: the tab in front, its address and title, and when you switch tab, window or go idle. Private windows are **not** recorded unless you switch that on. *Built and unit-tested; not yet tried in a real Brave.*
4. ✅ **What is kept.** A setting chooses full address, or only the site name. A list of sites to never record (banks, health, anything you add). *Done in the extension settings: site only (default), page, or full address, plus the never-record list.*
5. ✅ **Matching programs and sites.** While Brave is in front, the block shows the site, not just "brave.exe". *Done: inside a browser block the Timeline shows the site the extension reported; a site never adds time outside the browser.*
6. ✅ **Install guide.** Step by step for Brave: load it, pair it, check it works. Packaging for the Chrome Web Store is optional and later. *Written (`docs/brave-extension-install.md`); not yet tried in a real Brave.*
7. ✅ **Backup route.** If the extension is not installed, read Brave's history file instead (visit times only, no durations), clearly labelled as less exact. *Done and tested on a made-up history file: on a day with no recorded websites, the Timeline has a "Look in the history" button that lists when each page was opened. Nothing is read until it is pressed and nothing is saved; hidden time stays hidden; it includes sites on the extension's never-record list, and the card says so. Not yet tried on a real Brave history.*

Done when: a day in Brave shows up as sites with minutes, and private windows leave nothing.

## Phase 4: The PC Timeline and Stats

Goal: see the PC day the way you see the phone day.

1. ✅ **Timeline day view.** Strip and pie of the day with program and site blocks, in the phone's style. Day picker, week and month moves. *Done: day, week and month moves, a week row to pick a day, a 24-hour strip (click to read it), a pie, top programs and websites, and the blocks in order. Not yet seen on a real screen.*
2. ✅ **Categories.** Rules turn programs and sites into categories (Work, Study, Social, Games...). Same idea as the phone's app categories; your own rules, editable. *Done: the phone's activity names (Work, Study, Reading, Creative, Movies and shows, Friends, Shopping, Screen and leisure), a short built-in list, and "Not sorted" for the rest. Change any program's or website's label on the Timeline.*
3. ✅ **Fix and merge.** Change a block's category, hide it, join periods, with the original data never touched. *Done and tested: click a row under In order to give that time a category, hide it, or join it to the next period of the same thing (within an hour). Changes are kept in `edits.json`, laid over the record, and each has Undo, like the phone's Timeline. Not yet seen on a real screen.*
4. ✅ **Stats.** Totals by day or any range: top programs, top sites, time per category, longest focus stretch, a simple trend. *Done and tested: a day, 7, 30 or 90 days, or your own dates (at most a year), with earlier and later; time against the range before; bars per day, or per week over 45 days. Focus means Work, Study, Reading and Creative, and a break of up to 5 minutes does not end a stretch. Not yet seen on a real screen.*
5. ✅ **Focus.** A focus timer that blocks counting distractions (reports only; no blocking of sites). *Done and tested: a Focus page with the phone's own timer rules (countdown, rounds with breaks, stopwatch), a Windows notification when a phase ends, and for each session the time in focus apps, in distractions (with names and how often) and away. Nothing is blocked. Not yet seen on a real screen; the notification has not been seen either.*
6. ✅ **Tests.** Block joining, category rules and totals with unit tests. *Done for blocks, day totals, categories and the Timeline screen.*

Done when: you can open yesterday and read it at a glance, and change what is wrong.

## Phase 5: The rest of the app

Goal: everything else the phone does. Each tab is its own small pull requests, in this order.

1. ✅ **Entries, to-dos, notes** and the manual Timeline log. *Done and tested: under each day of the Timeline, Your log (from, to or a single moment, the phone's activities, name, note; change and delete), To-dos (tick, a time, tomorrow, what is still open) and Notes, each delete with Undo. Kept in `kairos.db` in the phone's own tables. Dropped (1 Jan 2027, your call): planning further ahead than tomorrow, to-do tags and priority. Activities you made on the phone come with syncing. Not yet seen on a real screen.*
2. 🟡 **Habits.** The rules (schedules, streaks, pauses, notes, reminders as Windows notifications, focus timer). Classic cards only. Streak's own Windows idea of reminders that work with the window closed is the model. *Done and tested: Classic cards with this week, ticking (today or an earlier day of the week) with Undo, counted and Avoid habits, checklist ticks, all the schedules and streaks from the phone's own rules, add, change, archive and delete. Reminders as Windows notifications: add (time, days, words, repeat every few hours) and remove, quiet when already done, one switch for all; they ring only while Kairos is running and have no Done or Snooze buttons. Cards switch between Week, Month and Year like the phone (Month to start); in Year the day under the mouse is named. Under More on a card: pause (open or for a set time), rest days, one day (pause, clear, set a total, why it was missed), notes, and starting a focus session that ticks the habit or adds its minutes. The form has the phone's pictures, checklist steps, difficulty and "only a focus session completes it". Not on the PC: ticking by itself from the band (the PC has no steps or sleep until the two sync). Dropped (1 Jan 2027, your call): Done and Snooze buttons on reminders, Clear all progress.
3. ✅ **Food.** The food list and photos, meals, water, weight, vitamins, goals, fasting. The AI parts (photo, barcode, describe) use your own keys, same rule as the phone: calories come from the food database first, the AI never invents them. *Done and tested: the phone's food list with photos and other names (chapati finds roti), ready dishes, log by grams or portions (raw or cooked), quick add and your own foods, stars and eaten lately, change and delete with Undo, water, daily calorie and macro goals, earlier days, saved meals, vitamins and minerals against targets, supplements, body weight with a goal and trend, fasting timer, meal prep batches, meal plans, packaged food by barcode number or name (Open Food Facts). `kairos.db` moves to version 3 by itself; nothing in it is changed. Describe a meal or choose a JPG or PNG photo (or a nutrition label) and it is read with your own AI keys, the same providers, fallback and database match as the phone; keys are encrypted by Windows (DPAPI) and never leave in a backup. Dropped (1 Jan 2027, your call): comparing models, remembering your corrections and your own extra boxes. A sideways phone photo is turned upright before it is read. Not yet seen on a real screen, and no real AI provider has been called from the PC build (tests use made-up answers).*
4. ✅ **Money.** Income, spending, monthly items, quick-log, categories. *Done and tested: add, change and delete (with Undo) what you spent, received or moved between accounts; sums typed like the phone's keypad; categories with sub-categories; accounts with balances; whose money, person, tags and notes; monthly items added by themselves and quick buttons; total balance over the phone's time ranges, search, and totals by category. Kept in `kairos.db` in the phone's own tables (version 4). Also done and tested: Stats (week, month, year or all, change against the period before, spending over time, top places), a month calendar, a monthly budget in total and by category, people and tags pages, and extra money books. Reading payment messages and mail stays on the phone, where they arrive. Not yet seen on a real screen.*
5. 🟡 **Syncing and backup, both ways.** The Streak folder method over Syncthing: each device writes change files into a shared folder and merges the other side's by "last changed" time (habits, notes, categories, focus first; each other tab needs the same idea built for it). The app refuses to share its own database folder. Plus: open a phone backup on the PC by merging, not replacing (this brings in phone usage, calls, places, trips, steps and sleep to look at), and make a PC backup the phone can open. A format check so neither side breaks the other. *Done and tested: habits, ticked days, notes and categories go both ways through a shared folder, using the files the phone already reads and writes for Streak; the newer change wins, deleting and restoring travel, and Kairos's own data folder is refused. Off until a folder is chosen in Settings. Backups: a phone backup opens on the PC by merging (a copy of the PC's data is kept first), and the PC saves one the phone can restore, with everything the PC does not hold left as it was. The Timeline log, to-dos, food and money go both ways too, through the same folder (a second switch on the phone, in Backup): each device writes its own file, the newer change to a row wins, deletions travel, a copy is kept before the first change each day, and restoring a backup on the phone deletes nothing on the PC. Shared settings: water goal and glass size, weight goal, the running fast and its hours, currency, starting money, the day a budget month starts and the main book's name (the newer change wins). Other settings stay on their device. A focus session is only shown on the other device, not copied into its Focus page (the minutes added to a habit do travel). Un-ticking a day, or lowering its amount, travels too: the newer change to a day wins (days changed before this was added still only add or raise). If water is added on both before they sync, the later total wins. Something deleted on the phone before sync was first switched on, but still on the PC, comes back. What the phone records by itself (apps, places, trips, calls, sleep, naps, workouts, charging, steps) goes one way, phone to PC, with your Timeline changes and switches applied: the last 90 days at first, and the PC keeps what it has received. It shows under Timeline as "From your phone". The other direction works the same way: the PC's programs, websites (with window titles when those are recorded), categories and focus sessions show on the phone's Timeline as "From your PC". Neither side can change what the other recorded, and Delete records on the PC removes those days from the phone too. Totals are combined too: the PC's Stats adds the phone's time, and the phone shows a Computer number, adds PC study time to Studied, and shows both together on Stats (study logged by hand for time the PC also recorded counts twice). Opening a phone backup on the PC does not show those records; it only keeps them so a saved backup is complete. Not yet tried with a real phone and Syncthing.*
6. ✅ **Settings.** Every switch, goal and rule, and every feature switchable off, with off meaning really off. *Done and tested: Settings has four parts (General, Tracking, Goals and rules, Sync). Under General, Timeline, Focus, Food, Habits, Money, Stats, websites from Brave and the AI food reader each have a switch. Off hides the tab and stops what that part does by itself: Websites closes the port the extension talks to, Habits stops reminders and habit syncing, Money stops adding monthly items, Focus ends a running session, AI removes "Describe or photo". Saved data is kept, and the Timeline, to-dos, food and money still sync. Program tracking keeps its own pause switch. Goals and rules holds food, water, weight and fasting goals, the currency and budget month start, habit reminders and weighing, and your category rules. Budgets, habit goals and AI keys stay on their own pages. The phone's automations and place goals have no PC version (the PC records no places). Not yet seen on a real screen.*
7. 🟡 **Agent / AI helper.** Last, once the data is all there. *First slice done and tested with made-up answers: an Ask tab answers a question from your own records (computer time, log, to-dos and notes, habits, food and water, phone totals, and money only if ticked) over the last 7, 30 or 90 days, with your own AI key. It shows exactly what will be sent, sends only when Ask is pressed, never sends window or page titles and saves no chat. Second slice done and tested with made-up answers: it can add, change and delete log entries, add, tick and delete to-dos, add notes, tick, set, clear and make habits, log food (numbers from the food reader), delete meals, add water and weight, add, change and delete money entries, add a category and set a budget. Only ticked kinds can be changed. Each change is a card the app writes from the checked values, saved only on Save (red Delete for deletions, never part of Save all), with Undo. Follow-up questions see the chat so far. It remembers up to 30 facts about you (added by you or by saving its offer), all listed on the Ask page with Forget; they are sent with each question and are not shared with the phone. Two notes come by themselves when switched on in Settings, with no AI: budget warnings, and at 9 pm what is still missing today. Not done: the AI-written recap and scheduled tasks, and the rest of the phone agent's tools (saved money items, accounts, money books, tags, bulk changes, editing habits and activities, reminders). No real AI provider has been called from it.*

Done when: you can open a phone backup on the PC and every tab has what the phone has, except what only a phone can record.

## Phase 6: Polish and release

Goal: something you can live with daily.

1. 🟡 **Speed and memory.** A fixed budget: the tracker stays small while idle, and a day with years of history still opens quickly. Measure, fix, measure again. *Done: reading a day no longer walks the whole history (on 3 years of made-up history, 80 ms became under 1 ms, and a 90-day Stats page 10 s became 0.07 s, measured on a build machine); smaller memory settings took the idle app in the tray from 172 MB to 142 MB (private 211 MB to 135 MB) on the Windows build machine, and CI prints the figure on every build. The budget is 220 MB of working set idle in the tray, and the build fails above it. Not done: not measured on a real PC.*
2. 🟡 **Keyboard and mouse.** Shortcuts, right-click menus (as Streak did), drag to reorder, search everywhere. *Done and tested: Ctrl+F searches everything kept on the PC (log, to-dos, notes, habits, food, money, programs and websites) and a result opens its page, on its day for the Timeline; hidden time and deleted notes are never found; Ctrl+1 to 7 and Ctrl+comma open the tabs; Alt+Left, Alt+Right and Alt+Home move the Timeline day; Esc closes the search. Right-click menus on habit cards (their top line), log entries, to-dos, notes, foods eaten and money entries; they only do what the buttons do, plus move a habit up, down, to the top or to the bottom. Habits are reordered by dragging the ≡ grip, with Undo; the order is the phone's own and syncs with the habits. Not done: reordering anything else, and the page does not scroll by itself while dragging. Neither the keys nor the mouse has been tried on a real PC.*
3. 🟡 **Reliability.** Survives sleep, a crash, a full disk, a changed screen size, and Brave being closed mid-visit. Nothing is lost or counted twice. *Done with tests: only one copy runs (a second would count everything twice); sleep, long-block checkpoints, a failed save and a moved screen were covered in earlier phases. Not yet tried on a real PC.*
4. ✅ **Privacy check.** A screen that lists exactly what is recorded and where it is stored, one button to delete a range, nothing leaves the PC. *Done and tested: a card in Settings lists what is kept and the folder, and deletes chosen days after asking a second time. Only those days go, along with Timeline changes made on them. Not yet seen on a real screen.*
5. 🟡 **Updates.** A "new version available" notice, one press to install, and the extension updates with the app. No silent installing. *Done and tested: Settings has Check for a new version and Install now (checks the file, runs the installer, which closes Kairos and starts it again); the installer is an .exe that replaces the old .msi install; CI installs it over the old build and over a running copy. The app keeps the extension in its data folder and the extension reloads itself when that changes. It looks once a day (a switch beside the button) and says so with a Windows notification, once per version. Not yet tried on a real PC or in real Brave.*
6. ✅ **Release.** CI builds the installer and portable zip on every release, with plain release notes. The README gets the Windows download and a short guide. *Done: CI publishes both files with notes, and the README has the download and a short guide.*
7. ✅ **Your test sheet.** Ten steps for a real day on your PC, since I cannot run Windows myself. *Written: [windows-test.md](windows-test.md). You have not run it yet.*

Done when: you have used it for a full week and the list of things to fix is short.

---

## Rules for this project

1. One phase is many small pull requests, from fresh `main`. A step that needs work not merged yet is built on top of it, and its pull request says so.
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

## How the folder sync works (from Streak and the Kairos code)

- Syncthing on both devices with its usual settings (global discovery and relaying on), so they also sync away from home; what travels between your devices is encrypted. For home Wi-Fi only, turn off NAT traversal, global discovery and relaying. On Android, Syncthing-Fork, allowed to use mobile data if you want it away from Wi-Fi. One new empty folder is shared. **Never the app's own data folder:** a live SQLite file copied while the app runs can break.
- Each device writes JSON files named `streak_backup_<date>_<time>_<device>.json`, holding only what changed on it, with a last-changed time per item, a record of deletions, and a record of cleared progress. A file is written under a temporary name and renamed when finished.
- Each device reads the newest file of every other device and merges: the newer change wins, the bigger amount wins when both ticked the same day, deletions hide and can be undone.
- Known gap in Streak's own method: a single unmarked day does not travel. Whether the Kairos code carries it has not been checked.
- Sources: [Streak: sync without internet](https://inlitx.github.io/streak/blog/sync-without-internet/), Streak v2.4.0 release notes, and the Kairos code in `data/streak/`.

## Not in this plan

- Live sync between phone and PC. The folder method is not instant: the other device catches up when both are on and can reach each other.
- macOS and Linux.
- Reading the PC's data from the phone.
- Blocking websites or programs. This is tracking only.
