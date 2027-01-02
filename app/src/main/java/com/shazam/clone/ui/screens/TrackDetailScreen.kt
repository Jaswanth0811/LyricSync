package com.shazam.clone.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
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
import com.shazam.clone.recognition.YouTubePlayStatus
import com.shazam.clone.recognition.YouTubePlaybackState
import com.shazam.clone.ui.TrackDetailMode
import com.shazam.clone.ui.components.GlassCard
import com.shazam.clone.ui.components.GlassCircleButton
import com.shazam.clone.ui.components.LiquidGlassSlider
import com.shazam.clone.ui.components.LocalHazeState
import com.shazam.clone.ui.components.ShareCardDialog
import com.shazam.clone.ui.components.SongInfoView
import com.shazam.clone.ui.components.SyncedLyricsView
import com.shazam.clone.ui.components.liquidGlassBlur
import com.shazam.clone.ui.components.liquidGlassGlint
import com.shazam.clone.ui.theme.LocalMonoPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * Matches `Music_&_Lyrics_UI_Prototype-1dwqsj.html`:
 * - Top bar: Back | sliding `Song / Lyrics` pill | Bookmark + Share
 * - Song mode: full-song in-app playback strictly from YouTube Music / YouTube API (shows
 *   "Song is not available" if unavailable — never plays 30s Apple previews) with collapsible
 *   scrubber & play/pause button inside the hero card.
 * - Lyrics mode: hides play button & scrubber, syncs lyrics to outsource mic audio with
 *   floating `Re-sync` / `Pause` pill.
 * - Secondary sliding segmented control: `LYRICS / INFO / RELATED`.
 */
@Composable
fun TrackDetailScreen(
    track: TrackItem,
    detailMode: TrackDetailMode,
    isSaved: Boolean,
    lyricsState: LyricsSearchUpdate,
    songInfo: SongInfoData?,
    relatedTracks: List<TrackItem>,
    youtubePlayback: YouTubePlaybackState,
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
    onSelectMode: (TrackDetailMode) -> Unit,
    onToggleSave: () -> Unit,
    onToggleYouTubeSong: (TrackItem) -> Unit,
    onRetryYouTubeSong: (TrackItem) -> Unit,
    onSeekYouTubeSong: (Long) -> Unit,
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
    var activeTab by remember(track.id) { mutableIntStateOf(0) }
    var isLyricsFullScreen by remember(track.id) { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var lyricOffsetMs by remember(track.id) { mutableLongStateOf(0L) }

    BackHandler(enabled = activeTab == 0 && isLyricsFullScreen) {
        isLyricsFullScreen = false
    }

    val isSongMode = detailMode == TrackDetailMode.SONG
    val isYtForThisTrack = youtubePlayback.trackId == track.id
    val ytStatus = if (isYtForThisTrack) youtubePlayback.status else YouTubePlayStatus.IDLE
    val ytPosMs = if (isYtForThisTrack) youtubePlayback.positionMs else 0L
    val ytDurMs = if (isYtForThisTrack && youtubePlayback.durationMs > 0L) {
        youtubePlayback.durationMs
    } else {
        track.durationMs.coerceAtLeast(0L)
    }

    val effectivePosMs = if (isSongMode) ytPosMs else livePositionMs
    val effectiveClockRunning = if (isSongMode) {
        ytStatus == YouTubePlayStatus.PLAYING
    } else {
        isLiveClockRunning
    }

    val mono = LocalMonoPalette.current
    val bgHazeState = remember { HazeState() }
    val grayscaleFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }
    val inAppleFullScreen = activeTab == 0 && isLyricsFullScreen

    Box(modifier = modifier.fillMaxSize().background(if (inAppleFullScreen) Color.Black else mono.bg)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = bgHazeState),
        ) {
            AsyncImage(
                model = track.highResArtworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = if (inAppleFullScreen) null else grayscaleFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(if (inAppleFullScreen) 84.dp else 62.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = when {
                                inAppleFullScreen -> listOf(Color(0x88000000), Color(0x66000000), Color(0xBB000000))
                                mono.isDark -> listOf(Color(0x99000000), Color(0xBD000000), Color(0xEB000000))
                                else -> listOf(Color(0xC2FFFFFF), Color(0xD8FFFFFF), Color(0xF2FFFFFF))
                            }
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
                    visible = !inAppleFullScreen,
                    enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                    exit = fadeOut(tween(190)) + shrinkVertically(tween(190)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 1. Top Navigation Bar: Back | Song/Lyrics Sliding Pill | Bookmark + Share
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            GlassCircleButton(
                                icon = Icons.Rounded.ArrowBackIosNew,
                                contentDescription = "Back",
                                onClick = onBack,
                                size = 42.dp,
                            )

                            // Sliding Segmented Control: Song / Lyrics
                            SlidingSegmentedPill(
                                items = listOf("Song", "Lyrics"),
                                selectedIndex = if (isSongMode) 0 else 1,
                                onSelect = { idx ->
                                    onSelectMode(if (idx == 0) TrackDetailMode.SONG else TrackDetailMode.LYRICS)
                                },
                                modifier = Modifier
                                    .width(156.dp)
                                    .height(42.dp),
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassCircleButton(
                                    icon = if (isSaved) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                                    contentDescription = "Save",
                                    onClick = onToggleSave,
                                    size = 42.dp,
                                    tint = mono.fg,
                                )
                                GlassCircleButton(
                                    icon = Icons.Rounded.Share,
                                    contentDescription = "Share",
                                    onClick = { showShareDialog = true },
                                    size = 42.dp,
                                )
                            }
                        }

                        // 2. Song Hero Card (with collapsible Play/Pause button in Song mode)
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(28.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = track.highResArtworkUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .border(0.9.dp, mono.fg.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
                                        .background(mono.fg.copy(alpha = 0.08f)),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        color = mono.fg,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 23.sp,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = track.artist,
                                        color = mono.fgSecondary,
                                        fontSize = 13.5.sp,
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
                                            color = mono.fgMuted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                // Play/Pause button: visible in Song mode, smoothly hidden in Lyrics mode
                                AnimatedVisibility(
                                    visible = isSongMode,
                                    enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.78f, animationSpec = tween(260)) + expandHorizontally(tween(260)),
                                    exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.78f, animationSpec = tween(200)) + shrinkHorizontally(tween(220)),
                                ) {
                                    val isUnavailable = ytStatus == YouTubePlayStatus.UNAVAILABLE
                                    val isLoading = ytStatus == YouTubePlayStatus.RESOLVING || ytStatus == YouTubePlayStatus.BUFFERING
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Spacer(Modifier.width(10.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .shadow(if (isUnavailable) 0.dp else 10.dp, CircleShape, ambientColor = Color(0x40000000))
                                                .clip(CircleShape)
                                                .background(if (isUnavailable) mono.fg.copy(alpha = 0.14f) else mono.accentBg)
                                                .liquidGlassGlint(topLeftAlpha = if (isUnavailable) 0.1f else 0.42f, bottomRightAlpha = 0.14f, glintOffsetX = 0.3f)
                                                .border(1.dp, mono.fg.copy(alpha = if (isUnavailable) 0.2f else 0.35f), CircleShape)
                                                .clickable {
                                                    if (isUnavailable) onRetryYouTubeSong(track) else onToggleYouTubeSong(track)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            when {
                                                isLoading -> CircularProgressIndicator(
                                                    color = mono.accentFg,
                                                    strokeWidth = 2.3.dp,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                                isUnavailable -> Icon(
                                                    imageVector = Icons.Rounded.MusicOff,
                                                    contentDescription = "Song not available — tap to retry",
                                                    tint = mono.fgMuted,
                                                    modifier = Modifier.size(24.dp),
                                                )
                                                ytStatus == YouTubePlayStatus.PLAYING -> Icon(
                                                    imageVector = Icons.Rounded.Pause,
                                                    contentDescription = "Pause song",
                                                    tint = mono.accentFg,
                                                    modifier = Modifier.size(28.dp),
                                                )
                                                else -> Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = "Play full song",
                                                    tint = mono.accentFg,
                                                    modifier = Modifier.size(30.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 2b. Collapsible Progress Bar / Availability Notice (ONLY in Song mode)
                        AnimatedVisibility(
                            visible = isSongMode,
                            enter = fadeIn(tween(240)) + expandVertically(tween(280)),
                            exit = fadeOut(tween(180)) + shrinkVertically(tween(240)),
                        ) {
                            when {
                                ytStatus == YouTubePlayStatus.UNAVAILABLE -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(mono.fg.copy(alpha = 0.08f))
                                            .border(0.8.dp, mono.divider, RoundedCornerShape(16.dp))
                                            .clickable { onRetryYouTubeSong(track) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Rounded.ErrorOutline, null, tint = mono.fgSecondary, modifier = Modifier.size(17.dp))
                                            Text(
                                                text = youtubePlayback.errorMessage ?: "Song is not available on YouTube Music.",
                                                color = mono.fgSecondary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(Icons.Rounded.Refresh, null, tint = mono.fg, modifier = Modifier.size(14.dp))
                                            Text("Retry", color = mono.fg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                else -> {
                                    val barDur = ytDurMs.coerceAtLeast(1000L)
                                    val frac = if (ytDurMs > 0L) (ytPosMs.toFloat() / barDur.toFloat()).coerceIn(0f, 1f) else 0f
                                    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = formatMs(ytPosMs),
                                                color = mono.fg,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.width(36.dp),
                                            )
                                            LiquidGlassSlider(
                                                valueFraction = frac,
                                                onValueFractionChange = { newFrac ->
                                                    if (ytDurMs > 0L) {
                                                        val target = (newFrac * barDur).toLong()
                                                        lyricOffsetMs = 0L
                                                        onSeekYouTubeSong(target)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                                            )
                                            Text(
                                                text = if (ytDurMs > 0L) formatMs(ytDurMs) else "--:--",
                                                color = mono.fgSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.width(36.dp),
                                            )
                                        }
                                        if (ytStatus == YouTubePlayStatus.RESOLVING) {
                                            Text(
                                                text = "Finding full song on YouTube Music…",
                                                color = mono.fgMuted,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 1.dp),
                                            )
                                        } else if (ytStatus == YouTubePlayStatus.BUFFERING && ytPosMs == 0L) {
                                            Text(
                                                text = "Streaming audio…",
                                                color = mono.fgMuted,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Secondary Sliding Segmented Control: LYRICS / INFO / RELATED
                        SlidingSegmentedPill(
                            items = listOf("LYRICS", "INFO", "RELATED"),
                            selectedIndex = activeTab,
                            onSelect = { activeTab = it },
                            uppercase = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .height(46.dp),
                        )
                    }
                }

                when (activeTab) {
                    0 -> SyncedLyricsView(
                        lyricsState = lyricsState,
                        effectivePositionMs = effectivePosMs,
                        isClockRunning = effectiveClockRunning,
                        isLiveSynced = !isSongMode && isLiveSynced,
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
                            if (isSongMode && ytDurMs > 0L && ytStatus != YouTubePlayStatus.UNAVAILABLE) {
                                lyricOffsetMs = 0L
                                onSeekYouTubeSong(ms)
                            } else if (!isSongMode) {
                                onSeekManualOrLive(ms)
                            }
                        },
                        onToggleClock = {
                            if (isSongMode) onToggleYouTubeSong(track) else onToggleLiveClock()
                        },
                        onResyncLive = {
                            lyricOffsetMs = 0L
                            onResyncLive()
                        },
                        onToggleRomanization = onToggleRomanization,
                        onToggleTranslation = onToggleTranslation,
                        onSelectSource = onSelectLyricsSource,
                        onOpenSourcesDialog = onOpenSourcesDialog,
                        onRetry = onRetryLyrics,
                        isFullScreen = isLyricsFullScreen,
                        onToggleFullScreen = { isLyricsFullScreen = !isLyricsFullScreen },
                        trackTitle = track.title,
                        trackArtist = track.artist,
                        trackArtworkUrl = track.highResArtworkUrl,
                        totalDurationMs = if (isSongMode) ytDurMs else track.durationMs,
                        onSeekSlider = { targetMs ->
                            if (isSongMode) {
                                lyricOffsetMs = 0L
                                onSeekYouTubeSong(targetMs)
                            } else {
                                onSeekManualOrLive(targetMs)
                            }
                        },
                        isSongMode = isSongMode,
                        onPauseLiveSync = onToggleLiveClock,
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
                            Text("No related tracks found.", color = mono.fgSecondary)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(relatedTracks, key = { it.id }) { rel ->
                                GlassCard(
                                    shape = RoundedCornerShape(22.dp),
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
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .border(0.7.dp, mono.fg.copy(alpha = 0.2f), RoundedCornerShape(14.dp)),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                rel.title,
                                                color = mono.fg,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                rel.artist,
                                                color = mono.fgSecondary,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (rel.durationMs > 0L) {
                                            Text(
                                                text = formatMs(rel.durationMs),
                                                color = mono.fgMuted,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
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

@Composable
private fun SlidingSegmentedPill(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    uppercase: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val mono = LocalMonoPalette.current
    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .liquidGlassBlur(tintColor = mono.glassTint, baseTintAlpha = mono.glassBaseAlpha)
            .background(mono.cardFillBrush)
            .liquidGlassGlint(topLeftAlpha = 0.28f, bottomRightAlpha = 0.10f, glintOffsetX = 0.25f)
            .border(0.9.dp, mono.cardRimBrush, RoundedCornerShape(50))
            .padding(3.dp),
    ) {
        val segWidth = maxWidth / items.size.coerceAtLeast(1)
        val indicatorOffset by animateDpAsState(
            targetValue = segWidth * selectedIndex.coerceIn(0, items.lastIndex),
            animationSpec = spring(stiffness = 380f, dampingRatio = 0.82f),
            label = "seg_indicator",
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segWidth)
                .fillMaxHeight()
                .shadow(4.dp, RoundedCornerShape(50), ambientColor = Color(0x30000000))
                .clip(RoundedCornerShape(50))
                .background(mono.activePillFillBrush)
                .border(0.7.dp, mono.fg.copy(alpha = 0.22f), RoundedCornerShape(50)),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            items.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                val fgColor by animateColorAsState(
                    targetValue = if (selected) mono.activePillFg else mono.fgSecondary,
                    animationSpec = tween(180),
                    label = "seg_fg",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(idx) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = fgColor,
                        fontSize = if (uppercase) 11.5.sp else 13.sp,
                        fontWeight = if (uppercase) FontWeight.Bold else FontWeight.SemiBold,
                        letterSpacing = if (uppercase) 0.7.sp else 0.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "${totalSec / 60}:${(totalSec % 60).toString().padStart(2, '0')}"
}
