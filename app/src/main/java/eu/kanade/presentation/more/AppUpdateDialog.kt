package eu.kanade.presentation.more

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import eu.kanade.presentation.anime.components.MarkdownRender
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.ProgressListener
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.newCachelessCallWithProgress
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.storage.saveTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import tachiyomi.domain.release.model.Release
import java.io.File
import java.util.Locale

private enum class UpdateDialogStage {
    Available,
    Downloading,
    Downloaded,
    Failed,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateDialog(
    release: Release,
    onDismiss: () -> Unit,
    onUpdateLater: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val apkFile = remember(context) {
        File(context.externalCacheDir ?: context.cacheDir, "shushi-update.apk")
    }

    var stage by remember(release.version) { mutableStateOf(UpdateDialogStage.Available) }
    var downloadedBytes by remember(release.version) { mutableLongStateOf(0L) }
    var totalBytes by remember(release.version) { mutableLongStateOf(0L) }
    var progressFraction by remember(release.version) { mutableFloatStateOf(0f) }
    var errorMessage by remember(release.version) { mutableStateOf<String?>(null) }
    var downloadJob by remember(release.version) { mutableStateOf<Job?>(null) }
    var canInstallUnknownApps by remember {
        mutableStateOf(hasInstallUnknownAppsPermission(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstallUnknownApps = hasInstallUnknownAppsPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun startDownload() {
        if (downloadJob?.isActive == true) return
        stage = UpdateDialogStage.Downloading
        downloadedBytes = 0L
        totalBytes = 0L
        progressFraction = 0f
        errorMessage = null

        downloadJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val listener = object : ProgressListener {
                        var lastTick = 0L
                        override fun update(bytesRead: Long, contentLength: Long, done: Boolean) {
                            val now = System.currentTimeMillis()
                            if (done || now - lastTick >= 150L) {
                                lastTick = now
                                downloadedBytes = bytesRead
                                totalBytes = contentLength
                                progressFraction = if (contentLength > 0L) {
                                    (bytesRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                            }
                        }
                    }
                    require(release.downloadLink.startsWith("https://", ignoreCase = true)) {
                        "Refusing to download update over insecure URL"
                    }
                    val response = context.appGraph.networkHelper.client
                        .newCachelessCallWithProgress(GET(release.downloadLink), listener)
                        .awaitSuccess()
                    response.use { res ->
                        val contentLength = res.body.contentLength()
                        if (contentLength > 0L) {
                            totalBytes = contentLength
                        }
                        res.body.source().saveTo(apkFile)
                    }
                    if (apkFile.exists() && downloadedBytes <= 0L) {
                        downloadedBytes = apkFile.length()
                    }
                }
                canInstallUnknownApps = hasInstallUnknownAppsPermission(context)
                stage = UpdateDialogStage.Downloaded
            } catch (e: CancellationException) {
                apkFile.delete()
                throw e
            } catch (e: Exception) {
                apkFile.delete()
                errorMessage = e.message ?: "Download failed"
                stage = UpdateDialogStage.Failed
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        apkFile.delete()
        onDismiss()
    }

    fun installOrRequestPermission() {
        if (!hasInstallUnknownAppsPermission(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                runCatching {
                    context.startActivity(settingsIntent)
                }.onFailure {
                    errorMessage = it.message ?: "Unable to open install permissions"
                    stage = UpdateDialogStage.Failed
                }
            }
            return
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkFile.getUriCompat(context), ExtensionInstaller.APK_MIME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        runCatching {
            context.startActivity(installIntent)
        }.onFailure {
            errorMessage = it.message ?: "Unable to launch package installer"
            stage = UpdateDialogStage.Failed
        }
    }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            target != SheetValue.Hidden || stage != UpdateDialogStage.Downloading
        },
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (stage != UpdateDialogStage.Downloading) {
                onDismiss()
            }
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = Color(0xFF1C1C1E),
        contentColor = Color.White,
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f)),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = when (stage) {
                    UpdateDialogStage.Available -> "Update Available (${release.version})"
                    UpdateDialogStage.Downloading -> "Downloading ${release.version}"
                    UpdateDialogStage.Downloaded -> "Update Ready"
                    UpdateDialogStage.Failed -> "Update Failed"
                },
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            when (stage) {
                UpdateDialogStage.Available -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (release.info.isNotBlank()) {
                            MarkdownRender(
                                content = release.info,
                                flavour = remember { GFMFlavourDescriptor() },
                            )
                        } else {
                            Text(
                                text = "A new version of Shushi (${release.version}) is available.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                        }
                        Text(
                            text = "If you choose Later, you can update anytime in More > About.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.55f),
                        )
                    }
                }
                UpdateDialogStage.Downloading -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { progressFraction },
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.2f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                            )
                            val percent = (progressFraction * 100f).toInt().coerceIn(0, 100)
                            Text(
                                text = "${formatMb(downloadedBytes)} / ${formatMb(totalBytes)} ($percent%)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.2f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                            )
                            Text(
                                text = "${formatMb(downloadedBytes)} downloaded...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                UpdateDialogStage.Downloaded -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Downloaded ${formatMb(downloadedBytes.coerceAtLeast(apkFile.length()))}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!canInstallUnknownApps) {
                            Text(
                                text = "Allow Shushi to install unknown apps in Settings " +
                                    "so the update can be installed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFF6B6B),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                UpdateDialogStage.Failed -> {
                    Text(
                        text = errorMessage ?: "Failed to download the update.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFFF6B6B),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (stage) {
                    UpdateDialogStage.Available -> {
                        TextButton(
                            onClick = onUpdateLater,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Text("Later", fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { startDownload() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF141416),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Text("Download", fontWeight = FontWeight.Bold)
                        }
                    }
                    UpdateDialogStage.Downloading -> {
                        TextButton(
                            onClick = { cancelDownload() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    UpdateDialogStage.Downloaded -> {
                        TextButton(
                            onClick = {
                                apkFile.delete()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { installOrRequestPermission() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF141416),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Text(
                                text = if (canInstallUnknownApps) "Install" else "Allow Installs",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    UpdateDialogStage.Failed -> {
                        TextButton(
                            onClick = {
                                apkFile.delete()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { startDownload() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF141416),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun hasInstallUnknownAppsPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else {
        true
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
