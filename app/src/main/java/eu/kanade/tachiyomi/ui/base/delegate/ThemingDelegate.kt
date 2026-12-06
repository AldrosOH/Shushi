package eu.kanade.tachiyomi.ui.base.delegate

import android.app.Activity
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.tachiyomi.R

interface ThemingDelegate {
    fun applyAppTheme(activity: Activity)

    companion object {
        fun getThemeResIds(
            @Suppress("UNUSED_PARAMETER") appTheme: AppTheme,
            @Suppress("UNUSED_PARAMETER") isAmoled: Boolean,
        ): List<Int> = listOf(R.style.Theme_Tachiyomi)
    }
}

class ThemingDelegateImpl : ThemingDelegate {
    override fun applyAppTheme(activity: Activity) {
        activity.setTheme(R.style.Theme_Tachiyomi)
    }
}
