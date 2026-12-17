package com.lifetracker.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.CallsCollector
import com.lifetracker.app.data.ChargeSettings
import com.lifetracker.app.data.Feature
import com.lifetracker.app.data.FeatureRules
import com.lifetracker.app.data.Features
import com.lifetracker.app.data.HabitSource
import com.lifetracker.app.data.HabitsSettings
import com.lifetracker.app.data.PlacesSettings
import com.lifetracker.app.data.UsageCollector
import com.lifetracker.app.ui.theme.LocalPaper

/** Everything that can be opened from the Settings tab. The numbers for each live under Stats. */
enum class Page { Goals, Rules, Phone, Steps, Places, Location, Calls, Charging, Activities, Habits, Appearance, Backup, Timeline, Apps, PlaceCategories, Profiles, Changes, Maps, Permissions, Logs, Trips, Live, Features, Nutrients, Ai, Portions, Lock, Recap, MoneyStats, HealthData }

/**
 * The Settings tab, laid out like the demo: a big title, then four groups of rows. Each row has an icon, a name, one small
 * line and a chevron, and opens the settings half of that part of the app. Where a permission is missing the small line says so.
 */
@Composable
fun SettingsScreen(onOpen: (Page) -> Unit) {
    val context = LocalContext.current
    val paper = LocalPaper.current
    // Reading this makes the page look again when a switch on the Features page changes.
    val changed by Features.changes.collectAsState()
    val featureOn = { f: Feature -> changed >= 0 && Features.isOn(context, f) }
    val timelineFeature = featureOn(Feature.TIMELINE)
    val phoneFeature = featureOn(Feature.PHONE_USAGE)
    val stepsFeature = featureOn(Feature.STEPS_SLEEP)
    val placesFeature = featureOn(Feature.PLACES)
    val callsFeature = featureOn(Feature.CALLS)
    val chargingFeature = featureOn(Feature.CHARGING)
    val habitsFeature = featureOn(Feature.HABITS)
    val foodFeature = featureOn(Feature.FOOD)
    val rulesFeature = featureOn(Feature.RULES)
    val goalsFeature = featureOn(Feature.GOALS)
    val mediaFeature = featureOn(Feature.MEDIA)
    // Shows and manga is a page inside this tab; the list state is kept here so the scroll place survives going there and back.
    var showMedia by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showGmail by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showSms by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val featureSummary = FeatureRules.summary { Features.isOn(context, it) }
    val places = PlacesSettings(context)
    val usageOn = UsageCollector.hasAccess(context)
    val callsOn = CallsCollector.hasAccess(context)
    val chargingOn = ChargeSettings(context).track
    val fromStreak = HabitsSettings(context).source == HabitSource.Streak
    val permStates = quickPermissionStates(context)
    val permSummary = com.lifetracker.app.data.PermissionGuide.summary(permStates.count { it.value }, permStates.size)

    if (showSms) {
        SmsSettingsScreen(onBack = { showSms = false })
        return
    }
    if (showGmail) {
        GmailSettingsScreen(onBack = { showGmail = false })
        return
    }
    if (showMedia) {
        MediaSettingsScreen(onBack = { showMedia = false })
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Settings",
                    fontSize = 38.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = paper.ink,
                    maxLines = 1,
                )
                Text(text = "Everything that is not data", fontSize = 12.sp, color = paper.ink2)
            }
        }

        if (timelineFeature) item { PaperSection("Timeline") }
        if (timelineFeature) item {
            SettingsRow(R.drawable.ic_p_timeline, "Timeline", "Gaps, repeated opens and travel questions") { onOpen(Page.Timeline) }
        }
        if (timelineFeature) item {
            SettingsRow(R.drawable.ic_p_list, "Activities", "The kinds of activity you sort things into") { onOpen(Page.Activities) }
        }

        item { PaperSection("Allowed on this phone") }
        item {
            SettingsRow(
                R.drawable.ic_p_check, "Permissions",
                "$permSummary · Why each is needed and how to switch it on",
            ) { onOpen(Page.Permissions) }
        }

        item { PaperSection("Collected from your phone") }
        if (phoneFeature) item {
            SettingsRow(
                R.drawable.ic_p_phone, "Phone and usage",
                (if (usageOn) "" else "Not allowed yet · ") + "Short stretches and hidden apps",
            ) { onOpen(Page.Phone) }
        }
        if (phoneFeature) item {
            SettingsRow(R.drawable.ic_p_link, "Apps and categories", "Which category each app counts as") { onOpen(Page.Apps) }
        }
        if (stepsFeature) item { SettingsRow(R.drawable.ic_p_moon, "Sleep and steps", "Health Connect and step counter") { onOpen(Page.Steps) } }
        if (placesFeature) item {
            SettingsRow(
                R.drawable.ic_p_pin, "Places and trips",
                (if (places.enabled) "" else "Switched off · ") + "Recording, profiles, places and battery",
            ) { onOpen(Page.Places) }
        }
        if (callsFeature) item {
            SettingsRow(
                R.drawable.ic_p_call, "Calls",
                (if (callsOn) "" else "Not allowed yet · ") + "Shortest call to show",
            ) { onOpen(Page.Calls) }
        }
        if (chargingFeature) item {
            SettingsRow(
                R.drawable.ic_p_bolt, "Charging",
                (if (chargingOn) "" else "Switched off · ") + "Recording and the banner",
            ) { onOpen(Page.Charging) }
        }
        if (mediaFeature) item {
            SettingsRow(
                R.drawable.ic_p_star, "Shows and manga",
                com.lifetracker.app.data.MediaSyncState(context).lastLine.ifBlank { "AniList, MyAnimeList and Simkl on the Timeline" },
            ) { showMedia = true }
        }
        item {
            SettingsRow(
                R.drawable.ic_p_star, "Gmail purchases",
                com.lifetracker.app.data.GmailRunState(context).lastLine.ifBlank { "Fill the Money tab from your email" },
            ) { showGmail = true }
        }
        item {
            SettingsRow(
                R.drawable.ic_p_call, "SMS purchases",
                com.lifetracker.app.data.SmsSettings(context).lastLine.ifBlank { "Fill the Money tab from bank and UPI texts" },
            ) { showSms = true }
        }

        if (habitsFeature || foodFeature) item { PaperSection("Trackers") }
        if (habitsFeature) item {
            SettingsRow(
                R.drawable.ic_p_habits, "Habits",
                if (fromStreak) "Imported from Streak" else "Tracked in this app",
            ) { onOpen(Page.Habits) }
        }
        if (foodFeature) item {
            SettingsRow(R.drawable.ic_p_food, "Vitamins and minerals", "What the Food tab counts and the daily targets") { onOpen(Page.Nutrients) }
        }

        if (foodFeature) {
            item {
                SettingsRow(R.drawable.ic_p_food, "My portions", "Your own roti, katori and spoon weights") { onOpen(Page.Portions) }
            }
        }
        item { PaperSection("Privacy") }
        item {
            SettingsRow(R.drawable.ic_p_lock, "Lock", "Keep each screen private with your fingerprint, face or PIN") { onOpen(Page.Lock) }
        }
        item { PaperSection("AI reader") }
        item {
            SettingsRow(R.drawable.ic_p_camera, "AI reader", com.lifetracker.app.data.FoodAiSettings.summary(context) + " · reads food photos and words") { onOpen(Page.Ai) }
        }
        if (rulesFeature || goalsFeature) item { PaperSection("Rules and goals") }
        if (rulesFeature || goalsFeature) item {
            SettingsRow(
                R.drawable.ic_p_bolt, "Rules and goals",
                "Do something when something happens · Targets and limits from where you go",
            ) { onOpen(if (rulesFeature) Page.Rules else Page.Goals) }
        }

        item { PaperSection("This app") }
        item {
            SettingsRow(R.drawable.ic_p_list, "Features", "$featureSummary · Switch parts of the app off") { onOpen(Page.Features) }
        }
        item {
            SettingsRow(R.drawable.ic_p_gear, "Appearance", "Theme, app name and home-screen icon") { onOpen(Page.Appearance) }
        }
        item {
            SettingsRow(R.drawable.ic_p_cloud, "Backup, export and import", "One backup of everything, GPS files, other apps") { onOpen(Page.Backup) }
        }
        // One quiet line, no icon and no card: where the app's diary is.
        item {
            Text(
                text = "Live logs",
                fontSize = 12.sp,
                color = paper.ink2.copy(alpha = 0.7f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp)
                    .clickable { onOpen(Page.Logs) }
                    .padding(vertical = 12.dp),
            )
        }
        // The food list and its photos come from GymMane (GPL-3.0), which asks for this line wherever the app shows its notices.
        item {
            Text(
                text = "Food list and photos: based on GymMane by InlitX",
                fontSize = 12.sp,
                color = paper.ink2.copy(alpha = 0.7f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
        }

    }
}
