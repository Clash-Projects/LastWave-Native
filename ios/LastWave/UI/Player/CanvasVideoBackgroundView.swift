import AVFoundation
import SwiftUI

public struct CanvasVideoBackgroundView: UIViewRepresentable {
    public let url: URL

    public init(url: URL) { self.url = url }

    public func makeUIView(context: Context) -> PlayerLayerView {
        let view = PlayerLayerView()
        let item = AVPlayerItem(url: url)
        let queuePlayer = AVQueuePlayer(playerItem: item)
        queuePlayer.isMuted = true
        queuePlayer.actionAtItemEnd = .none
        context.coordinator.looper = AVPlayerLooper(player: queuePlayer, templateItem: item)
        view.playerLayer.player = queuePlayer
        view.playerLayer.videoGravity = .resizeAspectFill
        queuePlayer.play()
        return view
    }

    public func updateUIView(_ uiView: PlayerLayerView, context: Context) {}

    public static func dismantleUIView(_ uiView: PlayerLayerView, coordinator: Coordinator) {
        uiView.playerLayer.player?.pause()
        uiView.playerLayer.player = nil
        coordinator.looper = nil
    }

    public func makeCoordinator() -> Coordinator { Coordinator() }

    public final class Coordinator {
        var looper: AVPlayerLooper?
    }

    public final class PlayerLayerView: UIView {
        override public class var layerClass: AnyClass { AVPlayerLayer.self }
        var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    }
}
