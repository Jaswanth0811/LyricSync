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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shazam.clone.BuildConfig
import com.shazam.clone.data.AppReleaseInfo
import com.shazam.clone.data.AppUpdater
import com.shazam.clone.data.UpdateDownloadProgress

sealed interface UpdateDialogPhase {
    data object Ready : UpdateDialogPhase
    data class Downloading(val progress: UpdateDownloadProgress) : UpdateDialogPhase
    data object ReadyToInstall : UpdateDialogPhase
    data object NeedsInstallPermission : UpdateDialogPhase
    data class Failed(val message: String) : UpdateDialogPhase
}

/**
 * Nuvio-style in-app Liquid Glass update popup:
 * - Shows current -> new version, file size, and scrollable release notes.
 * - Downloads the APK directly inside the app with live percentage, MB progress, speed & Cancel.
 * - NEVER opens a browser; launches Android's package installer via FileProvider on completion.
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
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF51A2233), Color(0xF50E131D))
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(Color(0x59FFFFFF), Color(0x1FFFFFFF), Color(0x4038BDF8))
                    ),
                    shape = RoundedCornerShape(28.dp),
                )
                .padding(22.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF0EA5E9), Color(0xFF2563EB))
                                )
                            ),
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
                            tint = Color.White,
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
                            color = Color.White,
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
                                color = GlassPalette.AccentCyan,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (release.assetSizeBytes > 0L) {
                                Text(
                                    text = "· ${AppUpdater.formatBytes(release.assetSizeBytes)}",
                                    color = Color.White.copy(alpha = 0.6f),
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
                                .background(Color(0x1AFFFFFF))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Close, "Close", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Release notes box
                if (release.notes.isNotBlank() && phase !is UpdateDialogPhase.Downloading) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "WHAT'S NEW",
                        color = Color.White.copy(alpha = 0.52f),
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
                            .background(Color(0x14FFFFFF))
                            .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = release.notes,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }

                // Live in-app download progress panel (Nuvio-style)
                if (phase is UpdateDialogPhase.Downloading) {
                    val p = phase.progress
                    val pct = (p.fraction * 100f).toInt().coerceIn(0, 100)
                    Spacer(Modifier.height(20.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0x14FFFFFF))
                            .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(18.dp))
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
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = if (p.speedBytesPerSec > 0L) "${AppUpdater.formatBytes(p.speedBytesPerSec)}/s" else "Connecting…",
                                    color = GlassPalette.AccentCyan,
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
                                    .background(Color(0x2BFFFFFF)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(p.fraction.coerceAtLeast(0.03f))
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color(0xFF38BDF8), Color(0xFF34D399))
                                            )
                                        ),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            val totalLabel = if (p.totalBytes > 0L) AppUpdater.formatBytes(p.totalBytes) else "…"
                            Text(
                                text = "${AppUpdater.formatBytes(p.downloadedBytes)} / $totalLabel · ${release.assetName}",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }

                // Permission explanation
                if (phase is UpdateDialogPhase.NeedsInstallPermission) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Allow LyricSync to install unknown apps in Settings, then return and tap Install Update.",
                        color = Color(0xFFFDE68A),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                }

                // Error box
                if (phase is UpdateDialogPhase.Failed) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x29EF4444))
                            .border(1.dp, Color(0x55EF4444), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            text = phase.message,
                            color = Color(0xFFFECACA),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                // Action buttons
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
                                Text("Later", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            GlassPillButton(
                                modifier = Modifier.weight(1.4f),
                                active = true,
                                onClick = onStartDownload,
                            ) {
                                Icon(Icons.Rounded.Download, null, tint = Color(0xFF17222B), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (phase is UpdateDialogPhase.Failed) "Retry" else "Download",
                                    color = Color(0xFF17222B),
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
                            Text("Cancel download", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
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
                                Text("Later", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            GlassPillButton(
                                modifier = Modifier.weight(1.5f),
                                fillOverride = Brush.verticalGradient(listOf(Color(0xFF34D884), Color(0xFF1BA862))),
                                rimOverride = Brush.linearGradient(listOf(Color(0xFFAEFFD6), Color(0xCC5DF2A0))),
                                onClick = onInstallNow,
                            ) {
                                Icon(Icons.Rounded.InstallMobile, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Install Update", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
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
                                Text("Later", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            GlassPillButton(
                                modifier = Modifier.weight(1.6f),
                                active = true,
                                onClick = onOpenPermissionSettings,
                            ) {
                                Text("Allow & Install", color = Color(0xFF17222B), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
