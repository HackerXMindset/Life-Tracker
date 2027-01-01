package com.lifetracker.app.desktop

import com.lifetracker.app.sync.PhoneBackup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.HabitMode
import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.browser.BrowserLink
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.data.MoneyRange
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.search.Found
import com.lifetracker.app.ask.AskPart
import kotlinx.coroutines.CoroutineScope
import com.lifetracker.app.browser.Pages
import com.lifetracker.app.tracking.Block
import com.lifetracker.app.tracking.TrackerService
import com.lifetracker.app.ui.theme.HighlightedHeading
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperChip
import com.lifetracker.app.ui.theme.Wobble
import com.lifetracker.app.focus.FocusDesk
import com.lifetracker.app.plan.DayPlan
import java.io.File
import java.time.LocalDate

/** The whole window: a sidebar of tabs and the page of the chosen tab, in the paper look. */
@Composable
fun App(
    prefs: DesktopPrefs = DesktopPrefs(),
    onPrefs: (DesktopPrefs) -> Unit = {},
    trayAvailable: Boolean = true,
    tracker: TrackerService.State = TrackerService.State(),
    browser: BrowserLink.State = BrowserLink.State(),
    onRenewCode: () -> Unit = {},
    extensionFolder: String = File(AppDirs.base(), "extension").path,
    onOpenExtensionFolder: () -> Unit = {},
    autostart: AutostartState = AutostartState(),
    onAutostart: (Boolean) -> Unit = {},
    loadDay: suspend (LocalDate, Block?) -> List<Segment> = { _, _ -> emptyList() },
    plan: DayPlan? = null,
    habits: HabitBoard? = null,
    food: FoodBoard? = null,
    money: MoneyBoard? = null,
    today: () -> LocalDate = LocalDate::now,
    rules: CategoryRules = CategoryRules(),
    onCategory: (String, String) -> Unit = { _, _ -> },
    onForgetCategory: (String) -> Unit = {},
    edits: List<DayEdit> = emptyList(),
    onEdit: (DayEdit) -> Unit = {},
    onUndo: (Long) -> Unit = {},
    dataFolder: String = AppDirs.base().path,
    onErase: suspend (LocalDate, LocalDate) -> Int = { _, _ -> 0 },
    focus: FocusDesk.State = FocusDesk.State(),
    focusActions: FocusActions = FocusActions(),
    syncStatus: String? = null,
    onSyncNow: () -> Unit = {},
    backup: PhoneBackup? = null,
    phoneDays: Map<String, DeviceDay>? = null,
    nav: Nav = remember { Nav() },
    search: (suspend (String) -> Found)? = null,
    history: (suspend (LocalDate) -> Pages)? = null,
    ask: AskDesk? = null,
) {
    // Outside the pages, so neither the words nor an answer on its way is lost by looking at another tab.
    val askState = remember { AskState() }
    val askScope = rememberCoroutineScope()
    CompositionLocalProvider(
        LocalDayPlan provides plan, LocalPhoneDays provides phoneDays,
        LocalPageHistory provides history.takeIf { Parts.isOn(prefs, Part.Websites) },
    ) { KairosTheme(prefs.theme) {
        val p = LocalPaper.current
        val showing = Parts.tabs(prefs)
        val shown = Parts.landing(nav.tab, showing)
        Row(Modifier.fillMaxSize().background(p.bg)) {
            val searching = nav.searching && search != null
            Sidebar(showing, shown.takeUnless { searching }, onPick = { nav.open(it) }, onSearch = search?.let { { nav.searching = true } })
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (searching) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        HighlightedHeading("Search", fontSize = 28f, modifier = Modifier.testTag("page-title"))
                        SearchPage(search!!, onOpen = { nav.show(it, today()) }, Modifier.widthIn(max = 760.dp).fillMaxWidth())
                    }
                } else {
                Page(shown, prefs, onPrefs, trayAvailable, tracker, browser, onRenewCode, extensionFolder, onOpenExtensionFolder, autostart, onAutostart, loadDay, today, rules, onCategory, edits, onEdit, onUndo, dataFolder, onErase, focus, focusActions, habits, food, money, syncStatus, onSyncNow, backup, onForgetCategory, nav.day, ask, askState, askScope)
                }
            }
        }
    } }
}

@Composable
private fun Sidebar(showing: List<Tab>, selected: Tab?, onPick: (Tab) -> Unit, onSearch: (() -> Unit)?) {
    val p = LocalPaper.current
    Column(
        Modifier
            .width(220.dp)
            .fillMaxHeight()
            .background(p.surface)
            .border(1.dp, p.line)
            .padding(horizontal = 14.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HighlightedHeading(AppInfo.NAME, fontSize = 24f, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp))
        if (onSearch != null) {
            Box(
                Modifier.fillMaxWidth().border(1.5.dp, p.pen, Wobble.Small).clip(Wobble.Small)
                    .clickable(role = Role.Button, onClick = onSearch).padding(horizontal = 14.dp, vertical = 9.dp).testTag("open-search"),
            ) {
                Text("Search  Ctrl+F", color = p.ink2, fontSize = 13.sp)
            }
        }
        showing.forEach { t ->
            val on = t == selected
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(Wobble.Small)
                    .then(if (on) Modifier.background(p.ink, Wobble.Small) else Modifier)
                    .clickable(role = Role.Tab) { onPick(t) }
                    .padding(horizontal = 14.dp, vertical = 11.dp)
                    .semantics { stateDescription = if (on) "Selected" else "Not selected" }
                    .testTag("tab-${t.name}"),
            ) {
                Text(t.label, color = if (on) p.bg else p.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        Text("Windows ${AppInfo.VERSION}", color = p.ink2, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun Page(
    tab: Tab,
    prefs: DesktopPrefs,
    onPrefs: (DesktopPrefs) -> Unit,
    trayAvailable: Boolean,
    tracker: TrackerService.State,
    browser: BrowserLink.State,
    onRenewCode: () -> Unit,
    extensionFolder: String,
    onOpenExtensionFolder: () -> Unit,
    autostart: AutostartState,
    onAutostart: (Boolean) -> Unit,
    loadDay: suspend (LocalDate, Block?) -> List<Segment>,
    today: () -> LocalDate,
    rules: CategoryRules,
    onCategory: (String, String) -> Unit,
    edits: List<DayEdit>,
    onEdit: (DayEdit) -> Unit,
    onUndo: (Long) -> Unit,
    dataFolder: String,
    onErase: suspend (LocalDate, LocalDate) -> Int,
    focus: FocusDesk.State,
    focusActions: FocusActions,
    habits: HabitBoard?,
    food: FoodBoard?,
    money: MoneyBoard?,
    syncStatus: String?,
    onSyncNow: () -> Unit,
    backup: PhoneBackup?,
    onForgetCategory: (String) -> Unit,
    timelineDay: MutableState<LocalDate?>,
    ask: AskDesk?,
    askState: AskState,
    askScope: CoroutineScope,
) {
    val p = LocalPaper.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HighlightedHeading(tab.label, fontSize = 28f, modifier = Modifier.testTag("page-title"))
        if (tab == Tab.Timeline) {
            RightNowCard(tracker, Modifier.widthIn(max = 760.dp).fillMaxWidth(), site = browser.currentSite)
            TimelinePage(loadDay, tracker.now, browser.currentSite, Modifier.widthIn(max = 760.dp).fillMaxWidth(), today = today, rules = rules, onCategory = onCategory,
                edits = edits, onEdit = onEdit, onUndo = onUndo, shownDay = timelineDay)
        }
        if (tab == Tab.Focus) {
            FocusPage(focus, focusActions, loadDay, tracker.now, Modifier.widthIn(max = 760.dp).fillMaxWidth(), rules = rules, edits = edits)
        }
        if (tab == Tab.Stats) {
            StatsPage(loadDay, tracker.now, Modifier.widthIn(max = 760.dp).fillMaxWidth(), rules = rules, edits = edits, today = today)
        }
        if (tab == Tab.Settings) {
            SettingsPage(prefs, onPrefs, trayAvailable, browser, onRenewCode, extensionFolder, onOpenExtensionFolder, autostart, onAutostart,
                dataFolder, onErase, today, rules, onForgetCategory, food, syncStatus, onSyncNow, backup)
        }
        if (tab == Tab.Habits && habits != null) {
            HabitsScreen(
                habits, Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                reminders = prefs.habitReminders, onReminders = { onPrefs(prefs.copy(habitReminders = it)) },
                mode = HabitMode.entries.firstOrNull { it.label == prefs.habitView } ?: HabitMode.Month,
                onMode = { onPrefs(prefs.copy(habitView = it.label)) },
                weigh = prefs.weighByDifficulty, onWeigh = { onPrefs(prefs.copy(weighByDifficulty = it)) },
                onFocus = if (!Parts.isOn(prefs, Part.Focus)) null else { habit, minutes, rest ->
                    if (focus.running != null) {
                        "A focus session is already running. See the Focus tab."
                    } else {
                        focusActions.startFor(habit.id, habit.name, minutes, rest)
                        "Focus started for ${habit.name}. See the Focus tab."
                    }
                },
            )
        }
        if (tab == Tab.Food && food != null) {
            FoodScreen(
                food, Modifier.widthIn(max = 760.dp).fillMaxWidth(), waterGoalMl = prefs.waterGoalMl, glassMl = prefs.glassMl,
                onWater = { goal, glass -> onPrefs(prefs.copy(waterGoalMl = goal, glassMl = glass)) },
                body = FoodBody(prefs.weightGoalKg, prefs.fastStartMs, prefs.fastGoalHours),
                onBody = { onPrefs(prefs.copy(weightGoalKg = it.weightGoalKg, fastStartMs = it.fastStartMs, fastGoalHours = it.fastGoalHours)) },
                aiOn = Parts.isOn(prefs, Part.Ai),
            )
        }
        if (tab == Tab.Money && money != null) {
            MoneyScreen(
                money, Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                settings = MoneyView(
                    prefs.moneyCurrency, prefs.moneyStart, MoneyRange.parse(prefs.moneyRange, prefs.moneyFrom, prefs.moneyTo),
                    prefs.moneyLedger, prefs.moneyMainName, prefs.moneyStartDay, prefs.moneyPeople,
                ),
                onSettings = {
                    onPrefs(prefs.copy(moneyCurrency = it.currency, moneyStart = it.startingBalance, moneyRange = it.range.mode.name,
                        moneyFrom = it.range.from?.toString().orEmpty(), moneyTo = it.range.to?.toString().orEmpty(),
                        moneyLedger = it.ledger, moneyMainName = it.mainName, moneyStartDay = it.monthStartDay, moneyPeople = it.people))
                },
            )
        }
        if (tab == Tab.Ask && ask != null) {
            val allowed = AskPart.entries.filter {
                when (it) {
                    AskPart.Food -> Parts.isOn(prefs, Part.Food)
                    AskPart.Habits -> Parts.isOn(prefs, Part.Habits)
                    AskPart.Money -> Parts.isOn(prefs, Part.Money)
                    else -> true
                }
            }
            AskPage(askState, ask, allowed, askScope, Modifier.widthIn(max = 760.dp).fillMaxWidth())
        }
        val built = (tab == Tab.Habits && habits != null) || (tab == Tab.Food && food != null) || (tab == Tab.Money && money != null) ||
            (tab == Tab.Ask && ask != null)
        if (tab != Tab.Timeline && tab != Tab.Stats && tab != Tab.Focus && tab != Tab.Settings && !built) {
            PaperCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                PaperChip("Not built yet")
                Spacer(Modifier.height(10.dp))
                Text(tab.coming, fontSize = 14.sp, color = p.ink)
            }
        }
    }
}
