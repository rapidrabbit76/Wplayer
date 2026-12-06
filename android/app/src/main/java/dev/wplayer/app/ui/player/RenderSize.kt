package dev.wplayer.app.ui.player

import androidx.compose.ui.unit.IntSize
import dev.wplayer.app.data.model.RenderResolution
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The buffer size for a [width]×[height] video view drawn at [resolution], keeping
 * its shape; null to draw at the view's own size, which a view already that small does.
 */
internal fun renderSize(width: Int, height: Int, resolution: RenderResolution): IntSize? {
    val target = resolution.shortSide ?: return null
    val shortSide = min(width, height)
    if (shortSide <= target) return null
    val scale = target.toDouble() / shortSide
    return IntSize((width * scale).roundToInt(), (height * scale).roundToInt())
}
