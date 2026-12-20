import Foundation

public actor InnerTubeAPI {
    public static let shared = InnerTubeAPI()
    private let http: HTTPClient
    private let auth: InnerTubeAuthManager

    private struct WebConfig: Sendable {
        let apiKey: String
        let clientVersion: String
        let visitorData: String?
        let fetchedAt: Date
    }
    private struct CachedStream: Sendable {
        let stream: YouTubeAudioStream
        let cachedAtMs: Int64
    }

    private var webConfig: WebConfig?
    private var lastConfigAttempt: Date?
    private var streamCache: [String: CachedStream] = [:]
    private var failedClientsUntil: [String: Int64] = [:]
    private var lastSuccessfulClientID: String?

    private static let legacyLangCodes = ["in": "id", "iw": "he", "ji": "yi"]
    private static let pseudoRegions: Set<String> = ["XA", "XB", "XC", "ZZ"]
    private static let unsupportedRegions: Set<String> = ["CN", "RU", "IR", "KP", "CU", "SY", "BY"]

    public init(http: HTTPClient = .shared, auth: InnerTubeAuthManager = .shared) {
        self.http = http
        self.auth = auth
    }

    public func effectiveHlGl() -> (hl: String, gl: String) {
        let locale = Locale.current
        let rawLang = (locale.language.languageCode?.identifier ?? "en").lowercased()
        let mapped = Self.legacyLangCodes[rawLang] ?? rawLang
        let hl = (mapped.count >= 2 && mapped.count <= 3 && mapped.allSatisfy(\.isASCII)) ? mapped : "en"
        let rawRegion = (locale.region?.identifier ?? "US").uppercased()
        let gl: String
        if rawRegion.count == 2 && rawRegion.allSatisfy({ $0.isASCII && $0.isLetter })
            && !Self.pseudoRegions.contains(rawRegion) && !Self.unsupportedRegions.contains(rawRegion) {
            gl = rawRegion
        } else { gl = "US" }
        return (hl, gl)
    }

    private func ensureWebConfig() async -> WebConfig {
        if let cfg = webConfig, Date().timeIntervalSince(cfg.fetchedAt) < 1800,
           let vd = cfg.visitorData, vd.count > 10 { return cfg }
        if let last = lastConfigAttempt, Date().timeIntervalSince(last) < 30, let cfg = webConfig { return cfg }
        lastConfigAttempt = Date()
        let headers = ["User-Agent": InnerTubeConstants.webUserAgent, "Accept-Language": "en-US,en;q=0.9"]
        if let url = URL(string: InnerTubeConstants.musicOrigin),
           let (_, html) = try? await http.string(url: url, headers: headers) {
            let apiKey = Self.firstMatch(in: html, pattern: #""INNERTUBE_API_KEY":"([^"]+)""#) ?? InnerTubeConstants.fallbackWebKey
            let version = Self.firstMatch(in: html, pattern: #""INNERTUBE_CLIENT_VERSION":"([^"]+)""#) ?? InnerTubeConstants.fallbackWebVersion
            let visitor = Self.firstMatch(in: html, pattern: #""VISITOR_DATA":"([^"]+)""#)
            let cfg = WebConfig(apiKey: apiKey, clientVersion: version, visitorData: visitor, fetchedAt: Date())
            webConfig = cfg
            return cfg
        }
        let fb = WebConfig(apiKey: InnerTubeConstants.fallbackWebKey, clientVersion: InnerTubeConstants.fallbackWebVersion, visitorData: webConfig?.visitorData, fetchedAt: Date())
        webConfig = fb
        return fb
    }

    private func buildContext(client: PlayerClient, visitorData: String?, authenticated: Bool, onBehalfOfUser: String?) -> [String: Any] {
        let (hl, gl) = effectiveHlGl()
        var c: [String: Any] = ["clientName": client.name, "clientVersion": client.version, "hl": hl, "gl": gl]
        if let vd = visitorData, !vd.isEmpty { c["visitorData"] = vd }
        if let v = client.osName { c["osName"] = v }
        if let v = client.osVersion { c["osVersion"] = v }
        if let v = client.deviceMake { c["deviceMake"] = v }
        if let v = client.deviceModel { c["deviceModel"] = v }
        if let sdk = client.androidSdkVersion, let i = Int(sdk) { c["androidSdkVersion"] = i }
        if let v = client.platform { c["platform"] = v }
        if client.includeUserAgentInContext { c["userAgent"] = client.userAgent }
        var ctx: [String: Any] = ["client": c]
        if authenticated {
            var u: [String: Any] = ["lockedSafetyMode": false]
            if let d = onBehalfOfUser, !d.isEmpty { u["onBehalfOfUser"] = d }
            ctx["user"] = u
        }
        return ctx
    }

    private func post(endpoint: String, base: String = InnerTubeConstants.musicAPI, body: [String: Any], client: PlayerClient? = nil, authenticated: Bool = false) async throws -> [String: Any] {
        let cfg = await ensureWebConfig()
        let key = client?.apiKey ?? cfg.apiKey
        guard let url = URL(string: "\(base)/\(endpoint)?prettyPrint=false&key=\(key)") else { throw InnerTubeError.invalidResponse }
        let conn = await auth.currentConnection()
        let useAuth = authenticated && conn.isConnected
        var payload = body
        if payload["context"] == nil {
            let webClient = PlayerClient(name: "WEB_REMIX", version: cfg.clientVersion, apiKey: cfg.apiKey, userAgent: InnerTubeConstants.webUserAgent, loginSupported: true)
            payload["context"] = buildContext(client: client ?? webClient, visitorData: cfg.visitorData, authenticated: useAuth, onBehalfOfUser: conn.onBehalfOfUser)
        }
        let effectiveOrigin = client?.origin ?? InnerTubeConstants.musicOrigin
        let effectiveReferer = client?.referer ?? "\(InnerTubeConstants.musicOrigin)/"
        var headers: [String: String] = [
            "Content-Type": "application/json; charset=utf-8",
            "User-Agent": client?.userAgent ?? InnerTubeConstants.webUserAgent,
            "X-YouTube-Client-Name": client?.clientIDHeader ?? "67",
            "X-YouTube-Client-Version": client?.version ?? cfg.clientVersion,
            "Origin": effectiveOrigin,
            "Referer": effectiveReferer,
        ]
        if let vd = cfg.visitorData, !vd.isEmpty { headers["X-Goog-Visitor-Id"] = vd }
        if useAuth { for (k, v) in await auth.authHeaders() { headers[k] = v } }
        let data = try JSONSerialization.data(withJSONObject: payload)
        let (code, text) = try await http.string(url: url, method: "POST", headers: headers, body: data, allowErrorStatus: true)
        guard (200...299).contains(code) else { throw InnerTubeError.httpError(code) }
        guard let jsonData = text.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: jsonData) as? [String: Any] else { throw InnerTubeError.invalidResponse }
        return obj
    }

    public struct HomeMoodChip: Identifiable, Hashable, Sendable {
        public var id: String { "\(title)|\(params)" }
        public let title: String
        public let params: String
        public let browseId: String?
    }

    public struct HomePageResult: Sendable {
        public let shelves: [HomeShelfModel]
        public let chips: [HomeMoodChip]
    }

    public func fetchHomeShelves() async throws -> [HomeShelfModel] {
        try await fetchHomePage(chip: nil).shelves
    }

    public func fetchHomePage(chip: HomeMoodChip? = nil) async throws -> HomePageResult {
        let authed = await auth.isConnected()
        var body: [String: Any] = ["browseId": (chip?.browseId?.isEmpty == false ? chip!.browseId! : InnerTubeConstants.homeBrowseID)]
        if let params = chip?.params, !params.isEmpty { body["params"] = params }
        let root: [String: Any]
        do {
            root = try await post(endpoint: "browse", body: body, authenticated: authed)
        } catch {
            if authed { root = try await post(endpoint: "browse", body: body, authenticated: false) }
            else { throw error }
        }
        return HomePageResult(
            shelves: Self.parseHomeShelves(from: root),
            chips: chip == nil ? Self.parseHomeChips(from: root) : []
        )
    }

    private static func parseHomeChips(from root: Any) -> [HomeMoodChip] {
        var chipArrays: [[[String: Any]]] = []
        walkDictionaries(root) { d in
            if let cloud = d["chipCloudRenderer"] as? [String: Any],
               let chips = cloud["chips"] as? [[String: Any]] {
                chipArrays.append(chips)
            }
        }
        guard let list = chipArrays.first else { return [] }
        var out: [HomeMoodChip] = []
        var seen: Set<String> = []
        for entry in list {
            guard let renderer = entry["chipCloudChipRenderer"] as? [String: Any],
                  let title = runsText(renderer["text"])?.trimmingCharacters(in: .whitespacesAndNewlines),
                  !title.isEmpty,
                  let ep = (renderer["navigationEndpoint"] as? [String: Any])?["browseEndpoint"] as? [String: Any],
                  let params = ep["params"] as? String, !params.isEmpty,
                  seen.insert(title).inserted else { continue }
            out.append(HomeMoodChip(title: title, params: params, browseId: ep["browseId"] as? String))
        }
        return out
    }

    public func search(query: String, params: String? = nil) async throws -> SearchResultsModel {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return SearchResultsModel() }
        var body: [String: Any] = ["query": q]
        if let params, !params.isEmpty { body["params"] = params }
        return Self.parseSearchResults(from: try await post(endpoint: "search", body: body))
    }

    public func searchSongs(query: String, limit: Int = 20) async throws -> [PlayableTrack] {
        let res = try await search(query: query, params: InnerTubeConstants.songSearchFilter)
        if !res.songs.isEmpty { return Array(res.songs.prefix(limit)) }
        let broad = try await search(query: query)
        return Array((broad.songs + broad.videos).prefix(limit))
    }

    public func findBestMatch(title: String, artist: String) async -> PlayableTrack? {
        let q = "\(artist) \(title)".trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty, let cands = try? await searchSongs(query: q, limit: 8), !cands.isEmpty else { return nil }
        let tt = Self.normalizeMatch(title), ta = Self.normalizeMatch(artist)
        return cands.max { Self.matchScore(track: $0, targetTitle: tt, targetArtist: ta) < Self.matchScore(track: $1, targetTitle: tt, targetArtist: ta) }
    }

    public func fetchRadio(videoId: String, limit: Int = 25) async throws -> [PlayableTrack] {
        let root = try await post(endpoint: "next", body: ["videoId": videoId, "playlistId": "RDAMVM\(videoId)", "isAudioOnly": true, "enablePersistentPlaylistPanel": true])
        var seen: Set<String> = [videoId]; var out: [PlayableTrack] = []
        for t in Self.parseSongs(from: root) {
            guard let id = t.videoId, seen.insert(id).inserted else { continue }
            out.append(t)
            if out.count >= limit { break }
        }
        return out
    }

    public func extractPlaylistId(from input: String) -> String {
        let c = input.trimmingCharacters(in: .whitespacesAndNewlines)
        if let r = c.range(of: "list=") { return String(c[r.upperBound...].prefix { $0 != "&" && $0 != "#" }) }
        if let r = c.range(of: "playlist/") { return String(c[r.upperBound...].prefix { $0 != "?" && $0 != "/" }) }
        return c
    }

    public func fetchPlaylist(_ idOrURL: String, maxTracks: Int? = nil) async throws -> YouTubePlaylistResult {
        let rawId = extractPlaylistId(from: idOrURL)
        let browseId = (rawId == "LM" || rawId == "VLLM") ? InnerTubeConstants.likedBrowseID : (rawId.hasPrefix("VL") || rawId.hasPrefix("FE") ? rawId : "VL\(rawId)")
        let authed = await auth.isConnected()
        let root = try await post(endpoint: "browse", body: ["browseId": browseId], authenticated: authed)
        var tracks = Self.parseSongs(from: root)
        let title = Self.extractHeaderTitle(from: root) ?? (browseId == InnerTubeConstants.likedBrowseID ? "Liked Music" : "YouTube Playlist")
        var token = Self.findContinuationToken(in: root)
        var seenTokens: Set<String> = []; var pages = 0; var complete = true
        while let tok = token, !tok.isEmpty, pages < InnerTubeConstants.maxContinuationPages {
            if let maxTracks, tracks.count >= maxTracks { break }
            if !seenTokens.insert(tok).inserted { complete = false; break }
            do {
                let page = try await post(endpoint: "browse", body: ["continuation": tok], authenticated: authed)
                let ids = Set(tracks.compactMap(\.videoId))
                tracks.append(contentsOf: Self.parseSongs(from: page).filter { t in guard let id = t.videoId else { return true }; return !ids.contains(id) })
                token = Self.findContinuationToken(in: page); pages += 1
            } catch { complete = false; break }
        }
        if let maxTracks { tracks = Array(tracks.prefix(maxTracks)) }
        return YouTubePlaylistResult(id: rawId, title: title, author: nil, artworkURL: tracks.first?.artworkURL, trackCount: tracks.count, tracks: tracks, isComplete: complete)
    }

    public func fetchAccountInfo() async -> YtAccountInfo? {
        guard await auth.isConnected(), let root = try? await post(endpoint: "account/account_menu", body: [:], authenticated: true),
              let name = Self.findFirstString(in: root, key: "accountName") else { return nil }
        let info = YtAccountInfo(accountName: name, channelHandle: Self.findFirstString(in: root, key: "channelHandle"), photoURL: Self.extractThumbnailURL(from: root))
        await auth.updateAccountInfo(info); return info
    }

    public func setVideoLike(videoId: String, liked: Bool) async -> Bool {
        guard await auth.isConnected() else { return false }
        return (try? await post(endpoint: liked ? "like/like" : "like/removelike", body: ["target": ["videoId": videoId]], authenticated: true)) != nil
    }

    public func fetchLibraryPlaylists() async -> [BrowseEntity] {
        guard await auth.isConnected(), let root = try? await post(endpoint: "browse", body: ["browseId": InnerTubeConstants.libraryPlaylistsBrowseID], authenticated: true) else { return [] }
        return Self.parseEntities(from: root, defaultKind: .playlist)
    }

    // MARK: - Moods, Genres, New Releases & Podcasts (Ported from Moods.kt)

    public struct MoodTile: Identifiable, Hashable, Sendable {
        public var id: String { "\(browseId):\(params)" }
        public let label: String
        public let colorHex: String
        public let browseId: String
        public let params: String
    }

    public struct MoodGroup: Identifiable, Hashable, Sendable {
        public var id: String { title }
        public let title: String
        public let tiles: [MoodTile]
    }

    public func fetchMoodsAndGenres() async throws -> [MoodGroup] {
        let root = try await post(endpoint: "browse", body: ["browseId": "FEmusic_moods_and_genres"], authenticated: false)
        var groups: [MoodGroup] = []
        Self.walkDictionaries(root) { d in
            guard let grid = d["gridRenderer"] as? [String: Any],
                  let header = (grid["header"] as? [String: Any])?["gridHeaderRenderer"] as? [String: Any],
                  let title = Self.runsText(header["title"]),
                  let items = grid["items"] as? [[String: Any]] else { return }
            var tiles: [MoodTile] = []
            for item in items {
                guard let btn = item["musicNavigationButtonRenderer"] as? [String: Any],
                      let label = Self.runsText(btn["buttonText"]),
                      let ep = (btn["clickCommand"] as? [String: Any])?["browseEndpoint"] as? [String: Any],
                      let bid = ep["browseId"] as? String, bid == "FEmusic_moods_and_genres_category",
                      let params = ep["params"] as? String, !params.isEmpty else { continue }
                let rawColor = ((btn["solid"] as? [String: Any])?["leftStripeColor"] as? NSNumber)?.uint32Value ?? 0xFF147E70
                let rgb = rawColor & 0x00FFFFFF
                tiles.append(MoodTile(label: label, colorHex: String(format: "#%06X", rgb), browseId: bid, params: params))
            }
            if !tiles.isEmpty { groups.append(MoodGroup(title: title, tiles: tiles)) }
        }
        return groups
    }

    public func fetchMoodCategory(browseId: String, params: String) async throws -> [HomeShelfModel] {
        let root = try await post(endpoint: "browse", body: ["browseId": browseId, "params": params], authenticated: false)
        return Self.parseHomeShelves(from: root)
    }

    public func fetchNewReleases() async throws -> [HomeShelfModel] {
        let root = try await post(endpoint: "browse", body: ["browseId": InnerTubeConstants.newReleasesBrowseID], authenticated: false)
        return Self.parseHomeShelves(from: root)
    }

    public func fetchPodcasts() async throws -> [HomeShelfModel] {
        let root = try await post(endpoint: "browse", body: ["browseId": InnerTubeConstants.podcastsBrowseID], authenticated: false)
        return Self.parseHomeShelves(from: root)
    }

    // MARK: - YouTube Music Lyrics Tab & Timed Captions (Ported from InnerTubeMusicApi.kt)

    public struct YouTubeTimedLyricEntry: Sendable, Equatable {
        public let startMs: Int64
        public let durationMs: Int64
        public let line: String
    }

    public struct YouTubeMusicTabLyrics: Sendable, Equatable {
        public let timedEntries: [YouTubeTimedLyricEntry]
        public let untimedText: String?
    }

    public func fetchLyricsTabContent(videoId: String) async -> YouTubeMusicTabLyrics? {
        let id = videoId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard id.count == 11 else { return nil }
        guard let next = try? await post(
            endpoint: "next",
            base: InnerTubeConstants.musicAPI,
            body: ["videoId": id, "isAudioOnly": true],
            authenticated: false
        ) else { return nil }

        var tabs: [[String: Any]] = []
        Self.walkDictionaries(next) { d in
            if let tab = d["tabRenderer"] as? [String: Any] { tabs.append(tab) }
        }
        let lyricsTab = tabs.first { tab in
            let title = Self.runsText(tab["title"]) ?? (tab["title"] as? String) ?? ""
            return title.localizedCaseInsensitiveContains("lyrics")
        }
        func firstBrowseEndpoint(in node: Any) -> [String: Any]? {
            var found: [String: Any]?
            Self.walkDictionaries(node) { d in
                if found == nil, let ep = d["browseEndpoint"] as? [String: Any] { found = ep }
            }
            return found
        }
        let endpoint = lyricsTab.flatMap(firstBrowseEndpoint)
            ?? tabs.dropFirst().compactMap(firstBrowseEndpoint).first
        guard let browseId = endpoint?["browseId"] as? String, !browseId.isEmpty else { return nil }
        let params = endpoint?["params"] as? String
        var browseBody: [String: Any] = ["browseId": browseId]
        if let params, !params.isEmpty { browseBody["params"] = params }

        // timedLyricsData is only served to unauthenticated mobile clients (ANDROID_MUSIC = "21").
        if let baseMobile = PlayerClient.audioCatalog.first(where: { $0.name == "ANDROID_MUSIC" }) {
            let mobileClient = PlayerClient(
                name: baseMobile.name,
                version: baseMobile.version,
                apiKey: baseMobile.apiKey,
                userAgent: baseMobile.userAgent,
                osName: baseMobile.osName,
                osVersion: baseMobile.osVersion,
                androidSdkVersion: baseMobile.androidSdkVersion,
                includeUserAgentInContext: true,
                useMusicPlayerEndpoint: true
            )
            if let mobilePage = try? await post(
                endpoint: "browse",
                base: InnerTubeConstants.musicAPI,
                body: browseBody,
                client: mobileClient,
                authenticated: false
            ) {
                let timed = Self.parseTimedLyricsPayload(from: mobilePage)
                if !timed.isEmpty {
                    return YouTubeMusicTabLyrics(
                        timedEntries: timed,
                        untimedText: timed.map(\.line).joined(separator: "\n")
                    )
                }
                if let plain = Self.parseDescriptionShelfLyrics(from: mobilePage) {
                    return YouTubeMusicTabLyrics(timedEntries: [], untimedText: plain)
                }
            }
        }
        if let webPage = try? await post(
            endpoint: "browse",
            base: InnerTubeConstants.musicAPI,
            body: browseBody,
            authenticated: false
        ), let plain = Self.parseDescriptionShelfLyrics(from: webPage) {
            return YouTubeMusicTabLyrics(timedEntries: [], untimedText: plain)
        }
        return nil
    }

    public func fetchTranscriptCues(videoId: String) async -> [(Int64, String)]? {
        let id = videoId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard id.count == 11 else { return nil }
        let idBytes = Array(id.utf8)
        let proto = Data([0x0A, UInt8(idBytes.count)] + idBytes)
        let params = proto.base64EncodedString()
        guard let root = try? await post(
            endpoint: "get_transcript",
            base: InnerTubeConstants.musicAPI,
            body: ["params": params],
            authenticated: false
        ) else { return nil }
        var cues: [(Int64, String)] = []
        Self.walkDictionaries(root) { d in
            guard let cue = d["transcriptCueRenderer"] as? [String: Any],
                  let startStr = cue["startOffsetMs"] as? String,
                  let startMs = Int64(startStr) else { return }
            let rawText = Self.runsText(cue["cue"]) ?? Self.findFirstString(in: cue["cue"] ?? [String: Any](), key: "simpleText") ?? ""
            let text = rawText.trimmingCharacters(in: CharacterSet(charactersIn: " \n\t♪"))
            if !text.isEmpty { cues.append((startMs, text)) }
        }
        let sorted = cues.sorted { $0.0 < $1.0 }
        return sorted.isEmpty ? nil : sorted
    }

    private static func parseTimedLyricsPayload(from page: Any) -> [YouTubeTimedLyricEntry] {
        var entries: [YouTubeTimedLyricEntry] = []
        walkDictionaries(page) { d in
            guard let arr = d["timedLyricsData"] as? [[String: Any]] else { return }
            for entry in arr {
                guard let cue = entry["cueRange"] as? [String: Any],
                      let startStr = cue["startTimeMilliseconds"] as? String,
                      let startMs = Int64(startStr), startMs >= 0 else { continue }
                let endMs = (cue["endTimeMilliseconds"] as? String).flatMap(Int64.init)
                let text = (entry["lyricLine"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                guard !text.isEmpty else { continue }
                let span = (endMs != nil && endMs! > startMs) ? (endMs! - startMs) : 0
                entries.append(YouTubeTimedLyricEntry(startMs: startMs, durationMs: span, line: text))
            }
        }
        return entries.sorted { $0.startMs < $1.startMs }
    }

    private static func parseDescriptionShelfLyrics(from page: Any) -> String? {
        var found: String?
        walkDictionaries(page) { d in
            guard found == nil, let shelf = d["musicDescriptionShelfRenderer"] as? [String: Any] else { return }
            let text = runsText(shelf["description"])?.trimmingCharacters(in: .whitespacesAndNewlines)
            if let text, !text.isEmpty { found = text }
        }
        return found
    }

    // MARK: - Stream Resolution (Exact Kotlin client order + iOS-native M4A/AAC/HLS priority + Cipher Deobfuscation)

    public func mediaStreamHeaders(client: PlayerClient, signedIn: Bool) async -> [String: String] {
        if client.stripsMediaHeaders {
            return [:]
        }
        let (hl, gl) = effectiveHlGl()
        var h = client.streamRequestHeaders
        h["User-Agent"] = client.userAgent
        h["Accept"] = "*/*"
        h["Accept-Language"] = "\(hl)-\(gl),\(hl);q=0.9,en;q=0.8"
        if signedIn && client.loginSupported {
            if let cookie = await auth.cookieHeaderValue(), !cookie.isEmpty {
                h["Cookie"] = cookie
            }
        }
        return h
    }

    public func resolveAudioStream(videoId: String, maxBitrateBps: Int? = nil, allowOpusFallback: Bool = false) async throws -> YouTubeAudioStream {
        do {
            return try await resolveAudioStreamDirect(videoId: videoId, maxBitrateBps: maxBitrateBps, allowOpusFallback: allowOpusFallback)
        } catch let err as InnerTubeError {
            // Mirror Metrolist/Kotlin navigation/resolve_url fallback for re-released catalog video IDs.
            if let replacement = await resolveCanonicalCatalogVideoId(videoId: videoId) {
                return try await resolveAudioStreamDirect(videoId: replacement, maxBitrateBps: maxBitrateBps, allowOpusFallback: allowOpusFallback)
            }
            throw err
        }
    }

    private func resolveAudioStreamDirect(videoId: String, maxBitrateBps: Int?, allowOpusFallback: Bool) async throws -> YouTubeAudioStream {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let authed = await auth.isConnected()
        let scope = authed ? "auth" : "anon"
        let cacheKey = "\(videoId)|\(scope)|\(maxBitrateBps ?? 0)|\(allowOpusFallback)"
        if let cached = streamCache[cacheKey], cached.stream.isFresh(cachedAtMs: cached.cachedAtMs, nowMs: nowMs) {
            return cached.stream
        }
        let cfg = await ensureWebConfig()
        var ordered = PlayerClient.audioCatalog.map { c -> PlayerClient in
            if c.name == "WEB_REMIX" {
                return PlayerClient(
                    name: c.name, version: cfg.clientVersion, apiKey: cfg.apiKey,
                    userAgent: c.userAgent, loginSupported: c.loginSupported
                )
            }
            return c
        }.filter { c in
            if c.name == "WEB_REMIX" && !authed { return false }
            if let until = failedClientsUntil["\(videoId)|\(c.key)"], until > nowMs { return false }
            return true
        }
        if let last = lastSuccessfulClientID {
            ordered.sort { a, b in
                let rankA = a.id == "VISIONOS" ? 0 : (a.key == last ? 1 : 2)
                let rankB = b.id == "VISIONOS" ? 0 : (b.key == last ? 1 : 2)
                return rankA < rankB
            }
        }
        let conn = await auth.currentConnection()
        var lastError: Error = InnerTubeError.noPlayableStream(videoId)

        for client in ordered {
            let signedIn = authed && client.loginSupported
            let cipherCtx: PlayerCipherContext? = client.requiresCipher
                ? await InnerTubeCipherService.shared.fetchContext(videoId: videoId, allowReuse: true)
                : nil
            var body: [String: Any] = [
                "videoId": videoId,
                "context": buildContext(client: client, visitorData: cfg.visitorData, authenticated: signedIn, onBehalfOfUser: conn.onBehalfOfUser),
                "contentCheckOk": true,
                "racyCheckOk": true,
            ]
            if !client.useMusicPlayerEndpoint { body["videoCheckOk"] = true }
            if let sts = cipherCtx?.signatureTimestamp, sts > 0 {
                var cpc: [String: Any] = ["signatureTimestamp": sts]
                if !client.useMusicPlayerEndpoint { cpc["html5Preference"] = "HTML5_PREF_WANTS" }
                body["playbackContext"] = ["contentPlaybackContext": cpc]
            }
            if client.isEmbedded {
                body["thirdParty"] = ["embedUrl": "https://www.reddit.com/"]
            }

            do {
                let root = try await post(endpoint: "player", base: client.playerApiBase, body: body, client: client, authenticated: signedIn)
                if let playability = root["playabilityStatus"] as? [String: Any],
                   let status = playability["status"] as? String, status != "OK" {
                    let reason = (playability["reason"] as? String ?? status).lowercased()
                    if InnerTubeConstants.confirmedUnavailableReasons.contains(where: { reason.contains($0) }) {
                        throw InnerTubeError.unplayable(playability["reason"] as? String ?? "Track unavailable")
                    }
                    failedClientsUntil["\(videoId)|\(client.key)"] = nowMs + InnerTubeConstants.clientCooldownMs
                    continue
                }
                guard let streaming = root["streamingData"] as? [String: Any] else { continue }
                let adaptive = streaming["adaptiveFormats"] as? [[String: Any]] ?? []
                let muxed = streaming["formats"] as? [[String: Any]] ?? []
                let hlsRaw = (streaming["hlsManifestUrl"] as? String) ?? (streaming["hlsUrl"] as? String)
                let cands = await pickAudioCandidates(
                    adaptive: adaptive,
                    muxed: muxed,
                    hlsURL: hlsRaw,
                    cipherContext: cipherCtx,
                    maxBitrateBps: maxBitrateBps,
                    allowOpusFallback: allowOpusFallback
                )
                let reqHeaders = await mediaStreamHeaders(client: client, signedIn: signedIn)
                for cand in cands.prefix(4) {
                    let probe = await http.probeStreamURL(cand.url, headers: reqHeaders, isHLS: cand.isHLS)
                    if probe.ok {
                        let s = YouTubeAudioStream(
                            videoId: videoId, url: cand.url, itag: cand.itag, mimeType: cand.mimeType,
                            codec: cand.codec, bitrate: cand.bitrate, sampleRateHz: cand.sampleRateHz,
                            durationMs: cand.durationMs, contentLength: cand.contentLength ?? probe.totalLength,
                            isAdaptive: cand.isAdaptive, clientProfile: client.key, authScope: scope,
                            requestHeaders: reqHeaders, expiresAtEpochMs: Self.parseExpiryMs(from: cand.url),
                            userAgent: client.userAgent, isDRC: cand.isDRC, isHLS: cand.isHLS
                        )
                        streamCache[cacheKey] = CachedStream(stream: s, cachedAtMs: nowMs)
                        lastSuccessfulClientID = client.key
                        return s
                    }
                }
                failedClientsUntil["\(videoId)|\(client.key)"] = nowMs + InnerTubeConstants.clientCooldownMs
            } catch let err as InnerTubeError {
                lastError = err
                if case .unplayable = err { throw err }
            } catch {
                lastError = error
                failedClientsUntil["\(videoId)|\(client.key)"] = nowMs + InnerTubeConstants.clientCooldownMs
            }
        }
        throw lastError
    }

    private func resolveCanonicalCatalogVideoId(videoId: String) async -> String? {
        let body: [String: Any] = ["url": "\(InnerTubeConstants.musicOrigin)/watch?v=\(videoId)"]
        guard let root = try? await post(endpoint: "navigation/resolve_url", body: body, authenticated: false),
              let nextId = ((root["endpoint"] as? [String: Any])?["watchEndpoint"] as? [String: Any])?["videoId"] as? String,
              nextId != videoId, nextId.count == 11 else { return nil }
        return nextId
    }

    public func reportPlaybackFailure(videoId: String, stream: YouTubeAudioStream?) {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        if let stream {
            failedClientsUntil["\(videoId)|\(stream.clientProfile)"] = nowMs + InnerTubeConstants.clientCooldownMs
            if stream.clientProfile.hasPrefix("WEB_REMIX") {
                Task { await InnerTubeCipherService.shared.invalidateCache() }
            }
        }
        streamCache = streamCache.filter { !$0.key.hasPrefix("\(videoId)|") }
    }

    private struct AudioCandidate {
        let url: URL; let itag: Int?; let mimeType: String?; let codec: String?
        let bitrate: Int; let sampleRateHz: Int?; let durationMs: Int64?; let contentLength: Int64?
        let isAdaptive: Bool; let isDRC: Bool; let isHLS: Bool
    }

    /// iOS playback codec priority: FLAC/ALAC > M4A/AAC (mp4a) > MP3 > HLS > WebM/Opus (fallback only).
    /// Prevents iOS AVPlayer/AVAudioFile from silently failing on raw WebM/Opus streams.
    private static func iosCodecRank(mime: String, codec: String, isHLS: Bool) -> Int {
        let m = mime.lowercased(); let c = codec.lowercased()
        if m.contains("flac") || c.contains("flac") || c.contains("alac") { return 0 }
        if c.contains("mp4a") || c.contains("aac") || m.contains("audio/mp4") || m.contains("audio/m4a") { return 1 }
        if m.contains("audio/mpeg") || c.contains("mp3") { return 2 }
        if isHLS || m.contains("mpegurl") { return 3 }
        return 4 // WebM / Opus (not natively decoded by AVPlayer/AVAudioFile)
    }

    private func pickAudioCandidates(
        adaptive: [[String: Any]],
        muxed: [[String: Any]],
        hlsURL: String?,
        cipherContext: PlayerCipherContext?,
        maxBitrateBps: Int?,
        allowOpusFallback: Bool
    ) async -> [AudioCandidate] {
        var out: [AudioCandidate] = []
        for (list, isAdaptive) in [(adaptive, true), (muxed, false)] {
            for f in list {
                let rawMime = (f["mimeType"] as? String)?.lowercased() ?? ""
                let mimeBase = rawMime.components(separatedBy: ";").first?.trimmingCharacters(in: .whitespaces) ?? rawMime
                let isAudio = mimeBase.hasPrefix("audio/")
                let hasAudioSampleRate = f["audioSampleRate"] != nil
                let isProgressiveMP4 = !isAdaptive && mimeBase.hasPrefix("video/mp4") && hasAudioSampleRate
                guard isAudio || isProgressiveMP4 else { continue }
                let codec = Self.firstMatch(in: rawMime, pattern: #"codecs?=["']([^"']+)["']"#) ?? ""
                if codec.lowercased().contains("vorbis") { continue }
                let rank = Self.iosCodecRank(mime: mimeBase, codec: codec, isHLS: false)
                if rank == 4 && !allowOpusFallback { continue }

                var resolvedURL: URL?
                if let direct = f["url"] as? String, !direct.isEmpty, !direct.lowercased().hasPrefix("sabr:") {
                    if let ctx = cipherContext {
                        resolvedURL = await InnerTubeCipherService.shared.decipherURL(rawCipherOrURL: direct, context: ctx)
                    } else {
                        resolvedURL = URL(string: direct)
                    }
                } else if let cipherRaw = (f["signatureCipher"] as? String) ?? (f["cipher"] as? String),
                          let ctx = cipherContext {
                    resolvedURL = await InnerTubeCipherService.shared.decipherURL(rawCipherOrURL: cipherRaw, context: ctx)
                }
                guard let url = resolvedURL else { continue }
                let bitrate = (f["averageBitrate"] as? Int) ?? (f["bitrate"] as? Int) ?? 0
                if let maxBitrateBps, bitrate > maxBitrateBps { continue }
                let isDRC = ((f["isDrc"] as? Bool) ?? false) || ((f["isDrc"] as? String) == "true") || url.absoluteString.contains("drc=1")
                out.append(AudioCandidate(
                    url: url, itag: f["itag"] as? Int, mimeType: isProgressiveMP4 ? "audio/mp4" : mimeBase,
                    codec: codec.isEmpty ? nil : codec, bitrate: bitrate,
                    sampleRateHz: (f["audioSampleRate"] as? String).flatMap(Int.init),
                    durationMs: (f["approxDurationMs"] as? String).flatMap(Int64.init),
                    contentLength: (f["contentLength"] as? String).flatMap(Int64.init),
                    isAdaptive: isAdaptive, isDRC: isDRC, isHLS: false
                ))
            }
        }
        if let hlsRaw = hlsURL, hlsRaw.lowercased().hasPrefix("https://"), maxBitrateBps == nil, let hlsParsed = URL(string: hlsRaw) {
            out.append(AudioCandidate(
                url: hlsParsed, itag: nil, mimeType: "application/vnd.apple.mpegurl", codec: "hls",
                bitrate: 128_000, sampleRateHz: nil, durationMs: nil, contentLength: nil,
                isAdaptive: true, isDRC: false, isHLS: true
            ))
        }
        return out.sorted { a, b in
            if a.isDRC != b.isDRC { return !a.isDRC }
            let rA = Self.iosCodecRank(mime: a.mimeType ?? "", codec: a.codec ?? "", isHLS: a.isHLS)
            let rB = Self.iosCodecRank(mime: b.mimeType ?? "", codec: b.codec ?? "", isHLS: b.isHLS)
            if rA != rB { return rA < rB }
            if a.isAdaptive != b.isAdaptive { return a.isAdaptive }
            return a.bitrate > b.bitrate
        }
    }

    private static func parseExpiryMs(from url: URL) -> Int64? {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "expire" }?.value.flatMap(Int64.init).map { $0 * 1000 }
    }

    private static func parseHomeShelves(from root: Any) -> [HomeShelfModel] {
        var shelves: [HomeShelfModel] = []
        walkDictionaries(root) { dict in
            if let shelf = dict["musicCarouselShelfRenderer"] as? [String: Any] {
                let header = (shelf["header"] as? [String: Any])?["musicCarouselShelfBasicHeaderRenderer"] as? [String: Any]
                let title = runsText(header?["title"]) ?? "Recommended"
                let items = (shelf["contents"] as? [[String: Any]] ?? []).compactMap(parseHomeItem)
                if !items.isEmpty { shelves.append(HomeShelfModel(id: "\(title)|\(shelves.count)", title: title, items: items)) }
            }
        }
        return shelves
    }

    private static func parseHomeItem(from w: [String: Any]) -> HomeCardItem? {
        if let two = w["musicTwoRowItemRenderer"] as? [String: Any] {
            let title = runsText(two["title"]) ?? ""
            guard !title.isEmpty else { return nil }
            let nav = two["navigationEndpoint"] as? [String: Any]
            let vid = (nav?["watchEndpoint"] as? [String: Any])?["videoId"] as? String
            let bid = (nav?["browseEndpoint"] as? [String: Any])?["browseId"] as? String
            let kind: BrowseEntityKind = vid != nil ? .track : (bid?.hasPrefix("UC") == true ? .artist : (bid?.hasPrefix("MPREb") == true ? .album : .playlist))
            return HomeCardItem(title: title, subtitle: runsText(two["subtitle"]) ?? "", artworkURL: extractThumbnailURL(from: two), kind: kind, videoId: vid, browseId: bid, playlistId: bid)
        }
        if let resp = w["musicResponsiveListItemRenderer"] as? [String: Any], let t = parseResponsiveSong(resp) {
            return HomeCardItem(title: t.title, subtitle: t.artist, artworkURL: t.artworkURL, kind: .track, videoId: t.videoId, durationSeconds: t.durationMs.map { Int($0 / 1000) })
        }
        return nil
    }

    private static func parseSearchResults(from root: Any) -> SearchResultsModel {
        let songs = parseSongs(from: root)
        let ents = parseEntities(from: root, defaultKind: .playlist)
        return SearchResultsModel(songs: songs, videos: [], artists: ents.filter { $0.kind == .artist }, albums: ents.filter { $0.kind == .album }, playlists: ents.filter { $0.kind == .playlist })
    }

    private static func parseSongs(from root: Any) -> [PlayableTrack] {
        var out: [PlayableTrack] = []; var seen: Set<String> = []
        walkDictionaries(root) { d in
            if let r = d["musicResponsiveListItemRenderer"] as? [String: Any], let t = parseResponsiveSong(r), let vid = t.videoId, seen.insert(vid).inserted {
                out.append(t)
            } else if let p = d["playlistPanelVideoRenderer"] as? [String: Any], let vid = p["videoId"] as? String, !vid.isEmpty, seen.insert(vid).inserted {
                out.append(PlayableTrack(title: runsText(p["title"]) ?? "", artist: runsText(p["shortBylineText"]) ?? runsText(p["longBylineText"]) ?? "Unknown", artworkURL: extractThumbnailURL(from: p), videoId: vid, durationMs: parseDurationMs(runsText(p["lengthText"]))))
            }
        }
        return out
    }

    private static func parseResponsiveSong(_ d: [String: Any]) -> PlayableTrack? {
        var vid = (d["playlistItemData"] as? [String: Any])?["videoId"] as? String
        if vid == nil {
            vid = (((d["overlay"] as? [String: Any])?["musicItemThumbnailOverlayRenderer"] as? [String: Any])?["content"] as? [String: Any])
                .flatMap { ($0["musicPlayButtonRenderer"] as? [String: Any])?["playNavigationEndpoint"] as? [String: Any] }
                .flatMap { ($0["watchEndpoint"] as? [String: Any])?["videoId"] as? String }
        }
        guard let videoId = vid, !videoId.isEmpty else { return nil }
        let flex = d["flexColumns"] as? [[String: Any]] ?? []
        let titleNode = flex.first.flatMap { ($0["musicResponsiveListItemFlexColumnRenderer"] as? [String: Any])?["text"] }
        let title = runsText(titleNode) ?? ""
        guard !title.isEmpty else { return nil }
        let metaNode = flex.dropFirst().first.flatMap { ($0["musicResponsiveListItemFlexColumnRenderer"] as? [String: Any])?["text"] }
        let meta = runsText(metaNode) ?? ""
        let parts = meta.components(separatedBy: " • ").map { $0.trimmingCharacters(in: .whitespaces) }
        let artist = parts.first { !$0.isEmpty && !["Song", "Video", "EP", "Single"].contains($0) } ?? "Unknown artist"
        return PlayableTrack(title: title, artist: artist, album: parts.count >= 3 ? parts[1] : nil, artworkURL: extractThumbnailURL(from: d), videoId: videoId, durationMs: parts.last.flatMap(parseDurationMs))
    }

    private static func parseEntities(from root: Any, defaultKind: BrowseEntityKind) -> [BrowseEntity] {
        var out: [BrowseEntity] = []; var seen: Set<String> = []
        walkDictionaries(root) { d in
            guard let item = (d["musicTwoRowItemRenderer"] as? [String: Any]) ?? (d["musicResponsiveListItemRenderer"] as? [String: Any]),
                  let bid = ((item["navigationEndpoint"] as? [String: Any])?["browseEndpoint"] as? [String: Any])?["browseId"] as? String,
                  !bid.isEmpty, seen.insert(bid).inserted else { return }
            let nameNode = (item["flexColumns"] as? [[String: Any]])?.first.flatMap { ($0["musicResponsiveListItemFlexColumnRenderer"] as? [String: Any])?["text"] }
            let name = runsText(item["title"]) ?? runsText(nameNode) ?? ""
            guard !name.isEmpty else { return }
            let kind: BrowseEntityKind = bid.hasPrefix("UC") ? .artist : (bid.hasPrefix("MPREb") ? .album : defaultKind)
            out.append(BrowseEntity(kind: kind, name: name, subtitle: runsText(item["subtitle"]), browseId: bid, playlistId: bid, artworkURL: extractThumbnailURL(from: item)))
        }
        return out
    }

    private static func walkDictionaries(_ node: Any, visit: ([String: Any]) -> Void) {
        if let d = node as? [String: Any] { visit(d); for v in d.values { walkDictionaries(v, visit: visit) } }
        else if let a = node as? [Any] { for i in a { walkDictionaries(i, visit: visit) } }
    }

    private static func runsText(_ node: Any?) -> String? {
        guard let d = node as? [String: Any] else { return nil }
        if let s = d["simpleText"] as? String { return s }
        if let runs = d["runs"] as? [[String: Any]] { let j = runs.compactMap { $0["text"] as? String }.joined(); return j.isEmpty ? nil : j }
        return nil
    }

    private static func extractThumbnailURL(from node: Any) -> String? {
        var urls: [(Int, String)] = []
        walkDictionaries(node) { d in
            for t in (d["thumbnails"] as? [[String: Any]] ?? []) {
                if let u = t["url"] as? String, !u.isEmpty { urls.append(((t["width"] as? Int) ?? 0, u.hasPrefix("//") ? "https:\(u)" : u)) }
            }
        }
        return urls.max { $0.0 < $1.0 }?.1
    }

    private static func extractHeaderTitle(from root: Any) -> String? {
        var found: String?
        walkDictionaries(root) { d in
            if found == nil, let h = (d["musicResponsiveHeaderRenderer"] as? [String: Any]) ?? (d["musicDetailHeaderRenderer"] as? [String: Any]) { found = runsText(h["title"]) }
        }
        return found
    }

    private static func findContinuationToken(in root: Any) -> String? {
        var found: String?
        walkDictionaries(root) { d in
            if found == nil, let n = d["nextContinuationData"] as? [String: Any], let t = n["continuation"] as? String { found = t }
            else if found == nil, let c = d["continuationCommand"] as? [String: Any], let t = c["token"] as? String { found = t }
        }
        return found
    }

    private static func findFirstString(in root: Any, key: String) -> String? {
        var found: String?
        walkDictionaries(root) { d in if found == nil, let v = d[key] { found = (v as? String) ?? runsText(v) } }
        return found
    }

    private static func parseDurationMs(_ raw: String?) -> Int64? {
        guard let raw else { return nil }
        let p = raw.trimmingCharacters(in: .whitespaces).split(separator: ":").compactMap { Int64($0) }
        if p.count == 2 { return (p[0] * 60 + p[1]) * 1000 }
        if p.count == 3 { return (p[0] * 3600 + p[1] * 60 + p[2]) * 1000 }
        return nil
    }

    private static func normalizeMatch(_ text: String) -> String {
        text.lowercased().replacingOccurrences(of: #"[^a-z0-9\s]"#, with: " ", options: .regularExpression).split(whereSeparator: \.isWhitespace).joined(separator: " ")
    }

    private static func matchScore(track: PlayableTrack, targetTitle: String, targetArtist: String) -> Int {
        let ct = normalizeMatch(track.title), ca = normalizeMatch(track.artist)
        var s = 0
        if ct == targetTitle { s += 50 } else if ct.contains(targetTitle) || targetTitle.contains(ct) { s += 30 }
        if ca == targetArtist { s += 40 } else if ca.contains(targetArtist) || targetArtist.contains(ca) { s += 20 }
        if track.title.lowercased().contains("official audio") { s += 5 }
        if track.title.lowercased().contains("cover") || track.title.lowercased().contains("karaoke") { s -= 40 }
        return s
    }

    private static func firstMatch(in text: String, pattern: String) -> String? {
        guard let rx = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]),
              let m = rx.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              m.numberOfRanges > 1, let r = Range(m.range(at: 1), in: text) else { return nil }
        return String(text[r])
    }
}
