import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    var onOpenSearch: () -> Void
    @State private var pulse = false

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        AmbientGlassBackground(blurLevel: vm.settings.glassBlurLevel) {
            VStack(spacing: 0) {
                // Top bar: Long Sync toggle + Search button
                HStack {
                    Button {
                        var next = vm.settings
                        next.longSyncEnabled.toggle()
                        vm.updateSettings(next)
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "infinity")
                                .font(.system(size: 13, weight: .bold))
                            Text("Long Sync")
                                .font(.system(size: 13, weight: .semibold))
                        }
                        .foregroundStyle(vm.settings.longSyncEnabled ? mono.activePillFg : mono.fg)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background {
                            if vm.settings.longSyncEnabled {
                                Capsule().fill(mono.activePillBg)
                            } else {
                                Capsule().fill(.ultraThinMaterial)
                            }
                        }
                        .overlay(Capsule().stroke(mono.cardBorder, lineWidth: 0.8))
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    GlassCircleButton(systemName: "magnifyingglass", size: 42, action: onOpenSearch)
                }
                .padding(.horizontal, 20)
                .padding(.top, 12)

                Spacer()

                // Prompt & Phase
                VStack(spacing: 6) {
                    Text(vm.isListening ? vm.listeningPhase : "Tap to LyricSync")
                        .font(.system(size: 26, weight: .bold))
                        .foregroundStyle(mono.fg)
                        .multilineTextAlignment(.center)
                    Text(vm.settings.longSyncEnabled
                         ? "Long Sync active — listens continuously until matched"
                         : "Live syllable lyrics synced to the song around you")
                        .font(.system(size: 13.5))
                        .foregroundStyle(mono.fgSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
                }

                Spacer().frame(height: 44)

                // Iconic LyricSync logo orb + sonar rings
                ZStack {
                    ForEach(0..<3, id: \.self) { idx in
                        Circle()
                            .stroke(mono.fg.opacity(vm.isListening ? 0.28 : 0.14), lineWidth: 1.4)
                            .frame(width: 170, height: 170)
                            .scaleEffect(vm.isListening
                                         ? (1.1 + CGFloat(vm.amplitude) * 0.55 + CGFloat(idx) * 0.22)
                                         : (pulse ? 1.42 + CGFloat(idx) * 0.18 : 1.05 + CGFloat(idx) * 0.12))
                            .opacity(vm.isListening ? max(0.08, 0.55 - Double(idx) * 0.15) : (pulse ? 0.08 : 0.24))
                            .animation(.easeInOut(duration: 1.9).repeatForever(autoreverses: true).delay(Double(idx) * 0.25), value: pulse)
                            .animation(.spring(response: 0.18, dampingFraction: 0.65), value: vm.amplitude)
                    }

                    Button {
                        vm.toggleListen()
                    } label: {
                        ZStack {
                            Circle()
                                .fill(mono.activePillBg)
                                .frame(width: 168, height: 168)
                                .shadow(color: mono.fg.opacity(vm.isListening ? 0.34 : 0.18), radius: vm.isListening ? 34 : 22, y: 10)
                            Image(mono.isDark ? "LogoBlack" : "LogoWhite")
                                .resizable()
                                .scaledToFit()
                                .frame(width: 88, height: 88)
                        }
                        .scaleEffect(vm.isListening ? 1.0 + CGFloat(vm.amplitude) * 0.08 : 1.0)
                    }
                    .buttonStyle(.plain)
                }
                .onAppear { pulse = true }

                if let err = vm.statusError {
                    Text(err)
                        .font(.system(size: 12.5, weight: .medium))
                        .foregroundStyle(Color.red.opacity(0.9))
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)
                        .padding(.top, 28)
                }

                Spacer()

                // Recent match preview card
                if let latest = vm.history.first {
                    Button {
                        vm.openTrack(latest, saveToHistory: false)
                    } label: {
                        GlassCard(cornerRadius: 20, blurLevel: vm.settings.glassBlurLevel) {
                            HStack(spacing: 12) {
                                AsyncImage(url: URL(string: latest.artworkUrl)) { img in
                                    img.resizable().aspectRatio(contentMode: .fill)
                                } placeholder: {
                                    RoundedRectangle(cornerRadius: 12).fill(mono.fg.opacity(0.1))
                                }
                                .frame(width: 48, height: 48)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                                VStack(alignment: .leading, spacing: 2) {
                                    Text("RECENT MATCH")
                                        .font(.system(size: 10, weight: .bold))
                                        .tracking(0.8)
                                        .foregroundStyle(mono.fgMuted)
                                    Text(latest.title)
                                        .font(.system(size: 15, weight: .semibold))
                                        .foregroundStyle(mono.fg)
                                        .lineLimit(1)
                                    Text(latest.artist)
                                        .font(.system(size: 12.5))
                                        .foregroundStyle(mono.fgSecondary)
                                        .lineLimit(1)
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(mono.fgMuted)
                            }
                            .padding(12)
                        }
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 20)
                    .padding(.bottom, 92)
                } else {
                    Spacer().frame(height: 92)
                }
            }
        }
    }
}
