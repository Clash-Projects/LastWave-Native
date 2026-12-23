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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SoundModulesTest {
    @get:Rule val folder = TemporaryFolder()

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
        SoundModules(context, dataStore, online, updates, CoroutineScope(Job()))
    }

    private fun listed(version: String) =
        OnlineSkin("deep", "Deep", null, version, null, null, "https://github.com/deep.json".toHttpUrl(), "0".repeat(64), 100, 1)

    private fun serve(id: String, version: String) = coEvery { online.download(any(), any()) } answers {
        secondArg<File>().writeText("""{"id":"$id","name":"Deep","version":"$version","blocks":[{"type":"gain","level":0.5}]}""")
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
        assertThat(modules.stateOf(listed("1.1"), modules.installed.value)).isEqualTo(OnlineSkinState.INSTALLED)

        modules.delete("deep")
        assertThat(modules.installed.value).isEmpty()
        assertThat(modules.canUpdate(modules.installed.value)).isFalse()
    }

    @Test
    fun `a file that is not the listed module or that the engine refuses is not kept`() {
        serve("other", "1.0")
        assertThrows(InvalidSound::class.java) { runBlocking { modules.install(listed("1.0")) { null } } }
        serve("deep", "1.0")
        assertThrows(InvalidSound::class.java) { runBlocking { modules.install(listed("1.0")) { "too heavy" } } }
        assertThat(modules.installed.value).isEmpty()
    }
}
