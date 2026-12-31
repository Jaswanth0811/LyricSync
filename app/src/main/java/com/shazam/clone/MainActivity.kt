package com.shazam.clone

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.shazam.clone.model.TrackItem
import com.shazam.clone.service.AutoSyncService
import com.shazam.clone.service.PopupOverlayService
import com.shazam.clone.ui.AppScreen
import com.shazam.clone.ui.MainViewModel
import com.shazam.clone.ui.components.LocalGlassBlur
import com.shazam.clone.ui.components.LyricsSourcesDialog
import com.shazam.clone.ui.components.UpdateDialog
import com.shazam.clone.ui.screens.ArtistProfileScreen
import com.shazam.clone.ui.screens.ArtistsScreen
import com.shazam.clone.ui.screens.ChartsScreen
import com.shazam.clone.ui.screens.HomeScreen
import com.shazam.clone.ui.screens.LibraryScreen
import com.shazam.clone.ui.screens.SearchScreen
import com.shazam.clone.ui.screens.SettingsScreen
import com.shazam.clone.ui.screens.TrackDetailScreen
import com.shazam.clone.ui.theme.ShazamTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val launchListenTrigger = mutableStateOf(false)
    private val launchPopupSetupTrigger = mutableStateOf(false)
    private val pendingOpenTrack = mutableStateOf<TrackItem?>(null)
    private val hasOverlayPermissionState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hasOverlayPermissionState.value = Settings.canDrawOverlays(this)
        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsState()
            val playback by viewModel.previewPlayer.state.collectAsState()
            val autoSyncRunning by AutoSyncService.isRunning.collectAsState()
            val hasOverlay by hasOverlayPermissionState
            var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

            ShazamTheme(themeMode = state.settings.themeMode) {

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        pendingAction?.invoke()
                    }
                    pendingAction = null
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    // Proceed whether granted or not (service still tracks in foreground)
                    pendingAction?.invoke()
                    pendingAction = null
                }

                fun withMicPermission(action: () -> Unit) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        action()
                    } else {
                        pendingAction = action
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                fun toggleAutoSyncWithPermissions() {
                    withMicPermission {
                        if (!autoSyncRunning && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val hasNotif = ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!hasNotif) {
                                pendingAction = { viewModel.toggleAutoSync() }
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                return@withMicPermission
                            }
                        }
                        viewModel.toggleAutoSync()
                    }
                }

                fun requestOverlayAndStartPopup(startAfterGrant: Boolean) {
                    withMicPermission {
                        if (Settings.canDrawOverlays(this@MainActivity)) {
                            hasOverlayPermissionState.value = true
                            if (startAfterGrant) {
                                PopupOverlayService.start(this@MainActivity)
                                moveTaskToBack(true)
                            }
                        } else {
                            val settingsIntent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName"),
                            )
                            startActivity(settingsIntent)
                        }
                    }
                }

                LaunchedEffect(launchListenTrigger.value) {
                    if (launchListenTrigger.value) {
                        launchListenTrigger.value = false
                        withMicPermission { viewModel.startListening() }
                    }
                }

                LaunchedEffect(launchPopupSetupTrigger.value) {
                    if (launchPopupSetupTrigger.value) {
                        launchPopupSetupTrigger.value = false
                        requestOverlayAndStartPopup(startAfterGrant = true)
                    }
                }

                LaunchedEffect(pendingOpenTrack.value) {
                    val track = pendingOpenTrack.value
                    if (track != null) {
                        pendingOpenTrack.value = null
                        viewModel.refreshHistory()
                        viewModel.openTrack(track, fromRecognition = track.hasLiveSyncAnchor)
                    }
                }

                BackHandler(enabled = state.backStack.isNotEmpty()) {
                    viewModel.navigateBack()
                }

                CompositionLocalProvider(LocalGlassBlur provides state.settings.glassBlurLevel) {
                Crossfade(
                    targetState = state.screen,
                    animationSpec = tween(220),
                    label = "screen_crossfade",
                ) { screen ->
                    when (screen) {
                        AppScreen.HOME -> {
                            val miniTrack = state.activeTrack ?: state.history.firstOrNull()
                            val isMiniPlaying = miniTrack != null &&
                                playback.trackId == miniTrack.id &&
                                playback.isPlaying
                            HomeScreen(
                                listeningState = state.listeningState,
                                statusText = state.listeningStatusText,
                                amplitude = state.micAmplitude,
                                longSyncEnabled = state.settings.longSyncEnabled,
                                autoSyncRunning = autoSyncRunning,
                                errorMessage = state.recognitionError,
                                miniTrack = miniTrack,
                                isMiniLiveSynced = miniTrack != null &&
                                    state.activeTrack?.id == miniTrack.id &&
                                    state.isLiveSynced,
                                isMiniPlaying = isMiniPlaying,
                                onTapShazam = { withMicPermission { viewModel.startListening() } },
                                onLongPressShazam = { toggleAutoSyncWithPermissions() },
                                onCancelListening = { viewModel.cancelListening() },
                                onToggleLongSync = { viewModel.toggleLongSync() },
                                onNavigate = { viewModel.navigateTo(it) },
                                onOpenSearch = { viewModel.navigateTo(AppScreen.SEARCH) },
                                onOpenSettings = { viewModel.navigateTo(AppScreen.SETTINGS) },
                                onOpenMiniTrack = { viewModel.openTrack(it) },
                                onToggleMiniPlay = { viewModel.togglePreview(it) },
                            )
                        }

                        AppScreen.LIBRARY -> LibraryScreen(
                            history = state.history,
                            playbackState = playback,
                            onNavigate = { viewModel.navigateTo(it) },
                            onOpenSearch = { viewModel.navigateTo(AppScreen.SEARCH) },
                            onOpenSettings = { viewModel.navigateTo(AppScreen.SETTINGS) },
                            onOpenTrack = { viewModel.openTrack(it) },
                            onTogglePreview = { viewModel.togglePreview(it) },
                            onDeleteTrack = { viewModel.deleteFromHistory(it) },
                        )

                        AppScreen.CHARTS -> ChartsScreen(
                            charts = state.charts,
                            isLoading = state.isLoadingCharts,
                            selectedCountryCode = state.settings.chartCountryCode,
                            onSelectRegion = { viewModel.selectChartRegion(it) },
                            onRefresh = { viewModel.loadCharts(state.settings.chartCountryCode) },
                            onNavigate = { viewModel.navigateTo(it) },
                            onOpenSearch = { viewModel.navigateTo(AppScreen.SEARCH) },
                            onOpenTrack = { viewModel.openTrack(it) },
                        )

                        AppScreen.ARTISTS -> ArtistsScreen(
                            history = state.history,
                            followedArtists = state.followedArtists,
                            onNavigate = { viewModel.navigateTo(it) },
                            onOpenSearch = { viewModel.navigateTo(AppScreen.SEARCH) },
                            onOpenSettings = { viewModel.navigateTo(AppScreen.SETTINGS) },
                            onOpenArtist = { name, artwork -> viewModel.openArtistByName(name, artwork) },
                        )

                        AppScreen.SEARCH -> SearchScreen(
                            results = state.searchResults,
                            isSearching = state.isSearching,
                            recentSearches = state.recentSearches,
                            playbackState = playback,
                            onSearch = { viewModel.search(it) },
                            onBack = { viewModel.navigateBack() },
                            onNavigate = { viewModel.navigateTo(it) },
                            onOpenTrack = { viewModel.openTrack(it) },
                            onTogglePreview = { viewModel.togglePreview(it) },
                        )

                        AppScreen.TRACK_DETAIL -> {
                            val track = state.activeTrack
                            if (track != null) {
                                val isSaved = state.history.any { it.id == track.id }
                                TrackDetailScreen(
                                    track = track,
                                    isSaved = isSaved,
                                    lyricsState = state.lyricsState,
                                    songInfo = state.songInfo,
                                    relatedTracks = state.relatedTracks,
                                    playbackState = playback,
                                    livePositionMs = state.livePositionMs,
                                    isLiveSynced = state.isLiveSynced,
                                    isLiveClockRunning = state.isLiveClockRunning,
                                    isResyncing = state.isResyncing,
                                    resyncStatusMessage = state.resyncStatusMessage,
                                    showRomanization = state.settings.showRomanization,
                                    showTranslation = state.settings.showTranslation,
                                    translationLangCode = state.settings.translationLanguageCode,
                                    romanizedLines = state.romanizedLines,
                                    translatedLines = state.translatedLines,
                                    isTransformingLyrics = state.isTransformingLyrics,
                                    onBack = { viewModel.navigateBack() },
                                    onToggleSave = { viewModel.toggleSaveActiveTrack() },
                                    onTogglePreview = { viewModel.togglePreview(it) },
                                    onSeekPreview = { viewModel.previewPlayer.seekTo(it) },
                                    onSeekManualOrLive = { viewModel.seekManualOrLive(it) },
                                    onToggleLiveClock = { viewModel.toggleLiveClock() },
                                    onResyncLive = { withMicPermission { viewModel.resyncToCapturedLive() } },
                                    onToggleRomanization = { viewModel.toggleRomanization() },
                                    onToggleTranslation = { viewModel.toggleTranslation() },
                                    onSelectLyricsSource = { viewModel.selectLyricsSource(it) },
                                    onOpenSourcesDialog = { viewModel.showLyricsSourcesDialog(true) },
                                    onRetryLyrics = { viewModel.retryLyrics() },
                                    onRefreshSongInfo = { viewModel.refreshSongInfo() },
                                    onOpenArtistProfile = { viewModel.openArtistProfile() },
                                    onOpenRelatedTrack = { viewModel.openTrack(it) },
                                )
                            } else {
                                viewModel.navigateBack()
                            }
                        }

                        AppScreen.ARTIST_PROFILE -> {
                            AnimatedContent(
                                targetState = state.artistProfileStack.size,
                                transitionSpec = {
                                    if (targetState > initialState) {
                                        (slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(240))) togetherWith
                                            fadeOut(tween(200))
                                    } else {
                                        fadeIn(tween(200)) togetherWith
                                            (slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)))
                                    }
                                },
                                label = "artist_stack_slide",
                            ) { stackSize ->
                                val artist = if (stackSize > 1) {
                                    state.artistProfileStack.getOrNull(stackSize - 1) ?: state.artistProfileStack.lastOrNull()
                                } else {
                                    state.artistProfileStack.lastOrNull() ?: state.songInfo?.artistInfo
                                }
                                if (artist != null) {
                                    androidx.compose.runtime.key(artist.name, artist.mbArtistId) {
                                        ArtistProfileScreen(
                                            artistInfo = artist,
                                            playbackState = playback,
                                            onBack = { viewModel.navigateBack() },
                                            onOpenMember = { viewModel.openMemberProfile(it) },
                                            onTogglePreview = { viewModel.togglePreview(it) },
                                            onOpenTrack = { viewModel.openTrack(it) },
                                        )
                                    }
                                } else {
                                    LaunchedEffect(Unit) { viewModel.navigateBack() }
                                }
                            }
                        }

                        AppScreen.SETTINGS -> SettingsScreen(
                            settings = state.settings,
                            autoSyncRunning = autoSyncRunning,
                            hasOverlayPermission = hasOverlay,
                            onBack = { viewModel.navigateBack() },
                            onOpenLyricsSources = { viewModel.showLyricsSourcesDialog(true) },
                            onUpdateSettings = { viewModel.updateSettings(it) },
                            onToggleAutoSync = { toggleAutoSyncWithPermissions() },
                            onRequestOverlayPermission = { requestOverlayAndStartPopup(startAfterGrant = false) },
                            onClearHistory = { viewModel.clearHistory() },
                            onClearLyricsCache = { viewModel.clearLyricsCache() },
                            isCheckingUpdate = state.isCheckingUpdate,
                            updateStatusMessage = state.updateStatusMessage,
                            onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                        )
                    }
                }

                if (state.showLyricsSourcesDialog) {
                    LyricsSourcesDialog(
                        initialSources = state.settings.lyricsSources,
                        initialPrioritizeSyllable = state.settings.prioritizeSyllableLyrics,
                        onDismiss = { viewModel.showLyricsSourcesDialog(false) },
                        onSave = { sources, prioritize ->
                            viewModel.saveLyricsSources(sources, prioritize)
                        },
                    )
                }

                val pendingUpdate = state.availableUpdate
                if (state.showUpdateDialog && pendingUpdate != null) {
                    UpdateDialog(
                        release = pendingUpdate,
                        phase = state.updateDialogPhase,
                        onStartDownload = { viewModel.startUpdateDownload() },
                        onCancelDownload = { viewModel.cancelUpdateDownload() },
                        onInstallNow = { viewModel.installDownloadedUpdate() },
                        onOpenPermissionSettings = { viewModel.openInstallPermissionSettings() },
                        onDismiss = { viewModel.dismissUpdateDialog() },
                    )
                }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasOverlayPermissionState.value = Settings.canDrawOverlays(this)
        viewModel.refreshHistory()
        viewModel.onResumeAfterInstallPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(ShazamTileService.EXTRA_START_LISTENING, false)) {
            launchListenTrigger.value = true
        }
        if (intent.getBooleanExtra(ShazamTileService.EXTRA_REQUEST_OVERLAY_AND_POPUP, false)) {
            launchPopupSetupTrigger.value = true
        }
        val title = intent.getStringExtra(EXTRA_OPEN_TRACK_TITLE)
        val artist = intent.getStringExtra(EXTRA_OPEN_TRACK_ARTIST)
        if (!title.isNullOrBlank() && !artist.isNullOrBlank()) {
            pendingOpenTrack.value = TrackItem(
                id = intent.getStringExtra(EXTRA_OPEN_TRACK_ID).orEmpty().ifBlank { "${title}_$artist" },
                title = title,
                artist = artist,
                album = intent.getStringExtra(EXTRA_OPEN_TRACK_ALBUM).orEmpty(),
                artworkUrl = intent.getStringExtra(EXTRA_OPEN_TRACK_ARTWORK).orEmpty(),
                previewUrl = intent.getStringExtra(EXTRA_OPEN_TRACK_PREVIEW).orEmpty(),
                durationMs = intent.getLongExtra(EXTRA_OPEN_TRACK_DURATION, 0L),
                genre = intent.getStringExtra(EXTRA_OPEN_TRACK_GENRE).orEmpty(),
                releaseDate = intent.getStringExtra(EXTRA_OPEN_TRACK_RELEASE).orEmpty(),
                isrc = intent.getStringExtra(EXTRA_OPEN_TRACK_ISRC).orEmpty(),
                shazamUrl = intent.getStringExtra(EXTRA_OPEN_TRACK_SHAZAM_URL).orEmpty(),
                appleMusicUrl = intent.getStringExtra(EXTRA_OPEN_TRACK_APPLE_URL).orEmpty(),
                recognizedOffsetSec = intent.getDoubleExtra(EXTRA_OPEN_TRACK_OFFSET_SEC, 0.0),
                recognizedAnchorElapsedMs = intent.getLongExtra(EXTRA_OPEN_TRACK_ANCHOR_ELAPSED, 0L),
            )
        }
    }

    companion object {
        const val EXTRA_OPEN_TRACK_ID = "extra_open_track_id"
        const val EXTRA_OPEN_TRACK_TITLE = "extra_open_track_title"
        const val EXTRA_OPEN_TRACK_ARTIST = "extra_open_track_artist"
        const val EXTRA_OPEN_TRACK_ALBUM = "extra_open_track_album"
        const val EXTRA_OPEN_TRACK_ARTWORK = "extra_open_track_artwork"
        const val EXTRA_OPEN_TRACK_PREVIEW = "extra_open_track_preview"
        const val EXTRA_OPEN_TRACK_DURATION = "extra_open_track_duration"
        const val EXTRA_OPEN_TRACK_GENRE = "extra_open_track_genre"
        const val EXTRA_OPEN_TRACK_RELEASE = "extra_open_track_release"
        const val EXTRA_OPEN_TRACK_ISRC = "extra_open_track_isrc"
        const val EXTRA_OPEN_TRACK_SHAZAM_URL = "extra_open_track_shazam_url"
        const val EXTRA_OPEN_TRACK_APPLE_URL = "extra_open_track_apple_url"
        const val EXTRA_OPEN_TRACK_OFFSET_SEC = "extra_open_track_offset_sec"
        const val EXTRA_OPEN_TRACK_ANCHOR_ELAPSED = "extra_open_track_anchor_elapsed"
    }
}
