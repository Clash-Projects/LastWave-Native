import SwiftUI
import UIKit
import WebKit

/// Liquid Glass Spotify Sign-In & Library Sync flow:
/// 1. One-tap OAuth 2.0 PKCE (`ASWebAuthenticationSession` -> `lastwave://callback`, Keychain auto-refresh)
/// 2. Expandable Bearer Token / `sp_dc` Cookie manual import + WebView sign-in
/// 3. Interactive Liked Songs & Playlist checklist with cover art + live progress bar.
public struct SpotifyLoginView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(AppSettingsStore.self) private var settings
    @Environment(PlayerStore.self) private var player
    @State private var auth = SpotifyAuthManager.shared
    @State private var importer = SpotifyImportService.shared

    let theme: ResolvedTheme
    @State private var showWebLogin = false
    @State private var bearerDraft = ""
    @State private var spDcDraft = ""
    @State private var playlistURLDraft = ""
    @State private var showManualTokens = false
    @State private var includeLiked = true
    @State private var selectedPlaylistIDs: Set<String> = []
    @State private var batchTask: Task<Void, Never>?

    public init(theme: ResolvedTheme) {
        self.theme = theme
    }

    private var totalSelectedCount: Int {
        (includeLiked ? 1 : 0) + selectedPlaylistIDs.count
    }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        ScrollView {
            VStack(spacing: 16) {
                heroStatusCard(accentFg: accentFg)

                if importer.isImporting || !importer.statusMessage.isEmpty {
                    syncProgressCard(accentFg: accentFg)
                }

                if auth.isConnected {
                    libraryChecklistCard(accentFg: accentFg)
                }

                pkceLoginCard(accentFg: accentFg)

                manualFallbackCard(accentFg: accentFg)

                publicPlaylistCard(accentFg: accentFg)
            }
            .padding(16)
        }
        .background(theme.background)
        .navigationTitle("Spotify Sync")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Done") { dismiss() }
            }
        }
        .task {
            if auth.isConnected && importer.userPlaylists.isEmpty {
                await importer.loadUserLibrary()
                selectedPlaylistIDs = Set(importer.userPlaylists.map(\.id))
            }
        }
        .sheet(isPresented: $showWebLogin, onDismiss: { player.hidePlaybackChrome = false }) {
            NavigationStack {
                SpotifyWebLoginView { spdc in
                    showWebLogin = false
                    player.hidePlaybackChrome = false
                    Task {
                        if await auth.saveSpDcCookie(spdc) {
                            UIHaptics.success()
                            await importer.loadUserLibrary()
                            selectedPlaylistIDs = Set(importer.userPlaylists.map(\.id))
                        } else {
                            UIHaptics.error()
                        }
                    }
                }
                .navigationTitle("Spotify Sign In")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Close") { showWebLogin = false; player.hidePlaybackChrome = false }
                    }
                }
            }
            .onAppear { player.hidePlaybackChrome = true }
        }
    }

    private func heroStatusCard(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Image(systemName: auth.isConnected ? "checkmark.seal.fill" : "music.note.list")
                    .font(.title2)
                    .foregroundStyle(auth.isConnected ? accentFg : .primary)
                    .frame(width: 46, height: 46)
                    .background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    Text(auth.isConnected ? (auth.displayName ?? "Spotify Connected") : "Connect Spotify")
                        .font(.headline)
                    Text(auth.isConnected ? auth.authMode.label : "Import Liked Songs & playlists seamlessly into LastWave.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
            }
            if let err = auth.lastError {
                Text(err).font(.caption).foregroundStyle(.red)
            }
            if auth.isConnected {
                Button("Disconnect Spotify", role: .destructive) {
                    UIHaptics.warning()
                    batchTask?.cancel()
                    auth.disconnect()
                    importer.userPlaylists = []
                    importer.likedSongsCount = nil
                    selectedPlaylistIDs.removeAll()
                }
                .font(.caption.weight(.semibold))
                .buttonStyle(.plain)
                .foregroundStyle(.red)
                .frame(minHeight: 36)
            }
        }
        .padding(16)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.14, tintColor: theme.accent)
    }

    private func syncProgressCard(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(importer.isImporting ? "Syncing \(importer.currentPlaylistName)..." : "Sync Status")
                    .font(.subheadline.weight(.semibold))
                Spacer()
                if importer.isImporting {
                    Button("Cancel", role: .destructive) {
                        UIHaptics.warning()
                        batchTask?.cancel()
                        importer.cancelImport()
                    }
                    .font(.caption.weight(.semibold))
                    .buttonStyle(.plain)
                    .foregroundStyle(.red)
                    .frame(minHeight: 36)
                }
            }
            if importer.isImporting {
                ProgressView(value: importer.totalCount > 0 ? importer.progressFraction : 0.05)
                    .tint(accentFg)
                Text("\(importer.currentCount) / \(importer.totalCount) · Matched \(importer.matchedCount)")
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
                if !importer.currentTrackName.isEmpty {
                    Text(importer.currentTrackName)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            } else {
                Text(importer.statusMessage).font(.caption).foregroundStyle(.secondary)
            }
        }
        .padding(16)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12)
    }

    private func libraryChecklistCard(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Select Library to Sync").font(.headline)
                Spacer()
                Button {
                    UIHaptics.tap()
                    Task {
                        await importer.loadUserLibrary()
                        selectedPlaylistIDs = Set(importer.userPlaylists.map(\.id))
                    }
                } label: {
                    Group {
                        if importer.isLoadingLibrary { ProgressView().controlSize(.small) }
                        else { Image(systemName: "arrow.clockwise").foregroundStyle(accentFg) }
                    }
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Refresh Spotify Library")
            }

            Button {
                UIHaptics.selection()
                includeLiked.toggle()
            } label: {
                HStack(spacing: 12) {
                    RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous)
                        .fill(LinearGradient(colors: [theme.accent.opacity(0.85), theme.secondary.opacity(0.75)], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .frame(width: 44, height: 44)
                        .overlay(Image(systemName: "heart.fill").foregroundStyle(theme.accent.contrastingForeground))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Liked Songs").font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                        if let c = importer.likedSongsCount {
                            Text("\(c) tracks").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                        }
                    }
                    Spacer()
                    Image(systemName: includeLiked ? "checkmark.circle.fill" : "circle")
                        .font(.title3)
                        .foregroundStyle(includeLiked ? accentFg : .secondary)
                }
                .frame(minHeight: 46)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            ForEach(importer.userPlaylists) { pl in
                let checked = selectedPlaylistIDs.contains(pl.id)
                Button {
                    UIHaptics.selection()
                    if checked { selectedPlaylistIDs.remove(pl.id) } else { selectedPlaylistIDs.insert(pl.id) }
                } label: {
                    HStack(spacing: 12) {
                        AsyncImage(url: pl.artworkURL.flatMap(URL.init)) { phase in
                            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                            else {
                                RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb).fill(theme.surfaceElevated)
                                    .overlay(Image(systemName: "music.note").foregroundStyle(.secondary))
                            }
                        }
                        .frame(width: 44, height: 44)
                        .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(pl.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                            if let c = pl.trackCount {
                                Text("\(c) tracks").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                            }
                        }
                        Spacer()
                        Image(systemName: checked ? "checkmark.circle.fill" : "circle")
                            .font(.title3)
                            .foregroundStyle(checked ? accentFg : .secondary)
                    }
                    .frame(minHeight: 46)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }

            Button {
                UIHaptics.firmTap()
                runSelectedBatchSync()
            } label: {
                Text("Sync Selected (\(totalSelectedCount))")
                    .font(.subheadline.weight(.semibold).monospacedDigit())
                    .frame(maxWidth: .infinity, minHeight: 46)
                    .background(totalSelectedCount == 0 || importer.isImporting ? theme.surfaceElevated : theme.accent, in: Capsule())
                    .foregroundStyle(totalSelectedCount == 0 || importer.isImporting ? Color.secondary : theme.accent.contrastingForeground)
            }
            .pressScaleFeedback(scale: 0.97)
            .disabled(totalSelectedCount == 0 || importer.isImporting)
        }
        .padding(16)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12)
    }

    private func pkceLoginCard(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Sign in with Spotify (OAuth PKCE)").font(.headline)
            TextField("Spotify App Client ID", text: $auth.clientId)
                .textFieldStyle(.roundedBorder)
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
                        selectedPlaylistIDs = Set(importer.userPlaylists.map(\.id))
                    } else {
                        UIHaptics.error()
                    }
                }
            } label: {
                HStack {
                    if auth.isAuthenticating { ProgressView().controlSize(.small) }
                    Label("Sign in with Spotify", systemImage: "person.badge.key.fill")
                }
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity, minHeight: 46)
                .background(theme.accent, in: Capsule())
                .foregroundStyle(theme.accent.contrastingForeground)
            }
            .pressScaleFeedback(scale: 0.97)
            .disabled(auth.isAuthenticating)
        }
        .padding(16)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12)
    }

    private func manualFallbackCard(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                UIHaptics.tap()
                showWebLogin = true
            } label: {
                Label("Sign in via Spotify Web (sp_dc)", systemImage: "globe")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(theme.surfaceElevated, in: Capsule())
                    .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                    .foregroundStyle(.primary)
            }
            .pressScaleFeedback(scale: 0.97)

            DisclosureGroup("Bearer Token / sp_dc Cookie Fallback", isExpanded: $showManualTokens) {
                VStack(alignment: .leading, spacing: 10) {
                    SecureField("Paste Spotify Bearer Token", text: $bearerDraft)
                        .textFieldStyle(.roundedBorder)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    Button("Save Bearer Token") {
                        UIHaptics.success()
                        auth.saveBearerToken(bearerDraft)
                        bearerDraft = ""
                        Task {
                            await importer.loadUserLibrary()
                            selectedPlaylistIDs = Set(importer.userPlaylists.map(\.id))
                        }
                    }
                    .foregroundStyle(accentFg)
                    .disabled(bearerDraft.trimmingCharacters(in: .whitespaces).isEmpty)

                    SecureField("Paste sp_dc Cookie Value", text: $spDcDraft)
                        .textFieldStyle(.roundedBorder)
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
                                selectedPlaylistIDs = Set(importer.userPlaylists.map(\.id))
                            } else {
                                UIHaptics.error()
                            }
                        }
                    }
                    .foregroundStyle(accentFg)
                    .disabled(spDcDraft.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                .padding(.top, 8)
            }
            .font(.subheadline.weight(.medium))
        }
        .padding(16)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12)
    }

    private func publicPlaylistCard(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Import Public Playlist Link").font(.headline)
            TextField("https://open.spotify.com/playlist/...", text: $playlistURLDraft)
                .textFieldStyle(.roundedBorder)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
            Button("Import Playlist") {
                UIHaptics.tap()
                importer.syncPlaylistByURL(playlistURLDraft)
                playlistURLDraft = ""
            }
            .font(.subheadline.weight(.semibold))
            .buttonStyle(.plain)
            .foregroundStyle(accentFg)
            .frame(minHeight: 40)
            .disabled(playlistURLDraft.trimmingCharacters(in: .whitespaces).isEmpty || importer.isImporting)
        }
        .padding(16)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12)
    }

    private func runSelectedBatchSync() {
        let queuePlaylists = importer.userPlaylists.filter { selectedPlaylistIDs.contains($0.id) }
        let wantLiked = includeLiked
        batchTask?.cancel()
        batchTask = Task {
            if wantLiked {
                importer.syncLikedSongs()
                while importer.isImporting && !Task.isCancelled {
                    try? await Task.sleep(for: .milliseconds(250))
                }
            }
            for pl in queuePlaylists {
                if Task.isCancelled { break }
                importer.syncPlaylist(pl)
                while importer.isImporting && !Task.isCancelled {
                    try? await Task.sleep(for: .milliseconds(250))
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
