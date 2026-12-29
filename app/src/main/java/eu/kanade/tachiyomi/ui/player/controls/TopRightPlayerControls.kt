package eu.kanade.tachiyomi.ui.player.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.player.controls.components.ControlsButton
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.MusicNote
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.Subtitles
import mihon.icons.materialsymbols.roundedfilled.HighQuality
import tachiyomi.presentation.core.components.material.padding

private val DiagonalExpandIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "DiagonalExpand",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // Diagonal line
            moveTo(5f, 5f)
            lineTo(19f, 19f)
            // Top-left arrowhead
            moveTo(11f, 5f)
            lineTo(5f, 5f)
            lineTo(5f, 11f)
            // Bottom-right arrowhead
            moveTo(13f, 19f)
            lineTo(19f, 19f)
            lineTo(19f, 13f)
        }
    }.build()
}

@Composable
fun TopRightPlayerControls(
    // subtitles
    onSubtitlesClick: () -> Unit,
    onSubtitlesLongClick: () -> Unit,

    // audio
    onAudioClick: () -> Unit,
    onAudioLongClick: () -> Unit,

    // video
    onQualityClick: () -> Unit,
    isEpisodeOnline: Boolean?,

    // aspect / resize
    onAspectClick: () -> Unit,

    // settings / more
    onMoreClick: () -> Unit,
    onMoreLongClick: () -> Unit,

    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ControlsButton(
            icon = MaterialSymbols.Rounded.Subtitles,
            onClick = onSubtitlesClick,
            onLongClick = onSubtitlesLongClick,
            iconSize = 23.dp,
            horizontalSpacing = MaterialTheme.padding.small,
        )
        ControlsButton(
            icon = MaterialSymbols.Rounded.MusicNote,
            onClick = onAudioClick,
            onLongClick = onAudioLongClick,
            iconSize = 23.dp,
            horizontalSpacing = MaterialTheme.padding.small,
        )
        if (isEpisodeOnline == true) {
            ControlsButton(
                icon = MaterialSymbols.RoundedFilled.HighQuality,
                onClick = onQualityClick,
                onLongClick = onQualityClick,
                iconSize = 23.dp,
                horizontalSpacing = MaterialTheme.padding.small,
            )
        }
        ControlsButton(
            icon = DiagonalExpandIcon,
            onClick = onAspectClick,
            iconSize = 22.dp,
            horizontalSpacing = MaterialTheme.padding.small,
        )
        ControlsButton(
            icon = MaterialSymbols.Rounded.Settings,
            onClick = onMoreClick,
            onLongClick = onMoreLongClick,
            iconSize = 23.dp,
            horizontalSpacing = MaterialTheme.padding.small,
        )
    }
}
