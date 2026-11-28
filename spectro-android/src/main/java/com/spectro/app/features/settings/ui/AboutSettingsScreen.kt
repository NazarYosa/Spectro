package com.spectro.app.features.settings.ui

// Android intents and widgets
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
// Compose layouts and foundations
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
// Material 3 components
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
// Compose state and runtime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
// UI styling and utilities
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
// Image loading
import coil3.compose.AsyncImage
// Project resources
import com.spectro.app.R
import com.spectro.app.core.updater.AppUpdateManager
import com.spectro.app.core.updater.UpdateDownloadState
import com.spectro.app.core.updater.UpdateInfo
import com.spectro.app.features.settings.ui.components.SettingsActionRow
import com.spectro.app.features.settings.ui.components.SettingsDivider
import com.spectro.app.features.settings.ui.components.SettingsGroup
import com.spectro.app.features.settings.ui.components.SettingsInfoRow
import com.spectro.app.features.settings.ui.components.SettingsPage
import kotlinx.coroutines.launch
import java.util.Locale

// About the app, its version, who made it, the license, the pages of the project and in-app updater
@Composable
fun AboutSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    val open: (Int) -> Unit = { addressRes -> context.startActivity(Intent(Intent.ACTION_VIEW, resources.getString(addressRes).toUri())) }

    var isCheckingUpdate by remember { mutableStateOf(false) }
    var activeUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                Toast.makeText(context, "Mempersiapkan pemasangan APK...", Toast.LENGTH_SHORT).show()
                AppUpdateManager.installLocalApk(context, uri)
                    .onFailure {
                        Toast.makeText(context, "Gagal memasang APK: ${it.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
            }
        }
    }

    SettingsPage(title = stringResource(R.string.settings_about), onBack = onBack, modifier = modifier) {
        SettingsGroup(title = stringResource(R.string.settings_group_the_app)) {
            // The photo and the name of the author, a tap opens their page
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { open(R.string.settings_about_author_address) }
                    .padding(SettingsDimens.RowPadding)
            ) {
                AsyncImage(
                    model = stringResource(R.string.settings_about_author_photo),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(SettingsDimens.AuthorPhoto)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
                Column(modifier = Modifier.padding(start = SettingsDimens.RowIconGap)) {
                    Text(
                        text = stringResource(R.string.settings_about_author_label),
                        style = MaterialTheme.typography.bodyMedium.merge(SettingsType.RowSubtitle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.settings_about_author_name),
                        style = MaterialTheme.typography.bodyLarge.merge(SettingsType.RowTitle),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            SettingsDivider()
            SettingsInfoRow(title = stringResource(R.string.settings_about_version), value = version)
        }

        SettingsGroup(title = "Pembaruan Aplikasi") {
            SettingsActionRow(
                title = "Periksa Pembaruan",
                subtitle = if (isCheckingUpdate) "Sedang memeriksa ke GitHub..." else "Cek rilis versi terbaru dari GitHub",
                onClick = {
                    if (!isCheckingUpdate) {
                        isCheckingUpdate = true
                        scope.launch {
                            AppUpdateManager.checkLatestUpdate()
                                .onSuccess { update ->
                                    isCheckingUpdate = false
                                    if (update != null) {
                                        activeUpdate = update
                                    } else {
                                        Toast.makeText(context, "Spectro sudah versi terbaru ($version)", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .onFailure {
                                    isCheckingUpdate = false
                                    Toast.makeText(context, "Gagal memeriksa pembaruan: ${it.localizedMessage}", Toast.LENGTH_SHORT).show()
                                }
                        }
                    }
                }
            )
            SettingsDivider()
            SettingsActionRow(
                title = "Pasang dari Berkas APK Lokal",
                subtitle = "Pilih file .apk yang sudah diunduh untuk update langsung",
                onClick = {
                    apkPickerLauncher.launch("application/vnd.android.package-archive")
                }
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_group_project)) {
            SettingsActionRow(
                title = stringResource(R.string.settings_about_source),
                subtitle = stringResource(R.string.settings_about_source_subtitle),
                onClick = { open(R.string.settings_about_source_address) }
            )
            SettingsDivider()
            SettingsActionRow(
                title = stringResource(R.string.settings_about_license),
                subtitle = stringResource(R.string.settings_about_license_subtitle),
                onClick = { open(R.string.settings_about_license_address) }
            )
        }
    }

    if (activeUpdate != null) {
        val update = activeUpdate!!
        val downloadState by AppUpdateManager.downloadState.collectAsState()
        val formattedSize = if (update.apkSize > 0) String.format(Locale.getDefault(), "%.1f MB", update.apkSize / (1024f * 1024f)) else ""

        AlertDialog(
            onDismissRequest = {
                if (downloadState !is UpdateDownloadState.Progress) {
                    activeUpdate = null
                    AppUpdateManager.resetState()
                }
            },
            title = {
                Text(
                    text = "Pembaruan Tersedia (${update.tagName})",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (formattedSize.isNotEmpty()) {
                        Text(
                            text = "Ukuran Paket: $formattedSize",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    Text(
                        text = "Catatan Rilis:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = update.releaseNotes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                    )

                    when (val state = downloadState) {
                        is UpdateDownloadState.Progress -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                LinearProgressIndicator(
                                    progress = { state.percentage / 100f },
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                                )
                                Text(
                                    text = "Mengunduh pembaruan... ${state.percentage}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                        is UpdateDownloadState.Failed -> {
                            Text(
                                text = "Gagal mengunduh: ${state.error}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        else -> {}
                    }
                }
            },
            confirmButton = {
                if (downloadState !is UpdateDownloadState.Progress) {
                    Button(
                        onClick = {
                            scope.launch {
                                AppUpdateManager.downloadAndInstall(context, update)
                            }
                        }
                    ) {
                        Text("Unduh & Pasang")
                    }
                }
            },
            dismissButton = {
                if (downloadState !is UpdateDownloadState.Progress) {
                    TextButton(
                        onClick = {
                            activeUpdate = null
                            AppUpdateManager.resetState()
                        }
                    ) {
                        Text("Nanti")
                    }
                }
            }
        )
    }
}
