package eu.kanade.presentation.home

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import eu.kanade.tachiyomi.data.music.AnimeThemePlaybackManager
import eu.kanade.tachiyomi.data.track.anilist.AnimeThemeSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.MusicNote
import mihon.icons.materialsymbols.roundedfilled.Pause
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import mihon.icons.materialsymbols.roundedfilled.SkipNext
import mihon.icons.materialsymbols.roundedfilled.SkipPrevious
import mihon.icons.materialsymbols.roundedfilled.VolumeOff
import mihon.icons.materialsymbols.roundedfilled.VolumeUp
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private val DefaultAmbientPrimary = Color(0xFF282040)
private val DefaultAmbientSecondary = Color(0xFF142238)
private val SpotifyAccentGreen = Color(0xFF1ED760)

internal fun upgradeThemeArtworkUrl(url: String?): String? {
    val clean = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return clean.replace(Regex("""/\d+x\d+bb(\.\w+)$"""), "/600x600bb$1")
}

internal fun shouldPreloadNextThemeTrack(
    currentSec: Float,
    durationSec: Float,
): Boolean {
    if (durationSec <= 0f || currentSec < 0f) return false
    return currentSec >= durationSec - 15f || (currentSec / durationSec) >= 0.78f
}

internal fun extractAmbientColorsFromPixels(pixels: IntArray): Pair<Color, Color> {
    if (pixels.isEmpty()) return DefaultAmbientPrimary to DefaultAmbientSecondary

    var bestColor = 0
    var bestScore = -1f
    var secondColor = 0
    var secondScore = -1f
    var avgR = 0L
    var avgG = 0L
    var avgB = 0L
    var count = 0

    for (argb in pixels) {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < 128) continue
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        avgR += r
        avgG += g
        avgB += b
        count++

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val sat = if (maxC > 0) (maxC - minC).toFloat() / maxC.toFloat() else 0f
        val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
        val midLumBonus = 1f - kotlin.math.abs(lum - 0.45f)
        val score = sat * 2.2f + midLumBonus
        if (score > bestScore) {
            secondScore = bestScore
            secondColor = bestColor
            bestScore = score
            bestColor = argb
        } else if (score > secondScore) {
            val dr = kotlin.math.abs(((bestColor ushr 16) and 0xFF) - r)
            val dg = kotlin.math.abs(((bestColor ushr 8) and 0xFF) - g)
            val db = kotlin.math.abs((bestColor and 0xFF) - b)
            if (dr + dg + db > 70) {
                secondScore = score
                secondColor = argb
            }
        }
    }

    if (count == 0) return DefaultAmbientPrimary to DefaultAmbientSecondary

    fun darkenAndBalance(argb: Int): Color {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return Color(
            red = (r * 0.72f).coerceIn(0.06f, 0.78f),
            green = (g * 0.72f).coerceIn(0.06f, 0.78f),
            blue = (b * 0.72f).coerceIn(0.06f, 0.78f),
            alpha = 1f,
        )
    }

    val avgRed = ((avgR / count).toInt() and 0xFF) shl 16
    val avgGreen = ((avgG / count).toInt() and 0xFF) shl 8
    val avgBlue = (avgB / count).toInt() and 0xFF
    val fallbackAvg = (0xFF shl 24) or avgRed or avgGreen or avgBlue
    val primary = if (bestColor != 0) darkenAndBalance(bestColor) else darkenAndBalance(fallbackAvg)
    val secondary = if (secondColor != 0) darkenAndBalance(secondColor) else DefaultAmbientSecondary
    return primary to secondary
}

internal suspend fun sampleAmbientColors(
    context: Context,
    imageUrl: String?,
): Pair<Color, Color> {
    if (imageUrl.isNullOrBlank()) return DefaultAmbientPrimary to DefaultAmbientSecondary
    return withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(context)
                .data(imageUrl)
                .size(Size(32, 32))
                .allowHardware(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
            val result = context.imageLoader.execute(request)
            if (result !is SuccessResult) return@withContext DefaultAmbientPrimary to DefaultAmbientSecondary
            val rawBitmap = result.image.toBitmap()
            val scaled = Bitmap.createScaledBitmap(rawBitmap, 24, 24, true)
            val pixels = IntArray(24 * 24)
            scaled.getPixels(pixels, 0, 24, 0, 0, 24, 24)
            if (scaled !== rawBitmap) scaled.recycle()
            withContext(Dispatchers.Default) {
                extractAmbientColorsFromPixels(pixels)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            DefaultAmbientPrimary to DefaultAmbientSecondary
        }
    }
}

internal fun formatThemeDuration(durationMs: Long?): String? {
    val ms = durationMs ?: return null
    if (ms <= 0L) return null
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

@Composable
internal fun LiveThemeVideoSurface(
    modifier: Modifier = Modifier,
) {
    val boundSurface = remember { mutableStateOf<Surface?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            boundSurface.value?.let { surf ->
                AnimeThemePlaybackManager.detachSurface(surf)
                runCatching { surf.release() }
                boundSurface.value = null
            }
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                isOpaque = true
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        boundSurface.value?.let { old ->
                            AnimeThemePlaybackManager.detachSurface(old)
                            runCatching { old.release() }
                        }
                        val surface = Surface(surfaceTexture)
                        boundSurface.value = surface
                        AnimeThemePlaybackManager.attachSurface(surface, width, height)
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        boundSurface.value?.let { surf ->
                            AnimeThemePlaybackManager.updateSurfaceSize(surf, width, height)
                        }
                    }

                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                        boundSurface.value?.let { old ->
                            AnimeThemePlaybackManager.detachSurface(old)
                            runCatching { old.release() }
                            boundSurface.value = null
                        }
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun AnimeThemeInlinePlayerCard(
    song: AnimeThemeSong,
    fallbackArtworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coverUrl = remember(song.artworkUrl, fallbackArtworkUrl) {
        upgradeThemeArtworkUrl(song.artworkUrl) ?: fallbackArtworkUrl
    }
    var targetAmbient by remember(coverUrl) {
        mutableStateOf(DefaultAmbientPrimary to DefaultAmbientSecondary)
    }
    LaunchedEffect(coverUrl) {
        targetAmbient = sampleAmbientColors(context, coverUrl)
    }
    val glowPrimary by animateColorAsState(
        targetValue = targetAmbient.first,
        animationSpec = tween(durationMillis = 800),
        label = "inlineGlowPrimary",
    )

    val manager = AnimeThemePlaybackManager
    val isExpanded = manager.isExpanded
    val isVideoMode = manager.isVideoMode
    val isPlaying = manager.isPlaying
    val isBuffering = manager.isBuffering
    val hasPrevious = manager.hasPrevious
    val hasNext = manager.hasNext

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0E1016),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            glowPrimary.copy(alpha = 0.34f),
                            Color(0xFF0E1016),
                        ),
                    ),
                ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { manager.togglePlay() },
                ) {
                    if (!isExpanded && isVideoMode) {
                        val videoRatio = if (manager.videoWidth > 0 && manager.videoHeight > 0) {
                            (manager.videoWidth.toFloat() / manager.videoHeight.toFloat()).coerceIn(0.4f, 2.6f)
                        } else {
                            16f / 9f
                        }
                        LiveThemeVideoSurface(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .then(
                                    if (videoRatio >= 16f / 9f) {
                                        Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(videoRatio)
                                    } else {
                                        Modifier
                                            .fillMaxHeight()
                                            .aspectRatio(videoRatio)
                                    },
                                ),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        listOf(glowPrimary.copy(alpha = 0.55f), Color.Black),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!coverUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = song.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(116.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                    }

                    if (isBuffering && !isExpanded) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier
                                .size(30.dp)
                                .align(Alignment.Center),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                                ),
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xCC161922),
                            border = BorderStroke(1.dp, DetailButtonBorder),
                        ) {
                            Text(
                                text = "${song.label} · AnimeThemes",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }

                        Surface(
                            onClick = { manager.stop() },
                            shape = CircleShape,
                            color = Color(0xCC161922),
                            border = BorderStroke(1.dp, DetailButtonBorder),
                            modifier = Modifier.size(30.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Close,
                                    contentDescription = "Close theme player",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1A1E28)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!coverUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = song.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = HomeTextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val artistSub = listOfNotNull(song.artist, song.albumName ?: song.episodeRange)
                                .joinToString(" · ")
                            if (artistSub.isNotBlank()) {
                                Text(
                                    text = artistSub,
                                    color = HomeTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Slider(
                        value = manager.seekFraction,
                        onValueChange = { frac -> manager.updateSeekPreview(frac) },
                        onValueChangeFinished = { manager.commitSeek() },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val shownCurrent = if (manager.isSeeking && manager.durationSec > 0f) {
                            (manager.seekFraction * manager.durationSec).toLong() * 1000L
                        } else {
                            manager.currentSec.toLong() * 1000L
                        }
                        Text(
                            text = formatThemeDuration(shownCurrent) ?: "0:00",
                            color = HomeTextSecondary,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = formatThemeDuration(manager.durationSec.toLong() * 1000L)
                                ?: formatThemeDuration(song.durationMs)
                                ?: "--:--",
                            color = HomeTextSecondary,
                            fontSize = 11.sp,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(
                            onClick = { manager.toggleMute() },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = if (manager.isMuted) {
                                    MaterialSymbols.RoundedFilled.VolumeOff
                                } else {
                                    MaterialSymbols.RoundedFilled.VolumeUp
                                },
                                contentDescription = "Mute",
                                tint = HomeTextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            IconButton(
                                onClick = { manager.skipPrevious() },
                                enabled = hasPrevious,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.RoundedFilled.SkipPrevious,
                                    contentDescription = "Previous track",
                                    tint = if (hasPrevious) Color.White else Color.White.copy(alpha = 0.30f),
                                    modifier = Modifier.size(26.dp),
                                )
                            }

                            Surface(
                                onClick = { manager.togglePlay() },
                                shape = CircleShape,
                                color = Color.White,
                                modifier = Modifier.size(42.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) {
                                            MaterialSymbols.RoundedFilled.Pause
                                        } else {
                                            MaterialSymbols.RoundedFilled.PlayArrow
                                        },
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = Color.Black,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }

                            IconButton(
                                onClick = { manager.skipNext() },
                                enabled = hasNext,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.RoundedFilled.SkipNext,
                                    contentDescription = "Next track",
                                    tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.30f),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }

                        IconButton(
                            onClick = { manager.expand() },
                            modifier = Modifier.size(36.dp),
                        ) {
                            ExpandArrowsIcon(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExpandedSpotifyThemePlayerDialog() {
    val manager = AnimeThemePlaybackManager
    val song = manager.currentSong ?: return
    val context = LocalContext.current
    val coverUrl = remember(song.artworkUrl, manager.fallbackArtworkUrl) {
        upgradeThemeArtworkUrl(song.artworkUrl) ?: manager.fallbackArtworkUrl
    }
    var targetAmbient by remember(coverUrl) {
        mutableStateOf(DefaultAmbientPrimary to DefaultAmbientSecondary)
    }
    LaunchedEffect(coverUrl) {
        targetAmbient = sampleAmbientColors(context, coverUrl)
    }
    val glowPrimary by animateColorAsState(
        targetValue = targetAmbient.first,
        animationSpec = tween(durationMillis = 900),
        label = "expandedGlowPrimary",
    )
    val glowSecondary by animateColorAsState(
        targetValue = targetAmbient.second,
        animationSpec = tween(durationMillis = 900),
        label = "expandedGlowSecondary",
    )

    val shownCurrentMs = if (manager.isSeeking && manager.durationSec > 0f) {
        (manager.seekFraction * manager.durationSec).toLong() * 1000L
    } else {
        manager.currentSec.toLong() * 1000L
    }
    val totalDurationMs = if (manager.durationSec > 0f) {
        manager.durationSec.toLong() * 1000L
    } else {
        song.durationMs
    }
    val videoRatio = if (manager.videoWidth > 0 && manager.videoHeight > 0) {
        (manager.videoWidth.toFloat() / manager.videoHeight.toFloat()).coerceIn(0.4f, 2.6f)
    } else {
        16f / 9f
    }

    Dialog(
        onDismissRequest = {
            if (manager.isFullscreenVideo) {
                manager.isFullscreenVideo = false
            } else {
                manager.collapse()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler {
            if (manager.isFullscreenVideo) {
                manager.isFullscreenVideo = false
            } else {
                manager.collapse()
            }
        }

        if (manager.isFullscreenVideo && manager.isVideoMode) {
            val view = LocalView.current
            DisposableEffect(context) {
                val activity = context.findActivity()
                val previousOrientation = activity?.requestedOrientation
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                val dialogWindow = (view.parent as? DialogWindowProvider)?.window
                val targetWindow = dialogWindow ?: activity?.window
                val controller = targetWindow?.let { w -> WindowCompat.getInsetsController(w, view) }
                controller?.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller?.hide(WindowInsetsCompat.Type.systemBars())
                onDispose {
                    controller?.show(WindowInsetsCompat.Type.systemBars())
                    if (activity != null && previousOrientation != null) {
                        activity.requestedOrientation = previousOrientation
                    }
                }
            }

            var showControls by remember { mutableStateOf(true) }
            LaunchedEffect(showControls, manager.isPlaying, manager.isSeeking) {
                if (showControls && manager.isPlaying && !manager.isSeeking) {
                    delay(3_000L)
                    showControls = false
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                val screenRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 16f / 9f
                LiveThemeVideoSurface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .then(
                            if (videoRatio >= screenRatio) {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(videoRatio)
                            } else {
                                Modifier
                                    .fillMaxHeight()
                                    .aspectRatio(videoRatio)
                            },
                        ),
                )

                // Dedicated Compose tap layer above TextureView so taps reliably toggle player controls
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { showControls = !showControls },
                )

                if (manager.isBuffering) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier
                            .size(40.dp)
                            .zIndex(2f)
                            .align(Alignment.Center),
                    )
                }

                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(3f),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Centered Play / Pause button
                        if (!manager.isBuffering) {
                            Surface(
                                onClick = { manager.togglePlay() },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.56f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(60.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (manager.isPlaying) {
                                            MaterialSymbols.RoundedFilled.Pause
                                        } else {
                                            MaterialSymbols.RoundedFilled.PlayArrow
                                        },
                                        contentDescription = if (manager.isPlaying) "Pause" else "Play",
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                        }

                        // Bottom Timeline bar + Minimize (big <-> small) button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                    ),
                                )
                                .displayCutoutPadding()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = formatThemeDuration(shownCurrentMs) ?: "0:00",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Slider(
                                value = manager.seekFraction,
                                onValueChange = { frac -> manager.updateSeekPreview(frac) },
                                onValueChangeFinished = { manager.commitSeek() },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(26.dp),
                            )
                            Text(
                                text = formatThemeDuration(totalDurationMs) ?: "--:--",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            IconButton(
                                onClick = { manager.isFullscreenVideo = false },
                                modifier = Modifier.size(34.dp),
                            ) {
                                FullscreenSquareIcon(
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
            return@Dialog
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground),
        ) {
            // Subtle YouTube-style ambient glow anchored smoothly to pure black
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (manager.isVideoMode) 0.22f else 0.26f)
                        .blur(radius = 84.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to HomeBackground.copy(alpha = 0.84f),
                                0.30f to glowPrimary.copy(alpha = 0.36f),
                                0.56f to glowSecondary.copy(alpha = 0.24f),
                                0.82f to HomeBackground.copy(alpha = 0.96f),
                                1.0f to HomeBackground,
                            ),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top Header: dark circular Minimize (<) + "Current Track" + Close (X)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        onClick = { manager.collapse() },
                        shape = CircleShape,
                        color = Color(0xFF14161D),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = MaterialSymbols.AutoMirroredRounded.ArrowBack,
                                contentDescription = "Minimize player",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Text(
                        text = "Current Track",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )

                    Surface(
                        onClick = { manager.stop() },
                        shape = CircleShape,
                        color = Color(0xFF14161D),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Close,
                                contentDescription = "Close player",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Slim Video | Audio Switch Capsule (bypass M3 min interactive height so Y-axis stays thin)
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF12141B),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                ) {
                    Row(
                        modifier = Modifier.padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ModeSwitchTab(
                            label = "Video",
                            selected = manager.isVideoMode,
                            onClick = { manager.setVideoModeKeepingPlayback(true) },
                        )
                        ModeSwitchTab(
                            label = "Audio",
                            selected = !manager.isVideoMode,
                            onClick = { manager.setVideoModeKeepingPlayback(false) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Centered timestamp readout "01:23 | 03:40"
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatThemeDuration(shownCurrentMs) ?: "0:00",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "  |  ",
                        color = Color.White.copy(alpha = 0.34f),
                        fontSize = 14.sp,
                    )
                    Text(
                        text = formatThemeDuration(totalDurationMs) ?: "--:--",
                        color = Color.White.copy(alpha = 0.52f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                // Main Centerpiece Stage: 1:1 Square Frame for BOTH Video (letterboxed fit like YouTube Music) & Album Poster
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.95f)
                            .aspectRatio(1f)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        glowPrimary.copy(alpha = 0.52f),
                                        glowSecondary.copy(alpha = 0.24f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )

                    if (manager.isVideoMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .zIndex(2f)
                                .background(Color.Black)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { manager.togglePlay() },
                        ) {
                            LiveThemeVideoSurface(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .then(
                                        if (videoRatio >= 16f / 9f) {
                                            Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(videoRatio)
                                        } else {
                                            Modifier
                                                .fillMaxHeight()
                                                .aspectRatio(videoRatio)
                                        },
                                    ),
                            )

                            IconButton(
                                onClick = { manager.isFullscreenVideo = true },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(34.dp),
                            ) {
                                FullscreenSquareIcon(
                                    color = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            if (manager.isBuffering) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .align(Alignment.Center),
                                )
                            }
                        }
                    } else {
                        SquareAlbumPosterStage(
                            coverUrl = coverUrl,
                            songTitle = song.title,
                            isBuffering = manager.isBuffering,
                            modifier = Modifier
                                .fillMaxWidth(0.84f)
                                .aspectRatio(1f)
                                .zIndex(3f),
                        )
                    }
                }

                // Linear scrubber for both Video and Audio modes
                Slider(
                    value = manager.seekFraction,
                    onValueChange = { frac -> manager.updateSeekPreview(frac) },
                    onValueChangeFinished = { manager.commitSeek() },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                        .height(24.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))

                // Centered Uppercase Title & Artist Subtitle
                Text(
                    text = song.title.uppercase(Locale.getDefault()),
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 28.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                val artistLabel = listOfNotNull(
                    song.artist ?: song.albumName,
                    song.label,
                ).joinToString(" · ")
                if (artistLabel.isNotBlank()) {
                    Text(
                        text = artistLabel,
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Centered Transport Row: [Loop] [Prev] [● Play/Pause (68.dp)] [Next] [Auto-Play]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Surface(
                        onClick = { manager.isLoopOne = !manager.isLoopOne },
                        shape = CircleShape,
                        color = if (manager.isLoopOne) Color(0xFF1F2A22) else Color(0xFF14161D),
                        border = BorderStroke(
                            1.dp,
                            if (manager.isLoopOne) SpotifyAccentGreen else Color.White.copy(alpha = 0.14f),
                        ),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            LoopRepeatIcon(
                                active = manager.isLoopOne,
                                color = if (manager.isLoopOne) {
                                    SpotifyAccentGreen
                                } else {
                                    Color.White.copy(alpha = 0.78f)
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = { manager.skipPrevious() },
                        enabled = manager.hasPrevious,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.RoundedFilled.SkipPrevious,
                            contentDescription = "Previous track",
                            tint = if (manager.hasPrevious) Color.White else Color.White.copy(alpha = 0.30f),
                            modifier = Modifier.size(32.dp),
                        )
                    }

                    Surface(
                        onClick = { manager.togglePlay() },
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier.size(68.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (manager.isPlaying) {
                                    MaterialSymbols.RoundedFilled.Pause
                                } else {
                                    MaterialSymbols.RoundedFilled.PlayArrow
                                },
                                contentDescription = if (manager.isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = { manager.skipNext() },
                        enabled = manager.hasNext,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.RoundedFilled.SkipNext,
                            contentDescription = "Next track",
                            tint = if (manager.hasNext) Color.White else Color.White.copy(alpha = 0.30f),
                            modifier = Modifier.size(32.dp),
                        )
                    }

                    Surface(
                        onClick = { manager.isAutoPlayEnabled = !manager.isAutoPlayEnabled },
                        shape = CircleShape,
                        color = if (manager.isAutoPlayEnabled) Color(0xFF1F2A22) else Color(0xFF14161D),
                        border = BorderStroke(
                            1.dp,
                            if (manager.isAutoPlayEnabled) SpotifyAccentGreen else Color.White.copy(alpha = 0.14f),
                        ),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AutoPlayFlowIcon(
                                active = manager.isAutoPlayEnabled,
                                color = if (manager.isAutoPlayEnabled) {
                                    SpotifyAccentGreen
                                } else {
                                    Color.White.copy(alpha = 0.78f)
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Clean Mute toggle centered below without extra track/anime text
                Surface(
                    onClick = { manager.toggleMute() },
                    shape = CircleShape,
                    color = Color(0xFF14161D),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (manager.isMuted) {
                                MaterialSymbols.RoundedFilled.VolumeOff
                            } else {
                                MaterialSymbols.RoundedFilled.VolumeUp
                            },
                            contentDescription = "Mute",
                            tint = if (manager.isMuted) SpotifyAccentGreen else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

/**
 * Compact square floating player shortcut docked above the bottom nav bar on the right edge,
 * showing album cover + animated 3-bar audio visualizer. Tapping expands the fullscreen player.
 */
@Composable
fun FloatingThemeMiniPlayerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val manager = AnimeThemePlaybackManager
    val song = manager.currentSong ?: return
    val coverUrl = remember(song.artworkUrl, manager.fallbackArtworkUrl) {
        upgradeThemeArtworkUrl(song.artworkUrl) ?: manager.fallbackArtworkUrl
    }
    val shape = remember { RoundedCornerShape(11.dp) }

    Surface(
        onClick = onClick,
        shape = shape,
        color = Color(0xFF12141B),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
        shadowElevation = 12.dp,
        modifier = modifier.size(52.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = song.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = MaterialSymbols.Rounded.MusicNote,
                    contentDescription = song.title,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(22.dp),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f)),
            )

            AudioVisualizerBars(
                isPlaying = manager.isPlaying,
                modifier = Modifier.size(width = 22.dp, height = 18.dp),
            )
        }
    }
}

@Composable
private fun AudioVisualizerBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val h1: Float
    val h2: Float
    val h3: Float
    if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "miniBars")
        val bar1 by transition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.96f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 420, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar1",
        )
        val bar2 by transition.animateFloat(
            initialValue = 0.92f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 360, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar2",
        )
        val bar3 by transition.animateFloat(
            initialValue = 0.44f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar3",
        )
        h1 = bar1
        h2 = bar2
        h3 = bar3
    } else {
        h1 = 0.35f
        h2 = 0.65f
        h3 = 0.45f
    }

    Canvas(modifier = modifier) {
        val barWidth = size.width * 0.20f
        val gap = (size.width - barWidth * 3f) / 2f
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val heights = floatArrayOf(h1, h2, h3)
        for (i in 0..2) {
            val barH = (size.height * heights[i]).coerceAtLeast(barWidth)
            val left = i * (barWidth + gap)
            val top = size.height - barH
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(barWidth, barH),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun SquareAlbumPosterStage(
    coverUrl: String?,
    songTitle: String,
    isBuffering: Boolean,
    modifier: Modifier = Modifier,
) {
    val squareShape = remember { RoundedCornerShape(14.dp) }
    Box(
        modifier = modifier
            .shadow(28.dp, squareShape)
            .clip(squareShape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), squareShape)
            .background(Color(0xFF141822)),
        contentAlignment = Alignment.Center,
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = songTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = MaterialSymbols.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(64.dp),
            )
        }
        if (isBuffering) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

@Composable
private fun FullscreenSquareIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.12f
        val c = w * 0.28f
        // Top-left
        drawLine(color, Offset(w * 0.10f, h * 0.10f), Offset(w * 0.10f + c, h * 0.10f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.10f, h * 0.10f), Offset(w * 0.10f, h * 0.10f + c), sw, StrokeCap.Round)
        // Top-right
        drawLine(color, Offset(w * 0.90f - c, h * 0.10f), Offset(w * 0.90f, h * 0.10f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.90f, h * 0.10f), Offset(w * 0.90f, h * 0.10f + c), sw, StrokeCap.Round)
        // Bottom-left
        drawLine(color, Offset(w * 0.10f, h * 0.90f), Offset(w * 0.10f + c, h * 0.90f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.10f, h * 0.90f - c), Offset(w * 0.10f, h * 0.90f), sw, StrokeCap.Round)
        // Bottom-right
        drawLine(color, Offset(w * 0.90f - c, h * 0.90f), Offset(w * 0.90f, h * 0.90f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.90f, h * 0.90f - c), Offset(w * 0.90f, h * 0.90f), sw, StrokeCap.Round)
    }
}

@Composable
private fun AutoPlayFlowIcon(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.105f
        drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.42f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.42f, h * 0.30f), Offset(w * 0.58f, h * 0.70f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.70f), Offset(w * 0.84f, h * 0.70f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.70f), Offset(w * 0.42f, h * 0.70f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.42f, h * 0.70f), Offset(w * 0.58f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.72f, h * 0.18f), Offset(w * 0.84f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.72f, h * 0.42f), Offset(w * 0.84f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.72f, h * 0.58f), Offset(w * 0.84f, h * 0.70f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.72f, h * 0.82f), Offset(w * 0.84f, h * 0.70f), sw, StrokeCap.Round)
        if (active) {
            drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.50f, h * 0.94f))
        }
    }
}

@Composable
private fun ModeSwitchTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(22.dp)
            .clip(CircleShape)
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else Color.White.copy(alpha = 0.78f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ExpandArrowsIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        // Top-right outward arrow
        drawLine(color, Offset(w * 0.56f, h * 0.44f), Offset(w * 0.88f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.12f), Offset(w * 0.88f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.88f, h * 0.12f), Offset(w * 0.88f, h * 0.42f), sw, StrokeCap.Round)
        // Bottom-left outward arrow
        drawLine(color, Offset(w * 0.44f, h * 0.56f), Offset(w * 0.12f, h * 0.88f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, h * 0.58f), Offset(w * 0.12f, h * 0.88f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, h * 0.88f), Offset(w * 0.42f, h * 0.88f), sw, StrokeCap.Round)
    }
}

@Composable
private fun LoopRepeatIcon(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.105f
        // Top horizontal + arrow right
        drawLine(color, Offset(w * 0.22f, h * 0.30f), Offset(w * 0.78f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.22f, h * 0.30f), Offset(w * 0.22f, h * 0.50f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.66f, h * 0.16f), Offset(w * 0.80f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.66f, h * 0.44f), Offset(w * 0.80f, h * 0.30f), sw, StrokeCap.Round)
        // Bottom horizontal + arrow left
        drawLine(color, Offset(w * 0.78f, h * 0.70f), Offset(w * 0.22f, h * 0.70f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.78f, h * 0.70f), Offset(w * 0.78f, h * 0.50f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.56f), Offset(w * 0.20f, h * 0.70f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.84f), Offset(w * 0.20f, h * 0.70f), sw, StrokeCap.Round)
        if (active) {
            drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.50f, h * 0.94f))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
