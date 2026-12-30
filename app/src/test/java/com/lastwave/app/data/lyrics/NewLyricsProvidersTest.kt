package com.lastwave.app.data.lyrics

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.ui.player.buildLyricsUiState
import com.lastwave.app.data.music.asObject
import com.lastwave.app.data.music.parseDescriptionShelfLyrics
import com.lastwave.app.data.music.parseTimedLyricsPayload
import com.lastwave.app.data.music.string
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Test

class NewLyricsProvidersTest {

    private val client = OkHttpClient()

    // --- LyricsPlus ---

    @Test
    fun lyricsPlus_mergesSyllablesIntoWords() {
        val api = LyricsPlusLyricsApi(client)
        val words = api.mergeSyllables(
            listOf(
                LyricsPlusSyllable(time = 0, duration = 500, text = "e"),
                LyricsPlusSyllable(time = 500, duration = 500, text = "nough "),
                LyricsPlusSyllable(time = 1000, duration = 400, text = "for "),
                LyricsPlusSyllable(time = 1400, duration = 300, text = "you"),
            ),
        )
        assertThat(words.map { it.text }).containsExactly("enough", "for", "you").inOrder()
        assertThat(words[0].timeMs).isEqualTo(0)
        assertThat(words[0].durationMs).isEqualTo(1000)
        assertThat(words[1].timeMs).isEqualTo(1000)
    }

    @Test
    fun lyricsPlus_parsesWordAndLineShapes() {
        val api = LyricsPlusLyricsApi(client)
        val lines = api.parse(
            LyricsPlusResponse(
                lyrics = listOf(
                    LyricsPlusLine(
                        time = 1000,
                        duration = 2000,
                        text = "e nough",
                        syllabus = listOf(
                            LyricsPlusSyllable(time = 1000, duration = 500, text = "e"),
                            LyricsPlusSyllable(time = 1500, duration = 1500, text = "nough"),
                        ),
                    ),
                    LyricsPlusLine(time = 4000, duration = 1000, text = "  Only a line  "),
                    LyricsPlusLine(time = null, text = "no timing"),
                ),
            ),
        )
        assertThat(lines).hasSize(2)
        assertThat(lines[0].text).isEqualTo("enough")
        assertThat(lines[0].syllables).hasSize(1)
        assertThat(lines[0].syllables[0].text).isEqualTo("enough")
        assertThat(lines[1].text).isEqualTo("Only a line")
        assertThat(lines[1].syllables).isEmpty()
    }

    // --- Unison ---

    @Test
    fun unison_parsesLrcAndDropsPlain() {
        val api = UnisonLyricsApi(client)
        val lrc = "[00:01.00]First line\n[00:02.50]Second line"
        val lines = api.parse(lrc, "lrc", "linesync")
        assertThat(lines).isNotNull()
        assertThat(lines!!.map { it.text }).containsExactly("First line", "Second line").inOrder()
        assertThat(lines[1].timeMs).isEqualTo(2500)
        assertThat(api.parse(lrc, "lrc", "plain")).isNull()
    }

    @Test
    fun unison_parsesEnhancedLrcWordStamps() {
        val api = UnisonLyricsApi(client)
        val enhanced = "[00:01.00]<00:01.00>Hel<00:01.50>lo <00:02.00>world"
        val lines = api.parse(enhanced, "lrc", "wordsync")
        assertThat(lines).isNotNull()
        assertThat(lines!![0].hasSyllables).isTrue()
    }

    // --- Genius ---

    @Test
    fun genius_extractsLyricsAndStripsArtifacts() {
        val api = GeniusLyricsApi(client)
        val html = """
            <html><body>
            <div data-lyrics-container="true">[Verse 1]<br>Roses are red<br>You might also like<br>Violets are blue</div>
            <div data-lyrics-container="true">[Chorus]<br>Sing it back<br></div>
            <div>12Embed</div>
            </body></html>
        """.trimIndent()
        val text = api.parseText(html)
        assertThat(text).isNotNull()
        assertThat(text!!).contains("Roses are red")
        assertThat(text).contains("Violets are blue")
        assertThat(text).doesNotContain("You might also like")
        assertThat(text).contains("[Chorus]")
    }

    @Test
    fun genius_returnsNullWithoutLyricsContainers() {
        val api = GeniusLyricsApi(client)
        assertThat(api.parseText("<html><body><p>nothing here</p></body></html>")).isNull()
    }

    @Test
    fun genius_stripArtifacts_removesTrailingEmbed() {
        val api = GeniusLyricsApi(client)
        assertThat(api.stripArtifacts("Line one\nLine two\n12Embed")).isEqualTo("Line one\nLine two")
    }

    // --- YouTube Music Lyrics Tab ---

    @Test
    fun youtubeMusic_parsesTimedLyricsChronologicallyAndComputesDuration() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "elementRenderer": {
                        "newElement": {
                          "type": {
                            "componentType": {
                              "model": {
                                "timedLyricsModel": {
                                  "lyricsData": {
                                    "timedLyricsData": [
                                      {
                                        "lyricLine": "  Second phrase  ",
                                        "cueRange": {
                                          "startTimeMilliseconds": "5200",
                                          "endTimeMilliseconds": "8100"
                                        }
                                      },
                                      {
                                        "lyricLine": "",
                                        "cueRange": {
                                          "startTimeMilliseconds": "4500",
                                          "endTimeMilliseconds": "5000"
                                        }
                                      },
                                      {
                                        "lyricLine": "First phrase",
                                        "cueRange": {
                                          "startTimeMilliseconds": 1000,
                                          "endTimeMilliseconds": 4000
                                        }
                                      },
                                      {
                                        "lyricLine": "Ignored negative",
                                        "cueRange": {
                                          "startTimeMilliseconds": "-100",
                                          "endTimeMilliseconds": "500"
                                        }
                                      }
                                    ]
                                  }
                                }
                              }
                            }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val entries = parseTimedLyricsPayload(payload)
        assertThat(entries.map { it.line }).containsExactly("First phrase", "Second phrase").inOrder()
        assertThat(entries[0].startMs).isEqualTo(1000L)
        assertThat(entries[0].durationMs).isEqualTo(3000L)
        assertThat(entries[1].startMs).isEqualTo(5200L)
        assertThat(entries[1].durationMs).isEqualTo(2900L)
    }

    @Test
    fun youtubeMusic_extractsPlainShelfWhenTimedMissing() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicDescriptionShelfRenderer": {
                        "description": {
                          "runs": [
                            { "text": "Line A\n" },
                            { "text": "Line B" }
                          ]
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        assertThat(parseTimedLyricsPayload(payload)).isEmpty()
        val text = parseDescriptionShelfLyrics(payload) { el ->
            el?.asObject()?.get("runs")?.let { runs ->
                (runs as? kotlinx.serialization.json.JsonArray)
                    ?.joinToString("") { (it as? kotlinx.serialization.json.JsonObject)?.string("text").orEmpty() }
            } ?: (el as? JsonPrimitive)?.contentOrNull
        }
        assertThat(text).isEqualTo("Line A\nLine B")
    }

    // --- Sync timestamp validation & plain-text downgrade ---

    @Test
    fun hasSyncTimestamps_validatesAllShapes() {
        assertThat(LyricsRepository.hasSyncTimestamps(emptyList())).isFalse()
        assertThat(LyricsRepository.hasSyncTimestamps(listOf(LyricLine(0L, text = "Only line")))).isTrue()
        assertThat(LyricsRepository.hasSyncTimestamps(listOf(LyricLine(3000L, text = "")))).isFalse()
        assertThat(LyricsRepository.hasSyncTimestamps(listOf(LyricLine(3000L, text = "Written by Someone")))).isFalse()

        val allZero = listOf(
            LyricLine(0L, text = "First"),
            LyricLine(0L, text = "Second"),
        )
        assertThat(LyricsRepository.hasSyncTimestamps(allZero)).isFalse()

        val positiveLine = listOf(
            LyricLine(0L, text = "First"),
            LyricLine(1500L, text = "Second"),
        )
        assertThat(LyricsRepository.hasSyncTimestamps(positiveLine)).isTrue()

        val positiveSyllable = listOf(
            LyricLine(0L, text = "First", syllables = listOf(LyricSyllable(500L, 400L, "First"))),
            LyricLine(0L, text = "Second"),
        )
        assertThat(LyricsRepository.hasSyncTimestamps(positiveSyllable)).isTrue()

        val timedBlankOrCreditOnly = listOf(
            LyricLine(0L, text = "First"),
            LyricLine(0L, text = "Second"),
            LyricLine(5000L, text = "   "),
            LyricLine(180000L, text = "Written by Someone"),
        )
        assertThat(LyricsRepository.hasSyncTimestamps(timedBlankOrCreditOnly)).isFalse()
    }

    @Test
    fun plausibleDuration_rejectsUntimedMultiLineAndAcceptsTimedLines() {
        val allZero = listOf(
            LyricLine(0L, text = "First"),
            LyricLine(0L, text = "Second"),
            LyricLine(0L, text = "Third"),
        )
        assertThat(LyricsRepository.plausibleDuration(allZero, 200)).isFalse()
        assertThat(LyricsRepository.plausibleDuration(allZero, null)).isFalse()

        val timedCreditOnly = listOf(
            LyricLine(0L, text = "First"),
            LyricLine(0L, text = "Second"),
            LyricLine(180000L, text = "Written by Someone"),
        )
        assertThat(LyricsRepository.plausibleDuration(timedCreditOnly, 200)).isFalse()

        val valid = listOf(
            LyricLine(1000L, durationMs = 2000L, text = "First"),
            LyricLine(3000L, durationMs = 2000L, text = "Second"),
            LyricLine(190000L, durationMs = 3000L, text = "Third"),
        )
        assertThat(LyricsRepository.plausibleDuration(valid, 200)).isTrue()
    }

    @Test
    fun buildLyricsUiState_downgradesZeroTimeAndPreservesPlainTextWhenBlank() {
        val emptyPlain = LyricsResult.Success(
            lines = listOf(
                LyricLine(0L, text = "First"),
                LyricLine(0L, text = "Second"),
            ),
            isSynced = true,
            isWordSynced = true,
            plainLyrics = "",
            source = "LRCLIB (Line-Sync)",
        )
        val (emptyState, _, emptyHasTiming) = buildLyricsUiState(emptyPlain, "track-1")
        assertThat(emptyHasTiming).isFalse()
        assertThat(emptyState.isSynced).isFalse()
        assertThat(emptyState.isWordSynced).isFalse()
        assertThat(emptyState.plainLyrics).isEqualTo("First\nSecond")
        assertThat(emptyState.lines.all { !it.hasSyllables }).isTrue()

        val timedCreditFooter = LyricsResult.Success(
            lines = listOf(
                LyricLine(0L, text = "First"),
                LyricLine(0L, text = "Second"),
                LyricLine(180000L, text = "Written by Someone"),
            ),
            isSynced = true,
            plainLyrics = null,
            source = "Local LRC",
        )
        val (creditState, _, creditHasTiming) = buildLyricsUiState(timedCreditFooter, "track-2")
        assertThat(creditHasTiming).isFalse()
        assertThat(creditState.isSynced).isFalse()
        assertThat(creditState.isWordSynced).isFalse()
        assertThat(creditState.plainLyrics).isEqualTo("First\nSecond")
        assertThat(creditState.lines.map { it.text }).containsExactly("First", "Second").inOrder()
    }
}
