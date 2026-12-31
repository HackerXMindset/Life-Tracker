package com.lifetracker.app.ui

import androidx.compose.runtime.remember
import com.lifetracker.app.data.PhoneDaysSync
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.data.CallEntity
import com.lifetracker.app.data.CallStats
import com.lifetracker.app.data.ChargeSessionEntity
import com.lifetracker.app.data.ChargeStats
import com.lifetracker.app.data.Feature
import com.lifetracker.app.data.Features
import com.lifetracker.app.data.PlaceRules
import com.lifetracker.app.data.SleepNightEntity
import com.lifetracker.app.data.SleepStats
import com.lifetracker.app.data.StepDayEntity
import com.lifetracker.app.data.StepStats
import com.lifetracker.app.data.TimelineEdits
import com.lifetracker.app.data.TripEntity
import com.lifetracker.app.data.TripRules
import com.lifetracker.app.data.UsageCollector
import com.lifetracker.app.data.UsageDays
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The Stats tab: the numbers behind the Timeline. One card for each thing the phone records (phone use, steps and sleep,
 * places, trips, calls, charging) for the day chosen on the Timeline; tap a card for the full figures over any stretch of days.
 * The permissions and switches for each one live in the Settings tab instead.
 */
@Composable
fun StatsScreen(
    onOpenPhone: () -> Unit,
    onOpenSteps: () -> Unit,
    onOpenPlaces: () -> Unit,
    onOpenTrips: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenCharging: () -> Unit,
    onOpenRecap: () -> Unit,
    onOpenMoney: () -> Unit,
    onOpenHealth: () -> Unit,
    vm: TimelineViewModel = viewModel(),
) {
    val context = LocalContext.current
    // A part of the app you switched off (Settings > Features) has no card here.
    val featureTick by Features.changes.collectAsState()
    fun featureOn(f: Feature) = featureTick >= 0 && Features.isOn(context, f)
    val date by vm.date.collectAsState()
    val usageDay by vm.usageDay.collectAsState()
    val calls by vm.calls.collectAsState()
    val charges by vm.charges.collectAsState()
    val steps by vm.steps.collectAsState()
    val sleep by vm.sleep.collectAsState()
    val edits by vm.edits.collectAsState()
    // What you hid on the Timeline (and the trips and stays a merge joined away) does not count here either.
    val placeVisits = vm.placeVisits.collectAsState().value.filter { !TimelineEdits.isHidden(edits[TimelineEdits.key(TimelineEdits.VISIT, it.id)]) }
    val placeNames by vm.placeNames.collectAsState()
    val trips = vm.trips.collectAsState().value.filter { !TimelineEdits.isHidden(edits[TimelineEdits.key(TimelineEdits.TRIP, it.id)]) }

    val zone = ZoneId.systemDefault()
    val dayStartMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEndMs = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val dayPlaces = PlaceRules.totals(placeVisits, dayStartMs, dayEndMs, System.currentTimeMillis())
    val usageAccess = UsageCollector.hasAccess(context)
    val pcDays by remember { PhoneDaysSync.pcDays(context) }.collectAsState()
    val pcMinutes = pcDays[date.toString()]?.activeMinutes?.takeIf { it > 0 }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenHeader(label = "Stats", badge = "Saved on this phone", title = "Stats") }
        item(key = "recap") { RecapCard(onClick = onOpenRecap) }
        item(key = "money") { MoneyCard(onClick = onOpenMoney) }
        item(key = "healthdata") { HealthDataCard(onClick = onOpenHealth) }
        item {
            MonoLabel("For " + date.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) + " (change the day on the Timeline)")
        }
        if (featureOn(Feature.PHONE_USAGE)) item(key = "phone") {
            if (usageAccess) PhoneSummary(usageDay, onClick = onOpenPhone)
            else SetupNote("Phone usage is not switched on yet. Allow it in the Settings tab to see your app time here.")
        }
        pcMinutes?.let { minutes ->
            item(key = "computer") { ComputerSummary(minutes, if (featureOn(Feature.PHONE_USAGE) && usageAccess) (usageDay.totalMs / 60_000L).toInt() else 0) }
        }
        if (featureOn(Feature.STEPS_SLEEP)) item(key = "steps") { HealthSummary(steps, sleep, onClick = onOpenSteps) }
        if (featureOn(Feature.PLACES)) item(key = "places") { PlacesSummary(dayPlaces, placeNames, trips, onClick = onOpenPlaces) }
        if (featureOn(Feature.PLACES)) item(key = "trips") { TripsSummaryCard(trips, onClick = onOpenTrips) }
        if (featureOn(Feature.CALLS)) item(key = "calls") { CallsSummary(calls, onClick = onOpenCalls) }
        if (featureOn(Feature.CHARGING)) item(key = "charging") { ChargingSummary(charges, onClick = onOpenCharging) }
    }
}

/** Time on the PC that day, and with the phone's added. */
@Composable
private fun ComputerSummary(pcMinutes: Int, phoneMinutes: Int) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel("On your computer")
                Text(formatDuration(pcMinutes), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
            }
            if (phoneMinutes > 0) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Phone and computer together", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatDuration(phoneMinutes + pcMinutes), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The way into Stats → Money: spending by day, week, month or year. */
@Composable
private fun MoneyCard(onClick: () -> Unit) {
    val p = com.lifetracker.app.ui.theme.LocalPaper.current
    com.lifetracker.app.ui.theme.PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false, onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MonoLabel("Money")
            Text("Spending by day, week, month or year", fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = p.ink)
            Text("What you spent, what came in, where it went and your top places.", fontSize = 12.sp, color = p.ink2)
        }
    }
}

/** The way into Stats → Health data: everything Health Connect holds from your band, saved on this phone. */
@Composable
private fun HealthDataCard(onClick: () -> Unit) {
    val p = com.lifetracker.app.ui.theme.LocalPaper.current
    com.lifetracker.app.ui.theme.PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false, onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MonoLabel("Health data")
            Text("Heart rate, sleep, steps, workouts and routes", fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = p.ink)
            Text("Everything from your band, copied from Health Connect and kept for good.", fontSize = 12.sp, color = p.ink2)
        }
    }
}

/** The way into the Recap: a day or a week against your usual. */
@Composable
private fun RecapCard(onClick: () -> Unit) {
    val p = com.lifetracker.app.ui.theme.LocalPaper.current
    com.lifetracker.app.ui.theme.PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false, onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MonoLabel("Recap")
            Text("Your day or week against your usual", fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = p.ink)
            Text("Studied, phone, sleep, steps, spending, food and calls, with what changed.", fontSize = 12.sp, color = p.ink2)
        }
    }
}

/** The day's trips in one line; tap for whole trips over any stretch of days (a week, a month, a year, your own dates). */
@Composable
internal fun TripsSummaryCard(trips: List<TripEntity>, onClick: () -> Unit) {
    val sum = com.lifetracker.app.data.TripsRange.summary(trips)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel("Trips")
                Text(
                    text = if (sum.trips == 0) "–" else "${sum.trips} · " + TripRules.distanceText(sum.distanceM.toInt()),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Tap for whole trips over a week, a month, a year or any dates",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ChargingSummary(sessions: List<ChargeSessionEntity>, onClick: () -> Unit) {
    val totals = ChargeStats.totals(sessions)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel("Charging")
                Text(
                    text = if (totals.sessions == 0) "–" else "${totals.sessions} · " + ChargeStats.durationText(totals.chargingMs),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Tap for every charge",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PhoneSummary(day: UsageDays.Day, onClick: () -> Unit) {
    val top = day.perApp.take(3)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel("On your phone")
                Text(
                    text = formatDuration((day.totalMs / 60_000L).toInt()),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            top.forEach { (pkg, ms) ->
                val label = day.appLabels[pkg] ?: pkg
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = formatDuration((ms / 60_000L).toInt()),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = "Tap for every app",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun CallsSummary(calls: List<CallEntity>, onClick: () -> Unit) {
    val totals = CallStats.totals(calls)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel("Calls")
                Text(
                    text = "${totals.calls} · " + CallStats.durationText(totals.talkSec),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (totals.missed > 0) {
                Text(
                    text = "${totals.missed} missed",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                text = "Tap for people and every call",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun HealthSummary(steps: StepDayEntity?, sleep: SleepNightEntity?, onClick: () -> Unit) {
    val stepsText = steps?.takeIf { it.steps > 0 }?.let { StepStats.text(it.steps) }
    val sleepMinutes = sleep?.takeIf { it.source != SleepStats.SKIPPED }?.let { SleepStats.minutes(it) } ?: 0
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel("Steps and sleep")
                Text(
                    text = listOfNotNull(
                        stepsText?.let { "$it steps" },
                        if (sleepMinutes > 0) "slept " + formatDuration(sleepMinutes) else null,
                    ).joinToString(" · ").ifEmpty { "–" },
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Tap for days and nights",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PlacesSummary(totals: List<PlaceRules.PlaceTotal>, names: Map<String, String>, trips: List<TripEntity>, onClick: () -> Unit) {
    val text = totals.take(3).joinToString(" · ") { (names[it.placeId] ?: "Place") + " " + PlaceRules.durationText(it.ms) }
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel("Places")
                Text(
                    text = text.ifEmpty { "–" },
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Travel: ${trips.size} trip${if (trips.size == 1) "" else "s"} · " +
                    TripRules.distanceText(trips.sumOf { it.distanceM.toLong() }.toInt()) + " · " +
                    PlaceRules.durationText(trips.sumOf { it.endMs - it.startMs }),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Tap for where you went, how you got there, and stops to review",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
