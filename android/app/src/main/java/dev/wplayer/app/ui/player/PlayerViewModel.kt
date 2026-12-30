package dev.wplayer.app.ui.player

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.wplayer.app.data.BrowserRepository
import dev.wplayer.app.data.CacheStorage
import dev.wplayer.app.data.ExternalUriResolver
import dev.wplayer.app.data.MediaInput
import dev.wplayer.app.data.PlaybackHistoryRepository
import dev.wplayer.app.data.PlaylistRepository
import dev.wplayer.app.data.SettingsRepository
import dev.wplayer.app.data.SourceRepository
import dev.wplayer.app.data.SubtitleFontStore
import dev.wplayer.app.data.VideoFramingRepository
import dev.wplayer.app.data.folderOf
import dev.wplayer.app.data.link.LinkResolver
import dev.wplayer.app.data.model.AppSettings
import dev.wplayer.app.data.model.AspectRatio
import dev.wplayer.app.data.model.FramingMode
import dev.wplayer.app.data.model.ScaleMode
import dev.wplayer.app.data.model.VideoFraming
import dev.wplayer.app.data.model.lowered
import dev.wplayer.app.data.model.MediaButtonAction
import dev.wplayer.app.data.model.MediaEntry
import dev.wplayer.app.data.model.MediaKind
import dev.wplayer.app.data.model.MediaRef
import dev.wplayer.app.data.model.RepeatMode
import dev.wplayer.app.data.model.ResumeMode
import dev.wplayer.app.data.model.SUBTITLE_POSITION_RANGE
import dev.wplayer.app.data.model.SUBTITLE_SIZE_RANGE
import dev.wplayer.app.data.model.SeekPrecision
import dev.wplayer.app.data.model.SubtitleFont
import dev.wplayer.app.data.parentPath
import dev.wplayer.app.data.reason
import dev.wplayer.app.data.transcription.TranscriptionRepository
import dev.wplayer.app.data.transcription.WhisperModelStore
import dev.wplayer.app.di.ApplicationScope
import dev.wplayer.app.ui.common.UserError
import dev.wplayer.app.ui.common.catchingFailures
import dev.wplayer.app.ui.settings.SubtitleFontActions
import dev.wplayer.app.ui.settings.SubtitleFontsState
import dev.wplayer.core.ffi.CoreException
import dev.wplayer.core.ffi.TrackKind
import dev.wplayer.core.player.MpvEngine
import dev.wplayer.core.player.PlaybackState
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Something the player wants the user to know, shown briefly over the video. */
enum class PlayerNotice { SOFTWARE_FALLBACK, DECODER_FALLBACK, LOW_POWER_ENABLED, ENHANCEMENT_LOWERED }

data class PlayerUiState(
    val title: String = "",
    val playback: PlaybackState = PlaybackState(),
    /** Set when libmpv could not start at all (e.g. native libraries missing). */
    val engineError: String? = null,
    /** Set when the requested media could not be opened. */
    val openFailure: UserError? = null,
    val zoom: Float = 1f,
    val framingReady: Boolean = false,
    /** Changes whenever the engine is replaced; the video surface is recreated with it. */
    val engineGeneration: Int = 0,
    val notice: PlayerNotice? = null,
    /** Files that next/previous move through; empty for media from other apps. */
    val queue: List<MediaRef> = emptyList(),
    val currentPath: String? = null,
    /** Saved position the user is being asked to resume from. */
    val resumePrompt: Double? = null,
    val aspect: AspectRatio = AspectRatio.DEFAULT,
    val scale: ScaleMode = ScaleMode.FIT,
    val audioDelay: Double = 0.0,
    val hardwareDecoding: Boolean = true,
    /** The decoder draws the video itself: the screen sizes it and draws the subtitles. */
    val directOutput: Boolean = false,
    val subtitlesVisible: Boolean = true,
    /** The screen stays as it is instead of turning with the device, until the player closes. */
    val rotationLocked: Boolean = false,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    /** The last file ended with nothing to play next: the player should close. */
    val finished: Boolean = false,
)

/** A preview frame for the seek bar at [seconds]. */
data class SeekPreviewFrame(val seconds: Double, val image: Bitmap)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val engineFactory: MpvEngineFactory,
    private val browserRepository: BrowserRepository,
    private val playlistRepository: PlaylistRepository,
    private val externalUris: ExternalUriResolver,
    private val history: PlaybackHistoryRepository,
    private val videoFraming: VideoFramingRepository,
    private val settingsRepository: SettingsRepository,
    private val cacheStorage: CacheStorage,
    private val mpvEnvironment: MpvEnvironment,
    private val transcriptions: TranscriptionRepository,
    private val whisperModels: WhisperModelStore,
    private val sessions: MediaSessionHolder,
    private val audioFocus: AudioFocusController,
    private val subtitleFontStore: SubtitleFontStore,
    private val linkResolver: LinkResolver,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {
    val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.current.value)

    /** The file of the added subtitle font, for subtitles drawn without mpv. */
    fun subtitleFontFile(font: SubtitleFont): File? = subtitleFontStore.fileOf(font)

    private val subtitleFontFailed = MutableStateFlow(false)

    /** The added subtitle fonts, for choosing one in the player's settings. */
    val subtitleFonts: StateFlow<SubtitleFontsState> = combine(subtitleFontStore.fonts, subtitleFontFailed, ::SubtitleFontsState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubtitleFontsState())

    val subtitleFontActions = object : SubtitleFontActions {
        override fun add(uri: Uri) {
            viewModelScope.launch {
                subtitleFontFailed.value = try {
                    subtitleFontStore.add(uri)
                    false
                } catch (e: IOException) {
                    Log.w(TAG, "cannot add subtitle font $uri", e)
                    true
                }
            }
        }

        override fun delete(font: SubtitleFont) {
            viewModelScope.launch { subtitleFontStore.delete(font) }
        }

        override fun dismissFailure() {
            subtitleFontFailed.value = false
        }
    }

    /** The engine in use, and how its video reaches the screen. Replaced, never mutated. */
    private class EngineSlot(val engine: MpvEngine, val generation: Int, val path: VideoPath)

    /** Everything about the current viewing that is not reported by mpv. */
    private data class Session(
        val request: PlaybackRequest? = null,
        val openFailure: UserError? = null,
        val framing: VideoFraming = VideoFraming(),
        val framingMode: FramingMode? = null,
        val notice: PlayerNotice? = null,
        val queue: List<MediaRef> = emptyList(),
        val resumePrompt: Double? = null,
        val audioDelay: Double = 0.0,
        val subtitlesVisible: Boolean? = null,
        val rotationLocked: Boolean = false,
        val finished: Boolean = false,
    )

    private val engineError = MutableStateFlow<String?>(null)
    private val slot = MutableStateFlow(createSlot(VideoPath.from(settings.value), generation = 0))
    private val engine: MpvEngine? get() = slot.value?.engine
    private val session = MutableStateFlow(Session())

    private val playback = slot.flatMapLatest { it?.engine?.state ?: flowOf(PlaybackState()) }

    val uiState: StateFlow<PlayerUiState> = combine(session, playback, slot, engineError, settings) { session, playback, slot, engineError, settings ->
        val currentPath = session.request?.queuePath
        val repeat = settings.playback.repeat
        PlayerUiState(
            title = session.request?.title.orEmpty(),
            playback = playback,
            engineError = engineError,
            openFailure = session.openFailure,
            zoom = session.framing.zoom,
            framingReady = session.framingMode != null,
            engineGeneration = slot?.generation ?: 0,
            notice = session.notice,
            queue = session.queue,
            currentPath = currentPath,
            resumePrompt = session.resumePrompt,
            aspect = session.framing.aspect,
            scale = session.framing.scale,
            audioDelay = session.audioDelay,
            hardwareDecoding = slot?.path?.hardware ?: false,
            directOutput = slot?.path == VideoPath.DIRECT,
            subtitlesVisible = session.subtitlesVisible ?: settings.subtitle.showByDefault,
            rotationLocked = session.rotationLocked,
            finished = session.finished,
            hasPrevious = currentPath != null && previousInQueue(session.queue, currentPath, repeat) != null,
            hasNext = currentPath != null && if (settings.playback.shuffle) {
                session.queue.size > 1
            } else {
                nextInQueue(session.queue, currentPath, repeat, shuffle = false) != null
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PlayerUiState(engineError = engineError.value))

    private var loadJob: Job? = null
    private var framingJob: Job? = null
    private var queueJob: Job? = null
    private var queueOrigin: QueueOrigin? = null
    private var speedBeforeBoost: Double? = null
    private var resumeAnswer: CompletableDeferred<Boolean>? = null
    private var zoomChanged = false

    /** Fraction of the screen the subtitles are raised to clear the controls. */
    private var subtitleLift = 0f

    private val _subtitlePlacement = MutableStateFlow(SubtitlePlacement())

    /** What mpv was last told about subtitle position and size, for drawing them on [VideoPath.DIRECT]. */
    val subtitlePlacement: StateFlow<SubtitlePlacement> = _subtitlePlacement.asStateFlow()

    /** The surface currently shown, re-attached when the engine is replaced. */
    private var surface: Surface? = null

    /** The engine [surface] is attached to; null while there is no surface. */
    private val surfaceOwner = MutableStateFlow<MpvEngine?>(null)

    /** Playing sound only, with the player screen not visible. */
    private val inBackground = MutableStateFlow(false)

    private val sessionPlayer = MpvSessionPlayer(SessionActions())

    /** Where seek previews come from for the current file; null when they are not offered. */
    @Volatile
    private var previewUri: String? = null

    /** Preview decoding blocks; one at a time, always for the latest requested position. */
    private val previewDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var previewSession: SeekPreviewSession? = null // Touched only on previewDispatcher.
    private val previewTarget = MutableStateFlow<Double?>(null)
    private val _seekPreview = MutableStateFlow<SeekPreviewFrame?>(null)

    /** Shown above the seek bar (or the seek gesture readout) while seeking. */
    val seekPreview: StateFlow<SeekPreviewFrame?> = _seekPreview.asStateFlow()

    /** GPU milliseconds per frame for the stats overlay, while it is shown; null when the device cannot time its GPU. */
    val gpuFrameMillis: StateFlow<Double?> =
        combine(settings.map { it.screen.showStats }.distinctUntilChanged(), slot.map { it?.engine }.distinctUntilChanged()) { show, engine ->
            engine.takeIf { show }
        }.flatMapLatest { engine ->
            if (engine == null) {
                flowOf<Double?>(null)
            } else {
                flow {
                    while (true) {
                        emit(withContext(Dispatchers.IO) { engine.gpuFrameMillis() })
                        delay(GPU_TIME_POLL_MS)
                    }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _surfaceSize = MutableStateFlow<IntSize?>(null)

    /** The size mpv draws at, for the stats overlay; smaller than the screen with a lower render resolution. */
    val surfaceSize: StateFlow<IntSize?> = _surfaceSize.asStateFlow()

    /**
     * AI subtitles for the file being played. While they are being made, the
     * player reloads them as lines arrive.
     */
    val aiSubtitles: StateFlow<AiSubtitleStatus> = session.map { it.request }.distinctUntilChanged().flatMapLatest { request ->
        if (request !is PlaybackRequest.FromSource) return@flatMapLatest flowOf(AiSubtitleStatus.Unavailable)
        val model = settings.map { it.transcription.model }.distinctUntilChanged()
        combine(
            transcriptions.state(request.mediaKey),
            model.flatMapLatest { m -> whisperModels.status(m).map { m to it } },
            playback.map { it.duration }.distinctUntilChanged(),
        ) { transcription, (m, modelStatus), duration ->
            aiSubtitleStatus(transcription, m, modelStatus, transcriptions.subtitleFile(request.mediaKey) != null, duration)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AiSubtitleStatus.Unavailable)

    /** Set when the user starts AI subtitles here: the first lines then replace the current subtitles. */
    private var selectAiSubtitlesWhenShown = false

    init {
        sessions.attach(sessionPlayer)
        audioFocus.setListener(FocusActions())
        viewModelScope.launch {
            uiState.collect { sessionPlayer.update(it.toSessionSnapshot(settings.value)) }
        }
        // Hold audio focus while playing, so calls and other apps pause us (and we them).
        viewModelScope.launch {
            playback.map { it.fileLoaded && !it.paused }.distinctUntilChanged().collect { playing ->
                if (!playing) {
                    audioFocus.release()
                } else if (!audioFocus.acquire()) {
                    engine?.setPaused(true)
                }
            }
        }
        viewModelScope.launch {
            // Also applies the stored settings once they load: the first engine starts before them.
            var previous = VideoPath.from(settings.value)
            settings.map { VideoPath.from(it) }.distinctUntilChanged().collect { path ->
                // Remembering a freeze must not undo the software fallback chosen for that freeze.
                val freezeRemembered = previous == VideoPath.ZERO_COPY && path == VideoPath.COPY
                previous = path
                if (!(freezeRemembered && slot.value?.path == VideoPath.SOFTWARE)) switchVideoPath(path)
            }
        }
        viewModelScope.launch {
            slot.collectLatest { target -> if (target != null && target.path in WATCHED_PATHS) watchForFrozenVideo(target) }
        }
        // Shaders never run on direct output, where the decoder draws the picture itself.
        viewModelScope.launch {
            slot.collectLatest { target -> if (target != null && target.path != VideoPath.DIRECT) watchFrameDrops(target) }
        }
        // SD video keeps the colors as decoded (see sdColorFilter); on direct output mpv draws nothing.
        viewModelScope.launch {
            slot.collectLatest { target ->
                if (target == null || target.path == VideoPath.DIRECT) return@collectLatest
                target.engine.state.map { sdColorFilter(it.decodedWidth, it.decodedHeight, it.decodedPrimaries) }
                    .distinctUntilChanged()
                    .collect { filter -> target.engine.setProperty("vf", filter) }
            }
        }
        // Settings changed while playing apply at once; a new engine starts with them.
        viewModelScope.launch {
            var applied = mpvEnvironment.options(settings.value)
            settings.map(mpvEnvironment::options).distinctUntilChanged().collect { options ->
                options.filter { (name, value) -> applied[name] != value }.forEach { (name, value) -> engine?.setProperty(name, value) }
                applied = options
            }
        }
        viewModelScope.launch {
            settings.map { it.subtitle.position }.distinctUntilChanged().collect { applySubtitlePosition() }
        }
        viewModelScope.launch {
            settings.map { it.subtitle.sizePercent }.distinctUntilChanged().collect { size ->
                _subtitlePlacement.update { it.copy(sizePercent = size) }
            }
        }
        // Stats change many times a second; mpv reports them only while the overlay is shown.
        viewModelScope.launch {
            // Keyed by engine: a slot that only changed its decoder keeps the same one.
            combine(settings.map { it.screen.showStats }.distinctUntilChanged(), slot.map { it?.engine }.distinctUntilChanged()) { show, engine ->
                show to engine
            }.collect { (show, engine) -> engine?.observeStats(show) }
        }
        // New lines of AI subtitles being made for this file: reload them.
        viewModelScope.launch {
            aiSubtitles.map { (it as? AiSubtitleStatus.Running)?.lines }.distinctUntilChanged().filterNotNull().filter { it > 0 }.collect {
                val request = session.value.request as? PlaybackRequest.FromSource ?: return@collect
                val file = transcriptions.subtitleFile(request.mediaKey) ?: return@collect
                engine?.showGrowingSubtitle(file.path, AI_SUBTITLE_TITLE, selectAiSubtitlesWhenShown)
                selectAiSubtitlesWhenShown = false
            }
        }
        viewModelScope.launch {
            playback.map { it.fileLoaded && it.endReached }.distinctUntilChanged().filter { it }.collect { onEnded() }
        }
        // StateFlow is conflated: while one frame decodes, newer positions replace older ones.
        viewModelScope.launch(previewDispatcher) {
            previewTarget.filterNotNull().collect { seconds -> renderPreview(seconds) }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(POSITION_SAVE_INTERVAL_MS)
                if (!uiState.value.playback.paused) savePosition()
            }
        }
    }

    private fun createSlot(path: VideoPath, generation: Int): EngineSlot? =
        runCatching { EngineSlot(engineFactory.create(path, settings.value), generation, path) }
            .onFailure {
                Log.e(TAG, "libmpv failed to start", it)
                engineError.value = it.reason()
            }
            .getOrNull()

    /** Opens [newRequest] unless it is already playing (e.g. after re-delivery of the intent). */
    fun open(newRequest: PlaybackRequest) {
        if (newRequest.mediaKey == session.value.request?.mediaKey) return
        val current = slot.value ?: return
        savePosition()
        finishZoom()
        framingJob?.cancel()
        // Stop now so the old file's position can never be saved under the new key.
        current.engine.stop()
        // mpv's pause is player-wide, and reaching the end of a file sets it: start the new one playing.
        current.engine.setPaused(false)
        resumeAnswer?.cancel()
        session.update {
            it.copy(request = newRequest, framingMode = null, openFailure = null, notice = null, resumePrompt = null, audioDelay = 0.0, finished = false)
        }
        engine?.setProperty("audio-delay", "0")
        framingJob = viewModelScope.launch {
            settingsRepository.settings.map { it.screen.framingMode }.distinctUntilChanged().collectLatest { mode ->
                finishZoom()
                session.update { it.copy(framingMode = null) }
                restoreFraming(newRequest.mediaKey, mode)
            }
        }
        viewModelScope.launch {
            val playbackSettings = savedSettings().playback
            setSpeed(if (playbackSettings.keepSpeed) playbackSettings.lastSpeed else 1.0, remember = false)
        }
        loadQueue(newRequest)
        newRequest.storedRef?.let { ref -> applicationScope.launch { history.recordPlayed(ref) } }
        // A listed file keeps the name the other app gave it.
        if (newRequest is PlaybackRequest.FromUri && newRequest.folder.isEmpty()) showDisplayName(newRequest)
        load(current, newRequest)
    }

    private fun showDisplayName(request: PlaybackRequest.FromUri) {
        viewModelScope.launch {
            val name = externalUris.displayName(request.uri) ?: return@launch
            session.update { if (it.request == request) it.copy(request = request.copy(title = name)) else it }
        }
    }

    /**
     * A link's page title from its plugin replaces the address here, in the recent
     * list, and in playlists that still show the address.
     */
    private fun showLinkTitle(request: PlaybackRequest.FromLink, title: String) {
        if (title == request.title) return
        val named = request.copy(title = title)
        session.update { if (it.request == request) it.copy(request = named) else it }
        named.storedRef?.let { ref ->
            applicationScope.launch {
                history.recordPlayed(ref)
                playlistRepository.nameUnnamed(ref)
            }
        }
    }

    /** What the engine opens for [request], and the HTTP headers to open it with. */
    private class OpenedMedia(val input: MediaInput, val headers: Map<String, String> = emptyMap())

    private suspend fun mediaOf(request: PlaybackRequest): OpenedMedia = when (request) {
        is PlaybackRequest.FromSource -> OpenedMedia(MediaInput.Location(browserRepository.playbackUri(request.sourceKey, request.path)))
        is PlaybackRequest.FromUri -> OpenedMedia(externalUris.resolve(request.uri))
        is PlaybackRequest.FromLink -> {
            val link = linkResolver.resolve(request.url)
            link.title?.let { showLinkTitle(request, it) }
            OpenedMedia(MediaInput.Location(link.streamUrl), link.headers)
        }
    }

    private fun load(target: EngineSlot, request: PlaybackRequest, start: Double? = null) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            catchingFailures {
                val appSettings = savedSettings()
                session.first { it.framingMode != null }
                val from = start ?: startPosition(request, appSettings)
                val opened = mediaOf(request)
                val media = opened.input
                // Set for every file, so one link's headers never reach the next file.
                target.engine.setHttpHeaders(opened.headers)
                previewUri = (media as? MediaInput.Location)?.uri?.takeIf { request.allowsSeekPreview }
                viewModelScope.launch(previewDispatcher) { closeStalePreview() }
                // Local files are already on flash: copying them into the disk cache would only wear it.
                val cache = if (request.isLocal) "no" else mpvEnvironment.options(appSettings).getValue("cache")
                target.engine.setProperty("cache", cache)
                // Loading before the video output exists makes mpv start a decoder, then
                // tear it down and rebuild it once the surface arrives. In the background
                // (sound only) there is no surface to wait for.
                combine(surfaceOwner, inBackground) { owner, background -> owner === target.engine || background }.first { it }
                when (media) {
                    is MediaInput.Location -> target.engine.load(media.uri, from)
                    // Opened only now, so a load cancelled while waiting never leaves the file open.
                    is MediaInput.Content -> target.engine.load(externalUris.openFile(media.uri), from)
                }
                if (!awaitStartOrFallBack(target, request, from)) return@catchingFailures
                if (request is PlaybackRequest.FromSource) {
                    retryAfterReconnectIfNeeded(target.engine, request, from)
                    addSiblingSubtitles(target.engine, request)
                    showAiSubtitles(target.engine, request, select = false)
                }
            }.onFailure { fail(request, it) }
        }
    }

    /**
     * The stored settings. [settings] starts out as the defaults until the store has
     * been read, and a player opened right away must not decide on those (the resume
     * choice, kept speed and cache of the first video).
     */
    private suspend fun savedSettings(): AppSettings = settingsRepository.settings.first()

    /**
     * Previews open the file a second time, which a content URI's single file descriptor
     * does not allow, nor a link's stream, whose server may want the headers previews lack.
     */
    private val PlaybackRequest.allowsSeekPreview: Boolean
        get() = when (this) {
            is PlaybackRequest.FromSource -> true
            is PlaybackRequest.FromUri -> uri.scheme == "http" || uri.scheme == "https"
            is PlaybackRequest.FromLink -> false
        }

    /** Media on this device: device storage, or a file or content URI from another app. */
    private val PlaybackRequest.isLocal: Boolean
        get() = when (this) {
            is PlaybackRequest.FromSource -> SourceRepository.isOnDevice(sourceKey)
            is PlaybackRequest.FromUri -> uri.scheme != "http" && uri.scheme != "https"
            is PlaybackRequest.FromLink -> false
        }

    /** Where to start [request], asking the user first when the settings say so. */
    private suspend fun startPosition(request: PlaybackRequest, appSettings: AppSettings): Double? {
        val saved = history.resumePosition(request.mediaKey) ?: return null
        return when (appSettings.playback.resume) {
            ResumeMode.ALWAYS -> saved
            ResumeMode.NEVER -> null
            ResumeMode.ASK -> {
                val answer = CompletableDeferred<Boolean>()
                resumeAnswer = answer
                session.update { it.copy(resumePrompt = saved) }
                try {
                    if (answer.await()) saved else null
                } finally {
                    session.update { it.copy(resumePrompt = null) }
                    resumeAnswer = null
                }
            }
        }
    }

    /** The user's answer to [PlayerUiState.resumePrompt]. */
    fun answerResume(resume: Boolean) {
        resumeAnswer?.complete(resume)
    }

    /**
     * Some MediaCodec decoders never produce a frame and hold mpv's core
     * forever, so the engine cannot be recovered in place. If playback has not
     * started in time, replace it with a software-decoding engine and reload.
     * Returns false when the fallback took over this request.
     */
    private suspend fun awaitStartOrFallBack(target: EngineSlot, request: PlaybackRequest, start: Double?): Boolean {
        if (!target.path.hardware) return true
        val alive = withTimeoutOrNull(DECODER_STALL_TIMEOUT_MS) {
            target.engine.state.first { it.playbackStarted || it.buffering || it.error != null }
        }
        if (alive != null) return true

        Log.w(TAG, "hardware decoding stalled for ${request.mediaKey}; switching to software")
        replaceEngine(target, VideoPath.SOFTWARE, request, start, PlayerNotice.SOFTWARE_FALLBACK)
        return false
    }

    /**
     * Steps picture enhancement down while the GPU cannot draw the shaders in
     * time (see [FrameDropGuard]). The lighter preset is saved, so the next
     * video starts with it.
     */
    private suspend fun watchFrameDrops(target: EngineSlot) {
        val guard = FrameDropGuard()
        while (true) {
            delay(FRAME_DROP_CHECK_MS)
            val screen = settings.value.screen
            val state = target.engine.state.value
            val watched = screen.lowerEnhancementOnDrops && screen.lowered() != null &&
                state.playbackStarted && !state.paused && !state.buffering && !state.seeking && state.videoWidth > 0 &&
                !inBackground.value && surfaceOwner.value === target.engine
            // Shown frames are counted by their A/V sync, so only video with sound has a rate to compare.
            val withSound = state.tracks.any { it.kind == TrackKind.AUDIO && it.selected }
            val sourceFps = state.stats.containerFps.takeIf { withSound }
            val now = SystemClock.elapsedRealtime() / 1000.0
            if (guard.update(now, state.stats.droppedFrames, target.engine.presentedFrames(), sourceFps, watched)) {
                val notice = if (screen.lowPowerRendering) PlayerNotice.ENHANCEMENT_LOWERED else PlayerNotice.LOW_POWER_ENABLED
                Log.w(TAG, "frames keep dropping with ${screen.enhancement}, low-power ${screen.lowPowerRendering}; $notice")
                updateSettings { it.copy(screen = it.screen.lowered() ?: it.screen) }
                session.update { it.copy(notice = notice) }
            }
        }
    }

    /**
     * Some decoders show the first frames on the zero-copy path and then none,
     * while the sound plays on or mpv waits. Watches [target] for that and moves
     * to software decoding on a new engine; the stuck decoder is not released, and
     * TVs often have only one, so the copy path that would work cannot start now.
     * It is remembered instead, and later engines start on the copy path.
     */
    private suspend fun watchForFrozenVideo(target: EngineSlot) {
        val detector = FrozenVideoDetector()
        while (true) {
            delay(FROZEN_VIDEO_CHECK_MS)
            val state = target.engine.state.value
            // mpv counts shown frames by their A/V sync, so only video with sound can be judged.
            val playing = state.playbackStarted && !state.paused && !state.buffering && !state.seeking &&
                state.hardwareDecoder == "mediacodec" && state.tracks.any { it.kind == TrackKind.AUDIO && it.selected } &&
                !inBackground.value && surfaceOwner.value === target.engine
            if (detector.update(SystemClock.elapsedRealtime() / 1000.0, target.engine.presentedFrames(), playing)) {
                Log.w(TAG, "video froze with hwdec=${target.path.hwdec}")
                val notice = if (target.path == VideoPath.ZERO_COPY) PlayerNotice.DECODER_FALLBACK else PlayerNotice.SOFTWARE_FALLBACK
                replaceEngine(target, VideoPath.SOFTWARE, session.value.request, state.position, notice)
                if (target.path == VideoPath.ZERO_COPY) updateSettings { it.copy(playback = it.playback.copy(zeroCopyFroze = true)) }
                return
            }
        }
    }

    /**
     * Moves playback to [path]: in place when only the decoder changes, on a
     * new engine (from the current position) when the video output does too.
     */
    private fun switchVideoPath(path: VideoPath) {
        val current = slot.value ?: return
        if (path == current.path) return
        if (path.videoOutput == current.path.videoOutput) {
            current.engine.setProperty("hwdec", path.hwdec)
            slot.value = EngineSlot(current.engine, current.generation, path)
        } else {
            val state = current.engine.state.value
            replaceEngine(current, path, session.value.request, state.position.takeIf { state.fileLoaded })
        }
    }

    /**
     * Continues [request] from [start] on a new engine that uses [path]. The
     * old engine closes on its own thread, so a stuck core does not block this.
     */
    private fun replaceEngine(target: EngineSlot, path: VideoPath, request: PlaybackRequest?, start: Double?, notice: PlayerNotice? = null) {
        val replacement = createSlot(path, generation = target.generation + 1) ?: return
        val paused = target.engine.state.value.let { it.fileLoaded && it.paused }
        slot.value = replacement
        session.update { it.copy(notice = notice) }
        target.engine.close()
        applySessionTo(replacement.engine)
        if (paused) replacement.engine.setPaused(true)
        if (request != null) load(replacement, request, start)
    }

    /** Carries choices made in the player over to a replacement engine. */
    private fun applySessionTo(engine: MpvEngine) {
        val current = session.value
        applyFraming(engine, current.framing)
        current.subtitlesVisible?.let { engine.setProperty("sub-visibility", if (it) "yes" else "no") }
        engine.setSpeed(uiState.value.playback.speed)
        applySubtitlePosition()
    }

    /**
     * A server session that died while the device slept fails inside libmpv's
     * stream open. Reconnect the source once and load again.
     */
    private suspend fun retryAfterReconnectIfNeeded(engine: MpvEngine, request: PlaybackRequest.FromSource, start: Double?) {
        val outcome = engine.state.first { it.fileLoaded || it.error != null }
        if (outcome.fileLoaded) return
        Log.i(TAG, "open failed (${outcome.error}); reconnecting ${request.sourceKey}")
        browserRepository.reconnect(request.sourceKey)
        engine.load(browserRepository.playbackUri(request.sourceKey, request.path), start)
    }

    private fun fail(request: PlaybackRequest, error: Throwable) {
        Log.w(TAG, "cannot open ${request.mediaKey}", error)
        session.update { it.copy(openFailure = UserError.from(error)) }
    }

    /**
     * The subtitle picked by hand for this video last time becomes active, or else
     * the best-matching one; the rest are only listed.
     */
    private suspend fun addSiblingSubtitles(engine: MpvEngine, request: PlaybackRequest.FromSource) {
        val chosen = chosenSubtitle(request)
        val subtitles = browserRepository.siblingSubtitles(request.sourceKey, request.path).filter { it.path != chosen?.path }
        if (subtitles.isEmpty() && chosen == null) return
        engine.state.first { it.fileLoaded }
        subtitles.forEachIndexed { index, subtitle ->
            engine.addSubtitle(browserRepository.anySubtitleUri(request.sourceKey, subtitle), select = chosen == null && index == 0)
        }
        chosen?.let { engine.addSubtitle(browserRepository.anySubtitleUri(request.sourceKey, it), select = true) }
    }

    /** The remembered subtitle file, if it is still there. */
    private suspend fun chosenSubtitle(request: PlaybackRequest.FromSource): MediaEntry? {
        val path = history.chosenSubtitle(request.mediaKey) ?: return null
        val folder = parentPath(path) ?: return null
        return catchingFailures { browserRepository.list(request.sourceKey, folder) }.getOrNull()
            ?.firstOrNull { it.path == path && it.kind == MediaKind.SUBTITLE }
    }

    /** Where the subtitle file picker starts: the playing video's folder, or null for media from other apps. */
    val subtitlePickerStart: String?
        get() = (session.value.request as? PlaybackRequest.FromSource)?.let { folderOf(it.path) }

    /** Folders and subtitle files in [path] of the playing video's source. */
    suspend fun listSubtitleFolder(path: String): List<MediaEntry> {
        val request = session.value.request as? PlaybackRequest.FromSource ?: return emptyList()
        return browserRepository.subtitlePickerListing(request.sourceKey, path)
    }

    /** Adds [entry] as the active subtitle, shows subtitles and remembers it for this video. */
    fun loadSubtitleFile(entry: MediaEntry) {
        val request = session.value.request as? PlaybackRequest.FromSource ?: return
        val engine = engine ?: return
        viewModelScope.launch {
            catchingFailures { engine.addSubtitle(browserRepository.anySubtitleUri(request.sourceKey, entry), select = true) }
                .onSuccess {
                    setSubtitlesVisible(true)
                    history.rememberSubtitle(request.mediaKey, entry.path)
                }
                .onFailure { Log.w(TAG, "cannot load subtitle ${entry.path}", it) }
        }
    }

    /** Adds the AI subtitles made earlier for [request], if any; the user picks them in the panel. */
    private suspend fun showAiSubtitles(engine: MpvEngine, request: PlaybackRequest.FromSource, select: Boolean) {
        val file = transcriptions.subtitleFile(request.mediaKey) ?: return
        engine.state.first { it.fileLoaded }
        engine.showGrowingSubtitle(file.path, AI_SUBTITLE_TITLE, select)
    }

    /** Makes AI subtitles from the current position on (then the part before it), showing them as they come. */
    fun startAiSubtitles() {
        val request = session.value.request as? PlaybackRequest.FromSource ?: return
        val playback = uiState.value.playback
        val audioTrack = playback.tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.selected }?.id
        transcriptions.start(request.sourceKey, request.path, request.title, playback.position, playback.duration, audioTrack)
        selectAiSubtitlesWhenShown = true
    }

    fun cancelAiSubtitles() {
        val request = session.value.request as? PlaybackRequest.FromSource ?: return
        transcriptions.cancel(request.mediaKey)
    }

    fun downloadWhisperModel() {
        whisperModels.download(settings.value.transcription.model)
    }

    /** Loads the files around [request], in the browser's saved order, unless that list is already loaded. */
    private fun loadQueue(request: PlaybackRequest) {
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            val origin = QueueOrigin.of(request, savedSettings().browser)
            if (origin == queueOrigin) return@launch
            queueOrigin = null
            session.update { it.copy(queue = emptyList()) }
            if (origin == null) return@launch
            catchingFailures {
                when (origin) {
                    is QueueOrigin.Folder -> browserRepository.playableFiles(origin.sourceKey, origin.folder, origin.browser)
                    is QueueOrigin.Playlist -> playlistRepository.playableItems(origin.playlistId)
                    is QueueOrigin.External -> origin.files
                }
            }
                .onSuccess { files ->
                    queueOrigin = origin
                    session.update { it.copy(queue = files) }
                }
                .onFailure { Log.w(TAG, "cannot list the files around ${request.mediaKey}", it) }
        }
    }

    private fun onEnded() {
        savePosition()
        playNextOrFinish()
    }

    /** Plays the next file, or closes the player when there is none. */
    private fun playNextOrFinish() {
        val next = if (settings.value.playback.autoPlayNext) nextFile() else null
        if (next != null) play(next) else session.update { it.copy(finished = true) }
    }

    fun nextFile(): MediaRef? {
        val current = uiState.value.currentPath ?: return null
        val playback = settings.value.playback
        return nextInQueue(session.value.queue, current, playback.repeat, playback.shuffle)
    }

    fun previousFile(): MediaRef? {
        val current = uiState.value.currentPath ?: return null
        return previousInQueue(session.value.queue, current, settings.value.playback.repeat)
    }

    /**
     * Back to the start of the file, or to the previous file within the first
     * [RESTART_THRESHOLD_SECONDS], like the previous button of music players.
     */
    fun restartOrPlayPrevious() {
        val previous = previousFile().takeIf { uiState.value.playback.position < RESTART_THRESHOLD_SECONDS }
        if (previous != null) play(previous) else seekTo(0.0)
    }

    /** Plays [ref] from the current queue. */
    fun play(ref: MediaRef) {
        val queue = when (val request = session.value.request) {
            is PlaybackRequest.FromSource -> request.queue
            is PlaybackRequest.FromLink -> request.playlist ?: return
            is PlaybackRequest.FromUri -> {
                if (request.folder.isNotEmpty()) open(request.sibling(ref))
                return
            }
            null -> return
        }
        open(ref.toPlaybackRequest(queue))
    }

    fun onSurfaceCreated(surface: Surface) {
        this.surface = surface
        val current = engine
        current?.attachSurface(surface)
        surfaceOwner.value = current
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        _surfaceSize.value = IntSize(width, height)
        engine?.setSurfaceSize(width, height)
    }

    /** Ignores a stale callback from a surface that was already replaced. */
    fun onSurfaceDestroyed(surface: Surface) {
        if (surface != this.surface) return
        this.surface = null
        _surfaceSize.value = null
        surfaceOwner.value = null
        engine?.detachSurface()
    }

    fun dismissNotice() {
        session.update { it.copy(notice = null) }
    }

    fun togglePause() {
        engine?.togglePause()
    }

    /** Pauses and records the position, e.g. when the player leaves the screen. */
    fun pause() {
        engine?.setPaused(true)
        savePosition()
    }

    /** Requests the preview frame at [seconds]; the latest request wins. */
    fun showSeekPreview(seconds: Double) {
        if (previewUri != null) previewTarget.value = seconds
    }

    fun hideSeekPreview() {
        previewTarget.value = null
        _seekPreview.value = null
    }

    /** The preview of a file no longer played keeps that file open. */
    private fun closeStalePreview() {
        val stale = previewSession?.takeIf { it.uri != previewUri } ?: return
        previewSession = null
        stale.close()
    }

    private fun renderPreview(seconds: Double) {
        val uri = previewUri ?: return
        val session = previewSession?.takeIf { it.uri == uri } ?: run {
            previewSession?.close()
            SeekPreviewSession(uri, cacheStorage.seekPreviewDir).also { previewSession = it }
        }
        try {
            val frame = session.frameAt(seconds) ?: return
            // Dropped if the seek ended while it was decoding.
            if (previewTarget.value != null) _seekPreview.value = SeekPreviewFrame(seconds, frame)
        } catch (e: CoreException) {
            Log.i(TAG, "no seek preview: ${e.message}")
        }
    }

    /** The player screen is hidden but sound continues: stop decoding video until it returns. */
    fun enterBackground() {
        inBackground.value = true
        engine?.setProperty("vid", "no")
        savePosition()
    }

    fun enterForeground() {
        if (!inBackground.value) return
        inBackground.value = false
        engine?.setProperty("vid", "auto")
    }

    private val precise: Boolean get() = settings.value.playback.seekPrecision == SeekPrecision.ACCURATE

    fun seekBy(seconds: Double) {
        val playback = uiState.value.playback
        // With keep-open, mpv answers a seek past the end with the last frame, paused, and never reports the end.
        if (playback.fileLoaded && seeksPastEnd(playback.position, playback.duration, seconds)) {
            session.value.request?.mediaKey?.let { key ->
                applicationScope.launch { history.save(key, playback.duration, playback.duration) }
            }
            playNextOrFinish()
        } else {
            engine?.seekBy(seconds, precise)
        }
    }

    fun seekTo(seconds: Double) {
        engine?.seekTo(seconds, precise)
    }

    /** Sets the playback speed; with "keep speed" on it also becomes the default for the next file. */
    fun setSpeed(speed: Double, remember: Boolean = true) {
        engine?.setSpeed(speed)
        if (remember && settings.value.playback.keepSpeed) {
            updateSettings { it.copy(playback = it.playback.copy(lastSpeed = speed)) }
        }
    }

    /** Temporarily plays at [speed] while a long press is held. */
    fun beginSpeedBoost(speed: Double) {
        if (speedBeforeBoost != null) return
        speedBeforeBoost = uiState.value.playback.speed
        engine?.setSpeed(speed)
    }

    fun endSpeedBoost() {
        speedBeforeBoost?.let { engine?.setSpeed(it) }
        speedBeforeBoost = null
    }

    fun setSubtitleDelay(seconds: Double) {
        engine?.setSubtitleDelay(seconds)
    }

    fun stepSubtitle(lines: Int) {
        engine?.stepSubtitle(lines)
    }

    fun setSubtitlesVisible(visible: Boolean) {
        session.update { it.copy(subtitlesVisible = visible) }
        engine?.setProperty("sub-visibility", if (visible) "yes" else "no")
    }

    /**
     * Shows subtitles at [percent] of the default size. With [save] the size
     * is kept for the next video; without it (during a pinch) it is only shown.
     */
    fun setSubtitleSize(percent: Int, save: Boolean = true): Int {
        val clamped = percent.coerceIn(SUBTITLE_SIZE_RANGE)
        engine?.setProperty("sub-scale", (clamped / 100.0).toString())
        _subtitlePlacement.update { it.copy(sizePercent = clamped) }
        if (save) updateSettings { it.copy(subtitle = it.subtitle.copy(sizePercent = clamped)) }
        return clamped
    }

    /**
     * Moves the subtitle's bottom edge to [position] percent of the screen
     * height (100 = bottom). [save] works as in [setSubtitleSize].
     */
    fun setSubtitlePosition(position: Int, save: Boolean = true): Int {
        val clamped = position.coerceIn(SUBTITLE_POSITION_RANGE)
        engine?.setProperty("sub-pos", clamped.toString())
        _subtitlePlacement.update { it.copy(position = clamped) }
        if (save) updateSettings { it.copy(subtitle = it.subtitle.copy(position = clamped)) }
        return clamped
    }

    /**
     * Raises subtitles by [fraction] of the screen height, e.g. above the seek
     * bar while controls are shown. 0 restores the normal position.
     */
    fun setSubtitleLift(fraction: Float) {
        subtitleLift = fraction.coerceIn(0f, 0.5f)
        applySubtitlePosition()
    }

    /** Where subtitles are drawn: the user's position, kept above the controls when they show. */
    fun effectiveSubtitlePosition(): Int =
        minOf(settings.value.subtitle.position, (100 - subtitleLift * 100).roundToInt())

    private fun applySubtitlePosition() {
        val position = effectiveSubtitlePosition()
        engine?.setProperty("sub-pos", position.toString())
        _subtitlePlacement.update { it.copy(position = position) }
    }

    fun setAudioDelay(seconds: Double) {
        session.update { it.copy(audioDelay = seconds) }
        engine?.setProperty("audio-delay", seconds.toString())
    }

    /** Volume boost in percent (100 = normal); kept for the next video. */
    fun setAudioBoost(percent: Int) {
        val clamped = percent.coerceIn(100, MAX_VOLUME_PERCENT)
        updateSettings { it.copy(audio = it.audio.copy(boostPercent = clamped)) }
    }

    fun setRepeat(mode: RepeatMode) = updateSettings { it.copy(playback = it.playback.copy(repeat = mode)) }

    fun setShuffle(enabled: Boolean) = updateSettings { it.copy(playback = it.playback.copy(shuffle = enabled)) }

    /** The brightness to start with, when one was remembered. */
    suspend fun savedBrightness(): Float? =
        settingsRepository.settings.first().screen.takeIf { it.saveBrightness }?.savedBrightness

    /** Remembers the brightness set by gesture when the settings ask for it. */
    fun rememberBrightness(level: Float) {
        if (!settings.value.screen.saveBrightness) return
        updateSettings { it.copy(screen = it.screen.copy(savedBrightness = level)) }
    }

    /** Switches between the hardware and software decoder for this session. */
    fun setHardwareDecoding(enabled: Boolean) {
        val hardware = VideoPath.from(settings.value.let { it.copy(playback = it.playback.copy(hardwareDecoding = true)) })
        switchVideoPath(if (enabled) hardware else VideoPath.SOFTWARE)
    }

    fun setAspect(aspect: AspectRatio) {
        if (session.value.framingMode == null) return
        session.update { it.copy(framing = it.framing.copy(aspect = aspect)) }
        engine?.setProperty("video-aspect-override", aspect.mpvValue)
        rememberFraming()
    }

    fun setScale(scale: ScaleMode) {
        if (session.value.framingMode == null) return
        val framing = session.value.framing.copy(scale = scale, zoom = 1f)
        session.update { it.copy(framing = framing) }
        engine?.let { applyFraming(it, framing) }
        rememberFraming()
    }

    fun toggleRotationLock() {
        session.update { it.copy(rotationLocked = !it.rotationLocked) }
    }

    private fun applyFraming(engine: MpvEngine, framing: VideoFraming) {
        engine.setProperty("video-aspect-override", framing.aspect.mpvValue)
        engine.setProperty("keepaspect", if (framing.scale == ScaleMode.STRETCH) "no" else "yes")
        engine.setProperty("panscan", if (framing.scale == ScaleMode.CROP) "1.0" else "0.0")
        engine.setProperty("video-zoom", log2(framing.zoom).toString())
    }

    private suspend fun restoreFraming(key: String, mode: FramingMode) {
        val framing = catchingFailures { videoFraming.restore(mode, key, session.value.framing) }.getOrElse {
            Log.w(TAG, "cannot restore video framing", it)
            VideoFraming()
        }
        if (session.value.request?.mediaKey != key) return
        val restored = framing.copy(zoom = framing.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
        session.update { it.copy(framing = restored, framingMode = mode) }
        engine?.let { applyFraming(it, restored) }
    }

    private fun rememberFraming() {
        val current = session.value
        val mode = current.framingMode ?: return
        if (mode != FramingMode.OFF) videoFraming.remember(mode, current.request?.mediaKey ?: return, current.framing)
    }

    fun selectTrack(kind: TrackKind, id: Long?) {
        engine?.selectTrack(kind, id)
    }

    /** Cycles A-B repeat: set A, then B, then clear. */
    fun cycleAbRepeat() {
        val playback = uiState.value.playback
        when {
            playback.abLoopStart == null -> engine?.setAbLoop(playback.position, null)
            playback.abLoopEnd == null -> engine?.setAbLoop(playback.abLoopStart, playback.position)
            else -> engine?.setAbLoop(null, null)
        }
    }

    /** Multiplies the video zoom (1.0 fits the video to the screen) and returns the new scale. */
    fun zoomBy(factor: Float): Float {
        if (session.value.framingMode == null) return session.value.framing.zoom
        val scale = (session.value.framing.zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        session.update { it.copy(framing = it.framing.copy(zoom = scale)) }
        zoomChanged = true
        engine?.setProperty("video-zoom", log2(scale).toString())
        return scale
    }

    fun finishZoom() {
        if (zoomChanged) rememberFraming()
        zoomChanged = false
    }

    override fun onCleared() {
        finishZoom()
        // The preview core may still be decoding; close it after that, off the main thread.
        applicationScope.launch(previewDispatcher) { previewSession?.close() }
        savePosition()
        sessions.release()
        audioFocus.close()
        engine?.close()
    }

    /** Commands from the notification, lock screen and headset buttons. */
    private inner class SessionActions : SessionControls {
        override fun play() = engine?.setPaused(false) ?: Unit
        override fun pause() = this@PlayerViewModel.pause()
        override fun seekTo(positionMs: Long) = this@PlayerViewModel.seekTo(positionMs / 1000.0)
        override fun next() = step(forward = true)
        override fun previous() = step(forward = false)
        override fun stop() = this@PlayerViewModel.pause()

        private fun step(forward: Boolean) {
            val playback = settings.value.playback
            when (playback.mediaButtons) {
                MediaButtonAction.FILES -> (if (forward) nextFile() else previousFile())?.let(::play)
                MediaButtonAction.SEEK -> seekBy(if (forward) playback.seekForwardSeconds.toDouble() else -playback.seekBackSeconds.toDouble())
            }
        }
    }

    private inner class FocusActions : AudioFocusController.Listener {
        override fun onPause() = engine?.setPaused(true) ?: Unit
        override fun onResume() = engine?.setPaused(false) ?: Unit

        /** Another app speaks briefly (navigation, notification): play quieter meanwhile. */
        override fun onDuck(ducked: Boolean) {
            val boost = settings.value.audio.boostPercent
            engine?.setProperty("volume", (if (ducked) boost * DUCK_VOLUME else boost.toDouble()).toString())
        }
    }

    private fun PlayerUiState.toSessionSnapshot(settings: AppSettings): SessionSnapshot {
        val seekButtons = settings.playback.mediaButtons == MediaButtonAction.SEEK
        return SessionSnapshot(
            title = title,
            loaded = playback.fileLoaded,
            playing = !playback.paused,
            buffering = playback.buffering,
            ended = playback.endReached,
            positionMs = (playback.position * 1000).toLong(),
            durationMs = if (playback.duration > 0) (playback.duration * 1000).toLong() else C.TIME_UNSET,
            speed = playback.speed.toFloat(),
            hasPrevious = seekButtons || hasPrevious,
            hasNext = seekButtons || hasNext,
            seekBackMs = settings.playback.seekBackSeconds * 1000L,
            seekForwardMs = settings.playback.seekForwardSeconds * 1000L,
        )
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        applicationScope.launch { settingsRepository.update(transform) }
    }

    private fun savePosition() {
        val key = session.value.request?.mediaKey ?: return
        val playback = uiState.value.playback
        if (!playback.fileLoaded) return
        applicationScope.launch { history.save(key, playback.position, playback.duration) }
    }

    private companion object {
        const val TAG = "PlayerViewModel"
        const val POSITION_SAVE_INTERVAL_MS = 15_000L
        const val DECODER_STALL_TIMEOUT_MS = 10_000L
        const val FROZEN_VIDEO_CHECK_MS = 1_000L
        const val FRAME_DROP_CHECK_MS = 1_000L
        const val GPU_TIME_POLL_MS = 1_000L
        val WATCHED_PATHS = setOf(VideoPath.ZERO_COPY, VideoPath.COPY)
        const val DUCK_VOLUME = 0.3
        const val RESTART_THRESHOLD_SECONDS = 30.0
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 4f
    }
}
