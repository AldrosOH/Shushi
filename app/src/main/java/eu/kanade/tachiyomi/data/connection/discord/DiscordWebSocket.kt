// AM (DISCORD_RPC) -->
package eu.kanade.tachiyomi.data.connection.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import logcat.LogPriority
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

sealed interface DiscordWebSocket : CoroutineScope {
    fun isConnected(): Boolean
    suspend fun sendActivity(presence: Presence)
    fun close()
}

open class DiscordWebSocketImpl(
    private val token: String,
    private val onAuthFailed: () -> Unit = {},
) : DiscordWebSocket {

    private val json = Json {
        encodeDefaults = true
        allowStructuredMapKeys = true
        ignoreUnknownKeys = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val request = Request.Builder()
        .url("wss://gateway.discord.gg/?encoding=json&v=10")
        .build()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var isClosing = false

    @Volatile
    private var reconnectAttempts = 0

    private val connectionState = MutableStateFlow(false)

    private val socketJob = SupervisorJob()

    override val coroutineContext: CoroutineContext = socketJob + Dispatchers.Default

    init {
        webSocket = client.newWebSocket(request, Listener())
    }

    private fun sendIdentify() {
        val response = Identity.Response(
            op = 2,
            d = Identity(
                token = token,
                properties = Identity.Properties(
                    os = "windows",
                    browser = "Chrome",
                    device = "disco",
                ),
                compress = false,
                intents = 0,
            ),
        )
        webSocket?.send(json.encodeToString(response))
    }

    override fun isConnected(): Boolean = connectionState.value && !isClosing

    override fun close() {
        isClosing = true
        if (connectionState.value) {
            webSocket?.send(
                json.encodeToString(
                    Presence.Response(
                        op = OpCode.PRESENCE_UPDATE.value.toLong(),
                        d = Presence(status = "offline"),
                    ),
                ),
            )
        }
        webSocket?.close(4000, "Interrupt")
        connectionState.update { false }
        socketJob.cancel()
        runCatching {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    override suspend fun sendActivity(presence: Presence) {
        if (isClosing) return
        try {
            val response = Presence.Response(
                op = OpCode.PRESENCE_UPDATE.value.toLong(),
                d = presence,
            )
            val message = json.encodeToString(response)

            withTimeout(30.seconds) {
                connectionState.filter { it }.first()
            }
            var sent = webSocket?.send(message) == true
            if (!sent && !isClosing) {
                connectionState.update { false }
                webSocket?.close(1012, "Reconnect")
                withTimeout(15.seconds) {
                    connectionState.filter { it }.first()
                }
                sent = webSocket?.send(message) == true
            }
            val activityCount = presence.activities.size
            logcat(LogPriority.INFO) { "Discord PRESENCE_UPDATE sent=$sent (activities=$activityCount)" }
        } catch (e: TimeoutCancellationException) {
            logcat(LogPriority.ERROR, e) { "Timeout waiting for Discord connection - skipping activity update" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Error sending Discord activity" }
        }
    }

    inner class Listener : WebSocketListener() {
        @Volatile
        private var seq: Int? = null
        private var heartbeatInterval: Long = 41_250L

        private var heartbeatJob = SupervisorJob(socketJob)
        var scope = CoroutineScope(heartbeatJob + Dispatchers.Default)

        private fun startHeartbeatLoop(sendIdentify: Boolean) {
            heartbeatJob.cancel()
            heartbeatJob = SupervisorJob(socketJob)
            scope = CoroutineScope(heartbeatJob + Dispatchers.Default)
            scope.launch {
                while (isActive) {
                    delay(heartbeatInterval.milliseconds)
                    if (isClosing) break
                    webSocket?.send("{\"op\":1, \"d\":$seq}")
                }
            }
            if (sendIdentify) sendIdentify()
        }

        private fun scheduleReconnect() {
            if (isClosing) return
            val attempt = ++reconnectAttempts
            if (attempt > MAX_RECONNECT_ATTEMPTS) {
                logcat(LogPriority.ERROR) { "Discord ws reached max reconnect attempts ($MAX_RECONNECT_ATTEMPTS)" }
                return
            }
            val backoffSeconds = (2L shl (attempt - 1).coerceAtMost(4)).coerceAtMost(30L)
            launch {
                delay(backoffSeconds.seconds)
                if (!isClosing) {
                    this@DiscordWebSocketImpl.webSocket = client.newWebSocket(request, Listener())
                }
            }
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            logcat(LogPriority.INFO) { "Discord ws opened (${response.code})" }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val map = try {
                json.decodeFromString<Res>(text)
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to decode Discord ws payload (len=${text.length})" }
                return
            }
            logcat(LogPriority.DEBUG) { "Discord ws - op=${map.op}, t=${map.t}" }
            if (map.s != null) {
                seq = map.s
            }

            when (map.op) {
                OpCode.HELLO.value -> {
                    val interval = map.d?.jsonObject?.get("heartbeat_interval")?.jsonPrimitive?.long
                    if (interval != null && interval > 0L) {
                        heartbeatInterval = interval
                    }
                    startHeartbeatLoop(sendIdentify = true)
                }
                OpCode.DISPATCH.value -> if (map.t == "READY" || map.t == "RESUMED") {
                    reconnectAttempts = 0
                    logcat(LogPriority.INFO) { "Discord ws ${map.t} received" }
                    connectionState.update { true }
                }
                OpCode.HEARTBEAT.value -> {
                    webSocket.send("{\"op\":1, \"d\":$seq}")
                }
                OpCode.HEARTBEAT_ACK.value -> Unit
                OpCode.RECONNECT.value -> webSocket.close(4000, "Reconnect")
                OpCode.INVALID_SESSION.value -> startHeartbeatLoop(sendIdentify = true)
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            connectionState.update { false }
            heartbeatJob.cancel()
            if (code == 4004) {
                val wasClosing = isClosing
                isClosing = true
                logcat(LogPriority.ERROR) { "Discord ws auth failed ($code): $reason (wasClosing=$wasClosing)" }
                if (!wasClosing) {
                    onAuthFailed()
                }
                return
            }
            if (!isClosing) {
                logcat(LogPriority.WARN) { "Discord ws server closed ($code): $reason - reconnecting" }
                scheduleReconnect()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            logcat(LogPriority.WARN, t) { "Discord ws failure (${response?.code}): ${t.message}" }
            connectionState.update { false }
            heartbeatJob.cancel()
            if (t.message != "Interrupt" && !isClosing) {
                scheduleReconnect()
            }
        }
    }

    companion object {
        private const val MAX_RECONNECT_ATTEMPTS = 8
    }
}
// <-- AM (DISCORD_RPC)
