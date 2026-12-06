package dev.wplayer.app.ui.player

import androidx.compose.ui.unit.IntSize
import dev.wplayer.app.data.model.RenderResolution
import kotlin.math.roundToInt

/**
 * The buffer size for a [width]×[height] video view drawn at [resolution], keeping
 * its shape; null to draw at the view's own size.
 *
 * The target is measured against [containerShortSide], the shorter side of the
 * space the player fills, not against the view: stretch mode sizes the view to
 * that space times the zoom, and what the screen shows should keep the chosen
 * detail either way. A space already that small is left alone.
 */
internal fun renderSize(width: Int, height: Int, containerShortSide: Int, resolution: RenderResolution): IntSize? {
    val target = resolution.shortSide ?: return null
    if (width <= 0 || height <= 0 || containerShortSide <= target) return null
    val scale = target.toDouble() / containerShortSide
    return IntSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}
