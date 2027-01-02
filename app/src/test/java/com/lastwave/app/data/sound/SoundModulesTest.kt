package com.lastwave.app.data.sound

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.skin.OnlineSkins
import com.lastwave.app.data.update.AppUpdateManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SoundModulesTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(Job())
    private val online = mockk<OnlineSkins>()
    private val modules by lazy {
        val context = mockk<Context> {
            every { filesDir } returns folder.root
            every { cacheDir } returns folder.root
        }
        val dataStore = mockk<DataStore<Preferences>> {
            every { data } returns flowOf(emptyPreferences())
            coEvery { updateData(any()) } returns emptyPreferences()
        }
        val updates = mockk<AppUpdateManager> { every { isNewerVersion(any(), any()) } answers { firstArg<String>() > secondArg<String>() } }
        SoundModules(context, dataStore, online, updates, scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun listed(version: String) =
        OnlineSkin("deep", "Deep", null, version, null, null, "https://github.com/deep.json".toHttpUrl(), "0".repeat(64), 100, 1)

    private fun serve(id: String, version: String) = coEvery { online.download(any(), any()) } answers {
        ZipOutputStream(secondArg<File>().outputStream()).use { zip ->
            val manifest = """{"id":"$id","name":"Deep","version":"$version","logo":"logo.png","blocks":[{"type":"gain","level":0.5}]}"""
            for ((name, text) in listOf("sound.json" to manifest, "logo.png" to "picture $version", "../else.txt" to "no")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
    }

    @Test
    fun `a module from the list is installed, updated and removed`() = runBlocking {
        assertThat(modules.stateOf(listed("1.0"), modules.installed.value)).isEqualTo(OnlineSkinState.AVAILABLE)

        serve("deep", "1.0")
        modules.install(listed("1.0")) { null }
        assertThat(modules.stateOf(listed("1.0"), modules.installed.value)).isEqualTo(OnlineSkinState.INSTALLED)
        assertThat(modules.stateOf(listed("1.1"), modules.installed.value)).isEqualTo(OnlineSkinState.UPDATE)

        serve("deep", "1.1")
        modules.install(listed("1.1")) { null }
        assertThat(modules.installed.value.single().version).isEqualTo("1.1")
        assertThat(modules.logoOf("deep").readText()).isEqualTo("picture 1.1")
        assertThat(File(folder.root, "sounds").list()!!.toList()).containsExactly("deep.json", "deep.logo", "deep.online")
        assertThat(modules.stateOf(listed("1.1"), modules.installed.value)).isEqualTo(OnlineSkinState.INSTALLED)

        modules.delete("deep")
        assertThat(modules.installed.value).isEmpty()
        assertThat(modules.logoOf("deep").exists()).isFalse()
    }

    @Test
    fun `a file that is not the listed module or that the engine refuses is not kept`() {
        serve("other", "1.0")
        assertThrows(InvalidSound::class.java) { runBlocking { modules.install(listed("1.0")) { null } } }
        serve("deep", "1.0")
        assertThrows(InvalidSound::class.java) { runBlocking { modules.install(listed("1.0")) { "too heavy" } } }
        assertThat(modules.installed.value).isEmpty()
    }

    @Test
    fun `trying a module out leaves the choice alone`() = runBlocking {
        serve("mine", "1.0")
        modules.install(listed("1.0").copy(id = "mine")) { null }
        modules.turnOn("mine")
        serve("deep", "1.0")
        modules.startTrying("deep", modules.fetchForTrying(listed("1.0")) { null })
        assertThat(modules.active.value!!.id).isEqualTo("deep")
        assertThat(modules.installed.value.map { it.id }).containsExactly("mine")
        modules.stopTrying()
        assertThat(modules.active.value!!.id).isEqualTo("mine")

        modules.startTrying("deep", modules.fetchForTrying(listed("1.0")) { null })
        modules.turnOn(null)
        modules.stopTrying()
        assertThat(modules.active.value).isNull()
    }
}
