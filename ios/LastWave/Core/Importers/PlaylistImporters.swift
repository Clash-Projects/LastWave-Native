import Foundation

public enum ExternalPlaylistSource: String, Codable, Sendable, CaseIterable {
    case spotify = "Spotify"
    case appleMusic = "Apple Music"
    case csv = "CSV"
}

public struct ExternalTrackRow: Sendable, Equatable, Hashable {
    public let title: String
    public let artist: String
    public let album: String?
    public init(title: String, artist: String, album: String? = nil) {
        self.title = title; self.artist = artist; self.album = album
    }
}

public struct ExternalPlaylistPreview: Sendable, Equatable {
    public let source: ExternalPlaylistSource
    public let title: String
    public let author: String?
    public let artworkURL: String?
    public let rows: [ExternalTrackRow]
}

public struct MatchProgress: Sendable, Equatable {
    public let done: Int
    public let total: Int
}

public struct ExternalImportResult: Sendable {
    public let source: ExternalPlaylistSource
    public let suggestedTitle: String
    public let totalRows: Int
    public let matchedCount: Int
    public let tracks: [PlayableTrack]
}

public actor PlaylistImporters {
    public static let shared = PlaylistImporters()
    private static let pathfinderEndpoint = "https://api-partner.spotify.com/pathfinder/v1/query"
    private static let hashFetchPlaylist = "21ea11a6ac75a5f3e01fd365d29c18e0a4a8b7dc09f89bbb5d73910190c6acaf"
    private static let embedBase = "https://open.spotify.com/embed/playlist/"
    private static let desktopUA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private let http: HTTPClient
    private let innerTube: InnerTubeAPI

    public init(http: HTTPClient = .shared, innerTube: InnerTubeAPI = .shared) {
        self.http = http
        self.innerTube = innerTube
    }

    // MARK: - Spotify Importer (Pathfinder GraphQL -> Embed __NEXT_DATA__ fallback)

    public func fetchSpotifyPlaylist(urlOrId: String, personalToken: String? = nil) async throws -> ExternalPlaylistPreview {
        var input = urlOrId.trimmingCharacters(in: .whitespacesAndNewlines)
        if input.contains("spotify.link"), let url = URL(string: input) {
            input = await http.headFinalURL(url).absoluteString
        }
        guard let id = Self.extractSpotifyID(from: input) else {
            throw NSError(domain: "LastWaveImport", code: 1, userInfo: [NSLocalizedDescriptionKey: "That does not look like a Spotify playlist link."])
        }
        if let token = personalToken, !token.isEmpty, let pf = await fetchSpotifyPathfinder(id: id, token: token), !pf.rows.isEmpty {
            return pf
        }
        guard let embedURL = URL(string: "\(Self.embedBase)\(id)") else { throw HTTPError.invalidURL(id) }
        let (_, html) = try await http.string(url: embedURL, headers: ["User-Agent": Self.desktopUA, "Accept": "text/html"])
        return Self.parseSpotifyEmbed(html: html)
    }

    private func fetchSpotifyPathfinder(id: String, token: String) async -> ExternalPlaylistPreview? {
        var rows: [ExternalTrackRow] = []
        var title = "Spotify Playlist", author: String?, art: String?
        var offset = 0, total = Int.max, pages = 0
        while offset < total && pages < 400 {
            pages += 1
            let variables = "{\"uri\":\"spotify:playlist:\(id)\",\"offset\":\(offset),\"limit\":100,\"enableWatchFeedEntrypoint\":false}"
            let extensions = "{\"persistedQuery\":{\"version\":1,\"sha256Hash\":\"\(Self.hashFetchPlaylist)\"}}"
            var comps = URLComponents(string: Self.pathfinderEndpoint)
            comps?.queryItems = [
                URLQueryItem(name: "operationName", value: "fetchPlaylist"),
                URLQueryItem(name: "variables", value: variables),
                URLQueryItem(name: "extensions", value: extensions),
            ]
            guard let url = comps?.url,
                  let (_, body) = try? await http.string(url: url, headers: ["Authorization": "Bearer \(token)", "User-Agent": Self.desktopUA, "Accept": "application/json"]),
                  let data = body.data(using: .utf8),
                  let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let pl = (root["data"] as? [String: Any])?["playlistV2"] as? [String: Any] else { break }
            if pages == 1 {
                title = (pl["name"] as? String) ?? title
                author = ((pl["ownerV2"] as? [String: Any])?["data"] as? [String: Any])?["name"] as? String
                art = ((((pl["images"] as? [String: Any])?["items"] as? [[String: Any]])?.first)?["sources"] as? [[String: Any]])?.first?["url"] as? String
            }
            let content = pl["content"] as? [String: Any]
            total = (content?["totalCount"] as? Int) ?? 0
            let items = content?["items"] as? [[String: Any]] ?? []
            if items.isEmpty { break }
            for item in items {
                guard let track = ((item["itemV2"] as? [String: Any])?["data"] as? [String: Any]) ?? (item["track"] as? [String: Any]),
                      let name = (track["name"] as? String)?.trimmingCharacters(in: .whitespaces), !name.isEmpty else { continue }
                let artists = ((track["artists"] as? [String: Any])?["items"] as? [[String: Any]] ?? []).compactMap {
                    (($0["profile"] as? [String: Any])?["name"] as? String) ?? ($0["name"] as? String)
                }.joined(separator: ", ")
                let album = ((track["albumOfTrack"] as? [String: Any])?["name"] as? String) ?? ((track["album"] as? [String: Any])?["name"] as? String)
                rows.append(ExternalTrackRow(title: name, artist: artists, album: album))
            }
            offset += items.count
        }
        return rows.isEmpty ? nil : ExternalPlaylistPreview(source: .spotify, title: title, author: author, artworkURL: art, rows: rows)
    }

    public static func parseSpotifyEmbed(html: String) -> ExternalPlaylistPreview {
        guard let rx = try? NSRegularExpression(pattern: #"<script[^>]*\bid=["']__NEXT_DATA__["'][^>]*>(.*?)</script>"#, options: [.dotMatchesLineSeparators, .caseInsensitive]),
              let m = rx.firstMatch(in: html, range: NSRange(html.startIndex..., in: html)),
              let r = Range(m.range(at: 1), in: html) else {
            return ExternalPlaylistPreview(source: .spotify, title: "Spotify Playlist", author: nil, artworkURL: nil, rows: [])
        }
        let jsonStr = unescapeHTML(String(html[r]))
        guard let data = jsonStr.data(using: .utf8), let root = try? JSONSerialization.jsonObject(with: data) else {
            return ExternalPlaylistPreview(source: .spotify, title: "Spotify Playlist", author: nil, artworkURL: nil, rows: [])
        }
        var title = "Spotify Playlist"
        var rows: [ExternalTrackRow] = []
        var seen: Set<String> = []
        walk(root) { dict in
            guard let uri = dict["uri"] as? String, let name = (dict["title"] as? String)?.replacingOccurrences(of: "\u{00A0}", with: " ").trimmingCharacters(in: .whitespaces) else { return }
            if uri.hasPrefix("spotify:playlist:") { title = name }
            else if uri.hasPrefix("spotify:track:") && seen.insert(uri).inserted && !name.isEmpty {
                let artist = (dict["subtitle"] as? String)?.replacingOccurrences(of: "\u{00A0}", with: " ").trimmingCharacters(in: .whitespaces) ?? ""
                rows.append(ExternalTrackRow(title: name, artist: artist))
            }
        }
        return ExternalPlaylistPreview(source: .spotify, title: title, author: nil, artworkURL: nil, rows: rows)
    }

    // MARK: - Apple Music Importer (serialized-server-data -> ld+json fallback)

    public func fetchAppleMusicPlaylist(urlOrId: String) async throws -> ExternalPlaylistPreview {
        let input = urlOrId.trimmingCharacters(in: .whitespacesAndNewlines)
        let target: String
        if input.lowercased().hasPrefix("http") { target = input }
        else if input.lowercased().contains("music.apple.com") { target = "https://\(input)" }
        else if input.lowercased().hasPrefix("pl.") { target = "https://music.apple.com/us/playlist/\(input)" }
        else { throw NSError(domain: "LastWaveImport", code: 2, userInfo: [NSLocalizedDescriptionKey: "That does not look like an Apple Music playlist link."]) }
        guard let url = URL(string: target) else { throw HTTPError.invalidURL(target) }
        let (_, html) = try await http.string(url: url, headers: ["User-Agent": Self.desktopUA, "Accept": "text/html"])
        return Self.parseAppleMusicPage(html: html)
    }

    public static func parseAppleMusicPage(html: String) -> ExternalPlaylistPreview {
        var rows: [ExternalTrackRow] = []; var seen: Set<String> = []
        if let blob = scriptContent(html: html, idPattern: "serialized-server-data"),
           let data = blob.data(using: .utf8), let root = try? JSONSerialization.jsonObject(with: data) {
            walk(root) { d in
                guard let t = d["title"] as? String, let a = d["artistName"] as? String, !t.isEmpty else { return }
                let key = "\(t.lowercased())|\(a.lowercased())"
                if seen.insert(key).inserted { rows.append(ExternalTrackRow(title: t.trimmingCharacters(in: .whitespaces), artist: a.trimmingCharacters(in: .whitespaces))) }
            }
        }
        if rows.isEmpty, let schema = scriptContent(html: html, idPattern: "schema:music-playlist"),
           let data = schema.data(using: .utf8), let root = try? JSONSerialization.jsonObject(with: data) {
            walk(root) { d in
                if let list = d["track"] as? [[String: Any]] {
                    for item in list {
                        if let name = (item["name"] as? String)?.trimmingCharacters(in: .whitespaces), !name.isEmpty, seen.insert(name.lowercased()).inserted {
                            rows.append(ExternalTrackRow(title: name, artist: ""))
                        }
                    }
                }
            }
        }
        let title = (scriptMatch(html: html, pattern: #"<title[^>]*>(.*?)</title>"#) ?? "Apple Music Playlist")
            .replacingOccurrences(of: #"\s*[-–—]\s*(?:Playlist\s*[-–—]\s*)?Apple\s*Music\s*$"#, with: "", options: [.regularExpression, .caseInsensitive])
            .trimmingCharacters(in: .whitespaces)
        return ExternalPlaylistPreview(source: .appleMusic, title: unescapeHTML(title), author: nil, artworkURL: nil, rows: rows)
    }

    // MARK: - CSV Importer & InnerTube Matching

    public static func parseCSV(title: String, csv: String) -> ExternalPlaylistPreview {
        let lines = csv.components(separatedBy: .newlines).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        guard lines.count > 1 else { return ExternalPlaylistPreview(source: .csv, title: title, author: nil, artworkURL: nil, rows: []) }
        let header = lines[0].lowercased().split(separator: ",").map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " \"")) }
        let iTitle = header.firstIndex { $0.contains("track") || $0.contains("title") || $0 == "name" } ?? 0
        let iArtist = header.firstIndex { $0.contains("artist") } ?? min(1, header.count - 1)
        let iAlbum = header.firstIndex { $0.contains("album") }
        let rows = lines.dropFirst().compactMap { line -> ExternalTrackRow? in
            let cols = line.split(separator: ",", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " \"")) }
            guard iTitle < cols.count, !cols[iTitle].isEmpty else { return nil }
            let artist = iArtist < cols.count ? cols[iArtist] : ""
            let album = iAlbum.flatMap { $0 < cols.count ? cols[$0] : nil }
            return ExternalTrackRow(title: cols[iTitle], artist: artist, album: album)
        }
        return ExternalPlaylistPreview(source: .csv, title: title, author: nil, artworkURL: nil, rows: rows)
    }

    public func matchRows(_ preview: ExternalPlaylistPreview, onProgress: @Sendable (MatchProgress) -> Void = { _ in }) async -> ExternalImportResult {
        var matched: [PlayableTrack] = []
        let total = preview.rows.count
        onProgress(MatchProgress(done: 0, total: total))
        for (idx, row) in preview.rows.enumerated() {
            let ytTitle = row.title.replacingOccurrences(of: #"(?i)\(with\s+"#, with: "(feat. ", options: .regularExpression)
            if let found = await innerTube.findBestMatch(title: ytTitle, artist: row.artist) {
                matched.append(PlayableTrack(title: row.title, artist: row.artist, album: row.album ?? found.album, artworkURL: found.artworkURL, videoId: found.videoId, durationMs: found.durationMs))
            }
            onProgress(MatchProgress(done: idx + 1, total: total))
        }
        return ExternalImportResult(source: preview.source, suggestedTitle: preview.title, totalRows: total, matchedCount: matched.count, tracks: matched)
    }

    public static func extractSpotifyID(from raw: String) -> String? {
        for pattern in [#"spotify\.com/(?:.+/)?playlist/([A-Za-z0-9]+)"#, #"spotify:playlist:([A-Za-z0-9]+)"#, #"^([A-Za-z0-9]{22})$"#] {
            if let id = scriptMatch(html: raw, pattern: pattern) { return id }
        }
        return nil
    }

    private static func scriptContent(html: String, idPattern: String) -> String? {
        scriptMatch(html: html, pattern: "<script[^>]*\\bid\\s*=\\s*[\"']?\(NSRegularExpression.escapedPattern(for: idPattern))[\"']?[^>]*>(.*?)</script>")
    }

    private static func scriptMatch(html: String, pattern: String) -> String? {
        guard let rx = try? NSRegularExpression(pattern: pattern, options: [.dotMatchesLineSeparators, .caseInsensitive]),
              let m = rx.firstMatch(in: html, range: NSRange(html.startIndex..., in: html)),
              m.numberOfRanges > 1, let r = Range(m.range(at: 1), in: html) else { return nil }
        return String(html[r])
    }

    private static func walk(_ node: Any, visit: ([String: Any]) -> Void) {
        if let d = node as? [String: Any] { visit(d); for v in d.values { walk(v, visit: visit) } }
        else if let a = node as? [Any] { for i in a { walk(i, visit: visit) } }
    }

    private static func unescapeHTML(_ s: String) -> String {
        s.replacingOccurrences(of: "&quot;", with: "\"").replacingOccurrences(of: "&#39;", with: "'")
            .replacingOccurrences(of: "&apos;", with: "'").replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">").replacingOccurrences(of: "&amp;", with: "&")
    }
}
