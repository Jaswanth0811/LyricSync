package com.shazam.clone.ui.screens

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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shazam.clone.model.TrackItem
import com.shazam.clone.ui.AppScreen
import com.shazam.clone.ui.components.AmbientGlassBackground
import com.shazam.clone.ui.components.GlassCard
import com.shazam.clone.ui.components.GlassCircleButton
import com.shazam.clone.ui.components.GlassFloatingDock
import com.shazam.clone.ui.theme.LocalMonoPalette

private data class ArtistSummary(
    val name: String,
    val artworkUrl: String,
    val trackCount: Int,
    val latestTitle: String,
    val isFollowed: Boolean,
)

@Composable
fun ArtistsScreen(
    history: List<TrackItem>,
    followedArtists: Set<String>,
    onNavigate: (AppScreen) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenArtist: (artistName: String, artworkHint: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mono = LocalMonoPalette.current
    var filterQuery by remember { mutableStateOf("") }

    val artists = remember(history, followedArtists) {
        val grouped = linkedMapOf<String, MutableList<TrackItem>>()
        history.forEach { track ->
            val primary = track.artist
                .substringBefore(" feat.")
                .substringBefore(" ft.")
                .substringBefore(" & ")
                .substringBefore(",")
                .trim()
                .ifBlank { track.artist.trim() }
            if (primary.isNotBlank()) {
                val key = primary.lowercase()
                grouped.getOrPut(key) { mutableListOf() }.add(track)
            }
        }
        grouped.values.map { tracks ->
            val first = tracks.first()
            val cleanName = first.artist
                .substringBefore(" feat.")
                .substringBefore(" ft.")
                .substringBefore(" & ")
                .substringBefore(",")
                .trim()
                .ifBlank { first.artist.trim() }
            ArtistSummary(
                name = cleanName,
                artworkUrl = tracks.firstOrNull { it.highResArtworkUrl.isNotBlank() }?.highResArtworkUrl.orEmpty(),
                trackCount = tracks.size,
                latestTitle = first.title,
                isFollowed = cleanName.lowercase() in followedArtists,
            )
        }.sortedWith(
            compareByDescending<ArtistSummary> { it.isFollowed }
                .thenByDescending { it.trackCount }
                .thenBy { it.name.lowercase() }
        )
    }

    val filtered = remember(artists, filterQuery) {
        if (filterQuery.isBlank()) artists
        else artists.filter {
            it.name.contains(filterQuery, ignoreCase = true) ||
                it.latestTitle.contains(filterQuery, ignoreCase = true)
        }
    }

    AmbientGlassBackground(
        modifier = modifier,
        intensity = 0.85f,
        floatingOverlay = { dockHazeState ->
            GlassFloatingDock(
                currentScreen = AppScreen.ARTISTS,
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
                    Text(
                        text = "Artists",
                        color = mono.fg,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                    )
                    GlassCircleButton(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        onClick = onOpenSettings,
                        size = 40.dp,
                    )
                }

                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "Your Artists",
                                color = mono.fg,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${artists.size} artist${if (artists.size == 1) "" else "s"} from discovered songs",
                                color = mono.fgSecondary,
                                fontSize = 13.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(mono.accentBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.People,
                                contentDescription = null,
                                tint = mono.accentFg,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                if (artists.isNotEmpty()) {
                    OutlinedTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = { Text("Filter artists", color = mono.fgMuted, fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = mono.fgMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = mono.fieldFocusedBg,
                            unfocusedContainerColor = mono.fieldBg,
                            focusedBorderColor = mono.fieldFocusedBorder,
                            unfocusedBorderColor = mono.fieldBorder,
                            focusedTextColor = mono.fg,
                            unfocusedTextColor = mono.fg,
                            cursorColor = mono.fg,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 32.dp, end = 32.dp, bottom = 100.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.People,
                                contentDescription = null,
                                tint = mono.fgMuted,
                                modifier = Modifier.size(54.dp),
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = if (artists.isEmpty()) "No artists yet" else "No matching artists",
                                color = mono.fg,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (artists.isEmpty()) {
                                    "Recognize songs to build your Liquid Glass artists shelf with bios, members, and links."
                                } else {
                                    "Try another artist name."
                                },
                                color = mono.fgSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 118.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.name.lowercase() }) { artist ->
                            GlassCard(
                                shape = RoundedCornerShape(20.dp),
                                onClick = { onOpenArtist(artist.name, artist.artworkUrl) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(mono.fg.copy(alpha = 0.08f))
                                            .border(0.9.dp, mono.cardRimBrush, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (artist.artworkUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = artist.artworkUrl,
                                                contentDescription = artist.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = mono.fgMuted,
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = artist.name,
                                            color = mono.fg,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${artist.trackCount} song${if (artist.trackCount == 1) "" else "s"} · ${artist.latestTitle}",
                                            color = mono.fgSecondary,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(mono.fg.copy(alpha = 0.08f))
                                            .clickable { onOpenArtist(artist.name, artist.artworkUrl) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "Open artist profile",
                                            tint = mono.fgSecondary,
                                            modifier = Modifier.size(20.dp),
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
