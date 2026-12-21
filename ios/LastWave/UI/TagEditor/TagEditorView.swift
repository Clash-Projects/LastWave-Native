import SwiftUI

public struct TagEditorView: View {
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss

    let initialFilePath: String
    let theme: ResolvedTheme

    @State private var tags: AudioTagData
    @State private var isLoading = true
    @State private var isSaving = false
    @State private var statusMessage: String?

    public init(initialFilePath: String, theme: ResolvedTheme) {
        self.initialFilePath = initialFilePath
        self.theme = theme
        _tags = State(initialValue: AudioTagData(filePath: initialFilePath))
    }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        Form {
            Section {
                let kind = AudioTagWriter.detectContainer(at: URL(fileURLWithPath: initialFilePath))
                LabeledContent("File", value: URL(fileURLWithPath: initialFilePath).lastPathComponent)
                LabeledContent("Format") {
                    Text("\(kind)".uppercased())
                        .font(.caption.bold())
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(theme.accent.opacity(0.18), in: Capsule())
                        .foregroundStyle(accentFg)
                }
            } header: {
                Text("Container")
            } footer: {
                Text("Changes are written atomically to the local audio file and updated in your library.")
            }
            .listRowBackground(theme.surface)

            if isLoading {
                ProgressView("Reading embedded tags...")
                    .listRowBackground(theme.surface)
            } else {
                Section("Metadata") {
                    TextField("Title", text: $tags.title)
                    TextField("Artist", text: $tags.artist)
                    TextField("Album", text: $tags.album)
                    TextField("Genre", text: $tags.genre)
                    TextField("Date / Year", text: $tags.date)
                    TextField("Track Number", text: $tags.trackNumber)
                        .keyboardType(.numberPad)
                        .monospacedDigit()
                }
                .listRowBackground(theme.surface)

                Section("Embedded Lyrics / LRC") {
                    TextEditor(text: $tags.lyrics)
                        .font(.system(.caption, design: .monospaced))
                        .frame(minHeight: 160)
                }
                .listRowBackground(theme.surface)
            }
            if let statusMessage {
                Section {
                    Text(statusMessage)
                        .font(.caption)
                        .foregroundStyle(accentFg)
                }
                .listRowBackground(theme.surface)
            }
        }
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle("Tag Editor")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button(isSaving ? "Saving..." : "Save") {
                    Task {
                        isSaving = true
                        let ok = await library.saveEditedTags(tags)
                        isSaving = false
                        statusMessage = ok ? "Saved atomically." : "Could not write tags for this container."
                        if ok { UIHaptics.success(); player.showToast("Tags saved"); dismiss() } else { UIHaptics.error() }
                    }
                }
                .disabled(isSaving || isLoading)
            }
        }
        .task {
            tags = await AudioTagWriter.readTags(from: URL(fileURLWithPath: initialFilePath))
            isLoading = false
        }
    }
}
