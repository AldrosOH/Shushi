package eu.kanade.tachiyomi.data.connection.discord

import eu.kanade.tachiyomi.network.await
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import logcat.LogPriority
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.core.common.util.system.logcat
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

class DiscordRPCExternalAsset(
    applicationId: String,
    private val token: String,
    private val client: OkHttpClient = defaultClient,
    private val json: Json,
) {
    @Serializable
    data class ExternalAsset(
        val url: String? = null,
        @SerialName("external_asset_path")
        val externalAssetPath: String? = null,
    )

    @Serializable
    private data class KizzyImageResponse(
        val id: String? = null,
    )

    private val api = "https://discord.com/api/v10/applications/$applicationId/external-assets"

    suspend fun getDiscordUri(imageUrl: String): String? {
        val trimmedUrl = imageUrl.trim()
        if (trimmedUrl.isEmpty()) return null
        if (trimmedUrl.startsWith("mp:")) return trimmedUrl

        resolveViaDiscordApi(trimmedUrl)?.let { return it }
        return resolveViaProxy(trimmedUrl)
    }

    private suspend fun resolveViaDiscordApi(imageUrl: String): String? {
        if (token.isBlank() || externalAssetsDeniedTokens.contains(token)) return null
        val payload = buildJsonObject {
            putJsonArray("urls") { add(imageUrl) }
        }.toString()
        val request = Request.Builder()
            .url(api)
            .header("Authorization", token)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            client.newCall(request).await().use { res ->
                if (res.code == 429) {
                    logcat(LogPriority.WARN) { "Discord external-assets rate limited (429)" }
                    return null
                }
                val body = res.body.string()
                if (!res.isSuccessful) {
                    if (res.code == 401 || res.code == 403) {
                        // Discord may deny external-assets even for a valid Gateway token; skip it and use proxy fallback.
                        externalAssetsDeniedTokens.add(token)
                        logcat(LogPriority.WARN) { "Discord external-assets HTTP ${res.code} — using proxy fallback" }
                        return null
                    }
                    logcat(LogPriority.WARN) { "Discord external-assets HTTP ${res.code} - $body" }
                    return null
                }
                val path = json.decodeFromString<List<ExternalAsset>>(body)
                    .firstOrNull()
                    ?.externalAssetPath
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: return null
                extractDiscordExternalAssetUri(path) ?: if (path.startsWith("mp:")) path else "mp:$path"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Exception calling Discord external-assets" }
            null
        }
    }

    private suspend fun resolveViaProxy(imageUrl: String): String? {
        if (!imageUrl.startsWith("http://", ignoreCase = true) &&
            !imageUrl.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val encodedUrl = try {
            URLEncoder.encode(imageUrl, Charsets.UTF_8.name())
        } catch (_: Exception) {
            return null
        }
        val request = Request.Builder()
            .url("$KIZZY_IMAGE_PROXY_URL?url=$encodedUrl")
            .build()
        return try {
            client.newCall(request).await().use { res ->
                if (!res.isSuccessful) {
                    logcat(LogPriority.WARN) { "External asset proxy HTTP ${res.code} for $imageUrl" }
                    return null
                }
                val body = res.body.string()
                val rawId = runCatching {
                    json.decodeFromString<KizzyImageResponse>(body).id
                }.getOrNull() ?: body
                extractDiscordExternalAssetUri(rawId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Exception calling external asset proxy" }
            null
        }
    }

    companion object {
        private const val KIZZY_IMAGE_PROXY_URL = "https://kizzy-api.cjjdxhdjd.workers.dev/image"
        private val externalAssetsDeniedTokens = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

        internal val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
