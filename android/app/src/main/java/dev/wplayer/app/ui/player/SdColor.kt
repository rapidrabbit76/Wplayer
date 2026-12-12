package dev.wplayer.app.ui.player

/**
 * mpv's `vf` value for a video the decoder reports as [width]×[height] with
 * [primaries], or empty for none. [primaries] is null until mpv has reported them.
 *
 * mpv takes 480- and 576-line video without BT.709 primaries for NTSC or PAL
 * material and converts its gamut to the screen's, which dulls strong colors
 * (pure red comes out orange-tinted). Android's decoders and other players do
 * no such conversion, so the same file looked duller here than with direct
 * output. Telling mpv the primaries are BT.709 leaves the colors as decoded.
 * Other SD sizes get the filter too; it changes nothing where mpv already
 * assumes BT.709.
 */
internal fun sdColorFilter(width: Int, height: Int, primaries: String?): String {
    val standardDefinition = width in 1..<HD_WIDTH && height in 1..SD_MAX_HEIGHT
    return if (standardDefinition && primaries in SD_PRIMARIES) "format:primaries=bt.709" else ""
}

private const val HD_WIDTH = 1280
private const val SD_MAX_HEIGHT = 576

/** mpv's names for primaries a decoder may report for SD video; `auto` is none. */
private val SD_PRIMARIES = setOf("auto", "bt.601-525", "bt.601-625")
