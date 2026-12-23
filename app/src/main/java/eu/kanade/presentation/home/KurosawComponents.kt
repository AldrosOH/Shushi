package eu.kanade.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.clickableWithDetailOrigin
import eu.kanade.tachiyomi.data.coil.HomeImageRequests
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import kotlinx.coroutines.delay
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.CloudOff
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.i18n.MR
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource

internal val KurosawSurfaceBg = Color(0xFF17181E)
internal val KurosawCardShape = RoundedCornerShape(8.dp)
internal val KurosawCardBorderColor = Color.White.copy(alpha = 0.08f)

private val KurosawScrimMid = Color(0x99000000)
private val KurosawScrimBottom = Color(0xEE000000)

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
            .clickableWithDetailOrigin(onClick = onClick),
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

@Composable
internal fun NoInternetPlaceholder(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Color(0xFF17181E))
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.CloudOff,
                contentDescription = null,
                tint = Color(0xFFB4B8C4),
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(AMMR.strings.no_internet_title),
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(AMMR.strings.no_internet_subtitle),
            color = HomeTextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onRetry,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = HomeBackground,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(MR.strings.action_retry),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Renders full-bleed hero artwork with optional bottom Gaussian blur (Android 12+)
 * and a multi-stop vertical gradient fade seamlessly melting into pure pitch-black [HomeBackground].
 */
@Composable
internal fun SeamlessHeroArtwork(
    model: Any?,
    contentDescription: String?,
    alignment: Alignment = Alignment.TopCenter,
    blurRadius: Dp = 0.dp,
    topVignetteAlpha: Float = 0.22f,
    fadeStartFraction: Float = 0.34f,
    blurStartFraction: Float = 0.38f,
    containerBackground: Color = HomeBackground,
    onSuccess: (() -> Unit)? = null,
    onError: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(containerBackground)) {
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            alignment = alignment,
            onSuccess = { onSuccess?.invoke() },
            onError = { onError?.invoke() },
            modifier = Modifier.fillMaxSize(),
        )

        if (blurRadius > 0.dp && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = alignment,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache {
                        val midBlurStop = (blurStartFraction + (1f - blurStartFraction) * 0.44f).coerceIn(0f, 1f)
                        val fullBlurStop = (blurStartFraction + (1f - blurStartFraction) * 0.78f).coerceIn(0f, 1f)
                        val maskBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                blurStartFraction to Color.Transparent,
                                midBlurStop to Color.Black.copy(alpha = 0.64f),
                                fullBlurStop to Color.Black,
                                1.0f to Color.Black,
                            ),
                        )
                        onDrawWithContent {
                            drawContent()
                            drawRect(
                                brush = maskBrush,
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val fStart = fadeStartFraction.coerceIn(0.25f, 0.85f)
                    val span = 1f - fStart
                    val gradient = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to HomeBackground.copy(alpha = topVignetteAlpha),
                            0.22f to Color.Transparent,
                            fStart to Color.Transparent,
                            (fStart + span * 0.22f) to HomeBackground.copy(alpha = 0.16f),
                            (fStart + span * 0.45f) to HomeBackground.copy(alpha = 0.44f),
                            (fStart + span * 0.68f) to HomeBackground.copy(alpha = 0.76f),
                            (fStart + span * 0.86f) to HomeBackground.copy(alpha = 0.94f),
                            1.0f to HomeBackground,
                        ),
                    )
                    onDrawWithContent {
                        drawRect(brush = gradient)
                    }
                },
        )
    }
}
