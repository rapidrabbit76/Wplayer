package dev.wplayer.app.data.model

import kotlinx.serialization.Serializable

/** What a vertical swipe on one half of the screen controls. */
@Serializable
enum class VerticalSwipeAction { BRIGHTNESS, VOLUME, NONE }

/** What a double tap in the middle of the video does. */
@Serializable
enum class CenterDoubleTapAction { PICTURE_IN_PICTURE, PLAY_PAUSE, NONE }

@Serializable
data class GestureSettings(
    val leftVertical: VerticalSwipeAction = VerticalSwipeAction.BRIGHTNESS,
    val rightVertical: VerticalSwipeAction = VerticalSwipeAction.VOLUME,
    val horizontalSeek: Boolean = true,
    val doubleTapSidesSeek: Boolean = true,
    val doubleTapCenter: CenterDoubleTapAction = CenterDoubleTapAction.PICTURE_IN_PICTURE,
    val longPressSpeedUp: Boolean = true,
    val pinchZoom: Boolean = true,
    /** Two fingers swiped down enters picture-in-picture. */
    val twoFingerDownPip: Boolean = true,
    /** Two fingers swiped sideways shifts subtitle timing. */
    val twoFingerSubtitleDelay: Boolean = true,
    /**
     * Gestures that start on a shown subtitle act on it: drag up/down moves
     * it, pinch resizes it, drag sideways jumps to the previous/next line.
     */
    val subtitleGestures: Boolean = true,
)

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class AppearanceSettings(
    /** Dark by default: a video app is mostly used in dim rooms. */
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    /** Pure black dark theme, for OLED screens. */
    val pureBlack: Boolean = false,
)

/** Whether to continue a file from where it was left. */
@Serializable
enum class ResumeMode { ALWAYS, NEVER, ASK }

/** Fast lands on the nearest keyframe; accurate decodes up to the exact time. */
@Serializable
enum class SeekPrecision { FAST, ACCURATE }

@Serializable
enum class OrientationMode {
    /** Phones turn with the sensor even with the system's auto-rotate off; tablets follow the system. */
    AUTO,

    /** Turns only when the system's auto-rotate is on. */
    SENSOR,
    LANDSCAPE,
    PORTRAIT,
}

@Serializable
enum class RepeatMode { OFF, ALL, ONE }

/** What headset, Bluetooth and notification next/previous buttons do. */
@Serializable
enum class MediaButtonAction {
    /** Next and previous file in the folder or playlist. */
    FILES,

    /** Jump forward and back by the seek steps. */
    SEEK,
}

@Serializable
data class PlaybackSettings(
    val hardwareDecoding: Boolean = true,
    /** With hardware decoding, let the decoder draw onto the screen itself (TVs; see VideoPath.DIRECT). */
    val directVideoOutput: Boolean = false,
    /** Set by the player, not the user: the zero-copy path froze on this device, so start on the copy path. */
    val zeroCopyFroze: Boolean = false,
    val seekBackSeconds: Int = 10,
    val seekForwardSeconds: Int = 10,
    /** Repeated remote/keyboard seek taps add up and seek once after the last one. */
    val combineRepeatedSeeks: Boolean = false,
    /** Show the target time in the middle of the screen for remote, keyboard and double-tap seeks. */
    val showStepSeekTime: Boolean = true,
    val seekPrecision: SeekPrecision = SeekPrecision.ACCURATE,
    val longPressSpeed: Double = 2.0,
    val resume: ResumeMode = ResumeMode.ALWAYS,
    /** Keep the last playback speed for the next file (and the next launch). */
    val keepSpeed: Boolean = false,
    val lastSpeed: Double = 1.0,
    /** At the end of a file, play the next one in the folder or playlist. */
    val autoPlayNext: Boolean = true,
    val repeat: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    val autoPictureInPicture: Boolean = true,
    /** Keep playing the sound when the screen turns off or another app comes to the front. */
    val backgroundPlay: Boolean = true,
    val mediaButtons: MediaButtonAction = MediaButtonAction.FILES,
)

@Serializable
data class ScreenSettings(
    val orientation: OrientationMode = OrientationMode.AUTO,
    val framingMode: FramingMode = FramingMode.OFF,
    val globalFraming: VideoFraming = VideoFraming(),
    /** Remember brightness set by gesture for the next video. */
    val saveBrightness: Boolean = true,
    /** Window brightness 0..1 from the last gesture; null follows the system. */
    val savedBrightness: Float? = null,
    val autoHideControls: Boolean = true,
    val showClock: Boolean = false,
    /** Codec, decoder, dropped frames, bitrate and cache over the video, for checking performance. */
    val showStats: Boolean = false,
    /** GPU shaders that upscale and sharpen the picture; they only run when the video is enlarged. */
    val enhancement: VideoEnhancement = VideoEnhancement.OFF,
    /** mpv's own scaler, used without shaders and for what they leave to it. */
    val upscaler: Upscaler = Upscaler.LANCZOS,
    /** Skip mpv's costlier default rendering steps (dithering, gamma-aware scaling) to free GPU time. */
    val lowPowerRendering: Boolean = false,
    /** Draw the video smaller than the screen and let the device scale it up, so the GPU draws fewer pixels. */
    val renderResolution: RenderResolution = RenderResolution.FULL,
    /** Step [enhancement] down when the GPU keeps dropping frames with it. */
    val lowerEnhancementOnDrops: Boolean = true,
    /** Smooth the color banding of compressed gradients (skies, dark scenes). */
    val deband: Boolean = false,
    /** Blend frames to the display's refresh rate so motion does not judder; no new frames are made. */
    val smoothMotion: Boolean = false,
    /** Color adjustments to the picture mpv draws, independent of [enhancement]. */
    val color: PictureColor = PictureColor(),
)

/**
 * mpv's color controls, each from -100 to 100 with 0 leaving the picture as it
 * is. They do nothing on direct output, where the decoder draws the picture.
 */
@Serializable
data class PictureColor(
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val gamma: Int = 0,
    val hue: Int = 0,
) {
    val isNeutral: Boolean get() = this == PictureColor()
}

val PICTURE_COLOR_RANGE = -100..100

/**
 * The next cheaper settings for a GPU that keeps dropping frames: low-power
 * rendering first, since it costs the least picture, then a lighter preset.
 * Null when no shaders run, as there is nothing to make room for.
 */
fun ScreenSettings.lowered(): ScreenSettings? {
    val lighter = enhancement.lighter ?: return null
    return if (lowPowerRendering) copy(enhancement = lighter) else copy(lowPowerRendering = true)
}

/**
 * Picture enhancement presets, each a chain of mpv user shaders bundled in assets/shaders.
 * Each shader decides by itself whether it runs: the upscalers only when the picture is
 * shown larger than it is, CAS only at its own size. Every preset also upscales chroma,
 * which most video stores at half size, so it improves the picture at any size.
 */
@Serializable
enum class VideoEnhancement(val shaders: List<String>) {
    OFF(emptyList()),

    /** FSR without chroma upscaling, for TVs and projectors with slow GPUs. CAS alone would only run at the video's own size. */
    FAST(listOf("FSR.glsl", CONTRAST_ADAPTIVE_SHARPENING)),

    /** [FAST] plus chroma upscaling (CfL), which costs a few more passes. */
    SHARP(listOf(CHROMA_FROM_LUMA, "FSR.glsl", CONTRAST_ADAPTIVE_SHARPENING)),

    /** RAVU-Lite-AR, a learned luma doubler lighter than FSRCNNX, when enlarged; CAS at the video's own size. */
    LIGHT_DETAIL(listOf(CHROMA_FROM_LUMA, "ravu-lite-ar-r4.hook", CONTRAST_ADAPTIVE_SHARPENING)),

    /** FSRCNNX, a small CNN that doubles luma detail, when enlarged; CAS at the video's own size. Heavier. */
    DETAIL(listOf(CHROMA_FROM_LUMA, "FSRCNNX_x2_8-0-4-1.glsl", CONTRAST_ADAPTIVE_SHARPENING)),

    /** Anime4K mode A with the small networks: line restoration (at any size) and upscaling for animation. */
    ANIME(
        listOf(
            CHROMA_FROM_LUMA,
            "Anime4K_Clamp_Highlights.glsl",
            "Anime4K_Restore_CNN_S.glsl",
            "Anime4K_Upscale_CNN_x2_S.glsl",
            "Anime4K_AutoDownscalePre_x2.glsl",
            "Anime4K_AutoDownscalePre_x4.glsl",
            "Anime4K_Upscale_CNN_x2_S.glsl",
        ),
    ),
    ;

    /** The next cheaper preset, for a GPU that cannot keep up; null below [FAST]. */
    val lighter: VideoEnhancement?
        get() = when (this) {
            OFF -> null
            FAST -> OFF
            SHARP -> FAST
            LIGHT_DETAIL -> SHARP
            DETAIL, ANIME -> LIGHT_DETAIL
        }
}

/** mpv's built-in scalers ([mpvValue] is its `scale` option), cheapest first. */
@Serializable
enum class Upscaler(val mpvValue: String) {
    BILINEAR("bilinear"),
    BICUBIC("mitchell"),
    SPLINE36("spline36"),
    LANCZOS("lanczos"),
}

/** The size mpv draws at: [shortSide] pixels on the screen's shorter side, or the screen's own size when null. */
@Serializable
enum class RenderResolution(val shortSide: Int?) {
    FULL(null),
    P1080(1080),
    P720(720),
    P540(540),
}

/** Chroma upscaling that predicts color edges from luma (CfL), for half-size chroma (4:2:0). */
private const val CHROMA_FROM_LUMA = "CfL_Prediction_Lite.glsl"

/** AMD FidelityFX Contrast Adaptive Sharpening; runs only when the video is shown at its own size. */
private const val CONTRAST_ADAPTIVE_SHARPENING = "CAS.glsl"

@Serializable
enum class SubtitleColor(val argb: Long) {
    WHITE(0xFFFFFFFF),
    YELLOW(0xFFFFE066),
    CYAN(0xFF7FE7FF),
    GREEN(0xFF9CFF9C),
}

/** Allowed subtitle sizes, in percent of the default. */
val SUBTITLE_SIZE_RANGE = 40..300

/** Allowed subtitle positions: bottom edge in percent of the screen height. */
val SUBTITLE_POSITION_RANGE = 10..100

@Serializable
data class SubtitleSettings(
    val showByDefault: Boolean = true,
    /** Text size relative to the default, in percent. */
    val sizePercent: Int = 100,
    /** Bottom edge of the text, in percent of the screen height from the top (100 = bottom). */
    val position: Int = 100,
    val color: SubtitleColor = SubtitleColor.WHITE,
    val bold: Boolean = false,
    val outline: Boolean = true,
    val shadow: Boolean = true,
    val background: Boolean = false,
    /** ISO 639 code tried first when choosing a subtitle track; empty means any. */
    val preferredLanguage: String = "ko",
    /** Render ASS/SSA with the file's own styles rather than the settings above. */
    val assFullStyling: Boolean = true,
    val embeddedFonts: Boolean = true,
    /** A font file the user added; null for the system's Korean font. */
    val font: SubtitleFont? = null,
)

/** A font file added for subtitles, in the subtitle font folder; [family] is the name mpv asks libass for. */
@Serializable
data class SubtitleFont(val file: String, val family: String)

@Serializable
data class AudioSettings(
    /** 100 is normal volume; up to 200 amplifies quiet files. */
    val boostPercent: Int = 100,
    val preferredLanguage: String = "",
)

@Serializable
data class NetworkSettings(
    /** How far ahead of the playback position network files are read; 0 reads as far as the cache allows. */
    val readAheadSeconds: Int = 300,
    /** Seconds buffered before playback resumes after the cache ran dry. */
    val bufferSeconds: Int = 5,
    /** Network read-ahead cache, kept on disk; 0 turns the cache off. */
    val cacheMegabytes: Int = 1024,
)

@Serializable
enum class SortField { NAME, EXTENSION, DATE, SIZE }

@Serializable
enum class BrowserViewMode {
    /** Large 16:9 thumbnails in a grid, for big screens. */
    GRID,
    LIST,
}

@Serializable
data class BrowserSettings(
    val viewMode: BrowserViewMode = BrowserViewMode.GRID,
    val sortField: SortField = SortField.NAME,
    val ascending: Boolean = true,
    val foldersFirst: Boolean = true,
    val showSubtitleFiles: Boolean = false,
    val showOtherFiles: Boolean = false,
    val showHiddenFiles: Boolean = false,
    /** Show how much of each file was watched. */
    val showProgress: Boolean = true,
    val showThumbnails: Boolean = true,
    /** Opening a folder brings the entry played last into view. */
    val openAtLastPlayed: Boolean = false,
    /** On wide screens, show the parent folder next to the current one. */
    val columnView: Boolean = true,
    val folderNavigation: FolderNavigation = FolderNavigation.BOTH,
    /** The home screen's row of unfinished videos; off keeps what was watched private. */
    val showContinueWatching: Boolean = true,
    /** Once a day, on Wi-Fi while charging, index network sources' file names for instant subfolder search. */
    val backgroundIndexing: Boolean = true,
    /** Size of thumbnails in lists and of grid cells, relative to the default. */
    val thumbnailScale: Float = 1f,
    /** Folders shown as cards on the home screen, in the order they were pinned. */
    val pinnedFolders: List<PinnedFolder> = emptyList(),
    /** Folders sorted their own way instead of by [sortField], [ascending] and [foldersFirst]. */
    val folderSorts: List<FolderSort> = emptyList(),
)

/** How one folder is sorted; [path] as in [PinnedFolder]. Folders below it are not affected. */
@Serializable
data class FolderSort(
    val sourceKey: String,
    val path: String,
    val sortField: SortField = SortField.NAME,
    val ascending: Boolean = true,
    val foldersFirst: Boolean = true,
)

/** A folder of a source; [path] is in the core's `/a/b` form, relative to the source's root. */
@Serializable
data class PinnedFolder(val sourceKey: String, val path: String)

/** How the browser offers the way back up from deep folders. */
@Serializable
enum class FolderNavigation {
    BOTH,
    /** A tappable path above the list that jumps to any folder above. */
    PATH_BAR,
    /** A ".." entry at the top of the list, one folder up. */
    PARENT_ROW;

    val showsPathBar: Boolean get() = this != PARENT_ROW
    val showsParentRow: Boolean get() = this != PATH_BAR
}

/** Which way the pages of a comic book turn. */
@Serializable
enum class ComicDirection { RIGHT_TO_LEFT, LEFT_TO_RIGHT }

@Serializable
data class PictureSettings(
    /** How long each picture stays on screen in a slideshow. */
    val slideshowSeconds: Int = 3,
    /** For pictures in archives; a folder's pictures always go left to right. Right to left suits Japanese manga. */
    val comicDirection: ComicDirection = ComicDirection.RIGHT_TO_LEFT,
    /** Text size in the EPUB reader, 1.0 being the book's own. */
    val bookFontScale: Double = 1.0,
)

/** How the app looks for new versions (see UpdateRepository). */
@Serializable
data class UpdateSettings(
    /** Check once in a while when the app starts. */
    val autoCheck: Boolean = true,
    val lastCheckedAtMillis: Long = 0,
)

/** Link plugins (see LinkPluginRepository) and how links play. */
@Serializable
data class LinkSettings(
    /** Where the plugin index (`index.json`) is read from; empty until the user sets one. */
    val indexUrl: String = "",
    /** Once a day at start-up, install newer versions of the installed plugins. */
    val autoUpdate: Boolean = true,
    /** Installed plugins the user switched off, by id. */
    val disabledPlugins: Set<String> = emptySet(),
    /** The tallest stream picked when a link offers several; null takes the plugin's first. */
    val maxHeight: Int? = null,
    val lastCheckedAtMillis: Long = 0,
)

/**
 * whisper.cpp models offered for AI subtitles, from the whisper.cpp model
 * repository on Hugging Face. [sha256] checks the download.
 */
@Serializable
enum class WhisperModel(val fileName: String, val sizeBytes: Long, val sha256: String) {
    /** whisper small, 8-bit: about three times faster, weaker on Korean. */
    FAST("ggml-small-q8_0.bin", 264_464_607, "49c8fb02b65e6049d5fa6c04f81f53b867b5ec9540406812c643f177317f779f"),

    /** whisper large-v3-turbo, 5-bit: close to large-v3 quality at a fraction of its cost. */
    ACCURATE("ggml-large-v3-turbo-q5_0.bin", 574_041_195, "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2"),
}

@Serializable
data class TranscriptionSettings(
    val model: WhisperModel = WhisperModel.ACCURATE,
    /** Spoken language as an ISO 639-1 code; empty detects it. */
    val language: String = "",
)

@Serializable
data class AppSettings(
    val appearance: AppearanceSettings = AppearanceSettings(),
    val playback: PlaybackSettings = PlaybackSettings(),
    val screen: ScreenSettings = ScreenSettings(),
    val subtitle: SubtitleSettings = SubtitleSettings(),
    val audio: AudioSettings = AudioSettings(),
    val network: NetworkSettings = NetworkSettings(),
    val browser: BrowserSettings = BrowserSettings(),
    val pictures: PictureSettings = PictureSettings(),
    val gestures: GestureSettings = GestureSettings(),
    val transcription: TranscriptionSettings = TranscriptionSettings(),
    val update: UpdateSettings = UpdateSettings(),
    val links: LinkSettings = LinkSettings(),
)
