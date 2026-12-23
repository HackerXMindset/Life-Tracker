package com.lifetracker.app.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import com.lifetracker.app.update.UpdateCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class UpdateCardTest {
    @Test
    fun nothingIsAskedUntilTheButtonIsPressed() = runComposeUiTest {
        var asked = 0
        var opened: String? = null
        setContent {
            KairosTheme(ThemeMode.Light) {
                UpdateCard(check = { asked++; UpdateCheck.Result.Newer("0.1.99") }, open = { opened = it; true }, io = Dispatchers.Unconfined)
            }
        }
        waitForIdle()
        assertEquals(0, asked)
        onNodeWithTag("update-open").assertDoesNotExist()
        onNodeWithTag("update-check").performClick()
        waitForIdle()
        assertEquals(1, asked)
        onNodeWithTag("update-result").assertTextContains("0.1.99", substring = true)
        onNodeWithTag("update-open").performClick()
        assertEquals(UpdateCheck.PAGE, opened)
    }

    @Test
    fun beingUpToDateOffersNoLink() = runComposeUiTest {
        setContent { KairosTheme(ThemeMode.Light) { UpdateCard(check = { UpdateCheck.Result.UpToDate }, io = Dispatchers.Unconfined) } }
        onNodeWithTag("update-check").performClick()
        waitForIdle()
        onNodeWithTag("update-result").assertTextContains("newest", substring = true)
        onNodeWithTag("update-open").assertDoesNotExist()
    }

    @Test
    fun installNowIsOfferedOnlyWhenThereIsAnInstallerAndSaysHowItWent() = runComposeUiTest {
        val setup = UpdateCheck.Setup("https://example.invalid/setup.exe", 3, null)
        var installed: UpdateCheck.Setup? = null
        setContent {
            KairosTheme(ThemeMode.Light) {
                UpdateCard(check = { UpdateCheck.Result.Newer("0.1.99", setup) }, install = { installed = it }, io = Dispatchers.Unconfined)
            }
        }
        onNodeWithTag("update-install").assertDoesNotExist()
        onNodeWithTag("update-check").performClick()
        waitForIdle()
        assertEquals(null, installed)
        onNodeWithTag("update-install").performClick()
        waitForIdle()
        assertEquals(setup, installed)
        onNodeWithTag("install-result").assertTextContains("open again", substring = true)
    }

    @Test
    fun aFailedInstallSaysWhy() = runComposeUiTest {
        val setup = UpdateCheck.Setup("https://example.invalid/setup.exe", 3, null)
        setContent {
            KairosTheme(ThemeMode.Light) {
                UpdateCard(check = { UpdateCheck.Result.Newer("0.1.99", setup) }, install = { error("no network") }, io = Dispatchers.Unconfined)
            }
        }
        onNodeWithTag("update-check").performClick()
        waitForIdle()
        onNodeWithTag("update-install").performClick()
        waitForIdle()
        onNodeWithTag("install-result").assertTextContains("no network", substring = true)
    }
}
