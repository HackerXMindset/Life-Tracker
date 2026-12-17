package com.lifetracker.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lifetracker.app.data.HcMetrics

/** A line through [points] (x, y). With [fill] the area under it fades out (a sparkline); with [dots] each point gets a dot. */
@Composable
internal fun HcLine(
    points: List<Pair<Double, Double>>,
    color: Color,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    dots: Boolean = false,
    stroke: Dp = 2.dp,
) {
    Canvas(modifier) {
        if (points.isEmpty()) return@Canvas
        val minX = points.minOf { it.first }
        val maxX = points.maxOf { it.first }
        val minY = points.minOf { it.second }
        val maxY = points.maxOf { it.second }
        val padY = if (maxY > minY) (maxY - minY) * 0.12 else 1.0
        val lo = minY - padY
        val hi = maxY + padY
        val spanX = if (maxX > minX) maxX - minX else 1.0
        val inset = stroke.toPx() * 1.5f
        val w = size.width - inset * 2
        val h = size.height - inset * 2
        fun px(x: Double): Float = if (maxX > minX) inset + ((x - minX) / spanX * w).toFloat() else size.width / 2f
        fun py(y: Double): Float = inset + (h - ((y - lo) / (hi - lo)) * h).toFloat()
        if (points.size == 1) {
            drawCircle(color, radius = stroke.toPx() * 2f, center = Offset(px(points[0].first), py(points[0].second)))
            return@Canvas
        }
        val line = Path()
        points.forEachIndexed { i, p ->
            if (i == 0) line.moveTo(px(p.first), py(p.second)) else line.lineTo(px(p.first), py(p.second))
        }
        if (fill) {
            val area = Path().apply {
                addPath(line)
                lineTo(px(points.last().first), size.height)
                lineTo(px(points.first().first), size.height)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0f))))
        }
        drawPath(line, color, style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (dots) points.forEach { drawCircle(color, radius = stroke.toPx() * 1.6f, center = Offset(px(it.first), py(it.second))) }
    }
}

/** One bar per value; a day with nothing gets a thin stub so the gap is visible. */
@Composable
internal fun HcBars(values: List<Double?>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (values.isEmpty()) return@Canvas
        val top = (values.maxOfOrNull { it ?: 0.0 } ?: 0.0).takeIf { it > 0.0 } ?: 1.0
        val slot = size.width / values.size
        val barW = slot * 0.68f
        val stub = 2.dp.toPx()
        values.forEachIndexed { i, v ->
            val hPx = if (v == null || v <= 0.0) stub else maxOf(stub, (v / top * size.height).toFloat())
            val c = if (v == null || v <= 0.0) color.copy(alpha = 0.25f) else color
            drawRoundRect(
                c,
                topLeft = Offset(i * slot + (slot - barW) / 2f, size.height - hPx),
                size = Size(barW, hPx),
                cornerRadius = CornerRadius(minOf(barW / 3f, 4.dp.toPx())),
            )
        }
    }
}

/** A route drawn as a plain shape, for when there is no map (maps switched off or no key). */
@Composable
internal fun HcRouteShape(points: List<Pair<Double, Double>>, line: Color, start: Color, end: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val minLat = points.minOf { it.first }
        val maxLat = points.maxOf { it.first }
        val minLng = points.minOf { it.second }
        val maxLng = points.maxOf { it.second }
        // Longitude degrees are shorter than latitude degrees away from the equator.
        val k = Math.cos(Math.toRadians((minLat + maxLat) / 2))
        val spanX = ((maxLng - minLng) * k).coerceAtLeast(1e-9)
        val spanY = (maxLat - minLat).coerceAtLeast(1e-9)
        val pad = 16.dp.toPx()
        val scale = minOf((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
        val offX = (size.width - spanX * scale) / 2.0
        val offY = (size.height - spanY * scale) / 2.0
        fun x(lng: Double): Float = (offX + (lng - minLng) * k * scale).toFloat()
        fun y(lat: Double): Float = (offY + (maxLat - lat) * scale).toFloat()
        val path = Path()
        points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.second), y(p.first)) else path.lineTo(x(p.second), y(p.first)) }
        drawPath(path, line, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(start, 6.dp.toPx(), Offset(x(points.first().second), y(points.first().first)))
        drawCircle(end, 6.dp.toPx(), Offset(x(points.last().second), y(points.last().first)))
    }
}

/** The colours of the sleep stages, the same in the chart and in the list under it. */
internal fun hcStageColor(stage: Int): Color = when (stage) {
    1 -> Color(0xFFFFC53D)
    6 -> Color(0xFFFF7F7F)
    5 -> Color(0xFF8E3CF0)
    else -> Color(0xFFD27CFF)
}

/**
 * A night as bands across the time: awake on top, then REM, light and deep at the bottom, with a thin line joining one stage to the next.
 */
@Composable
internal fun HcHypnogram(segs: List<HcMetrics.Seg>, startMs: Long, endMs: Long, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (segs.isEmpty()) return@Canvas
        val span = (endMs - startMs).coerceAtLeast(1L).toFloat()
        val lane = size.height / 4f
        val blockH = lane * 0.74f
        fun laneOf(stage: Int): Int = when (stage) {
            1 -> 0
            6 -> 1
            5 -> 3
            else -> 2
        }
        var prev: HcMetrics.Seg? = null
        segs.forEach { s ->
            val x0 = (s.startMs - startMs) / span * size.width
            val x1 = maxOf((s.endMs - startMs) / span * size.width, x0 + 2.dp.toPx())
            val l = laneOf(s.stage)
            val top = l * lane + (lane - blockH) / 2f
            val before = prev
            if (before != null && before.endMs == s.startMs) {
                val y0 = laneOf(before.stage) * lane + lane / 2f
                val y1 = l * lane + lane / 2f
                drawLine(hcStageColor(s.stage).copy(alpha = 0.55f), Offset(x0, y0), Offset(x0, y1), strokeWidth = 2.dp.toPx())
            }
            drawRoundRect(hcStageColor(s.stage), Offset(x0, top), Size(x1 - x0, blockH), CornerRadius(3.dp.toPx()))
            prev = s
        }
    }
}
