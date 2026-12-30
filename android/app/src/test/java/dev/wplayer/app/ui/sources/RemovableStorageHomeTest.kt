package dev.wplayer.app.ui.sources

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.Source
import dev.wplayer.app.data.model.SourceProtocol
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** An SD card has a card of its own next to internal storage. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class RemovableStorageHomeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun anSdCardIsShownByNameAndOpens() {
        val opened = mutableListOf<String>()
        compose.setContent {
            SourcesContent(
                sources = listOf(
                    Source(key = "local", name = "", protocol = SourceProtocol.LOCAL),
                    Source(key = "volume-1A2B-3C4D", name = "SanDisk SD card", protocol = SourceProtocol.LOCAL),
                ),
                continueWatching = emptyList(),
                onOpenSource = { opened += it },
                onAddSource = {},
                onEditSource = {},
                onResume = {},
            )
        }

        compose.onNodeWithText("Internal storage").assertIsDisplayed()
        compose.onNodeWithText("Removable storage").assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit").assertDoesNotExist()
        compose.onNodeWithText("SanDisk SD card").performClick()
        compose.runOnIdle { assertEquals(listOf("volume-1A2B-3C4D"), opened) }
    }
}
