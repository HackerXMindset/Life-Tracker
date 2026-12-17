package com.lifetracker.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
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
    flyover: Boolean = false,
    overlayPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp),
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
    // Flyover look (the 3D button): dark map or satellite, tilted camera that turns the way you were going, orange path, big distance, speed graph.
    var satellite by remember { mutableStateOf(com.lifetracker.app.data.MapProvider.flyoverSatellite(context)) }
    val fly = remember { FlyState() }
    var distanceM by remember { mutableStateOf(0.0) }
    var progress by remember { mutableStateOf(0f) }
    var speedKmh by remember { mutableStateOf(0.0) }
    val cumulative = remember(samples) { ReplayRules.cumulative(samples) }
    val profile = remember(samples) { speedProfile(samples) }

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
                // The flyover camera is the dot's: a finger can turn, tilt and zoom it but not drag it away (Follow would switch off by accident).
                map.uiSettings.isScrollGesturesEnabled = !flyover
                map.uiSettings.isRotateGesturesEnabled = flyover
                map.uiSettings.isTiltGesturesEnabled = flyover
                if (flyover) map.isBuildingsEnabled = true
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
                    if (flyover) {
                        // A turned or tilted map stays that way: remember how far from the way you were going, and the angle.
                        fly.tilt = map.cameraPosition.tilt.coerceIn(0f, 80f)
                        fly.bearingOffset += ((map.cameraPosition.bearing - fly.setBearing + 540f) % 360f) - 180f
                    }
                    if (kotlin.math.abs(map.cameraPosition.zoom - zoomAtStart) > 0.05) zoomedNow()
                    val here = ReplayRules.positionAt(samplesNow, clock)
                    // (The flyover cannot be dragged; turning it moves the middle a little, which the next frame puts back.)
                    if (here != null && !flyover) {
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
            if (flyover) {
                Box(modifier = Modifier.fillMaxSize().padding(overlayPadding)) {
                    FlyoverOverlay(
                        distanceM = distanceM,
                        progress = progress,
                        speedKmh = speedKmh,
                        profile = profile,
                        satellite = satellite,
                        onSatellite = { satellite = !satellite; com.lifetracker.app.data.MapProvider.setFlyoverSatellite(context, satellite) },
                    )
                }
            }
        }
    }

    // Dark map or satellite (flyover only; the flat replay keeps the satellite view).
    LaunchedEffect(ready, satellite) {
        val map = ready ?: return@LaunchedEffect
        if (!flyover) return@LaunchedEffect
        if (satellite) {
            map.setMapStyle(null)
            map.mapType = GoogleMap.MAP_TYPE_HYBRID
        } else {
            map.mapType = GoogleMap.MAP_TYPE_NORMAL
            map.setMapStyle(MapStyleOptions(FLYOVER_STYLE))
        }
    }
    // Start, every kilometre and the end, as pins; a kilometre pin appears when you get there.
    LaunchedEffect(ready, samples) {
        val map = ready ?: return@LaunchedEffect
        if (!flyover || samples.size < 2) return@LaunchedEffect
        fly.pins = flyoverPins(map, samples, cumulative, density.density)
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            fly.pins.forEach { runCatching { it.marker.remove() } }
            fly.pins = emptyList()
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
        if (flyover) {
            fly.bearingOffset = 0f
            fly.padded = false
            map.setPadding(0, 0, 0, 0)
        }
        runCatching { map.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), with(density) { 40.dp.roundToPx() })) }
        if (flyover) {
            map.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(map.cameraPosition).tilt(0f).bearing(0f).build()))
        }
    }
    LaunchedEffect(ready, samples) {
        val map = ready ?: return@LaunchedEffect
        val faint = TrailLines(map, (accent and 0x00FFFFFF) or 0x66000000, with(density) { 3.dp.toPx() })
        val bright = TrailLines(map, if (flyover) FLYOVER_LINE else accent, with(density) { if (flyover) 6.dp.toPx() else 5.dp.toPx() })
        val first = samples.firstOrNull()?.ms ?: 0L
        val span = ((samples.lastOrNull()?.ms ?: 0L) - first).coerceAtLeast(1L)
        var headingNow = 0.0
        var started = false
        var zoom = map.cameraPosition.zoom.toDouble()
        var frame = 0
        try {
            while (true) {
                val now = clock
                // Map lines are heavier to update than the other map's layers, so the trail is redrawn about five times a second; the dot every frame.
                if (frame++ % 3 == 0) {
                    if (flyover) {
                        // The whole path so far in one bright orange line, like the phone's own replay.
                        bright.paint(ReplayRules.trail(samples, now))
                        distanceM = ReplayRules.distanceAt(samples, cumulative, now)
                        progress = ((now - first).toFloat() / span).coerceIn(0f, 1f)
                        speedKmh = ReplayRules.groundSpeedMs(samples, now) * 3.6
                        fly.pins.forEach { it.marker.isVisible = it.atM <= distanceM }
                    } else {
                        faint.paint(ReplayRules.trail(samples, now))
                        bright.paint(ReplayRules.trail(samples, now, now - GOOGLE_RECENT_MS))
                    }
                }
                val here = ReplayRules.positionAt(samples, now)
                marker = here?.let { h ->
                    val p = map.projection.toScreenLocation(LatLng(h.first, h.second))
                    IntOffset(p.x, p.y)
                }
                if (here != null && following && !touching && flyover) {
                    val target = LatLng(here.first, here.second)
                    if (!fly.padded) {
                        // The dot sits a little above the middle (about 40% down, like the phone replay) with its path coming up from below.
                        map.setPadding(0, 0, 0, (context.resources.displayMetrics.heightPixels * 0.20f).toInt())
                        fly.padded = true
                    }
                    // Which way you are heading: from a little behind the dot to a little ahead of it.
                    val reach = (3000.0 * rate).toLong().coerceIn(5_000L, 600_000L)
                    val behind = ReplayRules.positionAt(samples, now - reach) ?: here
                    val ahead = ReplayRules.positionAt(samples, now + reach) ?: here
                    if (metresBetween(behind, ahead) > 8.0) {
                        val wanted = bearingDeg(behind, ahead)
                        headingNow = if (!started) wanted else turnTowards(headingNow, wanted, 0.05)
                    }
                    if (auto) {
                        val widthDp = context.resources.displayMetrics.let { it.widthPixels / it.density }.toDouble()
                        val wanted = ReplayRules.zoomForWidth(ReplayRules.viewWidthM(samples, now, rate), widthDp, here.first) + ZOOM_SHIFT + 0.6
                        zoom = if (!started) wanted else ReplayRules.easeZoom(zoom, wanted)
                    } else {
                        zoom = map.cameraPosition.zoom.toDouble()
                    }
                    fly.setBearing = ((headingNow + fly.bearingOffset + 720.0) % 360.0).toFloat()
                    map.moveCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder().target(target).zoom(zoom.toFloat()).tilt(fly.tilt).bearing(fly.setBearing).build(),
                        ),
                    )
                    started = true
                } else if (here != null && following && !touching) {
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
            if (flyover) runCatching { map.setPadding(0, 0, 0, 0) }
        }
    }
}

private const val GOOGLE_RECENT_MS = 15 * 60_000L

private const val FLYOVER_LINE = 0xFFFF7A1A.toInt()

/** What the flyover keeps between frames: the angle a finger left, the bearing last set, whether the dot-low padding is on, the distance pins. */
private class FlyState {
    var tilt = 55f
    var bearingOffset = 0f
    var setBearing = 0f
    var padded = false
    var pins: List<FlyPin> = emptyList()
}

private class FlyPin(val marker: Marker, val atM: Double)

/** Start (green), every kilometre (blue, numbered; fewer on very long days) and end (orange) pins. Kilometre pins and the end stay hidden until reached. */
private fun flyoverPins(map: GoogleMap, samples: List<ReplayRules.Sample>, cum: DoubleArray, density: Float): List<FlyPin> {
    val out = ArrayList<FlyPin>()
    fun add(lat: Double, lng: Double, label: String, fill: Int, atM: Double, visible: Boolean) {
        val m = map.addMarker(
            MarkerOptions().position(LatLng(lat, lng)).icon(BitmapDescriptorFactory.fromBitmap(pinBitmap(label, fill, density)))
                .anchor(0.5f, 0.5f).zIndex(3f).visible(visible),
        ) ?: return
        out += FlyPin(m, atM)
    }
    add(samples.first().lat, samples.first().lng, "S", 0xFF2EBD59.toInt(), 0.0, true)
    val total = cum.last()
    val step = kotlin.math.max(1, kotlin.math.ceil(total / 1000.0 / 40.0).toInt())
    var next = step
    for (i in 1 until samples.size) {
        while (cum[i] >= next * 1000.0 && next * 1000.0 <= total) {
            add(samples[i].lat, samples[i].lng, next.toString(), 0xFF3B82F6.toInt(), next * 1000.0, false)
            next += step
        }
    }
    add(samples.last().lat, samples.last().lng, "E", FLYOVER_LINE, total, false)
    return out
}

/** A round pin picture: [label] on a [fill] disc with a white ring. */
private fun pinBitmap(label: String, fill: Int, density: Float): android.graphics.Bitmap {
    val r = 11f * density
    val ring = 2f * density
    val size = kotlin.math.ceil((r + ring) * 2f).toInt()
    val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    c.drawCircle(size / 2f, size / 2f, r + ring, paint)
    paint.color = fill
    c.drawCircle(size / 2f, size / 2f, r, paint)
    paint.color = android.graphics.Color.WHITE
    paint.textAlign = android.graphics.Paint.Align.CENTER
    paint.isFakeBoldText = true
    paint.textSize = (if (label.length > 1) 10f else 12f) * density
    c.drawText(label, size / 2f, size / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
    return bmp
}

/** How fast you went across the day, in about a hundred steps, for the graph (metres per second; gaps count as standing still). */
private fun speedProfile(samples: List<ReplayRules.Sample>): List<Float> {
    if (samples.size < 2) return List(2) { 0f }
    val from = samples.first().ms
    val span = (samples.last().ms - from).coerceAtLeast(1L)
    return List(100) { i -> ReplayRules.groundSpeedMs(samples, from + span * i / 99).toFloat() }
}

@Composable
private fun BoxScope.FlyoverOverlay(
    distanceM: Double,
    progress: Float,
    speedKmh: Double,
    profile: List<Float>,
    satellite: Boolean,
    onSatellite: () -> Unit,
) {
    Text(
        if (satellite) "dark map" else "satellite",
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(10.dp)
            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .clickable { onSatellite() }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        fontSize = 12.sp,
        color = Color.White,
    )
    // Speed, in a small glass badge above the graph on the right (like the phone replay's heart-rate and steps badges).
    Row(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 14.dp, bottom = 62.dp)
            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(String.format(java.util.Locale.US, "%.0f", speedKmh), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(" km/h", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 2.dp))
    }
    Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                String.format(java.util.Locale.US, "%.2f", distanceM / 1000.0),
                style = TextStyle(
                    fontSize = 44.sp, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = Color.White,
                    shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 8f),
                ),
            )
            Text(
                " km",
                modifier = Modifier.padding(bottom = 7.dp),
                style = TextStyle(
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = Color.White,
                    shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 8f),
                ),
            )
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(40.dp).padding(top = 4.dp)) {
            val w = size.width
            val h = size.height
            val top = profile.maxOrNull()?.coerceAtLeast(0.5f) ?: 1f
            val path = Path()
            path.moveTo(0f, h)
            profile.forEachIndexed { i, v -> path.lineTo(w * i / (profile.size - 1), h - h * 0.9f * (v / top)) }
            path.lineTo(w, h)
            path.close()
            drawPath(path, Color.White.copy(alpha = 0.22f))
            val x = w * progress
            clipRect(right = x) { drawPath(path, Color(FLYOVER_LINE).copy(alpha = 0.9f)) }
            drawLine(Color.White, Offset(x, 0f), Offset(x, h), 3f)
            drawCircle(Color.White, 6.dp.toPx(), Offset(x, h * 0.5f))
        }
    }
}

/** A dark blue Google map style (roads in lighter blue, buildings a little lighter than the ground), close to the phone's own replay. */
internal const val FLYOVER_STYLE = """[
{"elementType":"geometry","stylers":[{"color":"#0f1b33"}]},
{"elementType":"labels.text.fill","stylers":[{"color":"#7f93b8"}]},
{"elementType":"labels.text.stroke","stylers":[{"color":"#0b1426"}]},
{"featureType":"administrative","elementType":"geometry","stylers":[{"visibility":"off"}]},
{"featureType":"poi","stylers":[{"visibility":"off"}]},
{"featureType":"poi.park","elementType":"geometry","stylers":[{"visibility":"on"},{"color":"#12263f"}]},
{"featureType":"transit","stylers":[{"visibility":"off"}]},
{"featureType":"road","elementType":"geometry","stylers":[{"color":"#1f3d6b"}]},
{"featureType":"road.arterial","elementType":"geometry","stylers":[{"color":"#27497a"}]},
{"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#2f5a94"}]},
{"featureType":"road","elementType":"labels.icon","stylers":[{"visibility":"off"}]},
{"featureType":"landscape.man_made","elementType":"geometry","stylers":[{"color":"#1a315a"}]},
{"featureType":"water","elementType":"geometry","stylers":[{"color":"#06101f"}]}
]"""
