package com.lifetracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.maps3d.GoogleMap3D
import com.google.android.gms.maps3d.Map3DInitConfig
import com.google.android.gms.maps3d.Map3DView
import com.google.android.gms.maps3d.OnMap3DViewReadyCallback
import com.google.android.gms.maps3d.model.AltitudeMode
import com.google.android.gms.maps3d.model.Map3DMode
import com.google.android.gms.maps3d.model.Polyline
import com.google.android.gms.maps3d.model.camera
import com.google.android.gms.maps3d.model.latLngAltitude
import com.google.android.gms.maps3d.model.markerOptions
import com.google.android.gms.maps3d.model.polylineOptions
import com.lifetracker.app.data.PlaceEntity
import com.lifetracker.app.data.ReplayRules
import com.lifetracker.app.ui.theme.LocalPaper
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/** What the 3D camera is doing right now. Plain numbers so the frame loop and the touch code share them. */
private class Cam3d {
    var heading = 0.0
    var tilt = 62.0
    var range = 1500.0
    /** What we last asked the map for, to tell our own moves from the finger's. */
    var setHeading = 0.0
    var setTilt = 62.0
    var setRange = 1500.0
    /** How far the heading the finger chose is from the way you were going (kept when following again). */
    var headingOffset = 0.0
}

internal fun bearingDeg(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val p1 = Math.toRadians(a.first)
    val p2 = Math.toRadians(b.first)
    val dl = Math.toRadians(b.second - a.second)
    val y = sin(dl) * cos(p2)
    val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
    return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
}

internal fun metresBetween(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val dLat = (b.first - a.first) * 111_320.0
    val dLng = (b.second - a.second) * 111_320.0 * cos(Math.toRadians((a.first + b.first) / 2))
    return hypot(dLat, dLng)
}

/** [current] turned towards [target] by [k] of the way, the short way round. */
internal fun turnTowards(current: Double, target: Double, k: Double): Double {
    var d = (target - current) % 360.0
    if (d > 180.0) d -= 360.0
    if (d < -180.0) d += 360.0
    return (current + d * k + 360.0) % 360.0
}

/** The path so far, as map lines laid on the ground. A line is replaced by adding it again under the same id. */
private class Trail3d(private val map: GoogleMap3D, private val prefix: String, private val color: Int, private val width: Double, private val z: Int) {
    private val lines = ArrayList<Polyline>()
    fun paint(parts: List<List<Pair<Double, Double>>>) {
        val usable = parts.filter { it.size >= 2 }
        usable.forEachIndexed { i, part ->
            // Very long stretches are thinned out: the line stays the same shape and the map has less to draw.
            val step = (part.size / 1200).coerceAtLeast(1)
            val pts = part.filterIndexed { n, _ -> n % step == 0 || n == part.lastIndex }.map { p ->
                latLngAltitude {
                    latitude = p.first
                    longitude = p.second
                    altitude = 0.0
                }
            }
            val line = map.addPolyline(
                polylineOptions {
                    id = "$prefix$i"
                    path = pts
                    strokeColor = color
                    strokeWidth = width
                    altitudeMode = AltitudeMode.CLAMP_TO_GROUND
                    zIndex = z
                    drawsOccludedSegments = true
                },
            )
            if (i < lines.size) lines[i] = line else lines += line
        }
        while (lines.size > usable.size) lines.removeAt(lines.size - 1).remove()
    }
}

/**
 * The replay on Google's 3D terrain (the look of Strava's Flyover): a tilted camera that follows the dot and turns the way you were
 * going, the path drawn on the ground, and speed and distance on top. A finger changes the angle and the distance (kept when it lifts);
 * dragging the map away from the dot stops following. A prototype: your places are not drawn here yet.
 */
@Composable
internal fun Google3dReplayMap(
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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val paper = LocalPaper.current
    var ready by remember { mutableStateOf<GoogleMap3D?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var touching by remember { mutableStateOf(false) }
    val clock by rememberUpdatedState(clockMs)
    val following by rememberUpdatedState(follow)
    val auto by rememberUpdatedState(autoZoom)
    val rate by rememberUpdatedState(clockRate)
    val pannedNow by rememberUpdatedState(onUserPanned)
    val zoomedNow by rememberUpdatedState(onUserZoomed)
    val samplesNow by rememberUpdatedState(samples)
    val cam = remember { Cam3d() }
    val cum = remember(samples) { ReplayRules.cumulative(samples) }
    var speedKmh by remember { mutableStateOf(0.0) }
    var distanceM by remember { mutableStateOf(0.0) }
    val accent = paper.accent.toArgb()

    val view = remember {
        val first = samples.firstOrNull()
        val options = Map3DInitConfig.create(
            centerLat = first?.lat ?: 0.0,
            centerLng = first?.lng ?: 0.0,
            centerAlt = 0.0,
            heading = 0.0,
            tilt = cam.tilt,
            roll = 0.0,
            range = cam.range,
            minAltitude = 0.0,
            maxAltitude = 1_000_000.0,
            minHeading = 0.0,
            maxHeading = 360.0,
            minTilt = 0.0,
            maxTilt = 90.0,
            bounds = null,
            mapMode = Map3DMode.HYBRID,
            mapId = null,
            language = Locale.getDefault().language,
            region = Locale.getDefault().country,
        )
        Map3DView(context, options).apply {
            getMap3DViewAsync(
                object : OnMap3DViewReadyCallback {
                    override fun onMap3DViewReady(googleMap3D: GoogleMap3D) {
                        googleMap3D.setMapMode(Map3DMode.HYBRID)
                        // The map says once, for the whole life of the app, that it is ready; on a re-used map that has already happened.
                        googleMap3D.setOnMapReadyListener {
                            googleMap3D.setOnMapReadyListener(null)
                            ready = googleMap3D
                        }
                        postDelayed({ if (ready == null) ready = googleMap3D }, 300L)
                    }

                    override fun onError(error: Exception) {
                        failed = error.message ?: error.javaClass.simpleName
                    }
                },
            )
        }
    }

    DisposableEffect(lifecycle, view) {
        var destroyed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> view.onCreate(null)
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_DESTROY -> {
                    destroyed = true
                    view.onDestroy()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (!destroyed) {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) runCatching { view.onPause() }
                runCatching { view.onDestroy() }
            }
        }
    }

    // The + and - buttons: stand nearer or further from the dot.
    DisposableEffect(camera) {
        camera.zoom3d = { by -> cam.range = (cam.range * 2.0.pow(-by)).coerceIn(100.0, 60_000.0) }
        onDispose { camera.zoom3d = null }
    }

    Box(
        modifier = modifier
            .background(paper.surface2)
            .pointerInput(Unit) {
                // Watches the finger without taking it from the map: while it is down the camera is the finger's.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touching = true
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                    touching = false
                    val map = ready ?: return@awaitEachGesture
                    // When the finger lifts: take the angle and distance it left, and see whether the map was dragged away from the dot.
                    val now = map.getCamera() ?: return@awaitEachGesture
                    val heading = now.heading ?: cam.setHeading
                    val tilt = now.tilt ?: cam.setTilt
                    val range = now.range ?: cam.setRange
                    cam.headingOffset += ((heading - cam.setHeading + 540.0) % 360.0) - 180.0
                    cam.tilt = tilt.coerceIn(5.0, 85.0)
                    if (abs(range - cam.setRange) > cam.setRange * 0.03) {
                        cam.range = range.coerceIn(100.0, 60_000.0)
                        zoomedNow()
                    }
                    val here = ReplayRules.positionAt(samplesNow, clock)
                    if (here != null && metresBetween(here, now.center.latitude to now.center.longitude) > cam.range * 0.35) pannedNow()
                }
            },
    ) {
        val message = failed
        if (message != null) {
            Text(
                "The 3D map could not start: $message. Check that \"Maps 3D SDK for Android\" is enabled for the Google key, then try again.",
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                fontSize = 13.sp,
                color = paper.ink2,
            )
        } else {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            // Speed and distance, large, like Strava's.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Stat3d("Speed", String.format(Locale.US, "%.1f", speedKmh), "km/h")
                Stat3d("Distance", String.format(Locale.US, "%.2f", distanceM / 1000.0), "km")
            }
            if (ready == null) {
                Text("Loading the 3D map...", modifier = Modifier.align(Alignment.Center), fontSize = 13.sp, color = Color.White)
            }
        }
    }

    // Show the whole day: stand back above the middle of the route.
    LaunchedEffect(ready, fitRequest) {
        val map = ready ?: return@LaunchedEffect
        if (samples.isEmpty()) return@LaunchedEffect
        val lat = (samples.minOf { it.lat } + samples.maxOf { it.lat }) / 2
        val lng = (samples.minOf { it.lng } + samples.maxOf { it.lng }) / 2
        val span = metresBetween(samples.minOf { it.lat } to samples.minOf { it.lng }, samples.maxOf { it.lat } to samples.maxOf { it.lng })
        cam.range = (span * 1.6).coerceIn(600.0, 60_000.0)
        cam.tilt = 40.0
        cam.headingOffset = 0.0
        cam.heading = 0.0
        applyCamera(map, cam, lat, lng, 0.0)
    }

    LaunchedEffect(ready, samples) {
        val map = ready ?: return@LaunchedEffect
        val faint = Trail3d(map, "replay-trail-", (accent and 0x00FFFFFF) or 0xAA000000.toInt(), 8.0, 1)
        val bright = Trail3d(map, "replay-recent-", accent, 12.0, 2)
        var frame = 0
        var started = false
        var shownRange = cam.range
        var headingNow = cam.heading
        while (true) {
            val now = clock
            val here = ReplayRules.positionAt(samples, now)
            // The line is redrawn about three times a second (it is the heavy part); the dot and the camera every frame.
            if (frame % 6 == 0) {
                faint.paint(ReplayRules.trail(samples, now))
                bright.paint(ReplayRules.trail(samples, now, now - RECENT_3D_MS))
            }
            if (frame % 3 == 0) {
                speedKmh = ReplayRules.groundSpeedMs(samples, now) * 3.6
                distanceM = ReplayRules.distanceAt(samples, cum, now)
            }
            frame++
            if (here != null) {
                map.addMarker(
                    markerOptions {
                        id = "replay-dot"
                        position = latLngAltitude {
                            latitude = here.first
                            longitude = here.second
                            altitude = 0.0
                        }
                        altitudeMode = AltitudeMode.CLAMP_TO_GROUND
                        label = icon
                        zIndex = 10
                        isDrawnWhenOccluded = true
                        isSizePreserved = true
                    },
                )
            }
            if (here != null && following && !touching) {
                // Which way you are heading: from a little behind the dot to a little ahead of it.
                val reach = (3000.0 * rate).toLong().coerceIn(5_000L, 600_000L)
                val behind = ReplayRules.positionAt(samples, now - reach) ?: here
                val ahead = ReplayRules.positionAt(samples, now + reach) ?: here
                if (metresBetween(behind, ahead) > 8.0) {
                    val wanted = bearingDeg(behind, ahead)
                    headingNow = if (!started) wanted else turnTowards(headingNow, wanted, 0.05)
                }
                if (auto) {
                    // As wide a stretch of ground as the dot passes in a few real seconds (a camera this far away sees about half its distance across).
                    val wanted = (ReplayRules.viewWidthM(samples, now, rate) * 1.8).coerceIn(250.0, 40_000.0)
                    cam.range = if (!started) wanted else exp(ln(cam.range) + (ln(wanted) - ln(cam.range)) * 0.1)
                }
                shownRange = cam.range
                cam.heading = (headingNow + cam.headingOffset + 720.0) % 360.0
                applyCamera(map, cam, here.first, here.second, 0.0)
                started = true
            }
            kotlinx.coroutines.delay(66)
        }
    }
}

private const val RECENT_3D_MS = 15 * 60_000L

/** Puts the camera [cam.range] metres from the point on the ground at ([lat], [lng]), and remembers what was asked. */
private fun applyCamera(map: GoogleMap3D, cam: Cam3d, lat: Double, lng: Double, altitude: Double) {
    cam.setHeading = cam.heading
    cam.setTilt = cam.tilt
    cam.setRange = cam.range
    map.setCamera(
        camera {
            center = latLngAltitude {
                latitude = lat
                longitude = lng
                this.altitude = altitude
            }
            heading = cam.heading
            tilt = cam.tilt.coerceIn(0.0, 85.0)
            range = cam.range.coerceIn(100.0, 60_000.0)
            roll = 0.0
            altitudeMode = AltitudeMode.RELATIVE_TO_GROUND
        },
    )
}

@Composable
internal fun Stat3d(label: String, value: String, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(unit, fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
    }
}
