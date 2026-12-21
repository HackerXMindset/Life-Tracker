package com.lifetracker.app.desktop

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.StrokeCap

/** A small ink square with a cream "K", drawn in code until the app has a real icon. */
object KairosTrayIcon : Painter() {
    override val intrinsicSize: Size = Size(64f, 64f)

    override fun DrawScope.onDraw() {
        val s = size.minDimension
        drawRoundRect(Color(0xFF2A2118), size = Size(s, s), cornerRadius = CornerRadius(s * 0.22f))
        val stroke = Stroke(width = s * 0.1f, cap = StrokeCap.Round)
        val cream = Color(0xFFFAF0DA)
        drawLine(cream, Offset(s * 0.34f, s * 0.22f), Offset(s * 0.34f, s * 0.78f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(cream, Offset(s * 0.68f, s * 0.22f), Offset(s * 0.36f, s * 0.52f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(cream, Offset(s * 0.44f, s * 0.46f), Offset(s * 0.70f, s * 0.78f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}
