package com.lastwave.app.data.skin

import android.app.Application
import android.content.Context
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class SkinCodeTest {
    @get:Rule val folder = TemporaryFolder()

    private fun ref(json: String) = SkinCodeRef.parse(Json.parseToJsonElement(json) as JsonObject)

    private fun dex(size: Int = 200, fill: Byte = 1) = ByteArray(size) { fill }.also { bytes ->
        "dex\n035\u0000".forEachIndexed { i, c -> bytes[i] = c.code.toByte() }
        for (i in 0..3) bytes[32 + i] = (size shr (8 * i)).toByte()
    }

    private fun consent() = SkinCodeConsent(
        RuntimeEnvironment.getApplication().getSharedPreferences("code-test-${System.nanoTime()}", Context.MODE_PRIVATE),
    )

    private fun skin(bytes: ByteArray?): Skin {
        val dir = folder.newFolder()
        bytes?.let { File(dir, "code.dex").writeBytes(it) }
        return Skin("s", "S", null, null, dir, theme = SkinTheme(), player = null, code = SkinCodeRef("code.dex", "a.B"))
    }

    @Test fun readsOnlyADexAndAClassName() {
        assertThat(ref("""{ "file": "code/main.dex", "class": "com.me.Skin" }""")).isEqualTo(SkinCodeRef("code/main.dex", "com.me.Skin"))
        assertThat(ref("""{ "file": "lib/evil.so", "class": "a.B" }""")).isNull()
        assertThat(ref("""{ "file": "../x.dex", "class": "a.B" }""")).isNull()
        assertThat(ref("""{ "file": "x.dex", "class": "a.B; rm" }""")).isNull()
        assertThat(ref("""{ "file": "x.dex" }""")).isNull()
        assertThat(SkinParser.parse("""{ "name": "n", "code": { "file": "x.dex", "class": "a.B" } }""", File("d"), "f").code)
            .isEqualTo(SkinCodeRef("x.dex", "a.B"))
    }

    @Test fun takesOnlyWholeDexFilesUpTo8Mb() {
        assertThat(SkinCodeRef.readDex(dex().inputStream())).isEqualTo(dex())
        assertThat(SkinCodeRef.readDex(dex().copyOf(150).inputStream())).isNull()
        assertThat(SkinCodeRef.readDex(dex().also { it[0] = 'P'.code.toByte() }.inputStream())).isNull()
        assertThat(SkinCodeRef.readDex(ByteArray(10).inputStream())).isNull()
        assertThat(SkinCodeRef.readDex(dex(SkinCodeRef.MAX_BYTES + 1).inputStream())).isNull()
    }

    @Test fun allowingIsForOneExactFile() {
        val consent = consent()
        val first = skin(dex())
        val print = SkinCodeRef.fingerprint(dex())
        assertThat(consent.allowedDex(first)).isNull()
        consent.allow("s", print)
        assertThat(consent.allowedDex(first)).isEqualTo(dex())
        assertThat(consent.allowedDex(skin(dex(fill = 2)))).isNull()
        assertThat(consent.status("s", "")).isEqualTo(SkinCodeStatus.OFF)
        consent.forget("s")
        assertThat(consent.allowedDex(first)).isNull()
    }

    @Test fun anImportWithOtherCodeTurnsItOff() {
        val consent = consent()
        consent.allow("s", SkinCodeRef.fingerprint(dex()))
        consent.recheck(skin(dex()))
        assertThat(consent.status("s", SkinCodeRef.fingerprint(dex()))).isEqualTo(SkinCodeStatus.ON)
        consent.recheck(skin(dex(fill = 2)))
        assertThat(consent.status("s", SkinCodeRef.fingerprint(dex()))).isEqualTo(SkinCodeStatus.OFF)
    }

    @Test fun repeatedCrashesStopItUntilAllowedAgain() {
        val consent = consent()
        val print = SkinCodeRef.fingerprint(dex())
        consent.allow("s", print)
        repeat(2) { consent.recordFailure("s") }
        assertThat(consent.status("s", print)).isEqualTo(SkinCodeStatus.ON)
        consent.recordFailure("s")
        assertThat(consent.status("s", print)).isEqualTo(SkinCodeStatus.STOPPED)
        assertThat(consent.allowedDex(skin(dex()))).isNull()
        consent.allow("s", print)
        assertThat(consent.status("s", print)).isEqualTo(SkinCodeStatus.ON)
    }
}
