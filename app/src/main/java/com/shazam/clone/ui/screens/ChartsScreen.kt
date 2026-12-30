package com.shazam.clone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shazam.clone.model.ChartRegion
import com.shazam.clone.model.TrackItem
import com.shazam.clone.ui.AppScreen
import com.shazam.clone.ui.components.AmbientGlassBackground
import com.shazam.clone.ui.components.GlassCard
import com.shazam.clone.ui.components.GlassCircleButton
import com.shazam.clone.ui.components.GlassFloatingDock
import com.shazam.clone.ui.components.GlassPillButton
import com.shazam.clone.ui.theme.LocalMonoPalette

@Composable
fun ChartsScreen(
    charts: List<TrackItem>,
    isLoading: Boolean,
    selectedCountryCode: String,
    onSelectRegion: (String) -> Unit,
    onRefresh: () -> Unit,
    onNavigate: (AppScreen) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenTrack: (TrackItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mono = LocalMonoPalette.current
    AmbientGlassBackground(
        modifier = modifier,
        intensity = 0.9f,
        floatingOverlay = { dockHazeState ->
            GlassFloatingDock(
                currentScreen = AppScreen.CHARTS,
                onNavigate = onNavigate,
                onOpenSearch = onOpenSearch,
                hazeState = dockHazeState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Top Charts", color = mono.fg, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                    GlassCircleButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                        onClick = onRefresh,
                        size = 40.dp,
                    )
                }

                // Monochrome glass region selector pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChartRegion.all.forEach { region ->
                        val selected = region.code == selectedCountryCode
                        GlassPillButton(
                            active = selected,
                            onClick = { onSelectRegion(region.code) },
                        ) {
                            Text(
                                text = "${region.flag} ${region.label}",
                                color = if (selected) mono.activePillFg else mono.fg,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }

                if (isLoading && charts.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(bottom = 90.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = mono.fg)
                    }
                } else if (charts.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(bottom = 90.dp), contentAlignment = Alignment.Center) {
                        Text("Could not load charts. Tap refresh.", color = mono.fgSecondary)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            val top = charts.first()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(RoundedCornerShape(26.dp))
                                    .border(0.95.dp, mono.cardRimBrush, RoundedCornerShape(26.dp))
                                    .clickable { onOpenTrack(top) },
                            ) {
                                AsyncImage(
                                    model = top.highResArtworkUrl,
                                    contentDescription = top.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Black.copy(alpha = 0.08f), Color(0xE0000000))
                                            )
                                        ),
                                )
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(18.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color.White)
                                            .padding(horizontal = 10.dp, vertical = 3.dp),
                                    ) {
                                        Text("#1 TOP SONG", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = top.title,
                                        color = Color.White,
                                        fontSize = 23.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = top.artist,
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(18.dp)
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(26.dp))
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }

                        itemsIndexed(charts.drop(1)) { idx, track ->
                            GlassCard(
                                shape = RoundedCornerShape(16.dp),
                                onClick = { onOpenTrack(track) },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${idx + 2}",
                                        color = mono.fgMuted,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(28.dp),
                                    )
                                    AsyncImage(
                                        model = track.highResArtworkUrl,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(mono.fg.copy(alpha = 0.08f)),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            color = mono.fg,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = track.artist,
                                            color = mono.fgSecondary,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (track.genre.isNotBlank()) {
                                        Text(
                                            text = track.genre,
                                            color = mono.fgMuted,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(start = 6.dp),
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
