package dev.wplayer.app.ui.player

/**
 * Notices picture enhancement the GPU cannot keep up with. Either the video
 * output skips frames to stay in time with the sound and mpv counts them, or
 * fewer frames reach the screen than the video has without being counted
 * (#69: a 29.97 fps video shown at 23 to 27 fps).
 *
 * Fed about once a second; reports when, within [windowSeconds] of playback,
 * at least [dropLimit] frames dropped or the frames shown fell below
 * [minShownRatio] of the video's rate. The first [graceSeconds] after playback
 * (re)starts or after a report do not count: loading shaders and seeking cost
 * a few frames too.
 */
class FrameDropGuard(
    private val windowSeconds: Double = 10.0,
    private val dropLimit: Long = 15,
    private val minShownRatio: Double = 0.9,
    private val graceSeconds: Double = 5.0,
) {
    private data class Sample(val seconds: Double, val dropped: Long, val presented: Long)

    private val samples = ArrayDeque<Sample>()
    private var since: Double? = null

    /**
     * [presentedFrames] counts frames shown so far and [sourceFps] is the video's
     * own rate, null when unknown. [playing] means frames are expected: playing,
     * not paused, buffering or seeking.
     */
    fun update(seconds: Double, droppedFrames: Long, presentedFrames: Long, sourceFps: Double?, playing: Boolean): Boolean {
        val sample = Sample(seconds, droppedFrames, presentedFrames)
        val last = samples.lastOrNull()
        // Both counts start over with a new file or engine.
        if (!playing || (last != null && (droppedFrames < last.dropped || presentedFrames < last.presented))) {
            samples.clear()
            since = null
            if (!playing) return false
        }
        val start = since ?: seconds.also { since = it }
        if (seconds - start < graceSeconds) {
            samples.clear()
            samples.addLast(sample)
            return false
        }
        samples.addLast(sample)
        while (seconds - samples.first().seconds > windowSeconds) samples.removeFirst()
        val first = samples.first()
        val span = seconds - first.seconds
        val shown = presentedFrames - first.presented
        val tooSlow = sourceFps != null && sourceFps > 0 && span >= windowSeconds &&
            shown > 0 && shown / span < sourceFps * minShownRatio
        if (droppedFrames - first.dropped < dropLimit && !tooSlow) return false
        samples.clear()
        since = seconds
        return true
    }
}
