package dev.wplayer.app.ui.player

import dev.wplayer.app.data.model.ScreenSettings
import dev.wplayer.app.data.model.Upscaler
import dev.wplayer.app.data.model.VideoEnhancement
import dev.wplayer.app.data.model.lowered
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FrameDropGuardTest {
    /**
     * Feeds one sample a second for [seconds] of a 24 fps video shown in full, and returns
     * the seconds at which the guard fired.
     */
    private fun FrameDropGuard.run(seconds: IntRange, playing: Boolean = true, drops: (Int) -> Long): List<Int> =
        seconds.filter { update(it.toDouble(), drops(it), presentedFrames = it * 24L, sourceFps = 24.0, playing = playing) }

    /** Like [run] for a 29.97 fps video of which [shownPerSecond] frames reach the screen, none counted as dropped. */
    private fun FrameDropGuard.runShowing(seconds: IntRange, shownPerSecond: Double, sourceFps: Double? = 29.97): List<Int> =
        seconds.filter { update(it.toDouble(), 0, presentedFrames = (it * shownPerSecond).toLong(), sourceFps = sourceFps, playing = true) }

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
        assertFalse(guard.update(11.0, 0, presentedFrames = 11 * 24L, sourceFps = 24.0, playing = true))
        assertEquals(emptyList<Int>(), guard.run(12..30) { 1 })
    }

    @Test
    fun `a picture shown slower than the video lowers it even without counted drops`() {
        // #69: 29.97 fps anime played at 23 to 27 fps with any shader on. Each report
        // needs the 5 s grace, then a full 10 s window: from 4 s to 14 s, then 18 s to 28 s.
        assertEquals(listOf(14, 28), FrameDropGuard().runShowing(0..30, shownPerSecond = 25.0))
    }

    @Test
    fun `a picture shown at nearly its own rate, or of unknown rate, keeps it`() {
        assertEquals(emptyList<Int>(), FrameDropGuard().runShowing(0..60, shownPerSecond = 29.5))
        assertEquals(emptyList<Int>(), FrameDropGuard().runShowing(0..60, shownPerSecond = 20.0, sourceFps = null))
        // Frames not counted at all (no sound to time them by) say nothing about the GPU.
        assertEquals(emptyList<Int>(), FrameDropGuard().runShowing(0..60, shownPerSecond = 0.0))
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

    @Test
    fun `lowering turns on low-power rendering before it takes a preset away`() {
        val start = ScreenSettings(enhancement = VideoEnhancement.SHARP, upscaler = Upscaler.SPLINE36)
        val steps = generateSequence(start) { it.lowered() }.toList()
        assertEquals(
            listOf(
                start,
                start.copy(lowPowerRendering = true),
                start.copy(lowPowerRendering = true, enhancement = VideoEnhancement.FAST),
                start.copy(lowPowerRendering = true, enhancement = VideoEnhancement.OFF),
            ),
            steps,
        )
        // Without shaders there is nothing to make room for.
        assertEquals(null, ScreenSettings(enhancement = VideoEnhancement.OFF).lowered())
    }
}
