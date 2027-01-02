import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var vm: AppViewModel
    @Environment(\.colorScheme) private var colorScheme
    @State private var verifyStates: [ApiKeyKind: ApiKeyVerifyState] = [:]
    @State private var notice: String? = nil
    @State private var showLanguagePicker: Bool = false

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        AmbientGlassBackground(blurLevel: vm.settings.glassBlurLevel) {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Settings")
                        .font(.system(size: 28, weight: .bold))
                        .foregroundStyle(mono.fg)
                        .padding(.top, 14)

                    // APPEARANCE
                    sectionLabel("APPEARANCE", mono: mono)
                    GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                        VStack(spacing: 14) {
                            // Theme selector
                            HStack(spacing: 6) {
                                ForEach(AppThemeMode.allCases) { mode in
                                    let selected = vm.settings.themeMode == mode
                                    Button {
                                        var next = vm.settings; next.themeMode = mode; vm.updateSettings(next)
                                    } label: {
                                        HStack(spacing: 5) {
                                            Image(systemName: mode.icon).font(.caption)
                                            Text(mode.label).font(.system(size: 13, weight: selected ? .bold : .medium))
                                        }
                                        .foregroundStyle(selected ? mono.activePillFg : mono.fgSecondary)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 9)
                                        .background { if selected { Capsule().fill(mono.activePillBg) } }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(4)
                            .background(mono.fg.opacity(0.08), in: Capsule())

                            Divider().background(mono.divider)

                            // Glass blur slider
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text("Glass blur").font(.system(size: 15, weight: .semibold)).foregroundStyle(mono.fg)
                                    Spacer()
                                    Text("\(Int((vm.settings.glassBlurLevel / 40.0 * 100).rounded()))%")
                                        .font(.system(size: 13.5, weight: .bold))
                                        .foregroundStyle(mono.fg)
                                }
                                Slider(
                                    value: Binding(
                                        get: { vm.settings.glassBlurLevel },
                                        set: { v in var next = vm.settings; next.glassBlurLevel = v; vm.updateSettings(next) }
                                    ),
                                    in: 0...40
                                )
                                .tint(mono.fg)
                            }
                        }
                        .padding(16)
                    }

                    // LYRICS
                    sectionLabel("LYRICS, ROMANIZATION & TRANSLATION", mono: mono)
                    GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                        VStack(spacing: 12) {
                            Toggle("Prioritize syllable lyrics", isOn: binding(\.prioritizeSyllableLyrics))
                            Divider().background(mono.divider)
                            Toggle("Romanize lyrics", isOn: binding(\.showRomanization))
                            Divider().background(mono.divider)
                            Toggle("Translate lyrics", isOn: binding(\.showTranslation))
                            Divider().background(mono.divider)
                            Button {
                                showLanguagePicker = true
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Translation language").font(.system(size: 15, weight: .medium)).foregroundStyle(mono.fg)
                                        Text("All global & Indian languages supported").font(.system(size: 11.5)).foregroundStyle(mono.fgMuted)
                                    }
                                    Spacer()
                                    let sel = LanguageOption.byCode(vm.settings.translationLanguageCode)
                                    Text("\(sel.label) (\(sel.nativeName))")
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(mono.fg)
                                        .lineLimit(1)
                                    Image(systemName: "chevron.right")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(mono.fgMuted)
                                }
                            }
                            .buttonStyle(.plain)
                            Divider().background(mono.divider)
                            VStack(alignment: .leading, spacing: 4) {
                                apiKeyRow(
                                    kind: .gemini,
                                    label: "Gemini API Key (AI Translation)",
                                    placeholder: "Paste Gemini API key (AIza...)",
                                    text: binding(\.geminiApiKey),
                                    mono: mono
                                )
                                Text("Translates lyrics that don't have a translation into your selected language. Get a key at aistudio.google.com/apikey.")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(mono.fgMuted)
                            }
                            Divider().background(mono.divider)
                            apiKeyRow(
                                kind: .betterLyrics,
                                label: "BetterLyrics API Key (optional)",
                                placeholder: "Leave blank for free cached mode",
                                text: binding(\.betterLyricsApiKey),
                                mono: mono
                            )
                        }
                        .padding(16)
                    }

                    // RECOGNITION
                    sectionLabel("MUSIC RECOGNITION", mono: mono)
                    GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                        VStack(spacing: 12) {
                            ForEach(RecognitionEngine.allCases) { eng in
                                let selected = vm.settings.recognitionEngine == eng
                                Button {
                                    var next = vm.settings; next.recognitionEngine = eng; vm.updateSettings(next)
                                } label: {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(eng.label).font(.system(size: 15, weight: .semibold)).foregroundStyle(mono.fg)
                                            Text(eng.description).font(.system(size: 12)).foregroundStyle(mono.fgSecondary)
                                        }
                                        Spacer()
                                        Text(selected ? "Active" : "Use")
                                            .font(.system(size: 12.5, weight: .bold))
                                            .foregroundStyle(selected ? mono.fg : mono.fgMuted)
                                    }
                                }
                                .buttonStyle(.plain)
                                Divider().background(mono.divider)
                            }
                            if vm.settings.recognitionEngine == .auddApi {
                                apiKeyRow(
                                    kind: .audd,
                                    label: "AudD API Token",
                                    placeholder: "Paste token from dashboard.audd.io",
                                    text: binding(\.auddApiToken),
                                    mono: mono
                                )
                                Divider().background(mono.divider)
                            }
                            Toggle("Long Sync", isOn: binding(\.longSyncEnabled))
                        }
                        .padding(16)
                    }

                    // OPTIONAL SONG INFO API KEYS
                    HStack {
                        sectionLabel("SONG INFO & CREDITS API KEYS (OPTIONAL)", mono: mono)
                        Spacer()
                        let hasAny = !vm.settings.discogsToken.isEmpty || !vm.settings.lastFmApiKey.isEmpty || !vm.settings.musixmatchApiKey.isEmpty
                        if hasAny {
                            Button("Verify all") {
                                if !vm.settings.discogsToken.isEmpty { verify(.discogs, vm.settings.discogsToken) }
                                if !vm.settings.lastFmApiKey.isEmpty { verify(.lastFm, vm.settings.lastFmApiKey) }
                                if !vm.settings.musixmatchApiKey.isEmpty { verify(.musixmatch, vm.settings.musixmatchApiKey) }
                            }
                            .font(.system(size: 11.5, weight: .bold))
                            .foregroundStyle(mono.fg)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(mono.fg.opacity(0.12), in: Capsule())
                        }
                    }
                    GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                        VStack(spacing: 14) {
                            apiKeyRow(kind: .discogs, label: "Discogs Personal Token", placeholder: "Optional — discogs.com", text: binding(\.discogsToken), mono: mono)
                            apiKeyRow(kind: .lastFm, label: "Last.fm API Key", placeholder: "Optional — last.fm/api", text: binding(\.lastFmApiKey), mono: mono)
                            apiKeyRow(kind: .musixmatch, label: "Musixmatch API Key", placeholder: "Optional — developer.musixmatch.com", text: binding(\.musixmatchApiKey), mono: mono)
                        }
                        .padding(16)
                    }

                    // STORAGE & ABOUT
                    sectionLabel("STORAGE & ABOUT", mono: mono)
                    GlassCard(cornerRadius: 22, blurLevel: vm.settings.glassBlurLevel) {
                        VStack(alignment: .leading, spacing: 12) {
                            HStack {
                                Text("Charts region").foregroundStyle(mono.fg)
                                Spacer()
                                Picker("Region", selection: binding(\.chartCountryCode)) {
                                    ForEach(ChartRegion.all) { r in
                                        Text("\(r.flag) \(r.label)").tag(r.code)
                                    }
                                }
                                .tint(mono.fg)
                            }
                            Divider().background(mono.divider)
                            Button("Clear lyrics cache") {
                                vm.clearLyricsCache()
                                notice = "Lyrics cache cleared."
                            }
                            .foregroundStyle(mono.fg)
                            Divider().background(mono.divider)
                            Button("Clear history") {
                                vm.clearHistory()
                                notice = "History cleared."
                            }
                            .foregroundStyle(mono.fg)
                            Divider().background(mono.divider)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("LyricSync").font(.system(size: 16, weight: .bold)).foregroundStyle(mono.fg)
                                Text("Version 1.0.5.1 (iOS)").font(.system(size: 13)).foregroundStyle(mono.fgSecondary)
                            }
                        }
                        .padding(16)
                    }

                    if let notice {
                        Text(notice).font(.caption).foregroundStyle(mono.fgSecondary)
                    }

                    Spacer().frame(height: 96)
                }
                .padding(.horizontal, 18)
            }
        }
        .sheet(isPresented: $showLanguagePicker) {
            LanguagePickerSheet(selectedCode: vm.settings.translationLanguageCode) { code in
                var next = vm.settings
                next.translationLanguageCode = code
                next.showTranslation = true
                vm.updateSettings(next)
                showLanguagePicker = false
            }
        }
    }

    private func sectionLabel(_ text: String, mono: MonoPalette) -> some View {
        Text(text)
            .font(.system(size: 11, weight: .bold))
            .tracking(0.9)
            .foregroundStyle(mono.fgMuted)
            .padding(.leading, 6)
    }

    private func binding<T>(_ keyPath: WritableKeyPath<AppSettings, T>) -> Binding<T> {
        Binding(
            get: { vm.settings[keyPath: keyPath] },
            set: { val in
                var next = vm.settings
                next[keyPath: keyPath] = val
                vm.updateSettings(next)
            }
        )
    }

    private func verify(_ kind: ApiKeyKind, _ rawValue: String) {
        let snapshot = rawValue
        verifyStates[kind] = .checking
        Task {
            let res = await ApiKeyVerifier.verify(kind: kind, rawKey: snapshot)
            await MainActor.run { verifyStates[kind] = res }
        }
    }

    private func apiKeyRow(kind: ApiKeyKind, label: String, placeholder: String, text: Binding<String>, mono: MonoPalette) -> some View {
        let state = verifyStates[kind] ?? .idle
        let isChecking = state == .checking
        let isValid: Bool = { if case .valid = state { return true }; return false }()

        return VStack(alignment: .leading, spacing: 6) {
            Text(label).font(.system(size: 13.5, weight: .medium)).foregroundStyle(mono.fg)
            HStack(spacing: 8) {
                TextField(placeholder, text: Binding(
                    get: { text.wrappedValue },
                    set: { val in
                        text.wrappedValue = val
                        verifyStates[kind] = .idle
                    }
                ))
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .padding(12)
                .background(mono.fg.opacity(0.06), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(mono.cardBorder, lineWidth: 0.8))

                Button {
                    verify(kind, text.wrappedValue)
                } label: {
                    Group {
                        if isChecking {
                            ProgressView().tint(mono.fg).scaleEffect(0.8)
                        } else {
                            Text(isValid ? "Valid" : "Verify")
                                .font(.system(size: 13, weight: .semibold))
                        }
                    }
                    .foregroundStyle(isValid ? mono.activePillFg : mono.fg)
                    .frame(minWidth: 68, minHeight: 44)
                    .background(isValid ? mono.activePillBg : mono.cardFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(isValid ? mono.fg : mono.cardBorder, lineWidth: 0.9))
                }
                .disabled(isChecking)
                .buttonStyle(.plain)
            }
            switch state {
            case .idle, .checking: EmptyView()
            case .valid(let msg):
                Label(msg, systemImage: "checkmark.circle.fill")
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(mono.isDark ? Color(red: 0.29, green: 0.87, blue: 0.50) : Color(red: 0.08, green: 0.50, blue: 0.24))
            case .invalid(let msg):
                Label(msg, systemImage: "exclamationmark.circle.fill")
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(mono.isDark ? Color(red: 0.97, green: 0.44, blue: 0.44) : Color(red: 0.73, green: 0.11, blue: 0.11))
            case .warning(let msg):
                Label(msg, systemImage: "info.circle.fill")
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(mono.isDark ? Color(red: 0.98, green: 0.75, blue: 0.14) : Color(red: 0.71, green: 0.33, blue: 0.04))
            }
        }
    }
}

private struct LanguagePickerSheet: View {
    let selectedCode: String
    let onSelect: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme
    @State private var query: String = ""
    @State private var filterTab: Int = 0 // 0 = All, 1 = Indian, 2 = World

    private var filteredIndian: [LanguageOption] {
        guard filterTab != 2 else { return [] }
        return LanguageOption.indianLanguages.filter(matches)
    }

    private var filteredWorld: [LanguageOption] {
        guard filterTab != 1 else { return [] }
        return LanguageOption.worldLanguages.filter(matches)
    }

    private func matches(_ lang: LanguageOption) -> Bool {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return true }
        return lang.label.localizedCaseInsensitiveContains(q) ||
            lang.nativeName.localizedCaseInsensitiveContains(q) ||
            lang.code.localizedCaseInsensitiveContains(q)
    }

    var body: some View {
        let mono = MonoPalette.current(for: colorScheme)
        NavigationStack {
            VStack(spacing: 10) {
                Picker("Region", selection: $filterTab) {
                    Text("All").tag(0)
                    Text("Indian").tag(1)
                    Text("World").tag(2)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.top, 6)

                List {
                    if !filteredIndian.isEmpty {
                        Section("Indian Languages (\(filteredIndian.count))") {
                            ForEach(filteredIndian) { lang in
                                row(lang, mono: mono)
                            }
                        }
                    }
                    if !filteredWorld.isEmpty {
                        Section("World Languages (\(filteredWorld.count))") {
                            ForEach(filteredWorld) { lang in
                                row(lang, mono: mono)
                            }
                        }
                    }
                    if filteredIndian.isEmpty && filteredWorld.isEmpty {
                        Text("No languages match \"\(query)\"")
                            .foregroundStyle(mono.fgMuted)
                    }
                }
                .listStyle(.insetGrouped)
            }
            .navigationTitle("Translation Language")
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $query, prompt: "Search language or script…")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }

    private func row(_ lang: LanguageOption, mono: MonoPalette) -> some View {
        let isSelected = lang.code.caseInsensitiveCompare(selectedCode) == .orderedSame
        return Button {
            onSelect(lang.code)
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(lang.label)
                        .font(.system(size: 15, weight: isSelected ? .bold : .medium))
                        .foregroundStyle(mono.fg)
                    Text("\(lang.nativeName) · \(lang.code)")
                        .font(.system(size: 12))
                        .foregroundStyle(mono.fgSecondary)
                }
                Spacer()
                if isSelected {
                    Image(systemName: "checkmark")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(mono.fg)
                }
            }
        }
        .buttonStyle(.plain)
    }
}
