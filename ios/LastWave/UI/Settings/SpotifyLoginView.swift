import SwiftUI
import WebKit

/// Complete Spotify Sign-In & Library Sync sheet:
/// 1. OAuth 2.0 PKCE (`ASWebAuthenticationSession` -> `lastwave://callback`, Keychain auto-refresh)
/// 2. Web session sign-in (`WKWebView` capturing `sp_dc` cookie post-auth)
/// 3. Manual Bearer token / `sp_dc` cookie fallback
/// 4. Browse & sync Liked Songs / Playlists with real-time progress into SwiftData LibraryStore.
public struct SpotifyLoginView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var auth = SpotifyAuthManager.shared
    @State private var importer = SpotifyImportService.shared

    let theme: ResolvedTheme
    @State private var showWebLogin = false
    @State private var bearerDraft = ""
    @State private var spDcDraft = ""
    @State private var playlistURLDraft = ""
    @State private var showManualTokens = false

    public init(theme: ResolvedTheme) {
        self.theme = theme
    }

    public var body: some View {
        Form {
            Section("Connection Status") {
                LabeledContent("Status", value: auth.isConnected ? (auth.displayName ?? "Connected") : "Not connected")
                LabeledContent("Method", value: auth.authMode.label)
                if let err = auth.lastError {
                    Text(err).font(.caption).foregroundStyle(.red)
                }
                if auth.isConnected {
                    Button("Disconnect Spotify", role: .destructive) {
                        UIHaptics.warning()
                        auth.disconnect()
                        importer.userPlaylists = []
                        importer.likedSongsCount = nil
                    }
                }
            }

            if importer.isImporting || !importer.statusMessage.isEmpty {
                Section("Sync Progress") {
                    if importer.isImporting {
                        ProgressView(value: importer.totalCount > 0 ? importer.progressFraction : 0.05)
                            .tint(theme.accent)
                        Text("\(importer.currentCount) / \(importer.totalCount) tracks · Matched \(importer.matchedCount)")
                            .font(.caption.monospacedDigit())
                        if !importer.currentTrackName.isEmpty {
                            Text(importer.currentTrackName)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                        Button("Cancel Import", role: .destructive) {
                            UIHaptics.warning()
                            importer.cancelImport()
                        }
                    } else {
                        Text(importer.statusMessage).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }

            if auth.isConnected {
                Section("Your Spotify Library") {
                    Button {
                        UIHaptics.tap()
                        Task { await importer.loadUserLibrary() }
                    } label: {
                        HStack {
                            Label("Refresh Playlists & Liked Songs", systemImage: "arrow.clockwise")
                            Spacer()
                            if importer.isLoadingLibrary { ProgressView().controlSize(.small) }
                        }
                    }

                    Button {
                        UIHaptics.firmTap()
                        importer.syncLikedSongs()
                    } label: {
                        HStack {
                            Label("Sync Liked Songs", systemImage: "heart.fill")
                            Spacer()
                            if let count = importer.likedSongsCount {
                                Text("\(count)").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                            }
                        }
                    }
                    .disabled(importer.isImporting)

                    ForEach(importer.userPlaylists) { pl in
                        Button {
                            UIHaptics.tap()
                            importer.syncPlaylist(pl)
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(pl.name).foregroundStyle(.primary).lineLimit(1)
                                    if let c = pl.trackCount {
                                        Text("\(c) tracks").font(.caption).foregroundStyle(.secondary)
                                    }
                                }
                                Spacer()
                                Image(systemName: "arrow.down.circle").foregroundStyle(theme.accent)
                            }
                        }
                        .disabled(importer.isImporting)
                    }
                }
            }

            Section("Sign In with Spotify OAuth 2.0 (PKCE)") {
                TextField("Spotify App Client ID", text: $auth.clientId)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                Text("Redirect URI: \(SpotifyLoginURLs.redirectURI)")
                    .font(.caption2.monospaced())
                    .foregroundStyle(.secondary)
                    .textSelection(.enabled)
                Button {
                    UIHaptics.firmTap()
                    Task {
                        if await auth.signInWithPKCE() {
                            UIHaptics.success()
                            await importer.loadUserLibrary()
                        } else {
                            UIHaptics.error()
                        }
                    }
                } label: {
                    HStack {
                        Label("Sign In via Browser (PKCE)", systemImage: "person.badge.key")
                        Spacer()
                        if auth.isAuthenticating { ProgressView().controlSize(.small) }
                    }
                }
                .disabled(auth.isAuthenticating)
            }

            Section("Web Session Login (No Developer App Required)") {
                Button {
                    UIHaptics.tap()
                    showWebLogin = true
                } label: {
                    Label("Sign In via Spotify Web (sp_dc)", systemImage: "globe")
                }
                DisclosureGroup("Manual Token / sp_dc Fallback", isExpanded: $showManualTokens) {
                    SecureField("Paste Spotify Bearer Token", text: $bearerDraft)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    Button("Save Bearer Token") {
                        UIHaptics.success()
                        auth.saveBearerToken(bearerDraft)
                        bearerDraft = ""
                        Task { await importer.loadUserLibrary() }
                    }
                    .disabled(bearerDraft.trimmingCharacters(in: .whitespaces).isEmpty)

                    SecureField("Paste sp_dc Cookie Value", text: $spDcDraft)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    Button("Save & Verify sp_dc Cookie") {
                        UIHaptics.tap()
                        let raw = spDcDraft
                        spDcDraft = ""
                        Task {
                            if await auth.saveSpDcCookie(raw) {
                                UIHaptics.success()
                                await importer.loadUserLibrary()
                            } else {
                                UIHaptics.error()
                            }
                        }
                    }
                    .disabled(spDcDraft.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }

            Section("Import Public Playlist Link") {
                TextField("https://open.spotify.com/playlist/...", text: $playlistURLDraft)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                Button("Import Playlist") {
                    UIHaptics.tap()
                    importer.syncPlaylistByURL(playlistURLDraft)
                    playlistURLDraft = ""
                }
                .disabled(playlistURLDraft.trimmingCharacters(in: .whitespaces).isEmpty || importer.isImporting)
            }
        }
        .navigationTitle("Spotify Sync")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Done") { dismiss() }
            }
        }
        .task {
            if auth.isConnected && importer.userPlaylists.isEmpty {
                await importer.loadUserLibrary()
            }
        }
        .sheet(isPresented: $showWebLogin) {
            NavigationStack {
                SpotifyWebLoginView { spdc in
                    showWebLogin = false
                    Task {
                        if await auth.saveSpDcCookie(spdc) {
                            UIHaptics.success()
                            await importer.loadUserLibrary()
                        } else {
                            UIHaptics.error()
                        }
                    }
                }
                .navigationTitle("Spotify Sign In")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Close") { showWebLogin = false }
                    }
                }
            }
        }
    }
}

public struct SpotifyWebLoginView: UIViewRepresentable {
    var onCapturedSpDc: (String) -> Void

    public init(onCapturedSpDc: @escaping (String) -> Void) {
        self.onCapturedSpDc = onCapturedSpDc
    }

    public func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        if let url = URL(string: SpotifyLoginURLs.loginURLString) {
            webView.load(URLRequest(url: url))
        }
        return webView
    }

    public func updateUIView(_ uiView: WKWebView, context: Context) {}

    public func makeCoordinator() -> Coordinator { Coordinator(onCapturedSpDc: onCapturedSpDc) }

    @MainActor
    public final class Coordinator: NSObject, WKNavigationDelegate {
        let onCapturedSpDc: (String) -> Void
        private var captured = false

        init(onCapturedSpDc: @escaping (String) -> Void) {
            self.onCapturedSpDc = onCapturedSpDc
        }

        public func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            guard !captured, SpotifyLoginURLs.isPostAuth(webView.url?.absoluteString) else { return }
            let callback = onCapturedSpDc
            webView.configuration.websiteDataStore.httpCookieStore.getAllCookies { [weak self] cookies in
                guard let spdc = cookies.first(where: { $0.name.lowercased() == "sp_dc" && $0.domain.contains("spotify.com") })?.value,
                      !spdc.isEmpty else { return }
                Task { @MainActor in
                    guard let self, !self.captured else { return }
                    self.captured = true
                    callback(spdc)
                }
            }
        }
    }
}
