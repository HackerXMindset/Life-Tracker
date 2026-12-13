package com.lifetracker.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polygon
import com.google.android.gms.maps.model.PolygonOptions
import com.lifetracker.app.data.PlaceShape
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperPill

/**
 * The same area drawing as [AreaEditorDialog], on Google's satellite view: drag a corner to move it, tap the map to add a corner, tap a
 * corner to pick it and press "Remove this corner". Corners are real map markers, so they stay put when you pan and zoom.
 */
@Composable
internal fun GoogleAreaEditorDialog(
    startCorners: List<Pair<Double, Double>>,
    startLat: Double?,
    startLng: Double?,
    onDone: (List<Pair<Double, Double>>) -> Unit,
    onDismiss: () -> Unit,
) {
    val paper = LocalPaper.current
    var corners by remember { mutableStateOf(startCorners) }
    var map by remember { mutableStateOf<GoogleMap?>(null) }
    var picked by remember { mutableStateOf(-1) }
    var satellite by remember { mutableStateOf(true) }
    val markers = remember { ArrayList<Marker>() }
    var polygon by remember { mutableStateOf<Polygon?>(null) }
    val sun = paper.sun.toArgb()
    val dot = remember(sun) { cornerDot(false, sun) }
    val dotPicked = remember(sun) { cornerDot(true, sun) }

    // Keeps the drawn shape and the corner markers in step with the list of corners.
    LaunchedEffect(map, corners, picked) {
        val m = map ?: return@LaunchedEffect
        val pts = corners.map { LatLng(it.first, it.second) }
        val poly = polygon
        if (pts.size >= 3) {
            if (poly == null) {
                // Google Maps rejects an empty PolygonOptions point list. Create the polygon only
                // once there are enough corners to form a valid area.
                polygon = m.addPolygon(
                    PolygonOptions()
                        .addAll(pts)
                        .strokeWidth(5f)
                        .strokeColor(sun)
                        .fillColor((sun and 0x00FFFFFF) or 0x38000000),
                )
            } else {
                poly.points = pts
            }
        } else {
            // A polygon cannot exist with fewer than three corners.
            poly?.remove()
            polygon = null
        }
        if (markers.size != pts.size) {
            markers.forEach { it.remove() }
            markers.clear()
            pts.forEachIndexed { i, p ->
                m.addMarker(MarkerOptions().position(p).draggable(true).anchor(0.5f, 0.5f).icon(BitmapDescriptorFactory.fromBitmap(dot)))
                    ?.also { it.tag = i; markers += it }
            }
        }
        markers.forEachIndexed { i, mk ->
            if (mk.position != pts[i]) mk.position = pts[i]
            mk.tag = i
            mk.setIcon(BitmapDescriptorFactory.fromBitmap(if (i == picked) dotPicked else dot))
        }
    }
    LaunchedEffect(map, satellite) { map?.mapType = if (satellite) GoogleMap.MAP_TYPE_HYBRID else GoogleMap.MAP_TYPE_NORMAL }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw the area") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperPill("Satellite", satellite, { satellite = true })
                    PaperPill("Map", !satellite, { satellite = false })
                }
                Box(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                    GoogleMapView(modifier = Modifier.fillMaxWidth().height(360.dp)) { m ->
                        m.uiSettings.isMapToolbarEnabled = false
                        m.uiSettings.isZoomControlsEnabled = false
                        m.uiSettings.isTiltGesturesEnabled = false
                        m.setOnMapClickListener { ll ->
                            picked = -1
                            if (corners.size < PlaceShape.MAX_CORNERS) {
                                val at = PlaceShape.insertIndex(corners, ll.latitude, ll.longitude)
                                corners = corners.toMutableList().also { it.add(at, ll.latitude to ll.longitude) }
                            }
                        }
                        m.setOnMarkerClickListener { mk ->
                            picked = (mk.tag as? Int) ?: -1
                            true
                        }
                        m.setOnMarkerDragListener(object : GoogleMap.OnMarkerDragListener {
                            override fun onMarkerDragStart(mk: Marker) {
                                picked = (mk.tag as? Int) ?: -1
                            }

                            override fun onMarkerDrag(mk: Marker) = moved(mk)
                            override fun onMarkerDragEnd(mk: Marker) = moved(mk)

                            private fun moved(mk: Marker) {
                                val i = (mk.tag as? Int) ?: return
                                if (i in corners.indices) corners = corners.toMutableList().also { it[i] = mk.position.latitude to mk.position.longitude }
                            }
                        })
                        if (corners.size >= 2) {
                            val b = LatLngBounds.Builder()
                            corners.forEach { b.include(LatLng(it.first, it.second)) }
                            val bounds = b.build()
                            runCatching { m.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120)) }
                                .onFailure { m.setOnMapLoadedCallback { m.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120)) } }
                        } else if (startLat != null && startLng != null) {
                            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(startLat, startLng), 18f))
                        } else {
                            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(20.0, 78.0), 4f))
                        }
                        map = m
                    }
                }
                val area = PlaceShape.areaM2(corners)
                Text(
                    when {
                        corners.size < 3 -> "Tap the map to put down at least 3 corners."
                        else -> corners.size.toString() + " corners · about " +
                            (if (area >= 10_000) String.format(java.util.Locale.ENGLISH, "%.1f ha", area / 10_000.0) else "${area.toInt()} m²") +
                            if (PlaceShape.valid(corners)) "" else " · too small"
                    },
                    fontSize = 12.sp,
                    color = paper.ink2,
                )
                Text(
                    "Drag a corner to move it. Tap the map to add a corner. Tap a corner to pick it, then remove it. If the map stays grey, " +
                        "the Google key is not accepted yet (it can take a few minutes after it was made) or there is no internet.",
                    fontSize = 12.sp,
                    color = paper.ink2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(
                        "Remove this corner",
                        { if (picked in corners.indices) { corners = corners.toMutableList().also { it.removeAt(picked) }; picked = -1 } },
                        style = PaperButtonStyle.Ghost, small = true, enabled = picked in corners.indices,
                    )
                    PaperButton("Clear", { corners = emptyList(); picked = -1 }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = PlaceShape.valid(corners), onClick = { onDone(corners) }) { Text("Use this area") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A round corner handle: white ring, filled with [color] (bigger and white-centred when picked). */
private fun cornerDot(picked: Boolean, color: Int): Bitmap {
    val size = if (picked) 56 else 44
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    c.drawCircle(size / 2f, size / 2f, size / 2f, paint)
    paint.color = if (picked) android.graphics.Color.WHITE else color
    c.drawCircle(size / 2f, size / 2f, size / 2f - 6f, paint)
    if (picked) {
        paint.color = color
        c.drawCircle(size / 2f, size / 2f, size / 4f, paint)
    }
    return bmp
}
