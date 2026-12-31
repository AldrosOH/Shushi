package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.RelationDisplayMode
import eu.kanade.domain.ui.model.TabletUiMode
import eu.kanade.domain.ui.model.TimeFormat
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.presentation.more.settings.screen.appearance.AppLanguageScreen
import eu.kanade.presentation.util.rememberIs24HourSystem
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toLocalDateTime
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import kotlin.time.Clock

object SettingsAppearanceScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.pref_category_appearance

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val uiPreferences = remember { context.appGraph.uiPreferences }

        return listOf(
            getDisplayGroup(uiPreferences = uiPreferences),
            getEffectsGroup(uiPreferences = uiPreferences),
            // AM -->
            getEntryGroup(uiPreferences = uiPreferences),
            // <-- AM
        )
    }

    @Composable
    private fun getDisplayGroup(
        uiPreferences: UiPreferences,
    ): Preference.PreferenceGroup {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val locale = LocalLocale.current
        val is24HourSystem = rememberIs24HourSystem()

        val now = remember { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).toJavaLocalDateTime() }

        val dateFormat by uiPreferences.dateFormat.collectAsState()
        val formattedDateNow = remember(dateFormat) {
            UiPreferences.dateFormat(dateFormat, locale.platformLocale).format(now)
        }

        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_category_display),
            preferenceItems = listOf(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.pref_app_language),
                    onClick = { navigator.push(AppLanguageScreen()) },
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = uiPreferences.tabletUiMode,
                    entries = TabletUiMode.entries
                        .associateWith { stringResource(it.titleRes) },
                    title = stringResource(MR.strings.pref_tablet_ui_mode),
                    onValueChanged = {
                        context.toast(MR.strings.requires_app_restart)
                        true
                    },
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = uiPreferences.dateFormat,
                    entries = DateFormats
                        .associateWith {
                            val formattedDate = UiPreferences.dateFormat(it, locale.platformLocale).format(now)
                            "${it.ifEmpty { stringResource(MR.strings.label_default) }} ($formattedDate)"
                        },
                    title = stringResource(MR.strings.pref_date_format),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = uiPreferences.timeFormat,
                    entries = TimeFormat.entries
                        .associateWith {
                            val formattedTime = UiPreferences.timeFormat(
                                it,
                                locale.platformLocale,
                                is24HourSystem,
                            ).format(now)
                            "${stringResource(it.titleRes)} ($formattedTime)"
                        },
                    title = stringResource(MR.strings.pref_time_format),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = uiPreferences.relativeTime,
                    title = stringResource(MR.strings.pref_relative_format),
                    subtitle = stringResource(
                        MR.strings.pref_relative_format_summary,
                        stringResource(MR.strings.relative_time_today),
                        formattedDateNow,
                    ),
                ),
            ),
        )
    }

    @Composable
    private fun getEffectsGroup(
        uiPreferences: UiPreferences,
    ): Preference.PreferenceGroup {
        val transparencyEnabled by uiPreferences.navBarTransparencyEnabled.collectAsState()
        val opacity by uiPreferences.navBarTransparencyOpacity.collectAsState()

        return Preference.PreferenceGroup(
            title = "Effects",
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = uiPreferences.floatingNavBar,
                    title = "Floating navigation bar",
                    subtitle = "Float as a rounded pill (turn off for sticky bottom bar)",
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = uiPreferences.navBarTransparencyEnabled,
                    title = "Transparency effects",
                    subtitle = "Enable frosted glass blur on the bottom navigation bar",
                ),
                Preference.PreferenceItem.SliderPreference(
                    preference = uiPreferences.navBarTransparencyOpacity,
                    title = "Bottom bar opacity",
                    subtitle = "$opacity%",
                    valueText = { "$it%" },
                    valueRange = 10..95,
                    visible = transparencyEnabled,
                ),
            ),
        )
    }

    // AM -->
    @Composable
    private fun getEntryGroup(
        uiPreferences: UiPreferences,
    ): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = stringResource(AMMR.strings.appearance_entry_header),
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = uiPreferences.imagesInDescription,
                    title = stringResource(AMMR.strings.am_pref_display_images_description),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = uiPreferences.relationDisplayMode,
                    entries = RelationDisplayMode.entries
                        .associateWith { stringResource(it.titleRes) },
                    title = stringResource(AMMR.strings.apperance_relation_header),
                ),
            ),
        )
    }
    // <-- AM
}

private val DateFormats = listOf(
    "", // Default
    "MM/dd/yy",
    "dd/MM/yy",
    "yyyy-MM-dd",
    "dd MMM yyyy",
    "MMM dd, yyyy",
)
