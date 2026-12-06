package dev.wplayer.app.ui.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.AppSettings
import dev.wplayer.app.data.model.RenderResolution
import dev.wplayer.core.player.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The render resolution is picked in the player's Screen settings and shown in the playback stats. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
class RenderResolutionUiTest {
    @get:Rule val compose = createComposeRule()

    private fun showStats(renderSize: IntSize?) = compose.setContent {
        StatsOverlay(
            PlaybackState(),
            enhancement = "Off",
            upscaler = "Lanczos",
            lowPowerRendering = false,
            gpuFrameMillis = null,
            renderSize = renderSize,
        )
    }

    @Test
    fun `the stats show the size the video is drawn at`() {
        showStats(IntSize(1280, 720))
        compose.onNodeWithText("Render 1280×720", substring = true).assertExists()
    }

    @Test
    fun `the stats leave the render size out until the surface has one`() {
        showStats(null)
        compose.onNodeWithText("Render", substring = true).assertDoesNotExist()
    }

    @Test
    fun `picking 720p in the player's screen settings saves it and shows it`() {
        var saved = AppSettings()
        compose.setContent {
            var settings by remember { mutableStateOf(saved) }
            PlayerSettingsSheet(
                settings,
                onUpdate = { change ->
                    settings = change(settings)
                    saved = settings
                },
                onDismiss = {},
            )
        }
        compose.onNodeWithText("Screen").performClick()
        compose.onNodeWithText("Render resolution").performClick()
        compose.onNodeWithText("720p").performClick()
        assertEquals(RenderResolution.P720, saved.screen.renderResolution)
        compose.onNodeWithText("720p").assertExists()
    }
}
