package com.lastwave.app.data.history

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class TakeoutHistoryReaderTest {
    @Test fun plainJsonExtractsMusicAndRetainsVideoIdentity() = runTest {
        val store = Store()
        val progress = read(json(record()), store)
        assertThat(progress).isEqualTo(TakeoutImportProgress(processed = 1, imported = 1))
        val row = store.rows.single()
        assertThat(row.title).isEqualTo("Test Song")
        assertThat(row.artist).isEqualTo("Test Artist")
        assertThat(row.trackKey).isEqualTo(listeningTrackKey("Test Song", "Test Artist"))
        assertThat(row.videoId).isEqualTo("aB_12-cD345")
        assertThat(row.source).isEqualTo("google_takeout")
        assertThat(row.sourceAccount).isEmpty()
        assertThat(row.album).isEmpty()
        assertThat(row.durationMs).isEqualTo(0L)
    }

    @Test fun onlyExactMusicHeaderIsAcceptedAndMissingHeaderIsInvalid() = runTest {
        val progress = read(json(
            record(), record(header = "YouTube"), record(header = "youtube music"),
            record(header = "YouTube Music "), record(header = "Google Play Music"),
            record().with("header", null), record().with("header", JsonPrimitive(1)),
        ))
        assertThat(progress).isEqualTo(TakeoutImportProgress(processed = 7, imported = 1, invalid = 2, ignored = 4))
    }

    @Test fun stripsOnlyLiteralPrefixAndFirstArtistTopicSuffix() = runTest {
        val store = Store()
        read(json(record(title = "Watched Watched a Song", subtitles = JsonArray(listOf(
            JsonObject(mapOf("name" to JsonPrimitive("First - Topic"))),
            JsonObject(mapOf("name" to JsonPrimitive("Second - Topic"))),
        )))), store)
        assertThat(store.rows.single().title).isEqualTo("Watched a Song")
        assertThat(store.rows.single().artist).isEqualTo("First")
        val other = Store()
        read(json(record(title = "watched lower case", artist = "Artist - Topic live")), other)
        assertThat(other.rows.single().title).isEqualTo("watched lower case")
        assertThat(other.rows.single().artist).isEqualTo("Artist - Topic live")
    }

    @Test fun absentOrWrongTypeArtistIsBlankAndDoesNotFallBackToSecondSubtitle() = runTest {
        val cases = listOf(
            null, JsonNull, JsonPrimitive("wrong type"), JsonArray(emptyList()),
            JsonArray(listOf(JsonPrimitive(1), JsonObject(mapOf("name" to JsonPrimitive("Second"))))),
            JsonArray(listOf(JsonObject(mapOf("name" to JsonPrimitive(false))))),
        )
        for ((index, subtitles) in cases.withIndex()) {
            val store = Store()
            val progress = read(json(record(time = at(index)).with("subtitles", subtitles)), store)
            assertThat(progress.imported).isEqualTo(1)
            assertThat(store.rows.single().artist).isEmpty()
        }
    }

    @Test fun timestampsAcceptFractionalSecondsAndOffsetsAndRejectInvalidDates() = runTest {
        val store = Store()
        val progress = read(json(
            record(time = "2024-02-29T12:34:56.123456789+05:30"),
            record(time = "2024-02-29T07:04:57Z"),
            record(time = "2023-02-29T07:04:56Z"),
            record(time = "not a date"), record(time = "2024-02-29T07:04:56"),
            record(time = "1970-01-01T00:00:00Z"),
            record(time = "+999999999-12-31T23:59:59Z"),
        ), store)
        assertThat(progress.imported).isEqualTo(2)
        assertThat(progress.invalid).isEqualTo(5)
        assertThat(store.rows.first().listenedAtMillis).isEqualTo(Instant.parse("2024-02-29T07:04:56.123456789Z").toEpochMilli())
    }

    @Test fun equivalentSourceTimesAndChangedMetadataDoNotDuplicateSameVideoPlay() = runTest {
        val store = Store()
        val first = record(time = "2024-01-02T03:04:05.123456Z")
        read(json(first), store)
        val id = store.rows.single().eventId
        val second = record(title = "Watched Corrected title", artist = "Corrected artist", time = "2024-01-02T05:04:05.123456000+02:00")
        val progress = read(json(second), store)
        assertThat(progress).isEqualTo(TakeoutImportProgress(processed = 1, duplicates = 1))
        val changedMetadata = Store()
        read(json(second), changedMetadata)
        assertThat(changedMetadata.rows.single().eventId).isEqualTo(id)
        assertThat(changedMetadata.rows.single().trackKey).isNotEqualTo(store.rows.single().trackKey)
    }

    @Test fun repeatedPlaysAndDifferentVideosRemainDistinctIncludingSubMillisecondTimes() = runTest {
        val store = Store()
        val first = record(time = "2024-01-02T03:04:05.123456Z")
        val progress = read(json(
            first, first,
            record(time = "2024-01-02T03:04:05.123457Z"),
            record(time = "2024-01-02T03:04:06.123456Z"),
            first.with("titleUrl", JsonPrimitive("https://www.youtube.com/watch?v=Zz_98-xY765")),
        ), store)
        assertThat(progress).isEqualTo(TakeoutImportProgress(processed = 5, imported = 4, duplicates = 1))
        assertThat(store.rows.map { it.eventId }.toSet()).hasSize(4)
        assertThat(store.rows[0].listenedAtMillis).isEqualTo(store.rows[1].listenedAtMillis)
    }

    @Test fun validatesYoutubeHostsWatchPathAndSingleElevenCharacterQueryVideoId() = runTest {
        val accepted = listOf(
            "https://www.youtube.com/watch?v=aB_12-cD345",
            "https://music.youtube.com/watch?list=ignored&v=aB_12-cD345&feature=share",
            "http://youtube.com/watch?v=aB_12-cD345",
            "https://m.youtube.com/watch?v=aB_12-cD345",
            "https://WWW.YOUTUBE.COM/watch?%76=aB_12-cD345",
        )
        val rejected = listOf(
            "https://youtube.com.evil.example/watch?v=aB_12-cD345",
            "https://evilyoutube.com/watch?v=aB_12-cD345",
            "https://evil.youtube.com/watch?v=aB_12-cD345",
            "https://youtube.com@evil.example/watch?v=aB_12-cD345",
            "https://evil@youtube.com/watch?v=aB_12-cD345",
            "ftp://www.youtube.com/watch?v=aB_12-cD345",
            "//www.youtube.com/watch?v=aB_12-cD345",
            "https://www.youtube.com:9999/watch?v=aB_12-cD345",
            "https://youtu.be/aB_12-cD345",
            "https://www.youtube.com/shorts/aB_12-cD345",
            "https://www.youtube.com/watch?x=aB_12-cD345",
            "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/watch?v=aB_12-cD345x",
            "https://www.youtube.com/watch?v=aB_12-cD34%2F",
            "https://www.youtube.com/watch?v=aB_12-cD345&v=aB_12-cD345",
            "https://www.youtube.com/watch?v=%ZZ",
            "not a URL",
        )
        for (url in accepted) assertThat(read(json(record(url = url))).imported).isEqualTo(1)
        for (url in rejected) assertThat(read(json(record(url = url))).invalid).isEqualTo(1)
    }

    @Test fun streamsBatchesAndReportsBeforeAndAfterCommitWithoutClaimingTotals() = runTest {
        val store = Store()
        val updates = mutableListOf<TakeoutImportProgress>()
        val records = List(751) { record(time = at(it)) }
        val result = read(JsonArray(records).toString(), store, onProgress = { updates += it })
        assertThat(store.batchSizes).containsExactly(250, 250, 250, 1).inOrder()
        assertThat(result).isEqualTo(TakeoutImportProgress(processed = 751, imported = 751))
        assertThat(updates.first()).isEqualTo(TakeoutImportProgress())
        assertThat(updates).contains(TakeoutImportProgress(processed = 250))
        assertThat(updates).contains(TakeoutImportProgress(processed = 250, imported = 250))
        assertThat(updates.last()).isEqualTo(result)
    }

    @Test fun ignoredRecordsStillReportProgressEveryBatchInterval() = runTest {
        val updates = mutableListOf<TakeoutImportProgress>()
        val result = read(JsonArray(List(751) { record(header = "YouTube") }).toString(), onProgress = { updates += it })
        assertThat(result).isEqualTo(TakeoutImportProgress(processed = 751, ignored = 751))
        assertThat(updates.map { it.processed }).containsAtLeast(0, 250, 500, 750, 751)
    }

    @Test fun unknownFieldsAreSkippedAndWrongKnownTypesDoNotAbortGoodRecords() = runTest {
        val unknown = JsonObject(mapOf("nested" to JsonArray(listOf(JsonNull, JsonPrimitive(1), record()))))
        val progress = read(json(
            record().with("unknown", unknown),
            record().with("title", JsonPrimitive(5)),
            record().with("titleUrl", JsonArray(emptyList())),
            record().with("time", JsonPrimitive(false)),
            record(title = "Watched "),
            record().with("title", JsonNull),
            JsonNull, JsonPrimitive(7), JsonArray(emptyList()),
        ))
        assertThat(progress).isEqualTo(TakeoutImportProgress(processed = 9, imported = 1, invalid = 8))
    }

    @Test fun malformedTruncatedAndTrailingJsonFailRatherThanReturnSuccess() = runTest {
        val inputs = listOf(
            "", "{}", "null", "[", "[${record()}", "[${record()},]", "[${record()}] trailing",
            "[${record()}] []", "[{\"header\":]", "[/* comment */ ${record()}]",
            "[${record().toString().replace("Test Song", "bad\\q")} ]",
            "[${record().toString().replace("Test Song", "bad\nraw")} ]",
        )
        for (input in inputs) expectIo { read(input) }
    }

    @Test fun malformedSmallDocumentPublishesScanCountsWithoutSavingPendingRows() = runTest {
        val store = Store()
        val updates = mutableListOf<TakeoutImportProgress>()
        val prefix = json(record(), JsonObject(emptyMap()), record(header = "YouTube")).dropLast(1)
        expectIo { read("$prefix,{\"header\":", store, onProgress = { updates += it }) }
        assertThat(updates.last()).isEqualTo(TakeoutImportProgress(processed = 3, invalid = 1, ignored = 1))
        assertThat(store.rows).isEmpty()
        assertThat(store.batchSizes).isEmpty()
    }

    @Test fun committedBatchesSurviveMalformedLaterInputAndPublishMixedTailCounts() = runTest {
        val store = Store()
        val updates = mutableListOf<TakeoutImportProgress>()
        val records = List(249) { record(time = at(it)) } + listOf(
            record(time = at(0)), record(time = at(249)), JsonObject(emptyMap()), record(header = "YouTube"),
        )
        val prefix = JsonArray(records).toString().dropLast(1)
        expectIo { read("$prefix,{\"header\":", store, onProgress = { updates += it }) }
        assertThat(updates.last()).isEqualTo(TakeoutImportProgress(
            processed = 253, imported = 249, duplicates = 1, invalid = 1, ignored = 1,
        ))
        assertThat(store.rows).hasSize(249)
        assertThat(store.batchSizes).containsExactly(250)
    }

    @Test fun rejectsInvalidUtf8AndAcceptsUtf8Bom() = runTest {
        val valid = json(record()).toByteArray()
        val store = Store()
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        importTakeoutHistory(ByteArrayInputStream(bom + valid), store::save)
        assertThat(store.rows).hasSize(1)
        val archive = zip("watch-history.json" to bom + valid)
        assertThat(importTakeoutHistory(ByteArrayInputStream(archive), Store()::save).imported).isEqualTo(1)
        expectIo {
            importTakeoutHistory(ByteArrayInputStream("[\"".toByteArray() + byteArrayOf(0xC3.toByte(), 0x28) + "\"]".toByteArray()), Store()::save)
        }
    }

    @Test fun selectsWatchHistoryByBasenameAndContentNotExtensionOrOuterName() = runTest {
        val bytes = zip(
            "notes.txt" to "not JSON".toByteArray(),
            "Takeout/YouTube and YouTube Music/history/watch-history.json" to json(record(), record(header = "YouTube")).toByteArray(),
            "other.json" to "not JSON either".toByteArray(),
        )
        val store = Store()
        val result = importTakeoutHistory(ByteArrayInputStream(bytes), store::save)
        assertThat(result).isEqualTo(TakeoutImportProgress(processed = 2, imported = 1, ignored = 1))
    }

    @Test fun combinesMatchingEntriesWithStableDeduplicationWithoutExtractingPaths() = runTest {
        val store = Store()
        val bytes = zip(
            "../../watch-history.json" to json(record()).toByteArray(),
            "second\\watch-history.json" to json(record(), record(time = at(1))).toByteArray(),
        )
        val result = importTakeoutHistory(ByteArrayInputStream(bytes), store::save)
        assertThat(result).isEqualTo(TakeoutImportProgress(processed = 3, imported = 2, duplicates = 1))
    }

    @Test fun archiveMustContainExactWatchHistoryBasename() = runTest {
        for (name in listOf("WATCH-HISTORY.JSON", "not-watch-history.json", "watch-history.json/", "watch-history.json.bak")) {
            expectIo { importTakeoutHistory(ByteArrayInputStream(zip(name to "[]".toByteArray())), Store()::save) }
        }
        expectIo { importTakeoutHistory(ByteArrayInputStream(zip()), Store()::save) }
    }

    @Test fun selectedZipJsonMustEndCleanlyAndZipMustHaveCompleteDirectory() = runTest {
        expectIo {
            importTakeoutHistory(ByteArrayInputStream(zip("watch-history.json" to "[".toByteArray())), Store()::save)
        }
        expectIo {
            importTakeoutHistory(ByteArrayInputStream(zip("watch-history.json" to "[] garbage".toByteArray())), Store()::save)
        }
        val valid = zip("watch-history.json" to json(record()).toByteArray())
        expectIo { importTakeoutHistory(ByteArrayInputStream(valid.copyOf(valid.size - 1)), Store()::save) }
        expectIo { importTakeoutHistory(ByteArrayInputStream(valid.copyOf(valid.size / 2)), Store()::save) }
    }

    @Test fun zipDirectoryFailurePublishesScanCountsWithoutSavingPendingRows() = runTest {
        val store = Store()
        val updates = mutableListOf<TakeoutImportProgress>()
        val content = json(record(), JsonObject(emptyMap()), record(header = "YouTube"))
        val archive = zip("watch-history.json" to content.toByteArray())
        expectIo {
            importTakeoutHistory(
                ByteArrayInputStream(archive.copyOf(archive.size - 1)), store::save, onProgress = { updates += it },
            )
        }
        assertThat(updates.last()).isEqualTo(TakeoutImportProgress(processed = 3, invalid = 1, ignored = 1))
        assertThat(store.rows).isEmpty()
        assertThat(store.batchSizes).isEmpty()
    }

    @Test fun corruptZipEntryCrcFails() = runTest {
        val data = json(record()).toByteArray()
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            val entry = ZipEntry("watch-history.json").apply {
                method = ZipEntry.STORED
                size = data.size.toLong()
                compressedSize = size
                crc = java.util.zip.CRC32().apply { update(data) }.value
            }
            zip.putNextEntry(entry)
            zip.write(data)
            zip.closeEntry()
        }
        val bytes = output.toByteArray()
        val contentOffset = 30 + "watch-history.json".toByteArray().size
        bytes[contentOffset + data.indexOf('T'.code.toByte())] = 'X'.code.toByte()
        expectIo { importTakeoutHistory(ByteArrayInputStream(bytes), Store()::save) }
    }

    @Test fun zipCommentsDoNotConfuseFooterValidation() = runTest {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { archive ->
            archive.setComment("comment " + "x".repeat(1000))
            archive.putNextEntry(ZipEntry("watch-history.json"))
            archive.write(json(record()).toByteArray())
            archive.closeEntry()
        }
        assertThat(importTakeoutHistory(ByteArrayInputStream(output.toByteArray()), Store()::save).imported).isEqualTo(1)
    }

    @Test fun stringRecordDepthAndRecordCountLimitsAlsoApplyToUnknownFields() = runTest {
        expectIo { read(json(record().with("unknown", JsonPrimitive("x".repeat(100)))), limits = TakeoutHistoryLimits(maxStringChars = 64)) }
        val manySmallFields = JsonObject((0..100).associate { "field$it" to JsonPrimitive("small") })
        expectIo { read(json(record().with("unknown", manySmallFields)), limits = TakeoutHistoryLimits(maxRecordChars = 500)) }
        var nested: JsonElement = JsonNull
        repeat(10) { nested = JsonArray(listOf(nested)) }
        expectIo { read(json(record().with("unknown", nested)), limits = TakeoutHistoryLimits(maxDepth = 8)) }
        expectIo { read(json(record(), record(time = at(1))), limits = TakeoutHistoryLimits(maxRecords = 1)) }
        expectIo { read(json(record(header = "YouTube"), record(header = "YouTube")), limits = TakeoutHistoryLimits(maxRecords = 1)) }
    }

    @Test fun plainJsonHasCumulativeByteLimitEvenOutsideRecords() = runTest {
        val content = " ".repeat(1000) + json(record())
        expectIo { read(content, limits = TakeoutHistoryLimits(maxDecompressedBytes = 500)) }
    }

    @Test fun skippedEntriesBeforeAndAfterHistoryAndDirectoryPayloadsConsumeByteBudget() = runTest {
        val history = json(record()).toByteArray()
        val limit = TakeoutHistoryLimits(maxDecompressedBytes = history.size + 500L)
        val skipped = ByteArray(1000) { 'x'.code.toByte() }
        val archives = listOf(
            zip("skip.txt" to skipped, "watch-history.json" to history),
            zip("watch-history.json" to history, "skip.txt" to skipped),
            zip("directory/" to skipped, "watch-history.json" to history),
            zip("skip1" to ByteArray(400), "skip2" to ByteArray(400), "watch-history.json" to history),
        )
        for (archive in archives) expectIo {
            TakeoutHistoryReader(limit).read(ByteArrayInputStream(archive), Store()::save)
        }
    }

    @Test fun zipContainerBytesAreBoundedSeparatelyFromDecompressedEntryBytes() = runTest {
        val archive = zip("watch-history.json" to "[]".toByteArray())
        expectIo {
            TakeoutHistoryReader(TakeoutHistoryLimits(maxArchiveBytes = 100)).read(ByteArrayInputStream(archive), Store()::save)
        }
    }

    @Test fun zipEntryCountIsBoundedEvenForEmptySkippedEntries() = runTest {
        val archive = zip("one" to byteArrayOf(), "two" to byteArrayOf(), "watch-history.json" to "[]".toByteArray())
        expectIo {
            TakeoutHistoryReader(TakeoutHistoryLimits(maxZipEntries = 2)).read(ByteArrayInputStream(archive), Store()::save)
        }
    }

    @Test fun cancelledCallerStopsWhileParsingLargeSkippedUnknownValue() = runTest {
        val content = json(record().with("unknown", JsonPrimitive("x".repeat(50_000)))).toByteArray()
        val job = Job()
        var bytesRead = 0
        val input = object : ByteArrayInputStream(content) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val count = super.read(buffer, offset, length)
                if (count > 0) bytesRead += count
                if (bytesRead >= 20_000) job.cancel()
                return count
            }
        }
        try {
            withContext(job) { importTakeoutHistory(input, Store()::save) }
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertThat(bytesRead).isLessThan(content.size)
        } finally {
            job.cancel()
        }
    }

    @Test fun skippedZipDataYieldsToCancellationBeforeHistoryIsRead() = runTest {
        val store = Store()
        val archive = zip("large-skipped.txt" to ByteArray(100_000), "watch-history.json" to json(record()).toByteArray())
        var completed = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            importTakeoutHistory(ByteArrayInputStream(archive), store::save)
            completed = true
        }
        job.cancelAndJoin()
        assertThat(completed).isFalse()
        assertThat(store.rows).isEmpty()
    }

    @Test fun cancellationBetweenBatchesRetainsOnlyAlreadyCommittedRows() = runTest {
        val store = Store()
        val job = Job()
        val input = JsonArray(List(501) { record(time = at(it)) }).toString().byteInputStream()
        try {
            withContext(job) {
                importTakeoutHistory(input, save = { rows -> store.save(rows).also { job.cancel() } })
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertThat(store.rows).hasSize(250)
            assertThat(store.batchSizes).containsExactly(250)
        } finally {
            job.cancel()
        }
    }

    @Test fun cancellationBetweenProgressBoundariesPublishesUncommittedMixedTail() = runTest {
        val store = Store()
        val updates = mutableListOf<TakeoutImportProgress>()
        val job = Job()
        val records = List(249) { record(time = at(it)) } + listOf(
            record(time = at(0)), record(time = at(249)), JsonObject(emptyMap()), record(header = "YouTube"),
        )
        val prefix = JsonArray(records).toString().dropLast(1) + ",{"
        val input = object : ByteArrayInputStream(prefix.toByteArray()) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val count = super.read(buffer, offset, length)
                if (count < 0) {
                    // Refill begins only after the complete tail records have been consumed.
                    job.cancel()
                    job.ensureActive()
                }
                return count
            }
        }
        try {
            withContext(job) { importTakeoutHistory(input, store::save, onProgress = { updates += it }) }
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertThat(updates.last()).isEqualTo(TakeoutImportProgress(
                processed = 253, imported = 249, duplicates = 1, invalid = 1, ignored = 1,
            ))
            assertThat(store.rows).hasSize(249)
            assertThat(store.batchSizes).containsExactly(250)
        } finally {
            job.cancel()
        }
    }

    @Test fun emptyArrayFinishesWithoutCallingSave() = runTest {
        val store = Store()
        assertThat(read("[]", store)).isEqualTo(TakeoutImportProgress())
        assertThat(store.batchSizes).isEmpty()
    }

    private class Store {
        val rows = mutableListOf<ListeningHistoryEntity>()
        val batchSizes = mutableListOf<Int>()
        private val ids = hashSetOf<String>()
        suspend fun save(batch: List<ListeningHistoryEntity>): Int {
            batchSizes += batch.size
            val fresh = batch.filter { ids.add(it.eventId) }
            rows += fresh
            return fresh.size
        }
    }

    private suspend fun read(
        content: String,
        store: Store = Store(),
        limits: TakeoutHistoryLimits = TakeoutHistoryLimits(),
        onProgress: (TakeoutImportProgress) -> Unit = {},
    ): TakeoutImportProgress = TakeoutHistoryReader(limits).read(content.byteInputStream(), store::save, onProgress)

    private fun record(
        header: String = "YouTube Music",
        title: String = "Watched Test Song",
        artist: String = "Test Artist - Topic",
        url: String = "https://www.youtube.com/watch?v=aB_12-cD345",
        time: String = "2024-01-02T03:04:05.123Z",
        subtitles: JsonElement = JsonArray(listOf(JsonObject(mapOf("name" to JsonPrimitive(artist))))),
    ): JsonObject = JsonObject(mapOf(
        "header" to JsonPrimitive(header), "title" to JsonPrimitive(title), "titleUrl" to JsonPrimitive(url),
        "time" to JsonPrimitive(time), "subtitles" to subtitles,
    ))

    private fun JsonObject.with(key: String, value: JsonElement?): JsonObject =
        JsonObject(toMutableMap().apply { if (value == null) remove(key) else put(key, value) })

    private fun json(vararg records: JsonElement): String = JsonArray(records.toList()).toString()
    private fun at(index: Int): String = Instant.ofEpochSecond(1_704_164_645L + index).toString()

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { archive ->
            for ((name, bytes) in entries) {
                archive.putNextEntry(ZipEntry(name))
                archive.write(bytes)
                archive.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private suspend fun expectIo(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected IOException")
        } catch (_: IOException) {
            // A malformed export must reach the service as failure, not a successful partial count.
        }
    }
}
