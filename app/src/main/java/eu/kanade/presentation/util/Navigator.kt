package eu.kanade.presentation.util

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.core.stack.StackEvent
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.transitions.ScreenTransitionContent
import eu.kanade.tachiyomi.ui.home.AnilistAnimeDetailScreen
import soup.compose.material.motion.animation.materialSharedAxisX
import soup.compose.material.motion.animation.rememberSlideDistance

/**
 * For invoking back press to the parent activity
 */
val LocalBackPress: ProvidableCompositionLocal<(() -> Unit)?> = staticCompositionLocalOf { null }

interface Tab : cafe.adriel.voyager.navigator.tab.Tab {
    suspend fun onReselect(navigator: Navigator) {}

    // AM (TAB_HOLD) -->
    suspend fun onReselectHold(navigator: Navigator) {}
    // <-- AM (TAB_HOLD)
}

abstract class Screen : Screen {

    override val key: ScreenKey = uniqueScreenKey
}

interface AssistContentScreen {
    fun onProvideAssistUrl(): String?
}

object AnimeDetailOriginTracker {
    @Volatile
    private var pendingOrigin: Pair<Rect, Long>? = null

    fun recordOrigin(bounds: Rect?) {
        if (bounds == null || bounds.isEmpty) return
        pendingOrigin = bounds to SystemClock.uptimeMillis()
    }

    fun consumeOrigin(): Rect? {
        val recorded = pendingOrigin ?: return null
        pendingOrigin = null
        return if (SystemClock.uptimeMillis() - recorded.second <= 1500L) {
            recorded.first
        } else {
            null
        }
    }
}

fun Modifier.clickableWithDetailOrigin(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val boundsHolder = remember {
        object {
            var bounds: Rect? = null
        }
    }
    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                boundsHolder.bounds = coords.boundsInRoot()
            }
        }
        .clickable(enabled = enabled) {
            AnimeDetailOriginTracker.recordOrigin(boundsHolder.bounds)
            onClick()
        }
}

private fun detailTransformSpec(
    origin: Rect?,
    containerBounds: Rect?,
): Pair<TransformOrigin, Float> {
    val container = containerBounds?.takeIf { !it.isEmpty }
        ?: return TransformOrigin.Center to 0.86f
    val rect = origin?.takeIf { !it.isEmpty }
        ?: return TransformOrigin.Center to 0.86f
    val isHeroCard = rect.width >= container.width * 0.75f
    return if (isHeroCard) {
        val pivotY = ((rect.center.y - container.top) / container.height).coerceIn(0.20f, 0.45f)
        val heightScale = (rect.height / container.height).coerceIn(0.78f, 0.90f)
        TransformOrigin(0.5f, pivotY) to heightScale
    } else {
        val pivotX = ((rect.center.x - container.left) / container.width).coerceIn(0.05f, 0.95f)
        val pivotY = ((rect.center.y - container.top) / container.height).coerceIn(0.05f, 0.95f)
        val widthRatio = (rect.width / container.width).coerceIn(0.18f, 0.52f)
        TransformOrigin(pivotX, pivotY) to widthRatio
    }
}

@Composable
fun DefaultNavigatorScreenTransition(
    navigator: Navigator,
    modifier: Modifier = Modifier,
) {
    val slideDistance = rememberSlideDistance()
    val containerBoundsHolder = remember {
        object {
            var bounds: Rect? = null
        }
    }
    ScreenTransition(
        navigator = navigator,
        transition = {
            val isOpeningDetail =
                targetState is AnilistAnimeDetailScreen && navigator.lastEvent != StackEvent.Pop
            val isClosingDetail =
                initialState is AnilistAnimeDetailScreen && navigator.lastEvent == StackEvent.Pop

            when {
                isOpeningDetail -> {
                    val targetScreen = targetState as AnilistAnimeDetailScreen
                    val container = containerBoundsHolder.bounds
                    val origin = targetScreen.originBounds
                    val isHeroCard = container != null && !container.isEmpty &&
                        origin != null && !origin.isEmpty &&
                        origin.width >= container.width * 0.75f
                    if (isHeroCard) {
                        // Expand downward from the featured hero card like the More/Less synopsis animation
                        ContentTransform(
                            targetContentEnter = expandVertically(
                                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                                expandFrom = Alignment.Top,
                                initialHeight = { fullHeight ->
                                    origin.height.toInt().coerceIn(fullHeight / 3, (fullHeight * 0.85f).toInt())
                                },
                            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                            initialContentExit = fadeOut(
                                animationSpec = tween(durationMillis = 220, delayMillis = 100),
                            ),
                            targetContentZIndex = 1f,
                        )
                    } else {
                        val (pivot, initialScale) = detailTransformSpec(
                            origin = origin,
                            containerBounds = container,
                        )
                        ContentTransform(
                            targetContentEnter = scaleIn(
                                animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                                initialScale = initialScale,
                                transformOrigin = pivot,
                            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                            initialContentExit = fadeOut(
                                animationSpec = tween(durationMillis = 240, delayMillis = 60),
                            ),
                            targetContentZIndex = 1f,
                        )
                    }
                }
                isClosingDetail -> {
                    val initialScreen = initialState as AnilistAnimeDetailScreen
                    val container = containerBoundsHolder.bounds
                    val origin = initialScreen.originBounds
                    val isHeroCard = container != null && !container.isEmpty &&
                        origin != null && !origin.isEmpty &&
                        origin.width >= container.width * 0.75f
                    if (isHeroCard) {
                        // Shrink back up into the featured hero card like the Less synopsis animation
                        ContentTransform(
                            targetContentEnter = fadeIn(animationSpec = tween(durationMillis = 180)),
                            initialContentExit = shrinkVertically(
                                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                                shrinkTowards = Alignment.Top,
                                targetHeight = { fullHeight ->
                                    origin.height.toInt().coerceIn(fullHeight / 3, (fullHeight * 0.85f).toInt())
                                },
                            ) + fadeOut(
                                animationSpec = tween(durationMillis = 180, delayMillis = 100),
                            ),
                            targetContentZIndex = -1f,
                        )
                    } else {
                        val (pivot, targetScale) = detailTransformSpec(
                            origin = origin,
                            containerBounds = container,
                        )
                        ContentTransform(
                            targetContentEnter = fadeIn(animationSpec = tween(durationMillis = 200)),
                            initialContentExit = scaleOut(
                                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                                targetScale = targetScale,
                                transformOrigin = pivot,
                            ) + fadeOut(
                                animationSpec = tween(durationMillis = 200, delayMillis = 60),
                            ),
                            targetContentZIndex = -1f,
                        )
                    }
                }
                else -> {
                    materialSharedAxisX(
                        forward = navigator.lastEvent != StackEvent.Pop,
                        slideDistance = slideDistance,
                    )
                }
            }
        },
        modifier = modifier.onGloballyPositioned { coords ->
            if (coords.isAttached) {
                containerBoundsHolder.bounds = coords.boundsInRoot()
            }
        },
    )
}

@Composable
fun ScreenTransition(
    navigator: Navigator,
    transition: AnimatedContentTransitionScope<Screen>.() -> ContentTransform,
    modifier: Modifier = Modifier,
    content: ScreenTransitionContent = { it.Content() },
) {
    AnimatedContent(
        targetState = navigator.lastItem,
        transitionSpec = transition,
        modifier = modifier,
        label = "transition",
    ) { screen ->
        navigator.saveableState("transition", screen) {
            content(screen)
        }
    }

    BackHandler(enabled = navigator.canPop, onBack = navigator::pop)
}
