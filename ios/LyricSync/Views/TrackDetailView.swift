import SwiftUI

struct TrackDetailView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    let track: TrackItem

    @State private var selectedTab: Int = 0 // 0 = Lyrics, 1 = Info
    @State private var showSourcesSheet = false
    @State private var showArtistSheet = false

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        AmbientGlassBackground(blurLevel: vm.settings.glassBlurLevel, artworkUrl: track.artworkUrl) {
            VStack(spacing: 0) {
                // Header
                if !vm.isFullScreenLyrics {
                    HStack(spacing: 12) {
                        GlassCircleButton(systemName: "chevron.down", size: 38) { vm.closeTrack() }
                        AsyncImage(url: URL(string: track.artworkUrl)) { img in
                            img.resizable().aspectRatio(contentMode: .fill)
                        } placeholder: {
                            RoundedRectangle(cornerRadius: 10).fill(mono.fg.opacity(0.1))
                        }
                        .frame(width: 44, height: 44)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                        VStack(alignment: .leading, spacing: 2) {
                            Text(track.title)
                                .font(.system(size: 16, weight: .bold))
                                .foregroundStyle(mono.fg)
                                .lineLimit(1)
                            Text(track.artist)
                                .font(.system(size: 12.5))
                                .foregroundStyle(mono.fgSecondary)
                                .lineLimit(1)
                        }
                        Spacer()
                        if let badge = vm.lyrics?.timingType.badgeLabel {
                            Text(badge)
                                .font(.system(size: 9.5, weight: .bold))
                                .tracking(0.6)
                                .foregroundStyle(mono.fg)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(.ultraThinMaterial, in: Capsule())
                                .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.7))
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                    .padding(.bottom, 10)

                    // Segmented tabs: Lyrics / Info
                    HStack(spacing: 6) {
                        ForEach([(0, "Lyrics"), (1, "Info")], id: \.0) { idx, title in
                            Button {
                                withAnimation(.spring(response: 0.28, dampingFraction: 0.8)) {
                                    selectedTab = idx
                                }
                            } label: {
                                Text(title)
                                    .font(.system(size: 13.5, weight: selectedTab == idx ? .bold : .medium))
                                    .foregroundStyle(selectedTab == idx ? mono.activePillFg : mono.fgSecondary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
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
                    .padding(.horizontal, 18)
                    .padding(.bottom, 10)
                }

                // Content
                if selectedTab == 0 {
                    lyricsView(mono: mono)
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

    @ViewBuilder
    private func lyricsView(mono: MonoPalette) -> some View {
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
                let activeIdx = activeLineIndex(for: result.lines, positionMs: vm.currentPositionMs)
                ScrollViewReader { proxy in
                    ScrollView(showsIndicators: false) {
                        LazyVStack(alignment: .leading, spacing: 22) {
                            Spacer().frame(height: 18)
                            ForEach(Array(result.lines.enumerated()), id: \.element.id) { idx, line in
                                let isActive = idx == activeIdx
                                let showRom = vm.settings.showRomanization && !(line.romanizedText ?? "").isEmpty
                                let primaryText = showRom ? (line.romanizedText ?? line.text) : line.text
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(primaryText)
                                        .font(.system(size: isActive ? 26 : 21, weight: isActive ? .heavy : .bold))
                                        .foregroundStyle(isActive ? mono.fg : mono.fg.opacity(idx < activeIdx ? 0.36 : 0.28))
                                        .scaleEffect(isActive ? 1.02 : 1.0, anchor: .leading)
                                        .animation(.easeOut(duration: 0.22), value: isActive)
                                    if showRom {
                                        Text(line.text)
                                            .font(.system(size: 14.5, weight: .medium))
                                            .foregroundStyle(mono.fgSecondary.opacity(isActive ? 0.92 : 0.5))
                                    }
                                    if vm.settings.showTranslation, let trans = line.translatedText, !trans.isEmpty {
                                        Text(trans)
                                            .font(.system(size: 13.5, weight: .regular))
                                            .italic()
                                            .foregroundStyle(mono.fgSecondary.opacity(isActive ? 0.85 : 0.42))
                                    }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.horizontal, 22)
                                .id(line.id)
                            }
                            Spacer().frame(height: 150)
                        }
                    }
                    .onChange(of: activeIdx) { _, newIdx in
                        if newIdx >= 0 && newIdx < result.lines.count {
                            withAnimation(.easeInOut(duration: 0.35)) {
                                proxy.scrollTo(result.lines[newIdx].id, anchor: .center)
                            }
                        }
                    }
                }
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "text.quote")
                        .font(.system(size: 38))
                        .foregroundStyle(mono.fgMuted)
                    Text("No lyrics found yet")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(mono.fg)
                    Button("Try other sources") { showSourcesSheet = true }
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(mono.activePillFg)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 9)
                        .background(mono.activePillBg, in: Capsule())
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }

            // Floating Fullscreen + Re-sync pills (bottom-right)
            VStack(spacing: 10) {
                HStack {
                    Spacer()
                    VStack(spacing: 8) {
                        GlassCircleButton(
                            systemName: vm.isFullScreenLyrics ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right",
                            size: 40
                        ) {
                            withAnimation(.spring(response: 0.3, dampingFraction: 0.82)) {
                                vm.isFullScreenLyrics.toggle()
                            }
                        }
                        Button {
                            vm.startResync()
                        } label: {
                            HStack(spacing: 6) {
                                if vm.isResyncing {
                                    ProgressView().tint(mono.activePillFg).scaleEffect(0.75)
                                } else {
                                    Image(systemName: "waveform")
                                        .font(.system(size: 12.5, weight: .bold))
                                }
                                Text(vm.isResyncing ? "Listening…" : "Re-sync")
                                    .font(.system(size: 12.5, weight: .bold))
                            }
                            .foregroundStyle(mono.activePillFg)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 9)
                            .background(mono.activePillBg, in: Capsule())
                            .shadow(color: Color.black.opacity(0.28), radius: 10, y: 4)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.trailing, 18)
                }

                // Bottom lyrics control pill
                HStack(spacing: 6) {
                    togglePill(title: "Romanize", isOn: vm.settings.showRomanization, mono: mono) {
                        var next = vm.settings
                        next.showRomanization.toggle()
                        vm.updateSettings(next)
                    }
                    togglePill(title: "Translate", isOn: vm.settings.showTranslation, mono: mono) {
                        var next = vm.settings
                        next.showTranslation.toggle()
                        vm.updateSettings(next)
                    }
                    togglePill(title: "Sources", isOn: false, mono: mono) {
                        showSourcesSheet = true
                    }
                }
                .padding(8)
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                .padding(.horizontal, 18)
                .padding(.bottom, 14)
            }
        }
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
                                    Text("ARTIST")
                                        .font(.system(size: 10, weight: .bold))
                                        .tracking(0.8)
                                        .foregroundStyle(mono.fgMuted)
                                    Text(artist.name)
                                        .font(.system(size: 18, weight: .bold))
                                        .foregroundStyle(mono.fg)
                                    if !artist.genre.isEmpty || !artist.origin.isEmpty {
                                        Text([artist.genre, artist.origin].filter { !$0.isEmpty }.joined(separator: " · "))
                                            .font(.system(size: 12.5))
                                            .foregroundStyle(mono.fgSecondary)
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

                // Track Information card
                GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("TRACK INFORMATION")
                            .font(.system(size: 10.5, weight: .bold))
                            .tracking(0.9)
                            .foregroundStyle(mono.fgMuted)
                        infoRow("Title", track.title, mono: mono)
                        infoRow("Artist", track.artist, mono: mono)
                        if !track.album.isEmpty { infoRow("Album", track.album, mono: mono) }
                        if !track.genre.isEmpty { infoRow("Genre", track.genre, mono: mono) }
                        if !track.releaseDate.isEmpty { infoRow("Released", track.releaseDate, mono: mono) }
                        if !track.isrc.isEmpty { infoRow("ISRC", track.isrc, mono: mono) }
                    }
                    .padding(16)
                }

                if !track.previewUrl.isEmpty {
                    Button {
                        vm.playPreview(track)
                    } label: {
                        HStack {
                            Image(systemName: "play.fill")
                            Text("Play 30s Preview").fontWeight(.bold)
                        }
                        .foregroundStyle(mono.activePillFg)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 13)
                        .background(mono.activePillBg, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(18)
        }
    }

    private func infoRow(_ key: String, _ value: String, mono: MonoPalette) -> some View {
        HStack(alignment: .top) {
            Text(key)
                .font(.system(size: 13.5))
                .foregroundStyle(mono.fgSecondary)
            Spacer()
            Text(value)
                .font(.system(size: 13.5, weight: .semibold))
                .foregroundStyle(mono.fg)
                .multilineTextAlignment(.trailing)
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
                            Text(src.displayName)
                                .font(.system(size: 15.5, weight: .semibold))
                                .foregroundStyle(mono.fg)
                            Text(found.map { $0.timingType.badgeLabel } ?? src.subtitle)
                                .font(.system(size: 12))
                                .foregroundStyle(mono.fgSecondary)
                        }
                        Spacer()
                        if isSelected {
                            Image(systemName: "checkmark").fontWeight(.bold).foregroundStyle(mono.fg)
                        }
                    }
                }
            }
            .navigationTitle("Lyrics Sources")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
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
                            } placeholder: {
                                Rectangle().fill(mono.fg.opacity(0.1))
                            }
                            .frame(height: 290)
                            .clipped()

                            LinearGradient(
                                colors: [.clear, mono.bg.opacity(0.6), mono.bg],
                                startPoint: .center,
                                endPoint: .bottom
                            )
                            .frame(height: 150)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(artist.isGroup ? "GROUP" : "ARTIST")
                                    .font(.system(size: 11, weight: .bold))
                                    .tracking(1.2)
                                    .foregroundStyle(mono.fgSecondary)
                                Text(artist.name)
                                    .font(.system(size: 32, weight: .heavy))
                                    .foregroundStyle(mono.fg)
                            }
                            .padding(.horizontal, 18)
                            .padding(.bottom, 10)
                        }

                        // Stats
                        HStack(spacing: 10) {
                            if artist.fanCount > 0 {
                                statBox("Deezer Fans", formatFans(artist.fanCount), mono: mono)
                            }
                            if !artist.origin.isEmpty {
                                statBox("Origin", artist.origin, mono: mono)
                            }
                            if !artist.formed.isEmpty {
                                statBox("Active", artist.formed, mono: mono)
                            }
                        }
                        .padding(.horizontal, 18)

                        // Group Members (only shown for groups!)
                        if artist.isGroup && !artist.members.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("MEMBERS")
                                    .font(.system(size: 11, weight: .bold))
                                    .tracking(1.0)
                                    .foregroundStyle(mono.fgMuted)
                                    .padding(.horizontal, 18)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 14) {
                                        ForEach(artist.members) { member in
                                            Button {
                                                vm.openArtist(name: member.name, mbId: member.mbArtistId)
                                            } label: {
                                                VStack(spacing: 6) {
                                                    Circle()
                                                        .fill(mono.cardFill)
                                                        .frame(width: 60, height: 60)
                                                        .overlay(Text(String(member.name.prefix(1))).font(.headline.bold()).foregroundStyle(mono.fg))
                                                        .overlay(Circle().stroke(mono.cardBorder, lineWidth: 0.9))
                                                    Text(member.name)
                                                        .font(.system(size: 11.5, weight: .semibold))
                                                        .foregroundStyle(mono.fg)
                                                        .lineLimit(1)
                                                }
                                                .frame(width: 68)
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                    .padding(.horizontal, 18)
                                }
                            }
                        }

                        if !artist.bio.isEmpty {
                            GlassCard(cornerRadius: 20, blurLevel: vm.settings.glassBlurLevel) {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text("ABOUT")
                                        .font(.system(size: 11, weight: .bold))
                                        .tracking(1.0)
                                        .foregroundStyle(mono.fgMuted)
                                    Text(artist.bio)
                                        .font(.system(size: 14))
                                        .foregroundStyle(mono.fgSecondary)
                                        .lineSpacing(3)
                                }
                                .padding(16)
                            }
                            .padding(.horizontal, 18)
                        }

                        if !artist.links.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("CONNECT")
                                    .font(.system(size: 11, weight: .bold))
                                    .tracking(1.0)
                                    .foregroundStyle(mono.fgMuted)
                                    .padding(.horizontal, 18)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 10) {
                                        ForEach(artist.links) { link in
                                            if let url = URL(string: link.url) {
                                                Link(destination: url) {
                                                    HStack(spacing: 6) {
                                                        Image(systemName: link.icon)
                                                        Text(link.platform)
                                                            .font(.system(size: 13, weight: .semibold))
                                                    }
                                                    .foregroundStyle(mono.fg)
                                                    .padding(.horizontal, 14)
                                                    .padding(.vertical, 9)
                                                    .background(.ultraThinMaterial, in: Capsule())
                                                    .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                                                }
                                            }
                                        }
                                    }
                                    .padding(.horizontal, 18)
                                }
                            }
                        }

                        if !artist.topTracks.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("TOP TRACKS")
                                    .font(.system(size: 11, weight: .bold))
                                    .tracking(1.0)
                                    .foregroundStyle(mono.fgMuted)
                                    .padding(.horizontal, 18)
                                ForEach(artist.topTracks) { t in
                                    Button {
                                        dismiss()
                                        vm.openTrack(t, saveToHistory: true)
                                    } label: {
                                        HStack(spacing: 12) {
                                            AsyncImage(url: URL(string: t.artworkUrl)) { img in
                                                img.resizable().aspectRatio(contentMode: .fill)
                                            } placeholder: {
                                                RoundedRectangle(cornerRadius: 10).fill(mono.fg.opacity(0.1))
                                            }
                                            .frame(width: 46, height: 46)
                                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                            VStack(alignment: .leading, spacing: 2) {
                                                Text(t.title).font(.system(size: 14.5, weight: .semibold)).foregroundStyle(mono.fg).lineLimit(1)
                                                Text(t.album).font(.system(size: 12)).foregroundStyle(mono.fgSecondary).lineLimit(1)
                                            }
                                            Spacer()
                                            Image(systemName: "play.circle").font(.title3).foregroundStyle(mono.fgMuted)
                                        }
                                        .padding(.horizontal, 18)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }

                        if vm.isLoadingArtist {
                            HStack {
                                Spacer()
                                ProgressView().tint(mono.fg)
                                Spacer()
                            }
                        }
                        Spacer().frame(height: 24)
                    }
                }
            }
            .background(mono.bg.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }

    private func statBox(_ label: String, _ value: String, mono: MonoPalette) -> some View {
        GlassCard(cornerRadius: 16, blurLevel: vm.settings.glassBlurLevel) {
            VStack(alignment: .leading, spacing: 2) {
                Text(value).font(.system(size: 15, weight: .bold)).foregroundStyle(mono.fg).lineLimit(1)
                Text(label).font(.system(size: 11)).foregroundStyle(mono.fgMuted)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
        }
    }

    private func formatFans(_ n: Int) -> String {
        if n >= 1_000_000 { return String(format: "%.1fM", Double(n) / 1_000_000.0) }
        if n >= 1_000 { return String(format: "%.1fK", Double(n) / 1_000.0) }
        return "\(n)"
    }
}
