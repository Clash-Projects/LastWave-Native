import AVFoundation
import SwiftUI
import UIKit

/// Hardware-accelerated muted looping video canvas (Spotify Canvas style).
/// Replaces the looping item seamlessly whenever `url` changes across tracks,
/// and pauses smoothly on first frame when Reduce Motion is enabled.
public struct CanvasVideoBackgroundView: UIViewRepresentable {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    public let url: URL

    public init(url: URL) { self.url = url }

    public func makeUIView(context: Context) -> PlayerLayerView {
        let view = PlayerLayerView()
        view.backgroundColor = .clear
        view.alpha = 0
        view.playerLayer.videoGravity = .resizeAspectFill
        view.playerLayer.needsDisplayOnBoundsChange = true
        context.coordinator.load(url: url, into: view, reduceMotion: reduceMotion)
        return view
    }

    public func updateUIView(_ uiView: PlayerLayerView, context: Context) {
        if context.coordinator.currentURL != url {
            context.coordinator.load(url: url, into: uiView, reduceMotion: reduceMotion)
        } else {
            context.coordinator.setReduceMotion(reduceMotion)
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

        func load(url: URL, into view: PlayerLayerView, reduceMotion: Bool) {
            teardown(layer: view.playerLayer)
            currentURL = url
            view.alpha = 0
            let item = AVPlayerItem(url: url)
            item.preferredForwardBufferDuration = 3.0
            let player = AVQueuePlayer()
            player.isMuted = true
            player.actionAtItemEnd = .none
            player.preventsDisplaySleepDuringVideoPlayback = false
            looper = AVPlayerLooper(player: player, templateItem: item)
            queuePlayer = player
            view.playerLayer.player = player
            if reduceMotion {
                player.pause()
            } else {
                player.play()
            }
            if reduceMotion {
                view.alpha = 1
            } else {
                UIView.animate(withDuration: 0.42, delay: 0, options: [.curveEaseInOut, .allowUserInteraction]) {
                    view.alpha = 1
                }
            }
        }

        func setReduceMotion(_ reduceMotion: Bool) {
            guard let queuePlayer else { return }
            if reduceMotion {
                queuePlayer.pause()
            } else if queuePlayer.rate == 0 {
                queuePlayer.play()
            }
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
