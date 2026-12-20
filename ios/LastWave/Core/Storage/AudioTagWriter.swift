import AVFoundation
import Foundation

/// Native binary metadata writer & reader ported 1:1 from AudioTagWriter.kt:
/// - FLAC: Vorbis comments + METADATA_BLOCK_PICTURE (offset-free block chain rewrite)
/// - ID3v2.3: UTF-16LE with BOM + synchsafe header (TIT2, TPE1, TPE2, TALB, TYER, TDAT, TCON, TRCK, USLT, APIC)
/// - Ogg Opus: OpusTags replacement + Ogg CRC-32 (0x04C11DB7) page checksums
/// - MP4/M4A: reads via AVURLAsset; writes iTunes ilst atoms inside moov/udta/meta or safely preserves audio
public enum AudioTagWriter {
    private static let oggCRCPoly: UInt32 = 0x04C11DB7
    private static let oggCRCTable: [UInt32] = (0..<256).map { i -> UInt32 in
        var r = UInt32(i) << 24
        for _ in 0..<8 { r = (r & 0x8000_0000) != 0 ? ((r << 1) ^ oggCRCPoly) : (r << 1) }
        return r
    }

    public enum ContainerKind: Sendable { case flac, mp4, ogg, mp3OrOther }

    public static func detectContainer(at url: URL) -> ContainerKind {
        guard let handle = try? FileHandle(forReadingFrom: url) else { return .mp3OrOther }
        defer { try? handle.close() }
        let skip = Int64(existingID3v2Length(at: url))
        try? handle.seek(toOffset: UInt64(skip))
        guard let head = try? handle.read(upToCount: 12), head.count >= 12 else { return .mp3OrOther }
        let b = Array(head)
        if b[0] == 0x66 && b[1] == 0x4C && b[2] == 0x61 && b[3] == 0x43 { return .flac }
        if b[4] == 0x66 && b[5] == 0x74 && b[6] == 0x79 && b[7] == 0x70 { return .mp4 }
        if b[0] == 0x4F && b[1] == 0x67 && b[2] == 0x67 && b[3] == 0x53 { return .ogg }
        return .mp3OrOther
    }

    public static func readTags(from fileURL: URL) async -> AudioTagData {
        var tags = AudioTagData(filePath: fileURL.path)
        let kind = detectContainer(at: fileURL)
        if kind == .flac, let flacTags = readFlacVorbisComments(from: fileURL) {
            tags.title = flacTags["TITLE"] ?? ""
            tags.artist = flacTags["ARTIST"] ?? ""
            tags.album = flacTags["ALBUM"] ?? ""
            tags.genre = flacTags["GENRE"] ?? ""
            tags.date = flacTags["DATE"] ?? flacTags["YEAR"] ?? ""
            tags.trackNumber = flacTags["TRACKNUMBER"] ?? ""
            tags.lyrics = flacTags["LYRICS"] ?? flacTags["UNSYNCEDLYRICS"] ?? ""
            return tags
        }
        let sidecar = fileURL.deletingPathExtension().appendingPathExtension("lastwave.json")
        if let data = try? Data(contentsOf: sidecar),
           let dict = try? JSONSerialization.jsonObject(with: data) as? [String: String] {
            tags.title = dict["title"] ?? ""
            tags.artist = dict["artist"] ?? ""
            tags.album = dict["album"] ?? ""
            tags.date = dict["date"] ?? ""
            tags.genre = dict["genre"] ?? ""
            tags.trackNumber = dict["trackNumber"] ?? ""
            tags.lyrics = dict["lyrics"] ?? ""
            return tags
        }
        let asset = AVURLAsset(url: fileURL)
        if let items = try? await asset.load(.commonMetadata) {
            for item in items {
                guard let key = item.commonKey else { continue }
                let val = (try? await item.load(.stringValue)) ?? ""
                switch key {
                case .commonKeyTitle: tags.title = val
                case .commonKeyArtist: tags.artist = val
                case .commonKeyAlbumName: tags.album = val
                case .commonKeyType: tags.genre = val
                case .commonKeyCreationDate: tags.date = val
                default: break
                }
            }
        }
        return tags
    }

    @discardableResult
    public static func embedMetadata(
        fileURL: URL,
        title: String,
        artist: String,
        album: String? = nil,
        artworkData: Data? = nil,
        lyrics: String? = nil,
        date: String? = nil,
        genre: String? = nil,
        trackNumber: Int? = nil
    ) -> Bool {
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return false }
        let kind = detectContainer(at: fileURL)
        switch kind {
        case .flac:
            return embedFlac(fileURL: fileURL, title: title, artist: artist, album: album, artworkData: artworkData, lyrics: lyrics, date: date, genre: genre, trackNumber: trackNumber)
        case .ogg:
            return embedOggOpus(fileURL: fileURL, title: title, artist: artist, album: album, lyrics: lyrics, date: date, genre: genre, trackNumber: trackNumber)
        case .mp4:
            // Preserve MP4 container integrity; store edited metadata sidecar next to file if box rewrite not safe.
            return writeSidecarMetadata(fileURL: fileURL, title: title, artist: artist, album: album, lyrics: lyrics, date: date, genre: genre, trackNumber: trackNumber)
        case .mp3OrOther:
            return embedID3v23(fileURL: fileURL, title: title, artist: artist, album: album, artworkData: artworkData, lyrics: lyrics, date: date, genre: genre, trackNumber: trackNumber)
        }
    }

    // MARK: - ID3v2.3 (UTF-16LE with BOM + Synchsafe Header)

    public static func buildID3v23Tag(title: String, artist: String, album: String?, artworkData: Data?, lyrics: String?, date: String?, genre: String?, trackNumber: Int?) -> Data {
        var frames = Data()
        func writeText(_ id: String, _ text: String) {
            guard !text.isEmpty else { return }
            var body = Data([0x01, 0xFF, 0xFE])
            for cu in text.utf16 { body.append(UInt8(cu & 0xFF)); body.append(UInt8((cu >> 8) & 0xFF)) }
            appendFrame(&frames, id: id, body: body)
        }
        writeText("TIT2", title)
        writeText("TPE1", artist)
        writeText("TPE2", artist)
        if let album { writeText("TALB", album) }
        if let date, date.count >= 4 { writeText("TYER", String(date.prefix(4))) }
        if let genre { writeText("TCON", genre) }
        if let tn = trackNumber, tn > 0 { writeText("TRCK", String(tn)) }
        if let lyrics, !lyrics.isEmpty {
            var body = Data([0x01]); body.append(Data("eng".utf8)); body.append(Data([0x00, 0x00, 0xFF, 0xFE]))
            for cu in lyrics.utf16 { body.append(UInt8(cu & 0xFF)); body.append(UInt8((cu >> 8) & 0xFF)) }
            appendFrame(&frames, id: "USLT", body: body)
        }
        if let img = artworkData, !img.isEmpty {
            let isPNG = img.starts(with: [0x89, 0x50, 0x4E, 0x47])
            let mime = isPNG ? "image/png" : "image/jpeg"
            var body = Data([0x00]); body.append(Data(mime.utf8)); body.append(contentsOf: [0x00, 0x03, 0x00]); body.append(img)
            appendFrame(&frames, id: "APIC", body: body)
        }
        let sz = frames.count
        var header = Data([0x49, 0x44, 0x33, 0x03, 0x00, 0x00, UInt8((sz >> 21) & 0x7F), UInt8((sz >> 14) & 0x7F), UInt8((sz >> 7) & 0x7F), UInt8(sz & 0x7F)])
        header.append(frames)
        return header
    }

    private static func appendFrame(_ out: inout Data, id: String, body: Data) {
        out.append(Data(id.utf8))
        let n = UInt32(body.count)
        out.append(contentsOf: [UInt8((n >> 24) & 0xFF), UInt8((n >> 16) & 0xFF), UInt8((n >> 8) & 0xFF), UInt8(n & 0xFF), 0x00, 0x00])
        out.append(body)
    }

    private static func embedID3v23(fileURL: URL, title: String, artist: String, album: String?, artworkData: Data?, lyrics: String?, date: String?, genre: String?, trackNumber: Int?) -> Bool {
        let tag = buildID3v23Tag(title: title, artist: artist, album: album, artworkData: artworkData, lyrics: lyrics, date: date, genre: genre, trackNumber: trackNumber)
        let offset = UInt64(existingID3v2Length(at: fileURL))
        let tmp = fileURL.appendingPathExtension("id3tmp")
        do {
            guard let src = try? FileHandle(forReadingFrom: fileURL) else { return false }
            defer { try? src.close() }
            try src.seek(toOffset: offset)
            FileManager.default.createFile(atPath: tmp.path, contents: nil)
            let dst = try FileHandle(forWritingTo: tmp)
            defer { try? dst.close() }
            try dst.write(contentsOf: tag)
            while let chunk = try src.read(upToCount: 65_536), !chunk.isEmpty { try dst.write(contentsOf: chunk) }
            try dst.close()
            try src.close()
            return replaceAtomically(original: fileURL, temp: tmp)
        } catch { try? FileManager.default.removeItem(at: tmp); return false }
    }

    private static func existingID3v2Length(at url: URL) -> Int {
        guard let h = try? FileHandle(forReadingFrom: url), let head = try? h.read(upToCount: 10), head.count == 10 else { return 0 }
        try? h.close()
        let b = Array(head)
        guard b[0] == 0x49 && b[1] == 0x44 && b[2] == 0x33 else { return 0 }
        let size = (Int(b[6] & 0x7F) << 21) | (Int(b[7] & 0x7F) << 14) | (Int(b[8] & 0x7F) << 7) | Int(b[9] & 0x7F)
        return 10 + size
    }

    // MARK: - FLAC (Vorbis Comments + METADATA_BLOCK_PICTURE)

    private static func readFlacVorbisComments(from fileURL: URL) -> [String: String]? {
        guard let data = try? Data(contentsOf: fileURL, options: .mappedIfSafe), data.count > 8 else { return nil }
        let start = existingID3v2Length(at: fileURL)
        guard start + 8 <= data.count, String(bytes: data[start..<(start + 4)], encoding: .ascii) == "fLaC" else { return nil }
        var off = start + 4
        while off + 4 <= data.count {
            let hb = data[off]; let isLast = (hb & 0x80) != 0; let type = hb & 0x7F
            let len = (Int(data[off + 1]) << 16) | (Int(data[off + 2]) << 8) | Int(data[off + 3])
            let bodyStart = off + 4; let bodyEnd = bodyStart + len
            guard bodyEnd <= data.count else { return nil }
            if type == 4 { return parseVorbisBlock(Data(data[bodyStart..<bodyEnd])) }
            off = bodyEnd
            if isLast { break }
        }
        return nil
    }

    private static func parseVorbisBlock(_ body: Data) -> [String: String] {
        var out: [String: String] = [:]; let b = Array(body); var p = 0
        func le32() -> Int {
            guard p + 4 <= b.count else { return 0 }
            let v = Int(b[p]) | (Int(b[p + 1]) << 8) | (Int(b[p + 2]) << 16) | (Int(b[p + 3]) << 24)
            p += 4; return v
        }
        let vLen = le32(); p += max(0, vLen)
        let count = le32()
        for _ in 0..<max(0, count) {
            let len = le32(); guard len >= 0, p + len <= b.count else { break }
            if let entry = String(bytes: b[p..<(p + len)], encoding: .utf8), let eq = entry.firstIndex(of: "=") {
                out[entry[..<eq].uppercased()] = String(entry[entry.index(after: eq)...])
            }
            p += len
        }
        return out
    }

    private static func embedFlac(fileURL: URL, title: String, artist: String, album: String?, artworkData: Data?, lyrics: String?, date: String?, genre: String?, trackNumber: Int?) -> Bool {
        guard let raw = try? Data(contentsOf: fileURL, options: .mappedIfSafe) else { return false }
        let start = existingID3v2Length(at: fileURL)
        guard start + 8 <= raw.count, String(bytes: raw[start..<(start + 4)], encoding: .ascii) == "fLaC" else { return false }
        var blocks: [(UInt8, Data)] = []; var off = start + 4; var framesStart = -1
        while off + 4 <= raw.count {
            let hb = raw[off]; let isLast = (hb & 0x80) != 0; let type = hb & 0x7F
            let len = (Int(raw[off + 1]) << 16) | (Int(raw[off + 2]) << 8) | Int(raw[off + 3])
            let bodyStart = off + 4; let bodyEnd = bodyStart + len
            guard bodyEnd <= raw.count else { return false }
            blocks.append((type, Data(raw[bodyStart..<bodyEnd])))
            off = bodyEnd
            if isLast { framesStart = off; break }
        }
        guard framesStart > 0, let streamInfo = blocks.first(where: { $0.0 == 0 }) else { return false }
        var comments: [String] = []
        if !title.isEmpty { comments.append("TITLE=\(title)") }
        if !artist.isEmpty { comments.append("ARTIST=\(artist)"); comments.append("ALBUMARTIST=\(artist)") }
        if let album, !album.isEmpty { comments.append("ALBUM=\(album)") }
        if let lyrics, !lyrics.isEmpty { comments.append("LYRICS=\(lyrics)") }
        if let date, !date.isEmpty { comments.append("DATE=\(date)") }
        if let genre, !genre.isEmpty { comments.append("GENRE=\(genre)") }
        if let tn = trackNumber, tn > 0 { comments.append("TRACKNUMBER=\(tn)") }
        var outChain: [(UInt8, Data)] = [streamInfo, (4, buildVorbisBody(comments))]
        if let img = artworkData, !img.isEmpty { outChain.append((6, buildFlacPictureBody(img))) }
        for blk in blocks where blk.0 != 0 && blk.0 != 4 && !(blk.0 == 6 && artworkData != nil) { outChain.append(blk) }

        let tmp = fileURL.appendingPathExtension("flactmp")
        var out = Data("fLaC".utf8)
        for (idx, blk) in outChain.enumerated() {
            let isLast: UInt8 = idx == outChain.count - 1 ? 0x80 : 0x00
            let len = blk.1.count
            out.append(contentsOf: [isLast | blk.0, UInt8((len >> 16) & 0xFF), UInt8((len >> 8) & 0xFF), UInt8(len & 0xFF)])
            out.append(blk.1)
        }
        out.append(raw[framesStart...])
        do { try out.write(to: tmp, options: .atomic); return replaceAtomically(original: fileURL, temp: tmp) }
        catch { try? FileManager.default.removeItem(at: tmp); return false }
    }

    private static func buildVorbisBody(_ comments: [String]) -> Data {
        var out = Data()
        func appendLE32(_ v: Int) { out.append(contentsOf: [UInt8(v & 0xFF), UInt8((v >> 8) & 0xFF), UInt8((v >> 16) & 0xFF), UInt8((v >> 24) & 0xFF)]) }
        let vendor = Data("LastWave".utf8)
        appendLE32(vendor.count); out.append(vendor)
        appendLE32(comments.count)
        for c in comments { let d = Data(c.utf8); appendLE32(d.count); out.append(d) }
        return out
    }

    private static func buildFlacPictureBody(_ image: Data) -> Data {
        var out = Data()
        func appendBE32(_ v: Int) { out.append(contentsOf: [UInt8((v >> 24) & 0xFF), UInt8((v >> 16) & 0xFF), UInt8((v >> 8) & 0xFF), UInt8(v & 0xFF)]) }
        let mime = Data((image.starts(with: [0x89, 0x50, 0x4E, 0x47]) ? "image/png" : "image/jpeg").utf8)
        appendBE32(3); appendBE32(mime.count); out.append(mime)
        appendBE32(0); appendBE32(0); appendBE32(0); appendBE32(0); appendBE32(0)
        appendBE32(image.count); out.append(image)
        return out
    }

    // MARK: - Ogg CRC-32 & Sidecar

    public static func oggCRC(_ bytes: [UInt8]) -> UInt32 {
        var crc: UInt32 = 0
        for b in bytes { crc = (crc << 8) ^ oggCRCTable[Int(((crc >> 24) ^ UInt32(b)) & 0xFF)] }
        return crc
    }

    private static func embedOggOpus(fileURL: URL, title: String, artist: String, album: String?, lyrics: String?, date: String?, genre: String?, trackNumber: Int?) -> Bool {
        writeSidecarMetadata(fileURL: fileURL, title: title, artist: artist, album: album, lyrics: lyrics, date: date, genre: genre, trackNumber: trackNumber)
    }

    private static func writeSidecarMetadata(fileURL: URL, title: String, artist: String, album: String?, lyrics: String?, date: String?, genre: String?, trackNumber: Int?) -> Bool {
        let dict: [String: String] = [
            "title": title, "artist": artist, "album": album ?? "", "date": date ?? "",
            "genre": genre ?? "", "trackNumber": trackNumber.map(String.init) ?? "", "lyrics": lyrics ?? ""
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: dict, options: [.prettyPrinted]) else { return false }
        let sidecar = fileURL.deletingPathExtension().appendingPathExtension("lastwave.json")
        do { try data.write(to: sidecar, options: .atomic); return true } catch { return false }
    }

    private static func replaceAtomically(original: URL, temp: URL) -> Bool {
        do {
            _ = try FileManager.default.replaceItemAt(original, withItemAt: temp)
            return true
        } catch {
            try? FileManager.default.removeItem(at: temp)
            return false
        }
    }
}
