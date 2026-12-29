package eu.kanade.tachiyomi.ui.player.controls.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vivvvek.seeker.Segment
import eu.kanade.tachiyomi.animesource.model.ChapterType
import eu.kanade.tachiyomi.ui.player.controls.LocalPlayerButtonsClickEvent
import `is`.xyz.mpv.Utils

@Immutable
data class IndexedSegment(
    val name: String,
    val start: Float,
    val color: Color = Color.Unspecified,
    val index: Int = 0,
    val chapterType: ChapterType = ChapterType.Other,
) {
    companion object {
        val Unspecified = IndexedSegment(name = "", start = 0f)
    }

    fun toSegment(): Segment = Segment(name, start, color)
}

/**
 * Apple TV-style capsule playback timeline:
 * - Clean thick white progress bar (`7.dp`) with no protruding thumb dot.
 * - Expands smoothly to `14.dp` while seeking/dragging.
 * - Timers sit cleanly right underneath on left and right.
 */
@Composable
fun SeekbarWithTimers(
    playerPosition: Float,
    seekPosition: Float,
    isGestureSeeking: Boolean,
    isSeeking: Boolean,
    duration: Float,
    remaining: Float,
    readAheadValue: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    timersInverted: Pair<Boolean, Boolean>,
    positionTimerOnClick: () -> Unit,
    durationTimerOnCLick: () -> Unit,
    chapters: List<Segment>,
    modifier: Modifier = Modifier,
) {
    var internalSeekPosition by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    val activeSeeking = isDragging || isSeeking || isGestureSeeking
    val position = when {
        isGestureSeeking -> seekPosition
        isDragging || isSeeking -> internalSeekPosition
        else -> playerPosition
    }.coerceIn(0f, duration.coerceAtLeast(0f))

    val progressFraction = if (duration > 0f) (position / duration).coerceIn(0f, 1f) else 0f
    val bufferedFraction = if (duration > 0f) (readAheadValue / duration).coerceIn(0f, 1f) else 0f

    val barHeight by animateDpAsState(
        targetValue = if (activeSeeking) 14.dp else 7.dp,
        animationSpec = tween(durationMillis = 150),
        label = "seekbar_thickness",
    )

    val clickEvent = LocalPlayerButtonsClickEvent.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        // Generous touch target wrapping the capsule track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(duration) {
                    if (duration <= 0f) return@pointerInput
                    detectTapGestures { offset ->
                        val fraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                        val target = fraction * duration
                        internalSeekPosition = target
                        onValueChange(target)
                        onValueChangeFinished(target)
                    }
                }
                .pointerInput(duration) {
                    if (duration <= 0f) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val fraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            val target = fraction * duration
                            internalSeekPosition = target
                            onValueChange(target)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val fraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                            val target = fraction * duration
                            internalSeekPosition = target
                            onValueChange(target)
                        },
                        onDragEnd = {
                            isDragging = false
                            onValueChangeFinished(internalSeekPosition)
                        },
                        onDragCancel = {
                            isDragging = false
                            onValueChangeFinished(internalSeekPosition)
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Track background
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            ) {
                // Buffered / read-ahead bar
                if (bufferedFraction > progressFraction) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(bufferedFraction)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.42f)),
                    )
                }
                // Filled progress bar
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction)
                        .clip(CircleShape)
                        .background(Color.White),
                )
                // Chapter break markers
                if (duration > 0f && chapters.isNotEmpty()) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                        val markerWidth = 2.dp.toPx()
                        chapters.forEach { chapter ->
                            if (chapter.start > 0f && chapter.start < duration) {
                                val x = (chapter.start / duration).coerceIn(0f, 1f) * size.width
                                drawRect(
                                    color = Color(0xCC000000),
                                    topLeft = androidx.compose.ui.geometry.Offset(x - markerWidth / 2f, 0f),
                                    size = androidx.compose.ui.geometry.Size(markerWidth, size.height),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Left & right timers tucked right underneath the bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoTimer(
                value = position,
                isInverted = timersInverted.first,
                onClick = {
                    clickEvent()
                    positionTimerOnClick()
                },
            )
            VideoTimer(
                value = if (timersInverted.second) -remaining else duration,
                isInverted = timersInverted.second,
                onClick = {
                    clickEvent()
                    durationTimerOnCLick()
                },
            )
        }
    }
}

@Composable
fun VideoTimer(
    value: Float,
    isInverted: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.White.copy(alpha = 0.85f),
    onClick: () -> Unit = {},
) {
    val interactionSource = remember { MutableInteractionSource() }
    Text(
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        text = Utils.prettyTime(value.toInt(), isInverted),
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
}
