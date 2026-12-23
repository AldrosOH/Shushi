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
import eu.kanade.tachiyomi.data.connection.ConnectionManager
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.app.di.appGraph
import mihon.core.metro.metroGraph
import okhttp3.OkHttpClient
import okhttp3.Request
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.model.Category.Companion.UNCATEGORIZED_ID
import tachiyomi.i18n.MR
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.i18n.aniyomi.AYMR
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import mihon.icons.materialsymbols.R as MaterialSymbolsR
import mihon.icons.simpleicons.R as SimpleIconsR

class DiscordRPCService : Service() {

    private val graph: AppGraph by lazy { metroGraph() }

    @Inject private lateinit var connectionManager: ConnectionManager

    @Inject private lateinit var connectionPreferences: ConnectionPreferences

    override fun onCreate() {
        graph.inject(this)
        super.onCreate()

        val token = sanitizeDiscordToken(connectionPreferences.connectionToken(connectionManager.discord).get())
        if (token.isBlank()) {
            connectionPreferences.enableDiscordRPC.set(false)
            stopSelf()
            return
        }

        val status = when (connectionPreferences.discordRPCStatus.get()) {
            -1 -> "dnd"
            0 -> "idle"
            else -> "online"
        }

        try {
            rpc = DiscordRPC(
                token = token,
                status = status,
                onAuthFailed = { handleAuthExpired(applicationContext) },
            )
            try {
                discordScope.launch(Dispatchers.IO) {
                    if (playerActivityJob?.isActive != true) {
                        rpc?.clearRPC()
                    }
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to clear initial activity" }
                stopSelf()
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to initialize discord rpc" }
            connectionPreferences.enableDiscordRPC.set(false)
            stopSelf()
        }
    }

    override fun onDestroy() {
        clearActivityAndCloseSync()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        NotificationReceiver.dismissNotification(this, Notifications.ID_DISCORD_RPC)
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        handler.removeCallbacksAndMessages(null)
        clearActivityAndCloseSync()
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

        val token = sanitizeDiscordToken(connectionPreferences.connectionToken(connectionManager.discord).get())
        if (!connectionPreferences.enableDiscordRPC.get() || token.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_RESTART -> restartRPC()
        }

        return START_NOT_STICKY
    }

    private fun restartRPC() {
        try {
            // Close existing RPC connection
            rpc?.closeRPC()
            rpc = null

            // Get fresh token and status
            val token = sanitizeDiscordToken(connectionPreferences.connectionToken(connectionManager.discord).get())
            if (token.isBlank()) {
                stopSelf()
                return
            }

            val status = when (connectionPreferences.discordRPCStatus.get()) {
                -1 -> "dnd"
                0 -> "idle"
                else -> "online"
            }

            // Reinitialize RPC
            rpc = DiscordRPC(
                token = token,
                status = status,
                onAuthFailed = { handleAuthExpired(applicationContext) },
            )
            discordScope.launch(Dispatchers.IO) {
                if (playerActivityJob?.isActive != true) {
                    rpc?.clearRPC()
                }
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to restart discord rpc" }
            stopSelf()
        }
    }

    /**
     * Bitmap of the app for notifications.
     */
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

        @Volatile
        private var rpc: DiscordRPC? = null
        private val handler = Handler(Looper.getMainLooper())
        private val job = SupervisorJob()
        internal val discordScope = CoroutineScope(Dispatchers.IO + job)
        @Volatile
        private var playerActivityJob: Job? = null

        private const val ACTION_RESTART = "${BuildConfig.APPLICATION_ID}.DISCORD_RPC_RESTART"

        fun start(context: Context) {
            val connectionManager = context.appGraph.connectionManager
            val connectionPreferences = context.appGraph.connectionPreferences

            handler.removeCallbacksAndMessages(null)
            val token = sanitizeDiscordToken(connectionPreferences.connectionToken(connectionManager.discord).get())
            if (connectionPreferences.enableDiscordRPC.get()) {
                if (token.isBlank()) {
                    connectionPreferences.enableDiscordRPC.set(false)
                } else if (rpc == null) {
                    since = System.currentTimeMillis()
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

        fun stop(context: Context, delay: Long = 30000L) {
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

        private fun clearActivityAndCloseSync() {
            playerActivityJob?.cancel()
            playerActivityJob = null
            val currentRpc = rpc
            rpc = null
            if (currentRpc != null) {
                discordScope.launch(Dispatchers.IO) {
                    try {
                        if (currentRpc.isConnected()) {
                            withTimeoutOrNull(400L) {
                                currentRpc.clearRPC()
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    } finally {
                        currentRpc.closeRPC()
                    }
                }
            }
        }

        fun restart(context: Context) {
            val connectionManager = context.appGraph.connectionManager
            val connectionPreferences = context.appGraph.connectionPreferences

            val token = sanitizeDiscordToken(connectionPreferences.connectionToken(connectionManager.discord).get())
            if (connectionPreferences.enableDiscordRPC.get() && token.isNotBlank()) {
                if (rpc == null) {
                    start(context)
                    return
                }
                val restartIntent = Intent(context, DiscordRPCService::class.java).apply {
                    action = ACTION_RESTART
                }
                try {
                    context.startForegroundService(restartIntent)
                } catch (_: Exception) {
                    // Fallback to stop/start if service isn't running
                    stop(context, 0L)
                    handler.postDelayed({ start(context) }, 1000L)
                }
            } else if (token.isBlank()) {
                connectionPreferences.enableDiscordRPC.set(false)
            }
        }

        private var since = 0L

        internal var lastUsedScreen = DiscordScreen.APP
            set(value) {
                // Only update if the new screen is not a media/webview screen
                if (value !in listOf(DiscordScreen.VIDEO, DiscordScreen.WEBVIEW)) {
                    field = value
                }
            }

        private val externalAssetCache = ConcurrentHashMap<String, String>()
        private val titlePosterAssetCache = ConcurrentHashMap<String, String>()

        @Volatile
        private var authExpiredNotified = false

        internal fun handleAuthExpired(context: Context) {
            if (authExpiredNotified) return
            authExpiredNotified = true
            val appCtx = context.applicationContext
            val connectionPreferences = appCtx.appGraph.connectionPreferences
            val connectionManager = appCtx.appGraph.connectionManager
            connectionPreferences.enableDiscordRPC.set(false)
            playerActivityJob?.cancel()
            playerActivityJob = null
            rpc?.closeRPC()
            rpc = null
            handler.post {
                appCtx.toast("Discord RPC stopped — session may need re-authentication in Settings > Connections")
                stop(appCtx, delay = 0L)
            }
        }

        internal fun resetAuthExpiredFlag() {
            authExpiredNotified = false
        }

        @Volatile
        private var shushiLogoReachable: Boolean? = null
        private val json = Json {
            encodeDefaults = true
            allowStructuredMapKeys = true
            ignoreUnknownKeys = true
        }

        private const val TAG = "DiscordRPCService"

        internal suspend fun setAnimeScreen(
            context: Context,
            discordScreen: DiscordScreen,
            playerData: PlayerData = PlayerData(),
        ) {
            if (discordScreen != DiscordScreen.VIDEO) return
            lastUsedScreen = discordScreen

            if (rpc == null) return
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
                rpc?.clearRPC()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Error clearing Discord activity" }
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
            sinceTime: Long = since,
        ) {
            val connectionPreferences = context.appGraph.connectionPreferences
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

            val rpcExternalAsset = getRPCExternalAsset(context)
            val smallImage = withTimeoutOrNull(8_000L) {
                resolveShushiLogoAsset(rpcExternalAsset)
            }
            val largeImage = normalizeDiscordAssetUri(playerData.thumbnailUrl)
                ?: smallImage
                ?: resolveScreenImageAsset(rpcExternalAsset, discordScreen.imageUrl)
            logcat(LogPriority.INFO) {
                "updateDiscordRPC: details=${texts.details}, state=${texts.state}, largeImage=${largeImage != null}, smallImage=${smallImage != null}"
            }

            val timestamps = when {
                !showTimestamp -> null
                playerData.paused == true -> null
                playerData.startTimestamp != null && playerData.endTimestamp != null -> {
                    DiscordActivity.Timestamps(
                        start = playerData.startTimestamp,
                        end = playerData.endTimestamp,
                    )
                }
                else -> DiscordActivity.Timestamps(start = playerData.startTimestamp ?: since)
            }

            val validButtons = if (showButtons) {
                buildList {
                    if (showDownloadButton && DOWNLOAD_BUTTON_URL.startsWith("http", ignoreCase = true)) {
                        add(DOWNLOAD_BUTTON_LABEL to DOWNLOAD_BUTTON_URL)
                    }
                    if (showDiscordButton && DISCORD_BUTTON_URL.startsWith("http", ignoreCase = true)) {
                        add(DISCORD_BUTTON_LABEL to DISCORD_BUTTON_URL)
                    }
                }
            } else {
                emptyList()
            }
            val buttons = validButtons.map { it.first }.takeIf { it.isNotEmpty() }
            val metadata = validButtons.takeIf { it.isNotEmpty() }?.let { list ->
                DiscordActivity.Metadata(
                    buttonUrls = list.map { it.second },
                )
            }

            val currentRpc = rpc ?: return
            currentRpc.updateRPC(
                activity = DiscordActivity(
                    name = texts.name,
                    details = texts.details,
                    state = texts.state,
                    type = 3,
                    timestamps = timestamps,
                    assets = DiscordActivity.Assets(
                        largeImage = largeImage,
                        largeText = texts.largeText,
                        smallImage = smallImage,
                        smallText = if (smallImage != null) appName else null,
                    ),
                    buttons = buttons,
                    metadata = metadata,
                ),
                since = sinceTime,
            )
        }

        internal suspend fun setPlayerActivity(
            context: Context,
            playerData: PlayerData = PlayerData(),
        ) {
            if (playerData.animeId == null) return

            if (rpc == null) {
                val connectionPreferences = context.appGraph.connectionPreferences
                val token = sanitizeDiscordToken(
                    connectionPreferences.connectionToken(context.appGraph.connectionManager.discord).get(),
                )
                if (connectionPreferences.enableDiscordRPC.get() && token.isNotBlank()) {
                    withContext(Dispatchers.Main) {
                        start(context.applicationContext)
                    }
                    repeat(30) {
                        if (rpc != null) return@repeat
                        kotlinx.coroutines.delay(150L)
                    }
                }
            }
            if (rpc == null) return

            try {
                val categories = getCategories(context, playerData.animeId)
                val discordIncognito = isIncognito(context, categories, playerData.incognitoMode)

                val animeTitle = playerData.animeTitle.takeUnless { discordIncognito }
                val rawEpisodeName = playerData.rawEpisodeName.takeUnless { discordIncognito }
                val numericEpisodeNumber = playerData.numericEpisodeNumber.takeUnless { discordIncognito }
                val episodeNumber = playerData.episodeNumber.takeUnless { discordIncognito }
                val (startTime, end) = getTimestamps(playerData)

                withContext(Dispatchers.IO) {
                    val rpcExternalAsset = getRPCExternalAsset(context)
                    val animeThumbnail = if (!discordIncognito) {
                        resolveAnimePosterAsset(
                            context = context,
                            discordRpcExternalAsset = rpcExternalAsset,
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
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Error setting player activity" }
            }
        }

        // Helper functions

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

        private suspend fun getRPCExternalAsset(context: Context): DiscordRPCExternalAsset {
            val connectionManager = context.appGraph.connectionManager
            val connectionPreferences = context.appGraph.connectionPreferences
            return DiscordRPCExternalAsset(
                applicationId = RICH_PRESENCE_APPLICATION_ID,
                token = sanitizeDiscordToken(connectionPreferences.connectionToken(connectionManager.discord).get()),
                client = DiscordRPCExternalAsset.defaultClient,
                json = json,
            )
        }

        private suspend fun resolveScreenImageAsset(
            discordRpcExternalAsset: DiscordRPCExternalAsset,
            imageUrl: String,
        ): String? {
            return if (imageUrl.startsWith("http://", ignoreCase = true) ||
                imageUrl.startsWith("https://", ignoreCase = true)
            ) {
                resolveDiscordExternalAsset(discordRpcExternalAsset, imageUrl)
            } else {
                normalizeDiscordAssetUri(imageUrl)
            }
        }

        private suspend fun resolveShushiLogoAsset(
            discordRpcExternalAsset: DiscordRPCExternalAsset,
        ): String? {
            // Do not cache transient HEAD failures as permanent `false`; resolve directly via Discord external-assets
            // (which already caches successful `mp:` URIs in `externalAssetCache`).
            val resolved = resolveDiscordExternalAsset(discordRpcExternalAsset, SHUSHI_LOGO_URL)
            if (resolved == null) {
                logcat(LogPriority.WARN) { "Failed to resolve Shushi logo external asset from $SHUSHI_LOGO_URL" }
            }
            return resolved
        }

        private suspend fun checkPublicUrlReachable(client: OkHttpClient, url: String): Boolean {
            return try {
                val request = Request.Builder().url(url).head().build()
                client.newCall(request).await().use { it.isSuccessful }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }

        private suspend fun resolveAnimePosterAsset(
            context: Context,
            discordRpcExternalAsset: DiscordRPCExternalAsset,
            animeTitle: String?,
            primaryUrl: String?,
        ): String? {
            val cleanPrimary = normalizePosterCandidateUrl(primaryUrl)
            if (cleanPrimary != null) {
                resolveDiscordExternalAsset(discordRpcExternalAsset, cleanPrimary)?.let { resolved ->
                    animeTitle?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { key ->
                        titlePosterAssetCache[key] = resolved
                    }
                    return resolved
                }
            }

            val titleKey = animeTitle?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (titleKey != null) {
                titlePosterAssetCache[titleKey]?.let { return it }
            }

            val fallbackUrls = if (!animeTitle.isNullOrBlank()) {
                withTimeoutOrNull(4_000L) {
                    runCatching {
                        context.appGraph.anilistDiscoveryRepository.resolvePublicPosterUrls(animeTitle)
                    }.getOrDefault(emptyList())
                }.orEmpty()
            } else {
                emptyList()
            }

            val candidates = buildPosterAssetCandidates(primaryUrl = null, fallbackUrls = fallbackUrls)
            for (candidate in candidates) {
                val resolved = resolveDiscordExternalAsset(discordRpcExternalAsset, candidate)
                if (resolved != null) {
                    if (titleKey != null) {
                        titlePosterAssetCache[titleKey] = resolved
                    }
                    return resolved
                }
            }
            return null
        }

        private suspend fun resolveDiscordExternalAsset(
            discordRpcExternalAsset: DiscordRPCExternalAsset,
            imageUrl: String?,
        ): String? {
            val cleanUrl = normalizePosterCandidateUrl(imageUrl) ?: return null
            if (cleanUrl.startsWith("mp:")) return cleanUrl
            externalAssetCache[cleanUrl]?.let { return it }

            return try {
                val resolved = extractDiscordExternalAssetUri(discordRpcExternalAsset.getDiscordUri(cleanUrl))
                if (resolved != null) {
                    externalAssetCache[cleanUrl] = resolved
                }
                resolved
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Error getting Discord URI for $cleanUrl" }
                null
            }
        }
    }
}
// <-- AM (DISCORD_RPC)
