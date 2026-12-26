package com.lifetracker.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.OpenFoodFacts
import com.lifetracker.app.data.PackagedHit
import com.lifetracker.app.data.PhotoAiException
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperDialog

/**
 * Packaged foods from Open Food Facts that match what was typed in the Add food search. It runs when the button is pressed, never while
 * typing. A chosen product goes to the check page by its barcode, the same way a scanned one does.
 */
@Composable
fun OnlineFoodDialog(query: String, onPick: (PackagedHit) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPaper.current
    var hits by remember { mutableStateOf<List<PackagedHit>?>(null) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        hits = null
        error = ""
        try {
            hits = OpenFoodFacts.search(query)
        } catch (e: PhotoAiException) {
            error = e.message.orEmpty()
        } catch (e: Exception) {
            error = "Something went wrong: " + (e.message ?: e.javaClass.simpleName)
        }
    }
    PaperDialog(title = "Packaged foods for \"$query\"", onDismiss = onDismiss, dismissText = "Close") {
        Text(
            "From Open Food Facts. People type these numbers in, so you check them on the next page. Only the words you typed are sent.",
            fontSize = 12.sp, color = p.ink2,
        )
        val list = hits
        when {
            error.isNotEmpty() -> Text(error, color = p.ink, modifier = Modifier.padding(top = 8.dp))
            list == null -> Text("Searching…", color = p.ink2, modifier = Modifier.padding(top = 8.dp))
            list.isEmpty() -> Text("Nothing with calories found. Try other words, or scan the barcode.", color = p.ink, modifier = Modifier.padding(top = 8.dp))
            else -> Column(
                Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                list.forEach { hit ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPick(hit) }.padding(vertical = 8.dp, horizontal = 4.dp)) {
                        Text(hit.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink)
                        Text(Math.round(hit.kcal).toString() + " kcal per 100 g", fontSize = 12.sp, color = p.ink2)
                    }
                }
            }
        }
    }
}
