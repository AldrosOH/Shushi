package eu.kanade.tachiyomi.data.connection.discord

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import com.discord.socialsdk.rpc.IDiscordRpcCallback
import com.discord.socialsdk.rpc.IDiscordRpcConnection
import com.discord.socialsdk.rpc.IDiscordRpcService
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Discord transport connecting directly to Discord's Android IPC service
 * (`com.discord.socialsdk.rpc.IDiscordRpcService`) over standard Android AIDL.
 *
 * Adapted from LastWave-Native's IPC transport:
 * - No user token, no WebView login, no Gateway WebSocket.
 * - Accepts direct `https://` URLs in `assets.large_image` / `assets.small_image`.
 * - Speaks the identical `SET_ACTIVITY` wire format as Discord desktop.
 */
internal class DiscordIpcTransport private constructor(
    private val context: Context,
    private val serviceConnection: ServiceConnection,
    private val rpcConnection: IDiscordRpcConnection,
) {
    @Volatile
    private var closed = false

    val isOpen: Boolean
        get() = !closed && runCatching { rpcConnection.asBinder().isBinderAlive }.getOrDefault(false)

    fun markClosed() {
        closed = true
    }

    fun setActivity(activity: JsonObject): Boolean {
        if (!isOpen) return false
        val frame = setActivityFrame(activity, Process.myPid(), nonce())
        return send(frame)
    }

    fun clearActivity(): Boolean {
        if (!isOpen) return false
        val frame = clearActivityFrame(Process.myPid(), nonce())
        return send(frame)
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { rpcConnection.disconnect() }
            .onFailure { logcat(LogPriority.DEBUG, it) { "Discord IPC disconnect ignored" } }
        runCatching { context.unbindService(serviceConnection) }
            .onFailure { logcat(LogPriority.DEBUG, it) { "Discord IPC unbind ignored" } }
    }

    private fun send(frame: String): Boolean {
        if (!isOpen) return false
        return runCatching {
            rpcConnection.sendFrame(frame)
            true
        }.onFailure {
            logcat(LogPriority.WARN, it) { "Discord IPC sendFrame failed; dropping connection" }
            closed = true
        }.getOrDefault(false)
    }

    companion object {
        private const val RPC_ACTION = "com.discord.socialsdk.rpc.IDiscordRpcService"
        private const val RPC_VERSION = "1"

        private val DISCORD_PACKAGES = listOf(
            "com.discord",
            "com.discord.canary",
            "com.discord.ptb",
            "com.discord.debug",
        )

        private data class BoundRpc(
            val binder: IBinder,
            val connection: ServiceConnection,
        )

        fun findRpcComponent(context: Context): ComponentName? {
            val pm = context.packageManager
            for (pkg in DISCORD_PACKAGES) {
                runCatching { exportedRpcComponent(pm, pkg) }.getOrNull()?.let { return it }
                runCatching { resolveRpcComponent(pm, pkg) }.getOrNull()?.let { return it }
            }
            return null
        }

        private fun exportedRpcComponent(pm: PackageManager, pkg: String): ComponentName? {
            val services = if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)).services
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_SERVICES).services
            } ?: return null
            for (info in services) {
                if (!info.exported) continue
                val name = info.name.orEmpty()
                if (name.contains("rpc", ignoreCase = true)) {
                    return ComponentName(pkg, name)
                }
            }
            return null
        }

        private fun resolveRpcComponent(pm: PackageManager, pkg: String): ComponentName? {
            val intent = Intent(RPC_ACTION).setPackage(pkg)
            val queried = if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, PackageManager.MATCH_ALL)
            }
            queried.firstOrNull()?.serviceInfo?.let {
                return ComponentName(it.packageName, it.name)
            }
            val resolved = if (Build.VERSION.SDK_INT >= 33) {
                pm.resolveService(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveService(intent, PackageManager.MATCH_ALL)
            }
            resolved?.serviceInfo?.let {
                return ComponentName(it.packageName, it.name)
            }
            return null
        }

        suspend fun connectOrNull(
            context: Context,
            applicationId: Long,
            timeoutMs: Long = 4_000L,
        ): DiscordIpcTransport? {
            val component = runCatching { findRpcComponent(context) }.getOrNull()
            if (component == null) {
                logcat(LogPriority.WARN) {
                    "Discord IPC service not found (Discord app missing, outdated, or queries blocked)"
                }
                return null
            }
            val appContext = context.applicationContext
            val intent = Intent(RPC_ACTION).setComponent(component)

            val bound = withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { continuation ->
                    val resumed = AtomicBoolean(false)
                    fun safeResume(result: BoundRpc?) {
                        if (resumed.compareAndSet(false, true) && continuation.isActive) {
                            continuation.resume(result)
                        }
                    }

                    val serviceConnection = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName?, serviceBinder: IBinder?) {
                            if (serviceBinder == null) {
                                logcat(LogPriority.WARN) { "Discord IPC onServiceConnected with null binder" }
                                safeResume(null)
                                return
                            }
                            safeResume(BoundRpc(serviceBinder, this))
                        }

                        override fun onServiceDisconnected(name: ComponentName?) {
                            logcat(LogPriority.DEBUG) { "Discord IPC service disconnected" }
                        }

                        override fun onBindingDied(name: ComponentName?) {
                            logcat(LogPriority.WARN) { "Discord IPC binding died" }
                            safeResume(null)
                        }

                        override fun onNullBinding(name: ComponentName?) {
                            logcat(LogPriority.WARN) { "Discord IPC null binding" }
                            safeResume(null)
                        }
                    }

                    val ok = runCatching {
                        appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
                    }.onFailure {
                        logcat(LogPriority.WARN, it) { "Discord IPC bindService threw for $component" }
                    }.getOrDefault(false)

                    if (!ok) {
                        logcat(LogPriority.WARN) { "Discord IPC bindService returned false for $component" }
                        safeResume(null)
                        return@suspendCancellableCoroutine
                    }

                    continuation.invokeOnCancellation {
                        resumed.set(true)
                        runCatching { appContext.unbindService(serviceConnection) }
                            .onFailure { logcat(LogPriority.DEBUG, it) { "Discord IPC unbind ignored on cancel" } }
                    }
                }
            }

            if (bound == null) {
                logcat(LogPriority.WARN) { "Discord IPC bind timed out after ${timeoutMs}ms for $component" }
                return null
            }

            var transportRef: DiscordIpcTransport? = null
            val rpcService = IDiscordRpcService.Stub.asInterface(bound.binder)
            val callback = object : IDiscordRpcCallback.Stub() {
                override fun onFrame(frame: String?) {
                    logcat(LogPriority.DEBUG) { "Discord IPC frame: ${frame?.take(200)}" }
                }

                override fun onClose(code: Int, message: String?) {
                    logcat(LogPriority.WARN) { "Discord IPC closed: $code - $message" }
                    transportRef?.markClosed()
                }
            }
            val rpcConn = runCatching {
                rpcService.connect(applicationId, RPC_VERSION, callback)
            }.onFailure {
                logcat(LogPriority.WARN, it) { "Discord IPC connect() failed for appId=$applicationId" }
            }.getOrNull()

            if (rpcConn == null) {
                logcat(LogPriority.WARN) { "Discord IPC connect() returned null for $component; unbinding" }
                runCatching { appContext.unbindService(bound.connection) }
                    .onFailure { logcat(LogPriority.DEBUG, it) { "Discord IPC unbind ignored after failed connect" } }
                return null
            }

            logcat(LogPriority.INFO) { "Discord IPC connected via $component (appId=$applicationId)" }
            return DiscordIpcTransport(appContext, bound.connection, rpcConn).also {
                transportRef = it
            }
        }

        internal fun setActivityFrame(activity: JsonObject, pid: Int, nonce: String): String =
            buildJsonObject {
                put("cmd", "SET_ACTIVITY")
                put(
                    "args",
                    buildJsonObject {
                        put("pid", pid)
                        put("activity", activity)
                    },
                )
                put("nonce", nonce)
            }.toString()

        internal fun clearActivityFrame(pid: Int, nonce: String): String =
            buildJsonObject {
                put("cmd", "SET_ACTIVITY")
                put(
                    "args",
                    buildJsonObject {
                        put("pid", pid)
                        put("activity", JsonNull)
                    },
                )
                put("nonce", nonce)
            }.toString()

        private fun nonce(): String = UUID.randomUUID().toString()
    }
}
