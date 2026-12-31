package dev.wplayer.app.ui.browser

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.BrowserSettings
import dev.wplayer.app.data.model.BrowserViewMode
import dev.wplayer.app.data.model.MediaEntry
import dev.wplayer.app.data.model.MediaKind
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** With the setting on, a folder opens at the entry played last, once; otherwise at its top. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class OpenAtLastPlayedTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig(inputMode = InputMode.Keyboard))

    private var state by mutableStateOf(folder())
    private var opening by mutableStateOf(true)

    private fun folder(on: Boolean = true, viewMode: BrowserViewMode = BrowserViewMode.LIST, lastPlayed: Int = 40) = BrowserUiState(
        path = "/Show",
        isLoading = false,
        entries = (1..60).map { MediaEntry(name(it), path(it), MediaKind.VIDEO, 1_000, null) },
        settings = BrowserSettings(viewMode = viewMode, openAtLastPlayed = on),
        lastPlayed = path(lastPlayed),
        historyLoaded = true,
    )

    private fun name(episode: Int) = "e%02d.mkv".format(episode)
    private fun path(episode: Int) = "/Show/${name(episode)}"

    private fun open(folder: BrowserUiState, scrollTo: String? = null) {
        state = folder
        compose.setContent {
            BrowserContent(
                state,
                selectedPath = null,
                onRefresh = {},
                onEntryClick = {},
                scrollTo = scrollTo,
                opening = opening,
                onOpened = { opening = false },
            )
        }
        compose.waitForIdle()
    }

    @Test
    fun theListOpensAtTheEntryPlayedLastWithTheFocusOnIt() {
        open(folder())
        compose.onNodeWithText(name(40)).assertIsDisplayed().assertIsFocused()
        assertFalse(opening)
    }

    @Test
    fun theGridOpensAtTheEntryPlayedLastWithTheFocusOnIt() {
        open(folder(viewMode = BrowserViewMode.GRID))
        compose.onNodeWithText(name(40)).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun withTheSettingOffTheFolderOpensAtItsTop() {
        open(folder(on = false))
        compose.onNodeWithText(name(1)).assertIsDisplayed().assertIsFocused()
        assertFalse(opening)
    }

    @Test
    fun anEntryAlreadyOnScreenDoesNotMoveTheList() {
        open(folder(lastPlayed = 3))
        compose.onNodeWithText(name(1)).assertIsDisplayed()
        compose.onNodeWithText(name(3)).assertIsFocused()
    }

    @Test
    fun theFolderWaitsForTheHistoryToBeRead() {
        open(folder().copy(lastPlayed = null, historyLoaded = false))
        state = folder()
        compose.waitForIdle()
        compose.onNodeWithText(name(40)).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun playingAnotherFileOrTurningTheSettingOnLaterDoesNotMoveTheList() {
        open(folder(on = false))
        state = folder()
        compose.waitForIdle()
        state = folder(lastPlayed = 55)
        compose.waitForIdle()
        compose.onNodeWithText(name(1)).assertIsDisplayed()
    }

    @Test
    fun aFolderOpenedBeforeDoesNotMove() {
        opening = false
        open(folder())
        compose.onNodeWithText(name(1)).assertIsDisplayed()
    }

    @Test
    fun aFolderOpenedToShowAFileShowsThatFile() {
        open(folder(), scrollTo = path(20))
        compose.onNodeWithText(name(20)).assertIsDisplayed().assertIsFocused()
        compose.onNodeWithText(name(40)).assertDoesNotExist()
    }
}
