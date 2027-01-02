package com.shazam.clone.ui.components

import com.shazam.clone.ui.theme.LocalMonoPalette
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.GTranslate
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.Build
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.IntOffset
import coil.compose.AsyncImage
import com.shazam.clone.lyrics.LyricsSearchUpdate
import com.shazam.clone.lyrics.LyricsTransformService
import com.shazam.clone.model.LanguageOption
import com.shazam.clone.model.LyricLine
import com.shazam.clone.model.LyricTimingType
import com.shazam.clone.model.LyricsResult
import com.shazam.clone.model.LyricsSourceId

private data class InstrumentalGap(
    val startMs: Long,
    val endMs: Long,
)

private const val INSTRUMENTAL_GAP_MS = 4000L

/**
 * Synced lyrics view inspired by the user's prototype & screen recording:
 * - Left timing/source badge (`SYLLABLE · BiniLyrics`) + right 3-line menu dropdown (`Romanize`, `Translation`, `Sources`, offset)
 * - Unified typography with distance-based alpha fade, center zoom, and soft depth blur (Android 12+)
 * - 3 left-aligned instrumental countdown dots (`•••`) only during active >= 4s breaks
 * - Expand fullscreen button always visible; floating `Re-sync` / `Pause` pill visible in Lyrics (outsource sync) mode
 */
@Composable
fun SyncedLyricsView(
    lyricsState: LyricsSearchUpdate,
    effectivePositionMs: Long,
    isClockRunning: Boolean,
    isLiveSynced: Boolean,
    hasLiveSyncAnchor: Boolean,
    isResyncing: Boolean,
    resyncStatusMessage: String?,
    offsetMs: Long,
    showRomanization: Boolean,
    showTranslation: Boolean,
    translationLangCode: String,
    romanizedLines: List<String>?,
    translatedLines: List<String>?,
    isTransforming: Boolean,
    onOffsetChange: (Long) -> Unit,
    onLineSeek: (Long) -> Unit,
    onToggleClock: () -> Unit,
    onResyncLive: () -> Unit,
    onToggleRomanization: () -> Unit,
    onToggleTranslation: () -> Unit,
    onSelectSource: (LyricsSourceId) -> Unit,
    onOpenSourcesDialog: () -> Unit,
    onRetry: () -> Unit,
    isFullScreen: Boolean = false,
    onToggleFullScreen: () -> Unit = {},
    trackTitle: String = "",
    trackArtist: String = "",
    trackArtworkUrl: String = "",
    totalDurationMs: Long = 0L,
    onSeekSlider: (Long) -> Unit = {},
    isSongMode: Boolean = false,
    onPauseLiveSync: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val hostView = LocalView.current
    val listState = rememberLazyListState()
    var showVersionPicker by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }

    // Keep screen awake while viewing full-screen lyrics
    DisposableEffect(isFullScreen, hostView) {
        val prev = hostView.keepScreenOn
        if (isFullScreen) hostView.keepScreenOn = true
        onDispose { hostView.keepScreenOn = prev }
    }

    val result = lyricsState.winner
    val posMs = (effectivePositionMs + offsetMs).coerceAtLeast(0L)
    val fgMain = if (isFullScreen) Color.White else LocalMonoPalette.current.fg
    val fgSub = if (isFullScreen) Color.White.copy(alpha = 0.68f) else LocalMonoPalette.current.fgSecondary

    // Treat tagged background vocals AND short parenthetical ad-libs (e.g. "(uh)", "(yeah)", "(what?)")
    // as background lines so they never hijack main lyric sync/scroll.
    fun isBgOrAdLib(line: LyricLine): Boolean {
        if (line.isBackground) return true
        val t = line.text.trim()
        return t.startsWith("(") && t.endsWith(")") && t.length <= 36
    }

    // Map >= 4s instrumental gaps between MAIN lyric lines.
    val breaksBeforeLine = remember(result) {
        if (result == null || !result.timingType.isSynced) return@remember emptyMap<Int, InstrumentalGap>()
        val map = mutableMapOf<Int, InstrumentalGap>()
        val lines = result.lines
        val firstMainIdx = lines.indexOfFirst { !isBgOrAdLib(it) }
        if (firstMainIdx >= 0 && lines[firstMainIdx].startMs >= INSTRUMENTAL_GAP_MS) {
            map[firstMainIdx] = InstrumentalGap(startMs = 0L, endMs = lines[firstMainIdx].startMs)
        }
        lines.forEachIndexed { idx, line ->
            if (!isBgOrAdLib(line) && idx < lines.lastIndex) {
                val nextMainIdx = ((idx + 1)..lines.lastIndex).firstOrNull { !isBgOrAdLib(lines[it]) }
                if (nextMainIdx != null) {
                    val nextMain = lines[nextMainIdx]
                    val gapStart = if (line.endMs > line.startMs) line.endMs else line.startMs + 3500L
                    val gapDur = nextMain.startMs - gapStart
                    if (gapDur >= INSTRUMENTAL_GAP_MS) {
                        map[nextMainIdx] = InstrumentalGap(startMs = gapStart, endMs = nextMain.startMs)
                    }
                }
            }
        }
        map
    }

    val lines = result?.lines.orEmpty()
    val activeLineIndex = if (result != null && result.timingType.isSynced && lines.isNotEmpty()) {
        val activeBreakLineIdx = breaksBeforeLine.entries.firstOrNull { (_, gap) ->
            posMs >= gap.startMs && posMs < gap.endMs
        }?.key
        activeBreakLineIdx
            ?: lines.indexOfLast { !isBgOrAdLib(it) && it.startMs <= posMs }
                .takeIf { it >= 0 }
            ?: lines.indexOfLast { it.startMs <= posMs }.coerceIn(0, lines.lastIndex)
    } else {
        -1
    }

    LaunchedEffect(activeLineIndex, isFullScreen) {
        if (activeLineIndex >= 0) {
            runCatching {
                listState.animateScrollToItem(
                    index = activeLineIndex,
                    scrollOffset = 0,
                )
            }
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (isResyncing || !resyncStatusMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .then(
                            if (isFullScreen) {
                                Modifier
                                    .background(Color.White.copy(alpha = 0.92f))
                                    .border(0.9.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(50))
                            } else {
                                Modifier
                                    .background(LocalMonoPalette.current.activePillFillBrush)
                                    .border(0.9.dp, LocalMonoPalette.current.cardRimBrush, RoundedCornerShape(50))
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (isResyncing) {
                        CircularProgressIndicator(
                            color = if (isFullScreen) Color.Black else LocalMonoPalette.current.activePillFg,
                            strokeWidth = 1.8.dp,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = resyncStatusMessage ?: "Listening to recheck song position...",
                        color = if (isFullScreen) Color.Black else LocalMonoPalette.current.activePillFg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            AnimatedVisibility(
                visible = !isFullScreen,
                enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Prototype Row: Timing · source badge (left) | 3-line menu dropdown (right)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (result != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GlassPillButton(onClick = { showVersionPicker = true }) {
                                    Icon(
                                        imageVector = if (result.timingType.isWordLevel) Icons.Rounded.AutoAwesome else Icons.Rounded.Lyrics,
                                        contentDescription = null,
                                        tint = LocalMonoPalette.current.fg,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    val timingLabel = when (result.timingType) {
                                        LyricTimingType.SYLLABLE -> "SYLLABLE"
                                        LyricTimingType.WORD -> "WORD"
                                        LyricTimingType.LINE -> "SYNCED"
                                        LyricTimingType.PLAIN -> "PLAIN"
                                    }
                                    Text(
                                        text = "$timingLabel · ${result.source.displayName}",
                                        color = LocalMonoPalette.current.fg,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                if (isTransforming) {
                                    CircularProgressIndicator(
                                        color = LocalMonoPalette.current.fg,
                                        strokeWidth = 1.8.dp,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        } else if (!lyricsState.completed) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = LocalMonoPalette.current.fg, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("Trying ${lyricsState.tryingSource?.displayName ?: "sources"}...", color = LocalMonoPalette.current.fg.copy(alpha = 0.85f), fontSize = 12.sp)
                            }
                        } else {
                            Text("No lyrics found", color = LocalMonoPalette.current.fg.copy(alpha = 0.78f), fontSize = 12.5.sp)
                        }

                        // Right 3-line hamburger menu button + floating dropdown card
                        Box {
                            val mono = LocalMonoPalette.current
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(50))
                                    .liquidGlassBlur(tintColor = mono.glassTint, baseTintAlpha = mono.glassBaseAlpha)
                                    .background(mono.cardFillBrush)
                                    .liquidGlassGlint(topLeftAlpha = 0.34f, bottomRightAlpha = 0.12f)
                                    .border(0.9.dp, mono.softRimBrush, RoundedCornerShape(50))
                                    .clickable { showOptionsMenu = !showOptionsMenu },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = "Lyrics display options",
                                    tint = mono.fg,
                                    modifier = Modifier.size(17.dp),
                                )
                            }

                            if (showOptionsMenu) {
                                val langLabel = LanguageOption.byCode(translationLangCode).code.uppercase()
                                Popup(
                                    alignment = Alignment.TopEnd,
                                    offset = IntOffset(0, 96),
                                    onDismissRequest = { showOptionsMenu = false },
                                    properties = PopupProperties(focusable = true),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .width(184.dp)
                                            .shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = Color(0x33000000))
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(mono.dialogFillBrush)
                                            .liquidGlassGlint(topLeftAlpha = 0.28f, bottomRightAlpha = 0.10f)
                                            .border(0.9.dp, mono.cardRimBrush, RoundedCornerShape(18.dp))
                                            .padding(vertical = 6.dp),
                                    ) {
                                        // Romanize toggle row
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onToggleRomanization() }
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(Icons.Rounded.Translate, null, tint = mono.fg, modifier = Modifier.size(17.dp))
                                                Text("Romanize", color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(if (showRomanization) mono.fg else Color.Transparent),
                                            )
                                        }

                                        HorizontalDivider(color = mono.divider, modifier = Modifier.padding(horizontal = 12.dp))

                                        // Translation toggle row
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onToggleTranslation() }
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(Icons.Rounded.GTranslate, null, tint = mono.fg, modifier = Modifier.size(17.dp))
                                                Text("Translation", color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(langLabel, color = mono.fgMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(if (showTranslation) mono.fg else Color.Transparent),
                                                )
                                            }
                                        }

                                        HorizontalDivider(color = mono.divider, modifier = Modifier.padding(horizontal = 12.dp))

                                        // Lyrics Sources version picker
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    showOptionsMenu = false
                                                    showVersionPicker = true
                                                }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(Icons.Rounded.Tune, null, tint = mono.fg, modifier = Modifier.size(17.dp))
                                                Text("Sources", color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                            }
                                            if (lyricsState.alternatives.size > 1) {
                                                Text("${lyricsState.alternatives.size}", color = mono.fgMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }

                                        // Sync offset controls (when synced, works in both Lyrics & Song modes)
                                        if (result != null && result.timingType.isSynced) {
                                            HorizontalDivider(color = mono.divider, modifier = Modifier.padding(horizontal = 12.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(mono.fg.copy(alpha = 0.08f))
                                                        .clickable { onOffsetChange(offsetMs - 500L) },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(Icons.Rounded.Remove, "Delay", tint = mono.fg, modifier = Modifier.size(14.dp))
                                                }
                                                Text(
                                                    text = "${if (offsetMs > 0) "+" else ""}${"%.1f".format(offsetMs / 1000f)}s",
                                                    color = mono.fg,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(mono.fg.copy(alpha = 0.08f))
                                                        .clickable { onOffsetChange(offsetMs + 500L) },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(Icons.Rounded.Add, "Advance", tint = mono.fg, modifier = Modifier.size(14.dp))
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

        if (result == null && lyricsState.completed) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.Lyrics, null, tint = LocalMonoPalette.current.fg.copy(alpha = 0.45f), modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(14.dp))
                Text("No lyrics returned from enabled sources.", color = LocalMonoPalette.current.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text("Try enabling more sources or reordering them in Settings.", color = LocalMonoPalette.current.fg.copy(alpha = 0.7f), fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPillButton(active = true, onClick = onOpenSourcesDialog) {
                        Text("Manage sources", color = LocalMonoPalette.current.activePillFg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    GlassPillButton(onClick = onRetry) {
                        Text("Retry", color = LocalMonoPalette.current.fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
            return@Column
        }

        if (result == null) {
            Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = LocalMonoPalette.current.fg, strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(12.dp))
                    Text("Searching ${lyricsState.tryingSource?.displayName ?: "free sources"}...", color = LocalMonoPalette.current.fg.copy(alpha = 0.8f), fontSize = 13.sp)
                }
            }
            return@Column
        }

        // Center-zoom blurred inline mode OR exact Apple Music–style full-screen lyrics
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val topPad = if (isFullScreen) (maxHeight * 0.22f).coerceAtLeast(36.dp) else (maxHeight * 0.44f).coerceAtLeast(48.dp)
            val botPad = if (isFullScreen) (maxHeight * 0.36f).coerceAtLeast(120.dp) else (maxHeight * 0.46f).coerceAtLeast(120.dp)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = if (isFullScreen) 28.dp else 22.dp,
                    end = if (isFullScreen) 28.dp else 22.dp,
                    top = topPad,
                    bottom = botPad,
                ),
                verticalArrangement = Arrangement.spacedBy(
                    when {
                        isFullScreen -> 26.dp
                        result.timingType == LyricTimingType.PLAIN -> 14.dp
                        else -> 22.dp
                    }
                ),
            ) {
                itemsIndexed(lines) { origIdx, line ->
                    val gapBefore = breaksBeforeLine[origIdx]
                    val isBreakActive = result.timingType.isSynced &&
                        gapBefore != null &&
                        posMs >= gapBefore.startMs &&
                        posMs < gapBefore.endMs
                    val isAnyBreakActive = result.timingType.isSynced &&
                        breaksBeforeLine.values.any { posMs >= it.startMs && posMs < it.endMs }
                    val isBgLine = isBgOrAdLib(line)
                    val isBgSinging = isBgLine && result.timingType.isSynced && posMs in line.startMs..line.endMs
                    val isCurrent = (result.timingType.isSynced && origIdx == activeLineIndex && !isAnyBreakActive) || isBgSinging
                    val distance = if (activeLineIndex >= 0) kotlin.math.abs(origIdx - activeLineIndex) else 0

                    // Inline: ONLY highlight playing line & blur top/bottom ~50%
                    // Full-screen Apple Music: bright crisp active line, graceful depth fade & blur
                    val targetAlpha = when {
                        result.timingType == LyricTimingType.PLAIN -> 0.94f
                        isBgSinging -> 0.88f
                        isBgLine -> when {
                            distance <= 1 -> 0.42f
                            distance == 2 -> 0.24f
                            else -> 0.14f
                        }
                        isCurrent -> 1f
                        isBreakActive -> 0.48f
                        isFullScreen -> when (distance) {
                            1 -> 0.42f
                            2 -> 0.28f
                            3 -> 0.18f
                            else -> 0.12f
                        }
                        else -> when (distance) {
                            1 -> 0.44f
                            2 -> 0.30f
                            3 -> 0.20f
                            else -> 0.14f
                        }
                    }
                    val blurDp = if (result.timingType.isSynced && !isCurrent && !isBgSinging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        if (isFullScreen) {
                            when (distance) {
                                1 -> 1.4.dp
                                2 -> 2.8.dp
                                3 -> 4.2.dp
                                else -> 5.4.dp
                            }
                        } else {
                            when (distance) {
                                1 -> 2.6.dp
                                2 -> 4.4.dp
                                3 -> 5.8.dp
                                else -> 7.0.dp
                            }
                        }
                    } else {
                        0.dp
                    }

                    val smoothAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(260),
                        label = "lyric_alpha",
                    )

                    val isTargetEnglish = translationLangCode.trim().substringBefore("-").equals("en", ignoreCase = true)
                    val rmLine = if (showRomanization) {
                        line.romanized?.takeIf { it.isNotBlank() }
                            ?: romanizedLines?.getOrNull(origIdx)?.takeIf { it.isNotBlank() }
                    } else null
                    val trLine = if (showTranslation) {
                        (if (isTargetEnglish) line.translated?.takeIf { it.isNotBlank() } else null)
                            ?: translatedLines?.getOrNull(origIdx)?.takeIf { it.isNotBlank() }
                    } else null

                    val targetScale = when {
                        result.timingType == LyricTimingType.PLAIN -> 1f
                        isBgLine -> if (isBgSinging) 0.98f else 0.90f
                        isFullScreen -> if (isCurrent) 1.035f else 0.96f
                        isCurrent -> 1.09f
                        distance == 1 -> 0.90f
                        distance == 2 -> 0.85f
                        else -> 0.80f
                    }
                    val scale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = spring(stiffness = 260f, dampingRatio = 0.78f),
                        label = "lyric_scale",
                    )

                    val mainFontSize = when {
                        isBgLine -> if (isFullScreen) 21f else 17f
                        isFullScreen -> 32f
                        result.timingType == LyricTimingType.PLAIN -> 19f
                        else -> 24f
                    }
                    val mainLineHeight = when {
                        isBgLine -> if (isFullScreen) 27f else 22f
                        isFullScreen -> 39f
                        result.timingType == LyricTimingType.PLAIN -> 25f
                        else -> 31f
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isFullScreen) Alignment.Start else Alignment.CenterHorizontally,
                    ) {
                        AnimatedVisibility(
                            visible = isBreakActive,
                            enter = fadeIn(tween(260)) + expandVertically(tween(260)),
                            exit = fadeOut(tween(220)) + shrinkVertically(tween(220)),
                        ) {
                            val gap = gapBefore
                            if (gap != null) {
                                val gapDur = (gap.endMs - gap.startMs).coerceAtLeast(1L).toFloat()
                                val gapProg = ((posMs - gap.startMs).toFloat() / gapDur).coerceIn(0f, 1f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp, bottom = 18.dp),
                                    contentAlignment = if (isFullScreen) Alignment.CenterStart else Alignment.Center,
                                ) {
                                    InstrumentalDotsRow(
                                        progress = gapProg,
                                        isActive = true,
                                        forceWhite = isFullScreen,
                                    )
                                }
                            }
                        }

                        Column(
                            horizontalAlignment = if (isFullScreen) Alignment.Start else Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = if (isFullScreen) TransformOrigin(0f, 0.5f) else TransformOrigin(0.5f, 0.5f)
                                }
                                .then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier)
                                .alpha(smoothAlpha)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = result.timingType.isSynced) { onLineSeek(line.startMs) }
                                .padding(vertical = 2.dp),
                        ) {
                            val useRomanizedAsMain = showRomanization && !rmLine.isNullOrBlank()
                            val mainLine = remember(line, rmLine, useRomanizedAsMain) {
                                if (useRomanizedAsMain) {
                                    LyricsTransformService.buildSyncedRomanizedLine(line, rmLine.orEmpty())
                                } else {
                                    line
                                }
                            }

                            if (result.timingType.isWordLevel && mainLine.words.isNotEmpty() && isCurrent) {
                                SyllableKaraokeLine(
                                    line = mainLine,
                                    positionMs = posMs,
                                    fontSizeSp = mainFontSize,
                                    lineHeightSp = mainLineHeight,
                                    centered = !isFullScreen,
                                    forceWhite = isFullScreen,
                                )
                            } else {
                                val targetColor = if (isFullScreen) Color.White else LocalMonoPalette.current.fg
                                val color by animateColorAsState(
                                    targetValue = targetColor,
                                    animationSpec = tween(220),
                                    label = "lyric_color",
                                )
                                Text(
                                    text = mainLine.text,
                                    color = color,
                                    fontSize = mainFontSize.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontStyle = if (isBgLine) FontStyle.Italic else FontStyle.Normal,
                                    lineHeight = mainLineHeight.sp,
                                    textAlign = if (isFullScreen) TextAlign.Start else TextAlign.Center,
                                )
                            }

                            if (useRomanizedAsMain) {
                                Spacer(Modifier.height(3.dp))
                                if (isCurrent && result.timingType.isWordLevel && line.words.isNotEmpty()) {
                                    SubSyllableKaraokeLine(
                                        line = line,
                                        positionMs = posMs,
                                        centered = !isFullScreen,
                                        forceWhite = isFullScreen,
                                    )
                                } else {
                                    Text(
                                        text = line.text,
                                        color = fgMain.copy(alpha = if (isCurrent) 0.90f else 0.7f),
                                        fontSize = if (isCurrent) 14.5.sp else 12.5.sp,
                                        fontStyle = FontStyle.Italic,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 19.sp,
                                        textAlign = if (isFullScreen) TextAlign.Start else TextAlign.Center,
                                    )
                                }
                            }

                            if (!trLine.isNullOrBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = trLine,
                                    color = fgMain.copy(alpha = if (isCurrent) 0.86f else 0.68f),
                                    fontSize = if (isCurrent) 14.sp else 12.5.sp,
                                    fontWeight = FontWeight.Normal,
                                    lineHeight = 18.sp,
                                    textAlign = if (isFullScreen) TextAlign.Start else TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(22.dp))
                    val attr = result.attribution
                    if (attr != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isFullScreen) Arrangement.Start else Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = attr.label,
                                color = fgMain.copy(alpha = 0.56f),
                                fontSize = 12.sp,
                                textDecoration = if (attr.url != null) TextDecoration.Underline else TextDecoration.None,
                                modifier = Modifier.clickable(enabled = attr.url != null) {
                                    attr.url?.let { runCatching { uriHandler.openUri(it) } }
                                },
                            )
                            if (!attr.submitterName.isNullOrBlank()) {
                                Text(" · submitted by ", color = fgMain.copy(alpha = 0.45f), fontSize = 12.sp)
                                Text(
                                    text = attr.submitterName,
                                    color = fgSub,
                                    fontSize = 12.sp,
                                    textDecoration = if (attr.submitterUrl != null) TextDecoration.Underline else TextDecoration.None,
                                    modifier = Modifier.clickable(enabled = attr.submitterUrl != null) {
                                        attr.submitterUrl?.let { runCatching { uriHandler.openUri(it) } }
                                    },
                                )
                            }
                        }
                    }
                    if (!lyricsState.completed && lyricsState.tryingSource != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Checking ${lyricsState.tryingSource.displayName} for syllable timing...",
                            color = fgSub,
                            fontSize = 11.5.sp,
                            textAlign = if (isFullScreen) TextAlign.Start else TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        }

        // Floating bottom-right controls:
        // - Full screen mode: ONLY the exit full-screen button (lyrics only!)
        // - Inline mode: Full-screen toggle ABOVE the Re-sync pill
        if (isFullScreen) {
            GlassCircleButton(
                icon = Icons.Rounded.CloseFullscreen,
                contentDescription = "Exit full screen lyrics",
                onClick = onToggleFullScreen,
                size = 46.dp,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 24.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassCircleButton(
                    icon = Icons.Rounded.OpenInFull,
                    contentDescription = "Full screen lyrics",
                    onClick = onToggleFullScreen,
                    size = 42.dp,
                    tint = LocalMonoPalette.current.fg,
                )

                AnimatedVisibility(
                    visible = !isSongMode,
                    enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
                ) {
                    val isSyncedAndPlaying = !isResyncing && isLiveSynced && isClockRunning
                    Box(
                        modifier = Modifier
                            .shadow(14.dp, RoundedCornerShape(50), ambientColor = Color(0xFF000000), spotColor = Color(0xFF000000)),
                    ) {
                        GlassPillButton(
                            active = true,
                            rimOverride = Brush.linearGradient(listOf(Color(0x88FFFFFF), Color(0x33FFFFFF), Color(0x66FFFFFF))),
                            onClick = {
                                if (isResyncing) return@GlassPillButton
                                if (isSyncedAndPlaying) {
                                    onPauseLiveSync()
                                } else {
                                    onResyncLive()
                                }
                            },
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    when {
                                        isResyncing -> CircularProgressIndicator(
                                            color = LocalMonoPalette.current.activePillFg,
                                            strokeWidth = 1.8.dp,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        isSyncedAndPlaying -> Icon(
                                            Icons.Rounded.Pause,
                                            "Pause synced lyrics",
                                            tint = LocalMonoPalette.current.activePillFg,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        else -> Icon(
                                            Icons.Rounded.Sync,
                                            "Re-sync lyrics",
                                            tint = LocalMonoPalette.current.activePillFg,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            isResyncing -> "Syncing..."
                                            isSyncedAndPlaying -> "Pause"
                                            else -> "Re-sync"
                                        },
                                        color = LocalMonoPalette.current.activePillFg,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showVersionPicker) {
        LyricsVersionsDialog(
            alternatives = lyricsState.alternatives,
            activeSource = result?.source,
            recommendedSource = lyricsState.recommendedSource,
            isStillSearching = !lyricsState.completed,
            onSelect = { srcId ->
                onSelectSource(srcId)
                showVersionPicker = false
            },
            onRefreshAll = {
                onRetry()
            },
            onDismiss = { showVersionPicker = false },
        )
    }
}

/**
 * Per-song Lyrics Versions picker modal (moved from Row 3 chips into the "Sources" pill).
 * Sorted SYLLABLE -> WORD -> LINE -> PLAIN, letting the user switch away from the recommended version anytime.
 */
@Composable
private fun LyricsVersionsDialog(
    alternatives: Map<LyricsSourceId, LyricsResult>,
    activeSource: LyricsSourceId?,
    recommendedSource: LyricsSourceId?,
    isStillSearching: Boolean,
    onSelect: (LyricsSourceId) -> Unit,
    onRefreshAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(LocalMonoPalette.current.dialogFillBrush)
                .liquidGlassGlint(topLeftAlpha = 0.28f, bottomRightAlpha = 0.12f)
                .border(1.dp, LocalMonoPalette.current.cardRimBrush, RoundedCornerShape(28.dp)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Lyrics versions",
                    color = LocalMonoPalette.current.fg,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Choose another version for this song if you don't like the recommended one. Syllable lyrics are prioritized first.",
                    color = LocalMonoPalette.current.fg.copy(alpha = 0.78f),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                )
            }

            HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.1f))

            if (alternatives.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isStillSearching) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = LocalMonoPalette.current.fg, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Searching sources...", color = LocalMonoPalette.current.fg.copy(alpha = 0.85f), fontSize = 13.5.sp)
                        }
                    } else {
                        Text("No alternate versions found.", color = LocalMonoPalette.current.fg.copy(alpha = 0.7f), fontSize = 13.5.sp)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                ) {
                    items(alternatives.entries.toList(), key = { it.key.id }) { (srcId, altRes) ->
                        val isActive = srcId == activeSource
                        val isRecommended = srcId == recommendedSource
                        val timingBadge = when (altRes.timingType) {
                            LyricTimingType.SYLLABLE -> "SYLLABLE"
                            LyricTimingType.WORD -> "WORD"
                            LyricTimingType.LINE -> "LINE"
                            LyricTimingType.PLAIN -> "PLAIN"
                        }
                        val timingColor = when (altRes.timingType) {
                            LyricTimingType.SYLLABLE -> LocalMonoPalette.current.fg
                            LyricTimingType.WORD -> LocalMonoPalette.current.fgSecondary
                            LyricTimingType.LINE -> LocalMonoPalette.current.fg.copy(alpha = 0.78f)
                            LyricTimingType.PLAIN -> LocalMonoPalette.current.fg.copy(alpha = 0.5f)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isActive) LocalMonoPalette.current.fg.copy(alpha = 0.09f) else Color.Transparent)
                                .clickable { onSelect(srcId) }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = srcId.displayName,
                                        color = LocalMonoPalette.current.fg,
                                        fontSize = 15.5.sp,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(timingColor.copy(alpha = 0.18f))
                                            .border(0.7.dp, timingColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = timingBadge,
                                            color = timingColor,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    if (isRecommended) {
                                        Text(
                                            text = "Recommended",
                                            color = LocalMonoPalette.current.fg,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${altRes.lines.size} lines · ${srcId.subtitle}",
                                    color = LocalMonoPalette.current.fg.copy(alpha = 0.56f),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                )
                            }
                            if (isActive) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = LocalMonoPalette.current.fg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.08f))
                    }
                }
            }

            if (isStillSearching && alternatives.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(color = LocalMonoPalette.current.fg, strokeWidth = 1.6.dp, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Checking more sources for syllable lyrics...", color = LocalMonoPalette.current.fg.copy(alpha = 0.65f), fontSize = 11.5.sp)
                }
            }

            HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.12f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            onRefreshAll()
                        }
                        .padding(vertical = 15.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Refresh, null, tint = LocalMonoPalette.current.fg.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Recheck all", color = LocalMonoPalette.current.fg, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onDismiss() }
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Done", color = LocalMonoPalette.current.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Three left-aligned circular instrumental break dots matching the user's screen recording:
 * - Start translucent white (~34% alpha)
 * - Fill sequentially left -> right across the duration of the instrumental gap (dot 1, then dot 2, then dot 3)
 * - Subtle breathing scale on the currently filling dot before smoothly scrolling up as vocals return
 */
@Composable
private fun InstrumentalDotsRow(
    progress: Float,
    isActive: Boolean,
    forceWhite: Boolean = false,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val dotColorBase = if (forceWhite) Color.White else LocalMonoPalette.current.fg
    Row(
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until 3) {
            val segStart = i / 3f
            val segEnd = (i + 1) / 3f
            val dotFill = ((clamped - segStart) / (segEnd - segStart)).coerceIn(0f, 1f)
            val isFillingNow = isActive && clamped >= segStart && clamped < segEnd
            val dotAlpha = 0.34f + (0.66f * dotFill)
            val targetScale = if (isFillingNow) 1.12f else 1.0f
            val dotScale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = spring(stiffness = 220f, dampingRatio = 0.72f),
                label = "dot_scale_$i",
            )
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(dotColorBase.copy(alpha = dotAlpha)),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyllableKaraokeLine(
    line: LyricLine,
    positionMs: Long,
    fontSizeSp: Float = if (line.isBackground) 18f else 25f,
    lineHeightSp: Float = if (line.isBackground) 24f else 31f,
    centered: Boolean = false,
    forceWhite: Boolean = false,
) {
    // Group syllables belonging to the same word together so FlowRow never wraps mid-word
    val wordGroups = remember(line.words) {
        val groups = mutableListOf<List<com.shazam.clone.model.LyricWord>>()
        var current = mutableListOf<com.shazam.clone.model.LyricWord>()
        for (w in line.words) {
            current.add(w)
            if (w.text.endsWith(" ")) {
                groups.add(current)
                current = mutableListOf()
            }
        }
        if (current.isNotEmpty()) groups.add(current)
        groups
    }

    val fontSize = fontSizeSp.sp
    val lineHeight = lineHeightSp.sp
    val fontStyle = if (line.isBackground) FontStyle.Italic else FontStyle.Normal
    val filled = if (forceWhite) Color.White else LocalMonoPalette.current.fg
    val unfilled = filled.copy(alpha = 0.36f)

    FlowRow(
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
    ) {
        wordGroups.forEach { syllables ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                syllables.forEach { w ->
                    val dur = (w.endMs - w.startMs).coerceAtLeast(60L).toFloat()
                    val progress = ((positionMs - w.startMs) / dur).coerceIn(0f, 1f)
                    val isSinging = positionMs in w.startMs..w.endMs
                    val isDone = positionMs > w.endMs

                    val liftY by animateFloatAsState(
                        targetValue = if (isSinging) (if (forceWhite) -3.5f else -3.0f) else 0f,
                        animationSpec = spring(stiffness = 400f, dampingRatio = 0.76f),
                        label = "syl_lift",
                    )
                    val wordScale by animateFloatAsState(
                        targetValue = if (isSinging) 1.035f else 1f,
                        animationSpec = spring(stiffness = 400f, dampingRatio = 0.76f),
                        label = "syl_scale",
                    )

                    val mod = Modifier.graphicsLayer {
                        translationY = liftY
                        scaleX = wordScale
                        scaleY = wordScale
                    }

                    if (isSinging) {
                        val stop = progress.coerceIn(0.01f, 0.96f)
                        val featherEnd = (stop + 0.12f).coerceAtMost(1f)
                        val brush = Brush.horizontalGradient(
                            0.0f to filled,
                            stop to filled,
                            featherEnd to unfilled,
                            1.0f to unfilled,
                        )
                        Text(
                            text = w.text,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Bold,
                            fontStyle = fontStyle,
                            lineHeight = lineHeight,
                            style = androidx.compose.ui.text.TextStyle(brush = brush),
                            modifier = mod,
                        )
                    } else {
                        Text(
                            text = w.text,
                            color = if (isDone) filled else unfilled,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Bold,
                            fontStyle = fontStyle,
                            lineHeight = lineHeight,
                            modifier = mod,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubSyllableKaraokeLine(
    line: LyricLine,
    positionMs: Long,
    centered: Boolean = false,
    forceWhite: Boolean = false,
) {
    val wordGroups = remember(line.words) {
        val groups = mutableListOf<List<com.shazam.clone.model.LyricWord>>()
        var current = mutableListOf<com.shazam.clone.model.LyricWord>()
        for (w in line.words) {
            current.add(w)
            if (w.text.endsWith(" ")) {
                groups.add(current)
                current = mutableListOf()
            }
        }
        if (current.isNotEmpty()) groups.add(current)
        groups
    }

    val base = if (forceWhite) Color.White else LocalMonoPalette.current.fg
    val activeCol = base.copy(alpha = 0.94f)
    val dimCol = base.copy(alpha = 0.36f)

    FlowRow(
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(1.dp),
        modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
    ) {
        wordGroups.forEach { syllables ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                syllables.forEach { w ->
                    val dur = (w.endMs - w.startMs).coerceAtLeast(60L).toFloat()
                    val progress = ((positionMs - w.startMs) / dur).coerceIn(0f, 1f)
                    val isSinging = positionMs in w.startMs..w.endMs
                    val isDone = positionMs > w.endMs

                    if (isSinging) {
                        val stop = progress.coerceIn(0.01f, 0.96f)
                        val featherEnd = (stop + 0.12f).coerceAtMost(1f)
                        val brush = Brush.horizontalGradient(
                            0.0f to activeCol,
                            stop to activeCol,
                            featherEnd to dimCol,
                            1.0f to dimCol,
                        )
                        Text(
                            text = w.text,
                            fontSize = 14.5.sp,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 19.sp,
                            style = androidx.compose.ui.text.TextStyle(brush = brush),
                        )
                    } else {
                        Text(
                            text = w.text,
                            color = if (isDone) activeCol else dimCol,
                            fontSize = 14.5.sp,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 19.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}
