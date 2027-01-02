# Life Tracker

**A private, whole-life tracker for Android.**

Life Tracker brings your day, food, habits, money, health, places, trips and media activity into one app. Combine manual entries with information collected from your phone and services you choose to connect.

[![Build APK](https://github.com/HackerXMindset/Life-Tracker/actions/workflows/build.yml/badge.svg)](https://github.com/HackerXMindset/Life-Tracker/actions/workflows/build.yml)
[![Downloads](https://img.shields.io/github/downloads/HackerXMindset/Life-Tracker/total?style=flat&logo=github&label=Downloads)](https://github.com/HackerXMindset/Life-Tracker/releases)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Database v43](https://img.shields.io/badge/database-v43-blue)
![Backup v42](https://img.shields.io/badge/backup-v42-informational)

**[Download the latest APK](https://github.com/HackerXMindset/Life-Tracker/releases/latest)** · **[Changelog](CHANGELOG.md)** · **[Roadmap history](docs/ROADMAP-HISTORY.md)**

> Life Tracker is designed as a personal app. Its main database lives on your device; there is no Life Tracker account or app-operated cloud backend. Connected services are optional and are described in [Privacy and data](#privacy-and-data).

---

## What you can track

| Area | What it includes |
| --- | --- |
| **Timeline** | A chronological view of logged activities, phone app sessions, calls, charging, steps, sleep, workouts, places, trips and media activity. Daily strip, time summaries and an activity pie. |
| **Food** | Meals, calories and macros, vitamins and minerals, water, supplements, fasting, weight, custom trackers, meal preparation and recipes. Add food by search, photo, barcode, label or text. |
| **Habits** | Streaks, schedules, checklists, notes, reminders, focus sessions, automatic tracking from Health Connect and two-way Streak sync. |
| **Money** | Income, expenses and transfers; accounts, people, categories, subcategories, tags, budgets, multiple ledgers, calendar, search and financial statistics. |
| **Health data** | A local archive and viewer for records copied from Health Connect, including charts, sleep stages, workouts and GPS routes. |
| **Places and trips** | GPS recording, stays, named places, journeys, travel modes, live maps, offline map areas, route replay, rules and place goals. |
| **Shows and manga** | Reading and watching history from AniList, MyAnimeList, Simkl and Comick, plus local Mihon and Kotatsu history backups. |
| **AI Assistant** | Ask questions about enabled app data, search your history, analyze trends and prepare changes to entries, habits, money, rules and more. |
| **Settings** | Feature switches, permissions, integrations, AI providers, map options and backup/restore controls. |

## Feature details

### Timeline and phone activity

- Log activities, events, notes and other parts of your day.
- Collect app-usage sessions and show individual uses in chronological order.
- Bring together calls, charging sessions, steps, sleep, Health Connect workouts, places and trips.
- View the day as a timeline strip and a pie chart; the pie can break phone use down by app.
- Review and edit entries, join stays, undo supported changes and inspect the history of place/trip edits.
- Replay a recorded day on a map, move through it at different speeds, skip quiet stretches and export a replay as an animated GIF.

### Food and nutrition

- Search a food library that combines built-in foods and data from GymMane, USDA FoodData Central, the Indian Nutrient Databank (INDB), IFCT 2017 and the Food Composition Table for Pakistan.
- The source datasets include **13,159 USDA foods**, **1,014 INDB dishes** and **194 Pakistani foods**. These are source-specific counts, not a deduplicated total.
- Track **up to 76 nutrient fields** where source data is available, including energy, macros, fibre, sugars, minerals, vitamins and other nutrients.
- Add meals by typing, speaking, photographing food, scanning a barcode or reading a product label.
- When a food can be matched safely, the app uses food-library values for its nutritional calculations rather than relying on an AI calorie guess.
- Keep track of water, body weight, fasting, supplements and custom daily trackers.
- Plan meal prep, save batches and describe recipe ingredients by typing or voice.
- Choose which per-food details appear in meal cards, including protein, carbohydrates, fat, weight and calories.
- Import from OpenNutriTracker and sync food data with GymMane.

### Habits and routines

- Create habits with schedules, goals, rest days, checklists, notes and reminders.
- Track streaks and focus-timer sessions.
- Sync habits with Streak in both directions.
- Automatically tick supported habits from steps, sleep and workouts received through Health Connect.
- Pause a habit for a few days and let it resume automatically.
- See 30-day and 90-day completion rates, plus the best and hardest weekday when the data shows a meaningful difference.
- Receive optional notifications for streak milestones.

### Money management

The Money area has a multi-page interface for recording and reviewing personal finances.

- Record income, expenses and transfers, with notes, people, accounts, categories and tags.
- Organize main categories and subcategories, manage accounts and colour-code tags.
- Keep separate money books (ledgers), each with its own currency, starting balance, entries and budgets.
- Set monthly total and category budgets, see remaining amounts and exclude selected entries from budgets.
- Review assets and liabilities, balances, people, transactions and monthly items.
- Search transactions, browse the calendar and review day, week, month, year or all-time statistics.
- Optionally connect Gmail accounts to import purchase, payment and refund information from emails. Gmail access is read-only; the app does not send, edit or delete email.

### Health Connect and fitness data

Life Tracker can copy records that are available to it through Android Health Connect into its own on-device archive. Data supplied by a wearable can arrive through a compatible bridge such as Huawei Health's Health Sync app.

The Health data area can include:

- Steps, distance, floors and active or total energy.
- Heart rate, resting heart rate, heart-rate variability, blood oxygen and breathing rate.
- Sleep sessions and stages, including deep, light, REM and awake time.
- Exercise sessions and workouts.
- Weight, body fat, blood pressure, skin temperature, VO2 max and other record types supported by Health Connect and the connected apps.

Explore metric cards and charts over 7-day, 30-day, 90-day and yearly ranges, inspect daily values, view sleep-stage charts, and open workouts with their heart-rate data and GPS routes. Some record types or fields appear only when a connected app or device provides them and the required Health Connect permissions are granted.

Workout routes saved from Health Connect can be viewed on a map and replayed. The app also provides a sleep-stage chart, weekly workout comparisons, a usual sleep-schedule summary and comparisons of recent health measurements against your own earlier readings.

An optional Health Connect setting can send meals, water and weight from Life Tracker to other Health Connect apps. This is separate from reading and archiving data.

### Places, trips and maps

- Record location with configurable tracking profiles and pause zones.
- Detect stays, review visits and trips, name places and draw the area that belongs to a place.
- View a live map, trips across a chosen date range and offline map areas with storage limits.
- Import and export location data, including GPX, KML, GeoJSON, CSV and Google Timeline formats.
- Review travel modes and journeys, including short stops along longer trips.
- Use local travel-mode guesses or press **Guess how I travelled with AI** for an on-demand AI suggestion.
- Replay a day or a saved workout route, including 3D/flyover map options.
- Create Rules that respond to events such as arriving at a place, charging, app use, calls, steps, sleep or a time of day.
- Set place goals for visits, time at places, time out, distance or travel time.

Place-name suggestions can use OpenStreetMap and, when enabled and available in the build, Google Places. AI-assisted place ordering is optional; it ranks real nearby suggestions rather than inventing place names.

### Shows and manga

Connect media lists and local reading-history backups to add activity to the Timeline.

- Services: AniList, MyAnimeList, Simkl and Comick.
- Local history backups: Mihon and Kotatsu.
- Reading chapters and watching episodes can appear as Timeline entries under Reading and Movies and shows.
- When the same chapter or episode appears in more than one source, matching rules help avoid counting it twice.

### AI Assistant

The assistant is more than a chat window: it can read selected parts of Life Tracker and prepare actions inside the app.

**Ask and analyze**
- Search across meals, money entries, Timeline entries, habits, places and past assistant chats.
- Ask about steps, sleep, phone usage, calls, charging, trips, health measurements, focus sessions, body metrics and other enabled areas.
- Compare metrics across a period, inspect patterns by weekday and look for relationships between measurements.

**Take actions**
- Prepare changes to meals, habits, weight, activities, money and other supported records.
- Fill missing habit days from Timeline activity.
- Create reminders, Rules, scheduled tasks and place goals.
- Open app screens and manage supported settings and feature switches.
- Review action cards before changes are applied. Destructive actions require confirmation; optional autopilot can run supported non-destructive steps.

**Models and providers**

Configure your own API keys. Supported providers include Google Gemini, OpenAI, Anthropic Claude, Groq, DeepSeek, NVIDIA, Mistral, OpenRouter and custom OpenAI-compatible endpoints. Multiple keys and model choices can be configured, with fallback between available keys, models and providers.

The assistant also supports multiple chats, saved memory, scheduled tasks and optional check-ins. What it can read is controlled by per-area visibility settings.

---

## Integrations

| Service or format | How Life Tracker uses it |
| --- | --- |
| **Health Connect** | Import health and workout records; optionally send meals, water and weight. |
| **Huawei Health through Health Sync** | Make compatible band data available through Health Connect. |
| **Gmail** | Read-only purchase, payment and refund email importing, with multiple connected accounts. |
| **Streak** | Two-way habit synchronization. |
| **GymMane** | Food library and food-data synchronization. |
| **OpenNutriTracker** | Food and meal import. |
| **Open Food Facts** | Packaged-food barcode lookup. |
| **OpenStreetMap** | Map data and place-name suggestions. |
| **Google Places / Google Maps** | Optional place names, map and satellite features where configured. |
| **Google Timeline** | Location-history import and export. |
| **AniList, MyAnimeList, Simkl, Comick** | Reading and watching activity. |
| **Mihon and Kotatsu** | Import reading history from local backups. |
| **GPX, KML, GeoJSON, CSV** | Location and route data exchange. |

Some integrations need permissions, a compatible companion app, a provider account or your own API credentials. Optional integrations can be switched off in Settings.

## Privacy and data

Life Tracker is **local-first**, not disconnected from the internet.

- **Local storage:** the app's main records are stored in its on-device database. There is no Life Tracker account or app-operated cloud backend.
- **Your controls:** feature switches and permissions control which areas are shown and which data collection continues. Turning a feature off stops its associated collection.
- **AI requests:** when you use AI food reading or the assistant, the content you submit and the app data needed for that request are sent to the provider you configured. The assistant follows the per-area visibility settings.
- **Place naming:** OpenStreetMap and optional Google Places requests are used for place suggestions. Enabling Google place names sends the stop's coordinates to Google Places. Optional AI ranking sends nearby place names, distances and visit times to the configured model; it does not send coordinates or your own saved place list.
- **AI travel guesses:** the on-demand travel guess sends trip summaries and derived movement information to the selected model, not the raw GPS route.
- **Barcodes and maps:** barcode scans query Open Food Facts. Map tiles and map features are requested from the selected map providers.
- **Gmail:** connected accounts are used to read purchase-related mail. Life Tracker does not send, edit or delete Gmail messages.
- **Health Connect:** imported health records are copied into the local archive. Sending meals, water and weight back to Health Connect is optional.
- **File integrations:** Streak, GymMane and OpenNutriTracker use user-selected files or folders for import and synchronization.

The AI features require your own provider key or account configuration; provider terms, data handling and any usage charges are controlled by that provider. Review the provider's policy before sending personal information.

### Backups

- Backups are portable **JSON files** containing app data and settings.
- The backup includes saved Health Connect records and workout routes (backup format v42).
- Restore checks the file and creates a safety copy of current data before applying it.
- Backups can contain sensitive health, location and financial information. Keep copies somewhere private and secure; a backup stored only on a lost phone cannot restore your data.

---

## Project status

### Android

The Android app is actively developed. The database is currently at **version 43** and the JSON backup format is **version 42**. The changelog records feature changes and fixes; newer features may still need real-device testing even when their automated tests pass.

### Windows (early builds)

Kairos for Windows records which programs you use (and, with the Brave extension, which websites) and has the phone app's Timeline log, to-dos, notes, Food, Habits, Money, Stats and a focus timer. It has not been tried much on real PCs, so expect rough edges. An **Ask** tab answers questions about your own records with your own AI key, and can add or change things after you press Save on each; it has fewer tools than the phone's helper.

**Install**

1. Open [Releases](https://github.com/HackerXMindset/Life-Tracker/releases), "Kairos for Windows (latest)".
2. Run `Kairos-Windows-Setup.exe` (no administrator needed). There is also a portable zip.
3. The files are unsigned, so if Windows SmartScreen warns, click **More info**, then **Run anyway**.

Kairos starts with Windows and stays in the tray. Settings can pause tracking, never record chosen programs, switch whole parts off, and check for a new version.

**Websites:** follow [the Brave extension guide](docs/brave-extension-install.md).

**Sync with the phone** (optional, no server):

1. Install [Syncthing](https://syncthing.net/) on the PC and Syncthing-Fork on the phone, and share one new, empty folder between them. Do not share Kairos's own data folder.
2. In Kairos on the PC: Settings, Sync, choose that folder.
3. On the phone: Settings, **Backup, export and import**. In the card **Sync Timeline, to-dos, food and money**, choose the same folder and switch it on.
4. For habits and notes, also switch on **Send your changes to Streak** in Habits settings.

The two catch up when both are on and can reach each other.

**Keys:** Ctrl+F searches everything, Ctrl+1 to 8 open the tabs, Alt+Left and Alt+Right move a day on the Timeline. **Mouse:** right-click a habit, log entry, to-do, note, food or money entry for its actions; drag a habit by ≡ to reorder.

Your records stay in `%APPDATA%\Kairos`. A [ten step test sheet](docs/windows-test.md) says what to check.

See [the Windows plan](docs/windows-plan.md).

### Future work

Life events, month/year views and further Stats polish remain future work. See the [roadmap history](docs/ROADMAP-HISTORY.md) for the project's longer development record.

---

## Install

1. Open the [latest GitHub release](https://github.com/HackerXMindset/Life-Tracker/releases/latest).
2. Download `life-tracker.apk`.
3. Open the APK on your Android phone and allow installation from that source when Android asks.
4. Install it. Updating over an existing installation keeps the app's data when the signing key matches.

Android may show a Play Protect warning because this APK is distributed outside Google Play.

## Build

GitHub Actions runs the repository's **Build APK** workflow. The workflow runs tests and builds a signed APK; releases and their notes are published on GitHub.

- [Build workflow](https://github.com/HackerXMindset/Life-Tracker/actions/workflows/build.yml)
- [All releases](https://github.com/HackerXMindset/Life-Tracker/releases)
- [Source code](https://github.com/HackerXMindset/Life-Tracker)

## Documentation

| Document | Contents |
| --- | --- |
| [CHANGELOG.md](CHANGELOG.md) | Feature changes and fixes, newest first. |
| [docs/ROADMAP-HISTORY.md](docs/ROADMAP-HISTORY.md) | Detailed history of completed work and future plans. |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | App architecture and source-file layout. |
| [docs/windows-plan.md](docs/windows-plan.md) | The Windows app: six-phase plan with what is done. |

## Data sources and acknowledgements

- **GymMane** by InlitX supplies the food list and photos; the project is licensed GPL-3.0 and is credited in the app.
- **USDA FoodData Central** supplies SR Legacy and FNDDS food data (public-domain / CC0 datasets).
- **Indian Food Composition Tables 2017 (IFCT)** and the **Indian Nutrient Databank (INDB)** supply Indian food composition data. The INDB data files do not include their own licence text; the project currently treats those files as private-use data and does not claim permission to redistribute them.
- The **Food Composition Table for Pakistan (2001)** supplies Pakistani food composition data transcribed from the source tables.
- **Open Food Facts** supplies packaged-food barcode information under the Open Database Licence (ODbL).
- Product ideas and integration approaches were informed by [Streak](https://github.com/streaksapp), [OpenNutriTracker](https://github.com/simonoppowa/OpenNutriTracker), [LifeXP](https://lifexp.app), [Colota](https://github.com/dietrichmax/colota), Fud AI, CalorieMate and FoodYou. These projects informed ideas and approaches; no code was copied from them. See the app and repository history for individual credits and licences.
