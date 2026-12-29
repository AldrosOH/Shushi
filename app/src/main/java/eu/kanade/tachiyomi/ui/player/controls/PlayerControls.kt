package eu.kanade.tachiyomi.ui.player.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import mihon.app.di.appGraph
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.constraintlayout.compose.Dimension
import eu.kanade.tachiyomi.ui.player.Panels
import eu.kanade.tachiyomi.ui.player.PlayerUpdates
import eu.kanade.tachiyomi.ui.player.PlayerViewModel
import eu.kanade.tachiyomi.ui.player.PlayerViewModel.PlayerEvent
import eu.kanade.tachiyomi.ui.player.Sheets
import eu.kanade.tachiyomi.ui.player.controls.components.BrightnessSlider
import eu.kanade.tachiyomi.ui.player.controls.components.ControlsButton
import eu.kanade.tachiyomi.ui.player.controls.components.MultipleSpeedPlayerUpdate
import eu.kanade.tachiyomi.ui.player.controls.components.SeekbarWithTimers
import eu.kanade.tachiyomi.ui.player.controls.components.TextPlayerUpdate
import eu.kanade.tachiyomi.ui.player.controls.components.ThumbnailPreview
import eu.kanade.tachiyomi.ui.player.controls.components.VolumeSlider
import kotlinx.coroutines.delay
import mihon.icons.custommaterialsymbols.CustomMaterialSymbols
import mihon.icons.custommaterialsymbols.rounded.ResetZoom
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Lock
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

@Suppress("CompositionLocalAllowlist")
val LocalPlayerButtonsClickEvent = staticCompositionLocalOf { {} }

@Composable
fun PlayerControls(
    isLandscape: Boolean,
    stateData: PlayerViewModel.PlayerStateData,
    uiData: PlayerViewModel.PlayerUiData,
    playbackData: PlayerViewModel.PlayerPlaybackData,
    onBack: () -> Unit,
    onPlayerEvent: (PlayerEvent) -> Unit,
    mpvVolume: Int?,
    pausedForCache: Boolean?,
    coreIdle: Boolean?,
    readAhead: Float?,
    remaining: Int?,
    playbackSpeed: Float?,
    modifier: Modifier = Modifier,
) {
    val transparentOverlay by animateFloatAsState(
        if (uiData.controlsShown && !uiData.isControlsLocked) .8f else 0f,
        animationSpec = playerControlsExitAnimationSpec(),
        label = "controls_transparent_overlay",
    )

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
    ) {
        ConstraintLayout(
            modifier = modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        Pair(0f, Color.Black),
                        Pair(.2f, Color.Transparent),
                        Pair(.7f, Color.Transparent),
                        Pair(1f, Color.Black),
                    ),
                    alpha = transparentOverlay,
                )
                .padding(horizontal = MaterialTheme.padding.medium),
        ) {
            val (topLeftControls, topRightControls) = createRefs()
            val (volumeSlider, brightnessSlider) = createRefs()
            val unlockControlsButton = createRef()
            val (bottomRightControls, bottomLeftControls) = createRefs()
            val titleOverlay = createRef()
            val centerControls = createRef()
            val thumbnail = createRef()
            val seekbar = createRef()
            val (playerUpdates) = createRefs()
            val skipButton = createRef()
            val resetTransform = createRef()

            LaunchedEffect(playbackData.currentVolume, mpvVolume, uiData.isVolumeSliderShown) {
                delay(2.seconds)
                if (uiData.isVolumeSliderShown) onPlayerEvent(PlayerEvent.ShowVolumeSlider(false))
            }
            LaunchedEffect(playbackData.currentBrightness, uiData.isBrightnessSliderShown) {
                delay(2.seconds)
                if (uiData.isBrightnessSliderShown) onPlayerEvent(PlayerEvent.ShowBrightnessSlider(false))
            }
            AnimatedVisibility(
                visible = uiData.isBrightnessSliderShown,
                enter = if (!uiData.reduceMotion) {
                    slideInHorizontally(playerControlsEnterAnimationSpec()) {
                        if (uiData.swapVolumeAndBrightness) it else -it
                    } +
                        fadeIn(
                            playerControlsEnterAnimationSpec(),
                        )
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutHorizontally(playerControlsExitAnimationSpec()) {
                        if (uiData.swapVolumeAndBrightness) it else -it
                    } +
                        fadeOut(
                            playerControlsExitAnimationSpec(),
                        )
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(brightnessSlider) {
                    if (uiData.swapVolumeAndBrightness) {
                        start.linkTo(parent.start, MaterialTheme.padding.medium)
                    } else {
                        end.linkTo(parent.end, MaterialTheme.padding.medium)
                    }
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                },
            ) {
                BrightnessSlider(
                    brightness = playbackData.currentBrightness,
                    positiveRange = 0f..1f,
                    negativeRange = 0f..0.75f,
                )
            }

            AnimatedVisibility(
                visible = uiData.isVolumeSliderShown,
                enter = if (!uiData.reduceMotion) {
                    slideInHorizontally(playerControlsEnterAnimationSpec()) {
                        if (uiData.swapVolumeAndBrightness) it else -it
                    } +
                        fadeIn(
                            playerControlsEnterAnimationSpec(),
                        )
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutHorizontally(playerControlsExitAnimationSpec()) {
                        if (uiData.swapVolumeAndBrightness) it else -it
                    } +
                        fadeOut(
                            playerControlsExitAnimationSpec(),
                        )
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(volumeSlider) {
                    if (uiData.swapVolumeAndBrightness) {
                        end.linkTo(parent.end, MaterialTheme.padding.medium)
                    } else {
                        start.linkTo(parent.start, MaterialTheme.padding.medium)
                    }
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                },
            ) {
                VolumeSlider(
                    volume = playbackData.currentVolume,
                    mpvVolume = mpvVolume ?: 100,
                    range = 0..stateData.maxVolume,
                    boostRange = if (uiData.boostCap > 0) 0..uiData.boostCap else null,
                    displayAsPercentage = uiData.displayVolumeAsPercentage,
                )
            }

            LaunchedEffect(uiData.playerUpdate) {
                if (uiData.playerUpdate is PlayerUpdates.DoubleSpeed || uiData.playerUpdate is PlayerUpdates.None) {
                    return@LaunchedEffect
                }
                delay(2.seconds)
                onPlayerEvent(PlayerEvent.ShowPlayerUpdate(PlayerUpdates.None))
            }
            AnimatedVisibility(
                visible = uiData.playerUpdate !is PlayerUpdates.None,
                enter = fadeIn(playerControlsEnterAnimationSpec()),
                exit = fadeOut(playerControlsExitAnimationSpec()),
                modifier = Modifier.constrainAs(playerUpdates) {
                    linkTo(parent.start, parent.end)
                    linkTo(parent.top, parent.bottom, bias = 0.2f)
                },
            ) {
                when (val p = uiData.playerUpdate) {
                    PlayerUpdates.None -> {}
                    is PlayerUpdates.DoubleSpeed -> MultipleSpeedPlayerUpdate(p.speed)
                    is PlayerUpdates.AspectRatio -> TextPlayerUpdate(
                        stringResource(p.aspect.titleRes),
                    )
                    is PlayerUpdates.ShowText -> TextPlayerUpdate(p.value)
                    is PlayerUpdates.ShowTextResource -> TextPlayerUpdate(
                        stringResource(p.textResource),
                    )
                    is PlayerUpdates.Transform -> TextPlayerUpdate(
                        stringResource(AMMR.strings.player_zoom, p.zoom),
                    )
                }
            }

            AnimatedVisibility(
                visible = uiData.controlsShown && uiData.isControlsLocked,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.constrainAs(unlockControlsButton) {
                    top.linkTo(parent.top, MaterialTheme.padding.medium)
                    start.linkTo(parent.start, MaterialTheme.padding.medium)
                },
            ) {
                ControlsButton(
                    MaterialSymbols.RoundedFilled.Lock,
                    onClick = { onPlayerEvent(PlayerEvent.LockControls(false)) },
                )
            }

            AnimatedVisibility(
                visible = (
                    uiData.controlsShown && (!uiData.isControlsLocked || playbackData.gestureSeekAmount != null)
                    ) ||
                    (pausedForCache == true || (coreIdle == true && !playbackData.paused)) ||
                    uiData.isLoadingEpisode,
                enter = fadeIn(playerControlsEnterAnimationSpec()),
                exit = fadeOut(playerControlsExitAnimationSpec()),
                modifier = Modifier.constrainAs(centerControls) {
                    end.linkTo(parent.absoluteRight)
                    start.linkTo(parent.absoluteLeft)
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                },
            ) {
                MiddlePlayerControls(
                    onSeekBackward = { onPlayerEvent(PlayerEvent.SeekBy(-10)) },
                    onSeekForward = { onPlayerEvent(PlayerEvent.SeekBy(10)) },
                    isStopped = stateData.isStopped,
                    isLoading = pausedForCache == true || (coreIdle == true && !playbackData.paused),
                    isLoadingEpisode = uiData.isLoadingEpisode,
                    controlsShown = uiData.controlsShown,
                    areControlsLocked = uiData.isControlsLocked,
                    showLoadingCircle = uiData.showLoadingCircle,
                    paused = playbackData.paused,
                    gestureSeekAmount = playbackData.gestureSeekAmount,
                    onPlayPauseClick = { onPlayerEvent(PlayerEvent.PlayPause) },
                    enter = fadeIn(playerControlsEnterAnimationSpec()),
                    exit = fadeOut(playerControlsExitAnimationSpec()),
                )
            }
            val context = LocalContext.current
            var animeLogoUrl by remember(uiData.animeTitle) { mutableStateOf<String?>(null) }
            var logoFailed by remember(uiData.animeTitle) { mutableStateOf(false) }
            var showTextTitle by remember(uiData.animeTitle) { mutableStateOf(false) }

            LaunchedEffect(uiData.animeTitle) {
                logoFailed = false
                showTextTitle = false
                animeLogoUrl = if (uiData.animeTitle.isNotBlank()) {
                    runCatching {
                        context.appGraph.anilistDiscoveryRepository.resolveCachedTitleLogoUrl(uiData.animeTitle)
                    }.getOrNull()
                } else {
                    null
                }
            }

            AnimatedVisibility(
                visible = uiData.controlsShown && !uiData.isControlsLocked && !playbackData.isSeeking,
                enter = fadeIn(playerControlsEnterAnimationSpec()),
                exit = fadeOut(playerControlsExitAnimationSpec()),
                modifier = Modifier.constrainAs(titleOverlay) {
                    start.linkTo(seekbar.start, 16.dp)
                    bottom.linkTo(seekbar.top, 4.dp)
                },
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = if (isLandscape) 260.dp else 210.dp)
                        .clickable {
                            if (!animeLogoUrl.isNullOrBlank() && !logoFailed) {
                                showTextTitle = !showTextTitle
                            } else {
                                onPlayerEvent(PlayerEvent.ShowEpisodeDialog)
                            }
                        },
                ) {
                    if (!animeLogoUrl.isNullOrBlank() && !logoFailed && !showTextTitle) {
                        AsyncImage(
                            model = animeLogoUrl,
                            contentDescription = uiData.animeTitle,
                            contentScale = ContentScale.Fit,
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .widthIn(max = if (isLandscape) 220.dp else 180.dp)
                                .heightIn(min = 26.dp, max = if (isLandscape) 50.dp else 42.dp)
                                .padding(bottom = 2.dp),
                        )
                    } else if (uiData.animeTitle.isNotBlank()) {
                        Text(
                            text = uiData.animeTitle.uppercase(),
                            color = Color.White,
                            fontSize = if (isLandscape) 20.sp else 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = if (isLandscape) 23.sp else 20.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (uiData.mediaTitle.isNotBlank()) {
                        Text(
                            text = uiData.mediaTitle,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = (uiData.controlsShown || uiData.seekBarShown) && !uiData.isControlsLocked,
                enter = if (!uiData.reduceMotion) {
                    slideInVertically(playerControlsEnterAnimationSpec()) { it } +
                        fadeIn(playerControlsEnterAnimationSpec())
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutVertically(playerControlsExitAnimationSpec()) { it } +
                        fadeOut(playerControlsExitAnimationSpec())
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(seekbar) {
                    bottom.linkTo(bottomLeftControls.top)
                },
            ) {
                SeekbarWithTimers(
                    playerPosition = playbackData.position.toFloat(),
                    seekPosition = playbackData.seekPosition,
                    isGestureSeeking = playbackData.isGestureSeeking,
                    isSeeking = playbackData.isSeeking,
                    duration = playbackData.duration.toFloat(),
                    remaining = remaining?.toFloat() ?: 0f,
                    readAheadValue = readAhead ?: 0f,
                    onValueChange = { onPlayerEvent(PlayerEvent.Seek(it.roundToInt())) },
                    onValueChangeFinished = { onPlayerEvent(PlayerEvent.SeekFinished(it.roundToInt())) },
                    timersInverted = Pair(false, uiData.invertDuration),
                    durationTimerOnCLick = { onPlayerEvent(PlayerEvent.ToggleDurationTimer) },
                    positionTimerOnClick = { },
                    chapters = stateData.chapters,
                )
            }

            AnimatedVisibility(
                visible = uiData.controlsShown && !uiData.isControlsLocked,
                enter = if (!uiData.reduceMotion) {
                    slideInHorizontally(playerControlsEnterAnimationSpec()) { -it } +
                        fadeIn(playerControlsEnterAnimationSpec())
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutHorizontally(playerControlsExitAnimationSpec()) { -it } +
                        fadeOut(playerControlsExitAnimationSpec())
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(topLeftControls) {
                    if (isLandscape) {
                        end.linkTo(topRightControls.start)
                    } else {
                        end.linkTo(parent.end)
                    }
                    top.linkTo(parent.top, MaterialTheme.padding.medium)
                    start.linkTo(parent.start)
                    width = Dimension.fillToConstraints
                },
            ) {
                TopLeftPlayerControls(
                    animeTitle = uiData.animeTitle,
                    mediaTitle = uiData.mediaTitle,
                    onTitleClick = { onPlayerEvent(PlayerEvent.ShowEpisodeDialog) },
                    onBackClick = onBack,
                )
            }

            AnimatedVisibility(
                visible = uiData.controlsShown && !uiData.isControlsLocked,
                enter = if (!uiData.reduceMotion) {
                    slideInHorizontally(playerControlsEnterAnimationSpec()) { it } +
                        fadeIn(playerControlsEnterAnimationSpec())
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutHorizontally(playerControlsExitAnimationSpec()) { it } +
                        fadeOut(playerControlsExitAnimationSpec())
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(topRightControls) {
                    if (isLandscape) {
                        top.linkTo(parent.top, MaterialTheme.padding.medium)
                    } else {
                        top.linkTo(topLeftControls.bottom)
                    }
                    end.linkTo(parent.end)
                },
            ) {
                TopRightPlayerControls(
                    onSubtitlesClick = { onPlayerEvent(PlayerEvent.SetSheet(Sheets.SubtitleTracks)) },
                    onSubtitlesLongClick = { onPlayerEvent(PlayerEvent.SetPanel(Panels.SubtitleSettings)) },
                    onAudioClick = { onPlayerEvent(PlayerEvent.SetSheet(Sheets.AudioTracks)) },
                    onAudioLongClick = { onPlayerEvent(PlayerEvent.SetPanel(Panels.AudioDelay)) },
                    onQualityClick = { onPlayerEvent(PlayerEvent.SetSheet(Sheets.QualityTracks)) },
                    isEpisodeOnline = stateData.isEpisodeOnline,
                    onAspectClick = { onPlayerEvent(PlayerEvent.ChangeAspect) },
                    onMoreClick = { onPlayerEvent(PlayerEvent.SetSheet(Sheets.More)) },
                    onMoreLongClick = { onPlayerEvent(PlayerEvent.SetPanel(Panels.VideoFilters)) },
                )
            }

            val skipChapterKey = uiData.skipIntroText
            var autoSkipVisible by remember(skipChapterKey) { mutableStateOf(false) }
            var dismissedAfterControlsHide by remember(skipChapterKey) { mutableStateOf(false) }
            var sawControlsDuringChapter by remember(skipChapterKey) { mutableStateOf(false) }

            LaunchedEffect(skipChapterKey) {
                if (skipChapterKey != null) {
                    autoSkipVisible = true
                    delay(8.seconds)
                    autoSkipVisible = false
                } else {
                    autoSkipVisible = false
                }
            }

            LaunchedEffect(uiData.controlsShown, skipChapterKey) {
                if (skipChapterKey == null) return@LaunchedEffect
                if (uiData.controlsShown) {
                    sawControlsDuringChapter = true
                } else if (sawControlsDuringChapter) {
                    dismissedAfterControlsHide = true
                    autoSkipVisible = false
                }
            }

            val showSkipButton = !uiData.isControlsLocked && when {
                skipChapterKey != null -> uiData.controlsShown || (autoSkipVisible && !dismissedAfterControlsHide)
                uiData.primaryButton != null -> uiData.controlsShown
                else -> false
            }

            AnimatedVisibility(
                visible = showSkipButton,
                enter = fadeIn(tween(250)) + slideInVertically(tween(250)) { it / 2 },
                exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { it / 2 },
                modifier = Modifier.constrainAs(skipButton) {
                    end.linkTo(seekbar.end, MaterialTheme.padding.small)
                    if (uiData.controlsShown) {
                        bottom.linkTo(seekbar.top, 8.dp)
                    } else {
                        bottom.linkTo(parent.bottom, 28.dp)
                    }
                },
            ) {
                SkipIntroControls(
                    customButton = uiData.primaryButton,
                    customButtonTitle = uiData.primaryButtonTitle,
                    skipIntroButton = uiData.skipIntroText,
                    onPressSkipIntroButton = { onPlayerEvent(PlayerEvent.SkipIntro) },
                    onCustomButtonClick = { onPlayerEvent(PlayerEvent.ExecuteCustomButton(false)) },
                    onCustomButtonLongClick = { onPlayerEvent(PlayerEvent.ExecuteCustomButton(true)) },
                )
            }

            AnimatedVisibility(
                visible = uiData.controlsShown && !uiData.isControlsLocked && uiData.showResetTransform,
                enter = if (!uiData.reduceMotion) {
                    slideInVertically(playerControlsEnterAnimationSpec()) { it } +
                        fadeIn(playerControlsEnterAnimationSpec())
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutVertically(playerControlsExitAnimationSpec()) { it } +
                        fadeOut(playerControlsExitAnimationSpec())
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(resetTransform) {
                    start.linkTo(seekbar.start, MaterialTheme.padding.small)
                    bottom.linkTo(seekbar.top)
                },
            ) {
                ControlsButton(
                    icon = CustomMaterialSymbols.Rounded.ResetZoom,
                    onClick = { onPlayerEvent(PlayerEvent.ResetTransform) },
                )
            }

            AnimatedVisibility(
                visible = uiData.controlsShown && !uiData.isControlsLocked,
                enter = if (!uiData.reduceMotion) {
                    slideInHorizontally(playerControlsEnterAnimationSpec()) { it } +
                        fadeIn(playerControlsEnterAnimationSpec())
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutHorizontally(playerControlsExitAnimationSpec()) { it } +
                        fadeOut(playerControlsExitAnimationSpec())
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(bottomRightControls) {
                    bottom.linkTo(parent.bottom, MaterialTheme.padding.small)
                    end.linkTo(seekbar.end)
                },
            ) {
                BottomRightPlayerControls(
                    hasNextEpisode = stateData.hasNextEpisode,
                    onAllEpisodesClick = { onPlayerEvent(PlayerEvent.ShowEpisodeDialog) },
                    onNextEpisodeClick = { onPlayerEvent(PlayerEvent.NextEpisode(true)) },
                )
            }

            AnimatedVisibility(
                visible = uiData.controlsShown && !uiData.isControlsLocked,
                enter = if (!uiData.reduceMotion) {
                    slideInHorizontally(playerControlsEnterAnimationSpec()) { -it } +
                        fadeIn(playerControlsEnterAnimationSpec())
                } else {
                    fadeIn(playerControlsEnterAnimationSpec())
                },
                exit = if (!uiData.reduceMotion) {
                    slideOutHorizontally(playerControlsExitAnimationSpec()) { -it } +
                        fadeOut(playerControlsExitAnimationSpec())
                } else {
                    fadeOut(playerControlsExitAnimationSpec())
                },
                modifier = Modifier.constrainAs(bottomLeftControls) {
                    if (isLandscape) {
                        bottom.linkTo(parent.bottom, MaterialTheme.padding.small)
                        end.linkTo(bottomRightControls.start)
                    } else {
                        bottom.linkTo(bottomRightControls.top)
                        end.linkTo(parent.end)
                    }
                    start.linkTo(seekbar.start)
                    width = Dimension.fillToConstraints
                },
            ) {
                BottomLeftPlayerControls(
                    playbackSpeed = playbackSpeed ?: uiData.playerSpeedPref,
                    showChapterIndicator = uiData.showChapterIndicator,
                    currentChapter = stateData.currentChapter,
                    onLockControls = { onPlayerEvent(PlayerEvent.LockControls(true)) },
                    onCycleRotation = { onPlayerEvent(PlayerEvent.CycleRotation) },
                    onPlaybackSpeedChange = { onPlayerEvent(PlayerEvent.ChangeSpeed(it)) },
                    onOpenSheet = { onPlayerEvent(PlayerEvent.SetSheet(it)) },
                )
            }

            ThumbnailPreview(
                visible = playbackData.isSeeking || playbackData.isGestureSeeking,
                image = playbackData.thumbnailImage,
                positionS = playbackData.seekPosition.toLong(),
                durationS = playbackData.duration.toLong(),
                chapters = stateData.chapters,
                modifier = Modifier.fillMaxWidth().constrainAs(thumbnail) {
                    bottom.linkTo(seekbar.top, MaterialTheme.padding.medium)
                },
            )
        }
    }
}

@Composable
@Preview(
    device = "spec:width=411dp,height=891dp,dpi=420,isRound=false,chinSize=0dp,orientation=landscape",
)
private fun PlayerControlsPreview() {
    MaterialTheme {
        PlayerControls(
            isLandscape = true,
            stateData = PlayerViewModel.PlayerStateData(
                maxVolume = 0,
                isEpisodeOnline = true,
                isPipAvailable = true,
            ),
            uiData = PlayerViewModel.PlayerUiData(
                animeTitle = "ef - a tale of memories.",
                mediaTitle = "Ep. 2 - Upon a Time",
                playerUpdate = PlayerUpdates.DoubleSpeed(2f),
            ),
            playbackData = PlayerViewModel.PlayerPlaybackData(
                currentVolume = 0,
                currentBrightness = 0f,
            ),
            onBack = { },
            onPlayerEvent = { },
            mpvVolume = 0,
            pausedForCache = false,
            coreIdle = false,
            readAhead = 0f,
            remaining = 0,
            playbackSpeed = 1f,
        )
    }
}

fun <T> playerControlsExitAnimationSpec(): FiniteAnimationSpec<T> = tween(
    durationMillis = 300,
    easing = FastOutSlowInEasing,
)

fun <T> playerControlsEnterAnimationSpec(): FiniteAnimationSpec<T> = tween(
    durationMillis = 100,
    easing = LinearOutSlowInEasing,
)
