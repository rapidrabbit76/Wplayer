package dev.wplayer.app.ui.player

/**
 * Notices picture enhancement the GPU cannot keep up with: the video output
 * then skips frames to stay in time with the sound, and keeps skipping.
 *
 * Fed about once a second with the time and mpv's count of dropped frames;
 * reports when at least [limit] frames dropped within [windowSeconds] of
 * playback. The first [graceSeconds] after playback (re)starts or after a
 * report do not count: loading shaders and seeking drop a few frames too.
 */
class FrameDropGuard(
    private val windowSeconds: Double = 10.0,
    private val limit: Long = 15,
    private val graceSeconds: Double = 5.0,
) {
    private val samples = ArrayDeque<Pair<Double, Long>>()
    private var since: Double? = null

    /** [playing] means frames are expected: playing, not paused, buffering or seeking. */
    fun update(seconds: Double, droppedFrames: Long, playing: Boolean): Boolean {
        val last = samples.lastOrNull()?.second
        if (!playing || (last != null && droppedFrames < last)) {
            samples.clear()
            since = null
            if (!playing) return false
        }
        val start = since ?: seconds.also { since = it }
        samples.addLast(seconds to droppedFrames)
        while (seconds - samples.first().first > windowSeconds) samples.removeFirst()
        if (seconds - start < graceSeconds) {
            samples.clear()
            samples.addLast(seconds to droppedFrames)
            return false
        }
        if (droppedFrames - samples.first().second < limit) return false
        samples.clear()
        since = seconds
        return true
    }
}
