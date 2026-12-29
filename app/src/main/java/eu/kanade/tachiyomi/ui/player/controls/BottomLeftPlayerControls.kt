package eu.kanade.tachiyomi.ui.player.controls

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.vivvvek.seeker.Segment
import eu.kanade.tachiyomi.ui.player.Sheets
import eu.kanade.tachiyomi.ui.player.controls.components.ControlsButton
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Speed
import mihon.icons.materialsymbols.roundedfilled.LockOpen
import tachiyomi.presentation.core.components.material.padding

@Composable
fun BottomLeftPlayerControls(
    playbackSpeed: Float,
    currentChapter: Segment?,
    showChapterIndicator: Boolean,
    onLockControls: () -> Unit,
    onCycleRotation: () -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onOpenSheet: (Sheets) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlsButton(
            MaterialSymbols.RoundedFilled.LockOpen,
            onClick = onLockControls,
            iconSize = 22.dp,
            verticalSpacing = MaterialTheme.padding.small,
        )
        ControlsButton(
            icon = MaterialSymbols.Rounded.Speed,
            onClick = { onOpenSheet(Sheets.PlaybackSpeed) },
            onLongClick = { onPlaybackSpeedChange(if (playbackSpeed >= 2f) 0.5f else playbackSpeed + 0.25f) },
            iconSize = 22.dp,
            verticalSpacing = MaterialTheme.padding.small,
        )
    }
}
