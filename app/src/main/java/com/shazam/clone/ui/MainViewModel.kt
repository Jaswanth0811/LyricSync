package com.shazam.clone.ui

import android.app.Application
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shazam.clone.data.AppReleaseInfo
import com.shazam.clone.data.AppUpdater
import com.shazam.clone.data.CatalogRepository
import com.shazam.clone.data.SongInfoRepository
import com.shazam.clone.data.Storage
import com.shazam.clone.data.UpdateCheckResult
import com.shazam.clone.lyrics.LyricsRepository
import com.shazam.clone.lyrics.LyricsSearchUpdate
import com.shazam.clone.lyrics.LyricsTransformService
import com.shazam.clone.model.AppSettings
import com.shazam.clone.model.ArtistInfo
import com.shazam.clone.model.ArtistMember
import com.shazam.clone.model.ListeningState
import com.shazam.clone.model.LyricsResult
import com.shazam.clone.model.LyricsSourceConfig
import com.shazam.clone.model.LyricsSourceId
import com.shazam.clone.model.SongInfoData
import com.shazam.clone.model.TrackItem
import com.shazam.clone.recognition.AudioRecognitionEngine
import com.shazam.clone.recognition.PreviewAudioPlayer
import com.shazam.clone.recognition.RecognitionOutcome
import com.shazam.clone.recognition.YouTubeFullSongPlayer
import com.shazam.clone.ui.components.UpdateDialogPhase
import coil.imageLoader
import coil.request.ImageRequest
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class AppScreen {
    HOME,
    LIBRARY,
    CHARTS,
    SEARCH,
    TRACK_DETAIL,
    ARTIST_PROFILE,
    SETTINGS,
}

enum class TrackDetailMode {
    SONG,
    LYRICS,
}

data class MainUiState(
    val screen: AppScreen = AppScreen.HOME,
    val backStack: List<AppScreen> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val history: List<TrackItem> = emptyList(),
    val followedArtists: Set<String> = emptySet(),
    val charts: List<TrackItem> = emptyList(),
    val isLoadingCharts: Boolean = false,
    val searchResults: List<TrackItem> = emptyList(),
    val isSearching: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val listeningState: ListeningState = ListeningState.IDLE,
    val listeningStatusText: String = "Listening for music",
    val micAmplitude: Float = 0f,
    val recognitionError: String? = null,
    val activeTrack: TrackItem? = null,
    val detailMode: TrackDetailMode = TrackDetailMode.SONG,
    val lyricsState: LyricsSearchUpdate = LyricsSearchUpdate(),
    val songInfo: SongInfoData? = null,
    val artistProfileStack: List<ArtistInfo> = emptyList(),
    val romanizedLines: List<String>? = null,
    val translatedLines: List<String>? = null,
    val isTransformingLyrics: Boolean = false,
    val livePositionMs: Long = 0L,
    val isLiveSynced: Boolean = false,
    val isLiveClockRunning: Boolean = false,
    val isResyncing: Boolean = false,
    val resyncStatusMessage: String? = null,
    val relatedTracks: List<TrackItem> = emptyList(),
    val showLyricsSourcesDialog: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val updateStatusMessage: String? = null,
    val availableUpdate: AppReleaseInfo? = null,
    val updateDialogPhase: UpdateDialogPhase = UpdateDialogPhase.Ready,
    val downloadedUpdateFile: File? = null,
    val showUpdateDialog: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = Storage(application)
    private val recognitionEngine = AudioRecognitionEngine()
    private val lyricsRepository = LyricsRepository(storage)
    private val transformService = LyricsTransformService(storage)
    val previewPlayer = PreviewAudioPlayer()
    val youtubePlayer = YouTubeFullSongPlayer(application)

    private var listenJob: Job? = null
    private var resyncJob: Job? = null
    private var lyricsJob: Job? = null
    private var transformJob: Job? = null
    private var relatedJob: Job? = null
    private var songInfoJob: Job? = null
    private var memberProfileJob: Job? = null
    private var preloadMembersJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var liveClockJob: Job? = null
    private val preloadedMemberKeys = mutableSetOf<String>()
    private val preloadedImageUrls = mutableSetOf<String>()

    // Wall-clock anchor for real-time song-synced lyrics (even without playing the 30s preview!)
    private var clockBaseOffsetMs: Long = 0L
    private var clockStartElapsedMs: Long = 0L

    private val _uiState = MutableStateFlow(
        MainUiState(
            settings = storage.loadSettings(),
            history = storage.loadHistory(),
            followedArtists = storage.loadFollowedArtists(),
            recentSearches = storage.loadRecentSearches(),
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        loadCharts(_uiState.value.settings.chartCountryCode)
        checkForUpdates(manual = false)
    }

    fun navigateTo(target: AppScreen) {
        _uiState.update { state ->
            if (state.screen == target) state
            else state.copy(backStack = state.backStack + state.screen, screen = target)
        }
        if (target == AppScreen.CHARTS && _uiState.value.charts.isEmpty()) {
            loadCharts(_uiState.value.settings.chartCountryCode)
        }
    }

    fun navigateBack(): Boolean {
        val current = _uiState.value
        if (current.screen == AppScreen.ARTIST_PROFILE && current.artistProfileStack.size > 1) {
            memberProfileJob?.cancel()
            _uiState.update { it.copy(artistProfileStack = it.artistProfileStack.dropLast(1)) }
            return true
        }
        val stack = current.backStack
        if (stack.isEmpty()) return false
        val prev = stack.last()
        if (current.screen == AppScreen.TRACK_DETAIL && prev != AppScreen.TRACK_DETAIL && prev != AppScreen.ARTIST_PROFILE) {
            stopLiveClock()
            youtubePlayer.pause()
        }
        _uiState.update {
            it.copy(
                screen = prev,
                backStack = stack.dropLast(1),
                artistProfileStack = if (current.screen == AppScreen.ARTIST_PROFILE) emptyList() else it.artistProfileStack,
            )
        }
        return true
    }

    fun openArtistProfile() {
        val info = _uiState.value.songInfo?.artistInfo ?: return
        _uiState.update { state ->
            state.copy(
                artistProfileStack = listOf(info),
                backStack = if (state.screen == AppScreen.ARTIST_PROFILE) state.backStack else state.backStack + state.screen,
                screen = AppScreen.ARTIST_PROFILE,
            )
        }
    }

    fun openMemberProfile(member: ArtistMember) {
        memberProfileJob?.cancel()
        val parentGroup = _uiState.value.artistProfileStack.firstOrNull()?.name
            ?: _uiState.value.songInfo?.artistInfo?.name.orEmpty()
        val cached = SongInfoRepository.getCachedArtistProfile(member.name, member.mbArtistId)
        val seeded = cached ?: ArtistInfo(
            name = member.name,
            type = "Person",
            memberRole = member.role.takeIf {
                it.isNotBlank() && !it.equals("original", ignoreCase = true) && !it.equals("founder", ignoreCase = true)
            }.orEmpty(),
            imageUrl = member.imageUrl,
            heroImageUrl = member.imageUrl,
            mbArtistId = member.mbArtistId,
            members = emptyList(),
            verified = member.mbArtistId.isNotBlank(),
        )
        _uiState.update { state ->
            state.copy(
                artistProfileStack = state.artistProfileStack + seeded,
                screen = AppScreen.ARTIST_PROFILE,
            )
        }
        if (cached != null && cached.bio.isNotBlank()) {
            enqueueImageUrls(listOf(cached.imageUrl, cached.heroImageUrl))
            return
        }
        val targetIndex = _uiState.value.artistProfileStack.lastIndex
        memberProfileJob = viewModelScope.launch {
            SongInfoRepository.fetchArtistProfile(
                memberName = member.name,
                knownMbArtistId = member.mbArtistId,
                initialImageUrl = member.imageUrl,
                initialRole = member.role,
                groupName = parentGroup,
                onProgress = { updated ->
                    _uiState.update { st ->
                        if (targetIndex in st.artistProfileStack.indices &&
                            st.artistProfileStack[targetIndex].name.equals(member.name, ignoreCase = true)
                        ) {
                            val mutable = st.artistProfileStack.toMutableList()
                            mutable[targetIndex] = updated
                            st.copy(artistProfileStack = mutable)
                        } else st
                    }
                },
            )
        }
    }

    fun toggleFollowArtist(artistName: String) {
        val key = artistName.trim().lowercase()
        if (key.isBlank()) return
        val currentlyFollowed = key in _uiState.value.followedArtists
        val updated = storage.setArtistFollowed(artistName, !currentlyFollowed)
        _uiState.update { it.copy(followedArtists = updated) }
        vibrate(25L)
    }

    fun startListening() {
        if (listenJob?.isActive == true) return
        vibrate(35L)
        _uiState.update {
            it.copy(
                listeningState = ListeningState.LISTENING,
                listeningStatusText = "Listening for music",
                recognitionError = null,
                micAmplitude = 0f,
            )
        }

        listenJob = viewModelScope.launch {
            val longSync = _uiState.value.settings.longSyncEnabled
            do {
                val settings = _uiState.value.settings
                val outcome = recognitionEngine.listenAndRecognize(
                    engine = settings.recognitionEngine,
                    auddApiToken = settings.auddApiToken,
                    onAmplitude = { amp -> _uiState.update { it.copy(micAmplitude = amp) } },
                    onPhase = { phase ->
                        val nextState = when {
                            phase.contains("Expanding", ignoreCase = true) ||
                                phase.contains("Last chance", ignoreCase = true) -> ListeningState.EXPANDING
                            phase.contains("Searching", ignoreCase = true) ||
                                phase.contains("Identifying", ignoreCase = true) -> ListeningState.SEARCHING
                            else -> ListeningState.LISTENING
                        }
                        _uiState.update { it.copy(listeningState = nextState, listeningStatusText = phase) }
                    },
                )

                when (outcome) {
                    is RecognitionOutcome.Matched -> {
                        vibrate(80L)
                        addToHistory(outcome.track)
                        _uiState.update { it.copy(listeningState = ListeningState.MATCHED, micAmplitude = 0f) }
                        openTrack(outcome.track, fromRecognition = true)
                        delay(350L)
                        _uiState.update { it.copy(listeningState = ListeningState.IDLE) }
                        return@launch
                    }
                    is RecognitionOutcome.NoMatch -> {
                        if (longSync && _uiState.value.settings.longSyncEnabled && isActive) {
                            _uiState.update {
                                it.copy(
                                    listeningState = ListeningState.LISTENING,
                                    listeningStatusText = "Long Sync listening...",
                                )
                            }
                            delay(800L)
                        } else {
                            _uiState.update { it.copy(listeningState = ListeningState.NO_MATCH, micAmplitude = 0f) }
                            return@launch
                        }
                    }
                    is RecognitionOutcome.Error -> {
                        _uiState.update {
                            it.copy(
                                listeningState = ListeningState.ERROR,
                                recognitionError = outcome.message,
                                micAmplitude = 0f,
                            )
                        }
                        return@launch
                    }
                }
            } while (longSync && _uiState.value.settings.longSyncEnabled && isActive)
        }
    }

    fun cancelListening() {
        listenJob?.cancel()
        listenJob = null
        _uiState.update {
            it.copy(listeningState = ListeningState.IDLE, micAmplitude = 0f, recognitionError = null)
        }
    }

    /**
     * Long Sync: continuously listens on Home until one song matches, then opens it with live lyrics.
     */
    fun toggleLongSync() {
        val next = !_uiState.value.settings.longSyncEnabled
        updateSettings(_uiState.value.settings.copy(longSyncEnabled = next))
        vibrate(40L)
        if (!next && listenJob?.isActive == true) {
            cancelListening()
        }
    }

    /**
     * Auto Sync: continuous background microphone foreground service posting matched songs in notifications.
     */
    fun toggleAutoSync() {
        val app = getApplication<Application>()
        val running = com.shazam.clone.service.AutoSyncService.isRunning.value
        vibrate(50L)
        if (running) {
            com.shazam.clone.service.AutoSyncService.stop(app)
            updateSettings(_uiState.value.settings.copy(autoSyncEnabled = false))
        } else {
            cancelListening()
            com.shazam.clone.service.AutoSyncService.start(app)
            updateSettings(_uiState.value.settings.copy(autoSyncEnabled = true))
        }
    }

    fun refreshHistory() {
        _uiState.update { it.copy(history = storage.loadHistory()) }
    }

    fun openTrack(track: TrackItem, fromRecognition: Boolean = false) {
        previewPlayer.stop()
        youtubePlayer.stop()
        stopLiveClock()

        val initialMode = if (fromRecognition) TrackDetailMode.LYRICS else TrackDetailMode.SONG
        _uiState.update {
            it.copy(
                activeTrack = track,
                detailMode = initialMode,
                lyricsState = LyricsSearchUpdate(),
                songInfo = SongInfoRepository.seedImmediate(track),
                romanizedLines = null,
                translatedLines = null,
                isTransformingLyrics = false,
                relatedTracks = emptyList(),
                livePositionMs = 0L,
                isLiveSynced = false,
                isLiveClockRunning = false,
                backStack = if (it.screen == AppScreen.TRACK_DETAIL) it.backStack else it.backStack + it.screen,
                screen = AppScreen.TRACK_DETAIL,
            )
        }

        // Start real-time LIVE SONG SYNC clock immediately if this track was captured from the mic!
        if (fromRecognition && track.hasLiveSyncAnchor) {
            startLiveClock(
                baseOffsetMs = (track.recognizedOffsetSec * 1000.0).toLong(),
                anchorElapsedMs = track.recognizedAnchorElapsedMs,
                isLiveCapture = true,
            )
        }

        viewModelScope.launch {
            val enriched = CatalogRepository.enrichTrack(track)
            if (_uiState.value.activeTrack?.id == track.id) {
                // Keep the original live sync anchor intact after metadata enrichment
                val merged = enriched.copy(
                    recognizedOffsetSec = track.recognizedOffsetSec,
                    recognizedAnchorElapsedMs = track.recognizedAnchorElapsedMs,
                )
                _uiState.update { it.copy(activeTrack = merged) }
                if (fromRecognition) {
                    updateHistoryItem(merged)
                } else {
                    // Song mode plays full song strictly from YouTube Music / YouTube API
                    youtubePlayer.prepare(merged, autoPlay = _uiState.value.settings.autoPlayPreview)
                }
                fetchLyricsFor(merged)
                fetchRelatedFor(merged)
                fetchSongInfoFor(merged)
            }
        }
    }

    fun setDetailMode(mode: TrackDetailMode) {
        if (_uiState.value.detailMode == mode) return
        _uiState.update { it.copy(detailMode = mode) }
        val track = _uiState.value.activeTrack
        if (mode == TrackDetailMode.LYRICS) {
            // Pause in-app playback so outsource audio sync has clean silence
            youtubePlayer.pause()
            previewPlayer.stop()
        } else {
            // Pause outsource live clock and prepare YouTube Music full song
            stopLiveClock()
            if (track != null) {
                youtubePlayer.prepare(track, autoPlay = false)
            }
        }
    }

    fun toggleYouTubeSong(track: TrackItem) {
        previewPlayer.stop()
        stopLiveClock()
        if (_uiState.value.detailMode != TrackDetailMode.SONG) {
            _uiState.update { it.copy(detailMode = TrackDetailMode.SONG) }
        }
        youtubePlayer.toggle(track)
    }

    fun retryYouTubeSong(track: TrackItem) {
        previewPlayer.stop()
        stopLiveClock()
        if (_uiState.value.detailMode != TrackDetailMode.SONG) {
            _uiState.update { it.copy(detailMode = TrackDetailMode.SONG) }
        }
        youtubePlayer.retry(track)
    }

    private fun fetchSongInfoFor(track: TrackItem, forceRefresh: Boolean = false) {
        songInfoJob?.cancel()
        preloadMembersJob?.cancel()
        if (forceRefresh) {
            preloadedMemberKeys.clear()
            preloadedImageUrls.clear()
        }
        songInfoJob = viewModelScope.launch {
            val knownIsrc = _uiState.value.lyricsState.winner?.isrc.orEmpty()
            SongInfoRepository.fetchSongInfo(
                track = track,
                settings = _uiState.value.settings,
                knownIsrc = knownIsrc,
                forceRefresh = forceRefresh,
                onProgress = { info ->
                    if (_uiState.value.activeTrack?.id == track.id) {
                        val existingMembers = _uiState.value.songInfo?.artistInfo?.members.orEmpty()
                        val mergedMembers = info.artistInfo.members.map { m ->
                            val prevImg = existingMembers.firstOrNull {
                                it.name.equals(m.name, ignoreCase = true) && it.imageUrl.isNotBlank()
                            }?.imageUrl.orEmpty()
                            if (m.imageUrl.isBlank() && prevImg.isNotBlank()) m.copy(imageUrl = prevImg) else m
                        }
                        val mergedInfo = info.copy(
                            artistInfo = info.artistInfo.copy(members = mergedMembers)
                        )
                        _uiState.update { st ->
                            val syncedStack = if (st.artistProfileStack.size == 1 &&
                                st.artistProfileStack.first().name.equals(mergedInfo.artistInfo.name, ignoreCase = true)
                            ) {
                                listOf(mergedInfo.artistInfo)
                            } else {
                                st.artistProfileStack
                            }
                            st.copy(songInfo = mergedInfo, artistProfileStack = syncedStack)
                        }
                        // Pre-cache hero + avatar images immediately while song plays
                        val artist = mergedInfo.artistInfo
                        enqueueImageUrls(
                            listOf(artist.imageUrl, artist.heroImageUrl) +
                                artist.members.map { it.imageUrl }
                        )
                        // Automatically preload ALL group members' full profiles in the background!
                        if (artist.members.isNotEmpty()) {
                            preloadMembersInBackground(track.id, artist)
                        }
                    }
                },
            )
        }
    }

    private fun enqueueImageUrls(urls: List<String>) {
        val ctx = getApplication<Application>()
        val loader = ctx.imageLoader
        urls.forEach { raw ->
            val url = raw.trim()
            if (!url.startsWith("http") || url.contains(".svg", ignoreCase = true)) return@forEach
            if (!preloadedImageUrls.add(url)) return@forEach
            val req = ImageRequest.Builder(ctx)
                .data(url)
                .allowHardware(true)
                .build()
            loader.enqueue(req)
        }
    }

    private fun preloadMembersInBackground(trackId: String, groupArtist: ArtistInfo) {
        val pending = groupArtist.members.filter { m ->
            val key = "${groupArtist.name.lowercase()}::${m.name.lowercase()}"
            preloadedMemberKeys.add(key)
        }
        if (pending.isEmpty()) return
        val sem = Semaphore(1)
        viewModelScope.launch {
            pending.forEach { member ->
                launch {
                    sem.withPermit {
                        if (_uiState.value.activeTrack?.id != trackId) return@withPermit
                        val profile = runCatching {
                            SongInfoRepository.fetchArtistProfile(
                                memberName = member.name,
                                knownMbArtistId = member.mbArtistId,
                                initialImageUrl = member.imageUrl,
                                initialRole = member.role,
                                groupName = groupArtist.name,
                            )
                        }.getOrNull() ?: return@withPermit

                        // Pre-cache portrait and hero photos into Coil memory/disk cache
                        enqueueImageUrls(listOf(profile.imageUrl, profile.heroImageUrl))

                        // Backfill missing member avatar photo (fixes disambiguated names like Jin, RM, V!)
                        val bestPhoto = profile.imageUrl.ifBlank { profile.heroImageUrl }
                        if (bestPhoto.isNotBlank() && _uiState.value.activeTrack?.id == trackId) {
                            _uiState.update { st ->
                                val curSongInfo = st.songInfo ?: return@update st
                                val curMembers = curSongInfo.artistInfo.members
                                val updatedMembers = curMembers.map { cm ->
                                    if (cm.name.equals(member.name, ignoreCase = true) && cm.imageUrl.isBlank()) {
                                        cm.copy(imageUrl = bestPhoto)
                                    } else cm
                                }
                                if (updatedMembers == curMembers) return@update st
                                val newArtistInfo = curSongInfo.artistInfo.copy(members = updatedMembers)
                                val newStack = if (st.artistProfileStack.isNotEmpty() &&
                                    st.artistProfileStack.first().name.equals(groupArtist.name, ignoreCase = true)
                                ) {
                                    listOf(st.artistProfileStack.first().copy(members = updatedMembers)) +
                                        st.artistProfileStack.drop(1)
                                } else st.artistProfileStack
                                st.copy(
                                    songInfo = curSongInfo.copy(artistInfo = newArtistInfo),
                                    artistProfileStack = newStack,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun refreshSongInfo() {
        _uiState.value.activeTrack?.let { fetchSongInfoFor(it, forceRefresh = true) }
    }

    private fun startLiveClock(
        baseOffsetMs: Long,
        anchorElapsedMs: Long = SystemClock.elapsedRealtime(),
        isLiveCapture: Boolean = true,
    ) {
        liveClockJob?.cancel()
        clockBaseOffsetMs = baseOffsetMs.coerceAtLeast(0L)
        clockStartElapsedMs = anchorElapsedMs
        val initialPos = (clockBaseOffsetMs + (SystemClock.elapsedRealtime() - clockStartElapsedMs)).coerceAtLeast(0L)
        _uiState.update {
            it.copy(
                livePositionMs = initialPos,
                isLiveSynced = isLiveCapture,
                isLiveClockRunning = true,
            )
        }
        liveClockJob = viewModelScope.launch {
            while (isActive) {
                val nowPos = (clockBaseOffsetMs + (SystemClock.elapsedRealtime() - clockStartElapsedMs)).coerceAtLeast(0L)
                val maxDur = _uiState.value.activeTrack?.durationMs ?: 0L
                val clamped = if (maxDur > 0L) nowPos.coerceAtMost(maxDur) else nowPos
                _uiState.update { it.copy(livePositionMs = clamped) }
                if (maxDur > 0L && nowPos >= maxDur) {
                    _uiState.update { it.copy(isLiveClockRunning = false) }
                    break
                }
                delay(36L) // ~28 Hz smooth syllable sweep
            }
        }
    }

    private fun stopLiveClock() {
        liveClockJob?.cancel()
        liveClockJob = null
        _uiState.update { it.copy(isLiveClockRunning = false) }
    }

    fun toggleLiveClock() {
        if (_uiState.value.isLiveClockRunning) {
            stopLiveClock()
        } else {
            val currentPos = _uiState.value.livePositionMs
            startLiveClock(
                baseOffsetMs = currentPos,
                anchorElapsedMs = SystemClock.elapsedRealtime(),
                isLiveCapture = _uiState.value.isLiveSynced,
            )
        }
    }

    fun seekManualOrLive(targetMs: Long) {
        startLiveClock(
            baseOffsetMs = targetMs.coerceAtLeast(0L),
            anchorElapsedMs = SystemClock.elapsedRealtime(),
            isLiveCapture = _uiState.value.isLiveSynced,
        )
    }

    fun resyncToCapturedLive() {
        if (resyncJob?.isActive == true) return
        val currentTrack = _uiState.value.activeTrack ?: return
        previewPlayer.stop()
        youtubePlayer.pause()
        vibrate(25L)
        _uiState.update {
            it.copy(
                isResyncing = true,
                resyncStatusMessage = "Listening to recheck song...",
            )
        }

        resyncJob = viewModelScope.launch {
            val settings = _uiState.value.settings
            val outcome = recognitionEngine.listenAndRecognize(
                engine = settings.recognitionEngine,
                auddApiToken = settings.auddApiToken,
                onAmplitude = { amp -> _uiState.update { it.copy(micAmplitude = amp) } },
                onPhase = { phase ->
                    _uiState.update { it.copy(resyncStatusMessage = phase) }
                },
                maxSeconds = 7,
                isResync = true,
            )

            when (outcome) {
                is RecognitionOutcome.Matched -> {
                    vibrate(65L)
                    val matched = outcome.track
                    val sameSong = matched.title.equals(currentTrack.title, ignoreCase = true) &&
                        matched.artist.substringBefore(",").trim()
                            .equals(currentTrack.artist.substringBefore(",").trim(), ignoreCase = true)

                    if (sameSong) {
                        val updatedTrack = currentTrack.copy(
                            recognizedOffsetSec = matched.recognizedOffsetSec,
                            recognizedAnchorElapsedMs = matched.recognizedAnchorElapsedMs,
                        )
                        _uiState.update {
                            it.copy(
                                activeTrack = updatedTrack,
                                isResyncing = false,
                                resyncStatusMessage = "Re-synced to ${formatQuickMs((matched.recognizedOffsetSec * 1000.0).toLong())}!",
                            )
                        }
                        updateHistoryItem(updatedTrack)
                        startLiveClock(
                            baseOffsetMs = (matched.recognizedOffsetSec * 1000.0).toLong(),
                            anchorElapsedMs = matched.recognizedAnchorElapsedMs,
                            isLiveCapture = true,
                        )
                        delay(2200L)
                        _uiState.update { it.copy(resyncStatusMessage = null) }
                    } else {
                        // A different song is playing now — switch seamlessly and start live lyrics!
                        addToHistory(matched)
                        _uiState.update {
                            it.copy(
                                isResyncing = false,
                                resyncStatusMessage = "Switched to ${matched.title}",
                            )
                        }
                        openTrack(matched, fromRecognition = true)
                        delay(2200L)
                        _uiState.update { it.copy(resyncStatusMessage = null) }
                    }
                }
                is RecognitionOutcome.NoMatch -> {
                    _uiState.update {
                        it.copy(
                            isResyncing = false,
                            resyncStatusMessage = "Couldn't hear song — keeping sync",
                        )
                    }
                    delay(2600L)
                    _uiState.update { it.copy(resyncStatusMessage = null) }
                }
                is RecognitionOutcome.Error -> {
                    _uiState.update {
                        it.copy(
                            isResyncing = false,
                            resyncStatusMessage = outcome.message,
                        )
                    }
                    delay(2600L)
                    _uiState.update { it.copy(resyncStatusMessage = null) }
                }
            }
        }
    }

    private fun formatQuickMs(ms: Long): String {
        val s = (ms / 1000L).coerceAtLeast(0L)
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    private var userPickedSource: LyricsSourceId? = null

    private fun fetchLyricsFor(track: TrackItem, forcedSource: LyricsSourceId? = null) {
        lyricsJob?.cancel()
        if (forcedSource == null) {
            userPickedSource = null
        }
        lyricsJob = viewModelScope.launch {
            var lastTransformedSignature = ""
            lyricsRepository.resolveLyrics(
                track = track,
                settings = _uiState.value.settings,
                forcedSource = forcedSource,
                onProgress = { update ->
                    if (_uiState.value.activeTrack?.id == track.id) {
                        val merged = if (forcedSource != null && _uiState.value.lyricsState.alternatives.isNotEmpty()) {
                            update.copy(alternatives = _uiState.value.lyricsState.alternatives + update.alternatives)
                        } else {
                            val locked = userPickedSource?.let { update.alternatives[it] }
                            if (locked != null) update.copy(winner = locked) else update
                        }
                        _uiState.update { it.copy(lyricsState = merged) }

                        val w = merged.winner
                        if (w != null) {
                            val sig = "${w.source.id}::${w.lines.size}"
                            if (sig != lastTransformedSignature) {
                                lastTransformedSignature = sig
                                refreshTransforms(track, w)
                            }
                        }
                    }
                },
            )
        }
    }

    private fun refreshTransforms(track: TrackItem, result: LyricsResult) {
        transformJob?.cancel()
        val settings = _uiState.value.settings
        val needRm = settings.showRomanization && transformService.needsRomanization(result)
        val needTr = settings.showTranslation
        if (!needRm && !needTr) {
            _uiState.update { it.copy(romanizedLines = null, translatedLines = null, isTransformingLyrics = false) }
            return
        }
        // Immediately expose any official embedded TTML transliterations/translations before network fallback
        val instantRm = if (needRm) transformService.embeddedRomanization(result) else null
        val instantTr = if (needTr) transformService.embeddedTranslation(result, settings.translationLanguageCode) else null
        _uiState.update {
            it.copy(
                romanizedLines = instantRm,
                translatedLines = instantTr,
                isTransformingLyrics = true,
            )
        }
        transformJob = viewModelScope.launch {
            val rmJob = if (needRm) {
                launch {
                    val rm = transformService.romanize(track.cacheKey, result)
                    if (_uiState.value.activeTrack?.id == track.id && _uiState.value.lyricsState.winner?.source == result.source) {
                        _uiState.update { it.copy(romanizedLines = rm ?: instantRm) }
                    }
                }
            } else null
            val trJob = if (needTr) {
                launch {
                    val tr = transformService.translate(
                        trackKey = track.cacheKey,
                        result = result,
                        targetLangCode = settings.translationLanguageCode,
                        geminiApiKey = settings.geminiApiKey,
                    )
                    if (_uiState.value.activeTrack?.id == track.id && _uiState.value.lyricsState.winner?.source == result.source) {
                        _uiState.update { it.copy(translatedLines = tr ?: instantTr) }
                    }
                }
            } else null
            rmJob?.join()
            trJob?.join()
            _uiState.update { it.copy(isTransformingLyrics = false) }
        }
    }

    fun toggleRomanization() {
        val next = !_uiState.value.settings.showRomanization
        val updated = _uiState.value.settings.copy(showRomanization = next)
        updateSettings(updated)
    }

    fun toggleTranslation() {
        val next = !_uiState.value.settings.showTranslation
        val updated = _uiState.value.settings.copy(showTranslation = next)
        updateSettings(updated)
    }

    private fun fetchRelatedFor(track: TrackItem) {
        relatedJob?.cancel()
        relatedJob = viewModelScope.launch {
            val rel = CatalogRepository.fetchRelatedTracks(track.artist, track.title)
            if (_uiState.value.activeTrack?.id == track.id) {
                _uiState.update { it.copy(relatedTracks = rel) }
            }
        }
    }

    fun selectLyricsSource(sourceId: LyricsSourceId) {
        userPickedSource = sourceId
        val alt = _uiState.value.lyricsState.alternatives[sourceId]
        val track = _uiState.value.activeTrack
        if (alt != null && track != null) {
            _uiState.update { it.copy(lyricsState = it.lyricsState.copy(winner = alt), romanizedLines = null, translatedLines = null) }
            refreshTransforms(track, alt)
        } else if (track != null) {
            fetchLyricsFor(track, forcedSource = sourceId)
        }
    }

    fun retryLyrics() {
        userPickedSource = null
        _uiState.value.activeTrack?.let { fetchLyricsFor(it) }
    }

    fun showLyricsSourcesDialog(show: Boolean) {
        _uiState.update { it.copy(showLyricsSourcesDialog = show) }
    }

    fun saveLyricsSources(sources: List<LyricsSourceConfig>, prioritizeSyllable: Boolean) {
        val updated = _uiState.value.settings.copy(
            lyricsSources = sources,
            prioritizeSyllableLyrics = prioritizeSyllable,
        )
        updateSettings(updated)
        if (_uiState.value.screen == AppScreen.TRACK_DETAIL) {
            _uiState.value.activeTrack?.let { fetchLyricsFor(it) }
        }
    }

    fun updateSettings(settings: AppSettings) {
        val prevCountry = _uiState.value.settings.chartCountryCode
        val prevLang = _uiState.value.settings.translationLanguageCode
        val prevTr = _uiState.value.settings.showTranslation
        val prevRm = _uiState.value.settings.showRomanization
        val prevGemini = _uiState.value.settings.geminiApiKey
        storage.saveSettings(settings)
        _uiState.update { it.copy(settings = settings) }
        if (settings.chartCountryCode != prevCountry) {
            loadCharts(settings.chartCountryCode)
        }
        if (settings.translationLanguageCode != prevLang ||
            settings.showTranslation != prevTr ||
            settings.showRomanization != prevRm ||
            (settings.showTranslation && settings.geminiApiKey.trim() != prevGemini.trim())
        ) {
            val track = _uiState.value.activeTrack
            val win = _uiState.value.lyricsState.winner
            if (track != null && win != null) refreshTransforms(track, win)
        }
    }

    fun loadCharts(countryCode: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingCharts = true) }
            val items = CatalogRepository.fetchTopCharts(countryCode, limit = 30)
            _uiState.update { it.copy(charts = items, isLoadingCharts = false) }
        }
    }

    fun selectChartRegion(code: String) {
        updateSettings(_uiState.value.settings.copy(chartCountryCode = code))
    }

    fun search(query: String) {
        if (query.isBlank()) return
        val recent = (listOf(query) + _uiState.value.recentSearches.filterNot { it.equals(query, ignoreCase = true) }).take(10)
        storage.saveRecentSearches(recent)
        _uiState.update { it.copy(isSearching = true, recentSearches = recent) }
        viewModelScope.launch {
            val res = CatalogRepository.searchTracks(query, limit = 25)
            _uiState.update { it.copy(searchResults = res, isSearching = false) }
        }
    }

    fun toggleSaveActiveTrack() {
        val track = _uiState.value.activeTrack ?: return
        val exists = _uiState.value.history.any { it.id == track.id }
        if (exists) deleteFromHistory(track) else addToHistory(track)
    }

    private fun addToHistory(track: TrackItem) {
        val next = (listOf(track) + _uiState.value.history.filterNot {
            it.title.equals(track.title, ignoreCase = true) && it.artist.equals(track.artist, ignoreCase = true)
        }).take(250)
        storage.saveHistory(next)
        _uiState.update { it.copy(history = next) }
    }

    private fun updateHistoryItem(track: TrackItem) {
        val next = _uiState.value.history.map { if (it.id == track.id) track else it }
        storage.saveHistory(next)
        _uiState.update { it.copy(history = next) }
    }

    fun deleteFromHistory(track: TrackItem) {
        val next = _uiState.value.history.filterNot { it.id == track.id }
        storage.saveHistory(next)
        _uiState.update { it.copy(history = next) }
    }

    fun clearHistory() {
        storage.clearHistory()
        _uiState.update { it.copy(history = emptyList()) }
    }

    fun clearLyricsCache() {
        storage.clearLyricsCache()
    }

    fun togglePreview(track: TrackItem) {
        // Pause live song clock when user explicitly starts the 30s preview audio
        if (_uiState.value.isLiveClockRunning) {
            stopLiveClock()
        }
        if (track.previewUrl.isBlank()) {
            viewModelScope.launch {
                val enriched = CatalogRepository.enrichTrack(track)
                if (enriched.previewUrl.isNotBlank()) {
                    previewPlayer.toggle(track.id, enriched.previewUrl)
                }
            }
        } else {
            previewPlayer.toggle(track.id, track.previewUrl)
        }
    }

    private fun vibrate(ms: Long) {
        if (!_uiState.value.settings.hapticFeedback) return
        val ctx = getApplication<Application>()
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (ctx.getSystemService(Application.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Application.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(ms)
            }
        }
    }

    fun checkForUpdates(manual: Boolean) {
        if (updateCheckJob?.isActive == true) return
        updateCheckJob = viewModelScope.launch {
            if (manual) {
                _uiState.update { it.copy(isCheckingUpdate = true, updateStatusMessage = null) }
            }
            when (val res = AppUpdater.checkForUpdates()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = res.release,
                            updateDialogPhase = if (it.downloadedUpdateFile?.exists() == true &&
                                it.availableUpdate?.tagName == res.release.tagName
                            ) {
                                UpdateDialogPhase.ReadyToInstall
                            } else {
                                UpdateDialogPhase.Ready
                            },
                            updateStatusMessage = "Update available: v${res.release.versionName}",
                            showUpdateDialog = true,
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            updateStatusMessage = if (manual) "You're on the latest version (v${res.currentVersion})" else null,
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            updateStatusMessage = if (manual) res.message else null,
                        )
                    }
                }
            }
        }
    }

    fun startUpdateDownload() {
        val release = _uiState.value.availableUpdate ?: return
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateDialogPhase = UpdateDialogPhase.Downloading(
                        com.shazam.clone.data.UpdateDownloadProgress(0L, release.assetSizeBytes, 0L)
                    )
                )
            }
            val result = AppUpdater.downloadApk(
                context = getApplication(),
                release = release,
                onProgress = { progress ->
                    _uiState.update { st ->
                        if (st.updateDialogPhase is UpdateDialogPhase.Downloading) {
                            st.copy(updateDialogPhase = UpdateDialogPhase.Downloading(progress))
                        } else st
                    }
                },
            )
            result.onSuccess { file ->
                val canInstall = AppUpdater.canInstallPackages(getApplication())
                _uiState.update {
                    it.copy(
                        downloadedUpdateFile = file,
                        updateDialogPhase = if (canInstall) {
                            UpdateDialogPhase.ReadyToInstall
                        } else {
                            UpdateDialogPhase.NeedsInstallPermission
                        },
                    )
                }
                if (canInstall) {
                    AppUpdater.launchApkInstaller(getApplication(), file)
                }
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    _uiState.update {
                        it.copy(
                            updateDialogPhase = UpdateDialogPhase.Failed(
                                err.message ?: "Download failed. Please try again."
                            )
                        )
                    }
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update { it.copy(updateDialogPhase = UpdateDialogPhase.Ready) }
    }

    fun installDownloadedUpdate() {
        val file = _uiState.value.downloadedUpdateFile ?: return
        if (!file.exists()) {
            _uiState.update { it.copy(downloadedUpdateFile = null, updateDialogPhase = UpdateDialogPhase.Ready) }
            return
        }
        if (!AppUpdater.canInstallPackages(getApplication())) {
            _uiState.update { it.copy(updateDialogPhase = UpdateDialogPhase.NeedsInstallPermission) }
            return
        }
        AppUpdater.launchApkInstaller(getApplication(), file)
    }

    fun openInstallPermissionSettings() {
        AppUpdater.openInstallPermissionSettings(getApplication())
    }

    fun onResumeAfterInstallPermission() {
        val st = _uiState.value
        val file = st.downloadedUpdateFile ?: return
        if (st.updateDialogPhase is UpdateDialogPhase.NeedsInstallPermission &&
            file.exists() &&
            AppUpdater.canInstallPackages(getApplication())
        ) {
            _uiState.update { it.copy(updateDialogPhase = UpdateDialogPhase.ReadyToInstall) }
            AppUpdater.launchApkInstaller(getApplication(), file)
        }
    }

    fun dismissUpdateDialog() {
        if (_uiState.value.updateDialogPhase is UpdateDialogPhase.Downloading) return
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    override fun onCleared() {
        super.onCleared()
        listenJob?.cancel()
        resyncJob?.cancel()
        preloadMembersJob?.cancel()
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        liveClockJob?.cancel()
        previewPlayer.stop()
        youtubePlayer.release()
    }
}
