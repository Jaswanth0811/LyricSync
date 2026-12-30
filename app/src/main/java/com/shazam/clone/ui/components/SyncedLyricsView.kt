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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
 * Synced lyrics view inspired by the user's screen recording reference:
 * - Pure crisp white left-to-right syllable sweep
 * - Unified typography with distance-based alpha fade and soft depth blur (Android 12+)
 * - 3 left-aligned instrumental countdown dots (`•••`) that ONLY appear during active >= 4s breaks
 *   and disappear smoothly once vocals resume
 * - Row 1: Timing · Source pill (left) • Sources version-picker pill (right)
 * - Row 2: Play/Pause time • Romanize • Translate · LANG • − 0.0s +
 * - Floating emerald Re-sync pill at bottom-right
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
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val listState = rememberLazyListState()
    var showVersionPicker by remember { mutableStateOf(false) }

    val result = lyricsState.winner
    val posMs = (effectivePositionMs + offsetMs).coerceAtLeast(0L)

    // Map >= 4s instrumental gaps to the index of the next main lyric line that ends the gap.
    val breaksBeforeLine = remember(result) {
        if (result == null || !result.timingType.isSynced) return@remember emptyMap<Int, InstrumentalGap>()
        val map = mutableMapOf<Int, InstrumentalGap>()
        val lines = result.lines
        if (lines.isNotEmpty() && lines.first().startMs >= INSTRUMENTAL_GAP_MS) {
            map[0] = InstrumentalGap(startMs = 0L, endMs = lines.first().startMs)
        }
        lines.forEachIndexed { idx, line ->
            if (!line.isBackground && idx < lines.lastIndex) {
                val nextMainIdx = ((idx + 1)..lines.lastIndex).firstOrNull { !lines[it].isBackground }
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
        // While inside a break right before line `idx`, scroll focus smoothly toward that upcoming line
        val activeBreakLineIdx = breaksBeforeLine.entries.firstOrNull { (_, gap) ->
            posMs >= gap.startMs && posMs < gap.endMs
        }?.key
        activeBreakLineIdx ?: lines.indexOfLast { it.startMs <= posMs }.coerceIn(0, lines.lastIndex)
    } else {
        -1
    }

    LaunchedEffect(activeLineIndex, isClockRunning, isLiveSynced) {
        if (activeLineIndex >= 0 && (isClockRunning || isLiveSynced)) {
            runCatching {
                listState.animateScrollToItem(
                    index = (activeLineIndex - 1).coerceAtLeast(0),
                    scrollOffset = if (activeLineIndex > 0) 24 else 0,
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
                        .background(LocalMonoPalette.current.activePillFillBrush)
                        .border(0.9.dp, LocalMonoPalette.current.cardRimBrush, RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (isResyncing) {
                        CircularProgressIndicator(color = LocalMonoPalette.current.activePillFg, strokeWidth = 1.8.dp, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = resyncStatusMessage ?: "Listening to recheck song position...",
                        color = LocalMonoPalette.current.activePillFg,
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
                    // Row 1: Timing · source pill (left) | Sources version picker (right)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (result != null) {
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
                        } else if (!lyricsState.completed) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = LocalMonoPalette.current.fg, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("Trying ${lyricsState.tryingSource?.displayName ?: "sources"}...", color = LocalMonoPalette.current.fg.copy(alpha = 0.85f), fontSize = 12.sp)
                            }
                        } else {
                            Text("No lyrics found", color = LocalMonoPalette.current.fg.copy(alpha = 0.78f), fontSize = 12.5.sp)
                        }

                        // Opens per-song lyrics version picker (NOT the global Settings enable/disable modal)
                        GlassPillButton(
                            onClick = { showVersionPicker = true },
                        ) {
                            Icon(Icons.Rounded.Tune, "Sources", tint = LocalMonoPalette.current.fg, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            val countSuffix = if (lyricsState.alternatives.size > 1) " (${lyricsState.alternatives.size})" else ""
                            Text("Sources$countSuffix", color = LocalMonoPalette.current.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Row 2: ⏸ time | Romanize | Translate · EN | − 0.0s +
                    if (result != null) {
                        val langLabel = LanguageOption.byCode(translationLangCode).label.take(2).uppercase()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (result.timingType.isSynced) {
                                GlassPillButton(onClick = onToggleClock) {
                                    Icon(
                                        if (isClockRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = LocalMonoPalette.current.fg,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(formatTime(posMs), color = LocalMonoPalette.current.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            val rmContentColor by animateColorAsState(
                                targetValue = if (showRomanization) LocalMonoPalette.current.activePillFg else LocalMonoPalette.current.fg,
                                animationSpec = tween(180),
                                label = "rm_pill_fg",
                            )
                            GlassPillButton(
                                active = showRomanization,
                                onClick = onToggleRomanization,
                            ) {
                                Icon(Icons.Rounded.Translate, "Romanize", tint = rmContentColor, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Romanize", color = rmContentColor, fontSize = 12.sp, fontWeight = if (showRomanization) FontWeight.Bold else FontWeight.SemiBold)
                            }

                            val trContentColor by animateColorAsState(
                                targetValue = if (showTranslation) LocalMonoPalette.current.activePillFg else LocalMonoPalette.current.fg,
                                animationSpec = tween(180),
                                label = "tr_pill_fg",
                            )
                            GlassPillButton(
                                active = showTranslation,
                                onClick = onToggleTranslation,
                            ) {
                                Icon(Icons.Rounded.GTranslate, "Translate", tint = trContentColor, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Translate · $langLabel", color = trContentColor, fontSize = 12.sp, fontWeight = if (showTranslation) FontWeight.Bold else FontWeight.SemiBold)
                            }

                            if (isTransforming) {
                                CircularProgressIndicator(color = LocalMonoPalette.current.fg, strokeWidth = 1.8.dp, modifier = Modifier.size(14.dp))
                            }

                            if (result.timingType.isSynced) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(LocalMonoPalette.current.cardFillBrush)
                                        .liquidGlassGlint(topLeftAlpha = 0.35f, bottomRightAlpha = 0.12f)
                                        .border(0.9.dp, LocalMonoPalette.current.softRimBrush, RoundedCornerShape(50))
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier.size(26.dp).clip(CircleShape).clickable { onOffsetChange(offsetMs - 500L) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.Remove, "Delay", tint = LocalMonoPalette.current.fg, modifier = Modifier.size(14.dp))
                                    }
                                    Text(
                                        text = "${if (offsetMs > 0) "+" else ""}${"%.1f".format(offsetMs / 1000f)}s",
                                        color = LocalMonoPalette.current.fg,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp),
                                    )
                                    Box(
                                        modifier = Modifier.size(26.dp).clip(CircleShape).clickable { onOffsetChange(offsetMs + 500L) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.Add, "Advance", tint = LocalMonoPalette.current.fg, modifier = Modifier.size(14.dp))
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

        // Apple Music / Shazam style synced lyrics list with instrumental countdown dots
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = if (isFullScreen) 28.dp else 14.dp,
                bottom = 160.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(if (result.timingType == LyricTimingType.PLAIN) 13.dp else 18.dp),
        ) {
            itemsIndexed(lines) { origIdx, line ->
                val gapBefore = breaksBeforeLine[origIdx]
                val isBreakActive = result.timingType.isSynced &&
                    gapBefore != null &&
                    posMs >= gapBefore.startMs &&
                    posMs < gapBefore.endMs
                val isAnyBreakActive = result.timingType.isSynced &&
                    breaksBeforeLine.values.any { posMs >= it.startMs && posMs < it.endMs }
                val isCurrent = result.timingType.isSynced && origIdx == activeLineIndex && !isAnyBreakActive
                val isPast = result.timingType.isSynced && (
                    origIdx < activeLineIndex || (isAnyBreakActive && origIdx < activeLineIndex)
                )
                val distance = if (activeLineIndex >= 0) kotlin.math.abs(origIdx - activeLineIndex) else 0

                val targetAlpha = when {
                    result.timingType == LyricTimingType.PLAIN -> 0.94f
                    isCurrent -> 1f
                    isBreakActive -> 0.48f
                    isPast -> 0.34f
                    distance == 1 -> 0.54f
                    distance == 2 -> 0.40f
                    distance == 3 -> 0.28f
                    else -> 0.18f
                }
                val blurDp = if (result.timingType.isSynced && !isCurrent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    when {
                        isPast -> 1.4.dp
                        distance == 1 -> 0.6.dp
                        distance == 2 -> 1.3.dp
                        distance == 3 -> 2.1.dp
                        else -> 2.9.dp
                    }
                } else {
                    0.dp
                }

                val smoothAlpha by animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = tween(280),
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

                val scale by animateFloatAsState(
                    targetValue = when {
                        result.timingType == LyricTimingType.PLAIN -> 1f
                        isCurrent -> 1.02f
                        else -> 0.99f
                    },
                    animationSpec = spring(stiffness = 280f, dampingRatio = 0.8f),
                    label = "lyric_scale",
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    // 3 instrumental break dots appear ONLY while music break is actively playing and disappear after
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
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                InstrumentalDotsRow(
                                    progress = gapProg,
                                    isActive = true,
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier)
                            .alpha(smoothAlpha)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = result.timingType.isSynced) { onLineSeek(line.startMs) }
                            .padding(vertical = 1.dp),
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
                            SyllableKaraokeLine(line = mainLine, positionMs = posMs)
                        } else {
                            val color by animateColorAsState(
                                targetValue = when {
                                    result.timingType == LyricTimingType.PLAIN -> LocalMonoPalette.current.fg.copy(alpha = 0.95f)
                                    isCurrent -> LocalMonoPalette.current.fg
                                    else -> LocalMonoPalette.current.fg.copy(alpha = 0.95f)
                                },
                                animationSpec = tween(220),
                                label = "lyric_color",
                            )
                            Text(
                                text = mainLine.text,
                                color = color,
                                fontSize = when {
                                    line.isBackground -> 18.sp
                                    result.timingType == LyricTimingType.PLAIN -> 19.sp
                                    else -> 25.sp
                                },
                                fontWeight = FontWeight.Bold,
                                fontStyle = if (line.isBackground) FontStyle.Italic else FontStyle.Normal,
                                lineHeight = 31.sp,
                            )
                        }

                        if (useRomanizedAsMain) {
                            Spacer(Modifier.height(3.dp))
                            if (isCurrent && result.timingType.isWordLevel && line.words.isNotEmpty()) {
                                SubSyllableKaraokeLine(
                                    line = line,
                                    positionMs = posMs,
                                )
                            } else {
                                Text(
                                    text = line.text,
                                    color = LocalMonoPalette.current.fg.copy(alpha = if (isCurrent) 0.92f else 0.7f),
                                    fontSize = if (isCurrent) 14.sp else 12.5.sp,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 19.sp,
                                )
                            }
                        }

                        if (!trLine.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = trLine,
                                color = LocalMonoPalette.current.fg.copy(alpha = if (isCurrent) 0.88f else 0.7f),
                                fontSize = if (isCurrent) 14.sp else 12.5.sp,
                                fontWeight = FontWeight.Normal,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(22.dp))
                val attr = result.attribution
                if (attr != null) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = attr.label,
                            color = LocalMonoPalette.current.fg.copy(alpha = 0.65f),
                            fontSize = 12.sp,
                            textDecoration = if (attr.url != null) TextDecoration.Underline else TextDecoration.None,
                            modifier = Modifier.clickable(enabled = attr.url != null) {
                                attr.url?.let { runCatching { uriHandler.openUri(it) } }
                            },
                        )
                        if (!attr.submitterName.isNullOrBlank()) {
                            Text(" · submitted by ", color = LocalMonoPalette.current.fg.copy(alpha = 0.5f), fontSize = 12.sp)
                            Text(
                                text = attr.submitterName,
                                color = LocalMonoPalette.current.fgSecondary,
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
                    Text("Checking ${lyricsState.tryingSource.displayName} for syllable timing...", color = LocalMonoPalette.current.fgSecondary, fontSize = 11.5.sp)
                }
            }
        }
        }

        // Floating bottom-right controls: Full-screen toggle ABOVE the emerald Re-sync pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassCircleButton(
                icon = if (isFullScreen) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                contentDescription = if (isFullScreen) "Exit full screen lyrics" else "Full screen lyrics",
                onClick = onToggleFullScreen,
                size = 44.dp,
                tint = LocalMonoPalette.current.fg,
            )

            Box(
                modifier = Modifier
                    .shadow(14.dp, RoundedCornerShape(50), ambientColor = Color(0xFF000000), spotColor = Color(0xFF000000)),
            ) {
                GlassPillButton(
                    active = true,
                    rimOverride = Brush.linearGradient(listOf(Color(0x88FFFFFF), Color(0x33FFFFFF), Color(0x66FFFFFF))),
                    onClick = { if (!isResyncing) onResyncLive() },
                ) {
                    Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isResyncing) {
                                CircularProgressIndicator(color = LocalMonoPalette.current.activePillFg, strokeWidth = 1.8.dp, modifier = Modifier.size(14.dp))
                            } else {
                                Icon(Icons.Rounded.Sync, "Re-sync", tint = LocalMonoPalette.current.activePillFg, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isResyncing) "Syncing..." else "Re-sync",
                                color = LocalMonoPalette.current.activePillFg,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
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
) {
    val clamped = progress.coerceIn(0f, 1f)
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
                    .background(LocalMonoPalette.current.fg.copy(alpha = dotAlpha)),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyllableKaraokeLine(
    line: LyricLine,
    positionMs: Long,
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

    val fontSize = if (line.isBackground) 18.sp else 25.sp
    val fontStyle = if (line.isBackground) FontStyle.Italic else FontStyle.Normal
    val unfilled = LocalMonoPalette.current.fg.copy(alpha = 0.38f)

    FlowRow(
        horizontalArrangement = Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        wordGroups.forEach { syllables ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                syllables.forEach { w ->
                    val dur = (w.endMs - w.startMs).coerceAtLeast(60L).toFloat()
                    val progress = ((positionMs - w.startMs) / dur).coerceIn(0f, 1f)
                    val isSinging = positionMs in w.startMs..w.endMs
                    val isDone = positionMs > w.endMs

                    val liftY by animateFloatAsState(
                        targetValue = if (isSinging) -3.0f else 0f,
                        animationSpec = spring(stiffness = 400f, dampingRatio = 0.76f),
                        label = "syl_lift",
                    )
                    val wordScale by animateFloatAsState(
                        targetValue = if (isSinging) 1.03f else 1f,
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
                        val featherEnd = (stop + 0.10f).coerceAtMost(1f)
                        val brush = Brush.horizontalGradient(
                            0.0f to LocalMonoPalette.current.fg,
                            stop to LocalMonoPalette.current.fg,
                            featherEnd to unfilled,
                            1.0f to unfilled,
                        )
                        Text(
                            text = w.text,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Bold,
                            fontStyle = fontStyle,
                            lineHeight = 31.sp,
                            style = androidx.compose.ui.text.TextStyle(brush = brush),
                            modifier = mod,
                        )
                    } else {
                        Text(
                            text = w.text,
                            color = if (isDone) LocalMonoPalette.current.fg else unfilled,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Bold,
                            fontStyle = fontStyle,
                            lineHeight = 31.sp,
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

    val activeCol = LocalMonoPalette.current.fg.copy(alpha = 0.95f)
    val dimCol = LocalMonoPalette.current.fg.copy(alpha = 0.36f)

    FlowRow(
        horizontalArrangement = Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(1.dp),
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
                            fontSize = 14.sp,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 19.sp,
                            style = androidx.compose.ui.text.TextStyle(brush = brush),
                        )
                    } else {
                        Text(
                            text = w.text,
                            color = if (isDone) activeCol else dimCol,
                            fontSize = 14.sp,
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
