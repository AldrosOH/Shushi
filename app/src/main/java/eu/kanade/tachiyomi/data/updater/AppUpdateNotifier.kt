package eu.kanade.tachiyomi.data.updater

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.notify
import tachiyomi.domain.release.model.Release
import mihon.icons.materialsymbols.R as MaterialSymbolsR

object AppUpdateNotifier {

    fun showUpdateAvailable(context: Context, release: Release) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            Notifications.ID_APP_UPDATE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            context.notify(
                Notifications.ID_APP_UPDATE,
                Notifications.CHANNEL_APP_UPDATE,
            ) {
                setSmallIcon(android.R.drawable.stat_sys_download_done)
                setContentTitle("Shushi update available")
                setContentText("Version ${release.version} is ready to download")
                setContentIntent(pendingIntent)
                setAutoCancel(true)
            }
        }
    }
}
