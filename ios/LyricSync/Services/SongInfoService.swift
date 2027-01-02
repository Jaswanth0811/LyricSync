import Foundation

enum SongInfoService {
    private static let mbUserAgent = "LyricSync-iOS/1.0.5.1 (https://github.com/Jaswanth0811/LyricSync; iOS)"

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? s
    }

    private static func fetchJSON(_ urlStr: String, headers: [String: String] = [:]) async -> Any? {
        guard let url = URL(string: urlStr) else { return nil }
        var req = URLRequest(url: url, timeoutInterval: 9)
        req.setValue(mbUserAgent, forHTTPHeaderField: "User-Agent")
        headers.forEach { req.setValue($1, forHTTPHeaderField: $0) }
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            return nil
        }
        return try? JSONSerialization.jsonObject(with: data)
    }

    // MARK: - Search & Charts (iTunes / Apple Marketing Tools)
    static func searchTracks(query: String, limit: Int = 20) async -> [TrackItem] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return [] }
        guard let json = await fetchJSON("https://itunes.apple.com/search?term=\(enc(q))&entity=song&limit=\(limit)") as? [String: Any],
              let results = json["results"] as? [[String: Any]] else { return [] }
        return results.compactMap { parseItunesTrack($0) }
    }

    static func fetchCharts(countryCode: String, limit: Int = 25) async -> [TrackItem] {
        let code = countryCode.lowercased()
        if let json = await fetchJSON("https://rss.applemarketingtools.com/api/v2/\(code)/music/most-played/\(limit)/songs.json") as? [String: Any],
           let feed = json["feed"] as? [String: Any],
           let results = feed["results"] as? [[String: Any]] {
            return results.compactMap { obj in
                guard let name = obj["name"] as? String, let artist = obj["artistName"] as? String else { return nil }
                let art = (obj["artworkUrl100"] as? String ?? "").replacingOccurrences(of: "100x100", with: "600x600")
                return TrackItem(
                    id: "chart_\(obj["id"].map { String(describing: $0) } ?? "\(name)_\(artist)")",
                    title: name,
                    artist: artist,
                    artworkUrl: art,
                    releaseDate: obj["releaseDate"] as? String ?? "",
                    appleMusicUrl: obj["url"] as? String ?? ""
                )
            }
        }
        return []
    }

    static func enrichFromItunes(_ track: TrackItem) async -> TrackItem {
        let q = enc("\(track.title) \(track.artist)")
        guard let json = await fetchJSON("https://itunes.apple.com/search?term=\(q)&entity=song&limit=3") as? [String: Any],
              let results = json["results"] as? [[String: Any]],
              let best = results.first else { return track }
        var copy = track
        if copy.artworkUrl.isEmpty {
            copy.artworkUrl = (best["artworkUrl100"] as? String ?? "").replacingOccurrences(of: "100x100", with: "800x800")
        }
        if copy.album.isEmpty { copy.album = best["collectionName"] as? String ?? "" }
        if copy.genre.isEmpty { copy.genre = best["primaryGenreName"] as? String ?? "" }
        if copy.previewUrl.isEmpty { copy.previewUrl = best["previewUrl"] as? String ?? "" }
        if copy.durationMs == 0 { copy.durationMs = (best["trackTimeMillis"] as? NSNumber)?.intValue ?? 0 }
        if copy.releaseDate.isEmpty { copy.releaseDate = String((best["releaseDate"] as? String ?? "").prefix(10)) }
        if copy.appleMusicUrl.isEmpty { copy.appleMusicUrl = best["trackViewUrl"] as? String ?? "" }
        return copy
    }

    private static func parseItunesTrack(_ obj: [String: Any]) -> TrackItem? {
        guard let title = obj["trackName"] as? String, let artist = obj["artistName"] as? String else { return nil }
        return TrackItem(
            id: "itunes_\(obj["trackId"].map { String(describing: $0) } ?? "\(title)_\(artist)")",
            title: title,
            artist: artist,
            album: obj["collectionName"] as? String ?? "",
            artworkUrl: (obj["artworkUrl100"] as? String ?? "").replacingOccurrences(of: "100x100", with: "800x800"),
            previewUrl: obj["previewUrl"] as? String ?? "",
            genre: obj["primaryGenreName"] as? String ?? "",
            releaseDate: String((obj["releaseDate"] as? String ?? "").prefix(10)),
            durationMs: (obj["trackTimeMillis"] as? NSNumber)?.intValue ?? 0,
            appleMusicUrl: obj["trackViewUrl"] as? String ?? ""
        )
    }

    // MARK: - Song & Artist Profile (MusicBrainz / Wikipedia / TheAudioDB / Deezer)
    static func fetchSongInfo(track: TrackItem) async -> SongInfoData {
        var info = SongInfoData(
            isLoading: false,
            trackTitle: track.title,
            artistName: track.artist,
            album: track.album,
            releaseDate: track.releaseDate,
            durationMs: track.durationMs,
            isrc: track.isrc,
            genre: track.genre
        )
        let primary = track.artist.components(separatedBy: ",").first?.trimmingCharacters(in: .whitespaces) ?? track.artist
        info.primaryArtist = await fetchArtistProfile(name: primary, mbIdHint: "")
        return info
    }

    static func fetchArtistProfile(name: String, mbIdHint: String) async -> ArtistInfo {
        var artist = ArtistInfo(name: name, mbArtistId: mbIdHint)

        // 1. MusicBrainz lookup for ID, origin, type (Group vs Person), members & social links
        var mbId = mbIdHint
        if mbId.isEmpty {
            let q = enc("artist:\"\(name)\"")
            if let mbSearch = await fetchJSON("https://musicbrainz.org/ws/2/artist/?query=\(q)&limit=3&fmt=json") as? [String: Any],
               let artists = mbSearch["artists"] as? [[String: Any]] {
                let exact = artists.first { ($0["name"] as? String)?.caseInsensitiveCompare(name) == .orderedSame } ?? artists.first
                mbId = exact?["id"] as? String ?? ""
                artist.mbArtistId = mbId
                artist.isGroup = ((exact?["type"] as? String)?.lowercased() == "group")
                artist.origin = (exact?["area"] as? [String: Any])?["name"] as? String ?? ""
                if let ls = exact?["life-span"] as? [String: Any], let begin = ls["begin"] as? String {
                    artist.formed = String(begin.prefix(4))
                }
            }
        }

        if !mbId.isEmpty {
            if let detail = await fetchJSON("https://musicbrainz.org/ws/2/artist/\(mbId)?inc=url-rels+artist-rels+genres&fmt=json") as? [String: Any] {
                artist.isGroup = ((detail["type"] as? String)?.lowercased() == "group")
                if artist.origin.isEmpty {
                    artist.origin = (detail["area"] as? [String: Any])?["name"] as? String ?? ""
                }
                if artist.formed.isEmpty, let ls = detail["life-span"] as? [String: Any], let b = ls["begin"] as? String {
                    artist.formed = String(b.prefix(4))
                }
                if let genres = detail["genres"] as? [[String: Any]], let topG = genres.first?["name"] as? String {
                    artist.genre = topG.capitalized
                }
                if let rels = detail["relations"] as? [[String: Any]] {
                    var seenPlatforms = Set<String>()
                    var members: [ArtistMember] = []
                    for rel in rels {
                        let type = (rel["type"] as? String)?.lowercased() ?? ""
                        let dir = (rel["direction"] as? String)?.lowercased() ?? ""
                        if artist.isGroup && type == "member of band" && dir == "backward",
                           let mObj = rel["artist"] as? [String: Any],
                           let mName = mObj["name"] as? String,
                           let mId = mObj["id"] as? String {
                            if !members.contains(where: { $0.mbArtistId == mId }) {
                                let role = (rel["attributes"] as? [String])?.first ?? "Member"
                                members.append(ArtistMember(id: mId, name: mName, role: role.capitalized, mbArtistId: mId))
                            }
                        }
                        if let urlStr = (rel["url"] as? [String: Any])?["resource"] as? String {
                            if let link = mapGlobalSocialLink(urlStr), !seenPlatforms.contains(link.platform) {
                                seenPlatforms.insert(link.platform)
                                artist.links.append(link)
                            }
                        }
                    }
                    artist.members = Array(members.prefix(12))
                }
            }
        }

        // 2. Wikipedia bio (exact intitle search fallback)
        let wikiQ = enc("intitle:\"\(name)\"")
        if let wp = await fetchJSON("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=\(wikiQ)&format=json&srlimit=2") as? [String: Any],
           let results = (wp["query"] as? [String: Any])?["search"] as? [[String: Any]],
           let pageTitle = results.first?["title"] as? String,
           let summary = await fetchJSON("https://en.wikipedia.org/api/rest_v1/page/summary/\(enc(pageTitle.replacingOccurrences(of: " ", with: "_")))") as? [String: Any] {
            if let extract = summary["extract"] as? String, !extract.isEmpty {
                artist.bio = extract
            }
            if artist.photoUrl.isEmpty, let thumb = (summary["originalimage"] as? [String: Any])?["source"] as? String {
                artist.photoUrl = thumb
            }
        }

        // 3. TheAudioDB (strict strMusicBrainzID check when available!)
        if !mbId.isEmpty,
           let tadb = await fetchJSON("https://www.theaudiodb.com/api/v1/json/123/artist-mb.php?i=\(enc(mbId))") as? [String: Any],
           let aObj = (tadb["artists"] as? [[String: Any]])?.first,
           (aObj["strMusicBrainzID"] as? String)?.caseInsensitiveCompare(mbId) == .orderedSame {
            if artist.photoUrl.isEmpty {
                artist.photoUrl = (aObj["strArtistThumb"] as? String) ?? (aObj["strArtistFanart"] as? String) ?? ""
            }
            if artist.genre.isEmpty { artist.genre = aObj["strGenre"] as? String ?? "" }
            if artist.origin.isEmpty { artist.origin = aObj["strCountry"] as? String ?? "" }
            if artist.bio.isEmpty { artist.bio = aObj["strBiographyEN"] as? String ?? "" }
        }

        // 4. Deezer exact highest-fan match (photo + fan count + top tracks)
        if let dz = await fetchJSON("https://api.deezer.com/search/artist?q=\(enc(name))&limit=5") as? [String: Any],
           let rows = dz["data"] as? [[String: Any]] {
            let exact = rows
                .filter { ($0["name"] as? String)?.caseInsensitiveCompare(name) == .orderedSame }
                .max { (($0["nb_fan"] as? Int) ?? 0) < (($1["nb_fan"] as? Int) ?? 0) }
            if let chosen = exact {
                artist.fanCount = chosen["nb_fan"] as? Int ?? 0
                if artist.photoUrl.isEmpty {
                    let pic = (chosen["picture_xl"] as? String) ?? (chosen["picture_big"] as? String) ?? ""
                    if !pic.isEmpty && !pic.contains("artist//") { artist.photoUrl = pic }
                }
                if let dzId = chosen["id"] as? Int,
                   let topJson = await fetchJSON("https://api.deezer.com/artist/\(dzId)/top?limit=6") as? [String: Any],
                   let topRows = topJson["data"] as? [[String: Any]] {
                    artist.topTracks = topRows.compactMap { t in
                        guard let title = t["title"] as? String else { return nil }
                        let alb = t["album"] as? [String: Any]
                        return TrackItem(
                            id: "dz_\(t["id"].map { String(describing: $0) } ?? title)",
                            title: title,
                            artist: name,
                            album: alb?["title"] as? String ?? "",
                            artworkUrl: (alb?["cover_big"] as? String) ?? (alb?["cover_medium"] as? String) ?? "",
                            previewUrl: t["preview"] as? String ?? "",
                            durationMs: ((t["duration"] as? Int) ?? 0) * 1000
                        )
                    }
                }
            }
        }

        return artist
    }

    private static func mapGlobalSocialLink(_ raw: String) -> ArtistLink? {
        let lower = raw.lowercased()
        if lower.contains("instagram.com") { return .init(id: "ig", platform: "Instagram", icon: "camera", url: raw) }
        if lower.contains("youtube.com") || lower.contains("youtu.be") { return .init(id: "yt", platform: "YouTube", icon: "play.rectangle.fill", url: raw) }
        if lower.contains("open.spotify.com") { return .init(id: "sp", platform: "Spotify", icon: "waveform.circle.fill", url: raw) }
        if lower.contains("music.apple.com") { return .init(id: "am", platform: "Apple Music", icon: "music.note", url: raw) }
        if lower.contains("x.com") || lower.contains("twitter.com") { return .init(id: "x", platform: "X", icon: "bubble.left.fill", url: raw) }
        if lower.contains("facebook.com") { return .init(id: "fb", platform: "Facebook", icon: "globe", url: raw) }
        if lower.contains("tiktok.com") { return .init(id: "tt", platform: "TikTok", icon: "music.note.tv", url: raw) }
        if lower.contains("en.wikipedia.org") { return .init(id: "wp", platform: "Wikipedia", icon: "book.fill", url: raw) }
        return nil
    }
}
