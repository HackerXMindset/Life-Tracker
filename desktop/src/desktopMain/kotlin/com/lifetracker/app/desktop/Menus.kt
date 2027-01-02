package com.lifetracker.app.desktop

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.DefaultContextMenuRepresentation
import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.lifetracker.app.ui.theme.LocalPaper

/** One line of a right-click menu. */
internal class MenuChoice(val label: String, val run: () -> Unit)

/**
 * A right click anywhere on [content] opens a menu of [choices] at the pointer, in the paper colours. Every choice does
 * what a button on the screen already does, so nothing is only reachable by right click.
 */
@Composable
internal fun RightClickMenu(choices: () -> List<MenuChoice>, content: @Composable () -> Unit) {
    val p = LocalPaper.current
    val outer = LocalContextMenuRepresentation.current
    val paper = DefaultContextMenuRepresentation(backgroundColor = p.bg, textColor = p.ink, itemHoverColor = p.surface2)
    CompositionLocalProvider(LocalContextMenuRepresentation provides paper) {
        ContextMenuArea(items = { choices().map { ContextMenuItem(it.label, it.run) } }) {
            // Anything inside (a text field) keeps the usual menu.
            CompositionLocalProvider(LocalContextMenuRepresentation provides outer, content = content)
        }
    }
}
