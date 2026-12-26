package com.lastwave.app.data.skin

import android.content.Context
import android.content.SharedPreferences
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test
import java.io.IOException

class PluginCatalogTest {
    private val online = mockk<OnlineSkins>()
    private var kept: String? = null
    private val catalog = run {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putString(any(), any()) } answers {
            kept = secondArg()
            editor
        }
        val prefs = mockk<SharedPreferences> {
            every { getString("SKIN", null) } answers { kept }
            every { edit() } returns editor
        }
        PluginCatalog(mockk<Context> { every { getSharedPreferences(any(), any()) } returns prefs }, online)
    }
    private val theirs = GithubRepo("someone", "skins")

    private fun skin(id: String, repo: GithubRepo) =
        OnlineSkin(id, id, null, "1.0", null, null, "https://github.com/x.lwp".toHttpUrl(), "0".repeat(64), 1, 1, repo = repo)

    @Test fun anAddedRepoJoinsTheListButReplacesNothingInIt() = runBlocking {
        coEvery { online.list(PluginKind.SKIN, OnlineSkins.OWN, any()) } returns listOf(skin("a", OnlineSkins.OWN))
        coEvery { online.list(PluginKind.SKIN, theirs, any()) } returns listOf(skin("a", theirs), skin("b", theirs))
        assertThat(catalog.find(PluginKind.SKIN, "someone/skins")).isEqualTo(GithubFind.Repo(2))
        catalog.find(PluginKind.SKIN, "https://github.com/Someone/Skins".lowercase())
        assertThat(catalog.repos(PluginKind.SKIN)).containsExactly(theirs)
        assertThat(catalog.load(PluginKind.SKIN, saved = false).map { it.id to it.repo }).containsExactly("a" to OnlineSkins.OWN, "b" to theirs).inOrder()

        coEvery { online.list(PluginKind.SKIN, theirs, any()) } throws IOException("gone")
        assertThat(catalog.load(PluginKind.SKIN, saved = false).map { it.id }).containsExactly("a")
        catalog.removeRepo(PluginKind.SKIN, theirs)
        assertThat(catalog.repos(PluginKind.SKIN)).isEmpty()
    }

    @Test fun aRepoWithoutAListOffersItsReleaseOrItself() = runBlocking {
        coEvery { online.list(any(), any(), any()) } throws OnlineSkins.HttpStatus(404)
        coEvery { online.releaseFiles(theirs, null) } returns listOf("https://github.com/someone/skins/releases/download/v1/night.lwp".toHttpUrl())
        assertThat((catalog.find(PluginKind.SKIN, "someone/skins") as GithubFind.Packages).all.single().name).isEqualTo("night.lwp")
        coEvery { online.releaseFiles(theirs, null) } returns emptyList()
        val whole = (catalog.find(PluginKind.SKIN, "someone/skins") as GithubFind.Packages).all.single()
        assertThat(whole.file).isNull()
        assertThat(whole.name).isEqualTo("skins")
        assertThat(runCatching { catalog.find(PluginKind.SKIN, "nonsense") }.exceptionOrNull()).isInstanceOf(SkinParser.InvalidSkin::class.java)
    }
}
