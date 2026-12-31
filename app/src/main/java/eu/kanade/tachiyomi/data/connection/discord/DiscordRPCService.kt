// AM (DISCORD_RPC) -->
package eu.kanade.tachiyomi.data.connection.discord

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.ui.util.fastAny
import androidx.core.app.ServiceCompat
import dev.zacsweers.metro.Inject
import eu.kanade.domain.connection.service.ConnectionPreferences
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.app.di.appGraph
import mihon.core.metro.metroGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.model.Category.Companion.UNCATEGORIZED_ID
import tachiyomi.i18n.MR
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.i18n.aniyomi.AYMR
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import mihon.icons.materialsymbols.R as MaterialSymbolsR
import mihon.icons.simpleicons.R as SimpleIconsR

class DiscordRPCService : Service() {

    private val graph: AppGraph by lazy { metroGraph() }

    @Inject private lateinit var connectionPreferences: ConnectionPreferences

    override fun onCreate() {
        graph.inject(this)
        super.onCreate()

        if (!connectionPreferences.enableDiscordRPC.get()) {
            stopSelf()
            return
        }

        since = System.currentTimeMillis()
        discordScope.launch(Dispatchers.IO) {
            ipcLock.withLock {
                ensureTransportLocked(applicationContext)
            }
        }
    }

    override fun onDestroy() {
        clearActivityAndCloseAsync()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        NotificationReceiver.dismissNotification(this, Notifications.ID_DISCORD_RPC)
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        handler.removeCallbacksAndMessages(null)
        clearActivityAndCloseAsync()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        NotificationReceiver.dismissNotification(this, Notifications.ID_DISCORD_RPC)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notification(this)

        if (!connectionPreferences.enableDiscordRPC.get()) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_RESTART -> restartRPC()
        }

        return START_NOT_STICKY
    }

    private fun restartRPC() {
        discordScope.launch(Dispatchers.IO) {
            ipcLock.withLock {
                closeTransportLocked()
                lastRetryAttemptMs = 0L
                lastPushedSignature = null
                lastPushedStartSec = null
                ensureTransportLocked(applicationContext)
            }
        }
    }

    private val notificationBitmap by lazy {
        BitmapFactory.decodeResource(this.resources, R.mipmap.ic_launcher)
    }

    private fun notification(context: Context) {
        val stopIntent = NotificationReceiver.stopDiscordRPCService(context)
        val builder = context.notificationBuilder(Notifications.CHANNEL_DISCORD_RPC) {
            setLargeIcon(notificationBitmap)
            setSmallIcon(SimpleIconsR.drawable.valkyrie_resources_discord)
            setContentText(context.stringResource(AMMR.strings.pref_discord_rpc))
            setContentTitle(context.stringResource(MR.strings.app_name))
            addAction(
                MaterialSymbolsR.drawable.rounded_close,
                context.stringResource(AYMR.strings.action_stop),
                stopIntent,
            )
            setAutoCancel(false)
            setOngoing(true)
            setUsesChronometer(true)
        }

        ServiceCompat.startForeground(
            this,
            Notifications.ID_DISCORD_RPC,
            builder.build(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    companion object {

        private const val ACTION_RESTART = "${BuildConfig.APPLICATION_ID}.DISCORD_RPC_RESTART"
        private const val RETRY_INTERVAL_MS = 10_000L
        private const val PUSH_DEDUPE_INTERVAL_MS = 15_000L
        private const val TIMESTAMP_TOLERANCE_SEC = 3L
        private const val TYPE_WATCHING = 3

        private val handler = Handler(Looper.getMainLooper())
        private val job = SupervisorJob()
        internal val discordScope = CoroutineScope(Dispatchers.IO + job)

        // Single mutex serializes every connect/push/clear/close operation so
        // competing connections can never race each other.
        private val ipcLock = Mutex()

        @Volatile
        private var ipcTransport: DiscordIpcTransport? = null

        @Volatile
        private var lastRetryAttemptMs = 0L

        @Volatile
        private var lastPushedSignature: String? = null

        @Volatile
        private var lastPushedStartSec: Long? = null

        @Volatile
        private var lastPushedAtMs = 0L

        @Volatile
        private var playerActivityJob: Job? = null

        @Volatile
        private var since = 0L

        private val titlePosterCache = ConcurrentHashMap<String, String>()

        fun start(context: Context) {
            val connectionPreferences = context.appGraph.connectionPreferences
            handler.removeCallbacksAndMessages(null)
            if (connectionPreferences.enableDiscordRPC.get()) {
                if (ipcTransport?.isOpen != true) {
                    since = System.currentTimeMillis()
                    lastRetryAttemptMs = 0L
                    try {
                        context.startForegroundService(Intent(context, DiscordRPCService::class.java))
                    } catch (e: Exception) {
                        logcat(LogPriority.WARN, e) { "Unable to start DiscordRPCService from current state" }
                    }
                }
            } else {
                stop(context, delay = 0L)
            }
        }

        fun stop(context: Context, delay: Long = 30_000L) {
            val appCtx = context.applicationContext
            handler.removeCallbacksAndMessages(null)
            val doStop = {
                discordScope.launch(Dispatchers.IO) {
                    clearActivity()
                    try {
                        appCtx.stopService(Intent(appCtx, DiscordRPCService::class.java))
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e) { "Failed to stop discord rpc service" }
                    }
                }
            }
            if (delay > 0) {
                handler.postDelayed({ doStop() }, delay)
            } else {
                doStop()
            }
        }

        private fun clearActivityAndCloseAsync() {
            playerActivityJob?.cancel()
            playerActivityJob = null
            discordScope.launch(Dispatchers.IO) {
                ipcLock.withLock {
                    val current = ipcTransport
                    if (current != null && current.isOpen) {
                        runCatching { current.clearActivity() }
                    }
                    closeTransportLocked()
                    lastRetryAttemptMs = 0L
                    lastPushedSignature = null
                    lastPushedStartSec = null
                }
            }
        }

        private fun closeTransportLocked() {
            val current = ipcTransport
            ipcTransport = null
            current?.close()
        }

        private suspend fun ensureTransportLocked(context: Context): DiscordIpcTransport? {
            val existing = ipcTransport
            if (existing != null && existing.isOpen) return existing
            if (existing != null) {
                closeTransportLocked()
            }
            val now = System.currentTimeMillis()
            if (now - lastRetryAttemptMs < RETRY_INTERVAL_MS) {
                return null
            }
            lastRetryAttemptMs = now
            val appId = RICH_PRESENCE_APPLICATION_ID.toLongOrNull() ?: return null
            val connected = DiscordIpcTransport.connectOrNull(context.applicationContext, appId)
            if (connected != null) {
                ipcTransport = connected
                lastPushedSignature = null
                lastPushedStartSec = null
            }
            return connected
        }

        fun restart(context: Context) {
            val connectionPreferences = context.appGraph.connectionPreferences
            if (connectionPreferences.enableDiscordRPC.get()) {
                val restartIntent = Intent(context, DiscordRPCService::class.java).apply {
                    action = ACTION_RESTART
                }
                try {
                    context.startForegroundService(restartIntent)
                } catch (_: Exception) {
                    stop(context, 0L)
                    handler.postDelayed({ start(context) }, 500L)
                }
            }
        }

        internal var lastUsedScreen = DiscordScreen.APP
            set(value) {
                if (value !in listOf(DiscordScreen.VIDEO, DiscordScreen.WEBVIEW)) {
                    field = value
                }
            }

        @Volatile
        private var authExpiredNotified = false

        internal fun handleAuthExpired(context: Context) {
            // Kept for API compatibility; IPC transport does not use user tokens.
            if (authExpiredNotified) return
            authExpiredNotified = true
            handler.post {
                context.applicationContext.toast("Discord RPC stopped — open Discord app and try again")
            }
        }

        internal fun resetAuthExpiredFlag() {
            authExpiredNotified = false
        }

        internal suspend fun setAnimeScreen(
            context: Context,
            discordScreen: DiscordScreen,
            playerData: PlayerData = PlayerData(),
        ) {
            if (discordScreen != DiscordScreen.VIDEO) return
            lastUsedScreen = discordScreen
            updateDiscordRPC(context, playerData, discordScreen)
        }

        internal fun enqueuePlayerActivity(
            context: Context,
            playerData: PlayerData,
        ) {
            val appCtx = context.applicationContext
            playerActivityJob?.cancel()
            playerActivityJob = discordScope.launch(Dispatchers.IO) {
                setPlayerActivity(context = appCtx, playerData = playerData)
            }
        }

        internal suspend fun clearActivity() {
            handler.removeCallbacksAndMessages(null)
            playerActivityJob?.cancel()
            playerActivityJob = null
            try {
                ipcLock.withLock {
                    val current = ipcTransport
                    if (current != null && current.isOpen) {
                        if (!current.clearActivity()) {
                            closeTransportLocked()
                        }
                    }
                    lastPushedSignature = null
                    lastPushedStartSec = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Error clearing Discord IPC activity" }
            }
        }

        internal suspend fun setScreen(
            context: Context,
            discordScreen: DiscordScreen = lastUsedScreen,
            playerData: PlayerData = PlayerData(),
        ) {
            handler.removeCallbacksAndMessages(null)
            if (discordScreen != DiscordScreen.VIDEO) {
                clearActivity()
                return
            }
            updateDiscordRPC(context, playerData, discordScreen)
        }

        private suspend fun updateDiscordRPC(
            context: Context,
            playerData: PlayerData,
            discordScreen: DiscordScreen,
        ) {
            val connectionPreferences = context.appGraph.connectionPreferences
            if (!connectionPreferences.enableDiscordRPC.get()) return

            val appName = context.stringResource(MR.strings.app_name)
            val customMessage = connectionPreferences.discordCustomMessage.get()
            val showProgress = connectionPreferences.discordShowProgress.get()
            val showEpisodeTitle = connectionPreferences.discordShowEpisodeTitle.get()
            val showTimestamp = connectionPreferences.discordShowTimestamp.get()
            val showButtons = connectionPreferences.discordShowButtons.get()
            val showDownloadButton = connectionPreferences.discordShowDownloadButton.get()
            val showDiscordButton = connectionPreferences.discordShowDiscordButton.get()

            val texts = buildWatchPresenceTexts(
                animeTitle = playerData.animeTitle,
                rawEpisodeName = playerData.rawEpisodeName,
                episodeNumber = playerData.numericEpisodeNumber,
                episodeNumberFallback = playerData.episodeNumber,
                showEpisodeTitle = showEpisodeTitle,
                showProgress = showProgress,
                isPaused = playerData.paused == true,
                pausedLabel = context.stringResource(MR.strings.paused),
                customMessage = customMessage,
                fallbackAppName = appName,
                fallbackDetails = context.stringResource(discordScreen.details),
            )

            val largeImage = normalizePosterCandidateUrl(playerData.thumbnailUrl)
                ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                ?.let(::upgradePosterResolution)
                ?: SHUSHI_LOGO_URL
            val smallImage = SHUSHI_LOGO_URL

            val startSec = if (showTimestamp && playerData.paused != true) {
                (playerData.startTimestamp ?: since) / 1000L
            } else {
                null
            }
            val endSec = if (showTimestamp && playerData.paused != true && playerData.endTimestamp != null) {
                playerData.endTimestamp / 1000L
            } else {
                null
            }

            val validButtons = if (showButtons) {
                buildList {
                    if (showDownloadButton && DOWNLOAD_BUTTON_URL.startsWith("http", ignoreCase = true)) {
                        add(DOWNLOAD_BUTTON_LABEL to DOWNLOAD_BUTTON_URL)
                    }
                    if (showDiscordButton && DISCORD_BUTTON_URL.startsWith("http", ignoreCase = true)) {
                        add(DISCORD_BUTTON_LABEL to DISCORD_BUTTON_URL)
                    }
                }.take(2)
            } else {
                emptyList()
            }

            val signature = listOf(
                texts.name,
                texts.details,
                texts.state,
                texts.largeText,
                largeImage,
                playerData.paused == true,
                validButtons.joinToString(",") { "${it.first}:${it.second}" },
                endSec != null,
            ).joinToString("|")

            val activityJson: JsonObject = buildJsonObject {
                put("type", TYPE_WATCHING)
                put("name", texts.name)
                texts.details?.takeIf { it.isNotBlank() }?.let { put("details", it) }
                texts.state?.takeIf { it.isNotBlank() }?.let { put("state", it) }
                if (startSec != null) {
                    put(
                        "timestamps",
                        buildJsonObject {
                            put("start", startSec)
                            if (endSec != null && endSec > startSec) {
                                put("end", endSec)
                            }
                        },
                    )
                }
                put(
                    "assets",
                    buildJsonObject {
                        put("large_image", largeImage)
                        texts.largeText?.takeIf { it.isNotBlank() }?.let { put("large_text", it) }
                        put("small_image", smallImage)
                        put("small_text", appName)
                    },
                )
                if (validButtons.isNotEmpty()) {
                    putJsonArray("buttons") {
                        validButtons.forEach { (label, url) ->
                            add(
                                buildJsonObject {
                                    put("label", label)
                                    put("url", url)
                                },
                            )
                        }
                    }
                }
                put("instance", JsonPrimitive(true))
            }

            ipcLock.withLock {
                val now = System.currentTimeMillis()
                val sameSignature = signature == lastPushedSignature
                val sameTiming = startSec == lastPushedStartSec || (
                    startSec != null &&
                        lastPushedStartSec != null &&
                        abs(startSec - lastPushedStartSec!!) <= TIMESTAMP_TOLERANCE_SEC
                    )
                if (sameSignature && sameTiming && now - lastPushedAtMs < PUSH_DEDUPE_INTERVAL_MS && ipcTransport?.isOpen == true) {
                    return@withLock
                }

                val transport = ensureTransportLocked(context) ?: return@withLock
                if (transport.setActivity(activityJson)) {
                    lastPushedSignature = signature
                    lastPushedStartSec = startSec
                    lastPushedAtMs = now
                    logcat(LogPriority.INFO) {
                        "Discord IPC SET_ACTIVITY ok: details=${texts.details}, state=${texts.state}, largeImage=$largeImage"
                    }
                } else {
                    logcat(LogPriority.WARN) { "Discord IPC SET_ACTIVITY failed; closing transport" }
                    closeTransportLocked()
                    lastPushedSignature = null
                    lastPushedStartSec = null
                }
            }
        }

        internal suspend fun setPlayerActivity(
            context: Context,
            playerData: PlayerData = PlayerData(),
        ) {
            if (playerData.animeId == null) return
            val connectionPreferences = context.appGraph.connectionPreferences
            if (!connectionPreferences.enableDiscordRPC.get()) return

            try {
                val categories = getCategories(context, playerData.animeId)
                val discordIncognito = isIncognito(context, categories, playerData.incognitoMode)

                val animeTitle = playerData.animeTitle.takeUnless { discordIncognito }
                val rawEpisodeName = playerData.rawEpisodeName.takeUnless { discordIncognito }
                val numericEpisodeNumber = playerData.numericEpisodeNumber.takeUnless { discordIncognito }
                val episodeNumber = playerData.episodeNumber.takeUnless { discordIncognito }
                val (startTime, end) = getTimestamps(playerData)

                val animeThumbnail = if (!discordIncognito) {
                    resolveAnimePosterUrl(
                        context = context,
                        animeTitle = animeTitle,
                        primaryUrl = playerData.thumbnailUrl,
                    )
                } else {
                    null
                }

                setAnimeScreen(
                    context = context,
                    discordScreen = DiscordScreen.VIDEO,
                    playerData = PlayerData(
                        paused = playerData.paused,
                        animeTitle = animeTitle,
                        episodeNumber = episodeNumber,
                        rawEpisodeName = rawEpisodeName,
                        numericEpisodeNumber = numericEpisodeNumber,
                        thumbnailUrl = animeThumbnail,
                        startTimestamp = startTime,
                        endTimestamp = end,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Error setting player activity" }
            }
        }

        private suspend fun getCategories(context: Context, id: Long?): List<String> {
            return context.appGraph.getCategories
                .await(id!!)
                .map { it.id.toString() }
                .run { ifEmpty { plus(UNCATEGORIZED_ID.toString()) } }
        }

        private fun isIncognito(context: Context, categories: List<String>, incognitoMode: Boolean): Boolean {
            val connectionPreferences = context.appGraph.connectionPreferences
            val discordIncognitoMode = connectionPreferences.discordRPCIncognito.get()
            val incognitoCategories = connectionPreferences.discordRPCIncognitoCategories.get()
            val incognitoCategory = categories.fastAny { it in incognitoCategories }
            return discordIncognitoMode || incognitoMode || incognitoCategory
        }

        private fun getTimestamps(playerData: PlayerData): Pair<Long?, Long?> {
            if (playerData.paused == true) return Pair(null, null)
            val startTime = playerData.startTimestamp ?: System.currentTimeMillis()
            val end = playerData.endTimestamp
            return Pair(startTime, end)
        }

        private suspend fun resolveAnimePosterUrl(
            context: Context,
            animeTitle: String?,
            primaryUrl: String?,
        ): String? {
            val titleKey = animeTitle?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (titleKey != null) {
                titlePosterCache[titleKey]?.let { return it }
            }

            // Prefer AniList/MAL high-res cover art over often low-res extension thumbnails.
            if (!animeTitle.isNullOrBlank()) {
                val fallbackUrls = withTimeoutOrNull(4_000L) {
                    runCatching {
                        context.appGraph.anilistDiscoveryRepository.resolvePublicPosterUrls(animeTitle)
                    }.getOrDefault(emptyList())
                }.orEmpty()
                val highRes = fallbackUrls
                    .mapNotNull(::normalizePosterCandidateUrl)
                    .firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) }
                    ?.let(::upgradePosterResolution)
                if (highRes != null) {
                    if (titleKey != null) {
                        titlePosterCache[titleKey] = highRes
                    }
                    return highRes
                }
            }

            val cleanPrimary = normalizePosterCandidateUrl(primaryUrl)
                ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                ?.let(::upgradePosterResolution)
            if (cleanPrimary != null) {
                if (titleKey != null) {
                    titlePosterCache[titleKey] = cleanPrimary
                }
                return cleanPrimary
            }
            return null
        }

        private fun upgradePosterResolution(url: String): String {
            var upgraded = url.trim()
            if (upgraded.contains("anilist", ignoreCase = true) && upgraded.contains("/cover/")) {
                upgraded = upgraded
                    .replace("/cover/small/", "/cover/large/")
                    .replace("/cover/medium/", "/cover/large/")
            }
            if (upgraded.contains("cdn.myanimelist.net", ignoreCase = true)) {
                // Strip MAL thumbnail resize prefixes like /r/50x70/ or /r/225x320/
                upgraded = upgraded.replace(
                    Regex("""/r/\d+x\d+/images/""", RegexOption.IGNORE_CASE),
                    "/images/",
                )
                // Upgrade MAL thumbnail/regular filenames (e.g. 12345t.jpg or 12345.jpg) to large (12345l.jpg)
                if (upgraded.contains("/images/anime/", ignoreCase = true)) {
                    upgraded = upgraded.replace(
                        Regex("""(\d+)t?\.(jpg|jpeg|webp)(\?.*)?$""", RegexOption.IGNORE_CASE),
                        "$1l.$2$3",
                    )
                }
            }
            if (upgraded.contains("media.kitsu.app", ignoreCase = true) ||
                upgraded.contains("media.kitsu.io", ignoreCase = true)
            ) {
                upgraded = upgraded
                    .replace("/tiny.", "/large.")
                    .replace("/small.", "/large.")
                    .replace("/medium.", "/large.")
            }
            return upgraded
        }
    }
}
// <-- AM (DISCORD_RPC)
