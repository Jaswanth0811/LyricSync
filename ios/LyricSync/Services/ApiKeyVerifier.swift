import Foundation

enum ApiKeyVerifier {
    static let userAgent = "LyricSync-iOS/1.0.5.1 (https://github.com/Jaswanth0811/LyricSync; iOS)"
    static let geminiModels = [
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-2.5-flash",
    ]

    static func verify(kind: ApiKeyKind, rawKey: String) async -> ApiKeyVerifyState {
        let key = rawKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if key.isEmpty {
            return kind == .betterLyrics
                ? .warning("Blank — free cached mode is active.")
                : .invalid("Enter a \(kind.rawValue) key first.")
        }
        switch kind {
        case .gemini: return await verifyGemini(key)
        case .betterLyrics: return await verifyBetterLyrics(key)
        case .audd: return await verifyAudD(key)
        case .discogs: return await verifyDiscogs(key)
        case .lastFm: return await verifyLastFm(key)
        case .musixmatch: return await verifyMusixmatch(key)
        }
    }

    private static func verifyBetterLyrics(_ key: String) async -> ApiKeyVerifyState {
        guard let url = URL(string: "https://api.betterlyrics.org/qq/getLyrics?s=Dynamite&a=BTS") else {
            return .warning("Invalid endpoint URL.")
        }
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        req.setValue(key, forHTTPHeaderField: "X-API-Key")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse else { return .warning("Unexpected response.") }
            let authMode = (http.value(forHTTPHeaderField: "x-auth-mode") ?? "").lowercased()
            let remaining = http.value(forHTTPHeaderField: "x-ratelimit-remaining") ?? ""
            let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
            let errMsg = (json?["message"] as? String) ?? (json?["error"] as? String) ?? ""

            if authMode == "invalid" { return .invalid(errMsg.isEmpty ? "Invalid BetterLyrics API key" : errMsg) }
            if http.statusCode == 401 || http.statusCode == 403 {
                return .invalid(authMode == "cache" ? "Key was not accepted (fell back to cache mode)" : (errMsg.isEmpty ? "Invalid BetterLyrics API key" : errMsg))
            }
            if http.statusCode == 429 { return .warning("Rate limited — try again shortly.") }
            if http.statusCode == 200 || (http.statusCode == 404 && !authMode.isEmpty && authMode != "cache" && authMode != "invalid") {
                return .valid("Valid BetterLyrics API key\(remaining.isEmpty ? "" : " · \(remaining) left")")
            }
            return .warning("Unexpected response (HTTP \(http.statusCode))")
        } catch {
            return .warning("Network error: \(error.localizedDescription)")
        }
    }

    private static func verifyAudD(_ token: String) async -> ApiKeyVerifyState {
        guard let url = URL(string: "https://api.audd.io/") else { return .warning("Invalid URL.") }
        let boundary = "Boundary-\(UUID().uuidString)"
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.httpMethod = "POST"
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        var body = Data()
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"api_token\"\r\n\r\n\(token)\r\n--\(boundary)--\r\n".data(using: .utf8)!)
        req.httpBody = body
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            guard let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
                return .warning("Unexpected response (HTTP \(code))")
            }
            if (json["status"] as? String)?.lowercased() == "success" { return .valid("Valid AudD API token") }
            let errObj = json["error"] as? [String: Any]
            let errCode = errObj?["error_code"] as? Int ?? 0
            let errMsg = errObj?["error_message"] as? String ?? ""
            switch errCode {
            case 900: return .invalid("Invalid or inactive AudD API token")
            case 901: return .warning("Valid token, but quota/limit reached.")
            case 700, 500, 300: return .valid("Valid AudD API token")
            default: return errMsg.isEmpty ? .warning("Unexpected response (HTTP \(code))") : .invalid(String(errMsg.prefix(120)))
            }
        } catch {
            return .warning("Network error: \(error.localizedDescription)")
        }
    }

    private static func verifyDiscogs(_ token: String) async -> ApiKeyVerifyState {
        guard let url = URL(string: "https://api.discogs.com/oauth/identity") else { return .warning("Invalid URL.") }
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("Discogs token=\(token)", forHTTPHeaderField: "Authorization")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            switch code {
            case 200:
                let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
                let username = json?["username"] as? String ?? ""
                return .valid(username.isEmpty ? "Valid Discogs personal token" : "Valid · @\(username)")
            case 401, 403: return .invalid("Invalid Discogs personal token")
            case 429: return .warning("Rate limited — try again shortly.")
            default: return .warning("Unexpected response (HTTP \(code))")
            }
        } catch {
            return .warning("Network error: \(error.localizedDescription)")
        }
    }

    private static func verifyLastFm(_ apiKey: String) async -> ApiKeyVerifyState {
        let enc = apiKey.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? apiKey
        guard let url = URL(string: "https://ws.audioscrobbler.com/2.0/?method=artist.getInfo&artist=BTS&api_key=\(enc)&format=json") else {
            return .warning("Invalid URL.")
        }
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
            let errCode = json?["error"] as? Int ?? 0
            let errMsg = json?["message"] as? String ?? ""
            if errCode == 10 { return .invalid("Invalid Last.fm API key") }
            if errCode == 26 { return .invalid("Suspended Last.fm API key") }
            if errCode == 29 { return .warning("Rate limited — try again shortly.") }
            if errCode != 0 { return .invalid(errMsg.isEmpty ? "Error \(errCode)" : errMsg) }
            if code == 200 && json?["artist"] != nil { return .valid("Valid Last.fm API key") }
            if code == 403 { return .invalid(errMsg.isEmpty ? "Invalid Last.fm API key" : errMsg) }
            return .warning("Unexpected response (HTTP \(code))")
        } catch {
            return .warning("Network error: \(error.localizedDescription)")
        }
    }

    private static func verifyMusixmatch(_ apiKey: String) async -> ApiKeyVerifyState {
        let enc = apiKey.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? apiKey
        guard let url = URL(string: "https://api.musixmatch.com/ws/1.1/track.search?q_track=Dynamite&q_artist=BTS&page_size=1&apikey=\(enc)") else {
            return .warning("Invalid URL.")
        }
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
            let msg = json?["message"] as? [String: Any]
            let header = msg?["header"] as? [String: Any]
            let status = header?["status_code"] as? Int ?? -1
            switch status {
            case 200: return .valid("Valid Musixmatch API key")
            case 401: return .invalid("Invalid Musixmatch API key")
            case 402: return .warning("Valid key, but usage limit reached.")
            case 403: return .invalid("Forbidden or insufficient plan")
            case 404: return .warning("API reachable, unexpected 404")
            default: return .warning("Unexpected status (\(status > 0 ? status : code))")
            }
        } catch {
            return .warning("Network error: \(error.localizedDescription)")
        }
    }

    private static func verifyGemini(_ key: String) async -> ApiKeyVerifyState {
        let payload: [String: Any] = [
            "contents": [["parts": [["text": "Reply with OK"]]]],
            "generationConfig": ["maxOutputTokens": 8, "temperature": 0.0],
        ]
        guard let bodyData = try? JSONSerialization.data(withJSONObject: payload) else {
            return .warning("Could not build request body.")
        }
        var lastError: ApiKeyVerifyState? = nil

        for model in geminiModels {
            guard let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(model):generateContent") else {
                continue
            }
            var req = URLRequest(url: url, timeoutInterval: 12)
            req.httpMethod = "POST"
            req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
            req.setValue(key, forHTTPHeaderField: "x-goog-api-key")
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = bodyData

            do {
                let (data, resp) = try await URLSession.shared.data(for: req)
                let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
                if code == 200 {
                    return .valid("Valid Gemini API key · \(model)")
                }
                let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
                let errObj = json?["error"] as? [String: Any]
                let errMsg = errObj?["message"] as? String ?? ""
                let errStatus = (errObj?["status"] as? String ?? "").uppercased()
                let isInvalidKey = code == 401 || code == 403 ||
                    errMsg.localizedCaseInsensitiveContains("API key") ||
                    errMsg.localizedCaseInsensitiveContains("API_KEY_INVALID") ||
                    errStatus == "UNAUTHENTICATED" ||
                    errStatus == "PERMISSION_DENIED"
                if isInvalidKey {
                    let msg = errMsg.isEmpty ? "Invalid or unauthorized Gemini API key" : String(errMsg.prefix(140))
                    return .invalid(msg)
                }
                if code == 429 {
                    return .warning("Valid key, but rate limit/quota reached.")
                }
                if code == 404 {
                    lastError = .warning("Model \(model) unavailable (\(String(errMsg.prefix(80))))")
                    continue
                }
                let msg = errMsg.isEmpty ? "Unexpected response (HTTP \(code))" : String(errMsg.prefix(120))
                lastError = .warning(msg)
            } catch {
                return .warning("Network error: \(error.localizedDescription)")
            }
        }
        return lastError ?? .warning("Could not verify Gemini key.")
    }
}
