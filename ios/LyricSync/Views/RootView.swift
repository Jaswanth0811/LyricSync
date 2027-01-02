import SwiftUI

struct RootView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    @State private var showSearch = false

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        ZStack(alignment: .bottom) {
            YouTubeAudioHostView(player: vm.youtubePlayer)
                .frame(width: 1, height: 1)
                .opacity(0.01)
                .allowsHitTesting(false)
            Group {
                switch vm.selectedTab {
                case .home: HomeView(onOpenSearch: { showSearch = true })
                case .library: LibraryView()
                case .charts: ChartsView(onOpenSearch: { showSearch = true })
                case .settings: SettingsView()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            // Floating iOS Liquid Glass Monochrome Dock
            HStack(spacing: 4) {
                ForEach(AppTab.allCases) { tab in
                    let selected = vm.selectedTab == tab
                    Button {
                        withAnimation(.spring(response: 0.32, dampingFraction: 0.78)) {
                            vm.selectedTab = tab
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: tab.icon)
                                .font(.system(size: 15, weight: .semibold))
                            if selected {
                                Text(tab.rawValue)
                                    .font(.system(size: 13, weight: .bold))
                                    .lineLimit(1)
                            }
                        }
                        .foregroundStyle(selected ? mono.activePillFg : mono.fgSecondary)
                        .padding(.horizontal, selected ? 16 : 14)
                        .padding(.vertical, 10)
                        .background {
                            if selected {
                                Capsule().fill(mono.activePillBg)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(6)
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.9))
            .shadow(color: Color.black.opacity(mono.isDark ? 0.45 : 0.14), radius: 22, y: 10)
            .padding(.bottom, 12)
        }
        .sheet(isPresented: $showSearch) {
            SearchView()
                .environmentObject(vm)
                .preferredColorScheme(vm.preferredColorScheme)
        }
        .fullScreenCover(item: $vm.activeTrack) { track in
            TrackDetailView(track: track)
                .environmentObject(vm)
                .preferredColorScheme(vm.preferredColorScheme)
        }
    }
}
