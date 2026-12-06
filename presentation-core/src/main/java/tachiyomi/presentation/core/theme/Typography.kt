package tachiyomi.presentation.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import tachiyomi.presentation.core.R

val SfProFontFamily = FontFamily(
    Font(R.font.sf_pro_regular, FontWeight.Normal),
    Font(R.font.sf_pro_medium, FontWeight.Medium),
    Font(R.font.sf_pro_semibold, FontWeight.SemiBold),
    Font(R.font.sf_pro_bold, FontWeight.Bold),
)

private val BaseTypography = Typography()

val SfProTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = SfProFontFamily),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = SfProFontFamily),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = SfProFontFamily),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = SfProFontFamily),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = SfProFontFamily),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = SfProFontFamily),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = SfProFontFamily),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = SfProFontFamily),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = SfProFontFamily),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = SfProFontFamily),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = SfProFontFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = SfProFontFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = SfProFontFamily),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = SfProFontFamily),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = SfProFontFamily),
)

val Typography.header: TextStyle
    @Composable
    get() = bodyMedium.copy(
        fontFamily = SfProFontFamily,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
    )
