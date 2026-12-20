import AVKit
import SwiftUI

/// SwiftUI port of LastWave Android's signature `WavySeekBar.kt`:
/// three rolling gradient sine waves over the played track (30 fps),
/// smootherstep envelope tapering at both ends, flattening crisply when paused
/// or scrubbing, plus SponsorBlock segment markers and monospaced timestamps.
public struct WavyProgressBar: View {
    public let progress: Double
    public let durationMs: Int64
    public let positionMs: Int64
    public let isPlaying: Bool
    public let accent: Color
    public let secondary: Color
    public let sponsorMarkers: [(start: Double, end: Double)]
    public var onSeekFraction: (Double) -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var isDragging = false
    @State private var dragFraction: Double = 0
    @State private var waveStart = Date()

    public init(
        progress: Double,
        durationMs: Int64,
        positionMs: Int64,
        isPlaying: Bool,
        accent: Color,
        secondary: Color,
        sponsorMarkers: [(start: Double, end: Double)] = [],
        onSeekFraction: @escaping (Double) -> Void
    ) {
        self.progress = progress
        self.durationMs = durationMs
        self.positionMs = positionMs
        self.isPlaying = isPlaying
        self.accent = accent
        self.secondary = secondary
        self.sponsorMarkers = sponsorMarkers
        self.onSeekFraction = onSeekFraction
    }

    private var displayedFraction: Double {
        min(1, max(0, isDragging ? dragFraction : progress))
    }

    private var displayedPosMs: Int64 {
        isDragging ? Int64(dragFraction * Double(max(0, durationMs))) : positionMs
    }

    public var body: some View {
        let wavesActive = isPlaying && !isDragging && !reduceMotion
        let ampScale: CGFloat = (isDragging || reduceMotion) ? 0.10 : (isPlaying ? 1.0 : 0.18)

        VStack(spacing: 6) {
            TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !wavesActive)) { context in
                let elapsed = wavesActive ? context.date.timeIntervalSince(waveStart) : 0
                Canvas { ctx, size in
                    drawTrack(ctx: &ctx, size: size, elapsed: elapsed, ampScale: ampScale)
                }
                .animation(.easeInOut(duration: 0.2), value: wavesActive)
                .frame(height: 36)

            }
            .overlay {
                GeometryReader { geo in
                    Color.clear
                        .contentShape(Rectangle())
                        .gesture(
                            DragGesture(minimumDistance: 0)
                                .onChanged { value in
                                    if !isDragging {
                                        isDragging = true
                                        UIHaptics.softTap(intensity: 0.55)
                                    }
                                    dragFraction = min(1, max(0, Double(value.location.x / max(1, geo.size.width))))
                                    UIHaptics.selectionThrottled(minInterval: 0.06)
                                }
                                .onEnded { value in
                                    let finalFrac = min(1, max(0, Double(value.location.x / max(1, geo.size.width))))
                                    dragFraction = finalFrac
                                    UIHaptics.softTap(intensity: 0.72)
                                    onSeekFraction(finalFrac)
                                    isDragging = false
                                }
                        )
                }
            }

            HStack {
                Text(formatDurationMs(displayedPosMs))
                Spacer()
                let remaining = max(0, durationMs - displayedPosMs)
                Text("-\(formatDurationMs(remaining))")
            }
            .font(.caption.monospacedDigit())
            .foregroundStyle(.white.opacity(0.74))
        }
        .onChange(of: isPlaying) { _, playing in
            if playing { waveStart = Date() }
        }
    }

    private func drawTrack(ctx: inout GraphicsContext, size: CGSize, elapsed: TimeInterval, ampScale: CGFloat) {
        let width = size.width
        let centerY = size.height / 2 + 6
        let thumbX = width * CGFloat(displayedFraction)
        let trackH: CGFloat = 4.2
        let topY = centerY - trackH / 2

        // Inactive base rail
        var base = Path()
        base.move(to: CGPoint(x: 0, y: centerY))
        base.addLine(to: CGPoint(x: width, y: centerY))
        ctx.stroke(base, with: .color(.white.opacity(0.24)), style: StrokeStyle(lineWidth: trackH, lineCap: .round))

        // SponsorBlock segment markers
        for marker in sponsorMarkers {
            let sx = width * CGFloat(marker.start)
            let ex = width * CGFloat(marker.end)
            var seg = Path()
            seg.move(to: CGPoint(x: sx, y: centerY))
            seg.addLine(to: CGPoint(x: max(sx + 3, ex), y: centerY))
            ctx.stroke(seg, with: .color(.orange.opacity(0.85)), style: StrokeStyle(lineWidth: trackH + 1.5, lineCap: .round))
        }

        // Three rolling gradient sine waves over played segment
        if thumbX > 1 {
            let transition = min(44, thumbX * 0.48)
            let invT = transition > 0 ? 1 / transition : 0
            func smootherstep(_ t: CGFloat) -> CGFloat {
                let c = min(1, max(0, t))
                return c * c * c * (c * (c * 6 - 15) + 10)
            }
            func makeWave(wavelength: CGFloat, amplitude: CGFloat, phase: CGFloat) -> Path {
                var p = Path()
                let k = (2 * .pi) / wavelength
                p.move(to: CGPoint(x: 0, y: topY))
                var x: CGFloat = 0
                let step: CGFloat = 2.0
                while x < thumbX {
                    let env = invT > 0 ? (smootherstep(x * invT) * smootherstep((thumbX - x) * invT)) : 1
                    let y = topY - (0.5 + 0.5 * sin(x * k - phase)) * amplitude * env
                    p.addLine(to: CGPoint(x: x, y: y))
                    x += step
                }
                p.addLine(to: CGPoint(x: thumbX, y: topY))
                return p
            }

            let t = CGFloat(elapsed)
            let p1 = makeWave(wavelength: 160, amplitude: 12.0 * ampScale, phase: (t / 2.4) * 2 * .pi + 2.2)
            let p2 = makeWave(wavelength: 125, amplitude: 9.0 * ampScale, phase: (t / 1.8) * 2 * .pi + 1.2)
            let p3 = makeWave(wavelength: 95, amplitude: 6.8 * ampScale, phase: (t / 1.3) * 2 * .pi)

            let endPt = CGPoint(x: thumbX, y: centerY)
            ctx.stroke(p1, with: .linearGradient(Gradient(colors: [secondary.opacity(0.42), accent.opacity(0.32)]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: 1.0, lineCap: .round, lineJoin: .round))
            ctx.stroke(p2, with: .linearGradient(Gradient(colors: [secondary.opacity(0.70), accent.opacity(0.60)]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: 1.3, lineCap: .round, lineJoin: .round))
            ctx.stroke(p3, with: .linearGradient(Gradient(colors: [accent.opacity(0.96), secondary.opacity(0.88)]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: 1.7, lineCap: .round, lineJoin: .round))

            var active = Path()
            active.move(to: CGPoint(x: 0, y: centerY))
            active.addLine(to: CGPoint(x: thumbX, y: centerY))
            ctx.stroke(active, with: .linearGradient(Gradient(colors: [accent, secondary]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: trackH, lineCap: .round))
        }

        // Thumb + soft halo
        let r: CGFloat = isDragging ? 8.5 : 7.0
        ctx.fill(Path(ellipseIn: CGRect(x: thumbX - r - 3.5, y: centerY - r - 3.5, width: (r + 3.5) * 2, height: (r + 3.5) * 2)), with: .color(accent.opacity(0.32)))
        ctx.fill(Path(ellipseIn: CGRect(x: thumbX - r, y: centerY - r, width: r * 2, height: r * 2)), with: .color(.white))
        ctx.stroke(Path(ellipseIn: CGRect(x: thumbX - r, y: centerY - r, width: r * 2, height: r * 2)), with: .color(accent.opacity(0.75)), style: StrokeStyle(lineWidth: 1.4))
    }
}

/// Native iOS AirPlay route picker button for Now Playing.
public struct AirPlayRouteButton: UIViewRepresentable {
    var tintColor: UIColor = .white
    var activeTintColor: UIColor = .white

    public init(tintColor: UIColor = .white, activeTintColor: UIColor = .white) {
        self.tintColor = tintColor
        self.activeTintColor = activeTintColor
    }

    public func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.tintColor = tintColor
        picker.activeTintColor = activeTintColor
        picker.prioritizesVideoDevices = false
        picker.backgroundColor = .clear
        return picker
    }

    public func updateUIView(_ uiView: AVRoutePickerView, context: Context) {
        uiView.tintColor = tintColor
        uiView.activeTintColor = activeTintColor
    }
}
