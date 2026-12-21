import AVFoundation
import Foundation
import MediaPlayer
import UIKit

/// Minimal `@unchecked Sendable` wrapper for immutable `UIImage` values returned
/// from `MPMediaItemAnimatedArtwork` request handlers under Swift 6 strict concurrency.
public final class SendableImageBox: @unchecked Sendable {
    public let image: UIImage?
    public init(_ image: UIImage?) { self.image = image }
}

public struct PreparedAnimatedArtwork: @unchecked Sendable {
    public let trackId: String
    public let key: String
    public let artwork: Any
}

/// Prepares local `.mp4` video loops and matching first-frame preview images for
/// Apple's public iOS 26+ `MPMediaItemAnimatedArtwork` Lock Screen API (the same
/// native animated Lock Screen cover behavior popularized by EeveeSpotifyReincarnated).
///
/// Always downloads, center-crops (if needed for exact `3:4` or `1:1` ratio), and
/// generates the preview image *before* creating `MPMediaItemAnimatedArtwork` so the
/// Lock Screen never stalls or freezes waiting on network handlers.
public actor AnimatedArtworkCache {
    public static let shared = AnimatedArtworkCache()

    private let maxClipBytes = 14 * 1024 * 1024
    private let maxCachedFiles = 10
    private let http: HTTPClient

    public init(http: HTTPClient = .shared) {
        self.http = http
    }

    public static func cacheDirectory() -> URL {
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first!
        let dir = caches.appendingPathComponent("LastWaveAnimatedArtwork", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    public func clearCache() {
        let fm = FileManager.default
        let dir = Self.cacheDirectory()
        if fm.fileExists(atPath: dir.path) {
            try? fm.removeItem(at: dir)
        }
    }

    public func prepareLockScreenArtwork(
        track: PlayableTrack,
        canvas: CanvasArtwork?,
        allowCellular: Bool
    ) async -> PreparedAnimatedArtwork? {
        guard #available(iOS 26.0, *) else { return nil }
        let supportedKeys = MPNowPlayingInfoCenter.supportedAnimatedArtworkKeys
        let supports3x4 = supportedKeys.contains(MPNowPlayingInfoProperty3x4AnimatedArtwork)
        let supports1x1 = supportedKeys.contains(MPNowPlayingInfoProperty1x1AnimatedArtwork)
        guard supports3x4 || supports1x1 else { return nil }

        // Prefer direct `.mp4` from the already-resolved canvas; if it is an HLS `.m3u8`
        // (Apple Music), resolve a direct `.mp4` from Spotify Canvas (3:4) or Tidal (1:1).
        let sourceCanvas: CanvasArtwork?
        if let canvas, canvas.videoURL.pathExtension.lowercased() == "mp4" {
            sourceCanvas = canvas
        } else {
            sourceCanvas = await CanvasRepository.shared.mp4CanvasForLockScreen(track: track, allowCellular: allowCellular)
        }
        guard let targetCanvas = sourceCanvas else { return nil }
        let remoteURL = targetCanvas.videoURL

        guard let rawLocal = await downloadIfNeeded(url: remoteURL) else { return nil }
        guard let info = await inspectVideo(url: rawLocal) else { return nil }

        let ratio = info.naturalRatio
        let chosenKey: String
        let finalURL: URL
        if ratio >= 0.88 && ratio <= 1.14 && supports1x1 {
            chosenKey = MPNowPlayingInfoProperty1x1AnimatedArtwork
            finalURL = rawLocal
        } else if ratio < 0.88 && supports3x4 {
            chosenKey = MPNowPlayingInfoProperty3x4AnimatedArtwork
            if ratio >= 0.68 && ratio <= 0.82 {
                finalURL = rawLocal
            } else if let cropped = await cropTo3x4IfNeeded(sourceURL: rawLocal, info: info) {
                finalURL = cropped
            } else if supports1x1, let sq = await cropToSquareIfNeeded(sourceURL: rawLocal, info: info) {
                return await buildAnimated(
                    trackId: track.id,
                    artworkID: "\(track.id)_\(HTTPClient.sha1Hex(remoteURL.absoluteString).prefix(10))_1x1",
                    key: MPNowPlayingInfoProperty1x1AnimatedArtwork,
                    localURL: sq
                )
            } else {
                return nil
            }
        } else if supports1x1 {
            chosenKey = MPNowPlayingInfoProperty1x1AnimatedArtwork
            if let sq = await cropToSquareIfNeeded(sourceURL: rawLocal, info: info) {
                finalURL = sq
            } else {
                return nil
            }
        } else {
            return nil
        }

        let artworkID = "\(track.id)_\(HTTPClient.sha1Hex(remoteURL.absoluteString).prefix(10))_\(chosenKey)"
        return await buildAnimated(trackId: track.id, artworkID: artworkID, key: chosenKey, localURL: finalURL)
    }

    @available(iOS 26.0, *)
    private func buildAnimated(
        trackId: String,
        artworkID: String,
        key: String,
        localURL: URL
    ) async -> PreparedAnimatedArtwork? {
        guard FileManager.default.fileExists(atPath: localURL.path) else { return nil }
        let preview = await extractFirstFrame(url: localURL)
        guard preview != nil else { return nil }
        let imgBox = SendableImageBox(preview)
        let urlCopy = localURL
        let item = MPMediaItemAnimatedArtwork(
            artworkID: artworkID,
            previewImageRequestHandler: { _ in
                imgBox.image
            },
            videoAssetFileURLRequestHandler: { _ in
                urlCopy
            }
        )
        return PreparedAnimatedArtwork(trackId: trackId, key: key, artwork: item)
    }

    private func downloadIfNeeded(url: URL) async -> URL? {
        let dir = Self.cacheDirectory()
        let fileName = "\(HTTPClient.sha1Hex(url.absoluteString).prefix(20)).mp4"
        let dest = dir.appendingPathComponent(fileName)
        let fm = FileManager.default
        if fm.fileExists(atPath: dest.path),
           let sz = (try? fm.attributesOfItem(atPath: dest.path)[.size] as? NSNumber)?.intValue,
           sz > 8_192 {
            try? fm.setAttributes([.modificationDate: Date()], ofItemAtPath: dest.path)
            return dest
        }

        var req = URLRequest(url: url)
        req.timeoutInterval = 18
        req.setValue("LastWave-iOS/5.2.1", forHTTPHeaderField: "User-Agent")
        guard let (data, resp) = try? await http.data(for: req, maxBytes: maxClipBytes),
              (200...299).contains(resp.statusCode),
              data.count > 8_192 else { return nil }

        try? data.write(to: dest, options: .atomic)
        pruneCache(in: dir)
        return fm.fileExists(atPath: dest.path) ? dest : nil
    }

    private struct VideoInfo: Sendable {
        let naturalSize: CGSize
        let preferredTransform: CGAffineTransform
        let displaySize: CGSize
        let naturalRatio: CGFloat
    }

    private func inspectVideo(url: URL) async -> VideoInfo? {
        let asset = AVURLAsset(url: url)
        guard let track = try? await asset.loadTracks(withMediaType: .video).first,
              let nat = try? await track.load(.naturalSize),
              let tx = try? await track.load(.preferredTransform) else { return nil }
        let rect = CGRect(origin: .zero, size: nat).applying(tx)
        let w = abs(rect.width)
        let h = abs(rect.height)
        guard w > 16, h > 16 else { return nil }
        return VideoInfo(naturalSize: nat, preferredTransform: tx, displaySize: CGSize(width: w, height: h), naturalRatio: w / h)
    }

    private func cropTo3x4IfNeeded(sourceURL: URL, info: VideoInfo) async -> URL? {
        let targetAspect: CGFloat = 3.0 / 4.0
        return await exportCropped(sourceURL: sourceURL, info: info, targetAspect: targetAspect, suffix: "3x4")
    }

    private func cropToSquareIfNeeded(sourceURL: URL, info: VideoInfo) async -> URL? {
        return await exportCropped(sourceURL: sourceURL, info: info, targetAspect: 1.0, suffix: "1x1")
    }

    private func exportCropped(sourceURL: URL, info: VideoInfo, targetAspect: CGFloat, suffix: String) async -> URL? {
        let fm = FileManager.default
        let base = sourceURL.deletingPathExtension().lastPathComponent
        let outURL = Self.cacheDirectory().appendingPathComponent("\(base)_\(suffix).mp4")
        if fm.fileExists(atPath: outURL.path),
           let sz = (try? fm.attributesOfItem(atPath: outURL.path)[.size] as? NSNumber)?.intValue,
           sz > 8_192 {
            try? fm.setAttributes([.modificationDate: Date()], ofItemAtPath: outURL.path)
            return outURL
        }
        try? fm.removeItem(at: outURL)

        let asset = AVURLAsset(url: sourceURL)
        guard let videoTrack = try? await asset.loadTracks(withMediaType: .video).first,
              let duration = try? await asset.load(.duration),
              duration.seconds > 0.2 else { return nil }

        let displayW = info.displaySize.width
        let displayH = info.displaySize.height
        let cropW: CGFloat
        let cropH: CGFloat
        if displayW / displayH > targetAspect {
            cropH = displayH
            cropW = cropH * targetAspect
        } else {
            cropW = displayW
            cropH = cropW / targetAspect
        }
        let evenW = max(16, (Int(cropW.rounded()) / 2) * 2)
        let evenH = max(16, (Int(cropH.rounded()) / 2) * 2)
        let renderSize = CGSize(width: CGFloat(evenW), height: CGFloat(evenH))

        let offsetX = (renderSize.width - displayW) * 0.5
        let offsetY = (renderSize.height - displayH) * 0.5
        let normalizedRect = CGRect(origin: .zero, size: info.naturalSize).applying(info.preferredTransform)
        let fixOrigin = CGAffineTransform(translationX: -normalizedRect.origin.x, y: -normalizedRect.origin.y)
        let centered = info.preferredTransform.concatenating(fixOrigin).concatenating(CGAffineTransform(translationX: offsetX, y: offsetY))

        let comp = AVMutableComposition()
        guard let compTrack = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        do {
            try compTrack.insertTimeRange(CMTimeRange(start: .zero, duration: min(duration, CMTime(seconds: 15, preferredTimescale: 600))), of: videoTrack, at: .zero)
        } catch {
            return nil
        }

        let instruction = AVMutableVideoCompositionInstruction()
        instruction.timeRange = CMTimeRange(start: .zero, duration: comp.duration)
        let layerInstruction = AVMutableVideoCompositionLayerInstruction(assetTrack: compTrack)
        layerInstruction.setTransform(centered, at: .zero)
        instruction.layerInstructions = [layerInstruction]

        let videoComp = AVMutableVideoComposition()
        videoComp.renderSize = renderSize
        videoComp.frameDuration = CMTime(value: 1, timescale: 30)
        videoComp.instructions = [instruction]

        guard let session = AVAssetExportSession(asset: comp, presetName: AVAssetExportPresetMediumQuality) else { return nil }
        session.videoComposition = videoComp
        session.shouldOptimizeForNetworkUse = true
        do {
            try await session.export(to: outURL, as: .mp4)
            pruneCache(in: Self.cacheDirectory())
            return fm.fileExists(atPath: outURL.path) ? outURL : nil
        } catch {
            try? fm.removeItem(at: outURL)
            return nil
        }
    }

    private func extractFirstFrame(url: URL) async -> UIImage? {
        let asset = AVURLAsset(url: url)
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.maximumSize = CGSize(width: 1024, height: 1024)
        if let (cg, _) = try? await gen.image(at: .zero) {
            return UIImage(cgImage: cg)
        }
        return nil
    }

    private func pruneCache(in dir: URL) {
        let fm = FileManager.default
        guard let urls = try? fm.contentsOfDirectory(
            at: dir,
            includingPropertiesForKeys: [.contentModificationDateKey],
            options: [.skipsHiddenFiles]
        ) else { return }
        if urls.count <= maxCachedFiles { return }
        let sorted = urls.sorted { a, b in
            let da = (try? a.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
            let db = (try? b.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
            return da < db
        }
        for stale in sorted.prefix(urls.count - maxCachedFiles) {
            try? fm.removeItem(at: stale)
        }
    }
}
