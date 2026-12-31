// AM (NAVIGATION_PILL) -->
package eu.kanade.tachiyomi.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.ui.library.LibraryTab
import eu.kanade.tachiyomi.ui.more.MoreTab
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.util.collectAsState

private fun getOffsetX(numOfTabs: Int): Float = (0.5f * numOfTabs) - 0.5f

@Composable
fun NavigationPill(
    tabs: List<Tab>,
    labelFade: Int,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val tabNavigator = LocalTabNavigator.current
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val uiPreferences = remember { context.appGraph.uiPreferences }
    val transparencyEnabled by uiPreferences.navBarTransparencyEnabled.collectAsState()
    val opacityPercent by uiPreferences.navBarTransparencyOpacity.collectAsState()
    val isFloating by uiPreferences.floatingNavBar.collectAsState()
    val tintAlpha = (opacityPercent / 100f).coerceIn(0.10f, 0.95f)

    val pillHorizontalMargin = if (isFloating) 16.dp else 0.dp
    val barWidth = (configuration.screenWidthDp.dp - pillHorizontalMargin * 2).coerceAtLeast(220.dp)
    val pillItemWidth = barWidth / tabs.size
    val pillItemHeight = 32.dp
    val pillIndicatorWidth = (pillItemWidth - 24.dp).coerceIn(48.dp, 68.dp)

    val currentTabIndex by remember {
        derivedStateOf { tabs.indexOfFirst { it::class == tabNavigator.current::class } }
    }
    val indexedTabs = tabs.mapIndexed { index, tab -> index to tab }
    var oldIndex by remember { mutableIntStateOf(currentTabIndex) }

    val updateTab: (Int) -> Unit = { index ->
        val tab = indexedTabs.getOrNull(index)?.second ?: tabs[0]
        if (tab != tabNavigator.current) {
            tabNavigator.current = tab
        }
    }

    val navigationOffsetX = animateDpAsState(
        targetValue = pillItemWidth * (currentTabIndex - getOffsetX(tabs.size)),
        animationSpec = tween(durationMillis = labelFade * 2),
    )

    BackHandler(
        enabled = tabNavigator.current != LibraryTab,
        onBack = { updateTab(0) },
    )

    LaunchedEffect(currentTabIndex) {
        oldIndex = currentTabIndex
    }

    val pillShape = if (isFloating) RoundedCornerShape(32.dp) else androidx.compose.ui.graphics.RectangleShape

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isFloating) {
                    Modifier
                        .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        var flickOffsetX by remember { mutableFloatStateOf(0f) }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(pillShape)
                .selectableGroup()
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            flickOffsetX += dragAmount.x
                        },
                        onDragEnd = {
                            val newIndex = oldIndex + when {
                                flickOffsetX < 0F -> -1
                                flickOffsetX > 0F -> 1
                                else -> 0
                            }
                            flickOffsetX = 0F
                            updateTab(newIndex.coerceIn(0, tabs.size - 1))
                        },
                    )
                },
            shape = pillShape,
            color = Color.Transparent,
            border = if (isFloating) {
                androidx.compose.foundation.BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f))
            } else {
                null
            },
            shadowElevation = if (isFloating) 12.dp else 0.dp,
            tonalElevation = 0.dp,
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // Real frosted-glass backdrop blur of scrolling content behind the bottom nav bar
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(
                            if (transparencyEnabled && hazeState != null) {
                                Modifier.hazeEffect(
                                    state = hazeState,
                                    style = HazeStyle(
                                        backgroundColor = Color.Transparent,
                                        tint = HazeTint(Color(0xFF07090E).copy(alpha = tintAlpha)),
                                        blurRadius = 28.dp,
                                    ),
                                )
                            } else {
                                Modifier.background(
                                    if (transparencyEnabled) {
                                        Color(0xFF07090E).copy(alpha = tintAlpha)
                                    } else {
                                        Color(0xFF07090E)
                                    },
                                )
                            },
                        ),
                )

                if (!isFloating) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .align(Alignment.TopCenter)
                            .background(Color.White.copy(alpha = 0.16f)),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isFloating) {
                                Modifier.padding(top = 6.dp, bottom = 6.dp)
                            } else {
                                Modifier
                                    .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                                    .padding(top = 6.dp, bottom = 4.dp)
                            },
                        ),
                ) {
                    NavigationPillItemBackground(
                        pillWidth = pillIndicatorWidth,
                        pillHeight = pillItemHeight,
                        pillOffsetX = navigationOffsetX,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTagsAsResourceId = true },
                    ) {
                        tabs.fastForEachIndexed { index, tab ->
                            NavigationPillItem(tab, index, updateTab, pillItemWidth, pillItemHeight)
                        }
                    }
                }
            }
        }
    }
}

private val NavBarSurfaceColor = Color(0xFF000000)
private val NavBarActiveColor = Color.White
private val NavBarInactiveColor = Color(0xFF8E8E93)

@Composable
private fun NavigationPillItem(
    tab: Tab,
    tabIndex: Int,
    updateTab: (Int) -> Unit,
    pillItemWidth: Dp,
    pillItemHeight: Dp,
) {
    val tabNavigator = LocalTabNavigator.current
    val navigator = LocalNavigator.currentOrThrow

    val scope = rememberCoroutineScope()
    val selected = tabNavigator.current::class == tab::class
    val itemColor by animateColorAsState(
        targetValue = if (selected) NavBarActiveColor else NavBarInactiveColor,
        label = "navItemColor",
    )
    val onClick: () -> Unit = {
        if (!selected) {
            updateTab(tabIndex)
        } else {
            scope.launch { tab.onReselect(navigator) }
        }
    }

    // AM (TAB_HOLD) -->
    val onLongClick: () -> Unit = {
        if (selected) {
            scope.launch { tab.onReselectHold(navigator) }
        }
    }
    // <-- AM (TAB_HOLD)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(width = pillItemWidth, height = pillItemHeight)
                .clip(RoundedCornerShape(16.dp))
                // AM (TAB_HOLD) -->
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = true,
                    role = Role.Tab,
                    onLongClick = onLongClick,
                    onClick = onClick,
                )
                .semantics {
                    this.selected = selected
                }
                .testTag("tab_${tab.options.title}"),
            // <-- AM (TAB_HOLD)
            contentAlignment = Alignment.Center,
        ) {
            NavigationIconItem(tab = tab, tint = itemColor)
        }

        Text(
            text = tab.options.title,
            color = itemColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 13.sp,
            letterSpacing = 0.sp,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp, bottom = 1.dp),
        )
    }
}

@Composable
private fun NavigationIconItem(
    tab: Tab,
    tint: Color,
) {
    val context = LocalContext.current
    BadgedBox(
        badge = {
            when {
                MoreTab::class.isInstance(tab) -> {
                    val count by produceState(initialValue = 0) {
                        val pref = context.appGraph.sourcePreferences
                        pref.extensionUpdatesCount.changes().collectLatest { value = it }
                    }
                    if (count > 0) {
                        Badge {
                            val desc = pluralStringResource(
                                MR.plurals.update_check_notification_ext_updates,
                                count = count,
                                count,
                            )
                            Text(
                                text = count.toString(),
                                modifier = Modifier.semantics { contentDescription = desc },
                            )
                        }
                    }
                }
            }
        },
    ) {
        Icon(
            painter = tab.options.icon!!,
            contentDescription = tab.options.title,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun NavigationPillItemBackground(
    pillWidth: Dp,
    pillHeight: Dp,
    pillOffsetX: State<Dp>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .requiredWidth(pillWidth)
            .height(pillHeight)
            .graphicsLayer {
                translationX = pillOffsetX.value.toPx()
            }
            .background(
                color = Color.White.copy(alpha = 0.11f),
                shape = RoundedCornerShape(16.dp),
            ),
    )
}
// <-- AM (NAVIGATION_PILL)
