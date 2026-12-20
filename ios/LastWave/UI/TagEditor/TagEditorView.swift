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
        Form {
            Section("Container") {
                let kind = AudioTagWriter.detectContainer(at: URL(fileURLWithPath: initialFilePath))
                LabeledContent("File", value: URL(fileURLWithPath: initialFilePath).lastPathComponent)
                LabeledContent("Format", value: "\(kind)".uppercased())
            }
            if isLoading {
                ProgressView("Reading embedded tags...")
            } else {
                Section("Metadata") {
                    TextField("Title", text: $tags.title)
                    TextField("Artist", text: $tags.artist)
                    TextField("Album", text: $tags.album)
                    TextField("Genre", text: $tags.genre)
                    TextField("Date / Year", text: $tags.date)
                    TextField("Track Number", text: $tags.trackNumber)
                        .keyboardType(.numberPad)
                }
                Section("Embedded Lyrics / LRC") {
                    TextEditor(text: $tags.lyrics)
                        .font(.system(.caption, design: .monospaced))
                        .frame(minHeight: 160)
                }
            }
            if let statusMessage {
                Section { Text(statusMessage).font(.caption).foregroundStyle(theme.accent) }
            }
        }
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
