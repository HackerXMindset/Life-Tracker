package com.lifetracker.app.desktop

import androidx.compose.ui.window.Notification
import com.lifetracker.app.data.PhaseEnd

/** The Windows notification for the end of a phase. */
object FocusAlert {
    fun of(alert: PhaseEnd.Alert): Notification? = when (alert) {
        PhaseEnd.Alert.None -> null
        PhaseEnd.Alert.CountdownDone -> Notification("Focus done", "Open Kairos to see what pulled you away.", Notification.Type.Info)
        PhaseEnd.Alert.BreakStarts -> Notification("Break", "That round is saved. The break has started.", Notification.Type.Info)
        PhaseEnd.Alert.BreakOver -> Notification("Break over", "Press Continue in Kairos for the next round.", Notification.Type.Info)
    }
}
