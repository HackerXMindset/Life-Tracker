package com.lifetracker.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.lifetracker.app.data.RowSyncWorker
import com.lifetracker.app.data.AgentNav
import com.lifetracker.app.data.AgentProactive
import com.lifetracker.app.data.ComickAuth
import com.lifetracker.app.ui.LifeTrackerApp
import com.lifetracker.app.ui.theme.PaperBackground
import com.lifetracker.app.ui.theme.LifeTrackerTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) { handleSignIn(intent); handleNotification(intent) }
        // The assistant's own wake-ups: make sure the next alarm is set, and say hello once.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { AgentProactive.rearm(applicationContext) }
            runCatching { AgentProactive.welcome(applicationContext) }
        }
        setContent {
            LifeTrackerTheme {
                PaperBackground {
                    LifeTrackerApp()
                }
            }
        }
    }

    /** Leaving the app is when what you just logged is sent to the PC. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) runCatching { RowSyncWorker.schedule(applicationContext) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSignIn(intent)
        handleNotification(intent)
    }

    /** A notification of the assistant opens the chat it wrote into. */
    private fun handleNotification(intent: Intent?) {
        intent?.getStringExtra(AgentNav.EXTRA_CHAT)?.let { AgentNav.openChat(it) }
        intent?.removeExtra(AgentNav.EXTRA_CHAT)
    }

    /** Comick's sign-in comes back to the app as an address that starts with the app's own name. */
    private fun handleSignIn(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != ComickAuth.SCHEME) return
        val url = data.toString()
        val app = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { ComickAuth.handleCallback(app, url) } }
    }
}
