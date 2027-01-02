package com.lifetracker.app.desktop

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.ui.theme.LocalPaper

/**
 * Where a card lands in a column when it has been dragged [by] pixels down (negative is up) from place [from]: it takes a
 * neighbour's place once it is more than half way over it. [heights] are the cards' heights in order, [gap] the space
 * between two.
 */
internal fun landing(heights: List<Int>, from: Int, by: Float, gap: Int = 0): Int {
    if (from !in heights.indices) return from
    var to = from
    var left = by
    while (left > 0 && to < heights.lastIndex) {
        val step = heights[to + 1] + gap
        if (left <= step / 2f) break
        left -= step
        to++
    }
    while (left < 0 && to > 0) {
        val step = heights[to - 1] + gap
        if (-left <= step / 2f) break
        left += step
        to--
    }
    return to
}

/** The grip to hold a card by. Only the grip drags, so the rest of the card stays clickable and the page scrollable. */
@Composable
internal fun DragHandle(tag: String, onStart: () -> Unit, onDrag: (Float) -> Unit, onDrop: () -> Unit, onCancel: () -> Unit) {
    val p = LocalPaper.current
    // The gesture outlives a redraw, so it must call what is current, not what was there when it began.
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val cancel by rememberUpdatedState(onCancel)
    Text(
        "≡", fontSize = 20.sp, color = p.ink2,
        modifier = Modifier.testTag(tag).pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start() },
                    onDragEnd = { drop() },
                    onDragCancel = { cancel() },
                    onDrag = { change, amount ->
                        change.consume()
                        drag(amount.y)
                    },
                )
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}
