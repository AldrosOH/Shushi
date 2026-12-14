package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

internal object AnimiruAppColorScheme {

    // Shared Kurosaw pure pitch-black app palette used across Home, Explore, Profile, More, and Settings.
    val colorScheme: ColorScheme = darkColorScheme(
        primary = Color(0xFFFFFFFF),
        onPrimary = Color(0xFF000000),
        primaryContainer = Color(0xFF1F222C),
        onPrimaryContainer = Color(0xFFF7F8FC),
        inversePrimary = Color(0xFFA8C1FF),
        secondary = Color(0xFFE5E8F0),
        onSecondary = Color(0xFF000000),
        secondaryContainer = Color(0xFF23252F),
        onSecondaryContainer = Color(0xFFF7F8FC),
        tertiary = Color(0xFFA8C1FF),
        onTertiary = Color(0xFF0A0E1B),
        tertiaryContainer = Color(0xFF1B2438),
        onTertiaryContainer = Color(0xFFD9E2FF),
        background = Color(0xFF000000),
        onBackground = Color(0xFFF7F8FC),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFF7F8FC),
        surfaceVariant = Color(0xFF14151A),
        onSurfaceVariant = Color(0xFF9EA2AE),
        surfaceTint = Color(0xFFFFFFFF),
        inverseSurface = Color(0xFFF7F8FC),
        inverseOnSurface = Color(0xFF000000),
        error = Color(0xFFFF6B6B),
        onError = Color(0xFF290003),
        errorContainer = Color(0xFF5F1419),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF6B7080),
        outlineVariant = Color(0xFF1E2028),
        scrim = Color(0xCC000000),
        surfaceDim = Color(0xFF000000),
        surfaceBright = Color(0xFF16181F),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0A0B0E),
        surfaceContainer = Color(0xFF101116),
        surfaceContainerHigh = Color(0xFF14151B),
        surfaceContainerHighest = Color(0xFF1E2028),
    )
}
