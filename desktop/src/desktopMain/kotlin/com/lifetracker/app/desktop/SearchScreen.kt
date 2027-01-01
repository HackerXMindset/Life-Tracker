package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.search.Found
import com.lifetracker.app.search.Hit
import com.lifetracker.app.search.SearchText
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.Wobble
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val WHEN = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** One box that looks through everything on this computer. Clicking a result opens its page. */
@Composable
fun SearchPage(find: suspend (String) -> Found, onOpen: (Hit) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    var query by rememberSaveable { mutableStateOf("") }
    // What was found, with the words it was found for, so "nothing" is not said about words still being looked up.
    var result by remember { mutableStateOf<Pair<String, Found>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        delay(250)
        error = null
        try {
            result = query to find(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.fillMaxWidth().height(44.dp).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) Text("Search everything", fontSize = 15.sp, color = p.ink2)
            BasicTextField(
                query, { query = it }, singleLine = true,
                textStyle = TextStyle(color = p.ink, fontSize = 15.sp), cursorBrush = SolidColor(p.ink),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("search-box"),
            )
        }
        error?.let { Text("Could not search: $it", fontSize = 13.sp, color = p.bad) }
        val found = result?.takeIf { it.first == query }?.second
        if (SearchText.words(query).sumOf { it.length } < SearchText.SHORTEST) {
            Text("Type at least two letters.", fontSize = 13.sp, color = p.ink2)
            Text(Shortcuts.HELP, fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("search-help"))
        } else if (found != null && found.hits.isEmpty()) {
            Text("Nothing found.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("search-none"))
        }
        found?.hits?.groupBy { it.kind }?.forEach { (kind, hits) ->
            PaperCard(Modifier.fillMaxWidth()) {
                Text(kind.label, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
                Spacer(Modifier.height(6.dp))
                hits.forEachIndexed { i, hit ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(hit) }.padding(vertical = 6.dp).testTag("hit-${kind.name}-$i"),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(hit.date?.format(WHEN) ?: "", fontSize = 12.sp, color = p.ink2, modifier = Modifier.width(100.dp))
                        Column(Modifier.weight(1f)) {
                            Text(hit.title, fontSize = 14.sp, color = p.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (hit.detail.isNotEmpty()) Text(hit.detail, fontSize = 12.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (kind in found.more) Text("Only the newest are shown. Add a word to narrow it.", fontSize = 12.sp, color = p.ink2)
            }
        }
    }
}
