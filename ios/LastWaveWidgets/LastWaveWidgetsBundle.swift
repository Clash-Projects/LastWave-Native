import SwiftUI
import WidgetKit

@main
struct LastWaveWidgetsBundle: WidgetBundle {
    var body: some Widget {
        LastWavePlaybackWidget()
        LastWavePlayPauseControl()
        LastWaveHapticsControl()
    }
}
