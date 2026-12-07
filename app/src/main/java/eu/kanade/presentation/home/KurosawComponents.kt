package eu.kanade.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.data.coil.HomeImageRequests
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import kotlinx.coroutines.delay

internal val KurosawSurfaceBg = Color(0xFF17181E)
internal val KurosawCardShape = RoundedCornerShape(8.dp)
internal val KurosawCardBorderColor = Color.White.copy(alpha = 0.08f)

private val KurosawScrimMid = Color(0x9907080B)
private val KurosawScrimBottom = Color(0xEE07080B)

/** Draws a cached bottom gradient scrim inside the same layout node as the poster image. */
internal fun Modifier.bottomPosterScrim(
    topStartFraction: Float = 0.46f,
    midColor: Color = KurosawScrimMid,
    bottomColor: Color = KurosawScrimBottom,
): Modifier = drawWithCache {
    val startY = size.height * topStartFraction
    val brush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to Color.Transparent,
            0.45f to midColor,
            1.0f to bottomColor,
        ),
        startY = startY,
        endY = size.height,
    )
    onDrawWithContent {
        drawContent()
        drawRect(
            brush = brush,
            topLeft = Offset(0f, startY),
            size = size.copy(height = size.height - startY),
        )
    }
}

private const val MAX_POSTER_UI_RETRIES = 2

/**
 * Loads a poster card image with automatic delayed retry on transient errors and fallback to
 * [fallbackUrl] so failed network bursts don't stay blank until navigating away and back.
 */
@Composable
internal fun PosterCardAsyncImage(
    primaryUrl: String?,
    fallbackUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var useFallback by remember(primaryUrl, fallbackUrl) { mutableStateOf(false) }
    var retryAttempt by remember(primaryUrl, fallbackUrl) { mutableIntStateOf(0) }
    var pendingRetry by remember(primaryUrl, fallbackUrl) { mutableStateOf(false) }

    val activeUrl = if (useFallback && !fallbackUrl.isNullOrBlank()) fallbackUrl else primaryUrl

    LaunchedEffect(pendingRetry, retryAttempt, activeUrl) {
        if (!pendingRetry || activeUrl.isNullOrBlank()) return@LaunchedEffect
        val backoffMs = if (retryAttempt == 0) 450L else 1100L
        delay(backoffMs)
        pendingRetry = false
        retryAttempt++
    }

    val imageRequest = remember(activeUrl, retryAttempt, context) {
        HomeImageRequests.posterCard(context, activeUrl)
    }

    AsyncImage(
        model = imageRequest,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        onError = {
            if (!activeUrl.isNullOrBlank()) {
                if (retryAttempt < MAX_POSTER_UI_RETRIES) {
                    pendingRetry = true
                } else if (!useFallback && !fallbackUrl.isNullOrBlank() && fallbackUrl != activeUrl) {
                    useFallback = true
                    retryAttempt = 0
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun KurosawPosterCard(
    anime: HomeAnilistAnime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    topEndOverlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val primaryUrl = anime.coverImage ?: anime.bannerImage
    val fallbackUrl = anime.bannerImage?.takeIf { it != primaryUrl }
    val subtitle = remember(anime.year, anime.genres) {
        listOfNotNull(
            anime.year?.toString(),
            anime.genres.firstOrNull(),
        ).joinToString(", ")
    }

    Box(
        modifier = modifier
            .clip(KurosawCardShape)
            .background(KurosawSurfaceBg)
            .border(1.dp, KurosawCardBorderColor, KurosawCardShape)
            .clickable(onClick = onClick),
    ) {
        PosterCardAsyncImage(
            primaryUrl = primaryUrl,
            fallbackUrl = fallbackUrl,
            contentDescription = anime.title,
            modifier = Modifier
                .fillMaxSize()
                .bottomPosterScrim(),
        )

        topEndOverlay?.invoke(this)

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
        ) {
            Text(
                text = anime.title,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    color = HomeTextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
