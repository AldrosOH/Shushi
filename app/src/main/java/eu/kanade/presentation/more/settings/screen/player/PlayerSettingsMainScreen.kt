package eu.kanade.presentation.more.settings.screen.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.more.settings.screen.SettingsSearchScreen
import eu.kanade.presentation.more.settings.screen.player.custombutton.PlayerSettingsCustomButtonScreen
import eu.kanade.presentation.more.settings.screen.player.editor.PlayerSettingsEditorScreen
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.LocalBackPress
import eu.kanade.presentation.util.Screen
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Code
import mihon.icons.materialsymbols.rounded.EditNote
import mihon.icons.materialsymbols.rounded.Gesture
import mihon.icons.materialsymbols.rounded.Memory
import mihon.icons.materialsymbols.rounded.MusicNote
import mihon.icons.materialsymbols.rounded.PlayCircle
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.Subtitles
import mihon.icons.materialsymbols.rounded.Terminal
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.icons.CustomIcons
import tachiyomi.presentation.core.icons.Magnet
import cafe.adriel.voyager.core.screen.Screen as VoyagerScreen

object PlayerSettingsMainScreen : Screen() {
    @Composable
    override fun Content() {
        Content(twoPane = false)
    }

    @Composable
    fun Content(twoPane: Boolean) {
        val navigator = LocalNavigator.currentOrThrow
        val backPress = LocalBackPress.currentOrThrow
        val containerColor = if (twoPane) Color(0xFF090A0D) else Color(0xFF0C0D11)
        val topBarState = rememberTopAppBarState()

        Scaffold(
            topBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topBarState),
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(AYMR.strings.label_player_settings),
                    backgroundColor = containerColor,
                    navigateUp = backPress::invoke,
                    actions = {
                        AppBarActions(
                            listOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_search),
                                    icon = MaterialSymbols.Rounded.Search,
                                    onClick = { navigator.navigate(SettingsSearchScreen(true), twoPane) },
                                ),
                            ),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
            containerColor = containerColor,
            content = { contentPadding ->
                val state = rememberLazyListState()
                val indexSelected = if (twoPane) {
                    items.indexOfFirst { it.screen::class == navigator.items.first()::class }
                        .also {
                            LaunchedEffect(Unit) {
                                if (it >= 0) {
                                    topBarState.contentOffset = topBarState.heightOffsetLimit
                                }
                            }
                        }
                } else {
                    null
                }

                LazyColumn(
                    state = state,
                    contentPadding = contentPadding,
                ) {
                    item(key = "player_settings_main_group") {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF17181E),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                items.fastForEachIndexed { index, item ->
                                    if (index > 0) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = Color.White.copy(alpha = 0.06f),
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                    val selected = indexSelected == index
                                    var modifier: Modifier = Modifier
                                    var contentColor = MaterialTheme.colorScheme.onSurface
                                    if (twoPane && selected) {
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF23252F))
                                        contentColor = Color.White
                                    }
                                    CompositionLocalProvider(LocalContentColor provides contentColor) {
                                        TextPreferenceWidget(
                                            modifier = modifier,
                                            title = stringResource(item.titleRes),
                                            subtitle = item.formatSubtitle(),
                                            icon = item.icon,
                                            onPreferenceClick = { navigator.navigate(item.screen, twoPane) },
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            },
        )
    }

    private fun Navigator.navigate(screen: VoyagerScreen, twoPane: Boolean) {
        if (twoPane) replaceAll(screen) else push(screen)
    }
}

private data class Item(
    val titleRes: StringResource,
    val subtitleRes: StringResource? = null,
    val formatSubtitle: @Composable () -> String? = { subtitleRes?.let { stringResource(it) } },
    val icon: ImageVector,
    val screen: VoyagerScreen,
)

private val items = listOf(
    Item(
        titleRes = AYMR.strings.pref_player_internal,
        subtitleRes = AYMR.strings.pref_player_internal_summary,
        icon = MaterialSymbols.Rounded.PlayCircle,
        screen = PlayerSettingsPlayerScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_gestures,
        subtitleRes = AYMR.strings.pref_player_gestures_summary,
        icon = MaterialSymbols.Rounded.Gesture,
        screen = PlayerSettingsGesturesScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_decoder,
        subtitleRes = AYMR.strings.pref_player_decoder_summary,
        icon = MaterialSymbols.Rounded.Memory,
        screen = PlayerSettingsDecoderScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_subtitle,
        subtitleRes = AYMR.strings.pref_player_subtitle_summary,
        icon = MaterialSymbols.Rounded.Subtitles,
        screen = PlayerSettingsSubtitleScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_audio,
        subtitleRes = AYMR.strings.pref_player_audio_summary,
        icon = MaterialSymbols.Rounded.MusicNote,
        screen = PlayerSettingsAudioScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_custom_button,
        subtitleRes = AYMR.strings.pref_player_custom_button_summary,
        icon = MaterialSymbols.Rounded.Terminal,
        screen = PlayerSettingsCustomButtonScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_editor,
        subtitleRes = AYMR.strings.pref_player_editor_summary,
        icon = MaterialSymbols.Rounded.EditNote,
        screen = PlayerSettingsEditorScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_torrents,
        subtitleRes = AYMR.strings.pref_player_torrents_summary,
        icon = CustomIcons.Magnet,
        screen = PlayerSettingsTorrentScreen,
    ),
    Item(
        titleRes = AYMR.strings.pref_player_advanced,
        subtitleRes = AYMR.strings.pref_player_advanced_summary,
        icon = MaterialSymbols.Rounded.Code,
        screen = PlayerSettingsAdvancedScreen,
    ),
)
