package eu.kanade.presentation.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.anime.components.AnimeCover
import eu.kanade.tachiyomi.ui.home.SourceStreamMatch
import eu.kanade.tachiyomi.ui.home.StreamSheetState
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource

internal val HomeBackground = Color(0xFF0C0D11)
internal val HomeSurfaceGlass = Color(0xFF161820).copy(alpha = 0.84f)
internal val HomeSurfaceBorder = Color.White.copy(alpha = 0.16f)
internal val HomeAccentBlue = Color(0xFFA8C1FF)
internal val HomeAccentOnBlue = Color(0xFF0A0E1B)
internal val HomeBadgeGold = Color(0xFFF6C453)
internal val HomeTextPrimary = Color(0xFFF7F8FC)
internal val HomeTextSecondary = Color(0xFFA8AEBC)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeStreamSourcesSheet(
    state: StreamSheetState,
    onDismiss: () -> Unit,
    onStreamMatch: (SourceStreamMatch) -> Unit,
    onOpenEpisodes: (SourceStreamMatch) -> Unit,
    onInstallExtensions: () -> Unit,
    onSearchAllSources: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF10131E),
        contentColor = HomeTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = state.target.title,
                color = HomeTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(AMMR.strings.home_stream_from_sources),
                color = HomeTextSecondary,
                fontSize = 12.sp,
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (state.isSearchingSources) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = 12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = HomeAccentBlue,
                    )
                    Text(
                        text = stringResource(AMMR.strings.home_searching_sources),
                        color = HomeTextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }

            if (state.streamError != null) {
                Text(
                    text = when (state.streamError) {
                        "NO_EPISODES" -> stringResource(AMMR.strings.home_no_episodes_found)
                        "AUTO_FAILED" -> stringResource(AMMR.strings.detail_auto_stream_failed)
                        else -> state.streamError
                    },
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }

            when {
                !state.hasInstalledSources -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(AMMR.strings.home_no_sources_installed),
                            color = HomeTextSecondary,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onInstallExtensions,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HomeAccentBlue,
                                contentColor = HomeAccentOnBlue,
                            ),
                        ) {
                            Text(
                                text = stringResource(AMMR.strings.home_install_extensions),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                !state.isSearchingSources && state.matches.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(AMMR.strings.home_no_source_matches),
                            color = HomeTextSecondary,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onSearchAllSources,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, HomeSurfaceBorder),
                        ) {
                            Text(
                                text = stringResource(AMMR.strings.home_search_all_sources),
                                color = HomeAccentBlue,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = state.matches,
                            key = { "match-${it.source.id}-${it.anime.id}" },
                        ) { match ->
                            val isStreaming = state.streamingAnimeId == match.anime.id
                            val anyStreaming = state.streamingAnimeId != null
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF171B2A),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !anyStreaming) { onOpenEpisodes(match) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AnimeCover.Book(
                                        data = match.anime,
                                        modifier = Modifier.width(46.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = match.anime.title,
                                            color = HomeTextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${match.source.name} (${match.source.lang.uppercase()})",
                                            color = HomeAccentBlue,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Button(
                                        onClick = { onStreamMatch(match) },
                                        enabled = !anyStreaming,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = HomeAccentBlue,
                                            contentColor = HomeAccentOnBlue,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        if (isStreaming) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                                color = HomeAccentOnBlue,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(AMMR.strings.home_stream_episode),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!state.isSearchingSources) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = onSearchAllSources,
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text(
                                text = stringResource(AMMR.strings.home_search_all_sources),
                                color = HomeAccentBlue,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
