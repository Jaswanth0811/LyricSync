package com.shazam.clone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shazam.clone.BuildConfig
import com.shazam.clone.data.AppReleaseInfo
import com.shazam.clone.data.AppUpdater
import com.shazam.clone.data.UpdateDownloadProgress
import com.shazam.clone.ui.theme.LocalMonoPalette

sealed interface UpdateDialogPhase {
    data object Ready : UpdateDialogPhase
    data class Downloading(val progress: UpdateDownloadProgress) : UpdateDialogPhase
    data object ReadyToInstall : UpdateDialogPhase
    data object NeedsInstallPermission : UpdateDialogPhase
    data class Failed(val message: String) : UpdateDialogPhase
}

/**
 * Full Black & White monochrome Nuvio-style in-app update dialog adapting to Light and Dark themes.
 */
@Composable
fun UpdateDialog(
    release: AppReleaseInfo,
    phase: UpdateDialogPhase,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mono = LocalMonoPalette.current
    val isDownloading = phase is UpdateDialogPhase.Downloading

    Dialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = !isDownloading,
            dismissOnBackPress = !isDownloading,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(mono.dialogFillBrush)
                .border(1.dp, mono.cardRimBrush, RoundedCornerShape(28.dp))
                .padding(22.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(mono.accentBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (phase) {
                                is UpdateDialogPhase.ReadyToInstall -> Icons.Rounded.CheckCircle
                                is UpdateDialogPhase.NeedsInstallPermission -> Icons.Rounded.Security
                                is UpdateDialogPhase.Failed -> Icons.Rounded.ErrorOutline
                                else -> Icons.Rounded.SystemUpdate
                            },
                            contentDescription = null,
                            tint = mono.accentFg,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (phase) {
                                is UpdateDialogPhase.Downloading -> "Downloading update…"
                                is UpdateDialogPhase.ReadyToInstall -> "Ready to install"
                                is UpdateDialogPhase.NeedsInstallPermission -> "Permission needed"
                                is UpdateDialogPhase.Failed -> "Download failed"
                                else -> "Update available"
                            },
                            color = mono.fg,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} → v${release.versionName}",
                                color = mono.fg,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (release.assetSizeBytes > 0L) {
                                Text(
                                    text = "· ${AppUpdater.formatBytes(release.assetSizeBytes)}",
                                    color = mono.fgMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                    if (!isDownloading) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(mono.fg.copy(alpha = 0.1f))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Close, "Close", tint = mono.fg, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (release.notes.isNotBlank() && phase !is UpdateDialogPhase.Downloading) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "WHAT'S NEW",
                        color = mono.fgMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp, max = 180.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(mono.fg.copy(alpha = 0.06f))
                            .border(0.8.dp, mono.divider, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = release.notes,
                            color = mono.fgSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }

                if (phase is UpdateDialogPhase.Downloading) {
                    val p = phase.progress
                    val pct = (p.fraction * 100f).toInt().coerceIn(0, 100)
                    Spacer(Modifier.height(20.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(mono.fg.copy(alpha = 0.06f))
                            .border(0.8.dp, mono.divider, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "$pct%",
                                    color = mono.fg,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = if (p.speedBytesPerSec > 0L) "${AppUpdater.formatBytes(p.speedBytesPerSec)}/s" else "Connecting…",
                                    color = mono.fgSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(mono.fg.copy(alpha = 0.16f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(p.fraction.coerceAtLeast(0.03f))
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(mono.fg),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            val totalLabel = if (p.totalBytes > 0L) AppUpdater.formatBytes(p.totalBytes) else "…"
                            Text(
                                text = "${AppUpdater.formatBytes(p.downloadedBytes)} / $totalLabel · ${release.assetName}",
                                color = mono.fgMuted,
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }

                if (phase is UpdateDialogPhase.NeedsInstallPermission) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Allow LyricSync to install unknown apps in Settings, then return and tap Install Update.",
                        color = mono.fgSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                }

                if (phase is UpdateDialogPhase.Failed) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(mono.fg.copy(alpha = 0.08f))
                            .border(0.9.dp, mono.fg.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            text = phase.message,
                            color = mono.fg,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                when (phase) {
                    is UpdateDialogPhase.Ready, is UpdateDialogPhase.Failed -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassPillButton(
                                modifier = Modifier.weight(1f),
                                onClick = onDismiss,
                            ) {
                                Text("Later", color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            GlassPillButton(
                                modifier = Modifier.weight(1.4f),
                                active = true,
                                onClick = onStartDownload,
                            ) {
                                Icon(Icons.Rounded.Download, null, tint = mono.activePillFg, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (phase is UpdateDialogPhase.Failed) "Retry" else "Download",
                                    color = mono.activePillFg,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    is UpdateDialogPhase.Downloading -> {
                        GlassPillButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onCancelDownload,
                        ) {
                            Text("Cancel download", color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    is UpdateDialogPhase.ReadyToInstall -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassPillButton(
                                modifier = Modifier.weight(1f),
                                onClick = onDismiss,
                            ) {
                                Text("Later", color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            GlassPillButton(
                                modifier = Modifier.weight(1.5f),
                                active = true,
                                onClick = onInstallNow,
                            ) {
                                Icon(Icons.Rounded.InstallMobile, null, tint = mono.activePillFg, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Install Update", color = mono.activePillFg, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is UpdateDialogPhase.NeedsInstallPermission -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassPillButton(
                                modifier = Modifier.weight(1f),
                                onClick = onDismiss,
                            ) {
                                Text("Later", color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            GlassPillButton(
                                modifier = Modifier.weight(1.6f),
                                active = true,
                                onClick = onOpenPermissionSettings,
                            ) {
                                Text("Allow & Install", color = mono.activePillFg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
