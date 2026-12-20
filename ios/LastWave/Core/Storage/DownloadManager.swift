import Foundation

public actor DownloadManager {
    public static let shared = DownloadManager()
    private let http: HTTPClient
    private let innerTube: InnerTubeAPI
    private let lyricsRepo: LyricsRepository

    public init(http: HTTPClient = .shared, innerTube: InnerTubeAPI = .shared, lyricsRepo: LyricsRepository = .shared) {
        self.http = http; self.innerTube = innerTube; self.lyricsRepo = lyricsRepo
    }

    public static func downloadsDirectory() -> URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
        let dir = docs.appendingPathComponent("Downloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    /// Downloads via bounded <= 512 KB HTTP ranges (AGENTS.md googlevideo rule), saves LRC sidecar, and embeds native tags.
    public func download(
        track: PlayableTrack,
        tier: AudioQualityTier = .standard,
        addons: [AddonConfig] = [],
        raceMode: Bool = true,
        onProgress: @Sendable (Double) -> Void = { _ in }
    ) async throws -> DownloadedTrackDTO {
        let stream: ResolvedAudioStream
        do {
            stream = try await LosslessMusicService.shared.resolveBestStream(
                for: track, tier: tier, addons: addons, raceMode: raceMode, isDownload: true
            )
        } catch {
            guard let videoId = track.videoId, !videoId.isEmpty else { throw error }
            stream = try await innerTube.resolveAudioStream(videoId: videoId, maxBitrateBps: tier.maxYouTubeBitrateBps, allowOpusFallback: false).toResolvedAudioStream()
        }

        let chunk = HTTPClient.youTubeRangeBytes
        onProgress(0.02)
        // Fetch chunk 0 first and sniff real magic bytes so we never mislabel WebM/Opus or FLAC.
        let (firstChunk, firstTotal) = try await http.fetchRange(url: stream.url, start: 0, end: chunk - 1, headers: stream.requestHeaders)
        guard !firstChunk.isEmpty else { throw HTTPError.emptyBody }
        let sniff = LastWaveAudioEngine.sniffAudioExtension(data: firstChunk, hintedMime: stream.mimeType, url: stream.url)
        if let unsupported = sniff.unsupported {
            throw AudioPlaybackError.unsupportedContainer(unsupported)
        }
        let ext = sniff.ext ?? Self.fileExtension(for: stream.mimeType)
        let safeName = Self.sanitizeFilename("\(track.artist) - \(track.title)")
        let targetURL = Self.downloadsDirectory().appendingPathComponent("\(safeName).\(ext)")
        let tempURL = targetURL.appendingPathExtension("part")
        if FileManager.default.fileExists(atPath: tempURL.path) { try? FileManager.default.removeItem(at: tempURL) }
        FileManager.default.createFile(atPath: tempURL.path, contents: nil)
        let handle = try FileHandle(forWritingTo: tempURL)
        defer { try? handle.close() }
        try handle.write(contentsOf: firstChunk)

        var offset = Int64(firstChunk.count)
        var totalLength = firstTotal ?? stream.contentLength ?? 0
        if totalLength > 0 { onProgress(min(0.95, Double(offset) / Double(totalLength))) }

        if firstChunk.count >= Int(chunk) && (totalLength == 0 || offset < totalLength) {
            while true {
                let end = offset + chunk - 1
                let (data, reportedTotal) = try await http.fetchRange(url: stream.url, start: offset, end: end, headers: stream.requestHeaders)
                if let rt = reportedTotal, rt > 0 { totalLength = rt }
                if data.isEmpty { break }
                try handle.write(contentsOf: data)
                offset += Int64(data.count)
                if totalLength > 0 { onProgress(min(0.95, Double(offset) / Double(totalLength))) }
                if data.count < Int(chunk) || (totalLength > 0 && offset >= totalLength) { break }
            }
        }
        try handle.close()
        if FileManager.default.fileExists(atPath: targetURL.path) { try? FileManager.default.removeItem(at: targetURL) }
        try FileManager.default.moveItem(at: tempURL, to: targetURL)

        var syncedLrc: String?
        var plainLyrics: String?
        if case .loaded(let payload) = await lyricsRepo.fetchLyrics(for: track) {
            plainLyrics = payload.plainLyrics
            if payload.isSynced && !payload.lines.isEmpty {
                let lrc = LRCParser.toLrc(payload.lines)
                syncedLrc = lrc
                let lrcURL = targetURL.deletingPathExtension().appendingPathExtension("lrc")
                try? lrc.write(to: lrcURL, atomically: true, encoding: .utf8)
            }
        }

        var artworkData: Data?
        if let artStr = track.artworkURL, let artURL = URL(string: artStr),
           let (data, _) = try? await http.data(for: URLRequest(url: artURL), maxBytes: 4 * 1024 * 1024) {
            artworkData = data
        }

        _ = AudioTagWriter.embedMetadata(
            fileURL: targetURL,
            title: track.title,
            artist: track.artist,
            album: track.album,
            artworkData: artworkData,
            lyrics: syncedLrc ?? plainLyrics
        )

        let attrs = (try? FileManager.default.attributesOfItem(atPath: targetURL.path)) ?? [:]
        let sizeBytes = (attrs[.size] as? NSNumber)?.int64Value ?? offset
        onProgress(1.0)
        return DownloadedTrackDTO(
            id: track.normalizedKey,
            trackKey: track.normalizedKey,
            title: track.title,
            artist: track.artist,
            album: track.album ?? "",
            artworkURL: track.artworkURL,
            filePath: targetURL.path,
            fileSizeBytes: sizeBytes,
            formatBadge: ext.uppercased(),
            durationMs: stream.durationMs ?? track.durationMs ?? 0,
            bitrateKbps: stream.bitrateKbps,
            isLossless: stream.isLossless || ext == "flac" || ext == "alac",
            syncedLyrics: syncedLrc,
            plainLyrics: plainLyrics,
            downloadedAt: Date()
        )
    }

    public func deleteFile(at path: String) {
        let url = URL(fileURLWithPath: path)
        try? FileManager.default.removeItem(at: url)
        try? FileManager.default.removeItem(at: url.deletingPathExtension().appendingPathExtension("lrc"))
    }

    private static func fileExtension(for mime: String?) -> String {
        let m = (mime ?? "").lowercased()
        if m.contains("flac") { return "flac" }
        if m.contains("webm") { return "webm" }
        if m.contains("ogg") || m.contains("opus") { return "opus" }
        if m.contains("mp4") || m.contains("m4a") { return "m4a" }
        return "m4a"
    }

    private static func sanitizeFilename(_ raw: String) -> String {
        let illegal = CharacterSet(charactersIn: "/\\:*?\"<>|")
        let clean = raw.components(separatedBy: illegal).joined(separator: "_").trimmingCharacters(in: .whitespaces)
        return clean.isEmpty ? "track_\(Int(Date().timeIntervalSince1970))" : String(clean.prefix(120))
    }
}
