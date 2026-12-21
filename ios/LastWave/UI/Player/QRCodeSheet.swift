import CoreImage.CIFilterBuiltins
import SwiftUI
import UIKit

public struct QRCodeSheet: View {
    @Environment(\.dismiss) private var dismiss
    let title: String
    let subtitle: String
    let payload: String
    let theme: ResolvedTheme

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
                        .shadow(color: .black.opacity(0.24), radius: 18, y: 8)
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
                    } label: {
                        Label("Copy Link", systemImage: "doc.on.doc")
                            .font(.subheadline.weight(.semibold))
                            .padding(.horizontal, 18)
                            .frame(minHeight: 44)
                            .background(theme.surfaceElevated, in: Capsule())
                    }
                    .buttonStyle(.plain)

                    if let qrImage {
                        ShareLink(
                            item: Image(uiImage: qrImage),
                            preview: SharePreview(title, image: Image(uiImage: qrImage))
                        ) {
                            Label("Share QR", systemImage: "square.and.arrow.up")
                                .font(.subheadline.weight(.semibold))
                                .padding(.horizontal, 18)
                                .frame(minHeight: 44)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                        }
                        .buttonStyle(.plain)
                    }
                }
                Spacer()
            }
            .padding(20)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(theme.background)
            .navigationTitle("Share QR Code")
            .navigationBarTitleDisplayMode(.inline)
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
