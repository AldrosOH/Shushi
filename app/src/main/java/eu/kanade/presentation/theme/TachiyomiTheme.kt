package eu.kanade.presentation.theme

import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.presentation.theme.colorscheme.AnimiruAppColorScheme
import tachiyomi.presentation.core.theme.SfProFontFamily
import tachiyomi.presentation.core.theme.SfProTypography

@Composable
fun TachiyomiTheme(
    @Suppress("UNUSED_PARAMETER") appTheme: AppTheme? = null,
    @Suppress("UNUSED_PARAMETER") amoled: Boolean? = null,
    content: @Composable () -> Unit,
) {
    BaseTachiyomiTheme(content = content)
}

@Composable
fun TachiyomiPreviewTheme(
    @Suppress("UNUSED_PARAMETER") appTheme: AppTheme = AppTheme.DEFAULT,
    @Suppress("UNUSED_PARAMETER") isAmoled: Boolean = false,
    content: @Composable () -> Unit,
) = BaseTachiyomiTheme(content = content)

@Composable
private fun BaseTachiyomiTheme(
    content: @Composable () -> Unit,
) {
    MaterialExpressiveTheme(
        colorScheme = AnimiruAppColorScheme.colorScheme,
        typography = SfProTypography,
    ) {
        CompositionLocalProvider(
            LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = SfProFontFamily),
        ) {
            content()
        }
    }
}

// AY -->
private const val RIPPLE_DRAGGED_ALPHA = .1f
private const val RIPPLE_FOCUSED_ALPHA = .1f
private const val RIPPLE_HOVERED_ALPHA = .1f
private const val RIPPLE_PRESSED_ALPHA = .1f

val playerRippleConfiguration
    @Composable get() = RippleConfiguration(
        color = Color.White,
        rippleAlpha = RippleAlpha(
            draggedAlpha = RIPPLE_DRAGGED_ALPHA,
            focusedAlpha = RIPPLE_FOCUSED_ALPHA,
            hoveredAlpha = RIPPLE_HOVERED_ALPHA,
            pressedAlpha = RIPPLE_PRESSED_ALPHA,
        ),
    )
// <-- AY
