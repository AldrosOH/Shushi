package eu.kanade.presentation.more.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import eu.kanade.presentation.more.settings.screen.SearchableSettings
import eu.kanade.presentation.more.settings.widget.PreferenceGroupHeader
import kotlinx.coroutines.delay
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import kotlin.time.Duration.Companion.seconds

private val PreferenceCardBg = Color(0xFF17181E)
private val PreferenceCardBorder = Color.White.copy(alpha = 0.08f)
private val PreferenceDividerColor = Color.White.copy(alpha = 0.06f)
private val PreferenceCardShape = RoundedCornerShape(14.dp)

/**
 * Preference Screen composable which contains a list of [Preference] items
 * @param items [Preference] items which should be displayed on the preference screen. An item can be a single [PreferenceItem] or a group ([Preference.PreferenceGroup])
 * @param modifier [Modifier] to be applied to the preferenceScreen layout
 */
@Composable
fun PreferenceScreen(
    items: List<Preference>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val state = rememberLazyListState()
    val highlightKey = SearchableSettings.highlightKey
    if (highlightKey != null) {
        LaunchedEffect(Unit) {
            val i = items.findHighlightedIndex(highlightKey)
            if (i >= 0) {
                delay(0.5.seconds)
                state.animateScrollToItem(i)
            }
            SearchableSettings.highlightKey = null
        }
    }

    ScrollbarLazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
    ) {
        items.fastForEachIndexed { i, preference ->
            when (preference) {
                // Create Preference Group
                is Preference.PreferenceGroup -> {
                    if (!preference.visible) return@fastForEachIndexed

                    item {
                        PreferenceGroupHeader(
                            title = preference.title,
                            highlighted = preference.title == highlightKey,
                        )
                    }
                    item {
                        val visibleItems = preference.preferenceItems.filter { it.visible }
                        if (visibleItems.isNotEmpty()) {
                            Surface(
                                shape = PreferenceCardShape,
                                color = PreferenceCardBg,
                                border = BorderStroke(1.dp, PreferenceCardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    var shownIndex = 0
                                    preference.preferenceItems.fastForEachIndexed { _, prefItem ->
                                        if (prefItem.visible) {
                                            if (shownIndex > 0) {
                                                HorizontalDivider(
                                                    thickness = 0.5.dp,
                                                    color = PreferenceDividerColor,
                                                    modifier = Modifier.padding(horizontal = 16.dp),
                                                )
                                            }
                                            shownIndex++
                                        }
                                        PreferenceItem(
                                            item = prefItem,
                                            highlightKey = highlightKey,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Spacer(modifier = Modifier.height(if (i < items.lastIndex) 12.dp else 20.dp))
                    }
                }

                // Create Preference Item
                is Preference.PreferenceItem<*, *> -> {
                    if (!preference.visible) return@fastForEachIndexed
                    item {
                        Surface(
                            shape = PreferenceCardShape,
                            color = PreferenceCardBg,
                            border = BorderStroke(1.dp, PreferenceCardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            PreferenceItem(
                                item = preference,
                                highlightKey = highlightKey,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun List<Preference>.findHighlightedIndex(highlightKey: String): Int {
    return flatMap { pref ->
        if (!pref.visible) {
            emptyList()
        } else if (pref is Preference.PreferenceGroup) {
            listOf(
                pref.title,
                pref.preferenceItems.firstOrNull { it.visible && it.title == highlightKey }?.title,
                null,
            )
        } else {
            listOf(pref.title)
        }
    }.indexOfFirst { it == highlightKey }
}
