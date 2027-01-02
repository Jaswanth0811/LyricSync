import SwiftUI
import UIKit

struct TrackDetailView: View {
    @EnvironmentObject private var vm: AppViewModel
    let track: TrackItem

    var body: some View {
        TrackDetailBody(ytPlayer: vm.youtubePlayer, track: track)
            .id(track.id)
    }
}

private struct TrackDetailBody: View {
    @EnvironmentObject private var vm: AppViewModel
    @ObservedObject var ytPlayer: YouTubeFullSongPlayer
    @Environment(\.colorScheme) private var colorScheme
    let track: TrackItem

    @State private var selectedTab: Int = 0 // 0 = LYRICS, 1 = INFO, 2 = RELATED
    @State private var showSourcesSheet = false
    @State private var showArtistSheet = false
    @State private var showOptionsMenu = false
    @State private var toastMsg: String? = nil

    @Namespace private var modeNS
    @Namespace private var tabNS

    private var inAppleFullScreen: Bool {
        selectedTab == 0 && vm.isFullScreenLyrics
    }

    private var isSongMode: Bool {
        vm.detailMode == .song
    }

    private var isSaved: Bool {
        vm.history.contains { $0.cacheKey == track.cacheKey }
    }

    private var ytState: YouTubePlaybackState {
        ytPlayer.state.trackId == track.id ? ytPlayer.state : YouTubePlaybackState()
    }

    private var effectivePosMs: Int {
        if isSongMode { return ytState.positionMs }
        return vm.currentPositionMs
    }

    private var effectiveDurMs: Int {
        if isSongMode {
            return ytState.durationMs > 0 ? ytState.durationMs : track.durationMs
        }
        return track.durationMs
    }

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        ZStack {
            if inAppleFullScreen {
                Color.black.ignoresSafeArea()
                if let url = URL(string: track.artworkUrl), !track.artworkUrl.isEmpty {
                    AsyncImage(url: url) { img in
                        img.resizable()
                            .aspectRatio(contentMode: .fill)
                            .saturation(1.22)
                            .blur(radius: 78)
                            .opacity(0.68)
                    } placeholder: { EmptyView() }
                    .ignoresSafeArea()
                }
                LinearGradient(
                    colors: [Color.black.opacity(0.45), Color.black.opacity(0.32), Color.black.opacity(0.72)],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .ignoresSafeArea()
            } else {
                AmbientGlassBackground(blurLevel: vm.settings.glassBlurLevel, artworkUrl: track.artworkUrl) {
                    Color.clear
                }
            }

            VStack(spacing: 0) {
                if !inAppleFullScreen {
                    // 1. Top Navigation Bar: Back | Song/Lyrics Sliding Pill | Bookmark + Share
                    HStack(spacing: 8) {
                        GlassCircleButton(systemName: "chevron.left", size: 42) {
                            vm.closeTrack()
                        }

                        Spacer()

                        // Sliding Song / Lyrics mode pill
                        HStack(spacing: 0) {
                            ForEach([TrackDetailMode.song, TrackDetailMode.lyrics], id: \.self) { mode in
                                let active = vm.detailMode == mode
                                let title = mode == .song ? "Song" : "Lyrics"
                                Button {
                                    withAnimation(.spring(response: 0.30, dampingFraction: 0.82)) {
                                        vm.setDetailMode(mode)
                                    }
                                } label: {
                                    Text(title)
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(active ? mono.activePillFg : mono.fgSecondary)
                                        .frame(width: 72, height: 36)
                                        .background {
                                            if active {
                                                Capsule()
                                                    .fill(mono.activePillBg)
                                                    .matchedGeometryEffect(id: "mode_pill", in: modeNS)
                                            }
                                        }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(3)
                        .background(.ultraThinMaterial, in: Capsule())
                        .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))

                        Spacer()

                        HStack(spacing: 8) {
                            GlassCircleButton(systemName: isSaved ? "bookmark.fill" : "bookmark", size: 42) {
                                vm.toggleSaveActiveTrack()
                                showToast(isSaved ? "Removed from library" : "Saved to library")
                            }
                            GlassCircleButton(systemName: "square.and.arrow.up", size: 42) {
                                UIPasteboard.general.string = "\(track.title) — \(track.artist)"
                                showToast("Copied song info")
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 8)

                    // 2. Song Card with collapsible Play / Pause button
                    GlassCard(cornerRadius: 26, blurLevel: vm.settings.glassBlurLevel) {
                        HStack(spacing: 12) {
                            AsyncImage(url: URL(string: track.artworkUrl)) { img in
                                img.resizable().aspectRatio(contentMode: .fill)
                            } placeholder: {
                                RoundedRectangle(cornerRadius: 16).fill(mono.fg.opacity(0.1))
                            }
                            .frame(width: 80, height: 80)
                            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(mono.fg.opacity(0.18), lineWidth: 0.8))

                            VStack(alignment: .leading, spacing: 3) {
                                Text(track.title)
                                    .font(.system(size: 19, weight: .bold))
                                    .foregroundStyle(mono.fg)
                                    .lineLimit(2)
                                Text(track.artist)
                                    .font(.system(size: 13.5, weight: .medium))
                                    .foregroundStyle(mono.fgSecondary)
                                    .lineLimit(1)
                                let meta = [track.album, String(track.releaseDate.prefix(4))].filter { !$0.isEmpty }.joined(separator: " · ")
                                if !meta.isEmpty {
                                    Text(meta)
                                        .font(.system(size: 11.5))
                                        .foregroundStyle(mono.fgMuted)
                                        .lineLimit(1)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)

                            if isSongMode {
                                Button {
                                    if ytState.isUnavailable {
                                        vm.retryYouTubeSong(track)
                                    } else {
                                        vm.toggleYouTubeSong(track)
                                    }
                                } label: {
                                    ZStack {
                                        Circle()
                                            .fill(ytState.isUnavailable ? mono.fg.opacity(0.14) : mono.activePillBg)
                                            .frame(width: 54, height: 54)
                                            .shadow(color: Color.black.opacity(ytState.isUnavailable ? 0 : 0.22), radius: 10, y: 4)
                                        if ytState.isBuffering {
                                            ProgressView().tint(mono.activePillFg).scaleEffect(0.85)
                                        } else if ytState.isUnavailable {
                                            Image(systemName: "speaker.slash.fill")
                                                .font(.system(size: 20, weight: .semibold))
                                                .foregroundStyle(mono.fgMuted)
                                        } else {
                                            Image(systemName: ytState.isPlaying ? "pause.fill" : "play.fill")
                                                .font(.system(size: 22, weight: .bold))
                                                .foregroundStyle(mono.activePillFg)
                                        }
                                    }
                                }
                                .buttonStyle(.plain)
                                .transition(.scale(scale: 0.78).combined(with: .opacity))
                            }
                        }
                        .padding(14)
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                    .animation(.spring(response: 0.30, dampingFraction: 0.82), value: isSongMode)

                    // 2b. Collapsible Progress Bar / Unavailable Notice (ONLY in Song mode)
                    if isSongMode {
                        if ytState.isUnavailable {
                            Button {
                                vm.retryYouTubeSong(track)
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: "exclamationmark.circle")
                                        .font(.system(size: 15))
                                        .foregroundStyle(mono.fgSecondary)
                                    Text(ytState.errorMessage ?? "Song is not available on YouTube Music.")
                                        .font(.system(size: 12.5, weight: .medium))
                                        .foregroundStyle(mono.fgSecondary)
                                        .lineLimit(2)
                                    Spacer()
                                    Text("Retry")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundStyle(mono.fg)
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 10)
                                .background(mono.fg.opacity(0.08), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(mono.cardBorder, lineWidth: 0.8))
                            }
                            .buttonStyle(.plain)
                            .padding(.horizontal, 16)
                            .padding(.top, 8)
                            .transition(.opacity.combined(with: .move(edge: .top)))
                        } else {
                            let dur = Double(max(1000, effectiveDurMs))
                            let pos = min(dur, Double(effectivePosMs))
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 10) {
                                    Text(formatTime(Int(pos)))
                                        .font(.system(size: 11.5, weight: .semibold).monospacedDigit())
                                        .foregroundStyle(mono.fg)
                                        .frame(width: 34, alignment: .leading)
                                    Slider(
                                        value: Binding(
                                            get: { pos },
                                            set: { newMs in
                                                if effectiveDurMs > 0 {
                                                    vm.lyricsOffsetMs = 0
                                                    vm.seekActive(toMs: Int(newMs))
                                                }
                                            }
                                        ),
                                        in: 0...dur
                                    )
                                    .tint(mono.fg)
                                    Text(effectiveDurMs > 0 ? formatTime(effectiveDurMs) : "--:--")
                                        .font(.system(size: 11.5, weight: .medium).monospacedDigit())
                                        .foregroundStyle(mono.fgSecondary)
                                        .frame(width: 34, alignment: .trailing)
                                }
                                if ytState.status == .resolving {
                                    Text("Finding full song on YouTube Music…")
                                        .font(.system(size: 11))
                                        .foregroundStyle(mono.fgMuted)
                                        .padding(.leading, 4)
                                }
                            }
                            .padding(.horizontal, 18)
                            .padding(.top, 8)
                            .transition(.opacity.combined(with: .move(edge: .top)))
                        }
                    }

                    // 3. Secondary Sliding Segmented Control: LYRICS / INFO / RELATED
                    HStack(spacing: 0) {
                        ForEach([(0, "LYRICS"), (1, "INFO"), (2, "RELATED")], id: \.0) { idx, title in
                            let selected = selectedTab == idx
                            Button {
                                withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                                    selectedTab = idx
                                }
                            } label: {
                                Text(title)
                                    .font(.system(size: 11.5, weight: .bold))
                                    .tracking(0.6)
                                    .foregroundStyle(selected ? mono.activePillFg : mono.fgSecondary)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 38)
                                    .background {
                                        if selected {
                                            Capsule()
                                                .fill(mono.activePillBg)
                                                .matchedGeometryEffect(id: "tab_pill", in: tabNS)
                                        }
                                    }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(3)
                    .background(.ultraThinMaterial, in: Capsule())
                    .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                }

                switch selectedTab {
                case 0:
                    if inAppleFullScreen {
                        appleMusicFullScreenLyricsView()
                    } else {
                        inlineCenteredLyricsView(mono: mono)
                    }
                case 1:
                    infoView(mono: mono)
                default:
                    relatedView(mono: mono)
                }
            }

            if let toastMsg {
                VStack {
                    Spacer()
                    Text(toastMsg)
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                        .background(Color.black.opacity(0.86), in: Capsule())
                        .padding(.bottom, 28)
                }
                .transition(.opacity.combined(with: .move(edge: .bottom)))
                .allowsHitTesting(false)
            }
        }
        .sheet(isPresented: $showSourcesSheet) {
            LyricsVersionsSheet()
                .environmentObject(vm)
                .preferredColorScheme(vm.preferredColorScheme)
        }
        .sheet(isPresented: $showArtistSheet) {
            ArtistProfileSheet()
                .environmentObject(vm)
                .preferredColorScheme(vm.preferredColorScheme)
        }
        .onChange(of: inAppleFullScreen) { _, on in
            UIApplication.shared.isIdleTimerDisabled = on
        }
        .onAppear {
            UIApplication.shared.isIdleTimerDisabled = inAppleFullScreen
        }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }

    private func showToast(_ text: String) {
        withAnimation { toastMsg = text }
        Task {
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            await MainActor.run {
                if toastMsg == text {
                    withAnimation { toastMsg = nil }
                }
            }
        }
    }

    // Inline Lyrics matching prototype: left source badge, right 3-line menu dropdown, floating Expand + conditional Re-sync/Pause
    @ViewBuilder
    private func inlineCenteredLyricsView(mono: MonoPalette) -> some View {
        ZStack(alignment: .bottom) {
            VStack(spacing: 0) {
                // Controls row
                HStack {
                    if let result = vm.lyrics {
                        Button { showSourcesSheet = true } label: {
                            HStack(spacing: 5) {
                                Image(systemName: result.timingType == .syllable ? "sparkles" : "text.quote")
                                    .font(.system(size: 12, weight: .semibold))
                                Text("\(result.timingType.badgeLabel) · \(result.source.displayName)")
                                    .font(.system(size: 11.5, weight: .semibold))
                            }
                            .foregroundStyle(mono.fg)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(.ultraThinMaterial, in: Capsule())
                            .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                        }
                        .buttonStyle(.plain)
                    } else if vm.isLoadingLyrics {
                        HStack(spacing: 6) {
                            ProgressView().tint(mono.fg).scaleEffect(0.75)
                            Text(vm.tryingSource.map { "Searching \($0.displayName)…" } ?? "Finding lyrics…")
                                .font(.system(size: 12))
                                .foregroundStyle(mono.fgSecondary)
                        }
                    } else {
                        Text("No lyrics found")
                            .font(.system(size: 12.5))
                            .foregroundStyle(mono.fgSecondary)
                    }

                    Spacer()

                    // 3-line hamburger menu dropdown button
                    Menu {
                        Button {
                            var next = vm.settings; next.showRomanization.toggle(); vm.updateSettings(next)
                        } label: {
                            Label("Romanize", systemImage: vm.settings.showRomanization ? "checkmark.circle.fill" : "character.bubble")
                        }
                        Button {
                            var next = vm.settings; next.showTranslation.toggle(); vm.updateSettings(next)
                        } label: {
                            let code = LanguageOption.byCode(vm.settings.translationLanguageCode).code.uppercased()
                            Label("Translation (\(code))", systemImage: vm.settings.showTranslation ? "checkmark.circle.fill" : "globe")
                        }
                        Divider()
                        Button {
                            showSourcesSheet = true
                        } label: {
                            Label("Sources", systemImage: "slider.horizontal.3")
                        }
                        Divider()
                        Button { vm.lyricsOffsetMs -= 500 } label: { Label("Delay −0.5s", systemImage: "minus.circle") }
                        Button { vm.lyricsOffsetMs += 500 } label: { Label("Advance +0.5s", systemImage: "plus.circle") }
                    } label: {
                        Image(systemName: "line.3.horizontal")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(mono.fg)
                            .frame(width: 44, height: 30)
                            .background(.ultraThinMaterial, in: Capsule())
                            .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 6)

                if vm.isLoadingLyrics && vm.lyrics == nil {
                    Spacer()
                    ProgressView().tint(mono.fg)
                    Spacer()
                } else if let result = vm.lyrics, !result.lines.isEmpty {
                    let posMs = effectivePosMs + vm.lyricsOffsetMs
                    let activeIdx = activeLineIndex(for: result.lines, positionMs: posMs)

                    GeometryReader { geo in
                        ScrollViewReader { proxy in
                            ScrollView(showsIndicators: false) {
                                LazyVStack(spacing: 22) {
                                    Spacer().frame(height: max(36, geo.size.height * 0.38))
                                    ForEach(Array(result.lines.enumerated()), id: \.element.id) { idx, line in
                                        let isBgLine = isBgOrAdLib(line)
                                        let isBgSinging = isBgLine && posMs >= line.startMs && posMs <= line.endMs
                                        let isActive = idx == activeIdx || isBgSinging
                                        let dist = abs(idx - activeIdx)
                                        let showRom = vm.settings.showRomanization && !(line.romanizedText ?? "").isEmpty
                                        let primaryText = showRom ? (line.romanizedText ?? line.text) : line.text
                                        let lineOpacity: Double = isBgSinging ? 0.88 : (isBgLine ? (dist <= 1 ? 0.42 : (dist == 2 ? 0.24 : 0.14)) : (isActive ? 1.0 : (dist == 1 ? 0.42 : (dist == 2 ? 0.28 : 0.16))))
                                        let lineBlur: CGFloat = (isActive || isBgSinging) ? 0 : (dist == 1 ? 2.6 : (dist == 2 ? 4.4 : 6.2))
                                        let lineScale: CGFloat = isBgLine ? (isBgSinging ? 0.98 : 0.88) : (isActive ? 1.08 : (dist == 1 ? 0.90 : 0.83))

                                        Button {
                                            if isSongMode && effectiveDurMs > 0 {
                                                vm.seekActive(toMs: line.startMs)
                                            } else if !isSongMode {
                                                vm.seekActive(toMs: line.startMs)
                                            }
                                        } label: {
                                            VStack(spacing: 4) {
                                                Text(primaryText)
                                                    .font(.system(size: isBgLine ? 17 : 22, weight: .bold))
                                                    .italic(isBgLine)
                                                    .foregroundStyle(mono.fg)
                                                    .multilineTextAlignment(.center)
                                                if showRom {
                                                    Text(line.text)
                                                        .font(.system(size: 13, weight: .medium))
                                                        .italic()
                                                        .foregroundStyle(mono.fgSecondary)
                                                        .multilineTextAlignment(.center)
                                                }
                                                if vm.settings.showTranslation, let trans = line.translatedText, !trans.isEmpty {
                                                    Text(trans)
                                                        .font(.system(size: 12.5))
                                                        .foregroundStyle(mono.fgSecondary)
                                                        .multilineTextAlignment(.center)
                                                }
                                            }
                                            .frame(maxWidth: .infinity)
                                            .padding(.horizontal, 22)
                                            .scaleEffect(lineScale, anchor: .center)
                                            .blur(radius: lineBlur)
                                            .opacity(lineOpacity)
                                            .animation(.spring(response: 0.34, dampingFraction: 0.80), value: activeIdx)
                                        }
                                        .buttonStyle(.plain)
                                        .id(line.id)
                                    }
                                    Spacer().frame(height: max(120, geo.size.height * 0.44))
                                }
                            }
                            .onChange(of: activeIdx) { _, newIdx in
                                if newIdx >= 0 && newIdx < result.lines.count {
                                    withAnimation(.spring(response: 0.42, dampingFraction: 0.86)) {
                                        proxy.scrollTo(result.lines[newIdx].id, anchor: .center)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    emptyLyricsView(mono: mono)
                }
            }

            // Floating bottom-right Expand + conditional Re-sync / Pause pill
            HStack {
                Spacer()
                VStack(alignment: .trailing, spacing: 10) {
                    GlassCircleButton(systemName: "arrow.up.left.and.arrow.down.right", size: 40) {
                        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
                            vm.isFullScreenLyrics = true
                        }
                    }

                    if !isSongMode {
                        let isSyncedAndPlaying = !vm.isResyncing && vm.isLiveSynced && vm.isClockRunning
                        Button {
                            if vm.isResyncing { return }
                            if isSyncedAndPlaying {
                                vm.pauseLiveClock()
                            } else {
                                vm.startResync()
                            }
                        } label: {
                            HStack(spacing: 6) {
                                if vm.isResyncing {
                                    ProgressView().tint(mono.activePillFg).scaleEffect(0.75)
                                } else {
                                    Image(systemName: isSyncedAndPlaying ? "pause.fill" : "arrow.triangle.2.circlepath")
                                        .font(.system(size: 12.5, weight: .bold))
                                }
                                Text(vm.isResyncing ? "Syncing..." : (isSyncedAndPlaying ? "Pause" : "Re-sync"))
                                    .font(.system(size: 12.5, weight: .bold))
                            }
                            .foregroundStyle(mono.activePillFg)
                            .padding(.horizontal, 15)
                            .padding(.vertical, 9)
                            .background(mono.activePillBg, in: Capsule())
                            .shadow(color: Color.black.opacity(0.22), radius: 10, y: 4)
                        }
                        .buttonStyle(.plain)
                        .transition(.opacity.combined(with: .scale(scale: 0.9)))
                    }
                }
                .padding(.trailing, 16)
                .padding(.bottom, 18)
                .animation(.spring(response: 0.28, dampingFraction: 0.82), value: isSongMode)
            }
        }
    }

    // Apple Music–style Full Screen Live Lyrics (Lyrics ONLY + floating exit button)
    @ViewBuilder
    private func appleMusicFullScreenLyricsView() -> some View {
        let posMs = effectivePosMs + vm.lyricsOffsetMs

        ZStack(alignment: .bottomTrailing) {
            if let result = vm.lyrics, !result.lines.isEmpty {
                let activeIdx = activeLineIndex(for: result.lines, positionMs: posMs)
                GeometryReader { geo in
                    ScrollViewReader { proxy in
                        ScrollView(showsIndicators: false) {
                            LazyVStack(alignment: .leading, spacing: 26) {
                                Spacer().frame(height: max(42, geo.size.height * 0.22))
                                ForEach(Array(result.lines.enumerated()), id: \.element.id) { idx, line in
                                    let isBgLine = isBgOrAdLib(line)
                                    let isBgSinging = isBgLine && posMs >= line.startMs && posMs <= line.endMs
                                    let isActive = idx == activeIdx || isBgSinging
                                    let dist = abs(idx - activeIdx)
                                    let showRom = vm.settings.showRomanization && !(line.romanizedText ?? "").isEmpty
                                    let primaryText = showRom ? (line.romanizedText ?? line.text) : line.text
                                    let op: Double = isBgSinging ? 0.88 : (isBgLine ? (dist <= 1 ? 0.42 : (dist == 2 ? 0.24 : 0.14)) : (isActive ? 1.0 : (dist == 1 ? 0.42 : (dist == 2 ? 0.28 : 0.15))))
                                    let bl: CGFloat = (isActive || isBgSinging) ? 0 : (dist == 1 ? 1.4 : (dist == 2 ? 2.8 : 4.4))
                                    let sc: CGFloat = isBgLine ? (isBgSinging ? 0.98 : 0.90) : (isActive ? 1.03 : 0.96)

                                    Button {
                                        vm.seekActive(toMs: line.startMs)
                                    } label: {
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(primaryText)
                                                .font(.system(size: isBgLine ? 21 : 31, weight: .bold, design: .rounded))
                                                .italic(isBgLine)
                                                .foregroundStyle(.white)
                                                .multilineTextAlignment(.leading)
                                            if showRom {
                                                Text(line.text)
                                                    .font(.system(size: 15, weight: .medium))
                                                    .italic()
                                                    .foregroundStyle(.white.opacity(0.82))
                                            }
                                            if vm.settings.showTranslation, let trans = line.translatedText, !trans.isEmpty {
                                                Text(trans)
                                                    .font(.system(size: 14.5))
                                                    .foregroundStyle(.white.opacity(0.75))
                                            }
                                        }
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .scaleEffect(sc, anchor: .leading)
                                        .blur(radius: bl)
                                        .opacity(op)
                                        .animation(.spring(response: 0.36, dampingFraction: 0.82), value: activeIdx)
                                    }
                                    .buttonStyle(.plain)
                                    .id(line.id)
                                }
                                Spacer().frame(height: max(120, geo.size.height * 0.36))
                            }
                            .padding(.horizontal, 26)
                        }
                        .onChange(of: activeIdx) { _, newIdx in
                            if newIdx >= 0 && newIdx < result.lines.count {
                                withAnimation(.spring(response: 0.42, dampingFraction: 0.86)) {
                                    proxy.scrollTo(result.lines[newIdx].id, anchor: UnitPoint(x: 0.5, y: 0.28))
                                }
                            }
                        }
                    }
                }
            } else {
                Color.clear
            }

            Button {
                withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
                    vm.isFullScreenLyrics = false
                }
            } label: {
                Image(systemName: "arrow.down.right.and.arrow.up.left")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 46, height: 46)
                    .background(.ultraThinMaterial, in: Circle())
                    .overlay(Circle().stroke(Color.white.opacity(0.28), lineWidth: 0.9))
            }
            .buttonStyle(.plain)
            .padding(.trailing, 20)
            .padding(.bottom, 24)
        }
    }

    private func emptyLyricsView(mono: MonoPalette) -> some View {
        VStack(spacing: 12) {
            Image(systemName: "text.quote").font(.system(size: 38)).foregroundStyle(mono.fgMuted)
            Text("No lyrics found yet").font(.system(size: 16, weight: .semibold)).foregroundStyle(mono.fg)
            Button("Try other sources") { showSourcesSheet = true }
                .font(.system(size: 13.5, weight: .semibold))
                .foregroundStyle(mono.activePillFg)
                .padding(.horizontal, 16)
                .padding(.vertical, 9)
                .background(mono.activePillBg, in: Capsule())
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    @ViewBuilder
    private func relatedView(mono: MonoPalette) -> some View {
        if vm.relatedTracks.isEmpty {
            VStack(spacing: 10) {
                Text("No related tracks found.")
                    .font(.system(size: 14.5))
                    .foregroundStyle(mono.fgSecondary)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollView(showsIndicators: false) {
                LazyVStack(spacing: 10) {
                    ForEach(vm.relatedTracks) { rel in
                        Button {
                            vm.openTrack(rel, saveToHistory: false)
                        } label: {
                            GlassCard(cornerRadius: 20, blurLevel: vm.settings.glassBlurLevel) {
                                HStack(spacing: 12) {
                                    AsyncImage(url: URL(string: rel.artworkUrl)) { img in
                                        img.resizable().aspectRatio(contentMode: .fill)
                                    } placeholder: {
                                        RoundedRectangle(cornerRadius: 12).fill(mono.fg.opacity(0.1))
                                    }
                                    .frame(width: 50, height: 50)
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(rel.title)
                                            .font(.system(size: 14.5, weight: .bold))
                                            .foregroundStyle(mono.fg)
                                            .lineLimit(1)
                                        Text(rel.artist)
                                            .font(.system(size: 12.5))
                                            .foregroundStyle(mono.fgSecondary)
                                            .lineLimit(1)
                                    }
                                    Spacer()
                                    if rel.durationMs > 0 {
                                        Text(formatTime(rel.durationMs))
                                            .font(.system(size: 11.5).monospacedDigit())
                                            .foregroundStyle(mono.fgMuted)
                                    }
                                }
                                .padding(12)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }
        }
    }

    private func formatTime(_ ms: Int) -> String {
        let s = max(0, ms / 1000)
        return String(format: "%d:%02d", s / 60, s % 60)
    }

    private func isBgOrAdLib(_ line: LyricLine) -> Bool {
        let t = line.text.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.hasPrefix("(") && t.hasSuffix(")") && t.count <= 36
    }

    private func activeLineIndex(for lines: [LyricLine], positionMs: Int) -> Int {
        var bestMain: Int? = nil
        for (idx, line) in lines.enumerated() {
            if !isBgOrAdLib(line) && line.startMs <= positionMs {
                bestMain = idx
            }
        }
        if let bestMain { return bestMain }
        var best = 0
        for (idx, line) in lines.enumerated() {
            if line.startMs <= positionMs { best = idx } else { break }
        }
        return best
    }

    @ViewBuilder
    private func infoView(mono: MonoPalette) -> some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 16) {
                if let artist = vm.songInfo?.primaryArtist {
                    Button {
                        vm.openArtist(name: artist.name, mbId: artist.mbArtistId)
                        showArtistSheet = true
                    } label: {
                        GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                            HStack(spacing: 14) {
                                AsyncImage(url: URL(string: artist.photoUrl)) { img in
                                    img.resizable().aspectRatio(contentMode: .fill)
                                } placeholder: {
                                    Circle().fill(mono.fg.opacity(0.12))
                                        .overlay(Text(String(artist.name.prefix(1))).font(.title2.bold()).foregroundStyle(mono.fg))
                                }
                                .frame(width: 64, height: 64)
                                .clipShape(Circle())

                                VStack(alignment: .leading, spacing: 3) {
                                    Text("ARTIST").font(.system(size: 10, weight: .bold)).tracking(0.8).foregroundStyle(mono.fgMuted)
                                    Text(artist.name).font(.system(size: 18, weight: .bold)).foregroundStyle(mono.fg)
                                    if !artist.genre.isEmpty || !artist.origin.isEmpty {
                                        Text([artist.genre, artist.origin].filter { !$0.isEmpty }.joined(separator: " · "))
                                            .font(.system(size: 12.5)).foregroundStyle(mono.fgSecondary)
                                    }
                                }
                                Spacer()
                                Image(systemName: "chevron.right").foregroundStyle(mono.fgMuted)
                            }
                            .padding(14)
                        }
                    }
                    .buttonStyle(.plain)
                }

                GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("TRACK INFORMATION").font(.system(size: 10.5, weight: .bold)).tracking(0.9).foregroundStyle(mono.fgMuted)
                        infoRow("Title", track.title, mono: mono)
                        infoRow("Artist", track.artist, mono: mono)
                        if !track.album.isEmpty { infoRow("Album", track.album, mono: mono) }
                        if !track.genre.isEmpty { infoRow("Genre", track.genre, mono: mono) }
                        if !track.releaseDate.isEmpty { infoRow("Released", track.releaseDate, mono: mono) }
                        if !track.isrc.isEmpty { infoRow("ISRC", track.isrc, mono: mono) }
                    }
                    .padding(16)
                }
            }
            .padding(16)
        }
    }

    private func infoRow(_ key: String, _ value: String, mono: MonoPalette) -> some View {
        HStack(alignment: .top) {
            Text(key).font(.system(size: 13.5)).foregroundStyle(mono.fgSecondary)
            Spacer()
            Text(value).font(.system(size: 13.5, weight: .semibold)).foregroundStyle(mono.fg).multilineTextAlignment(.trailing)
        }
    }
}

struct LyricsVersionsSheet: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        NavigationStack {
            List(vm.settings.lyricsSources.map(\.source)) { src in
                let found = vm.allLyricsVersions[src]
                let isSelected = vm.rawLyrics?.source == src
                Button {
                    vm.selectLyricsSource(src)
                    dismiss()
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(src.displayName).font(.system(size: 15.5, weight: .semibold)).foregroundStyle(mono.fg)
                            Text(found.map { $0.timingType.badgeLabel } ?? src.subtitle).font(.system(size: 12)).foregroundStyle(mono.fgSecondary)
                        }
                        Spacer()
                        if isSelected { Image(systemName: "checkmark").fontWeight(.bold).foregroundStyle(mono.fg) }
                    }
                }
            }
            .navigationTitle("Lyrics Sources")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
    }
}

struct ArtistProfileSheet: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        NavigationStack {
            ScrollView(showsIndicators: false) {
                if let artist = vm.activeArtist {
                    VStack(alignment: .leading, spacing: 18) {
                        ZStack(alignment: .bottomLeading) {
                            AsyncImage(url: URL(string: artist.photoUrl)) { img in
                                img.resizable().aspectRatio(contentMode: .fill)
                            } placeholder: { Rectangle().fill(mono.fg.opacity(0.1)) }
                            .frame(height: 290).clipped()

                            LinearGradient(colors: [.clear, mono.bg.opacity(0.6), mono.bg], startPoint: .center, endPoint: .bottom)
                                .frame(height: 150)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(artist.isGroup ? "GROUP" : "ARTIST").font(.system(size: 11, weight: .bold)).tracking(1.2).foregroundStyle(mono.fgSecondary)
                                Text(artist.name).font(.system(size: 32, weight: .heavy)).foregroundStyle(mono.fg)
                            }
                            .padding(.horizontal, 18).padding(.bottom, 10)
                        }

                        HStack(spacing: 10) {
                            if artist.fanCount > 0 { statBox("Deezer Fans", formatFans(artist.fanCount), mono: mono) }
                            if !artist.origin.isEmpty { statBox("Origin", artist.origin, mono: mono) }
                            if !artist.formed.isEmpty { statBox("Active", artist.formed, mono: mono) }
                        }
                        .padding(.horizontal, 18)

                        if artist.isGroup && !artist.members.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("MEMBERS").font(.system(size: 11, weight: .bold)).tracking(1.0).foregroundStyle(mono.fgMuted).padding(.horizontal, 18)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 14) {
                                        ForEach(artist.members) { member in
                                            Button { vm.openArtist(name: member.name, mbId: member.mbArtistId) } label: {
                                                VStack(spacing: 6) {
                                                    Circle().fill(mono.cardFill).frame(width: 60, height: 60)
                                                        .overlay(Text(String(member.name.prefix(1))).font(.headline.bold()).foregroundStyle(mono.fg))
                                                        .overlay(Circle().stroke(mono.cardBorder, lineWidth: 0.9))
                                                    Text(member.name).font(.system(size: 11.5, weight: .semibold)).foregroundStyle(mono.fg).lineLimit(1)
                                                }
                                                .frame(width: 68)
                                            }.buttonStyle(.plain)
                                        }
                                    }.padding(.horizontal, 18)
                                }
                            }
                        }

                        if !artist.bio.isEmpty {
                            GlassCard(cornerRadius: 20, blurLevel: vm.settings.glassBlurLevel) {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text("ABOUT").font(.system(size: 11, weight: .bold)).tracking(1.0).foregroundStyle(mono.fgMuted)
                                    Text(artist.bio).font(.system(size: 14)).foregroundStyle(mono.fgSecondary).lineSpacing(3)
                                }.padding(16)
                            }.padding(.horizontal, 18)
                        }

                        if !artist.links.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("CONNECT").font(.system(size: 11, weight: .bold)).tracking(1.0).foregroundStyle(mono.fgMuted).padding(.horizontal, 18)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 10) {
                                        ForEach(artist.links) { link in
                                            if let url = URL(string: link.url) {
                                                Link(destination: url) {
                                                    HStack(spacing: 6) {
                                                        Image(systemName: link.icon)
                                                        Text(link.platform).font(.system(size: 13, weight: .semibold))
                                                    }
                                                    .foregroundStyle(mono.fg)
                                                    .padding(.horizontal, 14).padding(.vertical, 9)
                                                    .background(.ultraThinMaterial, in: Capsule())
                                                    .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                                                }
                                            }
                                        }
                                    }.padding(.horizontal, 18)
                                }
                            }
                        }

                        if !artist.topTracks.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("TOP TRACKS").font(.system(size: 11, weight: .bold)).tracking(1.0).foregroundStyle(mono.fgMuted).padding(.horizontal, 18)
                                ForEach(artist.topTracks) { t in
                                    Button { dismiss(); vm.openTrack(t, saveToHistory: true) } label: {
                                        HStack(spacing: 12) {
                                            AsyncImage(url: URL(string: t.artworkUrl)) { img in img.resizable().aspectRatio(contentMode: .fill) } placeholder: { RoundedRectangle(cornerRadius: 10).fill(mono.fg.opacity(0.1)) }
                                                .frame(width: 46, height: 46).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                            VStack(alignment: .leading, spacing: 2) {
                                                Text(t.title).font(.system(size: 14.5, weight: .semibold)).foregroundStyle(mono.fg).lineLimit(1)
                                                Text(t.album).font(.system(size: 12)).foregroundStyle(mono.fgSecondary).lineLimit(1)
                                            }
                                            Spacer()
                                            Image(systemName: "play.circle").font(.title3).foregroundStyle(mono.fgMuted)
                                        }.padding(.horizontal, 18)
                                    }.buttonStyle(.plain)
                                }
                            }
                        }

                        if vm.isLoadingArtist { HStack { Spacer(); ProgressView().tint(mono.fg); Spacer() } }
                        Spacer().frame(height: 24)
                    }
                }
            }
            .background(mono.bg.ignoresSafeArea())
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Close") { dismiss() } } }
        }
    }

    private func statBox(_ label: String, _ value: String, mono: MonoPalette) -> some View {
        GlassCard(cornerRadius: 16, blurLevel: vm.settings.glassBlurLevel) {
            VStack(alignment: .leading, spacing: 2) {
                Text(value).font(.system(size: 15, weight: .bold)).foregroundStyle(mono.fg).lineLimit(1)
                Text(label).font(.system(size: 11)).foregroundStyle(mono.fgMuted)
            }
            .frame(maxWidth: .infinity, alignment: .leading).padding(12)
        }
    }

    private func formatFans(_ n: Int) -> String {
        if n >= 1_000_000 { return String(format: "%.1fM", Double(n) / 1_000_000.0) }
        if n >= 1_000 { return String(format: "%.1fK", Double(n) / 1_000.0) }
        return "\(n)"
    }
}
