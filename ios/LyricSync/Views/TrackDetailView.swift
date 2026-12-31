import SwiftUI

struct TrackDetailView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    let track: TrackItem

    @State private var selectedTab: Int = 0 // 0 = Lyrics, 1 = Info
    @State private var showSourcesSheet = false
    @State private var showArtistSheet = false

    private var inAppleFullScreen: Bool {
        selectedTab == 0 && vm.isFullScreenLyrics
    }

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        ZStack {
            // Backdrop: full-color lush Apple Music blur in Full Screen, monochrome glass inline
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
                    // Top bar
                    HStack(spacing: 12) {
                        GlassCircleButton(systemName: "chevron.down", size: 40) { vm.closeTrack() }
                        Spacer()
                        if let badge = vm.lyrics?.timingType.badgeLabel {
                            Text(badge)
                                .font(.system(size: 10, weight: .bold))
                                .tracking(0.6)
                                .foregroundStyle(mono.fg)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(.ultraThinMaterial, in: Capsule())
                                .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.7))
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 8)

                    // Hero card with big white Play/Pause button (syncs lyrics directly to preview!)
                    GlassCard(cornerRadius: 24, blurLevel: vm.settings.glassBlurLevel) {
                        HStack(spacing: 14) {
                            AsyncImage(url: URL(string: track.artworkUrl)) { img in
                                img.resizable().aspectRatio(contentMode: .fill)
                            } placeholder: {
                                RoundedRectangle(cornerRadius: 14).fill(mono.fg.opacity(0.1))
                            }
                            .frame(width: 68, height: 68)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                            VStack(alignment: .leading, spacing: 3) {
                                Text(track.title)
                                    .font(.system(size: 18, weight: .bold))
                                    .foregroundStyle(mono.fg)
                                    .lineLimit(2)
                                Text(track.artist)
                                    .font(.system(size: 13.5, weight: .medium))
                                    .foregroundStyle(mono.fgSecondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            if !(vm.activeTrack?.previewUrl ?? track.previewUrl).isEmpty {
                                Button {
                                    vm.togglePreview(vm.activeTrack ?? track)
                                } label: {
                                    Image(systemName: vm.isPreviewPlaying ? "pause.fill" : "play.fill")
                                        .font(.system(size: 20, weight: .bold))
                                        .foregroundStyle(mono.activePillFg)
                                        .frame(width: 48, height: 48)
                                        .background(mono.activePillBg, in: Circle())
                                        .shadow(color: Color.black.opacity(0.25), radius: 10, y: 4)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(12)
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 8)

                    // Seekable preview / song scrubber
                    if !(vm.activeTrack?.previewUrl ?? track.previewUrl).isEmpty || vm.effectiveDurationMs > 0 {
                        let dur = Double(max(1000, vm.effectiveDurationMs))
                        let pos = min(dur, Double(vm.effectivePositionMs))
                        HStack(spacing: 8) {
                            Text(formatTime(Int(pos)))
                                .font(.system(size: 11, weight: .bold).monospacedDigit())
                                .foregroundStyle(mono.fg)
                                .frame(width: 34, alignment: .leading)
                            Slider(
                                value: Binding(
                                    get: { pos },
                                    set: { newMs in vm.seekActive(toMs: Int(newMs)) }
                                ),
                                in: 0...dur
                            )
                            .tint(mono.fg)
                            Text(formatTime(Int(dur)))
                                .font(.system(size: 11, weight: .medium).monospacedDigit())
                                .foregroundStyle(mono.fgSecondary)
                                .frame(width: 34, alignment: .trailing)
                        }
                        .padding(.horizontal, 18)
                        .padding(.top, 4)
                    }

                    // Segmented tabs: LYRICS / INFO
                    HStack(spacing: 6) {
                        ForEach([(0, "LYRICS"), (1, "INFO")], id: \.0) { idx, title in
                            Button {
                                withAnimation(.spring(response: 0.28, dampingFraction: 0.8)) {
                                    selectedTab = idx
                                }
                            } label: {
                                Text(title)
                                    .font(.system(size: 12.5, weight: .bold))
                                    .tracking(0.5)
                                    .foregroundStyle(selectedTab == idx ? mono.activePillFg : mono.fgSecondary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 9)
                                    .background {
                                        if selectedTab == idx {
                                            Capsule().fill(mono.activePillBg)
                                        }
                                    }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(4)
                    .background(.ultraThinMaterial, in: Capsule())
                    .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                }

                if selectedTab == 0 {
                    if inAppleFullScreen {
                        appleMusicFullScreenLyricsView()
                    } else {
                        inlineCenteredLyricsView(mono: mono)
                    }
                } else {
                    infoView(mono: mono)
                }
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
    }

    // Inline Lyrics: Center zoom-in effect, highlight ONLY the playing line, blur top & bottom ~50%
    @ViewBuilder
    private func inlineCenteredLyricsView(mono: MonoPalette) -> some View {
        ZStack(alignment: .bottom) {
            if vm.isLoadingLyrics && vm.lyrics == nil {
                VStack(spacing: 12) {
                    ProgressView().tint(mono.fg)
                    Text(vm.tryingSource.map { "Searching \($0.displayName)…" } ?? "Finding synced lyrics…")
                        .font(.system(size: 13.5))
                        .foregroundStyle(mono.fgSecondary)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let result = vm.lyrics, !result.lines.isEmpty {
                let posMs = vm.effectivePositionMs + vm.lyricsOffsetMs
                let activeIdx = activeLineIndex(for: result.lines, positionMs: posMs)

                GeometryReader { geo in
                    ScrollViewReader { proxy in
                        ScrollView(showsIndicators: false) {
                            LazyVStack(spacing: 22) {
                                Spacer().frame(height: max(36, geo.size.height * 0.40))
                                ForEach(Array(result.lines.enumerated()), id: \.element.id) { idx, line in
                                    let isActive = idx == activeIdx
                                    let dist = abs(idx - activeIdx)
                                    let showRom = vm.settings.showRomanization && !(line.romanizedText ?? "").isEmpty
                                    let primaryText = showRom ? (line.romanizedText ?? line.text) : line.text
                                    let lineOpacity: Double = isActive ? 1.0 : (dist == 1 ? 0.42 : (dist == 2 ? 0.28 : 0.16))
                                    let lineBlur: CGFloat = isActive ? 0 : (dist == 1 ? 2.4 : (dist == 2 ? 4.2 : 6.0))
                                    let lineScale: CGFloat = isActive ? 1.08 : (dist == 1 ? 0.90 : 0.83)

                                    Button {
                                        vm.seekActive(toMs: line.startMs)
                                    } label: {
                                        VStack(spacing: 4) {
                                            Text(primaryText)
                                                .font(.system(size: 23, weight: .bold))
                                                .foregroundStyle(mono.fg)
                                                .multilineTextAlignment(.center)
                                            if showRom {
                                                Text(line.text)
                                                    .font(.system(size: 13.5, weight: .medium))
                                                    .italic()
                                                    .foregroundStyle(mono.fgSecondary)
                                                    .multilineTextAlignment(.center)
                                            }
                                            if vm.settings.showTranslation, let trans = line.translatedText, !trans.isEmpty {
                                                Text(trans)
                                                    .font(.system(size: 13))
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
                                Spacer().frame(height: max(120, geo.size.height * 0.46))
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

            // Floating Fullscreen + Re-sync + controls
            VStack(spacing: 10) {
                HStack {
                    Spacer()
                    VStack(spacing: 8) {
                        GlassCircleButton(systemName: "arrow.up.left.and.arrow.down.right", size: 42) {
                            withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
                                vm.isFullScreenLyrics = true
                            }
                        }
                        Button { vm.startResync() } label: {
                            HStack(spacing: 6) {
                                if vm.isResyncing {
                                    ProgressView().tint(mono.activePillFg).scaleEffect(0.75)
                                } else {
                                    Image(systemName: "waveform").font(.system(size: 12.5, weight: .bold))
                                }
                                Text(vm.isResyncing ? "Listening…" : "Re-sync").font(.system(size: 12.5, weight: .bold))
                            }
                            .foregroundStyle(mono.activePillFg)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 9)
                            .background(mono.activePillBg, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.trailing, 18)
                }

                HStack(spacing: 6) {
                    togglePill(title: "Romanize", isOn: vm.settings.showRomanization, mono: mono) {
                        var next = vm.settings; next.showRomanization.toggle(); vm.updateSettings(next)
                    }
                    togglePill(title: "Translate", isOn: vm.settings.showTranslation, mono: mono) {
                        var next = vm.settings; next.showTranslation.toggle(); vm.updateSettings(next)
                    }
                    togglePill(title: "Sources", isOn: false, mono: mono) { showSourcesSheet = true }
                }
                .padding(7)
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                .padding(.horizontal, 18)
                .padding(.bottom, 12)
            }
        }
    }

    // Exact Apple Music–style Full Screen Live Lyrics
    @ViewBuilder
    private func appleMusicFullScreenLyricsView() -> some View {
        let posMs = vm.effectivePositionMs + vm.lyricsOffsetMs
        let durMs = max(1000, vm.effectiveDurationMs)

        VStack(spacing: 0) {
            // Subtle Apple Music grabber + mini track bar
            Capsule()
                .fill(Color.white.opacity(0.35))
                .frame(width: 38, height: 4)
                .padding(.top, 8)
                .padding(.bottom, 10)
                .onTapGesture {
                    withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
                        vm.isFullScreenLyrics = false
                    }
                }

            HStack(spacing: 12) {
                AsyncImage(url: URL(string: track.artworkUrl)) { img in
                    img.resizable().aspectRatio(contentMode: .fill)
                } placeholder: {
                    RoundedRectangle(cornerRadius: 10).fill(Color.white.opacity(0.15))
                }
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                VStack(alignment: .leading, spacing: 2) {
                    Text(track.title)
                        .font(.system(size: 17, weight: .bold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Text(track.artist)
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(.white.opacity(0.68))
                        .lineLimit(1)
                }
                Spacer()
                Button {
                    withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
                        vm.isFullScreenLyrics = false
                    }
                } label: {
                    Image(systemName: "arrow.down.right.and.arrow.up.left")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 34, height: 34)
                        .background(Color.white.opacity(0.16), in: Circle())
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 10)

            // Huge left-aligned Apple Music lyrics flow
            if let result = vm.lyrics, !result.lines.isEmpty {
                let activeIdx = activeLineIndex(for: result.lines, positionMs: posMs)
                GeometryReader { geo in
                    ScrollViewReader { proxy in
                        ScrollView(showsIndicators: false) {
                            LazyVStack(alignment: .leading, spacing: 26) {
                                Spacer().frame(height: max(28, geo.size.height * 0.16))
                                ForEach(Array(result.lines.enumerated()), id: \.element.id) { idx, line in
                                    let isActive = idx == activeIdx
                                    let dist = abs(idx - activeIdx)
                                    let showRom = vm.settings.showRomanization && !(line.romanizedText ?? "").isEmpty
                                    let primaryText = showRom ? (line.romanizedText ?? line.text) : line.text
                                    let op: Double = isActive ? 1.0 : (dist == 1 ? 0.42 : (dist == 2 ? 0.28 : 0.15))
                                    let bl: CGFloat = isActive ? 0 : (dist == 1 ? 1.4 : (dist == 2 ? 2.8 : 4.4))

                                    Button {
                                        vm.seekActive(toMs: line.startMs)
                                    } label: {
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(primaryText)
                                                .font(.system(size: 31, weight: .bold, design: .rounded))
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
                                        .scaleEffect(isActive ? 1.03 : 0.96, anchor: .leading)
                                        .blur(radius: bl)
                                        .opacity(op)
                                        .animation(.spring(response: 0.36, dampingFraction: 0.82), value: activeIdx)
                                    }
                                    .buttonStyle(.plain)
                                    .id(line.id)
                                }
                                Spacer().frame(height: max(100, geo.size.height * 0.35))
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
                Spacer()
            }

            // Authentic Apple Music bottom scrubber + Play/Pause controls
            VStack(spacing: 10) {
                Slider(
                    value: Binding(
                        get: { Double(min(durMs, max(0, posMs))) },
                        set: { newMs in vm.seekActive(toMs: Int(newMs)) }
                    ),
                    in: 0...Double(durMs)
                )
                .tint(.white)

                HStack {
                    Text(formatTime(max(0, posMs)))
                    Spacer()
                    Text("-\(formatTime(max(0, durMs - posMs)))")
                }
                .font(.system(size: 11.5, weight: .semibold).monospacedDigit())
                .foregroundStyle(.white.opacity(0.72))

                HStack {
                    appleControlButton(icon: "character.bubble", active: vm.settings.showRomanization) {
                        var next = vm.settings; next.showRomanization.toggle(); vm.updateSettings(next)
                    }
                    Spacer()
                    appleControlButton(icon: "globe", active: vm.settings.showTranslation) {
                        var next = vm.settings; next.showTranslation.toggle(); vm.updateSettings(next)
                    }
                    Spacer()
                    Button { vm.togglePlayOrClock() } label: {
                        Image(systemName: (vm.isPreviewSyncActive ? vm.isPreviewPlaying : vm.isClockRunning) ? "pause.fill" : "play.fill")
                            .font(.system(size: 26, weight: .bold))
                            .foregroundStyle(.black)
                            .frame(width: 60, height: 60)
                            .background(Color.white, in: Circle())
                    }
                    .buttonStyle(.plain)
                    Spacer()
                    appleControlButton(icon: "slider.horizontal.3", active: false) { showSourcesSheet = true }
                    Spacer()
                    appleControlButton(icon: "waveform", active: false) { vm.startResync() }
                }
                .padding(.top, 4)
            }
            .padding(.horizontal, 26)
            .padding(.bottom, 18)
        }
    }

    private func appleControlButton(icon: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(active ? .black : .white)
                .frame(width: 40, height: 40)
                .background(active ? Color.white : Color.white.opacity(0.14), in: Circle())
        }
        .buttonStyle(.plain)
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

    private func formatTime(_ ms: Int) -> String {
        let s = max(0, ms / 1000)
        return String(format: "%d:%02d", s / 60, s % 60)
    }

    private func togglePill(title: String, isOn: Bool, mono: MonoPalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 12.5, weight: isOn ? .bold : .semibold))
                .foregroundStyle(isOn ? mono.activePillFg : mono.fg)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 9)
                .background {
                    if isOn {
                        Capsule().fill(mono.activePillBg)
                    } else {
                        Capsule().fill(mono.fg.opacity(0.08))
                    }
                }
        }
        .buttonStyle(.plain)
    }

    private func activeLineIndex(for lines: [LyricLine], positionMs: Int) -> Int {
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
            .padding(18)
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
