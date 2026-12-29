// AM (CONNECTION) -->
package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.data.connection.Connection
import eu.kanade.tachiyomi.data.connection.discord.DiscordIpcTransport
import eu.kanade.tachiyomi.util.system.toast
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource

object SettingsConnectionScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = AMMR.strings.pref_category_connection

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val connectionManager = remember { context.appGraph.connectionManager }
        val discordAppFound = remember(context) {
            DiscordIpcTransport.findRpcComponent(context) != null
        }

        return listOf(
            Preference.PreferenceGroup(
                title = stringResource(AMMR.strings.special_services),
                preferenceItems = listOf(
                    // AM (DISCORD_RPC) -->
                    Preference.PreferenceItem.TextPreference(
                        title = connectionManager.discord.name,
                        subtitle = if (discordAppFound) {
                            "Discord app detected — no login required"
                        } else {
                            "Install the Discord app to enable Rich Presence"
                        },
                        onClick = { navigator.push(SettingsDiscordScreen) },
                    ),
                    Preference.PreferenceItem.InfoPreference(
                        "Rich Presence connects directly to the Discord app on your phone. No Discord login or token is needed in Shushi.",
                    ),
                    // <-- AM (DISCORD_RPC)
                ),
            ),
        )
    }
}

@Composable
internal fun ConnectionLogoutDialog(
    connection: Connection,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(
                text = stringResource(MR.strings.logout_title, connection.name),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = onDismissRequest,
                ) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        connection.logout()
                        onDismissRequest()
                        context.toast(MR.strings.logout_success)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = stringResource(MR.strings.logout))
                }
            }
        },
    )
}

internal data class LoginConnectionDialog(
    val connection: Connection,
)

internal data class LogoutConnectionDialog(
    val connection: Connection,
)
// <-- AM (CONNECTION)
