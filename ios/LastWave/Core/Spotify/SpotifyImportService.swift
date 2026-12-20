import Foundation
import Observation

public struct SpotifyUserPlaylist: Identifiable, Sendable, Equatable, Hashable {
    public let id: String
    public let name: String
    public let description: String?
    public let artworkURL: String?
    public let trackCount: Int?

    public init(id: String, name: String, description: String? = nil, artworkURL: String? = nil, trackCount: Int? = nil) {
        self.id = id
        self.name = name
        self.description = description
        self.artworkURL = artworkURL
        self.trackCount = trackCount
    }
}

/// Complete Spotify Library & Playlist Sync Engine (`@Observable`).
/// - Primary: Official Spotify Web API (`/v1/me/tracks`, `/v1/me/playlists`, `/v1/playlists/{id}/tracks`) with full pagination & 429 backoff.
/// - Fallback (sp_dc web session): Spotify Pathfinder GraphQL (`libraryV3`, `fetchLibraryTracks`, `fetchPlaylist`).
/// - Emits live `currentCount`, `totalCount`, and `currentTrackName` while matching tracks via LastWave InnerTube + Lossless Addon into SwiftData.
@MainActor
@Observable
public final class SpotifyImportService {
    public static let shared = SpotifyImportService()

    public var isLoadingLibrary = false
    public var isImporting = false
    public var currentCount: Int = 0
    public var totalCount: Int = 0
    public var matchedCount: Int = 0
    public var failedCount: Int = 0
    public var currentTrackName: String = ""
    public var currentPlaylistName: String = ""
    public var statusMessage: String = ""
    public var lastError: String?
    public var userPlaylists: [SpotifyUserPlaylist] = []
    public var likedSongsCount: Int?

    public var progressFraction: Double {
        guard totalCount > 0 else { return 0 }
        return min(1.0, max(0.0, Double(currentCount) / Double(totalCount)))
    }

    private var activeTask: Task<Void, Never>?

    private static let apiBase = "https://api.spotify.com/v1"
    private static let pathfinderEndpoint = "https://api-partner.spotify.com/pathfinder/v1/query"
    private static let hashLibraryV3 = "390c78e5b951029bad359785e69b07b536a509c581cbcd0aded5e5067f187455"
    private static let hashFetchLibraryTracks = "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240"
    private static let hashFetchPlaylist = "21ea11a6ac75a5f3e01fd365d29c18e0a4a8b7dc09f89bbb5d73910190c6acaf"
    private static let desktopUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private init() {}

    public func cancelImport() {
        activeTask?.cancel()
        activeTask = nil
        isImporting = false
        statusMessage = "Import cancelled"
    }

    // MARK: - Library Discovery

    public func loadUserLibrary() async {
        guard let token = await SpotifyAuthManager.shared.validAccessToken() else {
            lastError = "Sign in to Spotify first."
            return
        }
        isLoadingLibrary = true
        lastError = nil
        defer { isLoadingLibrary = false }

        if SpotifyAuthManager.shared.authMode == .spDcCookie {
            let clientToken = await SpotifyAuthManager.shared.webClientToken()
            userPlaylists = await fetchPathfinderPlaylists(token: token, clientToken: clientToken)
            likedSongsCount = await fetchPathfinderLikedCount(token: token, clientToken: clientToken)
            if userPlaylists.isEmpty && likedSongsCount == nil {
                userPlaylists = await fetchWebAPIPlaylists(token: token)
                likedSongsCount = await fetchWebAPILikedCount(token: token)
            }
        } else {
            userPlaylists = await fetchWebAPIPlaylists(token: token)
            likedSongsCount = await fetchWebAPILikedCount(token: token)
            if userPlaylists.isEmpty && likedSongsCount == nil {
                let clientToken = await SpotifyAuthManager.shared.webClientToken()
                userPlaylists = await fetchPathfinderPlaylists(token: token, clientToken: clientToken)
                likedSongsCount = await fetchPathfinderLikedCount(token: token, clientToken: clientToken)
            }
        }
    }

    // MARK: - Sync Liked Songs & Playlists

    public func syncLikedSongs() {
        startImportJob(label: "Spotify Liked Songs") {
            let rows = try await self.fetchAllLikedSongs()
            return ("Spotify Liked Songs", rows, true)
        }
    }

    public func syncPlaylist(_ playlist: SpotifyUserPlaylist) {
        startImportJob(label: playlist.name) {
            let rows = try await self.fetchAllPlaylistTracks(playlistId: playlist.id)
            return (playlist.name, rows, false)
        }
    }

    public func syncPlaylistByURL(_ urlOrId: String) {
        startImportJob(label: "Spotify Playlist") {
            let token = await SpotifyAuthManager.shared.validAccessToken()
            let preview = try await PlaylistImporters.shared.fetchSpotifyPlaylist(urlOrId: urlOrId, personalToken: token)
            return (preview.title, preview.rows, false)
        }
    }

    private func startImportJob(
        label: String,
        fetcher: @escaping () async throws -> (title: String, rows: [ExternalTrackRow], isLiked: Bool)
    ) {
        activeTask?.cancel()
        isImporting = true
        currentCount = 0
        totalCount = 0
        matchedCount = 0
        failedCount = 0
        currentTrackName = ""
        currentPlaylistName = label
        statusMessage = "Fetching \(label)..."
        lastError = nil

        activeTask = Task { [weak self] in
            guard let self else { return }
            defer { self.isImporting = false; self.activeTask = nil }
            do {
                let fetched = try await fetcher()
                if Task.isCancelled { return }
                self.currentPlaylistName = fetched.title
                self.totalCount = fetched.rows.count
                guard !fetched.rows.isEmpty else {
                    self.statusMessage = "No tracks found in \(fetched.title)."
                    return
                }
                var matchedTracks: [PlayableTrack] = []
                let checkLossless = AppSettingsStore.shared.qualityTier.usesLosslessAddon && AppSettingsStore.shared.addons.contains(where: \.enabled)
                for (index, row) in fetched.rows.enumerated() {
                    if Task.isCancelled { return }
                    self.currentCount = index + 1
                    self.currentTrackName = "\(row.title) — \(row.artist)"
                    self.statusMessage = "Matching \(index + 1)/\(fetched.rows.count): \(row.title)"
                    let ytTitle = row.title.replacingOccurrences(of: #"(?i)\(with\s+"#, with: "(feat. ", options: .regularExpression)
                        .replacingOccurrences(of: #"^(.*\S)\s+-\s+([^-()]+)$"#, with: "$1 ($2)", options: .regularExpression)
                    if let found = await InnerTubeAPI.shared.findBestMatch(title: ytTitle, artist: row.artist) {
                        let resolvedTrack = PlayableTrack(
                            title: row.title,
                            artist: row.artist,
                            album: row.album ?? found.album,
                            artworkURL: found.artworkURL,
                            videoId: found.videoId,
                            durationMs: found.durationMs
                        )
                        // Opportunistically warm lossless addon match cache on the first few tracks
                        if checkLossless && index < 3 {
                            _ = try? await LosslessMusicService.shared.resolveBestStream(
                                for: resolvedTrack,
                                tier: AppSettingsStore.shared.qualityTier,
                                addons: AppSettingsStore.shared.addons,
                                raceMode: AppSettingsStore.shared.addonRaceEnabled
                            )
                        }
                        matchedTracks.append(resolvedTrack)
                        self.matchedCount = matchedTracks.count
                    } else {
                        self.failedCount += 1
                    }
                }
                if fetched.isLiked {
                    LibraryStore.shared.mergeLikedTracks(matchedTracks)
                    LibraryStore.shared.upsertSyncedPlaylist(title: fetched.title, subtitle: "Synced from Spotify", mode: "spotify_sync", tracks: matchedTracks)
                } else {
                    LibraryStore.shared.upsertSyncedPlaylist(title: fetched.title, subtitle: "Imported from Spotify", mode: "spotify_sync", tracks: matchedTracks)
                }
                self.statusMessage = "Synced \(matchedTracks.count) of \(fetched.rows.count) tracks into \(fetched.title)."
            } catch {
                if !Task.isCancelled {
                    self.lastError = error.localizedDescription
                    self.statusMessage = "Import failed: \(error.localizedDescription)"
                }
            }
        }
    }

    // MARK: - Official Spotify Web API (Full Pagination + 429 Retry-After)

    private func fetchWebAPILikedCount(token: String) async -> Int? {
        guard let obj = await webAPIGet(urlString: "\(Self.apiBase)/me/tracks?limit=1&offset=0", token: token) else { return nil }
        return (obj["total"] as? NSNumber)?.intValue
    }

    private func fetchWebAPIPlaylists(token: String) async -> [SpotifyUserPlaylist] {
        var out: [SpotifyUserPlaylist] = []
        var nextURL: String? = "\(Self.apiBase)/me/playlists?limit=50&offset=0"
        var pages = 0
        while let cur = nextURL, pages < 40 {
            pages += 1
            guard let obj = await webAPIGet(urlString: cur, token: token),
                  let items = obj["items"] as? [[String: Any]] else { break }
            for item in items {
                guard let id = item["id"] as? String, !id.isEmpty else { continue }
                let name = (item["name"] as? String) ?? "Spotify Playlist"
                let desc = item["description"] as? String
                let art = (item["images"] as? [[String: Any]])?.first?["url"] as? String
                let total = ((item["tracks"] as? [String: Any])?["total"] as? NSNumber)?.intValue
                out.append(SpotifyUserPlaylist(id: id, name: name, description: desc, artworkURL: art, trackCount: total))
            }
            nextURL = obj["next"] as? String
        }
        return out
    }

    private func fetchAllLikedSongs() async throws -> [ExternalTrackRow] {
        guard let token = await SpotifyAuthManager.shared.validAccessToken() else {
            throw NSError(domain: "SpotifyImport", code: 401, userInfo: [NSLocalizedDescriptionKey: "Spotify account is not connected."])
        }
        if SpotifyAuthManager.shared.authMode == .spDcCookie {
            let ct = await SpotifyAuthManager.shared.webClientToken()
            let pf = await fetchPathfinderLikedSongs(token: token, clientToken: ct)
            if !pf.isEmpty { return pf }
        }
        var rows: [ExternalTrackRow] = []
        var nextURL: String? = "\(Self.apiBase)/me/tracks?limit=50&offset=0"
        var pages = 0
        while let cur = nextURL, pages < 400 {
            pages += 1
            guard let obj = await webAPIGet(urlString: cur, token: token),
                  let items = obj["items"] as? [[String: Any]] else { break }
            for item in items {
                guard let track = item["track"] as? [String: Any],
                      let name = (track["name"] as? String)?.trimmingCharacters(in: .whitespaces), !name.isEmpty else { continue }
                let artists = (track["artists"] as? [[String: Any]] ?? []).compactMap { $0["name"] as? String }.joined(separator: ", ")
                let album = (track["album"] as? [String: Any])?["name"] as? String
                rows.append(ExternalTrackRow(title: name, artist: artists, album: album))
            }
            nextURL = obj["next"] as? String
            statusMessage = "Fetched \(rows.count) Liked Songs..."
        }
        if rows.isEmpty {
            let ct = await SpotifyAuthManager.shared.webClientToken()
            return await fetchPathfinderLikedSongs(token: token, clientToken: ct)
        }
        return rows
    }

    private func fetchAllPlaylistTracks(playlistId: String) async throws -> [ExternalTrackRow] {
        guard let token = await SpotifyAuthManager.shared.validAccessToken() else {
            throw NSError(domain: "SpotifyImport", code: 401, userInfo: [NSLocalizedDescriptionKey: "Spotify account is not connected."])
        }
        if SpotifyAuthManager.shared.authMode == .spDcCookie {
            let preview = try await PlaylistImporters.shared.fetchSpotifyPlaylist(urlOrId: playlistId, personalToken: token)
            if !preview.rows.isEmpty { return preview.rows }
        }
        var rows: [ExternalTrackRow] = []
        var nextURL: String? = "\(Self.apiBase)/playlists/\(playlistId)/tracks?limit=100&offset=0"
        var pages = 0
        while let cur = nextURL, pages < 400 {
            pages += 1
            guard let obj = await webAPIGet(urlString: cur, token: token),
                  let items = obj["items"] as? [[String: Any]] else { break }
            for item in items {
                guard let track = item["track"] as? [String: Any],
                      let name = (track["name"] as? String)?.trimmingCharacters(in: .whitespaces), !name.isEmpty else { continue }
                let artists = (track["artists"] as? [[String: Any]] ?? []).compactMap { $0["name"] as? String }.joined(separator: ", ")
                let album = (track["album"] as? [String: Any])?["name"] as? String
                rows.append(ExternalTrackRow(title: name, artist: artists, album: album))
            }
            nextURL = obj["next"] as? String
            statusMessage = "Fetched \(rows.count) playlist tracks..."
        }
        if rows.isEmpty {
            let preview = try await PlaylistImporters.shared.fetchSpotifyPlaylist(urlOrId: playlistId, personalToken: token)
            return preview.rows
        }
        return rows
    }

    private func webAPIGet(urlString: String, token: String) async -> [String: Any]? {
        guard let url = URL(string: urlString) else { return nil }
        for attempt in 0..<4 {
            var req = URLRequest(url: url)
            req.httpMethod = "GET"
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
            req.setValue("application/json", forHTTPHeaderField: "Accept")
            guard let (data, resp) = try? await HTTPClient.shared.data(for: req, maxBytes: 8 * 1024 * 1024) else {
                try? await Task.sleep(for: .milliseconds(500 << attempt))
                continue
            }
            if (200...299).contains(resp.statusCode) {
                return (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
            }
            if resp.statusCode == 429 || resp.statusCode >= 500 {
                let waitSec = min(15.0, max(1.0, Double(resp.value(forHTTPHeaderField: "Retry-After") ?? "1") ?? Double(1 << attempt)))
                try? await Task.sleep(for: .milliseconds(Int(waitSec * 1000)))
                continue
            }
            return nil
        }
        return nil
    }

    // MARK: - Pathfinder GraphQL Fallback (for sp_dc Web Sessions)

    private func pathfinderGet(operation: String, variables: String, hash: String, token: String, clientToken: String?) async -> [String: Any]? {
        let ext = "{\"persistedQuery\":{\"version\":1,\"sha256Hash\":\"\(hash)\"}}"
        var comps = URLComponents(string: Self.pathfinderEndpoint)
        comps?.queryItems = [
            URLQueryItem(name: "operationName", value: operation),
            URLQueryItem(name: "variables", value: variables),
            URLQueryItem(name: "extensions", value: ext),
        ]
        guard let url = comps?.url else { return nil }
        var headers = [
            "Authorization": "Bearer \(token)",
            "User-Agent": Self.desktopUA,
            "Accept": "application/json",
        ]
        if let clientToken, !clientToken.isEmpty { headers["Client-Token"] = clientToken }
        guard let (code, text) = try? await HTTPClient.shared.string(url: url, headers: headers, allowErrorStatus: true),
              (200...299).contains(code),
              let data = text.data(using: .utf8) else { return nil }
        return (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
    }

    private func fetchPathfinderLikedCount(token: String, clientToken: String?) async -> Int? {
        let root = await pathfinderGet(operation: "fetchLibraryTracks", variables: "{\"offset\":0,\"limit\":1}", hash: Self.hashFetchLibraryTracks, token: token, clientToken: clientToken)
        return (((((root?["data"] as? [String: Any])?["me"] as? [String: Any])?["library"] as? [String: Any])?["tracks"] as? [String: Any])?["totalCount"] as? NSNumber)?.intValue
    }

    private func fetchPathfinderPlaylists(token: String, clientToken: String?) async -> [SpotifyUserPlaylist] {
        let vars = "{\"filters\":[\"Playlists\"],\"order\":null,\"textFilter\":null,\"features\":[],\"limit\":50,\"offset\":0,\"flatten\":false,\"expandedFolders\":[],\"folderUri\":null,\"includeFoldersWhenFlattening\":true}"
        guard let root = await pathfinderGet(operation: "libraryV3", variables: vars, hash: Self.hashLibraryV3, token: token, clientToken: clientToken),
              let items = ((((root["data"] as? [String: Any])?["me"] as? [String: Any])?["libraryV3"] as? [String: Any])?["items"] as? [[String: Any]]) else {
            return []
        }
        return items.compactMap { entry -> SpotifyUserPlaylist? in
            guard let itemWrapper = entry["item"] as? [String: Any],
                  let plData = itemWrapper["data"] as? [String: Any] else { return nil }
            let typename = (itemWrapper["__typename"] as? String) ?? (plData["__typename"] as? String)
            guard typename == "PlaylistResponseWrapper",
                  let uri = plData["uri"] as? String else { return nil }
            let id = uri.replacingOccurrences(of: "spotify:playlist:", with: "")
            guard !id.isEmpty else { return nil }
            let name = (plData["name"] as? String) ?? "Spotify Playlist"
            let desc = plData["description"] as? String
            let art = ((((plData["images"] as? [String: Any])?["items"] as? [[String: Any]])?.first)?["sources"] as? [[String: Any]])?.first?["url"] as? String
            let count = ((plData["content"] as? [String: Any])?["totalCount"] as? NSNumber)?.intValue
                ?? ((plData["tracks"] as? [String: Any])?["totalCount"] as? NSNumber)?.intValue
            return SpotifyUserPlaylist(id: id, name: name, description: desc, artworkURL: art, trackCount: count)
        }
    }

    private func fetchPathfinderLikedSongs(token: String, clientToken: String?) async -> [ExternalTrackRow] {
        var rows: [ExternalTrackRow] = []
        var offset = 0
        var total = Int.max
        var pages = 0
        while offset < total && pages < 400 {
            pages += 1
            let vars = "{\"offset\":\(offset),\"limit\":50}"
            guard let root = await pathfinderGet(operation: "fetchLibraryTracks", variables: vars, hash: Self.hashFetchLibraryTracks, token: token, clientToken: clientToken),
                  let tracksObj = ((((root["data"] as? [String: Any])?["me"] as? [String: Any])?["library"] as? [String: Any])?["tracks"] as? [String: Any]) else { break }
            total = (tracksObj["totalCount"] as? NSNumber)?.intValue ?? 0
            let items = tracksObj["items"] as? [[String: Any]] ?? []
            if items.isEmpty { break }
            for item in items {
                guard let trackData = ((item["track"] as? [String: Any])?["data"] as? [String: Any]) ?? (item["track"] as? [String: Any]),
                      let name = (trackData["name"] as? String)?.trimmingCharacters(in: .whitespaces), !name.isEmpty else { continue }
                let artists = ((trackData["artists"] as? [String: Any])?["items"] as? [[String: Any]] ?? []).compactMap {
                    (($0["profile"] as? [String: Any])?["name"] as? String) ?? ($0["name"] as? String)
                }.joined(separator: ", ")
                let album = ((trackData["albumOfTrack"] as? [String: Any])?["name"] as? String) ?? ((trackData["album"] as? [String: Any])?["name"] as? String)
                rows.append(ExternalTrackRow(title: name, artist: artists, album: album))
            }
            offset += items.count
        }
        return rows
    }
}
