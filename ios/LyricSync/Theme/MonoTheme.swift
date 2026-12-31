import SwiftUI

struct MonoPalette {
    let isDark: Bool

    var bg: Color { isDark ? Color.black : Color(red: 0.96, green: 0.96, blue: 0.97) }
    var bgElevated: Color { isDark ? Color(white: 0.08) : Color.white }
    var fg: Color { isDark ? Color.white : Color(red: 0.05, green: 0.05, blue: 0.07) }
    var fgSecondary: Color { isDark ? Color.white.opacity(0.68) : Color.black.opacity(0.62) }
    var fgMuted: Color { isDark ? Color.white.opacity(0.44) : Color.black.opacity(0.42) }
    var fgInverted: Color { isDark ? Color.black : Color.white }
    var divider: Color { isDark ? Color.white.opacity(0.11) : Color.black.opacity(0.09) }
    var cardFill: Color { isDark ? Color.white.opacity(0.08) : Color.white.opacity(0.76) }
    var cardBorder: Color { isDark ? Color.white.opacity(0.18) : Color.black.opacity(0.10) }
    var activePillBg: Color { isDark ? Color.white : Color(red: 0.06, green: 0.06, blue: 0.08) }
    var activePillFg: Color { isDark ? Color.black : Color.white }
    var rimTop: Color { isDark ? Color.white.opacity(0.32) : Color.white.opacity(0.92) }
    var rimBottom: Color { isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.08) }

    static func current(for colorScheme: ColorScheme) -> MonoPalette {
        MonoPalette(isDark: colorScheme == .dark)
    }
}

struct AmbientGlassBackground<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    var blurLevel: Double = 24
    var artworkUrl: String? = nil
    @ViewBuilder var content: () -> Content

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        ZStack {
            mono.bg.ignoresSafeArea()

            // Subtle ambient monochrome depth orbs
            GeometryReader { geo in
                Circle()
                    .fill(mono.isDark ? Color.white.opacity(0.09) : Color.black.opacity(0.06))
                    .frame(width: geo.size.width * 0.9, height: geo.size.width * 0.9)
                    .blur(radius: 90)
                    .offset(x: -geo.size.width * 0.25, y: -geo.size.height * 0.08)
                Circle()
                    .fill(mono.isDark ? Color.white.opacity(0.06) : Color.black.opacity(0.045))
                    .frame(width: geo.size.width * 0.85, height: geo.size.width * 0.85)
                    .blur(radius: 95)
                    .offset(x: geo.size.width * 0.35, y: geo.size.height * 0.45)
            }
            .ignoresSafeArea()

            if let artworkUrl, let url = URL(string: artworkUrl), !artworkUrl.isEmpty {
                AsyncImage(url: url) { image in
                    image
                        .resizable()
                        .aspectRatio(contentMode: .fill)
                        .saturation(0.18)
                        .blur(radius: max(22, blurLevel * 1.4))
                        .opacity(mono.isDark ? 0.28 : 0.18)
                } placeholder: {
                    EmptyView()
                }
                .ignoresSafeArea()
            }

            content()
        }
    }
}

struct GlassCard<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    var cornerRadius: CGFloat = 22
    var blurLevel: Double = 24
    @ViewBuilder var content: () -> Content

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        content()
            .background {
                ZStack {
                    if blurLevel >= 1 {
                        shape.fill(mono.isDark ? .ultraThinMaterial : .regularMaterial)
                            .opacity(min(1.0, blurLevel / 24.0))
                    }
                    shape.fill(mono.cardFill)
                }
            }
            .clipShape(shape)
            .overlay {
                shape.stroke(
                    LinearGradient(
                        colors: [mono.rimTop, mono.cardBorder, mono.rimBottom],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: 0.9
                )
            }
    }
}

struct GlassCircleButton: View {
    @Environment(\.colorScheme) private var colorScheme
    let systemName: String
    var size: CGFloat = 40
    var action: () -> Void

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: size * 0.42, weight: .semibold))
                .foregroundStyle(mono.fg)
                .frame(width: size, height: size)
                .background(.ultraThinMaterial, in: Circle())
                .overlay(Circle().stroke(mono.cardBorder, lineWidth: 0.8))
        }
        .buttonStyle(.plain)
    }
}
