package com.shazam.clone.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.shazam.clone.model.LyricsSourceConfig
import com.shazam.clone.ui.theme.LocalMonoPalette
import kotlin.math.roundToInt

/**
 * Exact visual & functional replica of the "Lyrics sources" dialog from the user's screenshots:
 * - Drag-to-reorder `=` handles
 * - All 11 free sources with exact descriptions and checkmarks
 * - "Prioritize syllable lyrics" toggle
 * - "Reset to default" and "Done" actions
 */
@Composable
fun LyricsSourcesDialog(
    initialSources: List<LyricsSourceConfig>,
    initialPrioritizeSyllable: Boolean,
    onDismiss: () -> Unit,
    onSave: (sources: List<LyricsSourceConfig>, prioritizeSyllable: Boolean) -> Unit,
) {
    var sources by remember(initialSources) { mutableStateOf(initialSources) }
    var prioritizeSyllable by remember(initialPrioritizeSyllable) { mutableStateOf(initialPrioritizeSyllable) }

    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val rowHeightDp = 70.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeightDp.toPx() }

    Dialog(
        onDismissRequest = {
            onSave(sources, prioritizeSyllable)
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val mono = LocalMonoPalette.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(mono.dialogFillBrush)
                .liquidGlassGlint(topLeftAlpha = 0.28f, bottomRightAlpha = 0.12f)
                .border(
                    width = 1.dp,
                    brush = mono.cardRimBrush,
                    shape = RoundedCornerShape(28.dp),
                ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Lyrics sources",
                        color = LocalMonoPalette.current.fg,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Sources are tried in this order. Drag to reorder them. The first source with lyrics wins unless syllable lyrics are prioritized.",
                        color = LocalMonoPalette.current.fg.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }

                HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.10f), thickness = 0.8.dp)

                // Reorderable list of all 11 lyrics sources
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 410.dp),
                ) {
                    itemsIndexed(
                        items = sources,
                        key = { _, item -> item.source.id },
                    ) { index, item ->
                        val isDragging = draggingIndex == index
                        val elevation by animateDpAsState(if (isDragging) 10.dp else 0.dp, label = "drag_elev")
                        val offsetY = if (isDragging) dragOffsetY.roundToInt() else 0

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 10f else 0f)
                                .offset { IntOffset(0, offsetY) }
                                .shadow(elevation)
                                .background(
                                    if (isDragging) LocalMonoPalette.current.fg.copy(alpha = 0.1f) else Color.Transparent
                                )
                                .clickable {
                                    sources = sources.toMutableList().apply {
                                        this[index] = item.copy(enabled = !item.enabled)
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = rowHeightDp)
                                    .padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // `=` drag handle (matching screenshot!)
                                Box(
                                    modifier = Modifier
                                        .size(width = 34.dp, height = 40.dp)
                                        .pointerInput(item.source.id) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    draggingIndex = sources.indexOfFirst { it.source == item.source }
                                                    dragOffsetY = 0f
                                                },
                                                onDragEnd = {
                                                    draggingIndex = null
                                                    dragOffsetY = 0f
                                                },
                                                onDragCancel = {
                                                    draggingIndex = null
                                                    dragOffsetY = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetY += dragAmount.y
                                                    val current = draggingIndex ?: return@detectDragGestures
                                                    if (dragOffsetY > rowHeightPx * 0.65f && current < sources.lastIndex) {
                                                        val mutable = sources.toMutableList()
                                                        val moved = mutable.removeAt(current)
                                                        mutable.add(current + 1, moved)
                                                        sources = mutable
                                                        draggingIndex = current + 1
                                                        dragOffsetY -= rowHeightPx
                                                    } else if (dragOffsetY < -rowHeightPx * 0.65f && current > 0) {
                                                        val mutable = sources.toMutableList()
                                                        val moved = mutable.removeAt(current)
                                                        mutable.add(current - 1, moved)
                                                        sources = mutable
                                                        draggingIndex = current - 1
                                                        dragOffsetY += rowHeightPx
                                                    }
                                                },
                                            )
                                        },
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Box(
                                            Modifier
                                                .width(16.dp)
                                                .height(1.8.dp)
                                                .background(LocalMonoPalette.current.fg.copy(alpha = 0.55f), RoundedCornerShape(1.dp))
                                        )
                                        Box(
                                            Modifier
                                                .width(16.dp)
                                                .height(1.8.dp)
                                                .background(LocalMonoPalette.current.fg.copy(alpha = 0.55f), RoundedCornerShape(1.dp))
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                ) {
                                    Text(
                                        text = item.source.displayName,
                                        color = if (item.enabled) LocalMonoPalette.current.fg else LocalMonoPalette.current.fg.copy(alpha = 0.45f),
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = item.source.subtitle,
                                        color = if (item.enabled) LocalMonoPalette.current.fg.copy(alpha = 0.62f) else LocalMonoPalette.current.fg.copy(alpha = 0.32f),
                                        fontSize = 12.5.sp,
                                        lineHeight = 16.sp,
                                    )
                                }

                                if (item.enabled) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Enabled",
                                        tint = LocalMonoPalette.current.fg,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Spacer(Modifier.size(20.dp))
                                }
                            }
                            if (index < sources.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 18.dp),
                                    color = LocalMonoPalette.current.fg.copy(alpha = 0.08f),
                                    thickness = 0.7.dp,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.14f), thickness = 0.8.dp)

                // Prioritize syllable lyrics row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { prioritizeSyllable = !prioritizeSyllable }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Prioritize syllable lyrics",
                            color = LocalMonoPalette.current.fg,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Keep searching past a line-synced match for word-by-word lyrics",
                            color = LocalMonoPalette.current.fg.copy(alpha = 0.62f),
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    if (prioritizeSyllable) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Prioritized",
                            tint = LocalMonoPalette.current.fg,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Spacer(Modifier.size(20.dp))
                    }
                }

                HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.12f), thickness = 0.8.dp)

                // Reset to default
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            sources = LyricsSourceConfig.defaults()
                            prioritizeSyllable = true
                        }
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Reset to default",
                        color = LocalMonoPalette.current.fg,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.12f), thickness = 0.8.dp)

                // Done
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSave(sources, prioritizeSyllable)
                            onDismiss()
                        }
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Done",
                        color = LocalMonoPalette.current.fg,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
