package com.lifetracker.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.BackupManager
import com.lifetracker.app.data.Feature
import com.lifetracker.app.data.FeatureRules
import com.lifetracker.app.data.RulesWorker
import com.lifetracker.app.data.Features
import com.lifetracker.app.data.DataSources
import com.lifetracker.app.data.CallsCollector
import com.lifetracker.app.data.ChargeSettings
import com.lifetracker.app.data.ChargeTracker
import com.lifetracker.app.data.ChargeWorker
import com.lifetracker.app.data.HealthSync
import com.lifetracker.app.data.MediaAccounts
import com.lifetracker.app.data.MediaSync
import com.lifetracker.app.data.MediaSyncWorker
import com.lifetracker.app.data.MoneyPoster
import com.lifetracker.app.data.PlacesSettings
import com.lifetracker.app.data.PlacesTracker
import com.lifetracker.app.data.PlacesWorker
import com.lifetracker.app.data.UsageCollector
import com.lifetracker.app.data.UsageSyncWorker
import com.lifetracker.app.data.HabitSyncState
import com.lifetracker.app.data.StreakSendWorker
import com.lifetracker.app.data.gymmane.GymManSync
import com.lifetracker.app.data.ont.OntImporter
import com.lifetracker.app.data.streak.StreakImporter

enum class Tab(val title: String, @DrawableRes val icon: Int) {
    Timeline("Timeline", R.drawable.ic_tab_timeline),
    Food("Food", R.drawable.ic_tab_food),
    Habits("Habits", R.drawable.ic_tab_habits),
    Money("Money", R.drawable.ic_tab_money),
    Agent("AI", R.drawable.ic_tab_ai),
    Stats("Stats", R.drawable.ic_tab_stats),
    Settings("Settings", R.drawable.ic_tab_settings),
}

@Composable
fun LifeTrackerApp() {
    var tab by rememberSaveable { mutableStateOf(Tab.Timeline) }
    // A detail screen opened over the tabs, and which half of it: the numbers (from Stats or the Timeline) or the settings.
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    var part by rememberSaveable { mutableStateOf(Part.Data) }
    // A trip or a place opened over whatever is showing (from the Timeline or the Location page); Back returns to it.
    var openTrip by rememberSaveable { mutableStateOf<String?>(null) }
    // The replay to show: first day, last day and a title, kept together as one text.
    var replayRange by rememberSaveable { mutableStateOf<String?>(null) }
    var openPlace by rememberSaveable { mutableStateOf<String?>(null) }
    fun openPage(target: Page, half: Part) {
        part = half
        page = target
    }

    // If the tab you are on was switched off, move to the first tab that is still available.
    val featuresChanged by Features.changes.collectAsState()
    val featureContext = LocalContext.current
    LaunchedEffect(featuresChanged) {
        val visible = FeatureRules.tabNames { Features.isOn(featureContext, it) }
        val landing = FeatureRules.landing(tab.title, visible)
        if (landing != tab.title) tab = Tab.entries.first { it.title == landing }
    }

    // A screen the assistant was asked to open (from the chat).
    val navRequest by com.lifetracker.app.data.AgentNav.requests.collectAsState()
    LaunchedEffect(navRequest) {
        val t = navRequest ?: return@LaunchedEffect
        openTrip = null
        openPlace = null
        replayRange = null
        if (t.page != null) {
            val target = Page.entries.firstOrNull { it.name == t.page }
            val targetEnabled = target != null && when (target) {
                Page.Timeline, Page.Activities -> Features.isOn(featureContext, Feature.TIMELINE)
                else -> true
            }
            if (target != null && targetEnabled) {
                part = if (t.part == "settings") Part.Settings else Part.Data
                page = target
            } else if (target != null) {
                tab = Tab.Settings
                page = null
            }
        } else {
            val visible = FeatureRules.tabNames { Features.isOn(featureContext, it) }
            val requested = Tab.entries.firstOrNull { it.title == t.tab }?.takeIf { it.title in visible }
            tab = requested ?: Tab.entries.first { it.title == visible.firstOrNull() }
            page = null
        }
        com.lifetracker.app.data.AgentNav.consume()
    }

    // One automatic backup per day, the first time the app is opened.
    val context = LocalContext.current
    // Then pick up anything new from Streak and OpenNutriTracker. The backup comes first, so it holds the data from before the import.
    LaunchedEffect(Unit) {
        runCatching { BackupManager.autoBackupIfDue(context) }
        runCatching {
            if (DataSources(context).folder(DataSources.Slot.Streak) != null) StreakImporter.importIfNew(context)
        }
        runCatching {
            if (DataSources(context).folder(DataSources.Slot.OpenNutriTracker) != null) OntImporter.importIfNew(context)
        }
        runCatching {
            if (DataSources(context).folder(DataSources.Slot.GymMane) != null) {
                GymManSync.importIfNew(context)
                GymManSync.sendIfChanged(context)
            }
        }
        // Then send anything changed here to Streak's folder, if that is switched on (after the import, so Streak's news comes first).
        runCatching { if (HabitSyncState(context).autoSend) StreakSendWorker.schedule(context, delaySeconds = 0) }
        // Add the monthly items (rent, subscriptions, salary) whose day has come.
        runCatching { MoneyPoster.postDue(context) }
        // Timeline, to-dos, food and money to and from the PC, if that is switched on.
        runCatching { com.lifetracker.app.data.RowSyncWorker.schedule(context) }
        // Copy the latest app usage history, and keep copying it every few hours in the background.
        runCatching { UsageCollector.sync(context) }
        runCatching { UsageSyncWorker.schedule(context) }
        // Check AniList, MyAnimeList and Simkl for new chapters and episodes (after the app usage copy, so its times are fresh).
        runCatching { if (MediaSync.hasSources(context)) MediaSyncWorker.schedule(context) }
        runCatching { MediaSync.run(context) }
        runCatching { if (com.lifetracker.app.data.GmailSync.hasAccounts(context)) com.lifetracker.app.data.GmailSyncWorker.schedule(context) }
        runCatching { com.lifetracker.app.data.GmailSync.run(context) }
        // Read new bank and UPI texts, if you allowed it.
        runCatching { if (com.lifetracker.app.data.SmsSync.hasAccess(context)) com.lifetracker.app.data.SmsSyncWorker.schedule(context) }
        runCatching { com.lifetracker.app.data.SmsSync.run(context) }
        // Update steps (Health Connect or the phone's step counter) and work out last night's sleep.
        runCatching { HealthSync.run(context) }
        // Copy new calls from the call log, if you allowed it.
        runCatching { CallsCollector.sync(context) }
        // Note a charging session that ended while the app was closed, and keep the check running while the phone charges.
        runCatching { ChargeTracker.sample(context, banner = false) }
        runCatching { if (ChargeSettings(context).track) ChargeWorker.schedule(context) }
        // Keep the 15-minute check going for time-of-day rules, if there are any.
        runCatching { RulesWorker.refresh(context) }
        // Hand the named places to Android again (cheap), and keep the 6-hourly refresh going.
        runCatching {
            if (PlacesSettings(context).enabled) {
                PlacesWorker.schedule(context)
                PlacesTracker.syncAll(context)
                PlacesTracker.resumeIfNeeded(context)
            }
        }
    }

    // The Money tab brings its own floating bar and handles the system bars itself, so the app's bar steps aside there.
    // The 3D replay fills the whole screen (no menu bar), like Huawei's.
    var replayFull by rememberSaveable { mutableStateOf(false) }
    val moneyShell = tab == Tab.Money && page == null && openTrip == null && openPlace == null && replayRange == null
    Scaffold(
        // The paper behind the whole app shows through; the menu bar floats on it.
        containerColor = Color.Transparent,
        contentWindowInsets = if (moneyShell || (replayFull && replayRange != null)) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        bottomBar = { if (!moneyShell && !(replayFull && replayRange != null)) PaperNavBar(selected = tab, onSelect = { tab = it; page = null; openTrip = null; openPlace = null }) },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            val current = page
            val trip = openTrip
            val place = openPlace
            val replay = replayRange?.split("|", limit = 3)?.takeIf { it.size == 3 }
            // Each screen keeps what you had done in it (the part of Settings you were in, how far you had scrolled) while another one is shown on top, so Back lands exactly where you left.
            val saver = rememberSaveableStateHolder()
            val screenKey = when {
                replay != null -> "replay"
                place != null -> "place:$place"
                trip != null -> "trip:$trip"
                current != null -> "page:${current.name}"
                else -> "tab:${tab.name}"
            }
            saver.SaveableStateProvider(screenKey) {
                LockGate(tab.title) {
                if (replay != null) {
                    ReplayScreen(
                        from = java.time.LocalDate.parse(replay[0]),
                        to = java.time.LocalDate.parse(replay[1]),
                        title = replay[2],
                        onBack = { replayRange = null },
                        onFullScreen = { replayFull = it },
                    )
                } else if (place != null) {
                    PlaceScreen(placeId = place, onBack = { openPlace = null })
                } else if (trip != null) {
                    TripScreen(
                        tripId = trip,
                        onBack = { openTrip = null },
                        onOpenTrip = { openTrip = it },
                        onOpenPlace = { openPlace = it },
                    )
                } else if (current != null) {
                    val back = { page = null }
                    when (current) {
                        Page.Appearance -> AppearanceScreen(onBack = back)
                        Page.Backup -> DataSourcesScreen(onBack = back)
                        Page.Activities -> ActivitiesScreen(onBack = back)
                        Page.Timeline -> TimelineSettingsScreen(onBack = back)
                        Page.Apps -> AppsScreen(onBack = back)
                        Page.PlaceCategories -> PlaceCategoriesScreen(onBack = { page = Page.Places })
                        Page.Profiles -> ProfilesScreen(onBack = { page = Page.Places })
                        Page.Live -> LiveScreen(onBack = back)
                        Page.Features -> FeaturesScreen(onBack = back)
                        Page.Nutrients -> NutrientsScreen(onBack = back)
                        Page.Ai -> AiSettingsScreen(onBack = back)
                        Page.Portions -> PortionsScreen(onBack = back)
                        Page.Lock -> LockSettingsScreen(onBack = back)
                        Page.Recap -> RecapScreen(onBack = back)
                        Page.HealthData -> HealthDataScreen(onBack = back)
                        Page.MoneyStats -> MoneyStatsScreen(onBack = back, onShowEntries = { page = null; tab = Tab.Money }, insetsHandled = true)
                        Page.Rules -> RulesAndGoalsScreen(onBack = back)
                        Page.Goals -> RulesAndGoalsScreen(onBack = back, startOnGoals = true)
                        Page.Trips -> TripsScreen(onBack = back, onOpenTrip = { openTrip = it }, onOpenReplay = { from, to, title -> replayRange = "$from|$to|$title" })
                        Page.Changes -> ChangesScreen(onBack = { page = Page.Places })
                        Page.Maps -> MapsScreen(onBack = { page = Page.Places })
                        Page.Permissions -> PermissionsScreen(onBack = back, onOpen = { page = it })
                        Page.Logs -> LogsScreen(onBack = back)
                        Page.Habits -> HabitsSettingsScreen(onBack = back)
                        Page.Phone -> PhoneUsageScreen(onBack = back, part = part)
                        Page.Calls -> CallsScreen(onBack = back, part = part)
                        Page.Charging -> ChargingScreen(onBack = back, part = part)
                        Page.Steps -> StepsSleepScreen(onBack = back, part = part)
                        Page.Places -> PlacesScreen(onBack = back, onOpen = { page = it }, onOpenPlace = { openPlace = it })
                        Page.Location -> LocationScreen(onBack = back, onOpenTrip = { openTrip = it }, onOpenPlace = { openPlace = it }, onOpenTrips = { page = Page.Trips })
                    }
                } else {
                    when (tab) {
                        Tab.Timeline -> TimelineScreen(
                            onOpenCharging = { openPage(Page.Charging, Part.Data) },
                            onOpenSteps = { openPage(Page.Steps, Part.Data) },
                            onOpenPlaces = { openPage(Page.Location, Part.Data) },
                            onOpenTrip = { openTrip = it },
                            onOpenPlace = { openPlace = it },
                            onOpenCalls = { openPage(Page.Calls, Part.Data) },
                            onOpenFood = { tab = Tab.Food },
                            onOpenLive = { openPage(Page.Live, Part.Data) },
                            onOpenReplay = { replayRange = it + "|" + it + "|" + it },
                            onOpenGoals = { openPage(Page.Goals, Part.Settings) },
                            onOpenWorkout = { id ->
                                HealthNav.initial = "wo:$id"
                                openPage(Page.HealthData, Part.Data)
                            },
                        )
                        Tab.Habits -> HabitsScreen(onOpenGoals = { openPage(Page.Goals, Part.Settings) })
                        Tab.Food -> FoodScreen()
                        Tab.Money -> MoneyScreen(onExit = {
                            val visible = FeatureRules.tabNames { Features.isOn(featureContext, it) }
                            val fallback = if (Features.isOn(featureContext, Feature.TIMELINE)) {
                                "Timeline"
                            } else {
                                visible.firstOrNull { it != "Money" } ?: "Settings"
                            }
                            tab = Tab.entries.first { it.title == fallback }
                        })
                        Tab.Agent -> AgentScreen()
                        Tab.Stats -> StatsScreen(
                            onOpenPhone = { openPage(Page.Phone, Part.Data) },
                            onOpenSteps = { openPage(Page.Steps, Part.Data) },
                            onOpenPlaces = { openPage(Page.Location, Part.Data) },
                            onOpenTrips = { openPage(Page.Trips, Part.Data) },
                            onOpenCalls = { openPage(Page.Calls, Part.Data) },
                            onOpenCharging = { openPage(Page.Charging, Part.Data) },
                            onOpenRecap = { openPage(Page.Recap, Part.Data) },
                            onOpenMoney = { openPage(Page.MoneyStats, Part.Data) },
                            onOpenHealth = { openPage(Page.HealthData, Part.Data) },
                        )
                        Tab.Settings -> SettingsScreen(onOpen = { openPage(it, Part.Settings) })
                    }
                }
                }
            }
        }
    }
}
