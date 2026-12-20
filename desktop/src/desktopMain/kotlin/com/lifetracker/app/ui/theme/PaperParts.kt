package com.lifetracker.app.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawOutline
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The paper look's building blocks for Windows: the same shapes, colours and names as the phone's `Paper.kt`, minus the
 * parts that take Android icon resources. This file is NOT a mirror: the phone's file cannot compile here. If the phone's
 * look changes, change this to match.
 */

/** The hard, un-blurred shadow offset down and right, like a pencil line under a card. */
fun Modifier.pencilShadow(shape: Shape, color: Color, dx: Dp = 3.dp, dy: Dp = 4.dp): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(dx.toPx(), dy.toPx()) { drawOutline(outline, color) }
}

/** A sheet of lighter paper with a wobbly pen outline and a pencil shadow. */
@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    shape: Shape = Wobble.Card,
    padding: Dp = 16.dp,
    shadow: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPaper.current
    val base = if (shadow) modifier.pencilShadow(shape, p.pencil) else modifier
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Column(
        modifier = base
            .background(p.surface, shape)
            .border(1.5.dp, p.pen, shape)
            .clip(shape)
            .then(clickable)
            .padding(padding),
        content = content,
    )
}

enum class PaperButtonStyle { Dark, Ghost, Danger }

/** A button: ink-black (the main action), outlined (everything else), or red pencil (careful). */
@Composable
fun PaperButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PaperButtonStyle = PaperButtonStyle.Dark,
    small: Boolean = false,
    enabled: Boolean = true,
) {
    val p = LocalPaper.current
    val shape = Wobble.Small
    val (fill, ink, edge) = when (style) {
        PaperButtonStyle.Dark -> Triple(p.ink, p.bg, p.ink)
        PaperButtonStyle.Ghost -> Triple(p.surface, p.ink, p.pen)
        PaperButtonStyle.Danger -> Triple(p.bad, if (p.dark) p.bg else Color.White, p.bad)
    }
    Row(
        modifier = modifier
            .height(if (small) 36.dp else 46.dp)
            .pencilShadow(shape, p.pencil, 2.dp, 3.dp)
            .background(fill, shape)
            .border(1.5.dp, edge, shape)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) ink else ink.copy(alpha = 0.45f)
        Text(text, color = tint, fontWeight = FontWeight.Bold, fontSize = if (small) 14.sp else 15.sp, maxLines = 1)
    }
}

/** A small round-cornered label that can be picked. Picked ones turn ink-black. */
@Composable
fun PaperPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dot: Color? = null,
) {
    val p = LocalPaper.current
    val shape = Wobble.Pill
    val fill = if (selected) p.ink else p.surface
    val ink = if (selected) p.bg else p.ink
    Row(
        modifier = modifier
            .background(fill, shape)
            .border(1.25.dp, if (selected) p.ink else p.pen, shape)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Box(Modifier.size(9.dp).background(dot, CircleShape))
        Text(text, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
    }
}

/** Two or three choices side by side in one worn-paper strip, the picked one lifted onto ink. */
@Composable
fun PaperSegmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPaper.current
    val shape = Wobble.Small
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(p.surface2, shape)
            .border(1.25.dp, p.line, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .then(if (on) Modifier.background(p.ink, shape) else Modifier)
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .padding(vertical = 8.dp, horizontal = 6.dp)
                    .semantics { stateDescription = if (on) "Selected" else "Not selected" },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) p.bg else p.ink2, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

/** An on/off switch drawn in pen. */
@Composable
fun PaperToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    val shift by animateDpAsState(if (checked) 20.dp else 0.dp, label = "toggle")
    Box(
        modifier = modifier
            .size(width = 50.dp, height = 30.dp)
            .background(if (checked) p.ink else p.surface2, CircleShape)
            .border(1.5.dp, p.pen, CircleShape)
            .clickable(role = Role.Switch) { onChange(!checked) }
            .semantics { stateDescription = if (checked) "On" else "Off" },
    ) {
        Box(
            modifier = Modifier
                .offset(x = 3.dp + shift, y = 3.dp)
                .size(24.dp)
                .background(if (checked) p.bg else p.surface, CircleShape)
                .border(1.5.dp, p.pen, CircleShape),
        )
    }
}

/** A heading with an orange highlighter swipe under it. */
@Composable
fun HighlightedHeading(text: String, modifier: Modifier = Modifier, fontSize: Float = 17f) {
    val p = LocalPaper.current
    val swipe = p.sun.copy(alpha = 0.4f)
    Text(
        text = text,
        modifier = modifier
            .drawBehind {
                val h = fontSize.sp.toPx() * 0.5f
                rotate(-0.8f, pivot = center) {
                    drawRoundRect(
                        color = swipe,
                        topLeft = Offset(0f, size.height - h - 1.dp.toPx()),
                        size = Size(size.width + 2.dp.toPx(), h),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                }
            }
            .padding(horizontal = 4.dp),
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Bold,
        color = p.ink,
    )
}

/** A small orange-pencil label that says where something comes from ("Shared with Streak"). */
@Composable
fun PaperChip(text: String, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    Text(
        text = text,
        modifier = modifier
            .background(p.sun.copy(alpha = 0.22f), Wobble.Pill)
            .border(1.25.dp, p.sun, Wobble.Pill)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = p.ink,
        maxLines = 1,
    )
}
