package com.lastwave.app.data.music

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class VideoSearchPageTest {
    private val api = InnerTubeMusicApi(
        http = mockk(relaxed = true),
        innerTubeXExtractor = mockk(relaxed = true),
        ytAuth = mockk(relaxed = true),
        settingsPreferences = mockk(relaxed = true),
        appContext = mockk(relaxed = true),
    )

    @Test
    fun videoShelvesPreserveCreatorUploadsAndContinuation() {
        val row = """{"musicResponsiveListItemRenderer":{
            "navigationEndpoint":{"watchEndpoint":{"videoId":"user_edit01",
                "watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_UGC"}}}},
            "flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Lofi remix"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                    {"text":"Creator","navigationEndpoint":{"browseEndpoint":{"browseId":"UC123"}}},
                    {"text":" \u2022 "},{"text":"1.2K views"},{"text":" \u2022 "},{"text":"1:23:45"}
                ]}}}
            ],
            "thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/user_edit01/mqdefault.jpg"}]}
        }}"""
        val shelf = """{"contents":[$row,$row],"continuations":[{"nextContinuationData":{"continuation":"page2"}}]}"""
        val first = api.parseVideoSearchPage(Json.parseToJsonElement("""{"musicShelfRenderer":$shelf}""").jsonObject)
        val next = api.parseVideoSearchPage(Json.parseToJsonElement(
            """{"continuationContents":{"musicShelfContinuation":$shelf}}""",
        ).jsonObject)
        assertThat(first).isEqualTo(next)
        assertThat(first.second).isEqualTo("page2")
        val track = first.first.single()
        assertThat(track.videoId).isEqualTo("user_edit01")
        assertThat(track.title).isEqualTo("Lofi remix")
        assertThat(track.artist).isEqualTo("Creator")
        assertThat(track.durationSeconds).isEqualTo(5025)
        assertThat(track.artworkUrl).isEqualTo("https://i.ytimg.com/vi/user_edit01/mqdefault.jpg")
    }
}
