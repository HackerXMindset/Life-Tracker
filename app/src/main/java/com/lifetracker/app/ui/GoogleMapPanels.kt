package com.lifetracker.app.ui

import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.LocationSource
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolygonOptions
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.maps.model.RoundCap
import com.lifetracker.app.data.MapAreaEntity
import com.lifetracker.app.data.PathFrame
import com.lifetracker.app.data.PathSpeeds
import com.lifetracker.app.data.PlaceEntity
import com.lifetracker.app.data.RawFixEntity
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.Wobble
import kotlinx.coroutines.awaitCancellation

private fun opaque(rgb: Int): Int = 0xFF000000.toInt() or (rgb and 0xFFFFFF)
private fun withAlpha(argb: Int, alpha: Int): Int = (alpha shl 24) or (argb and 0xFFFFFF)

private fun GoogleMap.quiet() {
    uiSettings.isMapToolbarEnabled = false
    uiSettings.isCompassEnabled = false
    uiSettings.isRotateGesturesEnabled = false
    uiSettings.isTiltGesturesEnabled = false
}

/** Runs [draw] (which adds things to the map and returns how to take them off again) and takes them off when the effect restarts or leaves. */
private suspend fun keepDrawn(draw: () -> List<() -> Unit>) {
    val undo = draw()
    try {
        awaitCancellation()
    } finally {
        undo.forEach { runCatching { it() } }
    }
}

/** Distance in pixels from the point (px, py) to the segment a-b. */
private fun segmentDistance(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
    val dx = bx - ax
    val dy = by - ay
    val len2 = dx * dx + dy * dy
    val t = if (len2 < 1e-9) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
    return Math.hypot(px - (ax + t * dx), py - (ay + t * dy))
}

/** The live map on Google's satellite view: your position (from our own readings, no second GPS request), today's path, places and offline areas. */
@Composable
internal fun GoogleLiveMap(
    fix: RawFixEntity?,
    moving: Boolean,
    path: List<Pair<Double, Double>>,
    places: List<PlaceEntity>,
    areas: List<MapAreaEntity>,
    centreRequest: Int,
    onFollowing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val paper = LocalPaper.current
    val density = LocalDensity.current.density
    var ready by remember { mutableStateOf<GoogleMap?>(null) }
    var following by remember { mutableStateOf(true) }
    val followNow by rememberUpdatedState(onFollowing)
    val source = remember {
        object : LocationSource {
            var listener: LocationSource.OnLocationChangedListener? = null
            var last: Location? = null
            override fun activate(l: LocationSource.OnLocationChangedListener) {
                listener = l
                last?.let { l.onLocationChanged(it) }
            }
            override fun deactivate() { listener = null }
        }
    }
    val accent = paper.accent.toArgb()
    val quiet = paper.ink2.toArgb()

    Box(modifier = modifier.background(paper.surface2)) {
        GoogleMapView(modifier = Modifier.fillMaxSize()) { map ->
            map.quiet()
            map.uiSettings.isMyLocationButtonEnabled = false
            map.setLocationSource(source)
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED ||
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) runCatching { map.isMyLocationEnabled = true }
            // Moving the map yourself stops the following (the button on the screen starts it again).
            map.setOnCameraMoveStartedListener { reason ->
                if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE && following) {
                    following = false
                    followNow(false)
                }
            }
            followNow(true)
            ready = map
        }
    }

    LaunchedEffect(ready, path) {
        val map = ready ?: return@LaunchedEffect
        keepDrawn {
            if (path.size < 2) emptyList() else {
                val line = map.addPolyline(
                    PolylineOptions().addAll(path.map { LatLng(it.first, it.second) }).color(withAlpha(accent, 0xD9))
                        .width(4f * density).startCap(RoundCap()).endCap(RoundCap()).zIndex(2f),
                )
                listOf({ line.remove() })
            }
        }
    }
    LaunchedEffect(ready, places) {
        val map = ready ?: return@LaunchedEffect
        keepDrawn {
            places.filter { !it.archived }.map { p ->
                val c = map.addCircle(
                    CircleOptions().center(LatLng(p.lat, p.lng)).radius(p.radiusM.toDouble())
                        .strokeColor(accent).strokeWidth(2f * density).fillColor(withAlpha(accent, 0x38)),
                )
                ({ c.remove() })
            }
        }
    }
    LaunchedEffect(ready, areas) {
        val map = ready ?: return@LaunchedEffect
        keepDrawn {
            areas.filter { it.state != "removed" }.map { a ->
                val poly = map.addPolygon(
                    PolygonOptions().add(LatLng(a.south, a.west), LatLng(a.south, a.east), LatLng(a.north, a.east), LatLng(a.north, a.west))
                        .strokeColor(quiet).strokeWidth(1.5f * density).strokePattern(listOf(Dash(12f), Gap(8f))).fillColor(withAlpha(quiet, 0x10)),
                )
                ({ poly.remove() })
            }
        }
    }
    LaunchedEffect(ready, fix?.ms, moving) {
        val map = ready ?: return@LaunchedEffect
        val f = fix ?: return@LaunchedEffect
        val loc = Location("fused").apply {
            latitude = f.lat
            longitude = f.lng
            accuracy = f.acc
            time = f.ms
            if (f.speed >= 0f) speed = f.speed
            if (f.bearing >= 0f) bearing = f.bearing
        }
        val first = source.last == null
        source.last = loc
        source.listener?.onLocationChanged(loc)
        if (following) {
            val at = LatLng(f.lat, f.lng)
            if (first) map.moveCamera(CameraUpdateFactory.newLatLngZoom(at, 17f)) else map.animateCamera(CameraUpdateFactory.newLatLng(at))
        }
    }
    LaunchedEffect(ready, centreRequest) {
        val map = ready ?: return@LaunchedEffect
        if (centreRequest == 0) return@LaunchedEffect
        following = true
        followNow(true)
        source.last?.let { map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 17f)) }
    }
}

/** Many trips on Google's satellite view, each in its own colour; the picked one thick and on top with a start and an end dot. */
@Composable
internal fun GoogleTripsMap(
    lines: List<TripLine>,
    selectedId: String?,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 420.dp,
) {
    val paper = LocalPaper.current
    val density = LocalDensity.current.density
    var ready by remember { mutableStateOf<GoogleMap?>(null) }
    val pickNow by rememberUpdatedState(onPick)
    val linesNow by rememberUpdatedState(lines)
    val shape = Wobble.Card
    val startDot = remember(paper.accent) { dotBitmap(paper.accent.toArgb(), android.graphics.Color.WHITE, 6f, density) }
    val endDot = remember(paper.bad) { dotBitmap(paper.bad.toArgb(), android.graphics.Color.WHITE, 6f, density) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(height).clip(shape).background(paper.surface2, shape).border(1.25.dp, paper.line, shape),
        ) {
            GoogleMapView(modifier = Modifier.fillMaxWidth().height(height)) { map ->
                map.quiet()
                // A tap picks the trip whose path passes within about 22 dp of the finger.
                map.setOnMapClickListener { tap ->
                    val at = map.projection.toScreenLocation(tap)
                    var best: String? = null
                    var bestD = 22.0 * density
                    linesNow.forEach { l ->
                        var prev: android.graphics.Point? = null
                        l.path.forEach { (la, ln) ->
                            val s = map.projection.toScreenLocation(LatLng(la, ln))
                            val p = prev
                            if (p != null) {
                                val d = segmentDistance(at.x.toDouble(), at.y.toDouble(), p.x.toDouble(), p.y.toDouble(), s.x.toDouble(), s.y.toDouble())
                                if (d < bestD) { bestD = d; best = l.id }
                            }
                            prev = s
                        }
                    }
                    pickNow(best)
                }
                ready = map
            }
        }
    }

    LaunchedEffect(ready, lines, selectedId) {
        val map = ready ?: return@LaunchedEffect
        keepDrawn {
            val undo = ArrayList<() -> Unit>()
            // The picked trip goes last (and has the higher z) so it is on top.
            (lines.filter { it.id != selectedId } + lines.filter { it.id == selectedId }).forEach { l ->
                if (l.path.size < 2) return@forEach
                val picked = l.id == selectedId
                val alpha = if (selectedId == null || picked) 0xF2 else 0x73
                val line = map.addPolyline(
                    PolylineOptions().addAll(l.path.map { LatLng(it.first, it.second) }).color(withAlpha(opaque(l.color), alpha))
                        .width((if (picked) 7f else 4f) * density).startCap(RoundCap()).endCap(RoundCap()).zIndex(if (picked) 3f else 2f),
                )
                undo += { line.remove() }
            }
            lines.firstOrNull { it.id == selectedId && it.path.size >= 2 }?.let { l ->
                val a = l.path.first()
                val b = l.path.last()
                val m1 = map.addMarker(MarkerOptions().position(LatLng(a.first, a.second)).anchor(0.5f, 0.5f).icon(BitmapDescriptorFactory.fromBitmap(startDot)).zIndex(4f))
                val m2 = map.addMarker(MarkerOptions().position(LatLng(b.first, b.second)).anchor(0.5f, 0.5f).icon(BitmapDescriptorFactory.fromBitmap(endDot)).zIndex(4f))
                undo += { m1?.remove() }
                undo += { m2?.remove() }
            }
            undo
        }
    }
    LaunchedEffect(ready, lines.map { it.id }) {
        val map = ready ?: return@LaunchedEffect
        val all = lines.flatMap { l -> l.path.map { LatLng(it.first, it.second) } }
        if (all.isEmpty()) return@LaunchedEffect
        val spread = all.maxOf { it.latitude } - all.minOf { it.latitude } + all.maxOf { it.longitude } - all.minOf { it.longitude }
        if (all.size < 2 || spread < 1e-6) map.moveCamera(CameraUpdateFactory.newLatLngZoom(all.first(), 16f))
        else map.fitBounds(LatLngBounds.Builder().apply { all.forEach { include(it) } }.build(), (36 * density).toInt())
    }
}

/** The map of a path or a place on Google's satellite view: path coloured by speed, the picked reading, noted readings, a place's shape and single spots. */
@Composable
internal fun GoogleMapPanel(
    path: List<Pair<Double, Double>>,
    description: String,
    modifier: Modifier,
    height: Dp,
    times: List<Long>,
    selected: Int,
    marked: Set<Int>,
    circle: PathFrame.Circle?,
    spots: List<Pair<Double, Double>>,
    onPick: ((Int) -> Unit)?,
) {
    val paper = LocalPaper.current
    val density = LocalDensity.current.density
    var ready by remember { mutableStateOf<GoogleMap?>(null) }
    var fitted by remember { mutableStateOf(false) }
    val pathNow by rememberUpdatedState(path)
    val pickNow by rememberUpdatedState(onPick)
    val shape = Wobble.Card

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(height).clip(shape).background(paper.surface2, shape).border(1.25.dp, paper.line, shape),
        ) {
            GoogleMapView(modifier = Modifier.fillMaxWidth().height(height)) { map ->
                map.quiet()
                // A tap picks the reading nearest to the finger (within about 48 dp).
                fun pickNear(tap: LatLng) {
                    val pick = pickNow ?: return
                    val p = pathNow
                    if (p.isEmpty()) return
                    val at = map.projection.toScreenLocation(tap)
                    var best = -1
                    var bestD = Double.MAX_VALUE
                    p.forEachIndexed { i, (la, ln) ->
                        val s = map.projection.toScreenLocation(LatLng(la, ln))
                        val d = Math.hypot((s.x - at.x).toDouble(), (s.y - at.y).toDouble())
                        if (d < bestD) { bestD = d; best = i }
                    }
                    if (best >= 0 && bestD <= 48.0 * density) pick(best)
                }
                map.setOnMapClickListener { pickNear(it) }
                map.setOnMarkerClickListener { pickNear(it.position); true }
                ready = map
            }
        }
        if (times.isNotEmpty() && path.size >= 2) SpeedLegend()
    }

    LaunchedEffect(ready, path, times, circle) {
        val map = ready ?: return@LaunchedEffect
        keepDrawn {
            val undo = ArrayList<() -> Unit>()
            if (circle != null) {
                val soft = withAlpha(paper.accentSoft.toArgb(), 0x73)
                val accent = paper.accent.toArgb()
                if (circle.corners.size >= 3) {
                    val poly = map.addPolygon(
                        PolygonOptions().addAll(circle.corners.map { LatLng(it.first, it.second) }).strokeColor(accent).strokeWidth(2f * density).fillColor(soft),
                    )
                    undo += { poly.remove() }
                } else {
                    val c = map.addCircle(CircleOptions().center(LatLng(circle.lat, circle.lng)).radius(circle.radiusM).strokeColor(accent).strokeWidth(2f * density).fillColor(soft))
                    undo += { c.remove() }
                }
            }
            if (path.size >= 2) {
                fun line(points: List<LatLng>, rgb: Int) {
                    if (points.size < 2) return
                    val l = map.addPolyline(PolylineOptions().addAll(points).color(opaque(rgb)).width(5f * density).startCap(RoundCap()).endCap(RoundCap()).zIndex(2f))
                    undo += { l.remove() }
                }
                if (times.size == path.size) {
                    // Neighbouring stretches of the same speed colour are one line.
                    val segments = PathSpeeds.segments(path.map { it.first }, path.map { it.second }, times)
                    var run = ArrayList<LatLng>()
                    var runRgb = 0
                    segments.forEach { s ->
                        val rgb = PathSpeeds.band(s.kmh).rgb
                        if (run.isNotEmpty() && rgb != runRgb) {
                            val last = run.last()
                            line(run, runRgb)
                            run = arrayListOf(last)
                        }
                        if (run.isEmpty()) run += LatLng(s.fromLat, s.fromLng)
                        run += LatLng(s.toLat, s.toLng)
                        runRgb = rgb
                    }
                    line(run, runRgb)
                } else {
                    line(path.map { LatLng(it.first, it.second) }, paper.ink.toArgb())
                }
            }
            undo
        }
    }
    LaunchedEffect(ready, path, selected, marked, spots) {
        val map = ready ?: return@LaunchedEffect
        keepDrawn {
            val undo = ArrayList<() -> Unit>()
            fun dot(lat: Double, lng: Double, fill: Color, stroke: Int, r: Float, z: Float) {
                val m = map.addMarker(
                    MarkerOptions().position(LatLng(lat, lng)).anchor(0.5f, 0.5f).zIndex(z)
                        .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(fill.toArgb(), stroke, r, density))),
                )
                undo += { m?.remove() }
            }
            val white = android.graphics.Color.WHITE
            spots.forEach { (la, ln) -> dot(la, ln, paper.ink2, white, 5f, 1f) }
            if (path.isNotEmpty()) {
                dot(path.first().first, path.first().second, paper.accent, white, 7f, 2f)
                if (path.size >= 2) dot(path.last().first, path.last().second, paper.bad, white, 7f, 2f)
            }
            marked.forEach { i -> path.getOrNull(i)?.let { dot(it.first, it.second, paper.sun, paper.ink.toArgb(), 6f, 3f) } }
            path.getOrNull(selected)?.let { dot(it.first, it.second, paper.sun, paper.ink.toArgb(), 10f, 4f) }
            undo
        }
    }
    LaunchedEffect(ready, path, circle, spots) {
        val map = ready ?: return@LaunchedEffect
        if (fitted) return@LaunchedEffect
        val all = ArrayList<LatLng>()
        path.forEach { all += LatLng(it.first, it.second) }
        spots.forEach { all += LatLng(it.first, it.second) }
        if (circle != null) (if (circle.corners.size >= 3) circle.corners else PathSpeeds.circle(circle.lat, circle.lng, circle.radiusM, 8)).forEach { all += LatLng(it.first, it.second) }
        if (all.isEmpty()) return@LaunchedEffect
        fitted = true
        val spread = all.maxOf { it.latitude } - all.minOf { it.latitude } + all.maxOf { it.longitude } - all.minOf { it.longitude }
        if (all.size < 2 || spread < 1e-6) map.moveCamera(CameraUpdateFactory.newLatLngZoom(all.first(), 16f))
        else map.fitBounds(LatLngBounds.Builder().apply { all.forEach { include(it) } }.build(), (36 * density).toInt())
    }
}
