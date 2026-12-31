import SwiftUI

struct LibraryView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        AmbientGlassBackground(blurLevel: vm.settings.glassBlurLevel) {
            VStack(alignment: .leading, spacing: 14) {
                Text("Library")
                    .font(.system(size: 28, weight: .bold))
                    .foregroundStyle(mono.fg)
                    .padding(.horizontal, 20)
                    .padding(.top, 14)

                if vm.history.isEmpty {
                    VStack(spacing: 12) {
                        Image(systemName: "waveform")
                            .font(.system(size: 40))
                            .foregroundStyle(mono.fgMuted)
                        Text("No songs identified yet")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(mono.fg)
                        Text("Tap the LyricSync button to build your history.")
                            .font(.system(size: 13))
                            .foregroundStyle(mono.fgSecondary)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView(showsIndicators: false) {
                        LazyVStack(spacing: 10) {
                            ForEach(vm.history) { track in
                                trackRow(track, mono: mono)
                            }
                            Spacer().frame(height: 92)
                        }
                        .padding(.horizontal, 18)
                    }
                }
            }
        }
    }

    private func trackRow(_ track: TrackItem, mono: MonoPalette) -> some View {
        Button {
            vm.openTrack(track, saveToHistory: false)
        } label: {
            GlassCard(cornerRadius: 18, blurLevel: vm.settings.glassBlurLevel) {
                HStack(spacing: 12) {
                    AsyncImage(url: URL(string: track.artworkUrl)) { img in
                        img.resizable().aspectRatio(contentMode: .fill)
                    } placeholder: {
                        RoundedRectangle(cornerRadius: 12).fill(mono.fg.opacity(0.1))
                    }
                    .frame(width: 52, height: 52)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(mono.fg).lineLimit(1)
                        Text(track.artist).font(.system(size: 12.5)).foregroundStyle(mono.fgSecondary).lineLimit(1)
                    }
                    Spacer()
                    Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(mono.fgMuted)
                }
                .padding(10)
            }
        }
        .buttonStyle(.plain)
    }
}

struct ChartsView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    var onOpenSearch: () -> Void

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        let region = ChartRegion.all.first { $0.code == vm.settings.chartCountryCode } ?? ChartRegion.all[0]
        AmbientGlassBackground(blurLevel: vm.settings.glassBlurLevel) {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Charts")
                            .font(.system(size: 28, weight: .bold))
                            .foregroundStyle(mono.fg)
                        Text("\(region.flag) Top Songs · \(region.label)")
                            .font(.system(size: 13))
                            .foregroundStyle(mono.fgSecondary)
                    }
                    Spacer()
                    GlassCircleButton(systemName: "magnifyingglass", size: 40, action: onOpenSearch)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                ScrollView(showsIndicators: false) {
                    LazyVStack(spacing: 10) {
                        ForEach(Array(vm.charts.enumerated()), id: \.element.id) { idx, track in
                            Button {
                                vm.openTrack(track, saveToHistory: true)
                            } label: {
                                GlassCard(cornerRadius: 18, blurLevel: vm.settings.glassBlurLevel) {
                                    HStack(spacing: 12) {
                                        Text("\(idx + 1)")
                                            .font(.system(size: 15, weight: .bold))
                                            .foregroundStyle(mono.fgMuted)
                                            .frame(width: 24)
                                        AsyncImage(url: URL(string: track.artworkUrl)) { img in
                                            img.resizable().aspectRatio(contentMode: .fill)
                                        } placeholder: {
                                            RoundedRectangle(cornerRadius: 10).fill(mono.fg.opacity(0.1))
                                        }
                                        .frame(width: 48, height: 48)
                                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(track.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(mono.fg).lineLimit(1)
                                            Text(track.artist).font(.system(size: 12.5)).foregroundStyle(mono.fgSecondary).lineLimit(1)
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(mono.fgMuted)
                                    }
                                    .padding(10)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                        Spacer().frame(height: 92)
                    }
                    .padding(.horizontal, 18)
                }
                .refreshable { await vm.loadCharts() }
            }
        }
    }
}

struct SearchView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        NavigationStack {
            VStack(spacing: 12) {
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass").foregroundStyle(mono.fgMuted)
                    TextField("Search songs or artists…", text: $vm.searchQuery)
                        .submitLabel(.search)
                        .onSubmit { Task { await vm.performSearch() } }
                    if !vm.searchQuery.isEmpty {
                        Button { vm.searchQuery = ""; vm.searchResults = [] } label: {
                            Image(systemName: "xmark.circle.fill").foregroundStyle(mono.fgMuted)
                        }
                    }
                }
                .padding(12)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(mono.cardBorder, lineWidth: 0.8))
                .padding(.horizontal, 16)

                if vm.isSearching {
                    ProgressView().tint(mono.fg).padding(.top, 30)
                    Spacer()
                } else {
                    List(vm.searchResults) { track in
                        Button {
                            dismiss()
                            vm.openTrack(track, saveToHistory: true)
                        } label: {
                            HStack(spacing: 12) {
                                AsyncImage(url: URL(string: track.artworkUrl)) { img in
                                    img.resizable().aspectRatio(contentMode: .fill)
                                } placeholder: {
                                    RoundedRectangle(cornerRadius: 8).fill(mono.fg.opacity(0.1))
                                }
                                .frame(width: 46, height: 46)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(track.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(mono.fg)
                                    Text(track.artist).font(.system(size: 12.5)).foregroundStyle(mono.fgSecondary)
                                }
                            }
                        }
                    }
                    .listStyle(.plain)
                }
            }
            .background(mono.bg.ignoresSafeArea())
            .navigationTitle("Search")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}

private struct ArtistShelfItem: Identifiable {
    var id: String { name.lowercased() }
    let name: String
    let artworkUrl: String
    let trackCount: Int
    let latestTitle: String
}

struct ArtistsView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    @State private var filterText: String = ""
    @State private var showArtistSheet: Bool = false

    private var artists: [ArtistShelfItem] {
        var grouped: [String: (name: String, tracks: [TrackItem])] = [:]
        for track in vm.history {
            let clean = track.artist
                .components(separatedBy: " feat.").first?
                .components(separatedBy: " ft.").first?
                .components(separatedBy: " & ").first?
                .components(separatedBy: ",").first?
                .trimmingCharacters(in: .whitespacesAndNewlines) ?? track.artist
            guard !clean.isEmpty else { continue }
            let key = clean.lowercased()
            if var entry = grouped[key] {
                entry.tracks.append(track)
                grouped[key] = entry
            } else {
                grouped[key] = (name: clean, tracks: [track])
            }
        }
        let all = grouped.values.map { entry -> ArtistShelfItem in
            let first = entry.tracks[0]
            let art = entry.tracks.first { !$0.artworkUrl.isEmpty }?.artworkUrl ?? ""
            return ArtistShelfItem(
                name: entry.name,
                artworkUrl: art,
                trackCount: entry.tracks.count,
                latestTitle: first.title
            )
        }.sorted {
            if $0.trackCount != $1.trackCount { return $0.trackCount > $1.trackCount }
            return $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending
        }
        let q = filterText.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return all }
        return all.filter {
            $0.name.localizedCaseInsensitiveContains(q) ||
                $0.latestTitle.localizedCaseInsensitiveContains(q)
        }
    }

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        AmbientGlassBackground(blurLevel: vm.settings.glassBlurLevel) {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Artists")
                        .font(.system(size: 28, weight: .bold))
                        .foregroundStyle(mono.fg)
                    Text("\(artists.count) artist\(artists.count == 1 ? "" : "s") from discovered songs")
                        .font(.system(size: 13))
                        .foregroundStyle(mono.fgSecondary)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                if !vm.history.isEmpty {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").foregroundStyle(mono.fgMuted)
                        TextField("Filter artists…", text: $filterText)
                            .foregroundStyle(mono.fg)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(mono.cardBorder, lineWidth: 0.8))
                    .padding(.horizontal, 18)
                }

                if artists.isEmpty {
                    VStack(spacing: 12) {
                        Image(systemName: "person.2.fill")
                            .font(.system(size: 40))
                            .foregroundStyle(mono.fgMuted)
                        Text(vm.history.isEmpty ? "No artists yet" : "No matching artists")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(mono.fg)
                        Text(vm.history.isEmpty ? "Recognize songs to build your Liquid Glass artists shelf." : "Try another artist name.")
                            .font(.system(size: 13))
                            .foregroundStyle(mono.fgSecondary)
                            .multilineTextAlignment(.center)
                    }
                    .padding(.horizontal, 32)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView(showsIndicators: false) {
                        LazyVStack(spacing: 10) {
                            ForEach(artists) { artist in
                                Button {
                                    vm.openArtist(name: artist.name)
                                    showArtistSheet = true
                                } label: {
                                    GlassCard(cornerRadius: 20, blurLevel: vm.settings.glassBlurLevel) {
                                        HStack(spacing: 12) {
                                            AsyncImage(url: URL(string: artist.artworkUrl)) { img in
                                                img.resizable().aspectRatio(contentMode: .fill)
                                            } placeholder: {
                                                Circle().fill(mono.fg.opacity(0.1))
                                                    .overlay(Image(systemName: "person.fill").foregroundStyle(mono.fgMuted))
                                            }
                                            .frame(width: 54, height: 54)
                                            .clipShape(Circle())
                                            .overlay(Circle().stroke(mono.cardBorder, lineWidth: 0.8))

                                            VStack(alignment: .leading, spacing: 2) {
                                                Text(artist.name)
                                                    .font(.system(size: 16, weight: .semibold))
                                                    .foregroundStyle(mono.fg)
                                                    .lineLimit(1)
                                                Text("\(artist.trackCount) song\(artist.trackCount == 1 ? "" : "s") · \(artist.latestTitle)")
                                                    .font(.system(size: 12.5))
                                                    .foregroundStyle(mono.fgSecondary)
                                                    .lineLimit(1)
                                            }
                                            Spacer()
                                            Image(systemName: "chevron.right")
                                                .font(.caption.bold())
                                                .foregroundStyle(mono.fgMuted)
                                        }
                                        .padding(12)
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                            Spacer().frame(height: 92)
                        }
                        .padding(.horizontal, 18)
                    }
                }
            }
        }
        .sheet(isPresented: $showArtistSheet) {
            ArtistProfileSheet()
                .environmentObject(vm)
                .preferredColorScheme(vm.preferredColorScheme)
        }
    }
}

