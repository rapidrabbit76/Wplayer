package dev.wplayer.app.ui.sources

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.ShownPin
import dev.wplayer.app.data.model.PinnedFolder
import dev.wplayer.app.data.model.Source
import dev.wplayer.app.data.model.SourceProtocol
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Pinned folders on the home screen: shown only when there are some, and opened where they are. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class PinnedFoldersHomeTest {
    @get:Rule
    val compose = createComposeRule()

    private val nas = Source(key = "source-1", name = "NAS", protocol = SourceProtocol.SMB, host = "192.168.0.10")
    private val local = Source(key = "local", name = "", protocol = SourceProtocol.LOCAL)
    private val opened = mutableListOf<Pair<String, String>>()

    private fun show(pins: List<ShownPin>) = compose.setContent {
        SourcesContent(
            sources = listOf(local, nas),
            continueWatching = emptyList(),
            pinnedFolders = pins,
            onOpenSource = {},
            onOpenFolder = { sourceKey, path -> opened += sourceKey to path },
            onAddSource = {},
            onEditSource = {},
            onResume = {},
        )
    }

    @Test
    fun withNothingPinnedTheHomeScreenHasNoPinnedSection() {
        show(emptyList())
        compose.onNodeWithText("Pinned folders").assertDoesNotExist()
        compose.onNodeWithText("NAS").assertIsDisplayed()
    }

    @Test
    fun aPinShowsItsFolderAndWhereItIs() {
        show(listOf(ShownPin(PinnedFolder("source-1", "/media/anime"), nas), ShownPin(PinnedFolder("local", "/Download/영상"), local)))
        compose.onNodeWithText("Pinned folders").assertIsDisplayed()
        compose.onNodeWithText("anime").assertIsDisplayed()
        compose.onNodeWithText("NAS · /media/anime").assertIsDisplayed()
        compose.onNodeWithText("Internal storage · /Download/영상").assertIsDisplayed()
    }

    @Test
    fun tappingAPinOpensItsFolder() {
        show(listOf(ShownPin(PinnedFolder("source-1", "/media/anime"), nas)))
        compose.onNodeWithText("anime").performClick()
        compose.runOnIdle { assertEquals(listOf("source-1" to "/media/anime"), opened) }
    }
}
