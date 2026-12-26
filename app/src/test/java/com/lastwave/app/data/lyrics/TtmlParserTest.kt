package com.lastwave.app.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TtmlParserTest {

    @Test
    fun parsesRomanizationSpanTimedFromSourceSyllables() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="1.000" end="3.000" ttm:agent="v1">
                  <span begin="1.000" end="1.500">夜</span><span begin="1.500" end="2.000">に</span><span begin="2.000" end="2.500">駆ける</span>
                  <span ttm:role="x-roman">Yoru ni kakeru</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val line = TtmlParser.parse(ttml).single()
        assertThat(line.text).isEqualTo("夜に駆ける")
        // Adjacent timed spans without whitespace between them are one word.
        assertThat(line.syllables.map { it.text }).containsExactly("夜に駆ける").inOrder()
        assertThat(line.syllables.single().timeMs).isEqualTo(1_000L)
        assertThat(line.syllables.single().durationMs).isEqualTo(1_500L)
        assertThat(line.transliteration).isEqualTo("Yoru ni kakeru")
        assertThat(line.transliterationSyllables.map { it.text })
            .containsExactly("Yoru", "ni", "kakeru").inOrder()
        assertThat(line.transliterationSyllables.map { it.timeMs })
            .containsExactly(1_000L, 1_500L, 2_000L).inOrder()
        assertThat(line.transliterationSyllables.map { it.durationMs })
            .containsExactly(500L, 500L, 500L).inOrder()
    }

    @Test
    fun keepsTimedRomanizationSpansAsWordTiming() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="0" end="1.2" ttm:agent="v1">
                  <span begin="0" end="1.2">明日</span>
                  <span ttm:role="x-roman"><span begin="0" end="0.6">a </span><span begin="0.6" end="1.2">shi</span></span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val line = TtmlParser.parse(ttml).single()
        assertThat(line.text).isEqualTo("明日")
        assertThat(line.transliteration).isEqualTo("a shi")
        assertThat(line.transliterationSyllables.map { it.text }).containsExactly("a", "shi").inOrder()
        assertThat(line.transliterationSyllables.map { it.timeMs }).containsExactly(0L, 600L).inOrder()
    }

    @Test
    fun lyricOffsetShiftsRomanizationSyllablesToo() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head><metadata><audio lyricOffset="1.0"/></metadata></head>
              <body><div>
                <p begin="1.000" end="3.000" ttm:agent="v1">
                  <span begin="1.000" end="1.500">夜</span><span begin="1.500" end="2.000">に</span>
                  <span ttm:role="x-roman">Yoru ni</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val line = TtmlParser.parse(ttml).single()
        assertThat(line.timeMs).isEqualTo(2_000L)
        assertThat(line.syllables.map { it.timeMs }).containsExactly(2_000L).inOrder()
        assertThat(line.syllables.single().durationMs).isEqualTo(1_000L)
        assertThat(line.transliterationSyllables.map { it.timeMs }).containsExactly(2_000L, 2_500L).inOrder()
    }

    @Test
    fun lineSyncedTtmlStillGetsRomanizedWordTiming() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="2.000" end="3.000" ttm:agent="v1">こんにちは<span ttm:role="x-roman">konnichiwa</span></p>
              </div></body>
            </tt>
        """.trimIndent()
        val line = TtmlParser.parse(ttml).single()
        assertThat(line.syllables).isEmpty()
        assertThat(line.transliteration).isEqualTo("konnichiwa")
        assertThat(line.transliterationSyllables.single().timeMs).isEqualTo(2_000L)
        assertThat(line.transliterationSyllables.single().durationMs).isEqualTo(1_000L)
    }

    @Test
    fun translationSpanNeverLeaksIntoTextOrRomanization() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="0" end="1" ttm:agent="v1">夜<span ttm:role="x-roman">Yoru</span><span ttm:role="x-translation">Night</span></p>
              </div></body>
            </tt>
        """.trimIndent()
        val line = TtmlParser.parse(ttml).single()
        assertThat(line.text).isEqualTo("夜")
        assertThat(line.transliteration).isEqualTo("Yoru")
    }
}
