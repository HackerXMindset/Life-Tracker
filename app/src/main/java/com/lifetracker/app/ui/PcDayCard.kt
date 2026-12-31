package com.lifetracker.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Rows shown before "Show all". */
private const val PC_SHORT_LIST = 4

private val PC_CLOCK = DateTimeFormatter.ofPattern("HH:mm")

private val PC_KINDS = mapOf("program" to "Program", "site" to "Website", "focus" to "Focus")

/** "From your PC": the day's programs, websites and focus sessions. Read only. */
@Composable
internal fun PcDayCard(day: DeviceDay) {
    val p = LocalPaper.current
    var everything by rememberSaveable(day.date) { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(PC_CLOCK)
    PaperCard(Modifier.fillMaxWidth()) {
        Text("From your PC", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        if (day.activeMinutes > 0) Text("On the computer ${formatDuration(day.activeMinutes)}", fontSize = 13.sp, color = p.ink2)
        (if (everything) day.rows else day.rows.take(PC_SHORT_LIST)).forEach { row ->
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("${clock(row.startMs)}\n${clock(row.endMs)}", fontSize = 12.sp, color = p.ink2, modifier = Modifier.width(48.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.title, fontSize = 14.sp, color = p.ink)
                    val about = listOfNotNull(PC_KINDS[row.kind], row.detail.takeIf { it.isNotBlank() })
                    Text(about.joinToString(" · "), fontSize = 12.sp, color = p.ink2, maxLines = 2)
                }
            }
        }
        if (day.rows.size > PC_SHORT_LIST) {
            Spacer(Modifier.height(10.dp))
            PaperButton(
                if (everything) "Show less" else "Show all ${day.rows.size}",
                { everything = !everything },
                style = PaperButtonStyle.Ghost, small = true,
            )
        }
    }
}
