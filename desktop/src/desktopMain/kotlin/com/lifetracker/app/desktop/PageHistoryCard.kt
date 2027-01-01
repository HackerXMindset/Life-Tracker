package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.browser.PageHistory
import com.lifetracker.app.browser.Pages
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayModel
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import java.time.LocalDate
import java.time.ZoneId

/** How the Timeline reads the browser's history. Null while websites are switched off. */
val LocalPageHistory = compositionLocalOf<(suspend (LocalDate) -> Pages)?> { null }

/** For a day the extension saw nothing of: what the browser itself remembers, read only when asked for. */
@Composable
fun PageHistoryCard(date: LocalDate, zone: ZoneId, edits: List<DayEdit>, read: suspend (LocalDate) -> Pages) {
    val p = LocalPaper.current
    var asked by remember(date) { mutableStateOf(false) }
    var pages by remember(date) { mutableStateOf<Pages?>(null) }
    LaunchedEffect(date, asked) { if (asked) pages = read(date) }

    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        Text("Pages from the browser's history", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "No websites were recorded for this day. Brave, Chrome and Edge keep their own history: it says when a page was opened, " +
                "not how long you stayed, and it includes sites on the extension's never-record list. It is read only when you ask and is not saved.",
            fontSize = 12.sp, color = p.ink2,
        )
        Spacer(Modifier.height(10.dp))
        val found = pages
        when {
            !asked -> PaperButton("Look in the history", onClick = { asked = true }, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("history-read"))
            found == null -> Text("Reading…", fontSize = 13.sp, color = p.ink2)
            !found.browsersFound -> Text("No browser history was found on this computer.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("history-none"))
            else -> {
                val visits = PageHistory.visible(found.visits, edits)
                if (visits.isEmpty()) {
                    Text(
                        "Nothing for this day. A history file can also be unreadable while the browser is open.",
                        fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("history-empty"),
                    )
                }
                visits.take(PageHistory.SHOWN).forEachIndexed { i, v ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("history-$i")) {
                        Text(DayModel.clock(v.timeMs, zone), fontSize = 12.sp, color = p.ink2, modifier = Modifier.width(48.dp))
                        Text(v.site, fontSize = 13.sp, color = p.ink, modifier = Modifier.width(180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(v.title, fontSize = 13.sp, color = p.ink2, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (visits.size > PageHistory.SHOWN) Text("and ${visits.size - PageHistory.SHOWN} more", fontSize = 12.sp, color = p.ink2)
            }
        }
    }
}
