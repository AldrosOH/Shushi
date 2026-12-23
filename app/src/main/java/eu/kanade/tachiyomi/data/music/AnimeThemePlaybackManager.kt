package eu.kanade.tachiyomi.data.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import animiru.feature.mpvfiles.MpvConfig
import coil3.imageLoader
import coil3.request.ImageRequest
import eu.kanade.presentation.home.shouldPreloadNextThemeTrack
import eu.kanade.presentation.home.upgradeThemeArtworkUrl
import eu.kanade.tachiyomi.data.track.anilist.AnimeThemeSong
import eu.kanade.tachiyomi.ui.home.animeThemeSongKey
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Global singleton manager for AnimeThemes music/video playback powered by instance-based [MPV].
 *
 * FFmpeg/libmpv streams `.webm` chunks progressively from byte 0 in ~0.3–0.5s without scanning
 * to EOF, and detaching/attaching surfaces (`vo=null` <-> `vo=gpu`) keeps audio running seamlessly
 * across Video/Audio toggles, screen navigation, and background playback via [AnimeThemePlaybackService].
 */
object AnimeThemePlaybackManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mpvDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AnimeThemeMpv").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val mainHandler = Handler(Looper.getMainLooper())

    var currentAnimeId by mutableStateOf<Int?>(null)
        private set
    var animeTitle by mutableStateOf("")
        private set
    var fallbackArtworkUrl by mutableStateOf<String?>(null)
        private set
    var queue by mutableStateOf<List<AnimeThemeSong>>(emptyList())
        private set
    var currentIndex by mutableIntStateOf(-1)
        private set
    var currentSong by mutableStateOf<AnimeThemeSong?>(null)
        private set
    var activeVideoUrl by mutableStateOf<String?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var isMuted by mutableStateOf(false)
        private set
    var currentSec by mutableFloatStateOf(0f)
        private set
    var durationSec by mutableFloatStateOf(0f)
        private set
    var seekFraction by mutableFloatStateOf(0f)
        private set
    var isSeeking by mutableStateOf(false)

    private var _isLoopOne by mutableStateOf(false)
    var isLoopOne: Boolean
        get() = _isLoopOne
        set(value) {
            _isLoopOne = value
            runCatching {
                activeMpv?.setPropertyString("loop-file", if (value) "inf" else "no")
            }
        }

    var isAutoPlayEnabled by mutableStateOf(true)
    var isVideoMode by mutableStateOf(true)
        private set
    var isExpanded by mutableStateOf(false)
    var isFullscreenVideo by mutableStateOf(false)
    var videoWidth by mutableIntStateOf(0)
        private set
    var videoHeight by mutableIntStateOf(0)
        private set
    var preloadedNextUrl by mutableStateOf<String?>(null)
        private set
    var playbackErrorMessage by mutableStateOf<String?>(null)
        private set

    val hasActiveTrack: Boolean
        get() = currentSong != null
    val hasPrevious: Boolean
        get() = currentIndex > 0
    val hasNext: Boolean
        get() = currentIndex in 0 until (queue.size - 1)
    val currentSongKey: String?
        get() = currentSong?.let { songKey(it) }

    private var appContext: Context? = null
    private var urlResolver: (suspend (AnimeThemeSong) -> String?)? = null
    private val resolvedUrls = ConcurrentHashMap<String, String>()

    @Volatile
    private var activeMpv: MPV? = null
    private var activeSurface: Surface? = null
    private var activeSurfaceWidth: Int = 0
    private var activeSurfaceHeight: Int = 0

    @Volatile
    private var boundSurfaceRef: Surface? = null

    @Volatile
    private var lastBoundSurfaceSize: Pair<Int, Int>? = null

    @Volatile
    private var videoOutputEnabledForMpv = false

    @Volatile
    private var desiredPlaying = true

    @Volatile
    private var loadGeneration = 0L

    @Volatile
    private var activeMpvFileGeneration = 0L
    private val pendingStartGenerations = ArrayDeque<Long>()
    private val surfaceLock = Any()
    private val dispatchedMpvLoads = AtomicLong(0L)
    private val startedMpvLoads = AtomicLong(0L)

    @Volatile
    private var hasStartedCurrentFile = false
    private var lastSwitchElapsedMs = -10_000L
    private var dispatchJob: Job? = null
    private var resolveJob: Job? = null
    private var preloadJob: Job? = null
    private var nextPreloadStarted = false
    private var endedHandled = false
    private var resumeOnAudioFocusGain = false
    private var ducked = false

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnAudioFocusGain = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlaying) {
                    resumeOnAudioFocusGain = true
                    pauseInternal(keepNotification = true)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                ducked = true
                applyVolume()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                ducked = false
                applyVolume()
                if (resumeOnAudioFocusGain) {
                    resumeOnAudioFocusGain = false
                    play()
                }
            }
        }
    }

    private val mpvObserver = object : MPV.EventObserver {
        override fun eventProperty(property: String) = Unit

        override fun eventProperty(property: String, value: Long) {
            val eventGen = activeMpvFileGeneration
            mainHandler.post {
                if (!hasActiveTrack || eventGen != loadGeneration) return@post
                when (property) {
                    "video-params/w" -> if (value > 0L) videoWidth = value.toInt()
                    "video-params/h" -> if (value > 0L) videoHeight = value.toInt()
                }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            val eventGen = activeMpvFileGeneration
            mainHandler.post {
                if (!hasActiveTrack || eventGen != loadGeneration) return@post
                when (property) {
                    "pause" -> {
                        if (hasStartedCurrentFile) {
                            isPlaying = !value
                            if (!value) isBuffering = false
                            syncServiceState()
                        }
                    }
                    "paused-for-cache" -> {
                        if (hasStartedCurrentFile && desiredPlaying) {
                            isBuffering = value
                        }
                    }
                    "eof-reached" -> {
                        if (value && hasStartedCurrentFile && !endedHandled) {
                            handleTrackCompleted()
                        }
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: String) = Unit

        override fun eventProperty(property: String, value: Double) {
            val eventGen = activeMpvFileGeneration
            mainHandler.post {
                if (!hasActiveTrack || !hasStartedCurrentFile || eventGen != loadGeneration) return@post
                when (property) {
                    "duration" -> {
                        if (value > 0.0) {
                            durationSec = value.toFloat()
                        }
                    }
                    "time-pos" -> {
                        if (value >= 0.0 && !isSeeking) {
                            currentSec = value.toFloat()
                            if (durationSec > 0f) {
                                seekFraction = (currentSec / durationSec).coerceIn(0f, 1f)
                            }
                            if (hasNext &&
                                !nextPreloadStarted &&
                                shouldPreloadNextThemeTrack(currentSec, durationSec)
                            ) {
                                nextPreloadStarted = true
                                startPreloadNextTrack()
                            }
                        }
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: MPVNode) = Unit

        override fun event(eventId: Int, data: MPVNode) {
            if (eventId == MPV.mpvEvent.MPV_EVENT_START_FILE) {
                startedMpvLoads.incrementAndGet()
                val nextGen = synchronized(pendingStartGenerations) {
                    pendingStartGenerations.removeFirstOrNull()
                }
                if (nextGen != null) {
                    activeMpvFileGeneration = nextGen
                }
                return
            }
            val eventGen = activeMpvFileGeneration
            val endMap = if (eventId == MPV.mpvEvent.MPV_EVENT_END_FILE) data.asMap() else null
            val hasFileError = endMap?.get("file_error") != null
            val endReason = endMap?.get("reason")?.asString()
            val hasPendingStart = startedMpvLoads.get() < dispatchedMpvLoads.get()
            mainHandler.post {
                if (!hasActiveTrack) return@post
                when (eventId) {
                    MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> {
                        if (eventGen != loadGeneration) return@post
                        hasStartedCurrentFile = true
                        endedHandled = false
                        isBuffering = false
                        val mpv = activeMpv
                        if (mpv != null) {
                            runCatching {
                                val dur = mpv.getPropertyDouble("duration")
                                if (dur != null && dur > 0.0) {
                                    durationSec = dur.toFloat()
                                }
                            }
                            applyVolume()
                            runCatching {
                                mpv.setPropertyString("loop-file", if (_isLoopOne) "inf" else "no")
                            }
                            if (desiredPlaying) {
                                requestAudioFocus()
                                runCatching { mpv.setPropertyBoolean("pause", false) }
                                isPlaying = true
                            } else {
                                runCatching { mpv.setPropertyBoolean("pause", true) }
                                isPlaying = false
                            }
                            bindVideoSurfaceToMpv(mpv)
                        }
                        syncServiceState()
                    }
                    MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                        if (eventGen == loadGeneration) {
                            isBuffering = false
                        }
                    }
                    MPV.mpvEvent.MPV_EVENT_END_FILE -> {
                        if (shouldReportThemeStreamError(
                                hasFileError = hasFileError,
                                hasPendingStart = hasPendingStart,
                                reason = endReason,
                                eventGeneration = eventGen,
                                currentGeneration = loadGeneration,
                                hasStartedCurrentFile = hasStartedCurrentFile,
                                activeVideoUrl = activeVideoUrl,
                                desiredPlaying = desiredPlaying,
                            )
                        ) {
                            isBuffering = false
                            isPlaying = false
                            playbackErrorMessage = "Failed to stream anime theme"
                            syncServiceState()
                        }
                    }
                }
            }
        }
    }

    fun songKey(song: AnimeThemeSong): String = animeThemeSongKey(song)

    fun clearError() {
        playbackErrorMessage = null
    }

    fun playAnimeTrack(
        context: Context,
        animeId: Int,
        animeTitle: String,
        fallbackArtworkUrl: String?,
        songs: List<AnimeThemeSong>,
        targetSong: AnimeThemeSong,
        resolveVideoUrl: suspend (AnimeThemeSong) -> String?,
    ) {
        this.appContext = context.applicationContext
        this.urlResolver = resolveVideoUrl
        this.fallbackArtworkUrl = fallbackArtworkUrl
        val newQueue = if (songs.isEmpty()) listOf(targetSong) else songs
        newQueue.forEach { song ->
            val u = song.videoUrl
            if (!u.isNullOrBlank()) {
                resolvedUrls[songKey(song)] = u
            }
        }

        val targetKey = songKey(targetSong)
        val targetIdx = newQueue.indexOfFirst { songKey(it) == targetKey }.takeIf { it >= 0 } ?: 0

        if (currentAnimeId == animeId &&
            currentSongKey == targetKey &&
            currentSong != null &&
            playbackErrorMessage == null &&
            (hasStartedCurrentFile || isBuffering || resolveJob?.isActive == true)
        ) {
            this.queue = newQueue
            this.currentIndex = targetIdx
            this.currentSong = newQueue.getOrNull(targetIdx) ?: currentSong
            if (!isPlaying && !isBuffering && hasStartedCurrentFile) {
                play()
            }
            return
        }

        this.currentAnimeId = animeId
        this.animeTitle = animeTitle
        this.queue = newQueue
        loadSongAtIndex(index = targetIdx)
    }

    fun skipPrevious() {
        if (!hasPrevious) return
        loadSongAtIndex(index = currentIndex - 1)
    }

    fun skipNext() {
        if (!hasNext) return
        loadSongAtIndex(index = currentIndex + 1)
    }

    fun togglePlay() {
        if (isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        desiredPlaying = true
        resumeOnAudioFocusGain = false
        val mpv = activeMpv
        if (mpv != null && hasStartedCurrentFile) {
            requestAudioFocus()
            runCatching {
                if (endedHandled) {
                    mpv.command("seek", "0", "absolute")
                    currentSec = 0f
                    seekFraction = 0f
                    endedHandled = false
                }
                mpv.setPropertyBoolean("pause", false)
            }
            isPlaying = true
            isBuffering = false
            syncServiceState()
        } else {
            isPlaying = true
            if (currentSong != null && activeVideoUrl.isNullOrBlank() && currentIndex >= 0) {
                loadSongAtIndex(currentIndex)
            } else {
                syncServiceState()
            }
        }
    }

    fun pause() {
        resumeOnAudioFocusGain = false
        pauseInternal(keepNotification = true)
    }

    private fun pauseInternal(keepNotification: Boolean) {
        desiredPlaying = false
        runCatching {
            activeMpv?.setPropertyBoolean("pause", true)
        }
        isPlaying = false
        isBuffering = false
        if (keepNotification && hasActiveTrack) {
            syncServiceState()
        }
    }

    fun toggleMute() {
        isMuted = !isMuted
        applyVolume()
    }

    fun updateSeekPreview(fraction: Float) {
        isSeeking = true
        seekFraction = fraction.coerceIn(0f, 1f)
    }

    fun commitSeek() {
        val targetSec = (seekFraction * durationSec).coerceAtLeast(0f)
        seekToSec(targetSec)
        isSeeking = false
    }

    fun seekToSec(targetSec: Float) {
        seekToMs((targetSec.coerceAtLeast(0f) * 1000f).toLong())
    }

    fun seekToMs(targetMs: Long) {
        val clamped = targetMs.coerceAtLeast(0L)
        currentSec = clamped / 1000f
        if (durationSec > 0f) {
            seekFraction = (currentSec / durationSec).coerceIn(0f, 1f)
        }
        endedHandled = false
        val mpv = activeMpv
        if (mpv != null && hasStartedCurrentFile) {
            runCatching {
                mpv.command("seek", currentSec.toString(), "absolute")
            }
        }
        syncServiceState()
    }

    fun setVideoModeKeepingPlayback(video: Boolean) {
        if (isVideoMode == video) return
        isVideoMode = video
        val mpv = activeMpv ?: return
        synchronized(surfaceLock) {
            if (!video) {
                runCatching {
                    boundSurfaceRef = null
                    lastBoundSurfaceSize = null
                    videoOutputEnabledForMpv = false
                    mpv.setPropertyString("vid", "no")
                    mpv.setPropertyString("vo", "null")
                    mpv.setPropertyString("force-window", "no")
                    mpv.detachSurface()
                }
            } else {
                bindVideoSurfaceToMpv(mpv)
            }
        }
    }

    fun attachSurface(surface: Surface, width: Int = 0, height: Int = 0) {
        synchronized(surfaceLock) {
            activeSurface = surface
            if (width > 0) activeSurfaceWidth = width
            if (height > 0) activeSurfaceHeight = height
            val mpv = activeMpv ?: return
            if (isVideoMode) {
                bindVideoSurfaceToMpv(mpv)
            }
        }
    }

    fun updateSurfaceSize(surface: Surface, width: Int, height: Int) {
        synchronized(surfaceLock) {
            if (activeSurface !== surface || width <= 0 || height <= 0) return
            activeSurfaceWidth = width
            activeSurfaceHeight = height
            if (isVideoMode) {
                val targetSize = width to height
                if (lastBoundSurfaceSize != targetSize) {
                    runCatching {
                        activeMpv?.setPropertyString("android-surface-size", "${width}x$height")
                    }
                    lastBoundSurfaceSize = targetSize
                }
            }
        }
    }

    fun detachSurface(surface: Surface) {
        synchronized(surfaceLock) {
            if (activeSurface !== surface) return
            activeSurface = null
            activeSurfaceWidth = 0
            activeSurfaceHeight = 0
            activeMpv?.let { mpv ->
                runCatching {
                    boundSurfaceRef = null
                    lastBoundSurfaceSize = null
                    videoOutputEnabledForMpv = false
                    mpv.setPropertyString("vid", "no")
                    mpv.setPropertyString("vo", "null")
                    mpv.setPropertyString("force-window", "no")
                    mpv.detachSurface()
                }
            }
        }
    }

    fun expand() {
        isExpanded = true
    }

    fun collapse() {
        isFullscreenVideo = false
        isExpanded = false
    }

    fun stop() {
        loadGeneration++
        activeMpvFileGeneration = 0L
        synchronized(pendingStartGenerations) {
            pendingStartGenerations.clear()
        }
        dispatchedMpvLoads.set(0L)
        startedMpvLoads.set(0L)
        dispatchJob?.cancel()
        resolveJob?.cancel()
        preloadJob?.cancel()
        desiredPlaying = false
        hasStartedCurrentFile = false
        resumeOnAudioFocusGain = false
        lastSwitchElapsedMs = -10_000L

        val mpvToClose = synchronized(surfaceLock) {
            val currentMpv = activeMpv
            activeMpv = null
            boundSurfaceRef = null
            lastBoundSurfaceSize = null
            videoOutputEnabledForMpv = false
            if (currentMpv != null) {
                runCatching { currentMpv.setPropertyString("vid", "no") }
                runCatching { currentMpv.setPropertyString("vo", "null") }
                runCatching { currentMpv.detachSurface() }
                runCatching { currentMpv.removeObserver(mpvObserver) }
            }
            currentMpv
        }
        if (mpvToClose != null) {
            scope.launch(mpvDispatcher) {
                runCatching { mpvToClose.close() }
            }
        }

        isPlaying = false
        isBuffering = false
        isSeeking = false
        isExpanded = false
        isFullscreenVideo = false
        currentSec = 0f
        durationSec = 0f
        seekFraction = 0f
        videoWidth = 0
        videoHeight = 0
        currentSong = null
        activeVideoUrl = null
        currentIndex = -1
        queue = emptyList()
        currentAnimeId = null
        animeTitle = ""
        fallbackArtworkUrl = null
        preloadedNextUrl = null
        playbackErrorMessage = null

        abandonAudioFocus()
        appContext?.let { AnimeThemePlaybackService.stop(it) }
    }

    private fun loadSongAtIndex(index: Int) {
        val target = queue.getOrNull(index) ?: return
        val wasBuffering = isBuffering
        val hadPendingLoad = dispatchJob?.isActive == true ||
            resolveJob?.isActive == true ||
            startedMpvLoads.get() < dispatchedMpvLoads.get()
        val nowMs = SystemClock.elapsedRealtime()
        val coalesceDelayMs = computeThemeSwitchCoalesceDelayMs(
            timeSinceLastSwitchMs = nowMs - lastSwitchElapsedMs,
            previousTrackStillLoading = wasBuffering || hadPendingLoad,
        )
        lastSwitchElapsedMs = nowMs

        val gen = ++loadGeneration
        dispatchJob?.cancel()
        resolveJob?.cancel()
        preloadJob?.cancel()

        // Silence the outgoing track immediately while rapid switches settle
        if (hasStartedCurrentFile || isPlaying) {
            runCatching { activeMpv?.setPropertyBoolean("pause", true) }
        }

        currentIndex = index
        currentSong = target
        desiredPlaying = true
        hasStartedCurrentFile = false
        isPlaying = true
        isBuffering = true
        isSeeking = false
        playbackErrorMessage = null
        currentSec = 0f
        durationSec = (target.durationMs ?: 0L) / 1000f
        seekFraction = 0f
        nextPreloadStarted = false
        endedHandled = false
        preloadedNextUrl = null
        videoWidth = 0
        videoHeight = 0

        val key = songKey(target)
        val knownUrl = resolvedUrls[key] ?: target.videoUrl

        if (coalesceDelayMs > 0L) {
            activeVideoUrl = knownUrl
            dispatchJob = scope.launch {
                delay(coalesceDelayMs)
                if (gen != loadGeneration) return@launch
                executeTrackLoad(target = target, key = key, knownUrl = knownUrl, gen = gen)
            }
        } else {
            executeTrackLoad(target = target, key = key, knownUrl = knownUrl, gen = gen)
        }
    }

    private fun executeTrackLoad(
        target: AnimeThemeSong,
        key: String,
        knownUrl: String?,
        gen: Long,
    ) {
        if (gen != loadGeneration) return
        syncServiceState()

        if (!knownUrl.isNullOrBlank()) {
            activeVideoUrl = knownUrl
            startMpvStream(url = knownUrl, gen = gen)
        } else {
            activeVideoUrl = null
            resolveJob = scope.launch {
                val resolved = try {
                    urlResolver?.invoke(target)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (gen != loadGeneration) return@launch
                if (!resolved.isNullOrBlank()) {
                    resolvedUrls[key] = resolved
                    activeVideoUrl = resolved
                    startMpvStream(url = resolved, gen = gen)
                } else {
                    isBuffering = false
                    isPlaying = false
                    playbackErrorMessage = "Theme video not available on AnimeThemes"
                    syncServiceState()
                }
            }
        }
    }

    private fun ensureMpvInstance(ctx: Context): MPV? {
        activeMpv?.let { return it }
        return runCatching {
            val caFile = File(ctx.filesDir, "${MpvConfig.MPV_DIR}/cacert.pem")
            val created = MPV(ctx) {
                it.setOptionString("config", "no")
                it.setOptionString("idle", "yes")
                it.setOptionString("keep-open", "yes")
                it.setOptionString("ytdl", "no")
                it.setOptionString("force-window", "no")
                it.setOptionString("vo", "null")
                it.setOptionString("vid", "no")
                it.setOptionString("sid", "no")
                it.setOptionString("ao", "audiotrack,opensles")
                it.setOptionString("profile", "fast")
                it.setOptionString("hwdec", "mediacodec,mediacodec-copy")
                it.setOptionString("cache", "yes")
                it.setOptionString("cache-secs", "25")
                it.setOptionString("demuxer-readahead-secs", "10")
                it.setOptionString("demuxer-max-bytes", "${12 * 1024 * 1024}")
                it.setOptionString("demuxer-max-back-bytes", "${4 * 1024 * 1024}")
                it.setOptionString("network-timeout", "8")
                it.setOptionString("tls-verify", if (caFile.exists()) "yes" else "no")
                if (caFile.exists()) {
                    it.setOptionString("tls-ca-file", caFile.absolutePath)
                }
            }
            created.addObserver(mpvObserver)
            created.observeProperty("eof-reached", MPV.mpvFormat.MPV_FORMAT_FLAG)
            created.observeProperty("pause", MPV.mpvFormat.MPV_FORMAT_FLAG)
            created.observeProperty("paused-for-cache", MPV.mpvFormat.MPV_FORMAT_FLAG)
            created.observeProperty("duration", MPV.mpvFormat.MPV_FORMAT_DOUBLE)
            created.observeProperty("time-pos", MPV.mpvFormat.MPV_FORMAT_DOUBLE)
            created.observeProperty("video-params/w", MPV.mpvFormat.MPV_FORMAT_INT64)
            created.observeProperty("video-params/h", MPV.mpvFormat.MPV_FORMAT_INT64)
            activeMpv = created
            created
        }.getOrNull()
    }

    private fun startMpvStream(url: String, gen: Long) {
        val ctx = appContext ?: return
        if (gen != loadGeneration) return
        requestAudioFocus()

        scope.launch(mpvDispatcher) {
            if (gen != loadGeneration) return@launch
            val mpv = ensureMpvInstance(ctx)
            if (mpv == null) {
                mainHandler.post {
                    if (gen == loadGeneration) {
                        isBuffering = false
                        isPlaying = false
                        playbackErrorMessage = "Failed to initialize audio/video player"
                        syncServiceState()
                    }
                }
                return@launch
            }
            if (gen != loadGeneration) return@launch

            val vol = if (ducked) 25.0 else 100.0
            runCatching {
                mpv.setPropertyBoolean("mute", isMuted)
                mpv.setPropertyDouble("volume", vol)
                mpv.setPropertyString("loop-file", if (_isLoopOne) "inf" else "no")
                mpv.setPropertyBoolean("pause", !desiredPlaying)
                bindVideoSurfaceToMpv(mpv)
                synchronized(pendingStartGenerations) {
                    pendingStartGenerations.addLast(gen)
                }
                dispatchedMpvLoads.incrementAndGet()
                mpv.command("loadfile", url, "replace")
            }.onFailure {
                synchronized(pendingStartGenerations) {
                    pendingStartGenerations.remove(gen)
                }
                mainHandler.post {
                    if (gen == loadGeneration) {
                        isBuffering = false
                        isPlaying = false
                        playbackErrorMessage = "Failed to stream anime theme"
                        syncServiceState()
                    }
                }
            }
        }
    }

    private fun bindVideoSurfaceToMpv(mpv: MPV) {
        synchronized(surfaceLock) {
            val surface = activeSurface
            if (isVideoMode && surface != null && surface.isValid) {
                val targetSize = if (activeSurfaceWidth > 0 && activeSurfaceHeight > 0) {
                    activeSurfaceWidth to activeSurfaceHeight
                } else {
                    null
                }
                runCatching {
                    if (boundSurfaceRef !== surface) {
                        mpv.attachSurface(surface)
                        boundSurfaceRef = surface
                        lastBoundSurfaceSize = null
                    }
                    if (targetSize != null && lastBoundSurfaceSize != targetSize) {
                        mpv.setPropertyString("android-surface-size", "${targetSize.first}x${targetSize.second}")
                        lastBoundSurfaceSize = targetSize
                    }
                    if (!videoOutputEnabledForMpv) {
                        mpv.setPropertyString("force-window", "yes")
                        mpv.setPropertyString("vo", "gpu")
                        mpv.setPropertyString("vid", "auto")
                        videoOutputEnabledForMpv = true
                    }
                }
            } else if (videoOutputEnabledForMpv || boundSurfaceRef != null) {
                runCatching {
                    boundSurfaceRef = null
                    lastBoundSurfaceSize = null
                    videoOutputEnabledForMpv = false
                    mpv.setPropertyString("vid", "no")
                    mpv.setPropertyString("vo", "null")
                    mpv.setPropertyString("force-window", "no")
                    mpv.detachSurface()
                }
            }
        }
    }

    private fun handleTrackCompleted() {
        val mpv = activeMpv ?: return
        if (_isLoopOne) {
            endedHandled = false
            runCatching {
                mpv.command("seek", "0", "absolute")
                mpv.setPropertyBoolean("pause", false)
            }
            isPlaying = true
            syncServiceState()
        } else if (isAutoPlayEnabled && hasNext) {
            endedHandled = true
            skipNext()
        } else {
            endedHandled = true
            isPlaying = false
            desiredPlaying = false
            if (durationSec > 0f) {
                currentSec = durationSec
                seekFraction = 1f
            }
            syncServiceState()
        }
    }

    private fun startPreloadNextTrack() {
        val nextSong = queue.getOrNull(currentIndex + 1) ?: return
        val ctx = appContext ?: return
        upgradeThemeArtworkUrl(nextSong.artworkUrl)?.let { artUrl ->
            ctx.imageLoader.enqueue(ImageRequest.Builder(ctx).data(artUrl).build())
        }

        val capturedGen = loadGeneration
        val nextKey = songKey(nextSong)
        preloadJob?.cancel()
        preloadJob = scope.launch {
            val url = resolvedUrls[nextKey] ?: nextSong.videoUrl ?: try {
                urlResolver?.invoke(nextSong)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (capturedGen != loadGeneration || url.isNullOrBlank()) return@launch
            resolvedUrls[nextKey] = url
            preloadedNextUrl = url
        }
    }

    private fun applyVolume() {
        val mpv = activeMpv ?: return
        val vol = if (ducked) 25.0 else 100.0
        runCatching {
            mpv.setPropertyBoolean("mute", isMuted)
            mpv.setPropertyDouble("volume", vol)
        }
    }

    private fun requestAudioFocus() {
        val ctx = appContext ?: return
        val am = audioManager ?: (ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager).also {
            audioManager = it
        } ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build(),
                )
                .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                .build()
                .also { audioFocusRequest = it }
            runCatching { am.requestAudioFocus(req) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN,
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { req -> runCatching { am.abandonAudioFocusRequest(req) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(audioFocusListener) }
        }
    }

    private fun syncServiceState() {
        val ctx = appContext ?: return
        if (hasActiveTrack) {
            AnimeThemePlaybackService.startOrUpdate(ctx)
        }
    }
}

internal fun computeThemeSwitchCoalesceDelayMs(
    timeSinceLastSwitchMs: Long,
    previousTrackStillLoading: Boolean,
    rapidWindowMs: Long = 350L,
    coalesceDelayMs: Long = 180L,
): Long {
    if (previousTrackStillLoading) return coalesceDelayMs
    if (timeSinceLastSwitchMs in 0L until rapidWindowMs) return coalesceDelayMs
    return 0L
}

internal fun shouldReportThemeStreamError(
    hasFileError: Boolean,
    hasPendingStart: Boolean = false,
    reason: String? = "error",
    eventGeneration: Long,
    currentGeneration: Long,
    hasStartedCurrentFile: Boolean,
    activeVideoUrl: String?,
    desiredPlaying: Boolean,
): Boolean {
    if (!hasFileError || hasPendingStart) return false
    if (reason != null && reason != "error") return false
    if (eventGeneration != currentGeneration) return false
    return !hasStartedCurrentFile && !activeVideoUrl.isNullOrBlank() && desiredPlaying
}
