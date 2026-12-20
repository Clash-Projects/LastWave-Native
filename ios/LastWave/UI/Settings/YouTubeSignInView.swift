import SwiftUI
import WebKit

public struct YouTubeSignInView: UIViewRepresentable {
    var onSignedIn: () -> Void

    public init(onSignedIn: @escaping () -> Void) {
        self.onSignedIn = onSignedIn
    }

    public func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.customUserAgent = InnerTubeConstants.webUserAgent
        if let url = URL(string: "https://accounts.google.com/ServiceLogin?continue=https://music.youtube.com") {
            webView.load(URLRequest(url: url))
        }
        return webView
    }

    public func updateUIView(_ uiView: WKWebView, context: Context) {}

    public func makeCoordinator() -> Coordinator { Coordinator(onSignedIn: onSignedIn) }

    @MainActor
    public final class Coordinator: NSObject, WKNavigationDelegate {
        let onSignedIn: () -> Void
        private var captured = false

        init(onSignedIn: @escaping () -> Void) { self.onSignedIn = onSignedIn }

        public func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            guard !captured, let host = webView.url?.host, host.contains("music.youtube.com") else { return }
            let onComplete = self.onSignedIn
            webView.configuration.websiteDataStore.httpCookieStore.getAllCookies { [weak self] cookies in
                let relevant = cookies.filter { $0.domain.contains("youtube.com") || $0.domain.contains("google.com") }
                let header = relevant.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
                let hasSAPISID = relevant.contains { $0.name == "SAPISID" || $0.name == "__Secure-3PAPISID" }
                guard hasSAPISID, !header.isEmpty else { return }
                Task { @MainActor in
                    guard let self, !self.captured else { return }
                    self.captured = true
                    await InnerTubeAuthManager.shared.connect(rawCookieHeader: header)
                    _ = await InnerTubeAPI.shared.fetchAccountInfo()
                    await AppSettingsStore.shared.refreshAuthStatuses()
                    onComplete()
                }
            }
        }
    }
}
