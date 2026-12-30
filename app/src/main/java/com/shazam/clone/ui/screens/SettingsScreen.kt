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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GTranslate
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.shazam.clone.BuildConfig
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.shazam.clone.model.AppSettings
import com.shazam.clone.model.ChartRegion
import com.shazam.clone.model.LanguageOption
import com.shazam.clone.model.PopupGlassTheme
import com.shazam.clone.model.RecognitionEngine
import com.shazam.clone.ui.components.AmbientGlassBackground
import com.shazam.clone.ui.components.GlassCard
import com.shazam.clone.ui.components.GlassCircleButton
import com.shazam.clone.ui.components.GlassPalette
import com.shazam.clone.ui.components.liquidGlassBlur
import com.shazam.clone.ui.components.liquidGlassGlint
import com.shazam.clone.ui.theme.ShazamColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    autoSyncRunning: Boolean,
    hasOverlayPermission: Boolean,
    onBack: () -> Unit,
    onOpenLyricsSources: () -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    onToggleAutoSync: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onClearHistory: () -> Unit,
    onClearLyricsCache: () -> Unit,
    isCheckingUpdate: Boolean = false,
    updateStatusMessage: String? = null,
    onCheckForUpdates: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var auddToken by remember(settings.auddApiToken) { mutableStateOf(settings.auddApiToken) }
    var blKey by remember(settings.betterLyricsApiKey) { mutableStateOf(settings.betterLyricsApiKey) }
    var discogsToken by remember(settings.discogsToken) { mutableStateOf(settings.discogsToken) }
    var lastFmKey by remember(settings.lastFmApiKey) { mutableStateOf(settings.lastFmApiKey) }
    var musixmatchKey by remember(settings.musixmatchApiKey) { mutableStateOf(settings.musixmatchApiKey) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var showLanguagePicker by remember { mutableStateOf(false) }

    val enabledCount = settings.lyricsSources.count { it.enabled }
    val firstSource = settings.lyricsSources.firstOrNull { it.enabled }?.source?.displayName ?: "None"
    val selectedLang = LanguageOption.byCode(settings.translationLanguageCode)

    AmbientGlassBackground(
        modifier = modifier,
        topGlowColor = Color(0xFF0E4FA8),
        secondaryGlowColor = Color(0xFF4F2CB5),
        accentGlowColor = Color(0xFF0084BA),
        intensity = 0.72f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassCircleButton(
                    icon = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 40.dp,
                )
                Text("Settings", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SectionLabel("LYRICS, ROMANIZATION & TRANSLATION")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenLyricsSources() }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Lyrics, null, tint = GlassPalette.AccentCyan, modifier = Modifier.size(23.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Lyrics sources", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "$enabledCount/${settings.lyricsSources.size} active · First: $firstSource",
                                        color = Color.White.copy(alpha = 0.65f),
                                        fontSize = 12.sp,
                                    )
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.45f))
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            SettingSwitchRow(
                                title = "Prioritize syllable lyrics",
                                subtitle = "Keep searching past a line-synced match for word-by-word lyrics",
                                checked = settings.prioritizeSyllableLyrics,
                                onCheckedChange = { onUpdateSettings(settings.copy(prioritizeSyllableLyrics = it)) },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            SettingSwitchRow(
                                title = "Romanize lyrics",
                                subtitle = "Show Latin pronunciation for Hindi, Telugu, Tamil, Korean, Japanese & more",
                                checked = settings.showRomanization,
                                onCheckedChange = { onUpdateSettings(settings.copy(showRomanization = it)) },
                                leadingIcon = Icons.Rounded.Translate,
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            SettingSwitchRow(
                                title = "Translate lyrics",
                                subtitle = "Show line-by-line translation in your preferred language",
                                checked = settings.showTranslation,
                                onCheckedChange = { onUpdateSettings(settings.copy(showTranslation = it)) },
                                leadingIcon = Icons.Rounded.GTranslate,
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showLanguagePicker = true }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Preferred translation language", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                                    Text("Used when Translate is enabled", color = Color.White.copy(alpha = 0.52f), fontSize = 12.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${selectedLang.label} (${selectedLang.nativeName})",
                                        color = GlassPalette.AccentCyan,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                    Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            Column(Modifier.padding(16.dp)) {
                                Text("BetterLyrics API Key (optional)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    "Needed only for uncached QQ Portato lookups. Cached tracks work free.",
                                    color = Color.White.copy(alpha = 0.52f),
                                    fontSize = 11.5.sp,
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = blKey,
                                    onValueChange = {
                                        blKey = it
                                        onUpdateSettings(settings.copy(betterLyricsApiKey = it))
                                    },
                                    placeholder = { Text("Leave blank for free cached mode", fontSize = 13.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color(0x22FFFFFF),
                                        unfocusedContainerColor = Color(0x14FFFFFF),
                                        focusedBorderColor = GlassPalette.AccentCyan,
                                        unfocusedBorderColor = Color(0x22FFFFFF),
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                item {
                    SectionLabel("MUSIC RECOGNITION")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column {
                            RecognitionEngine.entries.forEachIndexed { idx, engine ->
                                val selected = settings.recognitionEngine == engine
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onUpdateSettings(settings.copy(recognitionEngine = engine)) }
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(engine.label, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text(engine.description, color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp)
                                    }
                                    Text(
                                        text = if (selected) "Active" else "Use",
                                        color = if (selected) GlassPalette.AccentCyan else Color.White.copy(alpha = 0.45f),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                    )
                                }
                                if (idx == 0) HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            }

                            if (settings.recognitionEngine == RecognitionEngine.AUDD_API) {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                                Column(Modifier.padding(16.dp)) {
                                    Text("AudD API Token", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = auddToken,
                                        onValueChange = {
                                            auddToken = it
                                            onUpdateSettings(settings.copy(auddApiToken = it))
                                        },
                                        placeholder = { Text("Paste token from dashboard.audd.io", fontSize = 13.sp) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = Color(0x22FFFFFF),
                                            unfocusedContainerColor = Color(0x14FFFFFF),
                                            focusedBorderColor = GlassPalette.AccentCyan,
                                            unfocusedBorderColor = Color(0x22FFFFFF),
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            SettingSwitchRow(
                                title = "Long Sync",
                                subtitle = "Continuously listen on Home until a song matches, then open it",
                                checked = settings.longSyncEnabled,
                                onCheckedChange = { onUpdateSettings(settings.copy(longSyncEnabled = it)) },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            SettingSwitchRow(
                                title = "Auto Sync (Notification)",
                                subtitle = "Keep mic on in background, fetch songs continuously & show them in notifications (tap & hold logo)",
                                checked = autoSyncRunning,
                                onCheckedChange = { onToggleAutoSync() },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onRequestOverlayPermission() }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Quick Tile Pop-Up Overlay", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "Show floating song & lyrics bubble over other apps from Quick Settings tile",
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 12.sp,
                                    )
                                }
                                Text(
                                    text = if (hasOverlayPermission) "Allowed" else "Allow",
                                    color = if (hasOverlayPermission) GlassPalette.LiveGreen else GlassPalette.AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            Column(Modifier.padding(16.dp)) {
                                Text("Pop-Up Glass UI Preset", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    PopupGlassTheme.entries.forEach { preset ->
                                        val selected = settings.popupGlassTheme == preset
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (selected) Color(0x458B5CF6) else Color(0x14FFFFFF))
                                                .border(
                                                    width = if (selected) 1.dp else 0.7.dp,
                                                    color = if (selected) Color(0xFFA78BFA) else Color(0x22FFFFFF),
                                                    shape = RoundedCornerShape(12.dp),
                                                )
                                                .clickable { onUpdateSettings(settings.copy(popupGlassTheme = preset)) }
                                                .padding(vertical = 9.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = when (preset) {
                                                    PopupGlassTheme.SMOKY -> "Smoky Grey"
                                                    PopupGlassTheme.SLATE -> "Slate Mist"
                                                    PopupGlassTheme.PEARL -> "Soft Pearl"
                                                },
                                                color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                                fontSize = 11.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            SettingSwitchRow(
                                title = "Safe Zone Positioning",
                                subtitle = "Keep floating bubble cleanly below the status bar & clock",
                                checked = settings.popupSafeZone,
                                onCheckedChange = { onUpdateSettings(settings.copy(popupSafeZone = it)) },
                            )
                        }
                    }
                }

                item {
                    SectionLabel("SONG INFO & CREDITS API KEYS (OPTIONAL)")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "MusicBrainz, JioSaavn, TheAudioDB, Deezer, Apple Music, Wikidata, Wikipedia & Lyrics DBs already run free with no key. Add optional personal tokens below to unlock extra liner-note credits:",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                            Column {
                                Text("Discogs Personal Token (liner notes & extraartists)", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(5.dp))
                                OutlinedTextField(
                                    value = discogsToken,
                                    onValueChange = {
                                        discogsToken = it
                                        onUpdateSettings(settings.copy(discogsToken = it))
                                    },
                                    placeholder = { Text("Optional — discogs.com/settings/developers", fontSize = 12.5.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color(0x22FFFFFF),
                                        unfocusedContainerColor = Color(0x14FFFFFF),
                                        focusedBorderColor = GlassPalette.AccentCyan,
                                        unfocusedBorderColor = Color(0x22FFFFFF),
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Column {
                                Text("Last.fm API Key (artist listeners, tags & bio)", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(5.dp))
                                OutlinedTextField(
                                    value = lastFmKey,
                                    onValueChange = {
                                        lastFmKey = it
                                        onUpdateSettings(settings.copy(lastFmApiKey = it))
                                    },
                                    placeholder = { Text("Optional — last.fm/api/account/create", fontSize = 12.5.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color(0x22FFFFFF),
                                        unfocusedContainerColor = Color(0x14FFFFFF),
                                        focusedBorderColor = GlassPalette.AccentCyan,
                                        unfocusedBorderColor = Color(0x22FFFFFF),
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Column {
                                Text("Musixmatch API Key (extra genre & track link)", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(5.dp))
                                OutlinedTextField(
                                    value = musixmatchKey,
                                    onValueChange = {
                                        musixmatchKey = it
                                        onUpdateSettings(settings.copy(musixmatchApiKey = it))
                                    },
                                    placeholder = { Text("Optional — developer.musixmatch.com", fontSize = 12.5.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color(0x22FFFFFF),
                                        unfocusedContainerColor = Color(0x14FFFFFF),
                                        focusedBorderColor = GlassPalette.AccentCyan,
                                        unfocusedBorderColor = Color(0x22FFFFFF),
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                item {
                    SectionLabel("APPEARANCE · LIQUID GLASS")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val pct = ((settings.glassBlurLevel / 40f) * 100f).roundToInt().coerceIn(0, 100)
                            val previewHaze = remember { HazeState() }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.BlurOn, null, tint = GlassPalette.AccentCyan, modifier = Modifier.size(21.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("Glass blur", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = when {
                                                settings.glassBlurLevel < 2f -> "Crystal clear"
                                                settings.glassBlurLevel < 14f -> "Subtle frost"
                                                settings.glassBlurLevel < 28f -> "Balanced iOS glass"
                                                else -> "Heavy frost"
                                            },
                                            color = Color.White.copy(alpha = 0.58f),
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "$pct%",
                                        color = GlassPalette.AccentCyan,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (settings.glassBlurLevel.roundToInt() != 24) {
                                        Text(
                                            text = "Reset",
                                            color = Color.White.copy(alpha = 0.65f),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.White.copy(alpha = 0.12f))
                                                .clickable { onUpdateSettings(settings.copy(glassBlurLevel = 24f)) }
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            // Live interactive frosted preview showing real-time Haze blur over bright artwork stripes
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .hazeSource(state = previewHaze)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    Color(0xFF00C2FF),
                                                    Color(0xFF3E63FF),
                                                    Color(0xFF9C42FF),
                                                    Color(0xFFFF4D97),
                                                )
                                            )
                                        )
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("LyricSync", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("♪ 1:24", color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .fillMaxWidth(0.76f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(50))
                                        .liquidGlassBlur(
                                            hazeState = previewHaze,
                                            blurDp = settings.glassBlurLevel,
                                            tintColor = Color(0xFF0E172E),
                                            baseTintAlpha = 0.28f,
                                        )
                                        .background(GlassPalette.DockFill)
                                        .liquidGlassGlint(topLeftAlpha = 0.34f, bottomRightAlpha = 0.14f)
                                        .border(0.9.dp, GlassPalette.CardRim, RoundedCornerShape(50)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Glass preview · ${settings.glassBlurLevel.roundToInt()} dp",
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Slider(
                                value = settings.glassBlurLevel,
                                onValueChange = { onUpdateSettings(settings.copy(glassBlurLevel = it)) },
                                valueRange = 0f..40f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = GlassPalette.AccentCyan,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "Applies live to cards, buttons, top tabs, mini-player & bottom dock (real blur on Android 12+).",
                                color = Color.White.copy(alpha = 0.50f),
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                            )
                        }
                    }
                }

                item {
                    SectionLabel("PREFERENCES")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column {
                            SettingSwitchRow(
                                title = "Auto-play 30s preview",
                                subtitle = "Only for Search/Charts/Library (never over a live captured song)",
                                checked = settings.autoPlayPreview,
                                onCheckedChange = { onUpdateSettings(settings.copy(autoPlayPreview = it)) },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            SettingSwitchRow(
                                title = "Haptic feedback",
                                subtitle = "Vibrate on tap, listen start, and song match",
                                checked = settings.hapticFeedback,
                                onCheckedChange = { onUpdateSettings(settings.copy(hapticFeedback = it)) },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            val region = ChartRegion.all.firstOrNull { it.code == settings.chartCountryCode } ?: ChartRegion.all.first()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val nextIdx = (ChartRegion.all.indexOf(region) + 1) % ChartRegion.all.size
                                        onUpdateSettings(settings.copy(chartCountryCode = ChartRegion.all[nextIdx].code))
                                    }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text("Charts region", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                                    Text("Tap to cycle country", color = Color.White.copy(alpha = 0.52f), fontSize = 12.sp)
                                }
                                Text("${region.flag} ${region.label}", color = GlassPalette.AccentCyan, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                item {
                    SectionLabel("STORAGE")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onClearLyricsCache()
                                        statusNotice = "Lyrics, romanization & translation cache cleared."
                                    }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, null, tint = Color.White.copy(alpha = 0.72f))
                                Spacer(Modifier.width(12.dp))
                                Text("Clear lyrics cache", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onClearHistory()
                                        statusNotice = "History cleared."
                                    }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, null, tint = ShazamColors.DangerRed)
                                Spacer(Modifier.width(12.dp))
                                Text("Clear history", color = ShazamColors.DangerRed, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (statusNotice != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(statusNotice.orEmpty(), color = GlassPalette.LiveGreen, fontSize = 12.5.sp)
                    }
                }

                item {
                    SectionLabel("ABOUT")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text("LyricSync", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    "Version ${BuildConfig.VERSION_NAME}",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 13.sp,
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isCheckingUpdate) { onCheckForUpdates() }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isCheckingUpdate) {
                                    CircularProgressIndicator(
                                        color = GlassPalette.AccentCyan,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.SystemUpdate,
                                        contentDescription = "Check for updates",
                                        tint = GlassPalette.AccentCyan,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (isCheckingUpdate) "Checking for updates…" else "Check for updates",
                                        color = Color.White,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (!updateStatusMessage.isNullOrBlank() && !isCheckingUpdate) {
                                        Text(
                                            text = updateStatusMessage,
                                            color = if (updateStatusMessage.startsWith("Update available")) {
                                                GlassPalette.LiveGreen
                                            } else {
                                                Color.White.copy(alpha = 0.58f)
                                            },
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.45f))
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (showLanguagePicker) {
        LanguagePickerDialog(
            selectedCode = settings.translationLanguageCode,
            onDismiss = { showLanguagePicker = false },
            onSelect = { code ->
                onUpdateSettings(settings.copy(translationLanguageCode = code, showTranslation = true))
                showLanguagePicker = false
            },
        )
    }
}

@Composable
private fun LanguagePickerDialog(
    selectedCode: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.verticalGradient(listOf(Color(0xE8242C47), Color(0xF214192A))))
                .liquidGlassGlint(topLeftAlpha = 0.42f, bottomRightAlpha = 0.18f)
                .border(1.1.dp, GlassPalette.CardRim, RoundedCornerShape(28.dp)),
        ) {
            Text(
                text = "Preferred Language",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(LanguageOption.all, key = { it.code }) { lang ->
                    val selected = lang.code.equals(selectedCode, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(lang.code) }
                            .padding(horizontal = 20.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(lang.label, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            Text(lang.nativeName, color = Color.White.copy(alpha = 0.6f), fontSize = 12.5.sp)
                        }
                        if (selected) {
                            Icon(Icons.Rounded.Check, null, tint = GlassPalette.AccentCyan, modifier = Modifier.size(20.dp))
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.5f),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, null, tint = GlassPalette.AccentCyan, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = GlassPalette.AccentBlue,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color.White.copy(alpha = 0.22f),
            ),
        )
    }
}
