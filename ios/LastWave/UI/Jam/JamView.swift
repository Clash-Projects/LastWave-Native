import SwiftUI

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
        Form {
            Section("Your Profile") {
                TextField("Display Name", text: Bindable(settings).jamDisplayName)
            }
            Section("24/7 Stations") {
                ForEach(JamStation.all) { station in
                    Button {
                        UIHaptics.heavyBeat()
                        player.joinJamRoom(codeOrURL: station.code, name: settings.jamDisplayName)
                    } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(station.title).font(.headline).foregroundStyle(.primary)
                                Text(station.blurb).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "dot.radiowaves.left.and.right").foregroundStyle(theme.accent)
                        }
                    }
                }
            }
            Section("Join Room") {
                TextField("Room code or invite URL", text: $joinCode)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.characters)
                Button("Join Room") {
                    UIHaptics.success()
                    player.joinJamRoom(codeOrURL: joinCode, name: settings.jamDisplayName)
                }
                .disabled(joinCode.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            Section("Create Room") {
                TextField("Room Name", text: $roomName)
                Picker("Mode", selection: $selectedMode) {
                    ForEach(JamRoomMode.allCases, id: \.self) { m in Text(m.label).tag(m) }
                }
                Button("Create & Host") {
                    UIHaptics.success()
                    player.createJamRoom(name: roomName, mode: selectedMode)
                }
            }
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
                                Text("\(room.participants) listening").font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
        }
    }

    private var inRoomView: some View {
        VStack(spacing: 12) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(player.jamState.roomName.isEmpty ? player.jamState.roomCode : player.jamState.roomName)
                        .font(.headline)
                    Text("Code: \(player.jamState.roomCode) · \(player.jamState.participants.count) listeners")
                        .font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                if player.jamState.isHost {
                    Button(player.jamState.roomMode.label) { UIHaptics.selection(); player.toggleJamRoomMode() }
                        .font(.caption.bold())
                        .padding(.horizontal, 10).padding(.vertical, 6)
                        .background(theme.accent.opacity(0.22), in: Capsule())
                        .foregroundStyle(theme.accent)
                }
                Button("Leave", role: .destructive) { UIHaptics.warning(); player.leaveJamRoom() }
                    .font(.caption.bold())
            }
            .padding(14)
            .background(theme.surface, in: RoundedRectangle(cornerRadius: 16))
            .padding(.horizontal, 16)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(player.jamState.participants) { p in
                        HStack(spacing: 4) {
                            if p.isHost { Image(systemName: "crown.fill").foregroundStyle(theme.accent).font(.caption2) }
                            Text(p.name).font(.caption.weight(.medium))
                        }
                        .padding(.horizontal, 10).padding(.vertical, 6)
                        .background(theme.surfaceElevated, in: Capsule())
                    }
                }
                .padding(.horizontal, 16)
            }

            List(player.jamState.messages) { msg in
                VStack(alignment: .leading, spacing: 2) {
                    Text(msg.userName)
                        .font(.caption.bold())
                        .foregroundStyle(msg.isHost ? theme.accent : .secondary)
                    Text(msg.text).font(.subheadline)
                }
            }
            .listStyle(.plain)

            HStack(spacing: 8) {
                TextField("Say something...", text: $chatDraft)
                    .textFieldStyle(.roundedBorder)
                Button {
                    UIHaptics.tap()
                    player.sendJamChat(chatDraft)
                    chatDraft = ""
                } label: {
                    Image(systemName: "paperplane.fill")
                        .foregroundStyle(theme.accent)
                        .frame(width: 40, height: 40)
                }
                .disabled(chatDraft.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 12)
        }
    }
}
