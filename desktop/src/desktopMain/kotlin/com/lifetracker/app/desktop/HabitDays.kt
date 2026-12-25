package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.DayKind
import com.lifetracker.app.data.HabitCalendar
import com.lifetracker.app.data.HabitCell
import com.lifetracker.app.data.HabitMode
import com.lifetracker.app.habits.HabitCard
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val PAUSED_BLUE = Color(0xFF5B8DEF)
private val DAY_UNDER = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)

/** A right click on a day, for what More can do with it. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.rightClick(enabled: Boolean, act: () -> Unit): Modifier =
    if (!enabled) this else onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) act() }

/** A card's days in the chosen view. Click a day that has come to tick it, or add to it. */
@Composable
internal fun HabitDays(card: HabitCard, today: LocalDate, accent: Color, mode: HabitMode, onDay: (LocalDate) -> Unit, onPick: (LocalDate) -> Unit) {
    when (mode) {
        HabitMode.Week -> Week(card, today, accent, onDay, onPick)
        HabitMode.Month -> MonthGrid(card, today, accent, onDay, onPick)
        HabitMode.Year -> YearGrid(card, today, accent, onDay, onPick)
    }
}

@Composable
private fun cellColor(cell: HabitCell, accent: Color): Color {
    val p = LocalPaper.current
    val base = p.surface2
    return when (cell.kind) {
        DayKind.DONE, DayKind.PARTIAL -> lerp(accent.copy(alpha = 0.4f), accent, cell.ratio)
        DayKind.COVERED -> accent.copy(alpha = 0.22f)
        DayKind.PAUSED -> PAUSED_BLUE.copy(alpha = 0.5f)
        DayKind.MISSED -> base
        DayKind.OFF, DayKind.FUTURE, DayKind.BEFORE -> base.copy(alpha = 0.4f)
        DayKind.RELAPSE -> p.bad
        DayKind.CLEAN -> accent.copy(alpha = 0.4f)
    }
}

/** Text on a day's colour: [muted] on the faint ones. */
private fun inkOn(fill: Color, muted: Color): Color = when {
    fill.alpha < 0.55f -> muted
    fill.luminance() > 0.55f -> Color.Black
    else -> Color.White
}

/** The seven days of this week. */
@Composable
private fun Week(card: HabitCard, today: LocalDate, accent: Color, onDay: (LocalDate) -> Unit, onPick: (LocalDate) -> Unit) {
    val p = LocalPaper.current
    Row(Modifier.fillMaxWidth()) {
        HabitCalendar.weekDays(today).forEach { date ->
            val fill = cellColor(card.rules.cell(date), accent)
            val ink = inkOn(fill, p.ink2)
            val future = date.isAfter(today)
            Box(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .height(44.dp)
                    .clip(Wobble.Small)
                    .background(fill)
                    .then(if (date == today) Modifier.border(2.dp, p.ink, Wobble.Small) else Modifier)
                    .clickable(enabled = !future) { onDay(date) }
                    .rightClick(!future) { onPick(date) }
                    .testTag("habit-day-${card.habit.name}-$date"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${date.dayOfMonth}",
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (future) ink.copy(alpha = 0.45f) else ink, maxLines = 1,
                )
            }
        }
    }
}

/** This month in rows of a week, Monday first. */
@Composable
private fun MonthGrid(card: HabitCard, today: LocalDate, accent: Color, onDay: (LocalDate) -> Unit, onPick: (LocalDate) -> Unit) {
    val p = LocalPaper.current
    val weeks = remember(today) { HabitCalendar.monthWeeks(today) }
    val shape = RoundedCornerShape(9.dp)
    val gap = 6.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val side = minOf(36.dp, (maxWidth - gap * 6) / 7)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            weeks.forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    week.forEach { date ->
                        if (date.month != today.month) {
                            Spacer(Modifier.size(side))
                        } else {
                            val fill = cellColor(card.rules.cell(date), accent)
                            val future = date.isAfter(today)
                            val ink = inkOn(fill, p.ink2)
                            Box(
                                Modifier
                                    .size(side)
                                    .clip(shape)
                                    .background(fill)
                                    .then(if (date == today) Modifier.border(2.dp, p.ink, shape) else Modifier)
                                    .clickable(enabled = !future) { onDay(date) }
                                    .rightClick(!future) { onPick(date) }
                                    .testTag("habit-day-${card.habit.name}-$date"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    date.dayOfMonth.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    color = if (future) ink.copy(alpha = 0.45f) else ink,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The last 53 weeks, a column each. The day under the mouse is named below, since the squares are too small for a date. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun YearGrid(card: HabitCard, today: LocalDate, accent: Color, onDay: (LocalDate) -> Unit, onPick: (LocalDate) -> Unit) {
    val p = LocalPaper.current
    val columns = remember(today) { HabitCalendar.yearColumns(today) }
    val labels = remember(columns) { HabitCalendar.yearMonthLabels(columns) }
    var under by remember { mutableStateOf<LocalDate?>(null) }
    val shape = RoundedCornerShape(3.dp)
    val gap = 2.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val side = minOf(13.dp, (maxWidth - gap * (columns.size - 1)) / columns.size)
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            columns.forEachIndexed { index, column ->
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Box(Modifier.height(14.dp).width(side)) {
                        labels[index]?.let { month ->
                            Text(
                                Month.of(month).getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                                Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                                fontSize = 10.sp, maxLines = 1, softWrap = false, color = p.ink2,
                            )
                        }
                    }
                    column.forEach { date ->
                        Box(
                            Modifier
                                .size(side)
                                .clip(shape)
                                .background(cellColor(card.rules.cell(date), accent))
                                .then(if (date == today) Modifier.border(1.dp, p.ink, shape) else Modifier)
                                .onPointerEvent(PointerEventType.Enter) { under = date }
                                .clickable(enabled = !date.isAfter(today)) { onDay(date) }
                                .rightClick(!date.isAfter(today)) { onPick(date) }
                                .testTag("habit-day-${card.habit.name}-$date"),
                        )
                    }
                }
            }
        }
    }
    DayUnder { under }
}

/** Read in its own function, so moving the mouse does not draw the whole year again. */
@Composable
private fun DayUnder(day: () -> LocalDate?) {
    Text(day()?.format(DAY_UNDER) ?: "Point at a square to see its day.", fontSize = 12.sp, color = LocalPaper.current.ink2)
}
