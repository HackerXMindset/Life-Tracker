package com.lifetracker.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.Feature as AppFeature
import com.lifetracker.app.data.Features
import com.lifetracker.app.data.HcMetrics
import com.lifetracker.app.data.HcTimeline
import com.lifetracker.app.data.MapProvider
import com.lifetracker.app.data.ReplayRules
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperPill
import java.time.Instant
import java.time.ZoneId

/**
 * A band workout's route played back on the same map as the day replay (Settings > Maps decides the map, and 3D gives the flyover).
 * The dot follows the saved GPS points in time; [rate] is how many seconds of the workout pass in one real second.
 */
@Composable
internal fun WorkoutReplay(title: String, exerciseType: Int, points: List<HcMetrics.RoutePoint>, onBack: () -> Unit) {
    val context = LocalContext.current
    val paper = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val samples = remember(points) { points.sortedBy { it.ms }.map { ReplayRules.Sample(it.ms, it.lat, it.lng) } }
    val startMs = samples.first().ms
    val endMs = samples.last().ms
    var clock by remember { mutableLongStateOf(startMs) }
    var playing by remember { mutableStateOf(true) }
    var rate by remember { mutableIntStateOf(autoRate(endMs - startMs)) }
    var threeD by remember { mutableStateOf(MapProvider.replay3d(context) && Features.isOn(context, AppFeature.MAPS)) }
    var follow by remember { mutableStateOf(true) }
    var fit by remember { mutableIntStateOf(0) }
    val camera = remember { ReplayCamera() }
    val icon = remember(exerciseType) { modeIcon(HcTimeline.travelMode(exerciseType) ?: "walk") }

    LaunchedEffect(playing, rate) {
        if (!playing) return@LaunchedEffect
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameMillis { now ->
                if (last != 0L) clock = minOf(endMs, clock + (now - last) * rate)
                last = now
            }
            if (clock >= endMs) {
                playing = false
                break
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("\u2039 Back", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = paper.ink, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp))
            Text("Replay $title", fontSize = 13.sp, color = paper.ink2, modifier = Modifier.weight(1f), maxLines = 1)
            Text(ReplayRules.clockText(clock, zone), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = paper.ink)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            ReplayMap(
                samples = samples,
                clockMs = clock,
                places = emptyList(),
                follow = follow,
                autoZoom = true,
                fitRequest = fit,
                icon = icon,
                clockRate = rate.toDouble(),
                camera = camera,
                onUserPanned = { follow = false },
                onUserZoomed = {},
                modifier = Modifier.fillMaxSize(),
                threeD = threeD,
            )
        }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Slider(
                value = (clock - startMs).toFloat(),
                onValueChange = { clock = startMs + it.toLong(); playing = false },
                valueRange = 0f..(endMs - startMs).coerceAtLeast(1L).toFloat(),
            )
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PaperPill(if (playing) "Pause" else if (clock >= endMs) "Again" else "Play", true, {
                    if (!playing && clock >= endMs) clock = startMs
                    playing = !playing
                })
                listOf(10, 30, 60, 120, 300).forEach { r -> PaperPill("${r}x", rate == r, { rate = r }) }
                PaperPill("3D", threeD, { threeD = !threeD; MapProvider.setReplay3d(context, threeD) })
                PaperPill("Follow", follow, { follow = !follow; if (follow) fit++ })
            }
            Text(
                HcMetrics.duration((endMs - startMs) / 60_000.0) + " from " + Instant.ofEpochMilli(startMs).atZone(zone).toLocalTime().withSecond(0).withNano(0),
                fontSize = 11.sp, color = paper.ink2,
            )
        }
    }
}

/** A speed that makes the whole workout last about a minute and a half, picked from the usual choices. */
internal fun autoRate(durationMs: Long): Int {
    val choices = listOf(10, 30, 60, 120, 300)
    val seconds = durationMs / 1000.0
    return choices.firstOrNull { seconds / it <= 100 } ?: choices.last()
}
