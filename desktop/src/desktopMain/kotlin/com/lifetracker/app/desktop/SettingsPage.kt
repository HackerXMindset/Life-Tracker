package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.browser.BrowserLink
import com.lifetracker.app.data.FoodGoalEntity
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.sync.PhoneBackup
import com.lifetracker.app.timeline.Categories
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSegmented
import com.lifetracker.app.ui.theme.PaperToggle
import com.lifetracker.app.ui.theme.ThemeMode
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The Settings page is long, so it is split. */
enum class SettingsSection(val label: String) { General("General"), Tracking("Tracking"), Goals("Goals and rules"), Sync("Sync") }

@Composable
internal fun SettingsPage(
    prefs: DesktopPrefs,
    onPrefs: (DesktopPrefs) -> Unit,
    trayAvailable: Boolean,
    browser: BrowserLink.State,
    onRenewCode: () -> Unit,
    extensionFolder: String,
    onOpenExtensionFolder: () -> Unit,
    autostart: AutostartState,
    onAutostart: (Boolean) -> Unit,
    dataFolder: String,
    onErase: suspend (LocalDate, LocalDate) -> Int,
    today: () -> LocalDate,
    rules: CategoryRules,
    onForgetCategory: (String) -> Unit,
    food: FoodBoard?,
    syncStatus: String?,
    onSyncNow: () -> Unit,
    backup: PhoneBackup?,
) {
    var section by remember { mutableStateOf(SettingsSection.General) }
    val card = Modifier.widthIn(max = 560.dp).fillMaxWidth()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSection.entries.forEach { s -> PaperPill(s.label, s == section, { section = s }, Modifier.testTag("settings-${s.name}")) }
    }
    when (section) {
        SettingsSection.General -> {
            PartsCard(prefs, onPrefs, card)
            ThemeCard(prefs, onPrefs, card)
            WindowCard(prefs, onPrefs, trayAvailable, card)
            AutostartCard(autostart, onAutostart, card)
            UpdateCard(card, daily = prefs.lookForUpdates, onDaily = { onPrefs(prefs.copy(lookForUpdates = it)) })
        }
        SettingsSection.Tracking -> {
            TrackingSettingsCard(prefs, onPrefs, card)
            if (Parts.isOn(prefs, Part.Websites)) {
                BrowserSettingsCard(browser, onRenewCode, card)
                ExtensionCard(extensionFolder, onOpenExtensionFolder, card)
            } else {
                PaperCard(card) { Note("Websites from Brave are switched off under General.") }
            }
            PrivacyCard(prefs.recordTitles, dataFolder, onErase, card, today = today)
        }
        SettingsSection.Goals -> {
            if (food != null && Parts.isOn(prefs, Part.Food)) FoodGoalsCard(food, prefs, onPrefs, card)
            if (Parts.isOn(prefs, Part.Money)) MoneyRulesCard(prefs, onPrefs, card)
            if (Parts.isOn(prefs, Part.Habits)) HabitRulesCard(prefs, onPrefs, card)
            OwnNotesCard(prefs, onPrefs, card)
            CategoryRulesCard(rules, onForgetCategory, card)
        }
        SettingsSection.Sync -> {
            SyncCard(prefs.syncFolder, syncStatus, dataFolder, { onPrefs(prefs.copy(syncFolder = it)) }, onSyncNow, card)
            if (backup != null) BackupCard(backup, card)
        }
    }
}

@Composable
private fun PartsCard(prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, modifier: Modifier) {
    PaperCard(modifier) {
        Title("Parts of Kairos")
        Note("Switch off what you do not use. What you saved is kept, and comes back when you switch it on.")
        Part.entries.forEach { part ->
            Spacer(Modifier.height(10.dp))
            ToggleRow(part.title, Parts.isOn(prefs, part), "part-${part.id}") { onPrefs(Parts.set(prefs, part, it)) }
            Note(part.hint)
        }
    }
}

@Composable
private fun ThemeCard(prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, modifier: Modifier) {
    PaperCard(modifier) {
        Title("Theme")
        Note("System follows the Windows light or dark setting.")
        Spacer(Modifier.height(12.dp))
        PaperSegmented(
            options = ThemeMode.entries.map { it.label },
            selected = prefs.theme.ordinal,
            onSelect = { onPrefs(prefs.copy(theme = ThemeMode.entries[it])) },
        )
    }
}

@Composable
private fun WindowCard(prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, trayAvailable: Boolean, modifier: Modifier) {
    PaperCard(modifier) {
        Title("Window")
        Note(if (trayAvailable) "The window remembers its size and place." else "The tray is not available on this computer.")
        if (trayAvailable) {
            Spacer(Modifier.height(12.dp))
            ToggleRow("Start hidden in the tray", prefs.startInTray, "toggle-start-in-tray") { onPrefs(prefs.copy(startInTray = it)) }
            Spacer(Modifier.height(8.dp))
            ToggleRow("Closing the window keeps Kairos running", prefs.closeToTray, "toggle-close-to-tray") { onPrefs(prefs.copy(closeToTray = it)) }
        }
    }
}

/** Food goals: calories and macros are saved with the food (from today on), water, weight and fasting with the app's choices. */
@Composable
private fun FoodGoalsCard(board: FoodBoard, prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, modifier: Modifier) {
    val day by remember(board) { board.watchDay(board.today()) }.collectAsState(null)
    PaperCard(modifier) {
        Title("Food goals")
        val loaded = day
        // Nothing can be saved before the goal has been read, so an empty box never wipes it.
        if (loaded == null) Note("Loading…") else FoodGoalsForm(board, loaded.goal, prefs, onPrefs)
    }
}

@Composable
private fun FoodGoalsForm(board: FoodBoard, goal: FoodGoalEntity?, prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    fun shown(value: Double?) = value?.takeIf { it > 0 }?.let { Math.round(it).toString() }.orEmpty()
    var kcal by remember(goal) { mutableStateOf(shown(goal?.kcal)) }
    var protein by remember(goal) { mutableStateOf(shown(goal?.protein)) }
    var carbs by remember(goal) { mutableStateOf(shown(goal?.carbs)) }
    var fat by remember(goal) { mutableStateOf(shown(goal?.fat)) }
    var water by remember(prefs.waterGoalMl) { mutableStateOf(prefs.waterGoalMl.toString()) }
    var glass by remember(prefs.glassMl) { mutableStateOf(prefs.glassMl.toString()) }
    var weight by remember(prefs.weightGoalKg) { mutableStateOf(prefs.weightGoalKg.takeIf { it > 0 }?.toString()?.removeSuffix(".0").orEmpty()) }
    var fast by remember(prefs.fastGoalHours) { mutableStateOf(prefs.fastGoalHours.toString()) }
    var said by remember { mutableStateOf<String?>(null) }
    Note("Calories and macros count from today on. Leave one empty for no goal.")
    Spacer(Modifier.height(10.dp))
    FormRow("Calories") { Field(kcal, "set-kcal", 90.dp) { kcal = it; said = null } }
    FormRow("Protein g") { Field(protein, "set-protein", 90.dp) { protein = it; said = null } }
    FormRow("Carbs g") { Field(carbs, "set-carbs", 90.dp) { carbs = it; said = null } }
    FormRow("Fat g") { Field(fat, "set-fat", 90.dp) { fat = it; said = null } }
    FormRow("Water ml") { Field(water, "set-water", 90.dp) { water = it; said = null } }
    FormRow("Glass ml") { Field(glass, "set-glass", 90.dp) { glass = it; said = null } }
    FormRow("Weight kg") { Field(weight, "set-weight", 90.dp) { weight = it; said = null } }
    FormRow("Fast hours") { Field(fast, "set-fast", 90.dp) { fast = it; said = null } }
    PaperButton(
        "Save",
        {
            val macros = listOf(kcal, protein, carbs, fat).map { SettingsInput.amount(it) }
            val w = water.trim().toIntOrNull()
            val g = glass.trim().toIntOrNull()
            val kg = SettingsInput.amount(weight)
            val hours = fast.trim().toIntOrNull()
            if (macros.any { it == null } || w == null || g == null || kg == null || hours == null) {
                said = "Use numbers only."
            } else {
                val (k, pr, c, f) = macros.map { it!! }
                onPrefs(prefs.copy(waterGoalMl = w.coerceIn(500, 10_000), glassMl = g.coerceIn(50, 2_000),
                    weightGoalKg = kg, fastGoalHours = hours.coerceIn(1, 72)))
                val changed = listOf(k, pr, c, f) != listOf(goal?.kcal ?: 0.0, goal?.protein ?: 0.0, goal?.carbs ?: 0.0, goal?.fat ?: 0.0)
                said = "Saved."
                if (changed) {
                    scope.launch {
                        try {
                            board.setGoal(board.today(), k, pr, c, f)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            said = "Could not save: ${e.message ?: e.javaClass.simpleName}."
                        }
                    }
                }
            }
        },
        Modifier.testTag("set-food-save"), small = true,
    )
    said?.let { Text(it, fontSize = 13.sp, color = if (it == "Saved.") p.ink2 else p.bad, modifier = Modifier.testTag("set-food-said")) }
}

@Composable
private fun MoneyRulesCard(prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, modifier: Modifier) {
    PaperCard(modifier) {
        Title("Money")
        Note("Budgets are set on the Money page.")
        Spacer(Modifier.height(10.dp))
        var sign by remember(prefs.moneyCurrency) { mutableStateOf(prefs.moneyCurrency) }
        var day by remember(prefs.moneyStartDay) { mutableStateOf(prefs.moneyStartDay.toString()) }
        FormRow("Sign") {
            Field(sign, "set-currency", 90.dp) { typed ->
                sign = typed.take(4)
                typed.trim().take(4).takeIf { it.isNotEmpty() }?.let { onPrefs(prefs.copy(moneyCurrency = it)) }
            }
        }
        FormRow("Month starts") {
            Field(day, "set-month-day", 90.dp) { typed ->
                day = typed
                typed.trim().toIntOrNull()?.takeIf { it in 1..28 }?.let { onPrefs(prefs.copy(moneyStartDay = it)) }
            }
        }
        Note("A day from 1 to 28.")
    }
}

@Composable
private fun HabitRulesCard(prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, modifier: Modifier) {
    PaperCard(modifier) {
        Title("Habits")
        Note("Each habit's own goal and reminder time are set on the habit.")
        Spacer(Modifier.height(10.dp))
        ToggleRow("Habit reminders", prefs.habitReminders, "set-habit-reminders") { onPrefs(prefs.copy(habitReminders = it)) }
        Spacer(Modifier.height(8.dp))
        ToggleRow("Weigh today's bar by difficulty", prefs.weighByDifficulty, "set-habit-weigh") { onPrefs(prefs.copy(weighByDifficulty = it)) }
    }
}

@Composable
private fun OwnNotesCard(prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, modifier: Modifier) {
    PaperCard(modifier) {
        Title("Notes from Kairos")
        Note("Windows notifications, worked out on this computer with no AI. They come only while Kairos is running.")
        Spacer(Modifier.height(10.dp))
        ToggleRow("Budget warnings (80% and over)", prefs.budgetNotes, "set-notes-budget") { onPrefs(prefs.copy(budgetNotes = it)) }
        Spacer(Modifier.height(8.dp))
        ToggleRow("At 9 pm, what is still missing today", prefs.eveningNote, "set-notes-evening") { onPrefs(prefs.copy(eveningNote = it)) }
    }
}

/** Your own choices of category for programs and websites, with a way back to the built-in one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryRulesCard(rules: CategoryRules, onForget: (String) -> Unit, modifier: Modifier) {
    val p = LocalPaper.current
    PaperCard(modifier) {
        Title("Your category rules")
        if (rules.own.isEmpty()) {
            Note("None yet. Give a program or website a category on the Timeline and it is listed here.")
        } else {
            Note("Remove one and the built-in choice, if there is one, applies again.")
            rules.own.entries.sortedBy { it.key.substringAfter(':') }.forEach { (key, id) ->
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${key.substringAfter(':')}: ${Categories.byId(id).name}", fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("rule-$key"))
                    PaperButton("Remove", { onForget(key) }, Modifier.testTag("forget-$key"), style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
    }
}

/** Reading what was typed into a goal box. */
object SettingsInput {
    /** Empty is 0 ("no goal"); null when it is not a number of zero or more. A comma works as the decimal point. */
    fun amount(text: String): Double? {
        val clean = text.trim().replace(',', '.')
        if (clean.isEmpty()) return 0.0
        return clean.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LocalPaper.current.ink)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 13.sp, color = LocalPaper.current.ink2)
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val p = LocalPaper.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
        PaperToggle(checked, onChange, Modifier.testTag(tag))
    }
}
