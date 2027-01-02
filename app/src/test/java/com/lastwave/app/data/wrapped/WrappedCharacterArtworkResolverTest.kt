package com.lastwave.app.data.wrapped

import android.app.Application
import android.graphics.drawable.ColorDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class WrappedCharacterArtworkResolverTest {

    private fun testChar(
        profiles: List<String> = emptyList(),
        stills: List<String> = emptyList(),
        backdrops: List<String> = emptyList(),
    ) = WrappedCharacterProfile(
        id = "char_1",
        name = "Test Character",
        appearance = CharacterAppearance("Test Movie", 2020),
        actor = CharacterActor("Test Actor"),
        age = CharacterAgeRange(30, 34, CharacterAgeConfidence.ESTIMATED),
        artwork = CharacterArtwork(
            provider = "TMDB",
            profilePaths = profiles,
            backdropPaths = backdrops,
            stillPaths = stills,
        ),
    )

    @Test
    fun buildsOrderedCandidatesPreferringProfileThenStillThenBackdropAndHandlesFailuresAndOfflineCache() = runTest {
        val artwork = CharacterArtwork(
            provider = "TMDB",
            profilePaths = listOf("/profile1.jpg"),
            stillPaths = listOf("/still1.jpg"),
            backdropPaths = listOf("/backdrop1.jpg"),
        )
        val ordered = WrappedCharacterArtworkResolver.buildOrderedCandidates(artwork)
        assertThat(ordered.map { it.first }).containsExactly("TMDB_STILL", "TMDB_BACKDROP", "TMDB_PROFILE").inOrder()
        assertThat(ordered[0].second).isEqualTo("https://image.tmdb.org/t/p/w780/still1.jpg")
        assertThat(ordered[1].second).isEqualTo("https://image.tmdb.org/t/p/w1280/backdrop1.jpg")
        assertThat(ordered[2].second).isEqualTo("https://image.tmdb.org/t/p/w780/profile1.jpg")

        // First still fails, second backdrop succeeds via offline DISK cache
        val imageLoader = mockk<ImageLoader>()
        coEvery { imageLoader.execute(any()) } coAnswers {
            val req = firstArg<ImageRequest>()
            val data = req.data.toString()
            if (data.contains("still1")) {
                ErrorResult(drawable = null, request = req, throwable = RuntimeException("404"))
            } else {
                SuccessResult(drawable = ColorDrawable(0), request = req, dataSource = DataSource.DISK)
            }
        }
        val ctx = RuntimeEnvironment.getApplication()

        val resolver = WrappedCharacterArtworkResolver(ctx, imageLoader)
        val res = resolver.resolveAndWarm(
            testChar(stills = listOf("/still1.jpg"), backdrops = listOf("/backdrop1.jpg"), profiles = listOf("/profile1.jpg")),
        )
        assertThat(res.selectedUrl).isEqualTo("https://image.tmdb.org/t/p/w1280/backdrop1.jpg")
        assertThat(res.sourceKind).isEqualTo("TMDB_BACKDROP")
        assertThat(res.cacheHit).isTrue()
        assertThat(res.attributionNotice).contains("TMDB")

        // No paths -> clean fallback reason without crashing
        val emptyRes = resolver.resolveAndWarm(testChar())
        assertThat(emptyRes.selectedUrl).isNull()
        assertThat(emptyRes.fallbackReason).isEqualTo("NoVerifiedTmdbImagePaths")
    }
}
