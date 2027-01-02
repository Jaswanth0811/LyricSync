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
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GTranslate
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.shazam.clone.BuildConfig
import com.shazam.clone.data.ApiKeyKind
import com.shazam.clone.data.ApiKeyVerifier
import com.shazam.clone.data.ApiKeyVerifyState
import com.shazam.clone.model.AppSettings
import com.shazam.clone.model.AppThemeMode
import com.shazam.clone.model.ChartRegion
import com.shazam.clone.model.LanguageOption
import com.shazam.clone.model.PopupGlassTheme
import com.shazam.clone.model.RecognitionEngine
import com.shazam.clone.ui.components.AmbientGlassBackground
import com.shazam.clone.ui.components.GlassCard
import com.shazam.clone.ui.components.GlassCircleButton
import com.shazam.clone.ui.components.liquidGlassBlur
import com.shazam.clone.ui.components.liquidGlassGlint
import com.shazam.clone.ui.theme.LocalMonoPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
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
    val mono = LocalMonoPalette.current
    val scope = rememberCoroutineScope()
    var auddToken by remember(settings.auddApiToken) { mutableStateOf(settings.auddApiToken) }
    var blKey by remember(settings.betterLyricsApiKey) { mutableStateOf(settings.betterLyricsApiKey) }
    var geminiKey by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var discogsToken by remember(settings.discogsToken) { mutableStateOf(settings.discogsToken) }
    var lastFmKey by remember(settings.lastFmApiKey) { mutableStateOf(settings.lastFmApiKey) }
    var musixmatchKey by remember(settings.musixmatchApiKey) { mutableStateOf(settings.musixmatchApiKey) }
    var blVerifyState by remember { mutableStateOf<ApiKeyVerifyState>(ApiKeyVerifyState.Idle) }
    var geminiVerifyState by remember { mutableStateOf<ApiKeyVerifyState>(ApiKeyVerifyState.Idle) }
    var auddVerifyState by remember { mutableStateOf<ApiKeyVerifyState>(ApiKeyVerifyState.Idle) }
    var discogsVerifyState by remember { mutableStateOf<ApiKeyVerifyState>(ApiKeyVerifyState.Idle) }
    var lastFmVerifyState by remember { mutableStateOf<ApiKeyVerifyState>(ApiKeyVerifyState.Idle) }
    var musixmatchVerifyState by remember { mutableStateOf<ApiKeyVerifyState>(ApiKeyVerifyState.Idle) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var showLanguagePicker by remember { mutableStateOf(false) }

    fun verifyKey(
        kind: ApiKeyKind,
        value: String,
        getCurrent: () -> String,
        onState: (ApiKeyVerifyState) -> Unit,
    ) {
        val snapshot = value
        onState(ApiKeyVerifyState.Checking)
        scope.launch {
            val result = ApiKeyVerifier.verify(kind, snapshot)
            if (getCurrent() == snapshot) {
                onState(result)
            }
        }
    }

    val enabledCount = settings.lyricsSources.count { it.enabled }
    val firstSource = settings.lyricsSources.firstOrNull { it.enabled }?.source?.displayName ?: "None"
    val selectedLang = LanguageOption.byCode(settings.translationLanguageCode)

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = mono.fieldFocusedBg,
        unfocusedContainerColor = mono.fieldBg,
        focusedBorderColor = mono.fieldFocusedBorder,
        unfocusedBorderColor = mono.fieldBorder,
        focusedTextColor = mono.fg,
        unfocusedTextColor = mono.fg,
        cursorColor = mono.fg,
    )

    AmbientGlassBackground(
        modifier = modifier,
        intensity = 0.8f,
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
                Text("Settings", color = mono.fg, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SectionLabel("APPEARANCE")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column {
                            // Theme selector: System / Light / Dark
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Theme", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Full monochrome black & white style",
                                    color = mono.fgMuted,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(mono.fg.copy(alpha = 0.08f))
                                        .border(0.8.dp, mono.divider, RoundedCornerShape(14.dp))
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    AppThemeMode.entries.forEach { mode ->
                                        val selected = settings.themeMode == mode
                                        val icon = when (mode) {
                                            AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                            AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                            AppThemeMode.DARK -> Icons.Rounded.DarkMode
                                        }
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selected) mono.activePillFillBrush else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
                                                .clickable { onUpdateSettings(settings.copy(themeMode = mode)) }
                                                .padding(vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = mode.label,
                                                tint = if (selected) mono.activePillFg else mono.fgSecondary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = mode.label,
                                                color = if (selected) mono.activePillFg else mono.fgSecondary,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = mono.divider)

                            // Glass blur slider + monochrome live preview
                            Column(modifier = Modifier.padding(16.dp)) {
                                val pct = ((settings.glassBlurLevel / 40f) * 100f).roundToInt().coerceIn(0, 100)
                                val previewHaze = remember { HazeState() }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.BlurOn, null, tint = mono.fg, modifier = Modifier.size(21.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text("Glass blur", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = when {
                                                    settings.glassBlurLevel < 2f -> "Crystal clear"
                                                    settings.glassBlurLevel < 14f -> "Subtle frost"
                                                    settings.glassBlurLevel < 28f -> "Balanced iOS glass"
                                                    else -> "Heavy frost"
                                                },
                                                color = mono.fgMuted,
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
                                            color = mono.fg,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (settings.glassBlurLevel.roundToInt() != 24) {
                                            Text(
                                                text = "Reset",
                                                color = mono.fgSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(mono.fg.copy(alpha = 0.12f))
                                                    .clickable { onUpdateSettings(settings.copy(glassBlurLevel = 24f)) }
                                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .border(0.8.dp, mono.divider, RoundedCornerShape(16.dp)),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .hazeSource(state = previewHaze)
                                            .background(
                                                Brush.horizontalGradient(
                                                    if (mono.isDark) {
                                                        listOf(Color(0xFF000000), Color(0xFF52525B), Color(0xFFFFFFFF), Color(0xFF27272A))
                                                    } else {
                                                        listOf(Color(0xFFFFFFFF), Color(0xFFA1A1AA), Color(0xFF000000), Color(0xFFD4D4D8))
                                                    }
                                                )
                                            )
                                            .padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("LyricSync", color = if (mono.isDark) Color.White else Color.Black, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("♪ 1:24", color = if (mono.isDark) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .fillMaxWidth(0.76f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(50))
                                            .liquidGlassBlur(
                                                hazeState = previewHaze,
                                                blurDp = settings.glassBlurLevel,
                                                tintColor = mono.dockTint,
                                                baseTintAlpha = if (mono.isDark) 0.34f else 0.48f,
                                            )
                                            .background(mono.dockFillBrush)
                                            .liquidGlassGlint(topLeftAlpha = 0.30f, bottomRightAlpha = 0.12f)
                                            .border(0.9.dp, mono.cardRimBrush, RoundedCornerShape(50)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Glass preview · ${settings.glassBlurLevel.roundToInt()} dp",
                                            color = mono.fg,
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
                                        thumbColor = mono.fg,
                                        activeTrackColor = mono.fg,
                                        inactiveTrackColor = mono.fg.copy(alpha = 0.22f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = "Applies live to cards, buttons, top tabs, mini-player & bottom dock (real blur on Android 12+).",
                                    color = mono.fgMuted,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                )
                            }
                        }
                    }
                }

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
                                Icon(Icons.Rounded.Lyrics, null, tint = mono.fg, modifier = Modifier.size(23.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Lyrics sources", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "$enabledCount/${settings.lyricsSources.size} active · First: $firstSource",
                                        color = mono.fgSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = mono.fgMuted)
                            }
                            HorizontalDivider(color = mono.divider)
                            SettingSwitchRow(
                                title = "Prioritize syllable lyrics",
                                subtitle = "Keep searching past a line-synced match for word-by-word lyrics",
                                checked = settings.prioritizeSyllableLyrics,
                                onCheckedChange = { onUpdateSettings(settings.copy(prioritizeSyllableLyrics = it)) },
                            )
                            HorizontalDivider(color = mono.divider)
                            SettingSwitchRow(
                                title = "Romanize lyrics",
                                subtitle = "Show Latin pronunciation for Hindi, Telugu, Tamil, Korean, Japanese & more",
                                checked = settings.showRomanization,
                                onCheckedChange = { onUpdateSettings(settings.copy(showRomanization = it)) },
                                leadingIcon = Icons.Rounded.Translate,
                            )
                            HorizontalDivider(color = mono.divider)
                            SettingSwitchRow(
                                title = "Translate lyrics",
                                subtitle = "Show line-by-line translation in your preferred language",
                                checked = settings.showTranslation,
                                onCheckedChange = { onUpdateSettings(settings.copy(showTranslation = it)) },
                                leadingIcon = Icons.Rounded.GTranslate,
                            )
                            HorizontalDivider(color = mono.divider)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showLanguagePicker = true }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Translation language", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                                    Text("All global & Indian languages supported", color = mono.fgMuted, fontSize = 12.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${selectedLang.label} (${selectedLang.nativeName})",
                                        color = mono.fg,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                    Icon(Icons.Rounded.ChevronRight, null, tint = mono.fgMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = mono.divider)
                            Box(Modifier.padding(16.dp)) {
                                ApiKeyFieldWithVerify(
                                    label = "Gemini API Key (AI Translation)",
                                    subtitle = "Translates lyrics that don't have a translation into your selected language. Get a key at aistudio.google.com/apikey.",
                                    value = geminiKey,
                                    onValueChange = {
                                        geminiKey = it
                                        geminiVerifyState = ApiKeyVerifyState.Idle
                                        onUpdateSettings(settings.copy(geminiApiKey = it))
                                    },
                                    placeholder = "Paste Gemini API key (AIza...)",
                                    verifyState = geminiVerifyState,
                                    onVerify = {
                                        verifyKey(ApiKeyKind.GEMINI, geminiKey, { geminiKey }) { geminiVerifyState = it }
                                    },
                                    fieldColors = fieldColors,
                                )
                            }
                            HorizontalDivider(color = mono.divider)
                            Box(Modifier.padding(16.dp)) {
                                ApiKeyFieldWithVerify(
                                    label = "BetterLyrics API Key (optional)",
                                    subtitle = "Needed only for uncached QQ Portato lookups. Cached tracks work free.",
                                    value = blKey,
                                    onValueChange = {
                                        blKey = it
                                        blVerifyState = ApiKeyVerifyState.Idle
                                        onUpdateSettings(settings.copy(betterLyricsApiKey = it))
                                    },
                                    placeholder = "Leave blank for free cached mode",
                                    verifyState = blVerifyState,
                                    onVerify = {
                                        verifyKey(ApiKeyKind.BETTER_LYRICS, blKey, { blKey }) { blVerifyState = it }
                                    },
                                    fieldColors = fieldColors,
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
                                        Text(engine.label, color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text(engine.description, color = mono.fgSecondary, fontSize = 12.sp)
                                    }
                                    Text(
                                        text = if (selected) "Active" else "Use",
                                        color = if (selected) mono.fg else mono.fgMuted,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                    )
                                }
                                if (idx == 0) HorizontalDivider(color = mono.divider)
                            }

                            if (settings.recognitionEngine == RecognitionEngine.AUDD_API) {
                                HorizontalDivider(color = mono.divider)
                                Box(Modifier.padding(16.dp)) {
                                    ApiKeyFieldWithVerify(
                                        label = "AudD API Token",
                                        value = auddToken,
                                        onValueChange = {
                                            auddToken = it
                                            auddVerifyState = ApiKeyVerifyState.Idle
                                            onUpdateSettings(settings.copy(auddApiToken = it))
                                        },
                                        placeholder = "Paste token from dashboard.audd.io",
                                        verifyState = auddVerifyState,
                                        onVerify = {
                                            verifyKey(ApiKeyKind.AUDD, auddToken, { auddToken }) { auddVerifyState = it }
                                        },
                                        fieldColors = fieldColors,
                                    )
                                }
                            }
                            HorizontalDivider(color = mono.divider)
                            SettingSwitchRow(
                                title = "Long Sync",
                                subtitle = "Continuously listen on Home until a song matches, then open it",
                                checked = settings.longSyncEnabled,
                                onCheckedChange = { onUpdateSettings(settings.copy(longSyncEnabled = it)) },
                            )
                            HorizontalDivider(color = mono.divider)
                            SettingSwitchRow(
                                title = "Auto Sync (Notification)",
                                subtitle = "Keep mic on in background, fetch songs continuously & show them in notifications (tap & hold logo)",
                                checked = autoSyncRunning,
                                onCheckedChange = { onToggleAutoSync() },
                            )
                            HorizontalDivider(color = mono.divider)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onRequestOverlayPermission() }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Quick Tile Pop-Up Overlay", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "Show floating song & lyrics bubble over other apps from Quick Settings tile",
                                        color = mono.fgSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                                Text(
                                    text = if (hasOverlayPermission) "Allowed" else "Allow",
                                    color = if (hasOverlayPermission) mono.fg else mono.fgSecondary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                )
                            }
                            HorizontalDivider(color = mono.divider)
                            Column(Modifier.padding(16.dp)) {
                                Text("Pop-Up Glass UI Preset", color = mono.fg, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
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
                                                .background(if (selected) mono.activePillFillBrush else mono.cardFillBrush)
                                                .border(
                                                    width = if (selected) 1.dp else 0.7.dp,
                                                    color = if (selected) mono.fg else mono.divider,
                                                    shape = RoundedCornerShape(12.dp),
                                                )
                                                .clickable { onUpdateSettings(settings.copy(popupGlassTheme = preset)) }
                                                .padding(vertical = 9.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = preset.label,
                                                color = if (selected) mono.activePillFg else mono.fgSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = mono.divider)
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
                    val hasAnyInfoKey = discogsToken.isNotBlank() || lastFmKey.isNotBlank() || musixmatchKey.isNotBlank()
                    val anyInfoChecking = discogsVerifyState is ApiKeyVerifyState.Checking ||
                        lastFmVerifyState is ApiKeyVerifyState.Checking ||
                        musixmatchVerifyState is ApiKeyVerifyState.Checking
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 4.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "SONG INFO & CREDITS API KEYS (OPTIONAL)",
                            color = mono.fgMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        if (hasAnyInfoKey) {
                            Text(
                                text = if (anyInfoChecking) "Verifying…" else "Verify all",
                                color = if (anyInfoChecking) mono.fgMuted else mono.fg,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(mono.fg.copy(alpha = 0.12f))
                                    .border(0.7.dp, mono.divider, RoundedCornerShape(50))
                                    .clickable(enabled = !anyInfoChecking) {
                                        if (discogsToken.isNotBlank()) {
                                            verifyKey(ApiKeyKind.DISCOGS, discogsToken, { discogsToken }) { discogsVerifyState = it }
                                        }
                                        if (lastFmKey.isNotBlank()) {
                                            verifyKey(ApiKeyKind.LAST_FM, lastFmKey, { lastFmKey }) { lastFmVerifyState = it }
                                        }
                                        if (musixmatchKey.isNotBlank()) {
                                            verifyKey(ApiKeyKind.MUSIXMATCH, musixmatchKey, { musixmatchKey }) { musixmatchVerifyState = it }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                "MusicBrainz, JioSaavn, TheAudioDB, Deezer, Apple Music, Wikidata, Wikipedia & Lyrics DBs already run free with no key. Add optional personal tokens below to unlock extra liner-note credits:",
                                color = mono.fgSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                            ApiKeyFieldWithVerify(
                                label = "Discogs Personal Token (liner notes & extraartists)",
                                value = discogsToken,
                                onValueChange = {
                                    discogsToken = it
                                    discogsVerifyState = ApiKeyVerifyState.Idle
                                    onUpdateSettings(settings.copy(discogsToken = it))
                                },
                                placeholder = "Optional — discogs.com/settings/developers",
                                verifyState = discogsVerifyState,
                                onVerify = {
                                    verifyKey(ApiKeyKind.DISCOGS, discogsToken, { discogsToken }) { discogsVerifyState = it }
                                },
                                fieldColors = fieldColors,
                            )
                            ApiKeyFieldWithVerify(
                                label = "Last.fm API Key (artist listeners, tags & bio)",
                                value = lastFmKey,
                                onValueChange = {
                                    lastFmKey = it
                                    lastFmVerifyState = ApiKeyVerifyState.Idle
                                    onUpdateSettings(settings.copy(lastFmApiKey = it))
                                },
                                placeholder = "Optional — last.fm/api/account/create",
                                verifyState = lastFmVerifyState,
                                onVerify = {
                                    verifyKey(ApiKeyKind.LAST_FM, lastFmKey, { lastFmKey }) { lastFmVerifyState = it }
                                },
                                fieldColors = fieldColors,
                            )
                            ApiKeyFieldWithVerify(
                                label = "Musixmatch API Key (extra genre & track link)",
                                value = musixmatchKey,
                                onValueChange = {
                                    musixmatchKey = it
                                    musixmatchVerifyState = ApiKeyVerifyState.Idle
                                    onUpdateSettings(settings.copy(musixmatchApiKey = it))
                                },
                                placeholder = "Optional — developer.musixmatch.com",
                                verifyState = musixmatchVerifyState,
                                onVerify = {
                                    verifyKey(ApiKeyKind.MUSIXMATCH, musixmatchKey, { musixmatchKey }) { musixmatchVerifyState = it }
                                },
                                fieldColors = fieldColors,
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
                            HorizontalDivider(color = mono.divider)
                            SettingSwitchRow(
                                title = "Haptic feedback",
                                subtitle = "Vibrate on tap, listen start, and song match",
                                checked = settings.hapticFeedback,
                                onCheckedChange = { onUpdateSettings(settings.copy(hapticFeedback = it)) },
                            )
                            HorizontalDivider(color = mono.divider)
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
                                    Text("Charts region", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                                    Text("Tap to cycle country", color = mono.fgMuted, fontSize = 12.sp)
                                }
                                Text("${region.flag} ${region.label}", color = mono.fg, fontWeight = FontWeight.SemiBold)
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
                                Icon(Icons.Rounded.DeleteSweep, null, tint = mono.fgSecondary)
                                Spacer(Modifier.width(12.dp))
                                Text("Clear lyrics cache", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            }
                            HorizontalDivider(color = mono.divider)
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
                                Icon(Icons.Rounded.DeleteSweep, null, tint = mono.fg)
                                Spacer(Modifier.width(12.dp))
                                Text("Clear history", color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (statusNotice != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(statusNotice.orEmpty(), color = mono.fgSecondary, fontSize = 12.5.sp)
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
                                Text("LyricSync", color = mono.fg, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    "Version ${BuildConfig.VERSION_NAME}",
                                    color = mono.fgSecondary,
                                    fontSize = 13.sp,
                                )
                            }
                            HorizontalDivider(color = mono.divider)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isCheckingUpdate) { onCheckForUpdates() }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isCheckingUpdate) {
                                    CircularProgressIndicator(
                                        color = mono.fg,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.SystemUpdate,
                                        contentDescription = "Check for updates",
                                        tint = mono.fg,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (isCheckingUpdate) "Checking for updates…" else "Check for updates",
                                        color = mono.fg,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (!updateStatusMessage.isNullOrBlank() && !isCheckingUpdate) {
                                        Text(
                                            text = updateStatusMessage,
                                            color = mono.fgSecondary,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = mono.fgMuted)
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
    val mono = LocalMonoPalette.current
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(0) } // 0 = All, 1 = Indian, 2 = World

    val q = query.trim()
    val matches: (LanguageOption) -> Boolean = { lang ->
        q.isEmpty() ||
            lang.label.contains(q, ignoreCase = true) ||
            lang.nativeName.contains(q, ignoreCase = true) ||
            lang.code.contains(q, ignoreCase = true)
    }
    val indianFiltered = remember(q, filterTab) {
        if (filterTab == 2) emptyList() else LanguageOption.indianLanguages.filter(matches)
    }
    val worldFiltered = remember(q, filterTab) {
        if (filterTab == 1) emptyList() else LanguageOption.worldLanguages.filter(matches)
    }

    val searchColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = mono.fieldFocusedBg,
        unfocusedContainerColor = mono.fieldBg,
        focusedBorderColor = mono.fieldFocusedBorder,
        unfocusedBorderColor = mono.fieldBorder,
        focusedTextColor = mono.fg,
        unfocusedTextColor = mono.fg,
        cursorColor = mono.fg,
    )

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(mono.dialogFillBrush)
                .liquidGlassGlint(topLeftAlpha = 0.28f, bottomRightAlpha = 0.12f)
                .border(1.dp, mono.cardRimBrush, RoundedCornerShape(28.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Translation Language",
                        color = mono.fg,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${LanguageOption.indianLanguages.size} Indian · ${LanguageOption.worldLanguages.size} global",
                        color = mono.fgMuted,
                        fontSize = 11.5.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(mono.fg.copy(alpha = 0.10f))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = mono.fg, modifier = Modifier.size(18.dp))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search language or script…", color = mono.fgMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = mono.fgMuted, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = mono.fgMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { query = "" },
                        )
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = searchColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("All", "Indian", "World").forEachIndexed { idx, title ->
                    val selected = filterTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) mono.activePillFillBrush else mono.cardFillBrush)
                            .border(
                                width = if (selected) 1.dp else 0.7.dp,
                                color = if (selected) mono.fg else mono.divider,
                                shape = RoundedCornerShape(50),
                            )
                            .clickable { filterTab = idx }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            color = if (selected) mono.activePillFg else mono.fgSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = mono.divider)

            LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                if (indianFiltered.isNotEmpty()) {
                    item(key = "hdr_indian") {
                        Text(
                            text = "INDIAN LANGUAGES (${indianFiltered.size})",
                            color = mono.fgMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(mono.fg.copy(alpha = 0.05f))
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    items(indianFiltered, key = { "in_${it.code}" }) { lang ->
                        LanguageRowItem(lang = lang, selected = lang.code.equals(selectedCode, ignoreCase = true), onSelect = onSelect)
                        HorizontalDivider(color = mono.divider)
                    }
                }
                if (worldFiltered.isNotEmpty()) {
                    item(key = "hdr_world") {
                        Text(
                            text = "WORLD LANGUAGES (${worldFiltered.size})",
                            color = mono.fgMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(mono.fg.copy(alpha = 0.05f))
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    items(worldFiltered, key = { "gl_${it.code}" }) { lang ->
                        LanguageRowItem(lang = lang, selected = lang.code.equals(selectedCode, ignoreCase = true), onSelect = onSelect)
                        HorizontalDivider(color = mono.divider)
                    }
                }
                if (indianFiltered.isEmpty() && worldFiltered.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = "No languages match \"$query\"",
                            color = mono.fgMuted,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageRowItem(
    lang: LanguageOption,
    selected: Boolean,
    onSelect: (String) -> Unit,
) {
    val mono = LocalMonoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(lang.code) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(lang.label, color = mono.fg, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            Text("${lang.nativeName} · ${lang.code}", color = mono.fgSecondary, fontSize = 12.sp)
        }
        if (selected) {
            Icon(Icons.Rounded.Check, null, tint = mono.fg, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    val mono = LocalMonoPalette.current
    Text(
        text = text,
        color = mono.fgMuted,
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
    val mono = LocalMonoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, null, tint = mono.fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = mono.fg, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = mono.fgSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = mono.fgInverted,
                checkedTrackColor = mono.fg,
                uncheckedThumbColor = mono.fg,
                uncheckedTrackColor = mono.fg.copy(alpha = 0.16f),
                uncheckedBorderColor = mono.fg.copy(alpha = 0.28f),
            ),
        )
    }
}

@Composable
private fun ApiKeyFieldWithVerify(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    verifyState: ApiKeyVerifyState,
    onVerify: () -> Unit,
    fieldColors: androidx.compose.material3.TextFieldColors,
    subtitle: String? = null,
) {
    val mono = LocalMonoPalette.current
    val isChecking = verifyState is ApiKeyVerifyState.Checking
    Column {
        Text(label, color = mono.fg, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, color = mono.fgMuted, fontSize = 11.5.sp)
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text(placeholder, color = mono.fgMuted, fontSize = 12.5.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.weight(1f),
            )
            val buttonLabel = when (verifyState) {
                is ApiKeyVerifyState.Checking -> ""
                is ApiKeyVerifyState.Valid -> "Valid"
                else -> "Verify"
            }
            val isVerified = verifyState is ApiKeyVerifyState.Valid
            Box(
                modifier = Modifier
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isVerified) mono.activePillFillBrush else mono.cardFillBrush
                    )
                    .border(
                        width = if (isVerified) 1.dp else 0.9.dp,
                        color = if (isVerified) mono.fg else mono.fieldBorder,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .clickable(enabled = !isChecking) { onVerify() }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        color = mono.fg,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isVerified) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Verified",
                                tint = mono.activePillFg,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Text(
                            text = buttonLabel,
                            color = if (isVerified) mono.activePillFg else mono.fg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        when (verifyState) {
            is ApiKeyVerifyState.Idle, is ApiKeyVerifyState.Checking -> Unit
            is ApiKeyVerifyState.Valid -> {
                val accent = if (mono.isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
                Spacer(Modifier.height(5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = accent, modifier = Modifier.size(14.dp))
                    Text(verifyState.message, color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            is ApiKeyVerifyState.Invalid -> {
                val accent = if (mono.isDark) Color(0xFFF87171) else Color(0xFFB91C1C)
                Spacer(Modifier.height(5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = accent, modifier = Modifier.size(14.dp))
                    Text(verifyState.message, color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            is ApiKeyVerifyState.Warning -> {
                val accent = if (mono.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
                Spacer(Modifier.height(5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.Info, null, tint = accent, modifier = Modifier.size(14.dp))
                    Text(verifyState.message, color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

