package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GithubLinkTest {
    private val repo = GithubRepo("some-one", "my.skins")

    @Test fun readsEveryWayToNameARepo() {
        for (text in listOf("some-one/my.skins", " github.com/some-one/my.skins ", "http://github.com/some-one/my.skins", "https://www.github.com/some-one/my.skins/",
            "https://github.com/some-one/my.skins.git", "https://github.com/some-one/my.skins?tab=readme#x", "https://github.com/some-one/my.skins/releases")) {
            assertThat(GithubLink.parse(text)).isEqualTo(GithubLink(repo))
        }
    }

    @Test fun readsFoldersFilesAndReleases() {
        val home = "https://github.com/some-one/my.skins"
        assertThat(GithubLink.parse("$home/tree/dev")).isEqualTo(GithubLink(repo, "dev"))
        assertThat(GithubLink.parse("$home/tree/main/a/b")).isEqualTo(GithubLink(repo, "main", listOf("a", "b")))
        assertThat(GithubLink.parse("$home/blob/main/a/sound.json")).isEqualTo(GithubLink(repo, "main", listOf("a")))
        assertThat(GithubLink.parse("$home/releases/tag/v1")).isEqualTo(GithubLink(repo, tag = "v1"))
        assertThat(GithubLink.parse("$home/releases/download/v1/x.lwp")!!.file.toString()).isEqualTo("$home/releases/download/v1/x.lwp")
        val raw = "https://raw.githubusercontent.com/some-one/my.skins/main/a/x.lwp"
        assertThat(GithubLink.parse("$home/blob/main/a/x.lwp")!!.file.toString()).isEqualTo(raw)
        assertThat(GithubLink.parse(raw)!!.file.toString()).isEqualTo(raw)
    }

    @Test fun refusesWhatIsNotARepoOnGitHub() {
        for (text in listOf("", "hello", "https://github.com/some-one", "https://example.com/some-one/my.skins", "https://github.com.evil.example/a/b", "a b/c", "a/.."))
            assertThat(GithubLink.parse(text)).isNull()
    }
}
