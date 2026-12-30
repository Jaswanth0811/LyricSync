package com.shazam.clone.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shazam.clone.model.ListeningState
import com.shazam.clone.model.TrackItem
import com.shazam.clone.ui.AppScreen
import com.shazam.clone.ui.components.AmbientGlassBackground
import com.shazam.clone.ui.components.GlassCircleButton
import com.shazam.clone.ui.components.GlassFloatingDock
import com.shazam.clone.ui.components.GlassPalette
import com.shazam.clone.ui.components.GlassPillButton
import com.shazam.clone.ui.components.MiniTrackGlassBar
import com.shazam.clone.ui.components.ShazamButton

/**
 * Home Screen:
 * - Top-left pill: Long Sync (moved here; Lyrics sources moved to Settings!)
 * - Top-right circle: Settings (houses Lyrics sources, Long Sync, Auto Sync, Pop-Up Tile)
 * - Tap orb: single listen (or continuous-until-match when Long Sync is enabled)
 * - Tap & hold orb: toggles continuous background Auto Sync (shows songs in notification!)
 */
@Composable
fun HomeScreen(
    listeningState: ListeningState,
    statusText: String,
    amplitude: Float,
    longSyncEnabled: Boolean,
    autoSyncRunning: Boolean,
    errorMessage: String?,
    miniTrack: TrackItem?,
    isMiniLiveSynced: Boolean,
    isMiniPlaying: Boolean,
    onTapShazam: () -> Unit,
    onLongPressShazam: () -> Unit,
    onCancelListening: () -> Unit,
    onToggleLongSync: () -> Unit,
    onNavigate: (AppScreen) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMiniTrack: (TrackItem) -> Unit,
    onToggleMiniPlay: (TrackItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isListening = listeningState == ListeningState.LISTENING ||
        listeningState == ListeningState.SEARCHING ||
        listeningState == ListeningState.EXPANDING

    AmbientGlassBackground(
        modifier = modifier,
        topGlowColor = if (isListening || autoSyncRunning) Color(0xFF1476E8) else Color(0xFF0E3E8F),
        secondaryGlowColor = Color(0xFF282B78),
        accentGlowColor = Color(0xFF0E55A0),
        intensity = if (isListening || autoSyncRunning) 1.3f else 1.0f,
        floatingOverlay = { dockHazeState ->
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (miniTrack != null) {
                    MiniTrackGlassBar(
                        track = miniTrack,
                        isLiveSynced = isMiniLiveSynced,
                        isPlaying = isMiniPlaying,
                        onOpen = { onOpenMiniTrack(miniTrack) },
                        onTogglePlay = { onToggleMiniPlay(miniTrack) },
                        hazeState = dockHazeState,
                    )
                }

                GlassFloatingDock(
                    currentScreen = AppScreen.HOME,
                    onNavigate = onNavigate,
                    onOpenSearch = onOpenSearch,
                    hazeState = dockHazeState,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = if (miniTrack != null) 144.dp else 88.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: Long Sync pill (replaces Sources) left • optional Auto Sync live indicator • Settings right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassPillButton(
                    fillOverride = if (longSyncEnabled) {
                        Brush.verticalGradient(listOf(Color(0x6642D6FF), Color(0x442186FF)))
                    } else null,
                    rimOverride = if (longSyncEnabled) {
                        Brush.linearGradient(listOf(Color(0xEE98EEFF), Color(0xAA42D6FF), Color(0xCC98EEFF)))
                    } else null,
                    onClick = onToggleLongSync,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hearing,
                        contentDescription = "Long Sync",
                        tint = if (longSyncEnabled) Color(0xFFB3F1FF) else GlassPalette.AccentCyan,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (longSyncEnabled) "Long Sync · ON" else "Long Sync",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (autoSyncRunning) {
                    GlassPillButton(
                        fillOverride = GlassPalette.ResyncGreenFill,
                        rimOverride = Brush.linearGradient(listOf(Color(0xEE98FFC9), Color(0xAA4BE88B))),
                        onClick = onLongPressShazam,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFF9BFFCB), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Auto Sync", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                GlassCircleButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    onClick = onOpenSettings,
                    size = 44.dp,
                )
            }

            Spacer(Modifier.weight(0.55f))

            AnimatedContent(
                targetState = Triple(listeningState, statusText, Pair(errorMessage, autoSyncRunning)),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "status_text",
            ) { (state, text, pair) ->
                val (err, autoOn) = pair
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when {
                            state == ListeningState.IDLE && autoOn -> "Auto Sync Active"
                            state == ListeningState.IDLE -> "Tap to LyricSync"
                            state == ListeningState.NO_MATCH -> "No Result"
                            state == ListeningState.ERROR -> "Couldn't Listen"
                            else -> text.ifBlank { "Listening for music" }
                        },
                        color = Color.White,
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when {
                            state == ListeningState.IDLE && autoOn -> "Listening in background · Songs appear in notifications"
                            state == ListeningState.IDLE && longSyncEnabled -> "Long Sync on · Listens until a song matches"
                            state == ListeningState.IDLE -> "Hold for Auto Sync · Live syllable lyrics"
                            state == ListeningState.LISTENING -> if (longSyncEnabled) "Long Sync listening until matched..." else "Hold your phone toward the music"
                            state == ListeningState.SEARCHING -> "Matching audio fingerprint..."
                            state == ListeningState.EXPANDING -> "Checking deeper in the catalogue..."
                            state == ListeningState.NO_MATCH -> "Didn't catch that — tap to try again"
                            state == ListeningState.ERROR -> err ?: "Check mic permission & internet"
                            state == ListeningState.MATCHED -> "Matched! Syncing live lyrics..."
                            else -> ""
                        },
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            ShazamButton(
                listeningState = if (autoSyncRunning && !isListening) ListeningState.LISTENING else listeningState,
                amplitude = amplitude,
                onTap = if (isListening) onCancelListening else onTapShazam,
                onLongPress = onLongPressShazam,
                buttonSize = 208.dp,
            )

            Box(modifier = Modifier.height(42.dp), contentAlignment = Alignment.Center) {
                when {
                    isListening -> {
                        GlassPillButton(onClick = onCancelListening) {
                            Icon(Icons.Rounded.Close, "Cancel", tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    autoSyncRunning -> {
                        GlassPillButton(onClick = onLongPressShazam) {
                            Icon(Icons.Rounded.GraphicEq, null, tint = GlassPalette.LiveGreen, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop Auto Sync", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(Modifier.weight(0.65f))
        }
    }
}
