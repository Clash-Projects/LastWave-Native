import CoreImage
import CoreImage.CIFilterBuiltins
import SwiftUI
import UIKit

public struct QRCodeSheet: View {
    @Environment(\.dismiss) private var dismiss
    let title: String
    let subtitle: String
    let payload: String
    let theme: ResolvedTheme
    @State private var copiedLink = false
    @State private var copyFeedbackTask: Task<Void, Never>?

    private static let ciContext = CIContext()

    public init(title: String, subtitle: String, payload: String, theme: ResolvedTheme) {
        self.title = title
        self.subtitle = subtitle
        self.payload = payload
        self.theme = theme
    }

    public var body: some View {
        let qrImage = generateQRCode(from: payload)
        NavigationStack {
            VStack(spacing: 20) {
                Spacer()
                if let qrImage {
                    Image(uiImage: qrImage)
                        .interpolation(.none)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 240, height: 240)
                        .padding(18)
                        .background(Color.white, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Color.black.opacity(0.08), lineWidth: 0.8))
                        .shadow(color: .black.opacity(0.22), radius: 18, y: 8)
                        .accessibilityLabel("QR Code for \(title)")
                } else {
                    ContentUnavailableView("QR Unavailable", systemImage: "qrcode")
                }

                VStack(spacing: 6) {
                    Text(title)
                        .font(.title3.bold())
                        .multilineTextAlignment(.center)
                    Text(subtitle)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }

                HStack(spacing: 12) {
                    Button {
                        UIPasteboard.general.string = payload
                        UIHaptics.success()
                        copiedLink = true
                        copyFeedbackTask?.cancel()
                        copyFeedbackTask = Task { @MainActor in
                            try? await Task.sleep(for: .milliseconds(1500))
                            guard !Task.isCancelled else { return }
                            copiedLink = false
                        }
                    } label: {
                        Label(copiedLink ? "Copied" : "Copy Link", systemImage: copiedLink ? "checkmark" : "doc.on.doc")
                            .font(.subheadline.weight(.semibold))
                            .lineLimit(1)
                            .padding(.horizontal, 18)
                            .frame(minHeight: 44)
                            .foregroundStyle(copiedLink ? theme.accentOnSurface : .primary)
                            .background(theme.surfaceElevated, in: Capsule())
                            .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                            .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.95)

                    if let qrImage {
                        ShareLink(
                            item: Image(uiImage: qrImage),
                            preview: SharePreview(title, image: Image(uiImage: qrImage))
                        ) {
                            Label("Share QR", systemImage: "square.and.arrow.up")
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(1)
                                .padding(.horizontal, 18)
                                .frame(minHeight: 44)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                                .contentShape(Capsule())
                        }
                        .pressScaleFeedback(scale: 0.95)
                    }
                }
                Spacer()
            }
            .padding(20)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(theme.background)
            .navigationTitle("Share QR Code")
            .navigationBarTitleDisplayMode(.inline)
            .onDisappear { copyFeedbackTask?.cancel() }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }

    private func generateQRCode(from string: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(string.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by: CGAffineTransform(scaleX: 10, y: 10))
        guard let cgImage = Self.ciContext.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}
