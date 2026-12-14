package com.lifetracker.app.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lifetracker.app.data.PlaceEntity
import com.lifetracker.app.data.ReplayRules
import com.lifetracker.app.ui.theme.LocalPaper
import java.util.Locale
import kotlin.math.abs

private const val WEB_HOST = "appassets.local"
private const val WEB_RECENT_MS = 15 * 60_000L

/** What the web 3D camera is doing. */
private class WebCam {
    var tilt = 60.0
    var zoom = 14.0
    var headingOffset = 0.0
    /** What the page was last asked for, to tell its own moves from the finger's. */
    var setHeading = 0.0
    var setZoom = 14.0
}

/** The path as the page wants it: a list of lines of [lng, lat] pairs, thinned so a day's worth is not too much to send. */
private fun linesJson(parts: List<List<Pair<Double, Double>>>): String {
    val sb = StringBuilder("[")
    var first = true
    parts.filter { it.size >= 2 }.forEach { part ->
        val step = (part.size / 800).coerceAtLeast(1)
        if (!first) sb.append(',')
        first = false
        sb.append('[')
        var n = 0
        part.forEachIndexed { i, p ->
            if (i % step == 0 || i == part.lastIndex) {
                if (n++ > 0) sb.append(',')
                sb.append('[').append(String.format(Locale.US, "%.6f", p.second)).append(',').append(String.format(Locale.US, "%.6f", p.first)).append(']')
            }
        }
        sb.append(']')
    }
    return sb.append(']').toString()
}

/**
 * The replay on real 3D terrain, the free way: the same web map the open-source flyover tools use (MapLibre GL JS, AWS terrain tiles,
 * Esri satellite pictures), shown in a web view. The app does all the thinking (where the dot is, which way the camera faces, how far
 * it stands); the page only draws. The map's own picture and terrain come from the internet, so this view needs a connection.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebReplayMap(
    samples: List<ReplayRules.Sample>,
    clockMs: Long,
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
    val clock by rememberUpdatedState(clockMs)
    val following by rememberUpdatedState(follow)
    val auto by rememberUpdatedState(autoZoom)
    val rate by rememberUpdatedState(clockRate)
    val pannedNow by rememberUpdatedState(onUserPanned)
    val zoomedNow by rememberUpdatedState(onUserZoomed)
    var pageReady by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var testPage by remember { mutableStateOf(false) }
    var speedKmh by remember { mutableStateOf(0.0) }
    var distanceM by remember { mutableStateOf(0.0) }
    val cam = remember { WebCam() }
    val cum = remember(samples) { ReplayRules.cumulative(samples) }
    val widthDp = remember { context.resources.displayMetrics.let { it.widthPixels / it.density }.toDouble() }

    val web = remember {
        WebView(context).apply {
            setBackgroundColor(AndroidColor.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.setSupportZoom(false)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                // The page and its script come from the app itself (assets), under a made-up address, so the map library runs in a normal web origin.
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val uri = request.url
                    if (uri.host != WEB_HOST) return null
                    val name = uri.path?.removePrefix("/") ?: return null
                    if (!name.startsWith("replay3d/") || name.contains("..")) return null
                    val mime = when (name.substringAfterLast('.')) {
                        "html" -> "text/html"
                        "js" -> "application/javascript"
                        "css" -> "text/css"
                        else -> "application/octet-stream"
                    }
                    return try {
                        WebResourceResponse(mime, "utf-8", 200, "OK", mapOf("Access-Control-Allow-Origin" to "*"), context.assets.open(name))
                    } catch (e: Exception) {
                        null
                    }
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                    if (request.isForMainFrame) problem = "the page could not open"
                }
            }
            addJavascriptInterface(
                object {
                    @JavascriptInterface fun ready() { post { pageReady = true } }

                    @JavascriptInterface fun status(text: String) { post { status = text } }

                    @JavascriptInterface fun idle() { post { loaded = true; problem = null } }

                    @JavascriptInterface fun problem(message: String) { post { if (!loaded) problem = message } }

                    @JavascriptInterface fun fitted(zoom: Double, pitch: Double) {
                        post { cam.zoom = zoom; cam.setZoom = zoom; cam.tilt = pitch.coerceIn(10.0, 85.0) }
                    }

                    /** The finger let go of the map: keep the angle, tilt and zoom it left, and stop following if the dot was dragged far away. */
                    @JavascriptInterface fun user(bearing: Double, pitch: Double, zoom: Double, dotPx: Double) {
                        post {
                            cam.headingOffset += ((bearing - cam.setHeading + 540.0) % 360.0) - 180.0
                            cam.tilt = pitch.coerceIn(10.0, 85.0)
                            if (abs(zoom - cam.setZoom) > 0.05) {
                                cam.zoom = zoom
                                cam.setZoom = zoom
                                zoomedNow()
                            }
                            if (dotPx > 110.0) pannedNow()
                        }
                    }
                },
                "Android",
            )
            loadUrl("https://$WEB_HOST/replay3d/index.html")
        }
    }

    DisposableEffect(lifecycle, web) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> web.onResume()
                Lifecycle.Event.ON_PAUSE -> web.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching {
                web.removeJavascriptInterface("Android")
                web.stopLoading()
                web.destroy()
            }
        }
    }
    // The + and - buttons: closer or further.
    DisposableEffect(camera) {
        camera.zoom3d = { by -> cam.zoom = (cam.zoom + by).coerceIn(8.0, 19.0) }
        onDispose { camera.zoom3d = null }
    }

    Box(modifier = modifier.background(paper.surface2)) {
        AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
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
        // A test: swap the map for a plain page (red, with a 2D drawing and a WebGL drawing) to tell which parts of a web view can be seen.
        Text(
            if (testPage) "[ back to the map ]" else "[ test page ]",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 40.dp, end = 6.dp)
                .background(Color.Black.copy(alpha = 0.7f))
                .clickable {
                    testPage = !testPage
                    web.loadUrl("https://$WEB_HOST/replay3d/" + if (testPage) "diag.html" else "index.html")
                }
                .padding(8.dp),
            fontSize = 12.sp,
            color = Color.White,
        )
        // What the map is doing (tiles loaded and failed, size, zoom): small, so a blank map can be told apart from a slow one.
        if (status.isNotEmpty()) {
            Text(
                status,
                modifier = Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 2.dp),
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = Color.White,
            )
        }
        val note = problem
        if (!loaded) {
            Text(
                if (note != null) "The 3D map is not loading: $note. It needs an internet connection." else "Loading the 3D map...",
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                fontSize = 13.sp,
                color = Color.White,
            )
        }
    }

    LaunchedEffect(pageReady) {
        if (pageReady) {
            web.evaluateJavascript("setColor('#%06X')".format(paper.accent.toArgb() and 0xFFFFFF), null)
            web.evaluateJavascript("setIcon(${org.json.JSONObject.quote(icon)})", null)
        }
    }
    LaunchedEffect(pageReady, icon) {
        if (pageReady) web.evaluateJavascript("setIcon(${org.json.JSONObject.quote(icon)})", null)
    }

    // Show the whole day.
    LaunchedEffect(pageReady, fitRequest) {
        if (!pageReady || samples.isEmpty()) return@LaunchedEffect
        web.evaluateJavascript(
            String.format(
                Locale.US, "fit(%f,%f,%f,%f)",
                samples.minOf { it.lng }, samples.minOf { it.lat }, samples.maxOf { it.lng }, samples.maxOf { it.lat },
            ),
            null,
        )
        cam.headingOffset = 0.0
    }

    LaunchedEffect(pageReady, samples) {
        if (!pageReady) return@LaunchedEffect
        var frame = 0
        var started = false
        var headingNow = 0.0
        while (true) {
            val now = clock
            val here = ReplayRules.positionAt(samples, now)
            // The path is the heavy part: redrawn about three times a second; the dot and camera every frame.
            if (frame % 6 == 0) {
                web.evaluateJavascript(
                    "trail(${linesJson(ReplayRules.trail(samples, now))},${linesJson(ReplayRules.trail(samples, now, now - WEB_RECENT_MS))})",
                    null,
                )
            }
            if (frame % 3 == 0) {
                speedKmh = ReplayRules.groundSpeedMs(samples, now) * 3.6
                distanceM = ReplayRules.distanceAt(samples, cum, now)
            }
            frame++
            if (here != null) {
                var jump = false
                if (following) {
                    // Which way you are heading: from a little behind the dot to a little ahead of it.
                    val reach = (3000.0 * rate).toLong().coerceIn(5_000L, 600_000L)
                    val behind = ReplayRules.positionAt(samples, now - reach) ?: here
                    val ahead = ReplayRules.positionAt(samples, now + reach) ?: here
                    if (metresBetween(behind, ahead) > 8.0) {
                        val wanted = bearingDeg(behind, ahead)
                        headingNow = if (!started) wanted else turnTowards(headingNow, wanted, 0.05)
                    }
                    if (auto) {
                        val wanted = ReplayRules.zoomForWidth(ReplayRules.viewWidthM(samples, now, rate), widthDp, here.first).coerceIn(10.0, 18.0)
                        cam.zoom = if (!started) wanted else cam.zoom + (wanted - cam.zoom) * 0.1
                    }
                    cam.setZoom = cam.zoom
                    cam.setHeading = (headingNow + cam.headingOffset + 720.0) % 360.0
                    jump = true
                    started = true
                }
                web.evaluateJavascript(
                    String.format(Locale.US, "f(%.6f,%.6f,%.2f,%.2f,%.3f,%b)", here.first, here.second, cam.setHeading, cam.tilt, cam.zoom, jump),
                    null,
                )
            }
            kotlinx.coroutines.delay(66)
        }
    }
}
