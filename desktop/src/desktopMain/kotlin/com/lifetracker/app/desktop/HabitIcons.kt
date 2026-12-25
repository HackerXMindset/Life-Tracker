package com.lifetracker.app.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp

/**
 * The phone's habit pictures. A habit's icon is a picture's name ("bookOpen") or an emoji; the drawings are the phone's own
 * file (`icon_paths.txt`: name, tab, outline on a 24 by 24 square).
 */
object HabitIcons {
    fun norm(name: String): String = name.filter { it.isLetterOrDigit() }.lowercase()

    /** Streak's rule: a value that starts above U+2000 is an emoji, anything else is a picture name. */
    fun isEmoji(value: String): Boolean = value.isNotEmpty() && value.codePointAt(0) > 0x2000

    internal val outlines: Map<String, String> by lazy {
        val text = HabitIcons::class.java.getResourceAsStream("/icon_paths.txt")?.bufferedReader()?.use { it.readText() }.orEmpty()
        text.lineSequence().mapNotNull { line ->
            val tab = line.indexOf('\t')
            if (tab > 0 && tab < line.length - 1) norm(line.substring(0, tab)) to line.substring(tab + 1) else null
        }.toMap()
    }

    private val shapes = HashMap<String, Path>()

    fun shape(name: String): Path? {
        val key = norm(name)
        shapes[key]?.let { return it }
        val outline = outlines[key] ?: return null
        return PathParser().parsePathString(outline).toPath().also { shapes[key] = it }
    }
}

/** Draws [icon] in [tint]. An empty or unknown one shows the first letter of [name]. */
@Composable
internal fun HabitGlyph(icon: String, name: String, tint: Color, size: Dp) {
    val shape = remember(icon) { if (icon.isEmpty() || HabitIcons.isEmoji(icon)) null else HabitIcons.shape(icon) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (shape != null) {
            Canvas(Modifier.size(size)) {
                val s = this.size.minDimension / 24f
                withTransform({ scale(s, s, Offset.Zero) }) { drawPath(shape, color = tint) }
            }
        } else {
            val words = if (HabitIcons.isEmoji(icon)) icon else name.trim().take(1).uppercase()
            Text(words, fontSize = (size.value * 0.75f).sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
        }
    }
}
