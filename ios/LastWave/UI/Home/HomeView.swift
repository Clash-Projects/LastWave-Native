import SwiftUI

public struct HomeView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettingsStore.self) private var settings

    let theme: ResolvedTheme
    var onOpenSettings: () -> Void
    var onOpenJam: () -> Void
    var onOpenEQ: () -> Void

    public var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 24) {
                headerActions

                if !library.stats.recentListens.isEmpty {
                    recentStatsBanner
                }

                if player.isLoadingHome && player.homeShelves.isEmpty {
                    ProgressView("Loading Quick Picks...")
                        .frame(maxWidth: .infinity, minHeight: 180)
                } else if let err = player.homeError, player.homeShelves.isEmpty {
                    ContentUnavailableView {
                        Label("Unable to load Home", systemImage: "wifi.exclamationmark")
                    } description: {
                        Text(err)
                    } actions: {
                        Button("Retry") { Task { await player.refreshHome() } }
                            .buttonStyle(.borderedProminent)
                    }
                } else if player.homeShelves.isEmpty {
                    ContentUnavailableView("Welcome to LastWave", systemImage: "waveform", description: Text("Search for a song or connect YouTube Music in Settings for personalized Quick Picks."))
                } else {
                    ForEach(player.homeShelves) { shelf in
                        shelfSection(shelf)
                    }
                }

                Spacer(minLength: 160)
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)
        }
        .background(theme.background)
        .navigationTitle("LastWave")
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { UIHaptics.tap(); onOpenEQ() } label: {
                    Image(systemName: "slider.vertical.3")
                }
                .accessibilityLabel("Equalizer")
                Button { UIHaptics.tap(); onOpenJam() } label: {
                    Image(systemName: "person.2.wave.2")
                }
                .accessibilityLabel("Listen Together")
                Button { UIHaptics.tap(); onOpenSettings() } label: {
                    Image(systemName: "gearshape")
                }
                .accessibilityLabel("Settings")
            }
        }
        .refreshable { await player.refreshHome() }
    }

    private var headerActions: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                quickChip(title: "Listen Together", icon: "dot.radiowaves.left.and.right") { UIHaptics.tap(); onOpenJam() }
                quickChip(title: "15-Band EQ", icon: "slider.horizontal.3") { UIHaptics.tap(); onOpenEQ() }
                quickChip(title: "Music Haptics", icon: settings.musicHaptics.enabled ? "iphone.radiowaves.left.and.right" : "iphone", active: settings.musicHaptics.enabled) {
                    let next = !settings.musicHaptics.enabled
                    if next { UIHaptics.doublePulse() } else { UIHaptics.toggle(isOn: false) }
                    player.toggleMusicHaptics()
                }
                quickChip(title: "Automix", icon: "arrow.triangle.merge", active: settings.automixEnabled) {
                    settings.automixEnabled.toggle()
                    UIHaptics.toggle(isOn: settings.automixEnabled)
                    player.applyAutomixSettings()
                }
            }
        }
    }

    private func quickChip(title: String, icon: String, active: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: icon)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .foregroundStyle(active ? theme.accent.contrastingForeground : .primary)
                .background(active ? theme.accent : theme.surfaceElevated.opacity(0.75), in: Capsule())
        }
        .pressScaleFeedback()
    }

    private var recentStatsBanner: some View {
        HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 2) {
                Text("\(library.stats.totalScrobbles)")
                    .font(.title2.bold())
                    .foregroundStyle(theme.accent)
                Text("Scrobbles")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Divider().frame(height: 32)
            VStack(alignment: .leading, spacing: 2) {
                Text("\(library.stats.estimatedMinutes)m")
                    .font(.title2.bold())
                Text("Listening Time")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if let top = library.stats.topTracks.first {
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Top Track").font(.caption2).foregroundStyle(.secondary)
                    Text(top.title).font(.caption.weight(.semibold)).lineLimit(1)
                }
            }
        }
        .padding(16)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private func shelfSection(_ shelf: HomeShelfModel) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(shelf.title)
                .font(.title3.bold())
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 14) {
                    ForEach(shelf.items) { item in
                        Button {
                            UIHaptics.tap()
                            if let track = item.toPlayableTrack() {
                                let queue = shelf.items.compactMap { $0.toPlayableTrack() }
                                player.playTrack(track, queue: queue, sourceLabel: shelf.title)
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 8) {
                                AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                                    if let img = phase.image {
                                        img.resizable().aspectRatio(contentMode: .fill)
                                    } else {
                                        RoundedRectangle(cornerRadius: 16).fill(theme.surfaceElevated)
                                            .overlay(Image(systemName: "music.note").foregroundStyle(.secondary))
                                    }
                                }
                                .frame(width: 148, height: 148)
                                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))

                                Text(item.title)
                                    .font(.subheadline.weight(.semibold))
                                    .lineLimit(1)
                                    .foregroundStyle(.primary)
                                Text(item.subtitle)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                            .frame(width: 148, alignment: .leading)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }
}
