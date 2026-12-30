package com.shazam.clone.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shazam.clone.lyrics.LyricsSearchUpdate
import com.shazam.clone.model.LyricsSourceId
import com.shazam.clone.model.SongInfoData
import com.shazam.clone.model.TrackItem
import com.shazam.clone.recognition.PlaybackState
import com.shazam.clone.ui.components.GlassCard
import com.shazam.clone.ui.components.GlassCircleButton
import com.shazam.clone.ui.components.GlassPalette
import com.shazam.clone.ui.components.LiquidGlassSlider
import com.shazam.clone.ui.components.LocalHazeState
import com.shazam.clone.ui.components.ShareCardDialog
import com.shazam.clone.ui.components.SongInfoView
import com.shazam.clone.ui.components.SyncedLyricsView
import com.shazam.clone.ui.components.liquidGlassBlur
import com.shazam.clone.ui.components.liquidGlassGlint
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * - Luminous full-bleed blurred album artwork backdrop
 * - Liquid Glass top circular buttons with cyan saved bookmark
 * - Glossy frosted hero card + convex pearl-white Play button
 * - Thick glowing emerald capsule slider with tall vertical pill thumb
 * - Frosted segmented tab track with glossy white active pill (LYRICS / INFO / RELATED)
 * - INFO tab with full 33-role Song Credits, Artist Info, and Artist Profile Links
 */
@Composable
fun TrackDetailScreen(
    track: TrackItem,
    isSaved: Boolean,
    lyricsState: LyricsSearchUpdate,
    songInfo: SongInfoData?,
    relatedTracks: List<TrackItem>,
    playbackState: PlaybackState,
    livePositionMs: Long,
    isLiveSynced: Boolean,
    isLiveClockRunning: Boolean,
    isResyncing: Boolean,
    resyncStatusMessage: String?,
    showRomanization: Boolean,
    showTranslation: Boolean,
    translationLangCode: String,
    romanizedLines: List<String>?,
    translatedLines: List<String>?,
    isTransformingLyrics: Boolean,
    onBack: () -> Unit,
    onToggleSave: () -> Unit,
    onTogglePreview: (TrackItem) -> Unit,
    onSeekPreview: (Long) -> Unit,
    onSeekManualOrLive: (Long) -> Unit,
    onToggleLiveClock: () -> Unit,
    onResyncLive: () -> Unit,
    onToggleRomanization: () -> Unit,
    onToggleTranslation: () -> Unit,
    onSelectLyricsSource: (LyricsSourceId) -> Unit,
    onOpenSourcesDialog: () -> Unit,
    onRetryLyrics: () -> Unit,
    onRefreshSongInfo: () -> Unit,
    onOpenArtistProfile: () -> Unit,
    onOpenRelatedTrack: (TrackItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var isLyricsFullScreen by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var lyricOffsetMs by remember(track.id) { mutableLongStateOf(0L) }

    BackHandler(enabled = activeTab == 0 && isLyricsFullScreen) {
        isLyricsFullScreen = false
    }

    val isThisTrackPlaying = playbackState.trackId == track.id && playbackState.isPlaying
    val isThisTrackBuffering = playbackState.trackId == track.id && playbackState.isBuffering
    val previewPosMs = if (playbackState.trackId == track.id) playbackState.positionMs else 0L
    val currentDurMs = if (playbackState.trackId == track.id && playbackState.durationMs > 0L) {
        playbackState.durationMs
    } else {
        30_000L
    }

    val effectivePosMs = if (isThisTrackPlaying || (previewPosMs > 0L && !isLiveSynced)) {
        previewPosMs
    } else {
        livePositionMs
    }
    val effectiveClockRunning = isThisTrackPlaying || isLiveClockRunning

    val bgHazeState = remember { HazeState() }
    Box(modifier = modifier.fillMaxSize().background(Color(0xFF1A2C34))) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = bgHazeState),
        ) {
            // Luminous full-bleed blurred album artwork backdrop (airy & bright!)
            AsyncImage(
                model = track.highResArtworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(62.dp),
            )
            // Gentle translucent scrim so the album's natural colors shine right through the Liquid Glass
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x360E1E26),
                                Color(0x460D1A20),
                                Color(0x78060B0E),
                            )
                        )
                    ),
            )
        }

        CompositionLocalProvider(LocalHazeState provides bgHazeState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            AnimatedVisibility(
                visible = !(activeTab == 0 && isLyricsFullScreen),
                enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                exit = fadeOut(tween(190)) + shrinkVertically(tween(190)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Top circular Liquid Glass buttons
                    Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GlassCircleButton(
                    icon = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 46.dp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassCircleButton(
                        icon = if (isSaved) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                        contentDescription = "Save",
                        onClick = onToggleSave,
                        size = 46.dp,
                        tint = if (isSaved) GlassPalette.BookmarkCyan else Color.White,
                    )
                    GlassCircleButton(
                        icon = Icons.Rounded.Share,
                        contentDescription = "Share",
                        onClick = { showShareDialog = true },
                        size = 46.dp,
                    )
                }
            }

            // Frosted Liquid Glass Hero Track Card
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                shape = RoundedCornerShape(28.dp),
                fill = Brush.verticalGradient(
                    listOf(Color(0x42FFFFFF), Color(0x28FFFFFF), Color(0x1CFFFFFF))
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = track.highResArtworkUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(80.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(0.9.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.14f)),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 25.sp,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = track.artist,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (track.album.isNotBlank() || track.releaseDate.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = listOf(track.album, track.releaseDate.take(4))
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (track.previewUrl.isNotBlank()) {
                        Spacer(Modifier.width(12.dp))
                        // Convex pearl-white Play button matching Screenshots 1–3
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .shadow(10.dp, CircleShape, ambientColor = Color(0x40000000))
                                .clip(CircleShape)
                                .background(GlassPalette.WhitePillFill)
                                .liquidGlassGlint(topLeftAlpha = 0.72f, bottomRightAlpha = 0.2f, glintOffsetX = 0.3f)
                                .border(1.2.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                                .clickable { onTogglePreview(track) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isThisTrackBuffering) {
                                CircularProgressIndicator(color = Color(0xFF202A33), strokeWidth = 2.2.dp, modifier = Modifier.size(22.dp))
                            } else {
                                Icon(
                                    if (isThisTrackPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Play 30s preview",
                                    tint = Color(0xFF1F2A33),
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Thick glowing emerald capsule progress bar matching Screenshots 1–3
            val showFullSongBar = (isLiveSynced && !isThisTrackPlaying && track.durationMs > 0L)
            if (showFullSongBar || track.previewUrl.isNotBlank()) {
                val barPos = if (showFullSongBar) livePositionMs else previewPosMs
                val barDur = if (showFullSongBar) track.durationMs else currentDurMs
                val frac = (barPos.toFloat() / barDur.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatMs(barPos),
                        color = GlassPalette.LiveGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(38.dp),
                    )
                    LiquidGlassSlider(
                        valueFraction = frac,
                        onValueFractionChange = { newFrac ->
                            val target = (newFrac * barDur).toLong()
                            if (showFullSongBar) onSeekManualOrLive(target) else onSeekPreview(target)
                        },
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    Text(
                        text = formatMs(barDur),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(38.dp),
                    )
                }
            }

            // Thick frosted glass segmented tabs with glossy white active capsule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .height(50.dp)
                    .clip(RoundedCornerShape(50))
                    .liquidGlassBlur(
                        tintColor = Color(0xFF10192E),
                        baseTintAlpha = 0.24f,
                    )
                    .background(
                        Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x16FFFFFF), Color(0x1EFFFFFF)))
                    )
                    .liquidGlassGlint(topLeftAlpha = 0.30f, bottomRightAlpha = 0.12f, glintOffsetX = 0.25f)
                    .border(0.9.dp, GlassPalette.CardRim, RoundedCornerShape(50))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("LYRICS", "INFO", "RELATED").forEachIndexed { idx, label ->
                    val selected = activeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(50))
                            .then(
                                if (selected) {
                                    Modifier
                                        .background(GlassPalette.WhitePillFill)
                                        .liquidGlassGlint(topLeftAlpha = 0.65f, bottomRightAlpha = 0.15f)
                                        .border(1.dp, Color.White.copy(alpha = 0.92f), RoundedCornerShape(50))
                                } else Modifier
                            )
                            .clickable { activeTab = idx },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color(0xFF17222B) else Color.White.copy(alpha = 0.92f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                        )
                    }
                    }
                }
            }
            }

            when (activeTab) {
                0 -> SyncedLyricsView(
                    lyricsState = lyricsState,
                    effectivePositionMs = effectivePosMs,
                    isClockRunning = effectiveClockRunning,
                    isLiveSynced = isLiveSynced && !isThisTrackPlaying,
                    hasLiveSyncAnchor = track.hasLiveSyncAnchor,
                    isResyncing = isResyncing,
                    resyncStatusMessage = resyncStatusMessage,
                    offsetMs = lyricOffsetMs,
                    showRomanization = showRomanization,
                    showTranslation = showTranslation,
                    translationLangCode = translationLangCode,
                    romanizedLines = romanizedLines,
                    translatedLines = translatedLines,
                    isTransforming = isTransformingLyrics,
                    onOffsetChange = { lyricOffsetMs = it },
                    onLineSeek = { ms ->
                        if (isThisTrackPlaying && track.previewUrl.isNotBlank() && ms <= currentDurMs) {
                            onSeekPreview(ms)
                        } else {
                            onSeekManualOrLive(ms)
                        }
                    },
                    onToggleClock = {
                        if (isThisTrackPlaying) onTogglePreview(track) else onToggleLiveClock()
                    },
                    onResyncLive = onResyncLive,
                    onToggleRomanization = onToggleRomanization,
                    onToggleTranslation = onToggleTranslation,
                    onSelectSource = onSelectLyricsSource,
                    onOpenSourcesDialog = onOpenSourcesDialog,
                    onRetry = onRetryLyrics,
                    isFullScreen = isLyricsFullScreen,
                    onToggleFullScreen = { isLyricsFullScreen = !isLyricsFullScreen },
                    modifier = Modifier.weight(1f),
                )

                1 -> SongInfoView(
                    track = track,
                    songInfo = songInfo,
                    onRefresh = onRefreshSongInfo,
                    onOpenArtistProfile = onOpenArtistProfile,
                    modifier = Modifier.weight(1f),
                )

                2 -> if (relatedTracks.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No related tracks found.", color = Color.White.copy(alpha = 0.72f))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp),
                    ) {
                        items(relatedTracks, key = { it.id }) { rel ->
                            GlassCard(
                                shape = RoundedCornerShape(22.dp),
                                fill = Brush.verticalGradient(
                                    listOf(Color(0x36FFFFFF), Color(0x1EFFFFFF), Color(0x2810181C))
                                ),
                                onClick = { onOpenRelatedTrack(rel) },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AsyncImage(
                                        model = rel.highResArtworkUrl,
                                        contentDescription = rel.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .border(0.7.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            rel.title,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            rel.artist,
                                            color = Color.White.copy(alpha = 0.74f),
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (showShareDialog) {
        ShareCardDialog(
            track = track,
            lyricsSnippet = lyricsState.winner?.plainText,
            onDismiss = { showShareDialog = false },
        )
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "${totalSec / 60}:${(totalSec % 60).toString().padStart(2, '0')}"
}
