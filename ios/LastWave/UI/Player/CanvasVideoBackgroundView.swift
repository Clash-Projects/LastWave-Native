import AVFoundation
import SwiftUI

/// Hardware-accelerated muted looping video canvas (Spotify Canvas style).
/// Replaces the looping item seamlessly whenever `url` changes across tracks.
public struct CanvasVideoBackgroundView: UIViewRepresentable {
    public let url: URL

    public init(url: URL) { self.url = url }

    public func makeUIView(context: Context) -> PlayerLayerView {
        let view = PlayerLayerView()
        view.backgroundColor = .clear
        view.playerLayer.videoGravity = .resizeAspectFill
        context.coordinator.load(url: url, into: view.playerLayer)
        return view
    }

    public func updateUIView(_ uiView: PlayerLayerView, context: Context) {
        if context.coordinator.currentURL != url {
            context.coordinator.load(url: url, into: uiView.playerLayer)
        }
    }

    public static func dismantleUIView(_ uiView: PlayerLayerView, coordinator: Coordinator) {
        coordinator.teardown(layer: uiView.playerLayer)
    }

    public func makeCoordinator() -> Coordinator { Coordinator() }

    @MainActor
    public final class Coordinator {
        var queuePlayer: AVQueuePlayer?
        var looper: AVPlayerLooper?
        var currentURL: URL?

        func load(url: URL, into layer: AVPlayerLayer) {
            teardown(layer: layer)
            currentURL = url
            let item = AVPlayerItem(url: url)
            item.preferredForwardBufferDuration = 3.0
            let player = AVQueuePlayer()
            player.isMuted = true
            player.actionAtItemEnd = .none
            player.preventsDisplaySleepDuringVideoPlayback = false
            looper = AVPlayerLooper(player: player, templateItem: item)
            queuePlayer = player
            layer.player = player
            player.play()
        }

        func teardown(layer: AVPlayerLayer) {
            queuePlayer?.pause()
            queuePlayer?.removeAllItems()
            looper?.disableLooping()
            looper = nil
            queuePlayer = nil
            layer.player = nil
            currentURL = nil
        }
    }

    public final class PlayerLayerView: UIView {
        override public class var layerClass: AnyClass { AVPlayerLayer.self }
        var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    }
}
