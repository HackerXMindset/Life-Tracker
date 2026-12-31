package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.data.DayRow
import com.lifetracker.app.timeline.DayModel
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import java.time.LocalDate
import java.time.ZoneId

/** The phone's recorded days by ISO date. Null (no shared folder and nothing received) leaves the card out. */
val LocalPhoneDays = compositionLocalOf<Map<String, DeviceDay>?> { null }

/** Rows shown before "Show all". */
private const val SHORT_LIST = 8

private val KINDS = mapOf(
    "app" to "App", "place" to "Place", "trip" to "Trip", "call" to "Call",
    "sleep" to "Sleep", "nap" to "Nap", "workout" to "Workout", "charge" to "Charging", "focus" to "Focus",
)

/** "From your phone": what the phone recorded on [date]. Read only. */
@Composable
internal fun PhoneDayCard(date: LocalDate, zone: ZoneId) {
    val all = LocalPhoneDays.current ?: return
    val p = LocalPaper.current
    val day = all[date.toString()]
    var everything by remember(date) { mutableStateOf(false) }
    PaperCard(Modifier.fillMaxWidth().testTag("phone-day")) {
        Text("From your phone", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        if (day == null || day.isEmpty) {
            Text(
                "Nothing from your phone for this day. It arrives after you open Kairos on the phone with \"Sync with Kairos on your PC\" on, " +
                    "and both devices have Syncthing running.",
                fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("phone-none"),
            )
            return@PaperCard
        }
        val totals = listOfNotNull(
            day.activeMinutes.takeIf { it > 0 }?.let { "On the phone ${TrackingText.duration(it * 60_000L)}" },
            day.steps.takeIf { it > 0 }?.let { "$it steps" },
        )
        if (totals.isNotEmpty()) Text(totals.joinToString("  ·  "), fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("phone-totals"))
        val rows = if (everything) day.rows else day.rows.take(SHORT_LIST)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.height(2.dp))
            rows.forEach { DayRowLine(it, zone) }
        }
        if (day.rows.size > SHORT_LIST) {
            Spacer(Modifier.height(10.dp))
            PaperButton(
                if (everything) "Show less" else "Show all ${day.rows.size}",
                { everything = !everything },
                Modifier.testTag("phone-more"), style = PaperButtonStyle.Ghost, small = true,
            )
        }
    }
}

@Composable
private fun DayRowLine(row: DayRow, zone: ZoneId) {
    val p = LocalPaper.current
    Row(Modifier.fillMaxWidth()) {
        Text("${DayModel.clock(row.startMs, zone)} – ${DayModel.clock(row.endMs, zone)}", fontSize = 12.sp, color = p.ink2, modifier = Modifier.width(120.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, fontSize = 14.sp, color = p.ink)
            val about = listOfNotNull(KINDS[row.kind]?.takeIf { it != row.title }, row.detail.takeIf { it.isNotBlank() })
            if (about.isNotEmpty()) Text(about.joinToString(" · "), fontSize = 12.sp, color = p.ink2)
        }
    }
}
