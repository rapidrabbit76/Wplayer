package dev.wplayer.app.ui.player

import dev.wplayer.app.data.model.VideoEnhancement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FrameDropGuardTest {
    /** Feeds one sample a second for [seconds] and returns the seconds at which the guard fired. */
    private fun FrameDropGuard.run(seconds: IntRange, playing: Boolean = true, drops: (Int) -> Long): List<Int> =
        seconds.filter { update(it.toDouble(), drops(it), playing) }

    @Test
    fun `an occasional dropped frame keeps the enhancement`() {
        assertEquals(emptyList<Int>(), FrameDropGuard().run(0..120) { it / 3L })
    }

    @Test
    fun `steady drops lower it, then wait for fresh drops before lowering again`() {
        // 3 drops a second: the grace ends at 4 s, and 15 more drops take until 9 s.
        assertEquals(listOf(9, 18), FrameDropGuard().run(0..20) { it * 3L })
    }

    @Test
    fun `drops while paused or seeking do not count`() {
        val guard = FrameDropGuard()
        assertEquals(emptyList<Int>(), guard.run(0..10) { 0 })
        assertEquals(emptyList<Int>(), guard.run(11..12, playing = false) { 200 })
        assertEquals(emptyList<Int>(), guard.run(13..40) { 200 })
    }

    @Test
    fun `a new file starting its count over is not mistaken for drops`() {
        val guard = FrameDropGuard()
        guard.run(0..10) { 100 }
        assertFalse(guard.update(11.0, 0, playing = true))
        assertEquals(emptyList<Int>(), guard.run(12..30) { 1 })
    }

    @Test
    fun `each step down lands on a lighter preset, ending at off`() {
        val steps = generateSequence(VideoEnhancement.ANIME) { it.lighter }.toList()
        assertEquals(
            listOf(VideoEnhancement.ANIME, VideoEnhancement.LIGHT_DETAIL, VideoEnhancement.SHARP, VideoEnhancement.FAST, VideoEnhancement.OFF),
            steps,
        )
        assertEquals(VideoEnhancement.LIGHT_DETAIL, VideoEnhancement.DETAIL.lighter)
    }
}
