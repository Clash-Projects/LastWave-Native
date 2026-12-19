package com.lastwave.app.data.download

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class AudioTagWriterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var writer: AudioTagWriter
    private lateinit var okHttpClient: OkHttpClient

    @Before
    fun setUp() {
        okHttpClient = OkHttpClient()
        writer = AudioTagWriter(okHttpClient)
    }

    @Test
    fun buildId3v2Tag_containsExpectedFramesAndUTF16Encoding() {
        val sampleArtwork = byteArrayOf(
            0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
            0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
            0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x0D.toByte(),
            'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x10.toByte(),
            0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x10.toByte(),
            0x08.toByte(), 0x06.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(),
        )

        val id3Bytes = writer.buildId3v2Tag(
            title = "Bohemian Rhapsody",
            artist = "Queen",
            album = "A Night at the Opera",
            artworkBytes = sampleArtwork,
            lyrics = "[00:01.00]Is this the real life?",
            year = "1975",
            genre = "Rock",
            trackNumber = 11,
            date = "1975-10-31",
        )

        assertThat(id3Bytes.size).isGreaterThan(10)
        // Check ID3 header
        assertThat(id3Bytes[0]).isEqualTo('I'.code.toByte())
        assertThat(id3Bytes[1]).isEqualTo('D'.code.toByte())
        assertThat(id3Bytes[2]).isEqualTo('3'.code.toByte())
        assertThat(id3Bytes[3]).isEqualTo(0x03.toByte()) // version 2.3

        val str = String(id3Bytes, StandardCharsets.ISO_8859_1)
        assertThat(str).contains("TIT2")
        assertThat(str).contains("TPE1")
        assertThat(str).contains("TALB")
        assertThat(str).contains("TYER")
        assertThat(str).contains("TDAT")
        assertThat(str).contains("TCON")
        assertThat(str).contains("TRCK")
        assertThat(str).contains("USLT")
        assertThat(str).contains("APIC")
        // Frame bodies are UTF-16LE with BOM in ID3v2.3.
        assertThat(containsBytes(id3Bytes, utf16WithBom("1975"))).isTrue()
        assertThat(containsBytes(id3Bytes, utf16WithBom("3110"))).isTrue()
        assertThat(containsBytes(id3Bytes, utf16WithBom("Rock"))).isTrue()
        assertThat(containsBytes(id3Bytes, utf16WithBom("11"))).isTrue()
    }

    @Test
    fun buildId3v2Tag_withoutFullDate_writesYearAndOmitsInvalidFields() {
        val id3Bytes = writer.buildId3v2Tag(
            title = "Song",
            artist = "Artist",
            album = null,
            artworkBytes = null,
            year = "2016",
            trackNumber = 0,
            genre = "   ",
        )

        val str = String(id3Bytes, StandardCharsets.ISO_8859_1)
        assertThat(str).contains("TYER")
        assertThat(containsBytes(id3Bytes, utf16WithBom("2016"))).isTrue()
        assertThat(str).doesNotContain("TDAT")
        assertThat(str).doesNotContain("TCON")
        assertThat(str).doesNotContain("TRCK")
    }

    @Test
    fun embedMetadata_intoFlac_preservesStreamInfoAndAddsVorbisComments() {
        val flacFile = tempFolder.newFile("test.flac")
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(StandardCharsets.US_ASCII))
        // STREAMINFO block (type 0, last block: 0x80 or 0, size 34)
        out.write(0x80) // isLast = true, type = 0
        out.write(0x00)
        out.write(0x00)
        out.write(34)
        out.write(ByteArray(34)) // 34 zero bytes for streaminfo
        // Fake audio frame bytes
        out.write(byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0x00.toByte(), 0x00.toByte(), 0x01.toByte(), 0x02.toByte(), 0x03.toByte()))
        flacFile.writeBytes(out.toByteArray())

        val success = writer.embedMetadata(
            audioFile = flacFile,
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy",
            artworkUrl = null,
            lyrics = "I'm tryna put you in the worst mood",
            year = "2016",
            genre = "R&B/Soul",
            trackNumber = 2,
            date = "2016-11-25",
        )

        assertThat(success).isTrue()
        val taggedBytes = flacFile.readBytes()
        val taggedStr = String(taggedBytes, StandardCharsets.UTF_8)
        assertThat(taggedBytes.size).isGreaterThan(40)
        assertThat(String(taggedBytes.copyOfRange(0, 4), StandardCharsets.US_ASCII)).isEqualTo("fLaC")
        assertThat(taggedStr).contains("TITLE=Starboy")
        assertThat(taggedStr).contains("ARTIST=The Weeknd")
        assertThat(taggedStr).contains("ALBUM=Starboy")
        assertThat(taggedStr).contains("DATE=2016-11-25")
        assertThat(taggedStr).contains("YEAR=2016")
        assertThat(taggedStr).contains("GENRE=R&B/Soul")
        assertThat(taggedStr).contains("TRACKNUMBER=2")
    }

    @Test
    fun embedMetadata_intoMp4_replacesExistingUdtaAndAddsItunesAtoms() {
        val mp4File = tempFolder.newFile("test.m4a")
        val out = ByteArrayOutputStream()

        // 1. ftyp box
        val ftypBody = "M4A \u0000\u0000\u0002\u0000isomiso2".toByteArray(StandardCharsets.ISO_8859_1)
        val ftypSize = 8 + ftypBody.size
        out.write(ftypSize ushr 24 and 0xFF)
        out.write(ftypSize ushr 16 and 0xFF)
        out.write(ftypSize ushr 8 and 0xFF)
        out.write(ftypSize and 0xFF)
        out.write("ftyp".toByteArray(StandardCharsets.US_ASCII))
        out.write(ftypBody)

        // 2. moov box with a dummy old udta box
        val oldUdtaBody = "old_encoder_info".toByteArray(StandardCharsets.ISO_8859_1)
        val oldUdtaSize = 8 + oldUdtaBody.size
        val oldUdtaBox = ByteArrayOutputStream().apply {
            write(oldUdtaSize ushr 24 and 0xFF)
            write(oldUdtaSize ushr 16 and 0xFF)
            write(oldUdtaSize ushr 8 and 0xFF)
            write(oldUdtaSize and 0xFF)
            write("udta".toByteArray(StandardCharsets.US_ASCII))
            write(oldUdtaBody)
        }.toByteArray()

        val mvhdBody = ByteArray(32)
        val mvhdSize = 8 + mvhdBody.size
        val mvhdBox = ByteArrayOutputStream().apply {
            write(mvhdSize ushr 24 and 0xFF)
            write(mvhdSize ushr 16 and 0xFF)
            write(mvhdSize ushr 8 and 0xFF)
            write(mvhdSize and 0xFF)
            write("mvhd".toByteArray(StandardCharsets.US_ASCII))
            write(mvhdBody)
        }.toByteArray()

        val moovBodyBytes = ByteArrayOutputStream().apply {
            write(mvhdBox)
            write(oldUdtaBox)
        }.toByteArray()

        val moovSize = 8 + moovBodyBytes.size
        out.write(moovSize ushr 24 and 0xFF)
        out.write(moovSize ushr 16 and 0xFF)
        out.write(moovSize ushr 8 and 0xFF)
        out.write(moovSize and 0xFF)
        out.write("moov".toByteArray(StandardCharsets.US_ASCII))
        out.write(moovBodyBytes)

        // 3. mdat box
        val mdatBody = byteArrayOf(0x01.toByte(), 0x02.toByte(), 0x03.toByte(), 0x04.toByte(), 0x05.toByte(), 0x06.toByte(), 0x07.toByte(), 0x08.toByte())
        val mdatSize = 8 + mdatBody.size
        out.write(mdatSize ushr 24 and 0xFF)
        out.write(mdatSize ushr 16 and 0xFF)
        out.write(mdatSize ushr 8 and 0xFF)
        out.write(mdatSize and 0xFF)
        out.write("mdat".toByteArray(StandardCharsets.US_ASCII))
        out.write(mdatBody)

        mp4File.writeBytes(out.toByteArray())

        val success = writer.embedMetadata(
            audioFile = mp4File,
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            artworkUrl = null,
            lyrics = "I said, ooh, I'm blinded by the lights",
            year = "2020",
            genre = "Pop",
            trackNumber = 7,
            date = "2020-03-20",
        )

        assertThat(success).isTrue()
        val taggedBytes = mp4File.readBytes()
        val taggedStr = String(taggedBytes, StandardCharsets.ISO_8859_1)

        // Verify old udta was replaced and new iTunes atoms exist
        assertThat(taggedStr).doesNotContain("old_encoder_info")
        assertThat(taggedStr).contains("\u00A9nam")
        assertThat(taggedStr).contains("\u00A9ART")
        assertThat(taggedStr).contains("\u00A9alb")
        assertThat(taggedStr).contains("\u00A9day")
        assertThat(taggedStr).contains("\u00A9gen")
        assertThat(taggedStr).contains("\u00A9lyr")
        assertThat(taggedStr).contains("ilst")
        assertThat(taggedStr).contains("2020-03-20")
        assertThat(taggedStr).contains("Pop")
        val trknIndex = taggedStr.indexOf("trkn")
        assertThat(trknIndex).isAtLeast(0)
        // After the atom name: data box size, "data", type, locale, then the 8-byte track payload.
        val payload = taggedBytes.copyOfRange(trknIndex + 20, trknIndex + 28)
        assertThat(payload).isEqualTo(byteArrayOf(0, 0, 0, 7, 0, 0, 0, 0))
    }

    @Test
    fun embedMetadata_intoWebm_writesGenreTrackNumberAndDateTags() {
        val webmFile = tempFolder.newFile("test.webm")
        // EBML header and an unknown-size Segment, which is how WebM streams are laid out.
        val ebmlHeader = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x80.toByte())
        val segment = byteArrayOf(0x18, 0x53, 0x80.toByte(), 0x67, 0x01) + ByteArray(7) { 0xFF.toByte() }
        webmFile.writeBytes(ebmlHeader + segment)

        val success = writer.embedMetadata(
            audioFile = webmFile,
            title = "Levitating",
            artist = "Dua Lipa",
            album = "Future Nostalgia",
            artworkUrl = null,
            lyrics = null,
            genre = "Pop",
            trackNumber = 4,
            date = "2020-03-27",
        )

        assertThat(success).isTrue()
        val taggedStr = String(webmFile.readBytes(), StandardCharsets.UTF_8)
        assertThat(taggedStr).contains("TITLE")
        assertThat(taggedStr).contains("Levitating")
        assertThat(taggedStr).contains("GENRE")
        assertThat(taggedStr).contains("Pop")
        assertThat(taggedStr).contains("PART_NUMBER")
        assertThat(taggedStr).contains("2020-03-27")
    }

    @Test
    fun embedMetadata_intoOggOpus_writesVorbisCommentTags() {
        val opusFile = tempFolder.newFile("test.opus")
        val opusHead = "OpusHead".toByteArray(StandardCharsets.US_ASCII) +
            byteArrayOf(0x01, 0x02, 0x00, 0x00, 0x80.toByte(), 0xBB.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00)
        val emptyOpusTags = "OpusTags".toByteArray(StandardCharsets.US_ASCII) +
            byteArrayOf(0, 0, 0, 0) + byteArrayOf(0, 0, 0, 0)
        val out = ByteArrayOutputStream()
        out.write(oggPage(headerType = 0x02, sequence = 0, packet = opusHead))
        out.write(oggPage(headerType = 0x00, sequence = 1, packet = emptyOpusTags))
        opusFile.writeBytes(out.toByteArray())

        val success = writer.embedMetadata(
            audioFile = opusFile,
            title = "As It Was",
            artist = "Harry Styles",
            album = "Harry's House",
            artworkUrl = null,
            lyrics = null,
            genre = "Pop",
            trackNumber = 1,
            date = "2022-04-01",
        )

        assertThat(success).isTrue()
        val taggedBytes = opusFile.readBytes()
        assertThat(String(taggedBytes.copyOfRange(0, 4), StandardCharsets.US_ASCII)).isEqualTo("OggS")
        val taggedStr = String(taggedBytes, StandardCharsets.UTF_8)
        assertThat(taggedStr).contains("OpusTags")
        assertThat(taggedStr).contains("TITLE=As It Was")
        assertThat(taggedStr).contains("DATE=2022-04-01")
        assertThat(taggedStr).contains("YEAR=2022")
        assertThat(taggedStr).contains("GENRE=Pop")
        assertThat(taggedStr).contains("TRACKNUMBER=1")
    }

    private fun oggPage(headerType: Int, sequence: Int, packet: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("OggS".toByteArray(StandardCharsets.US_ASCII))
        out.write(0) // stream structure version
        out.write(headerType)
        out.write(ByteArray(8)) // granule position
        out.write(byteArrayOf(1, 0, 0, 0)) // serial number
        out.write(byteArrayOf(sequence.toByte(), 0, 0, 0))
        out.write(ByteArray(4)) // CRC (not verified by the writer's page reader)
        out.write(1) // one lacing value
        out.write(packet.size)
        out.write(packet)
        return out.toByteArray()
    }

    private fun utf16WithBom(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xFE)
        text.forEach { ch ->
            out.write(ch.code and 0xFF)
            out.write((ch.code shr 8) and 0xFF)
        }
        return out.toByteArray()
    }

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        var start = 0
        while (start + needle.size <= haystack.size) {
            var matched = true
            for (index in needle.indices) {
                if (haystack[start + index] != needle[index]) {
                    matched = false
                    break
                }
            }
            if (matched) return true
            start++
        }
        return false
    }
}
