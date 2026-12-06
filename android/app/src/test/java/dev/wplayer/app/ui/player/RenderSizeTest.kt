package dev.wplayer.app.ui.player

import androidx.compose.ui.unit.IntSize
import dev.wplayer.app.data.AppSettingsSerializer
import dev.wplayer.app.data.model.RenderResolution
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderSizeTest {
    @Test
    fun `a lower render resolution shrinks the short side and keeps the shape`() {
        assertEquals(IntSize(1280, 720), renderSize(1920, 1080, containerShortSide = 1080, RenderResolution.P720))
        assertEquals(IntSize(960, 540), renderSize(1920, 1080, containerShortSide = 1080, RenderResolution.P540))
        assertEquals(IntSize(1920, 1080), renderSize(3840, 2160, containerShortSide = 2160, RenderResolution.P1080))
        assertEquals(IntSize(720, 1560), renderSize(1080, 2340, containerShortSide = 1080, RenderResolution.P720))
    }

    @Test
    fun `full, a screen already that small, and a view without a size draw at their own size`() {
        assertNull(renderSize(1920, 1080, containerShortSide = 1080, RenderResolution.FULL))
        assertNull(renderSize(1920, 1080, containerShortSide = 1080, RenderResolution.P1080))
        assertNull(renderSize(480, 270, containerShortSide = 270, RenderResolution.P720))
        assertNull(renderSize(0, 0, containerShortSide = 1080, RenderResolution.P720))
        assertNull(renderSize(0, 0, containerShortSide = 0, RenderResolution.P720))
    }

    @Test
    fun `a view zoomed past or inside the screen keeps the chosen detail on screen`() {
        // Stretch mode sizes the view to the screen times the zoom; the target is what the screen shows.
        assertEquals(IntSize(2560, 1440), renderSize(3840, 2160, containerShortSide = 1080, RenderResolution.P720))
        assertNull(renderSize(3840, 2160, containerShortSide = 1080, RenderResolution.P1080))
        assertEquals(IntSize(640, 360), renderSize(960, 540, containerShortSide = 1080, RenderResolution.P720))
    }

    @Test
    fun `settings saved before the render resolution existed draw at full resolution`() = runTest {
        val saved = AppSettingsSerializer.readFrom("""{"screen":{"lowPowerRendering":true}}""".byteInputStream())
        assertTrue(saved.screen.lowPowerRendering)
        assertEquals(RenderResolution.FULL, saved.screen.renderResolution)
    }
}
