package com.shazam.clone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shazam.clone.ui.theme.LocalMonoPalette
import com.shazam.clone.model.SongInfoData
import com.shazam.clone.model.TrackItem
import java.net.URLEncoder

/**
 * Clean frosted Liquid Glass INFO tab:
 * 1. `Artist` card AT THE TOP (circular 68dp photo, verified badge, meta, genres, 2-line bio excerpt)
 *    — tapping opens the full Obsidian Dark Mode `ArtistProfileScreen`.
 * 2. `Open In` streaming pills (Apple Music / Spotify / YouTube).
 * 3. `Track Information` glass card (Album, Released, Label, Genre, Duration, ISRC, Language/BPM).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongInfoView(
    track: TrackItem,
    songInfo: SongInfoData?,
    onRefresh: () -> Unit,
    onOpenArtistProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val artistInfo = songInfo?.artistInfo
    val isLoading = songInfo?.isLoading == true
    val artistDisplayName = artistInfo?.name?.ifBlank { track.artist } ?: track.artist
    val artistPhotoUrl = artistInfo?.imageUrl?.takeIf { it.isNotBlank() }
        ?: artistInfo?.heroImageUrl?.takeIf { it.isNotBlank() }
    val initials = artistDisplayName
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.take(1).uppercase() }
        .ifBlank { "A" }

    // Extract clean Track Information rows
    val labelValue = songInfo?.sections
        ?.flatMap { it.entries }
        ?.firstOrNull { it.role.equals("Record Label", ignoreCase = true) }
        ?.names
        ?.takeIf { it.isNotEmpty() }
        ?.joinToString(", ")
        .orEmpty()

    val isrcValue = songInfo?.isrc?.ifBlank { track.isrc } ?: track.isrc
    val genreValue = track.genre.ifBlank { artistInfo?.genres?.firstOrNull().orEmpty() }
    val bpmValue = songInfo?.quickSpecs
        ?.firstOrNull { it.endsWith("BPM", ignoreCase = true) }
        .orEmpty()
    val languageValue = songInfo?.quickSpecs
        ?.firstOrNull { it.startsWith("Lang:", ignoreCase = true) }
        ?.removePrefix("Lang:")
        ?.trim()
        .orEmpty()
        .ifBlank {
            songInfo?.quickSpecs?.firstOrNull {
                !it.startsWith("ISRC:", ignoreCase = true) &&
                    !it.endsWith("BPM", ignoreCase = true) &&
                    !it.startsWith("Mood:", ignoreCase = true) &&
                    !it.equals("Explicit", ignoreCase = true) &&
                    !it.equals("320kbps", ignoreCase = true) &&
                    !it.equals("Dolby Atmos", ignoreCase = true)
            }.orEmpty()
        }

    val trackRows = buildList<Pair<String, String>> {
        add("Track" to track.title)
        add("Artist" to track.artist)
        if (track.album.isNotBlank()) add("Album" to track.album)
        if (track.releaseDate.isNotBlank()) add("Released" to track.releaseDate)
        if (genreValue.isNotBlank()) add("Genre" to genreValue)
        if (labelValue.isNotBlank()) add("Label" to labelValue)
        if (track.durationMs > 0L) add("Duration" to formatTrackDuration(track.durationMs))
        if (isrcValue.isNotBlank()) add("ISRC" to isrcValue)
        if (languageValue.isNotBlank()) add("Language" to languageValue)
        if (bpmValue.isNotBlank()) add("Tempo" to bpmValue)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. ARTIST card AT THE TOP
        item(key = "artist_top_card") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Artist",
                    color = LocalMonoPalette.current.fg,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Tap to view profile",
                    color = LocalMonoPalette.current.fg.copy(alpha = 0.72f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(10.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                fill = Brush.verticalGradient(
                    listOf(Color(0x36FFFFFF), Color(0x20182026), Color(0x380E1418))
                ),
                onClick = onOpenArtistProfile,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF27272A), Color(0xFF09090B))
                                    )
                                )
                                .border(2.dp, LocalMonoPalette.current.fg.copy(alpha = 0.58f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = initials,
                                color = LocalMonoPalette.current.fg.copy(alpha = 0.85f),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (!artistPhotoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artistPhotoUrl,
                                    contentDescription = artistDisplayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape),
                                )
                            }
                        }

                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = artistDisplayName,
                                    color = LocalMonoPalette.current.fg,
                                    fontSize = 18.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (artistInfo?.verified == true) {
                                    Icon(
                                        imageVector = Icons.Rounded.Verified,
                                        contentDescription = "Verified",
                                        tint = LocalMonoPalette.current.fg,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            val metaBits = listOfNotNull(
                                artistInfo?.activeSince?.takeIf { it.isNotBlank() },
                                artistInfo?.origin?.takeIf { it.isNotBlank() },
                                artistInfo?.type?.takeIf { it.isNotBlank() && artistInfo.activeSince.isBlank() && artistInfo.origin.isBlank() },
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    metaBits.isNotEmpty() -> metaBits.joinToString(" • ")
                                    isLoading -> "Loading artist profile…"
                                    else -> "View full profile, gallery & links"
                                },
                                color = LocalMonoPalette.current.fg.copy(alpha = 0.78f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open artist profile",
                            tint = LocalMonoPalette.current.fg.copy(alpha = 0.85f),
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    val genres = artistInfo?.genres.orEmpty().take(4)
                    if (genres.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            genres.forEach { g ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0x24FFFFFF))
                                        .border(0.9.dp, Color(0x6BFFFFFF), RoundedCornerShape(50))
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = g,
                                        color = LocalMonoPalette.current.fg,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    val bio = artistInfo?.bio.orEmpty()
                    if (bio.isNotBlank()) {
                        Text(
                            text = bio,
                            color = LocalMonoPalette.current.fg.copy(alpha = 0.86f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (isLoading) {
                        Text(
                            text = "Fetching artist bio from Wikipedia…",
                            color = LocalMonoPalette.current.fg.copy(alpha = 0.58f),
                            fontSize = 12.5.sp,
                        )
                    }
                }
            }
        }

        // 2. Open In pills
        item(key = "open_in_pills") {
            Text(
                "Open In",
                color = LocalMonoPalette.current.fg,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
            )
            val q = URLEncoder.encode("${track.title} ${track.artist}", "UTF-8")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InfoStreamPill(
                    label = "Apple Music",
                    fillColor = LocalMonoPalette.current.glassTint.copy(alpha = 0.35f),
                    borderTop = LocalMonoPalette.current.fg.copy(alpha = 0.48f),
                    borderBottom = LocalMonoPalette.current.fg.copy(alpha = 0.22f),
                    modifier = Modifier.weight(1f),
                ) {
                    val url = track.appleMusicUrl.ifBlank { "https://music.apple.com/search?term=$q" }
                    runCatching { uriHandler.openUri(url) }
                }
                InfoStreamPill(
                    label = "Spotify",
                    fillColor = LocalMonoPalette.current.glassTint.copy(alpha = 0.35f),
                    borderTop = LocalMonoPalette.current.fg.copy(alpha = 0.48f),
                    borderBottom = LocalMonoPalette.current.fg.copy(alpha = 0.22f),
                    modifier = Modifier.weight(1f),
                ) {
                    runCatching { uriHandler.openUri("https://open.spotify.com/search/$q") }
                }
                InfoStreamPill(
                    label = "YouTube",
                    fillColor = LocalMonoPalette.current.glassTint.copy(alpha = 0.35f),
                    borderTop = LocalMonoPalette.current.fg.copy(alpha = 0.48f),
                    borderBottom = LocalMonoPalette.current.fg.copy(alpha = 0.22f),
                    modifier = Modifier.weight(1f),
                ) {
                    runCatching { uriHandler.openUri("https://music.youtube.com/search?q=$q") }
                }
            }
        }

        // 3. Track Information (replaces Song Information - All & Verify and Explore Sources)
        item(key = "track_information_card") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Track Information",
                    color = LocalMonoPalette.current.fg,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (isLoading) {
                    CircularProgressIndicator(
                        color = LocalMonoPalette.current.fg,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                fill = Brush.verticalGradient(
                    listOf(Color(0x36FFFFFF), Color(0x20182026), Color(0x380E1418))
                ),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    trackRows.forEachIndexed { idx, (label, value) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                color = LocalMonoPalette.current.fg.copy(alpha = 0.68f),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(0.36f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = value,
                                color = LocalMonoPalette.current.fg,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(0.64f),
                            )
                        }
                        if (idx < trackRows.lastIndex) {
                            HorizontalDivider(color = LocalMonoPalette.current.fg.copy(alpha = 0.08f))
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(22.dp)) }
    }
}

private fun formatTrackDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "${totalSec / 60}:${(totalSec % 60).toString().padStart(2, '0')}"
}

@Composable
private fun InfoStreamPill(
    label: String,
    fillColor: Color,
    borderTop: Color,
    borderBottom: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(
                Brush.verticalGradient(listOf(fillColor.copy(alpha = 0.75f), fillColor))
            )
            .liquidGlassGlint(topLeftAlpha = 0.38f, bottomRightAlpha = 0.16f)
            .border(
                1.2.dp,
                Brush.linearGradient(listOf(borderTop, borderBottom, borderTop.copy(alpha = 0.7f))),
                RoundedCornerShape(50),
            )
            .clickable { onClick() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = LocalMonoPalette.current.fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = LocalMonoPalette.current.fg.copy(alpha = 0.92f), modifier = Modifier.size(13.dp))
    }
}
