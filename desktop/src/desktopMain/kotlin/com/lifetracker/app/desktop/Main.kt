package com.lifetracker.app.desktop

import kotlinx.coroutines.CancellationException
import java.time.format.DateTimeFormatter
import java.time.LocalDate
import java.time.LocalTime
import com.lifetracker.app.sync.SyncMemory
import com.lifetracker.app.sync.HabitFolderSync
import com.lifetracker.app.sync.PhoneBackup
import com.lifetracker.app.sync.RowFolderSync
import com.lifetracker.app.sync.PcDays
import com.lifetracker.app.sync.PcDaysSend
import com.lifetracker.app.sync.PcSettings
import com.lifetracker.app.search.HitKind
import com.lifetracker.app.ask.AboutStore
import com.lifetracker.app.ask.ActionScope
import com.lifetracker.app.ask.AskData
import com.lifetracker.app.ask.PcActions
import com.lifetracker.app.ask.Refs
import com.lifetracker.app.ask.prepareAll
import com.lifetracker.app.notes.NotesWanted
import com.lifetracker.app.notes.PcNotes
import com.lifetracker.app.food.FoodAssets
import com.lifetracker.app.food.AiKeyStore
import com.lifetracker.app.food.FoodAi
import com.lifetracker.app.search.Searcher
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.lifetracker.app.data.DayFiles
import com.lifetracker.app.data.DayStore
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import com.lifetracker.app.browser.BrowserLink
import com.lifetracker.app.browser.ExtensionFolder
import com.lifetracker.app.browser.PageHistory
import com.lifetracker.app.update.Updater
import com.lifetracker.app.update.UpdateCheck
import com.lifetracker.app.update.UpdateWatch
import com.lifetracker.app.data.ActivityDb
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.focus.FocusDesk
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.focus.FocusStore
import com.lifetracker.app.timeline.CategoryStore
import com.lifetracker.app.timeline.DayEdits
import com.lifetracker.app.timeline.DayLoader
import com.lifetracker.app.timeline.DayView
import com.lifetracker.app.privacy.Eraser
import com.lifetracker.app.plan.DayPlan
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.habits.ReminderClock
import com.lifetracker.app.timeline.EditStore
import com.lifetracker.app.tracking.TrackerService
import com.lifetracker.app.tracking.WindowsReader
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

private fun screenBounds(): List<Bounds> = runCatching {
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map {
        val b = it.defaultConfiguration.bounds
        Bounds(b.x, b.y, b.width, b.height)
    }
}.getOrDefault(emptyList())

fun main(args: Array<String>) {
    when (val claim = SingleInstance.claim(AppDirs.base())) {
        is SingleInstance.Claim.Mine -> runKairos(args, claim.instance)
        SingleInstance.Claim.Unknown -> runKairos(args, null)
        // Another copy is running. Starting with Windows ("--hidden") has nothing to show; a click does.
        SingleInstance.Claim.Taken -> if ("--hidden" !in args) SingleInstance.askToShow(AppDirs.base())
    }
}

@OptIn(FlowPreview::class)
private fun runKairos(args: Array<String>, instance: SingleInstance?) = application {
    val store = remember { PrefsStore.default() }
    val autostart = remember { StartWithWindows() }
    var prefs by remember {
        val saved = store.load()
        autostart.refresh()
        mutableStateOf(autostart.alwaysOn(saved).also { if (it != saved) store.save(it) })
    }
    val trayOk = isTraySupported
    val activityDb = remember { ActivityDb.open(File(AppDirs.base(), "activity.db")) }
    // What you write yourself: the log, to-dos and notes.
    val kairosDb = remember { KairosDb.open(File(AppDirs.base(), "kairos.db")) }
    val dayPlan = remember { DayPlan(kairosDb.entryDao(), kairosDb.planDao(), activities = kairosDb.activityDao()) }
    val habitBoard = remember { HabitBoard(kairosDb.habitDao(), kairosDb.planDao()) }
    val reminderClock = remember { ReminderClock(kairosDb.habitDao()) }
    val foodBoard = remember { FoodBoard(kairosDb.foodDao(), kairosDb.foodExtrasDao()) }
    val moneyBoard = remember { MoneyBoard(kairosDb.moneyDao()) }
    val tracker = remember { TrackerService(
            WindowsReader(), activityDb.activityDao(),
            initial = TrackerService.Settings(prefs.trackingPaused, prefs.ignoredPrograms, prefs.recordTitles, prefs.countVideos),
        )
    }
    val trackerState by tracker.state.collectAsState()
    val days = remember { DayLoader(activityDb.activityDao()) }
    val nav = remember { Nav() }
    val searcher = remember {
        Searcher(kairosDb.entryDao(), kairosDb.planDao(), kairosDb.foodDao(), kairosDb.moneyDao(), kairosDb.habitDao(),
            activityDb.activityDao(), days, activityTypes = kairosDb.activityDao())
    }
    val categoryStore = remember { CategoryStore(File(AppDirs.base(), "categories.json")) }
    var rules by remember { mutableStateOf(categoryStore.load()) }
    val editStore = remember { EditStore(File(AppDirs.base(), "edits.json")) }
    var edits by remember { mutableStateOf(editStore.load()) }
    val browserLink = remember { BrowserLink(activityDb.activityDao(), File(AppDirs.base(), "pairing.txt")) }
    val browserState by browserLink.state.collectAsState()
    val extension = remember { ExtensionFolder(File(AppDirs.base(), "extension"), AppInfo.VERSION) }
    // A session kept for a habit ticks it or adds its minutes.
    val creditScope = rememberCoroutineScope()
    val focusDesk = remember {
        FocusDesk(FocusStore(AppDirs.base()), onKept = { session -> creditScope.launch(Dispatchers.IO) { runCatching { habitBoard.credit(session) } } })
    }
    val focusState by focusDesk.state.collectAsState()
    val trayState = rememberTrayState()
    var autostartState by remember { mutableStateOf(AutostartState(on = autostart.isOn())) }
    val quit: () -> Unit = {
        store.save(prefs)
        runBlocking { tracker.stop(); browserLink.stop() }
        activityDb.close()
        kairosDb.close()
        exitApplication()
    }
    val fitted = remember { WindowFit.fit(prefs, screenBounds()) }
    // "--hidden" is what the start-with-Windows entry passes.
    val startHidden = remember { "--hidden" in args }
    var visible by remember { mutableStateOf(!((prefs.startInTray || startHidden) && trayOk)) }
    // Goes up each time a second copy asks for this one's window.
    var asked by remember { mutableStateOf(0) }

    val state = rememberWindowState(
        size = DpSize(fitted.width.dp, fitted.height.dp),
        position = if (fitted.x != null && fitted.y != null) WindowPosition(fitted.x.dp, fitted.y.dp) else WindowPosition.PlatformDefault,
        placement = if (prefs.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
    )

    // Habits go both ways through the folder shared with the phone, only while one is chosen.
    val habitSync = remember { HabitFolderSync(kairosDb.habitDao(), kairosDb.planDao(), SyncMemory(File(AppDirs.base(), "sync.json"))) }
    val rowSync = remember { RowFolderSync(kairosDb, AppDirs.base()) }
    val phoneDayStore = remember { DayStore(File(AppDirs.base(), "phone-days.json"), DayFiles.PHONE) }
    val pcDaysSend = remember { PcDaysSend(AppDirs.base()) }
    val pcSettings = remember { PcSettings(AppDirs.base()) }
    val phoneDays by phoneDayStore.days.collectAsState()
    val phoneBackup = remember { PhoneBackup(kairosDb, AppDirs.base(), habitSync, rowSync) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var syncAsked by remember { mutableStateOf(0) }
    val askDesk = remember {
        val records = AskData(kairosDb.entryDao(), kairosDb.planDao(), kairosDb.foodDao(), kairosDb.moneyDao(), kairosDb.habitDao(), days,
            activityTypes = kairosDb.activityDao())
        val ai = FoodAi(AiKeyStore(File(AppDirs.base(), "ai-keys.bin")))
        val about = AboutStore(File(AppDirs.base(), "about-you.json"))
        val actions = PcActions(
            kairosDb, dayPlan, habitBoard, foodBoard, moneyBoard,
            readFood = { words ->
                val library = withContext(Dispatchers.IO) { FoodAssets.library }
                ai.read(words, null, label = false, strong = false, library = library, recent = foodBoard.recentMeals()).food
            },
            about = about,
        )
        AskDesk(
            gather = { parts, count ->
                withContext(Dispatchers.IO) {
                    val refs = Refs()
                    Gathered(records.write(parts, LocalDate.now(), count, rules, edits, phoneDays, prefs.moneyCurrency, refs, about.all()), refs)
                }
            },
            send = { ai.ask(it, json = true) },
            company = { withContext(Dispatchers.IO) { ai.firstProvider()?.company } },
            check = { proposed, parts, refs ->
                withContext(Dispatchers.IO) { actions.prepareAll(proposed, ActionScope(parts, refs, prefs.moneyLedger, prefs.moneyCurrency)) }
            },
            about = about,
        )
    }
    val habitsOn = Parts.isOn(prefs, Part.Habits)
    LaunchedEffect(prefs.syncFolder, syncAsked, habitsOn) {
        if (prefs.syncFolder.isBlank()) {
            syncStatus = null
            return@LaunchedEffect
        }
        var round = 0
        var sending = 0
        var rows = ""
        var phoneLine = ""
        while (true) {
            syncStatus = try {
                val habitLine = if (habitsOn) withContext(Dispatchers.IO) { habitSync.sync(File(prefs.syncFolder)) }.describe() else "Habits are off."
                // The bigger tables are read whole, so they are looked at less often than habits.
                if (round++ % 4 == 0) rows = withContext(Dispatchers.IO) { rowSync.sync(File(prefs.syncFolder)) }.describe()
                val unread = withContext(Dispatchers.IO) { phoneDayStore.take(File(prefs.syncFolder)) }
                // Runs on this thread: what arrives is laid straight over the settings as they are.
                pcSettings.exchange(File(prefs.syncFolder), prefs) { change -> prefs = change(prefs) }
                phoneLine = if (unread.isEmpty()) "" else "Could not read ${unread.joinToString()}."
                // This computer's days go to the phone every ten minutes; today changes all the time.
                if (sending++ % 20 == 0) {
                    withContext(Dispatchers.IO) {
                        val focus = FocusStore(AppDirs.base()).loadKept().map { it.session }
                        val zone = ZoneId.systemDefault()
                        pcDaysSend.send(File(prefs.syncFolder), LocalDate.now(zone), "${edits.hashCode()} ${rules.own.hashCode()}") { date ->
                            val range = DayView.dayRange(date, zone)
                            PcDays.build(date, DayEdits.apply(days.load(date, null), edits), rules, focus.filter { it.startedAtMillis in range })
                        }
                    }
                }
                "$habitLine $rows $phoneLine".trim() + " Last looked ${LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))}."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Could not sync: ${e.message ?: e.javaClass.simpleName}"
            }
            delay(30_000)
        }
    }

    // Monthly money items are added on their day while Kairos keeps running, not only when the Money page is opened.
    val moneyOn = Parts.isOn(prefs, Part.Money)
    LaunchedEffect(moneyBoard, moneyOn) {
        while (moneyOn) {
            runCatching { moneyBoard.postDue() }
            delay(3_600_000)
        }
    }

    LaunchedEffect(instance) {
        while (instance != null) {
            delay(1_000)
            if (instance.takeQuitRequest()) quit()
            if (instance.takeShowRequest()) {
                visible = true
                state.isMinimized = false
                asked++
            }
        }
    }

    // Remember where the window is, half a second after it stops moving.
    LaunchedEffect(state) {
        snapshotFlow { listOf(state.size, state.position, state.placement) }
            .drop(1)
            .debounce(500)
            .collect {
                val pos = state.position
                val known = pos.isSpecified
                prefs = prefs.withWindow(
                    floating = state.placement == WindowPlacement.Floating,
                    x = if (known) pos.x.value.toInt() else null,
                    y = if (known) pos.y.value.toInt() else null,
                    width = state.size.width.value.toInt(),
                    height = state.size.height.value.toInt(),
                )
            }
    }
    // The extension that goes with this version, where the browser can load it and pick up newer ones by itself.
    LaunchedEffect(Unit) { browserLink.extensionVersion = withContext(Dispatchers.IO) { extension.sync() } }
    // "--run-setup <file>" does what "Install now" does with a file already here; CI uses it to test updating on real Windows.
    LaunchedEffect(Unit) {
        args.getOrNull(args.indexOf("--run-setup").takeIf { it >= 0 }?.plus(1) ?: -1)?.let { Updater.run(File(it)) }
    }
    // The focus timer ends its phases here, so it rings with the window hidden in the tray too.
    LaunchedEffect(Unit) {
        while (true) {
            FocusAlert.of(focusDesk.tick())?.let { trayState.sendNotification(it) }
            delay(1_000)
        }
    }
    // A new version is only said, once; installing stays a button in Settings.
    LaunchedEffect(prefs.lookForUpdates) {
        if (!prefs.lookForUpdates) return@LaunchedEffect
        delay(UpdateWatch.FIRST_MS)
        while (true) {
            val result = withContext(Dispatchers.IO) { UpdateCheck.check(AppInfo.VERSION) }
            UpdateWatch.toAnnounce(result, prefs.updateSeen)?.let { version ->
                trayState.sendNotification(Notification(AppInfo.NAME, UpdateWatch.words(version), Notification.Type.Info))
                prefs = prefs.copy(updateSeen = version)
            }
            delay(UpdateWatch.EVERY_MS)
        }
    }
    // Budget warnings and the evening note, for whoever switched them on.
    val notes = remember {
        PcNotes(kairosDb.moneyDao(), kairosDb.habitDao(), kairosDb.foodDao(), kairosDb.entryDao(), File(AppDirs.base(), "notes.json"))
    }
    LaunchedEffect(Unit) {
        while (true) {
            if (prefs.budgetNotes || prefs.eveningNote) {
                val wanted = NotesWanted(
                    budget = prefs.budgetNotes, evening = prefs.eveningNote,
                    habits = Parts.isOn(prefs, Part.Habits), food = Parts.isOn(prefs, Part.Food), money = Parts.isOn(prefs, Part.Money),
                    ledger = prefs.moneyLedger, startDay = prefs.moneyStartDay, currency = prefs.moneyCurrency,
                )
                val said = withContext(Dispatchers.IO) { runCatching { notes.due(wanted) }.getOrDefault(emptyList()) }
                said.forEach { trayState.sendNotification(Notification(it.title, it.text, Notification.Type.Info)) }
            }
            delay(120_000)
        }
    }
    // Habit reminders, also with the window hidden in the tray. A failed look is tried again at the next one.
    LaunchedEffect(Unit) {
        while (true) {
            val nudges = withContext(Dispatchers.IO) { runCatching { reminderClock.due(prefs.habitReminders && Parts.isOn(prefs, Part.Habits)) }.getOrDefault(emptyList()) }
            nudges.forEach { trayState.sendNotification(Notification(it.title, it.text, Notification.Type.Info)) }
            delay(15_000)
        }
    }
    // Off means off: the port is closed while Websites is off. One at a time, so a quick off and on cannot cross.
    LaunchedEffect(Unit) {
        snapshotFlow { Parts.isOn(prefs, Part.Websites) }.distinctUntilChanged().collect { on ->
            withContext(Dispatchers.Default) {
                if (on) {
                    browserLink.apply(BrowserLink.Settings(prefs.trackingPaused, prefs.recordTitles))
                    browserLink.start()
                } else {
                    browserLink.stop()
                }
            }
        }
    }
    val focusOn = Parts.isOn(prefs, Part.Focus)
    LaunchedEffect(focusOn) { if (!focusOn) focusDesk.end() }
    // Program tracking: runs for as long as the app does (also while the window is hidden in the tray).
    // Both run off the window's thread: quitting waits on that thread for the last save, so a save that needed it would hang the app.
    LaunchedEffect(Unit) {
        tracker.playing = browserLink::isPlaying
        withContext(Dispatchers.Default) { tracker.run() }
    }
    LaunchedEffect(prefs.trackingPaused, prefs.ignoredPrograms, prefs.recordTitles, prefs.countVideos) {
        val settings = TrackerService.Settings(prefs.trackingPaused, prefs.ignoredPrograms, prefs.recordTitles, prefs.countVideos)
        val browserSettings = BrowserLink.Settings(prefs.trackingPaused, prefs.recordTitles)
        withContext(Dispatchers.Default) {
            tracker.apply(settings)
            browserLink.apply(browserSettings)
        }
    }
    // Save whatever changed: the window, the theme, the tray choices.
    LaunchedEffect(Unit) { snapshotFlow { prefs }.drop(1).debounce(300).collect { store.save(it) } }

    if (trayOk) {
        Tray(
            state = trayState,
            icon = KairosTrayIcon,
            tooltip = AppInfo.NAME,
            onAction = { visible = true },
            menu = {
                Item("Open ${AppInfo.NAME}") { visible = true }
                CheckboxItem("Start hidden in the tray", checked = prefs.startInTray) { prefs = prefs.copy(startInTray = it) }
                CheckboxItem("Closing the window keeps it running", checked = prefs.closeToTray) { prefs = prefs.copy(closeToTray = it) }
                CheckboxItem("Pause tracking", checked = prefs.trackingPaused) { prefs = prefs.copy(trackingPaused = it) }
                Separator()
                Item("Quit ${AppInfo.NAME}") { quit() }
            },
        )
    }

    Window(
        onCloseRequest = {
            if (prefs.closeToTray && trayOk) visible = false else quit()
        },
        visible = visible,
        title = AppInfo.WINDOW_TITLE,
        state = state,
        onPreviewKeyEvent = { event ->
            val command = if (event.type != KeyEventType.KeyDown) null
            else Shortcuts.of(event.key, event.isCtrlPressed, event.isAltPressed, event.isShiftPressed)
            command != null && nav.handle(command, Parts.tabs(prefs), LocalDate.now())
        },
    ) {
        window.minimumSize = Dimension(DesktopPrefs.MIN_WIDTH, DesktopPrefs.MIN_HEIGHT)
        LaunchedEffect(asked) { if (asked > 0) window.toFront() }
        App(prefs = prefs, onPrefs = { prefs = it }, trayAvailable = trayOk, tracker = trackerState,
            nav = nav,
            ask = askDesk,
            history = { date -> withContext(Dispatchers.IO) { PageHistory.forDay(date) } },
            // Switched-off parts are not searched either.
            search = { query ->
                val showing = Parts.tabs(prefs)
                searcher.find(query, HitKind.entries.filter { it.tab in showing }.toSet(), edits, prefs.moneyCurrency)
            },
            loadDay = days::load,
            plan = dayPlan,
            habits = habitBoard, food = foodBoard, money = moneyBoard,
            rules = rules,
            onCategory = { key, id -> rules = rules.with(key, id).also { categoryStore.save(it) } },
            onForgetCategory = { key -> rules = rules.without(key).also { categoryStore.save(it) } },
            edits = edits,
            onEdit = { edits = DayEdits.add(edits, it, System.currentTimeMillis()).also(editStore::save) },
            onUndo = { edits = DayEdits.remove(edits, it).also(editStore::save) },
            onErase = { from, to ->
                val zone = ZoneId.systemDefault()
                val range = DayView.dayRange(from, zone).first..DayView.dayRange(to, zone).last
                val count = withContext(Dispatchers.Default) {
                    tracker.holdStill { browserLink.holdStill { Eraser(activityDb.activityDao()).erase(range.first, range.last + 1) } }
                }
                focusDesk.erase(range)
                val fromPhone = withContext(Dispatchers.IO) {
                    pcDaysSend.erased(from, to)
                    phoneDayStore.erase(from, to)
                }
                syncAsked++
                // Changes made on those days name programs and sites, so they go too.
                edits = (edits - DayEdits.onDay(edits, range).toSet()).also(editStore::save)
                count + fromPhone
            },
            browser = browserState, onRenewCode = { browserLink.renewCode() },
            extensionFolder = extension.dir.path,
            onOpenExtensionFolder = { runCatching { extension.dir.mkdirs(); java.awt.Desktop.getDesktop().open(extension.dir) } },
            focus = focusState,
            focusActions = FocusActions(
                start = { label, minutes, rest -> focusDesk.start(label, minutes, rest) }, pause = { focusDesk.pause() }, resume = { focusDesk.resume() },
                addMinute = { focusDesk.addMinute() }, advance = focusDesk::advance, end = focusDesk::end,
                startFor = { habitId, label, minutes, rest -> focusDesk.start(label, minutes, rest, habitId) },
            ),
            backup = phoneBackup,
            phoneDays = phoneDays.takeIf { it.isNotEmpty() || prefs.syncFolder.isNotBlank() },
            syncStatus = syncStatus,
            onSyncNow = { syncAsked++ },
            autostart = autostartState,
            onAutostart = { want ->
                autostartState = if (autostart.set(want)) {
                    AutostartState(on = want)
                } else {
                    AutostartState(on = autostart.isOn(), error = "Could not change it here (${autostart.lastError ?: "unknown"}). This works in the installed app, not in a development run.")
                }
            },
        )
    }
}
