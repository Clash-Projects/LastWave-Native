import SwiftUI
import UIKit

public struct JamView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.dismiss) private var dismiss

    let theme: ResolvedTheme
    @State private var roomName = "Late Night Session"
    @State private var joinCode = ""
    @State private var chatDraft = ""
    @State private var selectedMode: JamRoomMode = .collaborative
    @State private var activeRooms: [JamRoomSummary] = []

    public var body: some View {
        Group {
            if player.jamState.isInRoom {
                inRoomView
            } else {
                lobbyView
            }
        }
        .background(theme.background)
        .navigationTitle("Listen Together")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
        }
        .task { activeRooms = await player.fetchJamRooms() }
    }

    private var lobbyView: some View {
        let accentFg = theme.accentOnSurface
        return Form {
            Section("Your Profile") {
                TextField("Display Name", text: Bindable(settings).jamDisplayName)
            }
            .listRowBackground(theme.surface)

            Section("24/7 Stations") {
                ForEach(JamStation.all) { station in
                    Button {
                        UIHaptics.heavyBeat()
                        player.joinJamRoom(codeOrURL: station.code, name: settings.jamDisplayName)
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(station.title).font(.headline).foregroundStyle(.primary)
                                Text(station.blurb).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "dot.radiowaves.left.and.right")
                                .foregroundStyle(accentFg)
                        }
                        .frame(minHeight: 44)
                    }
                }
            }
            .listRowBackground(theme.surface)

            Section("Join Room") {
                TextField("Room code or invite URL", text: $joinCode)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.characters)
                Button("Join Room") {
                    UIHaptics.success()
                    player.joinJamRoom(codeOrURL: joinCode, name: settings.jamDisplayName)
                }
                .foregroundStyle(accentFg)
                .disabled(joinCode.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .listRowBackground(theme.surface)

            Section("Create Room") {
                TextField("Room Name", text: $roomName)
                Picker("Mode", selection: $selectedMode) {
                    ForEach(JamRoomMode.allCases, id: \.self) { m in Text(m.label).tag(m) }
                }
                Button("Create & Host") {
                    UIHaptics.success()
                    player.createJamRoom(name: roomName, mode: selectedMode)
                }
                .foregroundStyle(accentFg)
            }
            .listRowBackground(theme.surface)

            if !activeRooms.isEmpty {
                Section("Active Rooms") {
                    ForEach(activeRooms) { room in
                        Button {
                            UIHaptics.tap()
                            player.joinJamRoom(codeOrURL: room.code, name: settings.jamDisplayName)
                        } label: {
                            HStack {
                                Text(room.name).foregroundStyle(.primary)
                                Spacer()
                                Text("\(room.participants) listening")
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            .frame(minHeight: 44)
                        }
                    }
                }
                .listRowBackground(theme.surface)
            }
        }
        .scrollContentBackground(.hidden)
    }

    private var inRoomView: some View {
        let accentFg = theme.accentOnSurface
        return VStack(spacing: 12) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(player.jamState.roomName.isEmpty ? player.jamState.roomCode : player.jamState.roomName)
                        .font(.headline)
                        .lineLimit(1)
                    HStack(spacing: 8) {
                        Button {
                            UIPasteboard.general.string = player.jamState.roomCode
                            UIHaptics.success()
                            player.showToast("Copied room code \(player.jamState.roomCode)")
                        } label: {
                            Label(player.jamState.roomCode, systemImage: "doc.on.doc")
                                .font(.caption2.bold().monospaced())
                                .foregroundStyle(accentFg)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Copy room code \(player.jamState.roomCode)")

                        Text("· \(player.jamState.participants.count) listeners")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if player.jamState.isHost {
                    Button(player.jamState.roomMode.label) { UIHaptics.selection(); player.toggleJamRoomMode() }
                        .font(.caption.bold())
                        .padding(.horizontal, 12)
                        .frame(minHeight: 36)
                        .background(theme.accent.opacity(0.20), in: Capsule())
                        .foregroundStyle(accentFg)
                }
                Button("Leave", role: .destructive) { UIHaptics.warning(); player.leaveJamRoom() }
                    .font(.caption.bold())
                    .frame(minHeight: 36)
            }
            .padding(14)
            .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
            .padding(.horizontal, 16)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(player.jamState.participants) { p in
                        HStack(spacing: 4) {
                            if p.isHost { Image(systemName: "crown.fill").foregroundStyle(accentFg).font(.caption2) }
                            Text(p.name).font(.caption.weight(.medium))
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(theme.surfaceElevated, in: Capsule())
                        .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.6))
                    }
                }
                .padding(.horizontal, 16)
            }

            List(player.jamState.messages) { msg in
                VStack(alignment: .leading, spacing: 3) {
                    Text(msg.userName)
                        .font(.caption.bold())
                        .foregroundStyle(msg.isHost ? accentFg : .secondary)
                    Text(msg.text)
                        .font(.subheadline)
                        .foregroundStyle(.primary)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    msg.isHost ? theme.accent.opacity(0.10) : theme.surface,
                    in: RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous)
                        .strokeBorder(msg.isHost ? accentFg.opacity(0.24) : theme.hairlineBorder, lineWidth: 0.6)
                )
                .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                .listRowSeparator(.hidden)
                .listRowBackground(Color.clear)
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)

            HStack(spacing: 8) {
                TextField("Say something...", text: $chatDraft)
                    .textFieldStyle(.roundedBorder)
                Button {
                    UIHaptics.tap()
                    player.sendJamChat(chatDraft)
                    chatDraft = ""
                } label: {
                    Image(systemName: "paperplane.fill")
                        .foregroundStyle(theme.accent.contrastingForeground)
                        .frame(width: 44, height: 44)
                        .background(theme.accent, in: Circle())
                }
                .pressScaleFeedback(scale: 0.90)
                .disabled(chatDraft.trimmingCharacters(in: .whitespaces).isEmpty)
                .accessibilityLabel("Send message")
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 12)
        }
    }
}
