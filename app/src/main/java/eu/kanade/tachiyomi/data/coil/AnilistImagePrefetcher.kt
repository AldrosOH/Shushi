package eu.kanade.tachiyomi.data.coil

import android.content.Context
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

object HomeImageRequests {
    private val CardPosterSize = Size(400, 600)
    private val ContinueThumbSize = Size(560, 315)
    private val HeroPosterPhoneSize = Size(1080, 1440)
    private val HeroPosterWideSize = Size(1400, 1400)
    private val TitleLogoSize = Size(680, 260)

    fun posterCard(context: Context, url: String?): ImageRequest {
        return buildBounded(
            context = context,
            url = url,
            memoryKeySuffix = "_card",
            size = CardPosterSize,
            scale = Scale.FILL,
        )
    }

    fun continueThumb(context: Context, url: String?): ImageRequest {
        return buildBounded(
            context = context,
            url = url,
            memoryKeySuffix = "_cw",
            size = ContinueThumbSize,
            scale = Scale.FILL,
        )
    }

    fun heroPoster(context: Context, url: String?, isWide: Boolean = false): ImageRequest {
        return buildBounded(
            context = context,
            url = url,
            memoryKeySuffix = if (isWide) "_hero_w" else "_hero",
            size = if (isWide) HeroPosterWideSize else HeroPosterPhoneSize,
            scale = Scale.FILL,
        )
    }

    fun titleLogo(context: Context, url: String?): ImageRequest {
        return buildBounded(
            context = context,
            url = url,
            memoryKeySuffix = "_logo",
            size = TitleLogoSize,
            scale = Scale.FIT,
        )
    }

    private fun buildBounded(
        context: Context,
        url: String?,
        memoryKeySuffix: String,
        size: Size,
        scale: Scale,
    ): ImageRequest {
        return ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey(url?.let { "$it$memoryKeySuffix" })
            .diskCacheKey(url)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .size(size)
            .scale(scale)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }
}

@Inject
@SingleIn(AppScope::class)
class AnilistImagePrefetcher(
    private val context: Context,
) {
    private val prefetchedKeys: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    fun prefetchAnimeCovers(animes: List<HomeAnilistAnime>, limit: Int = 8) {
        val urls = animes
            .take(limit)
            .mapNotNull { it.coverImage ?: it.bannerImage }
        enqueueBounded(urls, cacheSuffix = "_card") { url ->
            HomeImageRequests.posterCard(context, url)
        }
    }

    fun prefetchHeroPosters(urls: List<String>, isWide: Boolean = false) {
        val suffix = if (isWide) "_hero_w" else "_hero"
        enqueueBounded(urls, cacheSuffix = suffix) { url ->
            HomeImageRequests.heroPoster(context, url, isWide = isWide)
        }
    }

    fun prefetchUrls(urls: List<String>) {
        enqueueBounded(urls, cacheSuffix = "_logo") { url ->
            HomeImageRequests.titleLogo(context, url)
        }
    }

    private inline fun enqueueBounded(
        urls: List<String>,
        cacheSuffix: String,
        crossinline requestFactory: (String) -> ImageRequest,
    ) {
        if (urls.isEmpty()) return
        val loader = context.imageLoader

        if (prefetchedKeys.size > MAX_TRACKED_URLS) {
            prefetchedKeys.clear()
        }

        urls.asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .filter { prefetchedKeys.add("$it$cacheSuffix") }
            .forEach { url ->
                loader.enqueue(requestFactory(url))
            }
    }

    private companion object {
        const val MAX_TRACKED_URLS = 400
    }
}
