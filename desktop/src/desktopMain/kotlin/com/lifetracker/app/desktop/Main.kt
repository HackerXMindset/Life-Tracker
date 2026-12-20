package com.lifetracker.app.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop

private fun screenBounds(): List<Bounds> = runCatching {
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map {
        val b = it.defaultConfiguration.bounds
        Bounds(b.x, b.y, b.width, b.height)
    }
}.getOrDefault(emptyList())

@OptIn(FlowPreview::class)
fun main() = application {
    val store = remember { PrefsStore.default() }
    var prefs by remember { mutableStateOf(store.load()) }
    val trayOk = isTraySupported
    val fitted = remember { WindowFit.fit(prefs, screenBounds()) }
    var visible by remember { mutableStateOf(!(prefs.startInTray && trayOk)) }

    val state = rememberWindowState(
        size = DpSize(fitted.width.dp, fitted.height.dp),
        position = if (fitted.x != null && fitted.y != null) WindowPosition(fitted.x.dp, fitted.y.dp) else WindowPosition.PlatformDefault,
        placement = if (prefs.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
    )

    // Remember where the window is, half a second after it stops moving.
    LaunchedEffect(state) {
        snapshotFlow { listOf(state.size, state.position, state.placement) }
            .drop(1)
            .debounce(500)
            .collect {
                val pos = state.position
                val known = pos.isSpecified
                prefs = prefs.withWindow(
                    floating = state.placement == WindowPlacement.Floating,
                    x = if (known) pos.x.value.toInt() else null,
                    y = if (known) pos.y.value.toInt() else null,
                    width = state.size.width.value.toInt(),
                    height = state.size.height.value.toInt(),
                )
            }
    }
    // Save whatever changed: the window, the theme, the tray choices.
    LaunchedEffect(Unit) { snapshotFlow { prefs }.drop(1).debounce(300).collect { store.save(it) } }

    if (trayOk) {
        Tray(
            icon = KairosTrayIcon,
            tooltip = AppInfo.NAME,
            onAction = { visible = true },
            menu = {
                Item("Open ${AppInfo.NAME}") { visible = true }
                CheckboxItem("Start hidden in the tray", checked = prefs.startInTray) { prefs = prefs.copy(startInTray = it) }
                CheckboxItem("Closing the window keeps it running", checked = prefs.closeToTray) { prefs = prefs.copy(closeToTray = it) }
                Separator()
                Item("Quit ${AppInfo.NAME}") { store.save(prefs); exitApplication() }
            },
        )
    }

    Window(
        onCloseRequest = {
            if (prefs.closeToTray && trayOk) visible = false else { store.save(prefs); exitApplication() }
        },
        visible = visible,
        title = AppInfo.WINDOW_TITLE,
        state = state,
    ) {
        window.minimumSize = Dimension(DesktopPrefs.MIN_WIDTH, DesktopPrefs.MIN_HEIGHT)
        App(prefs = prefs, onPrefs = { prefs = it }, trayAvailable = trayOk)
    }
}
