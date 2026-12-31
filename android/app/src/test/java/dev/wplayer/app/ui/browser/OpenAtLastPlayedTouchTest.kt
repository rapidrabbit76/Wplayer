package dev.wplayer.app.ui.browser

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.BrowserSettings
import dev.wplayer.app.data.model.BrowserViewMode
import dev.wplayer.app.data.model.MediaEntry
import dev.wplayer.app.data.model.MediaKind
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** By touch nothing gets the focus: an entry cut off at the edge has to be scrolled to, and nothing else may move the list. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class OpenAtLastPlayedTouchTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig(inputMode = InputMode.Touch))

    @Test
    fun theListShowsAllOfTheEntryPlayedLastWhereverItIs() = showsAllOfIt(BrowserViewMode.LIST)

    @Test
    fun theGridShowsAllOfTheEntryPlayedLastWhereverItIs() = showsAllOfIt(BrowserViewMode.GRID)

    @Test
    fun comingBackToAFolderFindsItWhereItWasLeft() = staysWhereItWasLeft(openAtLastPlayed = true)

    @Test
    fun withTheSettingOffComingBackFindsItWhereItWasLeftToo() = staysWhereItWasLeft(openAtLastPlayed = false)

    /** Leaves the folder and comes back, as when a subfolder is opened and closed. */
    private fun staysWhereItWasLeft(openAtLastPlayed: Boolean) {
        val state = BrowserUiState(
            path = "/Show",
            isLoading = false,
            entries = (1..60).map { MediaEntry("e$it.mkv", "/Show/e$it.mkv", MediaKind.VIDEO, 1_000, null) },
            settings = BrowserSettings(viewMode = BrowserViewMode.LIST, openAtLastPlayed = openAtLastPlayed),
            lastPlayed = "/Show/e50.mkv",
            historyLoaded = true,
        )
        var shown by mutableStateOf(true)
        var opening by mutableStateOf(true)
        compose.setContent {
            val saved = rememberSaveableStateHolder()
            if (shown) {
                saved.SaveableStateProvider("folder") {
                    BrowserContent(state, selectedPath = null, onRefresh = {}, onEntryClick = {}, opening = opening, onOpened = { opening = false })
                }
            }
        }
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(25)
        compose.onNodeWithText("e26.mkv").assertIsDisplayed()

        shown = false
        compose.waitForIdle()
        shown = true
        compose.waitForIdle()

        compose.onNodeWithText("e26.mkv").assertIsDisplayed()
    }

    private fun showsAllOfIt(viewMode: BrowserViewMode) {
        val entries = (1..30).map { MediaEntry("e$it.mkv", "/Show/e$it.mkv", MediaKind.VIDEO, 1_000, null) }
        var episode by mutableIntStateOf(1)
        compose.setContent {
            key(episode) {
                val state = BrowserUiState(
                    path = "/Show",
                    isLoading = false,
                    entries = entries,
                    settings = BrowserSettings(viewMode = viewMode, openAtLastPlayed = true),
                    lastPlayed = "/Show/e$episode.mkv",
                    historyLoaded = true,
                )
                BrowserContent(state, selectedPath = null, onRefresh = {}, onEntryClick = {}, opening = true)
            }
        }
        for (played in 1..30) {
            episode = played
            compose.waitForIdle()
            val screen = compose.onRoot().getUnclippedBoundsInRoot()
            val entry = compose.onNodeWithText("e$played.mkv").getUnclippedBoundsInRoot()
            assertTrue("e$played: $entry", entry.top >= screen.top - 1.dp && entry.bottom <= screen.bottom + 1.dp)
        }
    }
}
