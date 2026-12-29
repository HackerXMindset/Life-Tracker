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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.lifetracker.app.browser.BrowserLink
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.data.MoneyRange
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.tracking.Block
import com.lifetracker.app.tracking.TrackerService
import com.lifetracker.app.ui.theme.HighlightedHeading
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperChip
import com.lifetracker.app.ui.theme.PaperSegmented
import com.lifetracker.app.ui.theme.PaperToggle
import com.lifetracker.app.ui.theme.ThemeMode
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
) {
    var tab by remember { mutableStateOf(Tab.Timeline) }
    CompositionLocalProvider(LocalDayPlan provides plan) { KairosTheme(prefs.theme) {
        val p = LocalPaper.current
        Row(Modifier.fillMaxSize().background(p.bg)) {
            Sidebar(tab, onPick = { tab = it })
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Page(tab, prefs, onPrefs, trayAvailable, tracker, browser, onRenewCode, extensionFolder, onOpenExtensionFolder, autostart, onAutostart, loadDay, today, rules, onCategory, edits, onEdit, onUndo, dataFolder, onErase, focus, focusActions, habits, food, money, syncStatus, onSyncNow, backup)
            }
        }
    } }
}

@Composable
private fun Sidebar(selected: Tab, onPick: (Tab) -> Unit) {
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
        Tab.entries.forEach { t ->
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
                edits = edits, onEdit = onEdit, onUndo = onUndo)
        }
        if (tab == Tab.Focus) {
            FocusPage(focus, focusActions, loadDay, tracker.now, Modifier.widthIn(max = 760.dp).fillMaxWidth(), rules = rules, edits = edits)
        }
        if (tab == Tab.Stats) {
            StatsPage(loadDay, tracker.now, Modifier.widthIn(max = 760.dp).fillMaxWidth(), rules = rules, edits = edits, today = today)
        }
        if (tab == Tab.Settings) {
            TrackingSettingsCard(prefs, onPrefs, Modifier.widthIn(max = 560.dp).fillMaxWidth())
            BrowserSettingsCard(browser, onRenewCode, Modifier.widthIn(max = 560.dp).fillMaxWidth())
            ExtensionCard(extensionFolder, onOpenExtensionFolder, Modifier.widthIn(max = 560.dp).fillMaxWidth())
            AutostartCard(autostart, onAutostart, Modifier.widthIn(max = 560.dp).fillMaxWidth())
            SyncCard(prefs.syncFolder, syncStatus, dataFolder, { onPrefs(prefs.copy(syncFolder = it)) }, onSyncNow, Modifier.widthIn(max = 560.dp).fillMaxWidth())
            if (backup != null) BackupCard(backup, Modifier.widthIn(max = 560.dp).fillMaxWidth())
            UpdateCard(Modifier.widthIn(max = 560.dp).fillMaxWidth())
            PrivacyCard(prefs.recordTitles, dataFolder, onErase, Modifier.widthIn(max = 560.dp).fillMaxWidth(), today = today)
            PaperCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                Text("Theme", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
                Spacer(Modifier.height(4.dp))
                Text("System follows the Windows light or dark setting.", fontSize = 13.sp, color = p.ink2)
                Spacer(Modifier.height(12.dp))
                PaperSegmented(
                    options = ThemeMode.entries.map { it.label },
                    selected = prefs.theme.ordinal,
                    onSelect = { onPrefs(prefs.copy(theme = ThemeMode.entries[it])) },
                )
            }
            PaperCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                Text("Window", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (trayAvailable) "The window remembers its size and place." else "The tray is not available on this computer.",
                    fontSize = 13.sp, color = p.ink2,
                )
                if (trayAvailable) {
                    Spacer(Modifier.height(12.dp))
                    ToggleRow("Start hidden in the tray", prefs.startInTray, "toggle-start-in-tray") { onPrefs(prefs.copy(startInTray = it)) }
                    Spacer(Modifier.height(8.dp))
                    ToggleRow("Closing the window keeps Kairos running", prefs.closeToTray, "toggle-close-to-tray") { onPrefs(prefs.copy(closeToTray = it)) }
                }
            }
        }
        if (tab == Tab.Habits && habits != null) {
            HabitsScreen(
                habits, Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                reminders = prefs.habitReminders, onReminders = { onPrefs(prefs.copy(habitReminders = it)) },
                mode = HabitMode.entries.firstOrNull { it.label == prefs.habitView } ?: HabitMode.Month,
                onMode = { onPrefs(prefs.copy(habitView = it.label)) },
                weigh = prefs.weighByDifficulty, onWeigh = { onPrefs(prefs.copy(weighByDifficulty = it)) },
                onFocus = { habit, minutes, rest ->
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
        val built = (tab == Tab.Habits && habits != null) || (tab == Tab.Food && food != null) || (tab == Tab.Money && money != null)
        if (tab != Tab.Timeline && tab != Tab.Stats && tab != Tab.Focus && !built) {
            PaperCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                PaperChip("Not built yet")
                Spacer(Modifier.height(10.dp))
                Text(tab.coming, fontSize = 14.sp, color = p.ink)
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val p = LocalPaper.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
        PaperToggle(checked, onChange, Modifier.testTag(tag))
    }
}
