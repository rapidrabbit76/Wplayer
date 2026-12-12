package dev.wplayer.app.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SdColorTest {
    private val bt709 = "format:primaries=bt.709"

    @Test
    fun `SD video with unknown or BT 601 primaries is drawn as BT 709`() {
        assertEquals(bt709, sdColorFilter(852, 480, "auto"))
        assertEquals(bt709, sdColorFilter(852, 480, "bt.601-525"))
        assertEquals(bt709, sdColorFilter(720, 576, "bt.601-625"))
        assertEquals(bt709, sdColorFilter(720, 576, "auto"))
    }

    @Test
    fun `HD video is left alone`() {
        assertEquals("", sdColorFilter(1280, 720, "auto"))
        assertEquals("", sdColorFilter(1920, 1080, "bt.601-525"))
        assertEquals("", sdColorFilter(720, 600, "auto"))
    }

    @Test
    fun `SD video with other primaries is left alone`() {
        assertEquals("", sdColorFilter(852, 480, "bt.2020"))
        assertEquals("", sdColorFilter(852, 480, "bt.709"))
    }

    @Test
    fun `no filter before the decoder reports a size`() {
        assertEquals("", sdColorFilter(0, 0, "auto"))
        assertEquals("", sdColorFilter(852, 0, "auto"))
    }

    @Test
    fun `no filter while the primaries are still to come`() {
        // The size and the primaries arrive one after the other; a file tagged BT.709 must not get the filter in between.
        assertEquals("", sdColorFilter(852, 480, null))
    }
}
