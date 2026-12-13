package com.lifetracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.maps.model.RoundCap
import com.lifetracker.app.data.Feature as AppFeature
import com.lifetracker.app.data.Features
import com.lifetracker.app.data.PlaceEntity
import com.lifetracker.app.data.ReplayRules
import com.lifetracker.app.ui.theme.LocalPaper

/** Google's zoom numbers are one more than the replay rules' (their world is 256 dp wide at zoom 0, the rules count 512). */
private const val ZOOM_SHIFT = 1.0

/** The path so far, drawn as lines on the map: re-uses the same line objects, adding or removing only when the number of pieces changes. */
private class TrailLines(private val map: GoogleMap, private val color: Int, private val widthPx: Float) {
    private val lines = ArrayList<Polyline>()
    fun paint(parts: List<List<Pair<Double, Double>>>) {
        while (lines.size > parts.size) lines.removeAt(lines.size - 1).remove()
        while (lines.size < parts.size) {
            lines += map.addPolyline(PolylineOptions().color(color).width(widthPx).startCap(RoundCap()).endCap(RoundCap()).zIndex(2f))
        }
        parts.forEachIndexed { i, part -> lines[i].points = part.map { LatLng(it.first, it.second) } }
    }
}

/**
 * The replay on Google's satellite view: same trail, same following camera and zoom as [ReplayMap]. The faint path and the bright last
 * stretch are map lines, your places are circles, and the travel picture sits on the dot.
 */
@Composable
internal fun GoogleReplayMap(
    samples: List<ReplayRules.Sample>,
    clockMs: Long,
    places: List<PlaceEntity>,
    follow: Boolean,
    autoZoom: Boolean,
    fitRequest: Int,
    icon: String,
    clockRate: Double,
    camera: ReplayCamera,
    onUserPanned: () -> Unit,
    onUserZoomed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val paper = LocalPaper.current
    val mapsOn = Features.isOn(context, AppFeature.MAPS)
    var ready by remember { mutableStateOf<GoogleMap?>(null) }
    val clock by rememberUpdatedState(clockMs)
    val following by rememberUpdatedState(follow)
    val pannedNow by rememberUpdatedState(onUserPanned)
    val zoomedNow by rememberUpdatedState(onUserZoomed)
    val auto by rememberUpdatedState(autoZoom)
    val rate by rememberUpdatedState(clockRate)
    val samplesNow by rememberUpdatedState(samples)
    var touching by remember { mutableStateOf(false) }
    var zoomAtStart by remember { mutableStateOf(0f) }
    var marker by remember { mutableStateOf<IntOffset?>(null) }
    val accent = paper.accent.toArgb()

    Box(modifier = modifier.background(paper.surface2)) {
        if (!mapsOn) {
            Text(
                "Maps are switched off (Settings > Features), so there is no map picture. The clock and the cards still work.",
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                fontSize = 13.sp,
                color = paper.ink2,
            )
        } else {
            GoogleMapView(modifier = Modifier.fillMaxSize()) { map ->
                map.uiSettings.isMapToolbarEnabled = false
                map.uiSettings.isCompassEnabled = false
                map.uiSettings.isRotateGesturesEnabled = false
                map.uiSettings.isTiltGesturesEnabled = false
                camera.google = map
                // A finger on the map leaves the camera alone; when it lifts, a changed zoom is kept and a map dragged away from the dot
                // stops the following (the same rules as the other map).
                map.setOnCameraMoveStartedListener { reason ->
                    if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) {
                        touching = true
                        zoomAtStart = map.cameraPosition.zoom
                    }
                }
                map.setOnCameraIdleListener {
                    if (!touching) return@setOnCameraIdleListener
                    touching = false
                    if (kotlin.math.abs(map.cameraPosition.zoom - zoomAtStart) > 0.05) zoomedNow()
                    val here = ReplayRules.positionAt(samplesNow, clock)
                    if (here != null) {
                        val p = map.projection.toScreenLocation(LatLng(here.first, here.second))
                        val c = map.projection.toScreenLocation(map.cameraPosition.target)
                        val off = kotlin.math.hypot((p.x - c.x).toDouble(), (p.y - c.y).toDouble())
                        if (off > with(density) { 110.dp.toPx() }) pannedNow()
                    }
                }
                ready = map
            }
            val at = marker
            if (at != null) {
                val half = with(density) { 18.dp.roundToPx() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset(at.x - half, at.y - half) }
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(paper.surface.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center,
                ) { Text(icon, fontSize = 20.sp) }
            }
        }
    }

    LaunchedEffect(ready) { if (ready == null) camera.google = null }

    // Your places, as circles.
    LaunchedEffect(ready, places) {
        val map = ready ?: return@LaunchedEffect
        val drawn = ArrayList<Circle>()
        places.filter { !it.archived }.forEach { p ->
            drawn += map.addCircle(
                CircleOptions().center(LatLng(p.lat, p.lng)).radius(p.radiusM.toDouble())
                    .strokeColor(accent).strokeWidth(4f).fillColor((accent and 0x00FFFFFF) or 0x38000000),
            )
        }
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            drawn.forEach { runCatching { it.remove() } }
        }
    }
    // Show the whole day.
    LaunchedEffect(ready, fitRequest) {
        val map = ready ?: return@LaunchedEffect
        if (samples.isEmpty()) return@LaunchedEffect
        val b = LatLngBounds.Builder()
        samples.forEach { b.include(LatLng(it.lat, it.lng)) }
        runCatching { map.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), with(density) { 40.dp.roundToPx() })) }
    }
    LaunchedEffect(ready, samples) {
        val map = ready ?: return@LaunchedEffect
        val faint = TrailLines(map, (accent and 0x00FFFFFF) or 0x66000000, with(density) { 3.dp.toPx() })
        val bright = TrailLines(map, accent, with(density) { 5.dp.toPx() })
        var started = false
        var zoom = map.cameraPosition.zoom.toDouble()
        var frame = 0
        try {
            while (true) {
                val now = clock
                // Map lines are heavier to update than the other map's layers, so the trail is redrawn about five times a second; the dot every frame.
                if (frame++ % 3 == 0) {
                    faint.paint(ReplayRules.trail(samples, now))
                    bright.paint(ReplayRules.trail(samples, now, now - GOOGLE_RECENT_MS))
                }
                val here = ReplayRules.positionAt(samples, now)
                marker = here?.let { h ->
                    val p = map.projection.toScreenLocation(LatLng(h.first, h.second))
                    IntOffset(p.x, p.y)
                }
                if (here != null && following && !touching) {
                    val target = LatLng(here.first, here.second)
                    if (auto) {
                        val widthDp = context.resources.displayMetrics.let { it.widthPixels / it.density }.toDouble()
                        val wanted = ReplayRules.zoomForWidth(ReplayRules.viewWidthM(samples, now, rate), widthDp, here.first) + ZOOM_SHIFT
                        zoom = if (!started) wanted else ReplayRules.easeZoom(zoom, wanted)
                        map.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(target).zoom(zoom.toFloat()).build()))
                    } else {
                        zoom = map.cameraPosition.zoom.toDouble()
                        map.moveCamera(CameraUpdateFactory.newLatLng(target))
                    }
                    started = true
                } else {
                    zoom = map.cameraPosition.zoom.toDouble()
                }
                kotlinx.coroutines.delay(66)
            }
        } finally {
            runCatching { faint.paint(emptyList()); bright.paint(emptyList()) }
        }
    }
}

private const val GOOGLE_RECENT_MS = 15 * 60_000L
