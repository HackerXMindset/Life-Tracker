package com.lifetracker.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.AppDatabase
import com.lifetracker.app.data.CompareModel
import com.lifetracker.app.data.CompareModels
import com.lifetracker.app.data.FoodAiSettings
import com.lifetracker.app.data.FoodPhotoAi
import com.lifetracker.app.data.ModelTest
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import kotlinx.coroutines.launch

/**
 * Settings → AI: reads some of the meals you corrected again with each model and shows which one comes closest to your numbers.
 * The models are the compare list when it is on, otherwise the first few typed on the form.
 */
@Composable
fun ModelTestCard(draft: AiDraft) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var count by remember { mutableStateOf(ModelTest.DEFAULT_MEALS) }
    var untouched by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var scores by remember { mutableStateOf<List<ModelTest.Score>?>(null) }
    var message by remember { mutableStateOf("") }
    var applied by remember { mutableStateOf("") }

    fun models(): List<CompareModel> =
        if (draft.compareOn && CompareModels.normalize(draft.compareModels.toList()).size >= CompareModels.MIN) CompareModels.normalize(draft.compareModels.toList())
        else CompareModels.normalize(
            (FoodAiSettings.modelList(draft.quickModel()) + FoodAiSettings.modelList(draft.strongModel())).distinct().map { CompareModel(draft.provider, it) },
        )

    PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Test models on my meals", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.ink)
            Text(
                "Reads meals you corrected again from their names with each model (the compare list if it is on, otherwise the models typed above, at most four) " +
                    "and shows which one comes closest to the numbers you ended up with. Each answer uses one request of that model's free allowance, so a few meals are enough. " +
                    "Save the keys and models first: the test uses what is saved.",
                fontSize = 12.sp, color = p.ink2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 5, 10).forEach { n -> PaperPill("$n meals", count == n, { count = n }) }
            }
            PaperPill("Also use meals I did not change", untouched, { untouched = !untouched })
            PaperButton(
                if (running) "Testing… $progress" else "Run the test",
                {
                    scope.launch {
                        message = ""
                        applied = ""
                        scores = null
                        val list = models()
                        val cases = ModelTest.cases(AppDatabase.get(context).foodDao().allMeals(), count, untouched)
                        when {
                            list.isEmpty() -> message = "Type at least one model name above."
                            cases.isEmpty() -> message = "There are no corrected meals to test with yet. Fix the calories of a few typed meals, or turn on \"Also use meals I did not change\"."
                            else -> {
                                running = true
                                progress = "0/" + (list.size * cases.size)
                                try {
                                    scores = FoodPhotoAi.testModels(context, list, cases) { done, total -> progress = "$done/$total" }
                                    if (cases.size < count) message = "Only ${cases.size} meal${if (cases.size == 1) "" else "s"} could be used."
                                } finally {
                                    running = false
                                }
                            }
                        }
                    }
                },
                Modifier.fillMaxWidth(), style = PaperButtonStyle.Ghost, small = true, enabled = !running,
            )
            if (message.isNotEmpty()) Text(message, fontSize = 12.5.sp, color = p.ink2)
            scores?.let { all ->
                val best = ModelTest.winner(all)
                all.sortedBy { it.kcalErrorPct ?: Double.MAX_VALUE }.forEach { s ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            (if (s == best) "★ " else "") + s.entry.model + " (" + s.entry.provider.label + ")",
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink,
                        )
                        Text(ModelTest.line(s), fontSize = 12.sp, color = if (s.kcalErrorPct == null) p.bad else p.ink2)
                    }
                }
                if (best != null) {
                    Text(
                        "Closest: " + best.entry.model + ". These meals are a small sample, and the numbers are only as true as your corrections.",
                        fontSize = 12.sp, color = p.ink2,
                    )
                    PaperButton(
                        "Try " + best.entry.model + " first",
                        {
                            val d = draft.draftOf(best.entry.provider)
                            d.model = promote(d.model, best.entry.model)
                            d.strong = promote(d.strong, best.entry.model)
                            applied = "Moved to the front of both boxes above. Press Save at the bottom to keep it."
                        },
                        style = PaperButtonStyle.Ghost, small = true,
                    )
                    if (applied.isNotEmpty()) Text(applied, fontSize = 12.sp, color = p.ink2)
                } else Text("No model answered enough meals to pick one.", fontSize = 12.sp, color = p.ink2)
            }
        }
    }
}

/** [list] with [model] moved (or added) to the front. */
internal fun promote(list: String, model: String): String =
    (listOf(model) + FoodAiSettings.modelList(list).filterNot { it.equals(model, ignoreCase = true) }).joinToString(", ")
