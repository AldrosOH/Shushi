package eu.kanade.tachiyomi.ui.player.controls.components

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vivvvek.seeker.Segment
import `is`.xyz.mpv.Utils

/**
 * YouTube-style seek preview positioned directly above the seekbar thumb.
 * Shows the video frame thumbnail when available, plus a crisp floating
 * timestamp pill (and chapter label when present).
 */
@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun ThumbnailPreview(
    visible: Boolean,
    image: ImageBitmap?,
    positionS: Long,
    durationS: Long,
    chapters: List<Segment>,
    modifier: Modifier = Modifier,
) {
    val (previewWidth, previewHeight) =
        remember(image) {
            if (image != null) {
                val width = image.width.toFloat()
                val height = image.height.toFloat()
                val aspectRatio = width / height

                if (aspectRatio < 16f / 9f) {
                    112.dp * aspectRatio to 112.dp
                } else {
                    200.dp to 112.dp
                }
            } else {
                84.dp to 32.dp
            }
        }

    val seekingChapter = chapters.lastOrNull { it.start <= positionS }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(100)),
        exit = fadeOut(tween(140)),
        modifier = modifier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val totalWidth = maxWidth
            val horizontalPad = 4.dp
            val seekbarWidth = (totalWidth - horizontalPad * 2).coerceAtLeast(1.dp)

            val progress = if (durationS > 0L) {
                (positionS.toFloat() / durationS.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            val targetX = horizontalPad + (seekbarWidth * progress)
            val maxX = (totalWidth - previewWidth).coerceAtLeast(0.dp)
            val constrainedX = (targetX - previewWidth / 2).coerceIn(0.dp, maxX)

            Column(
                modifier = Modifier.offset(x = constrainedX),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (image != null) {
                    Card(
                        modifier = Modifier.size(previewWidth, previewHeight),
                        colors = CardDefaults.cardColors(containerColor = Color.Black),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.9f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Image(
                                bitmap = image,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )

                            AnimatedContent(
                                targetState = seekingChapter,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(180)) togetherWith
                                        fadeOut(animationSpec = tween(180)) using
                                        SizeTransform(clip = false)
                                },
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp),
                                label = "ChapterNameAnimation",
                            ) { chapterName ->
                                if (!chapterName?.name.isNullOrEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                color = Color.Black.copy(alpha = 0.72f),
                                                shape = RoundedCornerShape(5.dp),
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = chapterName.name,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (!seekingChapter?.name.isNullOrEmpty()) {
                    Box(
                        modifier = Modifier
                            .background(
                                color = Color.Black.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(6.dp),
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = seekingChapter.name,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .background(
                            color = Color.Black.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(6.dp),
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = Utils.prettyTime(positionS.toInt().coerceAtLeast(0)),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
