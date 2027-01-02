package com.lastwave.app.data.history

import kotlinx.coroutines.CancellationException
import android.util.JsonReader
import android.util.JsonToken
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackReader
import java.io.Reader
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.CodingErrorAction
import java.time.DateTimeException
import java.time.OffsetDateTime
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.coroutines.CoroutineContext

internal data class TakeoutImportProgress(
    val processed: Int = 0,
    val imported: Int = 0,
    val duplicates: Int = 0,
    val invalid: Int = 0,
    val ignored: Int = 0,
)

internal suspend fun importTakeoutHistory(
    input: InputStream,
    save: suspend (List<ListeningHistoryEntity>) -> Int,
    onProgress: (TakeoutImportProgress) -> Unit = {},
): TakeoutImportProgress = TakeoutHistoryReader().read(input, save, onProgress)

internal data class TakeoutHistoryLimits(
    val maxDecompressedBytes: Long = 512L * 1024 * 1024,
    val maxArchiveBytes: Long = 512L * 1024 * 1024,
    val maxRecordChars: Int = 1024 * 1024,
    val maxStringChars: Int = 64 * 1024,
    val maxDepth: Int = 64,
    val maxRecords: Int = 1_000_000,
    val maxZipEntries: Int = 10_000,
)

internal class TakeoutHistoryReader(private val limits: TakeoutHistoryLimits = TakeoutHistoryLimits()) {
    suspend fun read(
        input: InputStream,
        save: suspend (List<ListeningHistoryEntity>) -> Int,
        onProgress: (TakeoutImportProgress) -> Unit = {},
    ): TakeoutImportProgress {
        val context = currentCoroutineContext()
        var progress = TakeoutImportProgress()
        val batch = ArrayList<ListeningHistoryEntity>(BATCH_SIZE)
        suspend fun flush() {
            if (batch.isEmpty()) return
            context.ensureActive()
            onProgress(progress)
            val rows = batch.toList()
            val inserted = save(rows)
            if (inserted !in 0..rows.size) throw IOException("Invalid history save count")
            progress = progress.copy(
                imported = progress.imported + inserted,
                duplicates = progress.duplicates + rows.size - inserted,
            )
            batch.clear()
            onProgress(progress)
            yield()
        }
        val budget = ByteBudget(limits.maxDecompressedBytes, context)
        suspend fun document(stream: InputStream) {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = PushbackReader(InputStreamReader(stream, decoder), 1)
            val first = text.read()
            if (first >= 0 && first != 0xFEFF) text.unread(first)
            val reader = JsonReader(BoundedJsonReader(text, limits, context))
            reader.isLenient = false
            jsonSyntax { reader.beginArray() }
            while (jsonSyntax { reader.hasNext() }) {
                context.ensureActive()
                if (progress.processed >= limits.maxRecords) throw IOException("Too many history records")
                val record = jsonSyntax { readRecord(reader) }
                progress = progress.copy(processed = progress.processed + 1)
                when {
                    record == null || record.header == null -> progress = progress.copy(invalid = progress.invalid + 1)
                    record.header != "YouTube Music" -> progress = progress.copy(ignored = progress.ignored + 1)
                    else -> {
                        val row = record.toEntity()
                        if (row == null) progress = progress.copy(invalid = progress.invalid + 1) else batch += row
                    }
                }
                if (batch.size == BATCH_SIZE) flush()
                if (progress.processed % BATCH_SIZE == 0) {
                    onProgress(progress)
                    yield()
                }
            }
            jsonSyntax {
                reader.endArray()
                if (reader.peek() != JsonToken.END_DOCUMENT) throw IOException("Trailing history JSON content")
            }
        }
        try {
            context.ensureActive()
            onProgress(progress)
            input.buffered().use { buffered ->
                buffered.mark(4)
                val prefix = ByteArray(4)
                var length = 0
                while (length < prefix.size) {
                    context.ensureActive()
                    val read = buffered.read(prefix, length, prefix.size - length)
                    if (read < 0) break
                    length += read
                }
                buffered.reset()
                if (length >= 2 && prefix[0] == 'P'.code.toByte() && prefix[1] == 'K'.code.toByte()) {
                    val tail = ZipTailInputStream(buffered, context, limits.maxArchiveBytes)
                    ZipInputStream(tail).use { zip ->
                        var entries = 0
                        var found = false
                        val bounded = budget.wrap(zip)
                        while (true) {
                            context.ensureActive()
                            val entry = zip.nextEntry ?: break
                            if (++entries > limits.maxZipEntries) throw IOException("Too many ZIP entries")
                            if (!entry.isDirectory && entry.name.substringAfterLast('/').substringAfterLast('\\') == "watch-history.json") {
                                found = true
                                document(bounded)
                            }
                            // closeEntry/nextEntry can otherwise inflate skipped data outside the budget.
                            drain(bounded)
                            zip.closeEntry()
                            yield()
                        }
                        // ZipInputStream ignores the central directory and accepts a missing ZIP footer.
                        drain(tail)
                        tail.validate(entries)
                        if (!found) throw IOException("ZIP contains no watch-history.json")
                    }
                } else {
                    document(budget.wrap(buffered))
                }
                flush()
            }
            context.ensureActive()
            return progress
        } finally {
            onProgress(progress)
        }
    }
}

private const val BATCH_SIZE = 250
private const val SOURCE = "google_takeout"
private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
private val YOUTUBE_HOSTS = setOf("youtube.com", "www.youtube.com", "music.youtube.com", "m.youtube.com")

private data class TakeoutRecord(
    var header: String? = null,
    var title: String? = null,
    var titleUrl: String? = null,
    var time: String? = null,
    var artist: String? = null,
) {
    fun toEntity(): ListeningHistoryEntity? {
        val cleanTitle = title?.removePrefix("Watched ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanArtist = artist.orEmpty().trim().removeSuffix(" - Topic").trim()
        val videoId = youtubeVideoId(titleUrl ?: return null) ?: return null
        val instant = try {
            OffsetDateTime.parse(time ?: return null).toInstant()
        } catch (_: DateTimeException) {
            return null
        }
        val millis = try {
            instant.toEpochMilli().takeIf { it > 0 } ?: return null
        } catch (_: ArithmeticException) {
            return null
        }
        val key = listeningTrackKey(cleanTitle, cleanArtist)
        return ListeningHistoryEntity(
            // Preserve sub-millisecond source precision without depending on the timestamp's offset spelling.
            eventId = listeningEventId(SOURCE, "", millis, "$videoId\u0000${instant.nano}"),
            trackKey = key,
            title = cleanTitle,
            artist = cleanArtist,
            listenedAtMillis = millis,
            source = SOURCE,
            sourceAccount = "",
            videoId = videoId,
        )
    }
}

private fun youtubeVideoId(value: String): String? = try {
    val uri = URI(value)
    if (uri.scheme?.lowercase(Locale.ROOT) !in setOf("https", "http") ||
        uri.host?.lowercase(Locale.ROOT) !in YOUTUBE_HOSTS || uri.userInfo != null ||
        uri.port !in setOf(-1, 80, 443) || uri.rawPath != "/watch"
    ) {
        null
    } else {
        val values = uri.rawQuery.orEmpty().split('&').mapNotNull { part ->
            val key = URLDecoder.decode(part.substringBefore('='), "UTF-8")
            if (key == "v") URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") else null
        }
        values.singleOrNull()?.takeIf { VIDEO_ID.matches(it) }
    }
} catch (_: IllegalArgumentException) {
    null
} catch (_: java.net.URISyntaxException) {
    null
}

private fun readRecord(reader: JsonReader): TakeoutRecord? {
    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
        reader.skipValue()
        return null
    }
    val record = TakeoutRecord()
    reader.beginObject()
    while (reader.hasNext()) {
        when (reader.nextName()) {
            "header" -> record.header = reader.optionalString()
            "title" -> record.title = reader.optionalString()
            "titleUrl" -> record.titleUrl = reader.optionalString()
            "time" -> record.time = reader.optionalString()
            "subtitles" -> {
                record.artist = null
                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                    reader.beginArray()
                    if (reader.hasNext()) {
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                if (reader.nextName() == "name") record.artist = reader.optionalString() else reader.skipValue()
                            }
                            reader.endObject()
                        } else reader.skipValue()
                    }
                    while (reader.hasNext()) reader.skipValue()
                    reader.endArray()
                } else reader.skipValue()
            }
            else -> reader.skipValue()
        }
    }
    reader.endObject()
    return record
}

private fun JsonReader.optionalString(): String? =
    if (peek() == JsonToken.STRING) nextString() else { skipValue(); null }

private inline fun <T> jsonSyntax(block: () -> T): T = try {
    block()
} catch (e: CancellationException) {
    // Cancellation is an IllegalStateException too, but the importer must see it.
    throw e
} catch (e: IllegalStateException) {
    throw IOException("Malformed history JSON", e)
}

private suspend fun drain(stream: InputStream) {
    val buffer = ByteArray(8192)
    while (true) {
        currentCoroutineContext().ensureActive()
        if (stream.read(buffer) < 0) return
        yield()
    }
}

private class ByteBudget(private val maximum: Long, private val context: CoroutineContext) {
    private var count = 0L
    fun wrap(stream: InputStream): InputStream = object : FilterInputStream(stream) {
        override fun read(): Int {
            context.ensureActive()
            return `in`.read().also { if (it >= 0) add(1) }
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            context.ensureActive()
            return `in`.read(buffer, offset, length).also { if (it > 0) add(it) }
        }
        private fun add(bytes: Int) {
            count += bytes
            if (count > maximum) throw IOException("History exceeds decompressed byte limit")
        }
    }
}

/** Bounds allocations before JsonReader can materialize a token, including tokens in skipped fields. */
private class BoundedJsonReader(
    private val delegate: Reader,
    private val limits: TakeoutHistoryLimits,
    private val context: CoroutineContext,
) : Reader() {
    private var depth = 0
    private var inString = false
    private var escaped = false
    private var unicodeDigits = 0
    private var stringChars = 0
    private var recordChars = 0

    override fun read(buffer: CharArray, offset: Int, length: Int): Int {
        context.ensureActive()
        val count = delegate.read(buffer, offset, length)
        for (i in offset until offset + count.coerceAtLeast(0)) {
            val char = buffer[i]
            if (depth > 0 && ++recordChars > limits.maxRecordChars) throw IOException("History record is too large")
            if (inString) {
                if (char != '"' || escaped || unicodeDigits > 0) {
                    if (++stringChars > limits.maxStringChars) throw IOException("History string is too large")
                }
                when {
                    unicodeDigits > 0 -> {
                        if (char !in '0'..'9' && char !in 'a'..'f' && char !in 'A'..'F') throw IOException("Invalid JSON unicode escape")
                        unicodeDigits--
                    }
                    escaped -> {
                        if (char !in "\"\\/bfnrtu") throw IOException("Invalid JSON escape")
                        if (char == 'u') unicodeDigits = 4
                        escaped = false
                    }
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                    char < ' ' -> throw IOException("Unescaped JSON control character")
                }
            } else {
                when (char) {
                    '"' -> { inString = true; stringChars = 0 }
                    '[', '{' -> {
                        if (++depth > limits.maxDepth) throw IOException("History nesting is too deep")
                        if (depth == 1) recordChars = 0
                    }
                    ']', '}' -> depth--
                    ',' -> if (depth == 1) recordChars = 0
                }
            }
        }
        return count
    }
    override fun close() = delegate.close()
}

private class ZipTailInputStream(
    stream: InputStream,
    private val context: CoroutineContext,
    private val maximum: Long,
) : FilterInputStream(stream) {
    private val tail = ByteArray(65_557) // EOCD plus the largest legal ZIP comment.
    private var count = 0L
    override fun read(): Int {
        context.ensureActive()
        return `in`.read().also {
            if (it >= 0) {
                tail[(count % tail.size).toInt()] = it.toByte()
                count++
                if (count > maximum) throw IOException("ZIP exceeds archive byte limit")
            }
        }
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        context.ensureActive()
        val size = `in`.read(buffer, offset, length)
        if (size > 0) {
            val kept = size.coerceAtMost(tail.size)
            val start = ((count + size - kept) % tail.size).toInt()
            val first = kept.coerceAtMost(tail.size - start)
            System.arraycopy(buffer, offset + size - kept, tail, start, first)
            System.arraycopy(buffer, offset + size - kept + first, tail, 0, kept - first)
            count += size
            if (count > maximum) throw IOException("ZIP exceeds archive byte limit")
        }
        return size
    }
    fun validate(entries: Int) {
        fun byte(at: Long): Long = tail[(at % tail.size).toInt()].toLong() and 255
        fun short(at: Long): Long = byte(at) or (byte(at + 1) shl 8)
        fun int(at: Long): Long = short(at) or (short(at + 2) shl 16)
        for (at in count - 22 downTo (count - tail.size).coerceAtLeast(0)) {
            if (int(at) != 0x06054b50L || at + 22 + short(at + 20) != count) continue
            if (short(at + 4) != 0L || short(at + 6) != 0L ||
                short(at + 8) != entries.toLong() || short(at + 10) != entries.toLong() ||
                int(at + 12) + int(at + 16) != at
            ) continue
            return
        }
        throw IOException("Missing, malformed, or unsupported ZIP directory")
    }
}
