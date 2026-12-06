package eu.kanade.tachiyomi.ui.library

import androidx.compose.runtime.Composable
import eu.kanade.presentation.util.Screen

class FullLibraryScreen : Screen() {

    @Composable
    override fun Content() {
        LibraryTab.ClassicLibraryContent()
    }
}
