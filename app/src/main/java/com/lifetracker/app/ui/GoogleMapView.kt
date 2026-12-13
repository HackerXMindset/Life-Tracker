package com.lifetracker.app.ui

import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView

/**
 * A Google map (satellite with place names, "hybrid") inside Compose. [onMap] is called once, when the map is ready. Only use it when
 * [com.lifetracker.app.data.MapProvider.useGoogle] is true: without a key the map stays grey.
 */
@Composable
internal fun GoogleMapView(modifier: Modifier = Modifier, onMap: (GoogleMap) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember {
        // Keeps a parent list from taking the finger away while you pan the map (a plain touch listener never sees it: the map takes the touch first).
        object : MapView(context, GoogleMapOptions().mapType(GoogleMap.MAP_TYPE_HYBRID)) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
                return super.dispatchTouchEvent(ev)
            }
        }
    }
    val ready by rememberUpdatedState(onMap)

    DisposableEffect(lifecycle, view) {
        var destroyed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> view.onCreate(null)
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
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
                val state = lifecycle.currentState
                if (state.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
                if (state.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
                view.onDestroy()
            }
        }
    }
    LaunchedEffect(view) { view.getMapAsync { ready(it) } }
    AndroidView(factory = { view }, modifier = modifier)
}

/** Moves the camera to show [bounds]. Before the map has a size that fails, so then it waits until the map has loaded. */
internal fun GoogleMap.fitBounds(bounds: com.google.android.gms.maps.model.LatLngBounds, padPx: Int) {
    try {
        moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngBounds(bounds, padPx))
    } catch (e: IllegalStateException) {
        setOnMapLoadedCallback { runCatching { moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngBounds(bounds, padPx)) } }
    }
}

/** A round dot picture for a map marker: [fill] inside a [stroke] ring, [radiusDp] across from the centre to the fill's edge. */
internal fun dotBitmap(fill: Int, stroke: Int, radiusDp: Float, density: Float): android.graphics.Bitmap {
    val ring = 2f * density
    val r = radiusDp * density
    val size = kotlin.math.ceil((r + ring) * 2f).toInt().coerceAtLeast(4)
    val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = stroke
    c.drawCircle(size / 2f, size / 2f, r + ring, paint)
    paint.color = fill
    c.drawCircle(size / 2f, size / 2f, r, paint)
    return bmp
}
