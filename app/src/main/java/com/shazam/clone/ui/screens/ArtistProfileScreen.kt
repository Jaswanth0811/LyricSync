package com.shazam.clone.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.shazam.clone.data.SongInfoRepository
import com.shazam.clone.model.ArtistInfo
import com.shazam.clone.model.ArtistMember
import com.shazam.clone.model.ArtistProfileLink
import com.shazam.clone.model.TrackItem
import com.shazam.clone.ui.theme.LocalMonoPalette
import com.shazam.clone.recognition.PlaybackState
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

private val ObsidianBg = Color(0xFF000000)
private val Slate300 = Color(0xFFE4E4E7)
private val Slate400 = Color(0xFFA1A1AA)
private val Slate500 = Color(0xFF71717A)

private val GlobalSocialOrder = listOf(
    "Official Website",
    "Instagram",
    "YouTube",
    "TikTok",
    "X (Twitter)",
    "Facebook",
    "Threads",
)

private val GlobalStreamingOrder = listOf(
    "Spotify",
    "Apple Music",
    "SoundCloud",
    "Bandcamp",
    "Deezer",
    "Tidal",
    "Wikipedia",
    "Genius",
)

/**
 * Full-screen Obsidian Dark Mode Artist Profile screen:
 * - Full-bleed 360dp hero artist photo + dark gradient fade to #0B0C10
 * - Floating Back & Share pill (Follow button and stats bar removed)
 * - ABOUT (Wikipedia / Web Search bio with expandable Read More accordion)
 * - TOP TRACKS from free Deezer API with 30-second preview playback
 * - MEMBERS (shown for groups right above Gallery — tap any member to view their profile!)
 * - GALLERY horizontal scrollable photo strip + full-screen dark Lightbox modal on tap
 * - CONNECT global social media & main streaming platforms (strictly 1 crisp SVG brand icon each)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistProfileScreen(
    artistInfo: ArtistInfo,
    playbackState: PlaybackState,
    onBack: () -> Unit,
    onOpenMember: (ArtistMember) -> Unit,
    onTogglePreview: (TrackItem) -> Unit,
    onOpenTrack: (TrackItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var bioExpanded by remember(artistInfo.name) { mutableStateOf(false) }
    var selectedMember by remember(artistInfo.name) { mutableStateOf<ArtistMember?>(null) }
    var previewInfo by remember(artistInfo.name) { mutableStateOf<ArtistInfo?>(null) }
    var isLoadingPreview by remember(artistInfo.name) { mutableStateOf(false) }

    LaunchedEffect(selectedMember) {
        val m = selectedMember ?: return@LaunchedEffect
        val cached = SongInfoRepository.getCachedArtistProfile(m.name, m.mbArtistId)
        if (cached != null && cached.bio.isNotBlank()) {
            previewInfo = cached
            isLoadingPreview = false
            return@LaunchedEffect
        }
        isLoadingPreview = true
        previewInfo = cached ?: ArtistInfo(
            name = m.name,
            type = "Person",
            memberRole = m.role,
            imageUrl = m.imageUrl,
            heroImageUrl = m.imageUrl,
            mbArtistId = m.mbArtistId,
            verified = m.mbArtistId.isNotBlank(),
        )
        runCatching {
            SongInfoRepository.fetchArtistProfile(
                memberName = m.name,
                knownMbArtistId = m.mbArtistId,
                initialImageUrl = m.imageUrl,
                initialRole = m.role,
                groupName = artistInfo.name,
                onProgress = { updated ->
                    if (selectedMember?.name.equals(m.name, ignoreCase = true)) {
                        previewInfo = updated
                    }
                },
            )
        }
        isLoadingPreview = false
    }

    val isGroupArtist = artistInfo.type.equals("Group", ignoreCase = true) ||
        artistInfo.type.equals("Choir", ignoreCase = true) ||
        artistInfo.type.equals("Orchestra", ignoreCase = true) ||
        (artistInfo.type.isBlank() && artistInfo.members.size >= 2)
    val showMembers = isGroupArtist && artistInfo.members.isNotEmpty()

    val heroUrl = artistInfo.heroImageUrl.ifBlank { artistInfo.imageUrl }
    val bio = artistInfo.bio.trim()
    val canExpandBio = bio.length > 260
    val bioPreview = if (canExpandBio) {
        val cut = bio.lastIndexOf(' ', 250).takeIf { it > 140 } ?: 250
        bio.substring(0, cut).trimEnd() + "…"
    } else bio

    val socialLinks = artistInfo.profileLinks
        .filter { it.label in GlobalSocialOrder }
        .distinctBy { it.label.lowercase() }
        .sortedBy { GlobalSocialOrder.indexOf(it.label) }
    val platformLinks = artistInfo.profileLinks
        .filter { it.label in GlobalStreamingOrder }
        .distinctBy { it.label.lowercase() }
        .sortedBy { GlobalStreamingOrder.indexOf(it.label) }
    val uniqueGenres = artistInfo.genres.distinctBy { it.trim().lowercase() }
    val initials = artistInfo.name
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.take(1).uppercase() }
        .ifBlank { "A" }

    val mono = LocalMonoPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(mono.bg)
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 44.dp),
        ) {
            // 1. Full-bleed Hero (360dp)
            item(key = "hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .background(
                            Brush.verticalGradient(mono.bgGradient)
                        ),
                ) {
                    if (heroUrl.isNotBlank()) {
                        AsyncImage(
                            model = heroUrl,
                            contentDescription = artistInfo.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = initials,
                                color = mono.fg.copy(alpha = 0.18f),
                                fontSize = 84.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }

                    // Seamless Obsidian gradient overlay
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (mono.isDark) {
                                    Brush.verticalGradient(
                                        0.0f to Color(0x66000000),
                                        0.38f to Color(0x14000000),
                                        0.76f to Color(0xC2000000),
                                        1.0f to mono.bg,
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        0.0f to Color(0x40000000),
                                        0.32f to Color(0x00FFFFFF),
                                        0.72f to Color(0xBDFFFFFF),
                                        1.0f to mono.bg,
                                    )
                                }
                            ),
                    )

                    // Floating Top Nav Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .border(1.dp, Color(0x33FFFFFF), CircleShape)
                                .clickable { onBack() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowBackIosNew,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0x66000000))
                                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(50))
                                .clickable {
                                    val shareLink = artistInfo.profileLinks.firstOrNull()?.url.orEmpty()
                                    val shareText = buildString {
                                        append("Check out ${artistInfo.name} on LyricSync")
                                        if (shareLink.isNotBlank()) append("\n$shareLink")
                                    }
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(
                                                Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                                },
                                                "Share artist",
                                            )
                                        )
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Share",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // Bottom Artist Name + Verified Badge (Follow button removed)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = artistInfo.name.uppercase(Locale.getDefault()),
                                color = mono.fg,
                                fontSize = 30.sp,
                                lineHeight = 33.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (artistInfo.verified) {
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = "Verified Artist",
                                    tint = mono.fg,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        val metaBits = listOfNotNull(
                            artistInfo.memberRole.takeIf { it.isNotBlank() && !isGroupArtist },
                            artistInfo.activeSince.takeIf { it.isNotBlank() },
                            artistInfo.origin.takeIf { it.isNotBlank() },
                        )
                        if (metaBits.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = metaBits.joinToString(" • "),
                                color = mono.fgSecondary,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // 2. Deduplicated Genre Pills (Stats bar removed)
            if (uniqueGenres.isNotEmpty()) {
                item(key = "genres") {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            uniqueGenres.forEach { g ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(mono.fg.copy(alpha = 0.07f))
                                        .border(1.dp, mono.fg.copy(alpha = 0.16f), RoundedCornerShape(50))
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(g, color = mono.fg, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }
            }

            // 3. ABOUT (Wikipedia / Web Search bio + Read More accordion + Web fallback)
            item(key = "about") {
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SectionHeading("ABOUT")
                        val wikiOrWebQ = URLEncoder.encode("${artistInfo.name} singer musician biography", "UTF-8")
                        Text(
                            text = "Search Web",
                            color = mono.fgSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    runCatching { uriHandler.openUri("https://www.google.com/search?q=$wikiOrWebQ") }
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (bio.isNotBlank()) {
                        Text(
                            text = if (!canExpandBio || bioExpanded) bio else bioPreview,
                            color = mono.fg.copy(alpha = 0.90f),
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp,
                        )
                        if (canExpandBio) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { bioExpanded = !bioExpanded }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = if (bioExpanded) "Show Less" else "Read More",
                                    color = mono.fgSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    imageVector = if (bioExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = mono.fgSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "No Wikipedia biography matched yet. Tap Search Web above to look up ${artistInfo.name}.",
                            color = mono.fgSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Spacer(Modifier.height(26.dp))
                }
            }

            // 4. TOP TRACKS (Real free Deezer top 5 tracks with 30s audio preview!)
            if (artistInfo.topTracks.isNotEmpty()) {
                item(key = "top_tracks_header") {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        SectionHeading("TOP TRACKS")
                        Spacer(Modifier.height(12.dp))
                    }
                }
                items(artistInfo.topTracks, key = { it.id }) { topTrack ->
                    val isPlaying = playbackState.trackId == topTrack.id && playbackState.isPlaying
                    val isBuffering = playbackState.trackId == topTrack.id && playbackState.isBuffering
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTrack(topTrack) }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = topTrack.artworkUrl,
                            contentDescription = topTrack.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(mono.fg.copy(alpha = 0.08f)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = topTrack.title,
                                color = mono.fg,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (topTrack.album.isNotBlank()) {
                                Text(
                                    text = topTrack.album,
                                    color = mono.fgSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (topTrack.previewUrl.isNotBlank()) {
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (isPlaying) mono.accentBg else mono.fg.copy(alpha = 0.08f))
                                    .border(1.dp, mono.fg.copy(alpha = 0.18f), CircleShape)
                                    .clickable { onTogglePreview(topTrack) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isBuffering) {
                                    CircularProgressIndicator(
                                        color = if (isPlaying) mono.accentFg else mono.fg,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "Preview",
                                        tint = if (isPlaying) mono.accentFg else mono.fg,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "top_tracks_spacer") {
                    Spacer(Modifier.height(22.dp))
                }
            }

            // 5. MEMBERS (Group artists only — directly above Gallery; tap opens compact member bottom sheet!)
            if (showMembers) {
                item(key = "members") {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            SectionHeading("MEMBERS")
                            Text(
                                text = "${artistInfo.members.size} member${if (artistInfo.members.size == 1) "" else "s"}",
                                color = mono.fgSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(artistInfo.members, key = { "${it.name}_${it.mbArtistId}" }) { member ->
                                val mInitials = member.name
                                    .split(Regex("[\\s-]+"))
                                    .filter { it.isNotBlank() }
                                    .take(2)
                                    .joinToString("") { it.take(1).uppercase() }
                                    .ifBlank { "M" }
                                val avatarGrad = memberAvatarGradient(member.name)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(74.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { selectedMember = member }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(66.dp)
                                            .clip(CircleShape)
                                            .background(avatarGrad)
                                            .border(1.5.dp, mono.fg.copy(alpha = 0.28f), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = mInitials,
                                            color = Color.White,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                        if (member.imageUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = member.imageUrl,
                                                contentDescription = member.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(66.dp)
                                                    .clip(CircleShape),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(7.dp))
                                    Text(
                                        text = member.name,
                                        color = mono.fg,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(26.dp))
                    }
                }
            }

            // 6. UNIFIED CONNECT SECTION (Strictly global social media & main streaming platforms — 1 logo each!)
            if (socialLinks.isNotEmpty() || platformLinks.isNotEmpty()) {
                item(key = "connect") {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        SectionHeading("CONNECT")
                        Spacer(Modifier.height(14.dp))

                        if (socialLinks.isNotEmpty()) {
                            Text(
                                text = "SOCIAL & WEB",
                                color = mono.fgMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp,
                            )
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                socialLinks.forEach { link ->
                                    ConnectCircleItem(link) {
                                        runCatching { uriHandler.openUri(link.url) }
                                    }
                                }
                            }
                        }

                        if (platformLinks.isNotEmpty()) {
                            if (socialLinks.isNotEmpty()) Spacer(Modifier.height(18.dp))
                            Text(
                                text = "STREAMING & DATABASES",
                                color = mono.fgMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp,
                            )
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                platformLinks.forEach { link ->
                                    ConnectCircleItem(link) {
                                        runCatching { uriHandler.openUri(link.url) }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }

    // Compact Member Bottom Sheet matching BTS_Artist_Profile-3bv5sy.html
    MemberPreviewBottomSheet(
        member = selectedMember,
        info = previewInfo,
        isLoading = isLoadingPreview,
        onDismiss = { selectedMember = null },
        onExpandFullProfile = { m ->
            selectedMember = null
            onOpenMember(m)
        },
    )
}

private fun memberAvatarGradient(name: String): Brush {
    val palettes = listOf(
        listOf(Color(0xFF4B5563), Color(0xFF1F2937)),
        listOf(Color(0xFF3F3F46), Color(0xFF18181B)),
        listOf(Color(0xFF27272A), Color(0xFF334155)),
        listOf(Color(0xFF27272A), Color(0xFF18181B)),
        listOf(Color(0xFF52525B), Color(0xFF18181B)),
        listOf(Color(0xFF3F3F46), Color(0xFF09090B)),
        listOf(Color(0xFF27272A), Color(0xFF18181B)),
    )
    val idx = (name.trim().lowercase().hashCode() and 0x7FFFFFFF) % palettes.size
    return Brush.linearGradient(palettes[idx])
}

@Composable
private fun MemberPreviewBottomSheet(
    member: ArtistMember?,
    info: ArtistInfo?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onExpandFullProfile: (ArtistMember) -> Unit,
) {
    val visible = member != null
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offsetY = remember { Animatable(0f) }
    var isAnimatingOut by remember(member) { mutableStateOf(false) }

    LaunchedEffect(member) {
        offsetY.snapTo(0f)
        isAnimatingOut = false
    }

    val infinite = rememberInfiniteTransition(label = "swipe_chevron")
    val chevronBounce by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bounce_y",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(200, easing = FastOutSlowInEasing)),
    ) {
        val m = member ?: return@AnimatedVisibility
        val expandThreshold = with(density) { -44.dp.toPx() }
        val dismissThreshold = with(density) { 72.dp.toPx() }
        val maxPullUpPx = with(density) { -220.dp.toPx() }
        val dismissSlidePx = with(density) { 520.dp.toPx() }
        val expandSlidePx = with(density) { -320.dp.toPx() }

        val backdropAlpha = (0.72f * (1f - (offsetY.value / dismissSlidePx).coerceIn(0f, 0.85f)))

        fun animateExpand() {
            if (isAnimatingOut) return
            isAnimatingOut = true
            scope.launch {
                offsetY.animateTo(expandSlidePx, tween(210, easing = FastOutSlowInEasing))
                onExpandFullProfile(m)
            }
        }

        fun animateDismiss() {
            if (isAnimatingOut) return
            isAnimatingOut = true
            scope.launch {
                offsetY.animateTo(dismissSlidePx, tween(220, easing = FastOutSlowInEasing))
                onDismiss()
            }
        }

        val mono = LocalMonoPalette.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (mono.isDark) backdropAlpha else backdropAlpha * 0.65f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { animateDismiss() },
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val displayImg = info?.heroImageUrl?.ifBlank { info.imageUrl }.orEmpty().ifBlank { m.imageUrl }
            val initials = m.name
                .split(Regex("[\\s-]+"))
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.take(1).uppercase() }
                .ifBlank { "M" }
            val roleBadge = info?.memberRole?.ifBlank { m.role }.orEmpty()
            val realName = info?.realName.orEmpty()
            val bornText = info?.birthDate?.ifBlank { "—" } ?: "—"
            val originText = info?.origin?.ifBlank { "—" } ?: "—"
            val fullBio = info?.bio?.trim().orEmpty()
            val shortBio = remember(fullBio) {
                if (fullBio.isBlank()) ""
                else {
                    val sentences = fullBio.split(Regex("(?<=[.!?])\\s+"))
                    val picked = sentences.take(2).joinToString(" ").trim()
                    if (picked.length > 200) picked.take(197).trimEnd() + "…" else picked
                }
            }

            // Stationary gesture wrapper so pointer hit-testing NEVER shifts under the user's finger!
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateEnterExit(
                        enter = slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it },
                        exit = slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it },
                    )
                    .pointerInput(m.name) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                tracker.resetTracking()
                            },
                            onDragEnd = {
                                if (isAnimatingOut) return@detectVerticalDragGestures
                                val velocityY = tracker.calculateVelocity().y
                                val curY = offsetY.value
                                when {
                                    curY < expandThreshold || velocityY < -420f -> animateExpand()
                                    curY > dismissThreshold || velocityY > 520f -> animateDismiss()
                                    else -> scope.launch {
                                        offsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = 0.8f,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                if (!isAnimatingOut) {
                                    scope.launch {
                                        offsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = 0.8f,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                    }
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val next = offsetY.value + dragAmount
                                val clamped = if (next < 0f) {
                                    next.coerceAtLeast(maxPullUpPx)
                                } else {
                                    next.coerceAtMost(dismissSlidePx)
                                }
                                scope.launch { offsetY.snapTo(clamped) }
                            },
                        )
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationY = offsetY.value
                            val upFrac = ((-offsetY.value) / (-expandSlidePx)).coerceIn(0f, 1f)
                            alpha = (1f - upFrac * 0.25f).coerceIn(0.6f, 1f)
                        }
                        .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                        .background(if (mono.isDark) Color(0xFF111113) else Color(0xFFFFFFFF))
                        .border(1.dp, mono.divider, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                        .navigationBarsPadding()
                        .padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 18.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Drag handle
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(4.5.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(mono.fg.copy(alpha = 0.24f)),
                            )
                        }

                        // Header: Avatar + Stage Name + Real Name + Role badge
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 38.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(memberAvatarGradient(m.name))
                                    .border(2.dp, mono.fg.copy(alpha = 0.35f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = initials,
                                    color = Color.White,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                if (displayImg.isNotBlank()) {
                                    AsyncImage(
                                        model = displayImg,
                                        contentDescription = m.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(CircleShape),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = m.name,
                                    color = mono.fg,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (realName.isNotBlank()) {
                                    Text(
                                        text = realName,
                                        color = mono.fgSecondary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (roleBadge.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(mono.fg.copy(alpha = 0.08f))
                                            .border(1.dp, mono.fg.copy(alpha = 0.20f), RoundedCornerShape(50))
                                            .padding(horizontal = 11.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = roleBadge,
                                            color = mono.fg,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        // 2-column Born / Origin meta grid
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MetaBox(label = "BORN", value = bornText, modifier = Modifier.weight(1f))
                            MetaBox(label = "ORIGIN", value = originText, modifier = Modifier.weight(1f))
                        }

                        Spacer(Modifier.height(14.dp))

                        if (shortBio.isNotBlank()) {
                            Text(
                                text = shortBio,
                                color = mono.fgSecondary,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (isLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = mono.fg,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Loading member details…",
                                    color = mono.fgSecondary,
                                    fontSize = 13.sp,
                                )
                            }
                        } else {
                            Text(
                                text = "Swipe up to open ${m.name}'s full personal profile.",
                                color = mono.fgSecondary,
                                fontSize = 13.sp,
                            )
                        }

                        Spacer(Modifier.height(18.dp))

                        // Swipe-up bar (both tappable & draggable!)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { animateExpand() },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(mono.divider),
                            )
                            Spacer(Modifier.height(10.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Swipe up for personal profile",
                                tint = mono.fg,
                                modifier = Modifier
                                    .size(20.dp)
                                    .offset { IntOffset(0, chevronBounce.dp.roundToPx()) },
                            )
                            Text(
                                text = "SWIPE UP FOR PERSONAL PROFILE",
                                color = mono.fg,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                            )
                        }
                    }

                    // Close × button
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(mono.fg.copy(alpha = 0.09f))
                            .clickable { animateDismiss() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = mono.fg,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val mono = LocalMonoPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(mono.fg.copy(alpha = 0.05f))
            .border(1.dp, mono.divider, RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Text(
            text = label,
            color = mono.fgMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            color = mono.fg,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
        )
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        color = LocalMonoPalette.current.fgSecondary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
    )
}

@Composable
private fun ConnectCircleItem(
    link: ArtistProfileLink,
    onClick: () -> Unit,
) {
    val mono = LocalMonoPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(62.dp)
            .clickable { onClick() },
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(mono.fg.copy(alpha = 0.06f))
                .border(1.dp, mono.fg.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val key = link.label.lowercase()
            when {
                key == "wikipedia" -> {
                    Text(
                        text = "W",
                        color = mono.fg,
                        fontSize = 19.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                    )
                }
                else -> {
                    val vec = brandVectorFor(key)
                    if (vec != null) {
                        Icon(
                            imageVector = vec,
                            contentDescription = link.label,
                            tint = mono.fg,
                            modifier = Modifier.size(21.dp),
                        )
                    } else {
                        Text(
                            text = shortMonogram(link.label),
                            color = mono.fg,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = shortLabel(link.label),
            color = LocalMonoPalette.current.fgSecondary,
            fontSize = 9.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun brandVector(name: String, vararg layers: BrandLayer): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    layers.forEach { layer ->
        builder.addPath(
            pathData = addPathNodes(layer.d),
            fill = if (layer.fill) SolidColor(Color.White) else null,
            stroke = if (!layer.fill) SolidColor(Color.White) else null,
            strokeLineWidth = layer.strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

private data class BrandLayer(
    val d: String,
    val fill: Boolean = true,
    val strokeWidth: Float = 1.9f,
)

private val BrandVectors: Map<String, ImageVector> by lazy {
    mapOf(
        "official website" to brandVector(
            "Website",
            BrandLayer("M12,3a9,9 0 1,0 0.01,0z", fill = false, strokeWidth = 1.7f),
            BrandLayer("M3,12h18", fill = false, strokeWidth = 1.7f),
            BrandLayer("M12,3a15,15 0 0,1 0,18", fill = false, strokeWidth = 1.7f),
            BrandLayer("M12,3a15,15 0 0,0 0,18", fill = false, strokeWidth = 1.7f),
        ),
        "instagram" to brandVector(
            "Instagram",
            BrandLayer("M8,3h8a5,5 0 0,1 5,5v8a5,5 0 0,1 -5,5h-8a5,5 0 0,1 -5,-5v-8a5,5 0 0,1 5,-5z", fill = false, strokeWidth = 1.85f),
            BrandLayer("M12,8a4,4 0 1,0 0.01,0z", fill = false, strokeWidth = 1.85f),
            BrandLayer("M17.5,5.4a1.1,1.1 0 1,0 0.01,0z", fill = true),
        ),
        "youtube" to brandVector(
            "YouTube",
            BrandLayer("M21.5,7.2a2.7,2.7 0 0,0 -1.9,-1.9C17.9,4.8 12,4.8 12,4.8s-5.9,0 -7.6,0.5A2.7,2.7 0 0,0 2.5,7.2 28,28 0 0,0 2,12a28,28 0 0,0 0.5,4.8 2.7,2.7 0 0,0 1.9,1.9c1.7,0.5 7.6,0.5 7.6,0.5s5.9,0 7.6,-0.5a2.7,2.7 0 0,0 1.9,-1.9A28,28 0 0,0 22,12a28,28 0 0,0 -0.5,-4.8zM10,15.2V8.8l5.3,3.2L10,15.2z"),
        ),
        "tiktok" to brandVector(
            "TikTok",
            BrandLayer("M16.6,5.8A4.2,4.2 0 0,1 15.5,3h-3.1v12.2a2.6,2.6 0 1,1 -1.8,-2.5V9.5a5.8,5.8 0 1,0 5,5.7V8.7a7.3,7.3 0 0,0 4.3,1.4V7a4.3,4.3 0 0,1 -3.3,-1.2z"),
        ),
        "x (twitter)" to brandVector(
            "X",
            BrandLayer("M18.2,3h3l-6.6,7.5L22.4,21h-6l-4.7,-6.2L6.3,21h-3l7,-8L2.8,3h6.2l4.3,5.6L18.2,3zm-1,16.2h1.7L8.2,4.7H6.4l10.8,14.5z"),
        ),
        "facebook" to brandVector(
            "Facebook",
            BrandLayer("M14,13.5h2.5l1,-4H14v-2c0,-1.03 0,-2 2,-2h1.5V2.14c-0.33,-0.04 -1.56,-0.14 -2.86,-0.14 -2.72,0 -4.64,1.66 -4.64,4.7v2.8H7v4h3V22h4v-8.5z"),
        ),
        "threads" to brandVector(
            "Threads",
            BrandLayer("M19.5,12c0,4.5 -3,7.5 -7.5,7.5S4.5,16.5 4.5,12 7.5,4.5 12,4.5c2.9,0 5.2,1.1 6.5,3.1", fill = false, strokeWidth = 1.9f),
            BrandLayer("M15.8,11.4c-0.3,-2 -1.8,-3.1 -3.9,-3.1 -1.9,0 -3.2,1 -3.6,2.5", fill = false, strokeWidth = 1.9f),
            BrandLayer("M15.8,11.4c0.1,1.7 -0.7,3.6 -2.9,3.6 -1.4,0 -2.5,-0.8 -2.5,-2s1.2,-2.1 2.9,-2.1c1.3,0 2.5,0.4 3.4,1.1", fill = false, strokeWidth = 1.9f),
        ),
        "spotify" to brandVector(
            "Spotify",
            BrandLayer("M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zm4.59,14.42c-0.18,0.3 -0.56,0.39 -0.86,0.21 -2.35,-1.44 -5.32,-1.76 -8.81,-0.96 -0.34,0.08 -0.68,-0.13 -0.76,-0.47 -0.08,-0.34 0.13,-0.68 0.47,-0.76 3.82,-0.87 7.1,-0.5 9.75,1.12 0.3,0.18 0.39,0.56 0.21,0.86zm1.22,-2.72c-0.23,0.37 -0.71,0.49 -1.08,0.26 -2.7,-1.66 -6.81,-2.14 -10,-1.17 -0.42,0.13 -0.86,-0.11 -0.99,-0.53 -0.13,-0.42 0.11,-0.86 0.53,-0.99 3.64,-1.1 8.17,-0.57 11.28,1.34 0.37,0.23 0.49,0.71 0.26,1.09zm0.1,-2.83C14.68,8.95 9.35,8.77 6.26,9.71c-0.5,0.15 -1.02,-0.13 -1.17,-0.63 -0.15,-0.5 0.13,-1.02 0.63,-1.17 3.55,-1.08 9.44,-0.87 13.16,1.34 0.45,0.27 0.59,0.84 0.33,1.29 -0.27,0.45 -0.84,0.59 -1.3,0.33z"),
        ),
        "apple music" to brandVector(
            "AppleMusic",
            BrandLayer("M18,3.5l-9,2v9.1A3.2,3.2 0 1,0 11,17.5V9.7l6,-1.3v5.1A3.2,3.2 0 1,0 19,16.4V4.5a1,1 0 0,0 -1,-1z"),
        ),
        "soundcloud" to brandVector(
            "SoundCloud",
            BrandLayer("M17.5,11.5c-0.4,0 -0.8,0.08 -1.17,0.22 -0.43,-2.55 -2.64,-4.47 -5.33,-4.47 -0.42,0 -0.83,0.05 -1.22,0.14v9.11h7.72a2.5,2.5 0 1,0 0,-5zM8,8.3a0.75,0.75 0 0,0 -1.5,0v7.45a0.75,0.75 0 0,0 1.5,0V8.3zm-3,2.2a0.75,0.75 0 0,0 -1.5,0v4.25a0.75,0.75 0 0,0 1.5,0V10.5z"),
        ),
        "bandcamp" to brandVector(
            "Bandcamp",
            BrandLayer("M3,16.5L7.5,7.5H21L16.5,16.5H3Z"),
        ),
        "deezer" to brandVector(
            "Deezer",
            BrandLayer("M3,14h3.2v4H3zM7.6,11h3.2v7H7.6zM12.2,8h3.2v10h-3.2zM16.8,5h3.2v13h-3.2z"),
        ),
        "tidal" to brandVector(
            "Tidal",
            BrandLayer("M6,8l3,3 -3,3 -3,-3 3,-3zm6,0l3,3 -3,3 -3,-3 3,-3zm6,0l3,3 -3,3 -3,-3 3,-3zm-6,6l3,3 -3,3 -3,-3 3,-3z"),
        ),
        "genius" to brandVector(
            "Genius",
            BrandLayer("M12,20a8,8 0 1,1 8,-8h-5", fill = false, strokeWidth = 2.0f),
            BrandLayer("M15,12l2.5,5", fill = false, strokeWidth = 2.0f),
        ),
        "discogs" to brandVector(
            "Discogs",
            BrandLayer("M12,3a9,9 0 1,0 0.01,0z", fill = false, strokeWidth = 1.8f),
            BrandLayer("M12,9.2a2.8,2.8 0 1,0 0.01,0z", fill = false, strokeWidth = 1.6f),
            BrandLayer("M12,11.2a0.8,0.8 0 1,0 0.01,0z", fill = true),
        ),
        "musicbrainz" to brandVector(
            "MusicBrainz",
            BrandLayer("M12,3L20,7.5v9L12,21L4,16.5v-9L12,3z", fill = false, strokeWidth = 1.8f),
            BrandLayer("M12,3v18", fill = false, strokeWidth = 1.5f),
            BrandLayer("M4,7.5l8,4.5 8,-4.5", fill = false, strokeWidth = 1.5f),
        ),
        "last.fm" to brandVector(
            "LastFm",
            BrandLayer("M10.5,14.5c-0.7,1.2 -2,2 -3.5,2a4,4 0 1,1 3.7,-5.5l1.6,3.5c0.6,1.2 1.8,2 3.2,2 1.9,0 3.5,-1.5 3.5,-3.3 0,-1.7 -1.2,-2.6 -3.1,-3.1 -1.7,-0.4 -2.5,-0.9 -2.5,-2 0,-1 0.9,-1.7 2.2,-1.7 1.2,0 2.2,0.5 2.7,1.4", fill = false, strokeWidth = 1.9f),
        ),
        "allmusic" to brandVector(
            "AllMusic",
            BrandLayer("M12,4a8,8 0 1,0 0.01,0z", fill = false, strokeWidth = 1.8f),
            BrandLayer("M9.2,16L12,8.5L14.8,16M10.1,13.6h3.8", fill = false, strokeWidth = 1.8f),
        ),
        "jiosaavn song" to brandVector(
            "JioSaavn",
            BrandLayer("M12,3a9,9 0 1,0 0.01,0z", fill = false, strokeWidth = 1.8f),
            BrandLayer("M8.5,13.2a3.5,3.5 0 0,0 7,0V8.5h-2v4.7a1.5,1.5 0 0,1 -3,0h-2z"),
        ),
        "amazon music" to brandVector(
            "AmazonMusic",
            BrandLayer("M5,14.5c4.2,3.4 9.8,3.4 14,0", fill = false, strokeWidth = 1.9f),
            BrandLayer("M16.8,14.2L19,14.5l-0.6,2.2", fill = false, strokeWidth = 1.8f),
            BrandLayer("M8,10.5v-2a4,4 0 0,1 8,0v2", fill = false, strokeWidth = 1.8f),
        ),
        "wikidata" to brandVector(
            "Wikidata",
            BrandLayer("M4,6h2v12H4zM7.5,6h1v12h-1zM10,6h2v12h-2zM13.5,6h1v12h-1zM16,6h2v12h-2zM19.5,6h1v12h-1z"),
        ),
    )
}

private fun brandVectorFor(labelLower: String): ImageVector? = when (labelLower) {
    "youtube mv" -> BrandVectors["youtube"]
    else -> BrandVectors[labelLower]
}

private fun shortMonogram(label: String): String = when (label.lowercase()) {
    "imdb" -> "IMDb"
    else -> label.take(2).uppercase()
}

private fun shortLabel(label: String): String = when (label) {
    "Official Website" -> "Website"
    "X (Twitter)" -> "X"
    "Apple Music" -> "Apple"
    "JioSaavn Song" -> "JioSaavn"
    "YouTube MV" -> "YouTube"
    "MusicBrainz" -> "MBz"
    "Amazon Music" -> "Amazon"
    else -> label
}
