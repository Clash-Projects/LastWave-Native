import AVKit
import SwiftUI
import UIKit

/// SwiftUI port of LastWave Android's signature `WavySeekBar.kt`:
/// three rolling gradient sine waves over the played track (up to 120Hz ProMotion),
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
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile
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
        let ampScale: CGFloat = reduceMotion ? 0.0 : (isDragging ? 0.12 : (isPlaying ? 1.0 : 0.16))

        VStack(spacing: 4) {
            GeometryReader { geo in
                ZStack(alignment: .topLeading) {
                    let use120Hz = deviceProfile.isProMotion && AppSettingsStore.shared.proMotionHighRefreshEnabled && !ProcessInfo.processInfo.isLowPowerModeEnabled
                    TimelineView(.animation(minimumInterval: use120Hz ? (1.0 / 120.0) : (1.0 / 60.0), paused: !wavesActive)) { context in
                        let elapsed = wavesActive ? context.date.timeIntervalSince(waveStart) : 0
                        Canvas { ctx, size in
                            drawTrack(ctx: &ctx, size: size, elapsed: elapsed, ampScale: ampScale)
                        }
                        .animation(reduceMotion ? nil : .easeInOut(duration: 0.2), value: wavesActive)
                    }

                    if isDragging {
                        let thumbX = geo.size.width * CGFloat(displayedFraction)
                        let clampedX = min(max(30, thumbX), max(30, geo.size.width - 30))
                        Text(formatDurationMs(displayedPosMs))
                            .font(.caption2.bold().monospacedDigit())
                            .foregroundStyle(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(.ultraThinMaterial, in: Capsule())
                            .overlay(Capsule().strokeBorder(.white.opacity(0.28), lineWidth: 0.7))
                            .position(x: clampedX, y: 2)
                            .allowsHitTesting(false)
                            .transition(.opacity.combined(with: .scale(scale: 0.88)))
                    }
                }
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            if !isDragging {
                                withAnimation(reduceMotion ? nil : ExpressiveMotion.snappy) { isDragging = true }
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
                            withAnimation(reduceMotion ? nil : ExpressiveMotion.snappy) { isDragging = false }
                        }
                )
            }
            .frame(height: 44)

            HStack {
                Text(formatDurationMs(displayedPosMs))
                    .foregroundStyle(isDragging ? accent : .white.opacity(0.76))
                    .fontWeight(isDragging ? .bold : .medium)
                Spacer()
                if !sponsorMarkers.isEmpty {
                    Label("\(sponsorMarkers.count) skip", systemImage: "forward.end.alt")
                        .font(.system(size: 9, weight: .bold).monospacedDigit())
                        .foregroundStyle(.orange.opacity(0.92))
                    Spacer()
                }
                let remaining = max(0, durationMs - displayedPosMs)
                Text("-\(formatDurationMs(remaining))")
                    .foregroundStyle(.white.opacity(0.72))
            }
            .font(.caption.monospacedDigit())
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Playback position")
        .accessibilityValue("\(formatDurationMs(displayedPosMs)) of \(formatDurationMs(durationMs))")
        .accessibilityAdjustableAction { direction in
            let step = 0.05
            switch direction {
            case .increment:
                onSeekFraction(min(1, displayedFraction + step))
            case .decrement:
                onSeekFraction(max(0, displayedFraction - step))
            @unknown default:
                break
            }
        }
        .onChange(of: isPlaying) { _, playing in
            if playing { waveStart = Date() }
        }
    }

    private func drawTrack(ctx: inout GraphicsContext, size: CGSize, elapsed: TimeInterval, ampScale: CGFloat) {
        let width = size.width
        let centerY = size.height / 2 + 6
        let thumbX = width * CGFloat(displayedFraction)
        let trackH: CGFloat = isDragging ? 5.6 : 4.2
        let topY = centerY - trackH / 2

        var base = Path()
        base.move(to: CGPoint(x: 0, y: centerY))
        base.addLine(to: CGPoint(x: width, y: centerY))
        ctx.stroke(base, with: .color(.white.opacity(0.24)), style: StrokeStyle(lineWidth: trackH, lineCap: .round))

        if thumbX > 1 {
            if ampScale > 0.01 {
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
                let p1 = makeWave(wavelength: 160, amplitude: 11.5 * ampScale, phase: (t / 2.4) * 2 * .pi + 2.2)
                let p2 = makeWave(wavelength: 125, amplitude: 8.6 * ampScale, phase: (t / 1.8) * 2 * .pi + 1.2)
                let p3 = makeWave(wavelength: 95, amplitude: 6.4 * ampScale, phase: (t / 1.3) * 2 * .pi)

                let endPt = CGPoint(x: thumbX, y: centerY)
                ctx.stroke(p1, with: .linearGradient(Gradient(colors: [secondary.opacity(0.36), accent.opacity(0.28)]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: 1.0, lineCap: .round, lineJoin: .round))
                ctx.stroke(p2, with: .linearGradient(Gradient(colors: [secondary.opacity(0.64), accent.opacity(0.56)]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: 1.3, lineCap: .round, lineJoin: .round))
                ctx.stroke(p3, with: .linearGradient(Gradient(colors: [accent.opacity(0.95), secondary.opacity(0.86)]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: 1.8, lineCap: .round, lineJoin: .round))
            }

            let endPt = CGPoint(x: thumbX, y: centerY)
            var active = Path()
            active.move(to: CGPoint(x: 0, y: centerY))
            active.addLine(to: CGPoint(x: thumbX, y: centerY))
            ctx.stroke(active, with: .linearGradient(Gradient(colors: [accent, secondary]), startPoint: CGPoint(x: 0, y: centerY), endPoint: endPt), style: StrokeStyle(lineWidth: trackH, lineCap: .round))
        }

        for marker in sponsorMarkers {
            let sx = width * CGFloat(marker.start)
            let ex = max(sx + 4, width * CGFloat(marker.end))
            var seg = Path()
            seg.move(to: CGPoint(x: sx, y: centerY))
            seg.addLine(to: CGPoint(x: ex, y: centerY))
            ctx.stroke(seg, with: .color(.black.opacity(0.45)), style: StrokeStyle(lineWidth: trackH + 3.2, lineCap: .round))
            ctx.stroke(seg, with: .color(.orange.opacity(0.95)), style: StrokeStyle(lineWidth: trackH + 1.0, lineCap: .round))
        }

        let r: CGFloat = isDragging ? 9.5 : 6.8
        let haloR = r + (isDragging ? 5.5 : 3.5)
        ctx.fill(Path(ellipseIn: CGRect(x: thumbX - haloR, y: centerY - haloR, width: haloR * 2, height: haloR * 2)), with: .color(accent.opacity(isDragging ? 0.42 : 0.28)))
        ctx.fill(Path(ellipseIn: CGRect(x: thumbX - r, y: centerY - r, width: r * 2, height: r * 2)), with: .color(.white))
        ctx.stroke(Path(ellipseIn: CGRect(x: thumbX - r, y: centerY - r, width: r * 2, height: r * 2)), with: .color(accent.opacity(0.82)), style: StrokeStyle(lineWidth: 1.5))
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
        picker.tintAdjustmentMode = .normal
        return picker
    }

    public func updateUIView(_ uiView: AVRoutePickerView, context: Context) {
        uiView.tintColor = tintColor
        uiView.activeTintColor = activeTintColor
        uiView.tintAdjustmentMode = .normal
    }
}
