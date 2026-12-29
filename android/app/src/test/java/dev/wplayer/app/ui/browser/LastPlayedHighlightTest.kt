package dev.wplayer.app.ui.browser

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.BrowserSettings
import dev.wplayer.app.data.model.BrowserViewMode
import dev.wplayer.app.data.model.MediaEntry
import dev.wplayer.app.data.model.MediaKind
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The entry played last is marked in the list and in the grid, and only that one. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class LastPlayedHighlightTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theListMarksOnlyTheEntryPlayedLast() = marksOnlyTheEntryPlayedLast(BrowserViewMode.LIST)

    @Test
    fun theGridMarksOnlyTheEntryPlayedLast() = marksOnlyTheEntryPlayedLast(BrowserViewMode.GRID)

    private fun marksOnlyTheEntryPlayedLast(viewMode: BrowserViewMode) {
        val state = BrowserUiState(
            path = "/Show",
            isLoading = false,
            entries = listOf("e01.mkv", "e02.mkv").map { MediaEntry(it, "/Show/$it", MediaKind.VIDEO, 1_000, null) },
            settings = BrowserSettings(viewMode = viewMode),
            lastPlayed = "/Show/e02.mkv",
        )
        compose.setContent { BrowserContent(state, selectedPath = null, onRefresh = {}, onEntryClick = {}) }

        compose.onNodeWithText("e02.mkv").assert(hasStateDescription("Last played"))
        compose.onNodeWithText("e01.mkv").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }
}
