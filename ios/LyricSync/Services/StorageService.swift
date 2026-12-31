import Foundation

final class StorageService {
    static let shared = StorageService()
    private let defaults = UserDefaults.standard
    private let settingsKey = "lyricsync_settings_v1"
    private let historyKey = "lyricsync_history_v1"
    private let lyricsCacheKey = "lyricsync_lyrics_cache_v1"

    func loadSettings() -> AppSettings {
        guard let data = defaults.data(forKey: settingsKey),
              let decoded = try? JSONDecoder().decode(AppSettings.self, from: data) else {
            return AppSettings()
        }
        return decoded
    }

    func saveSettings(_ settings: AppSettings) {
        if let data = try? JSONEncoder().encode(settings) {
            defaults.set(data, forKey: settingsKey)
        }
    }

    func loadHistory() -> [TrackItem] {
        guard let data = defaults.data(forKey: historyKey),
              let decoded = try? JSONDecoder().decode([TrackItem].self, from: data) else {
            return []
        }
        return decoded
    }

    func saveHistory(_ history: [TrackItem]) {
        if let data = try? JSONEncoder().encode(Array(history.prefix(200))) {
            defaults.set(data, forKey: historyKey)
        }
    }

    func clearHistory() {
        defaults.removeObject(forKey: historyKey)
    }

    func loadCachedLyrics(trackKey: String, source: LyricsSourceId) -> LyricsResult? {
        guard let dict = defaults.dictionary(forKey: lyricsCacheKey),
              let data = dict["\(trackKey)::\(source.rawValue)"] as? Data else {
            return nil
        }
        return try? JSONDecoder().decode(LyricsResult.self, from: data)
    }

    func saveCachedLyrics(trackKey: String, source: LyricsSourceId, result: LyricsResult) {
        var dict = defaults.dictionary(forKey: lyricsCacheKey) ?? [:]
        if let data = try? JSONEncoder().encode(result) {
            dict["\(trackKey)::\(source.rawValue)"] = data
            defaults.set(dict, forKey: lyricsCacheKey)
        }
    }

    func clearLyricsCache() {
        defaults.removeObject(forKey: lyricsCacheKey)
    }
}
