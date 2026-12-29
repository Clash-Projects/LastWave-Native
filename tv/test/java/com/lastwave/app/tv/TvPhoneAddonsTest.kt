package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import java.util.Base64
import org.junit.Test

class TvPhoneAddonsTest {
    // Made by the page's own seal() in tvaddons/public/link.js.
    private val key = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
    private val sealed = Base64.getUrlDecoder().decode(
        "srXO7g3sslVa-uWyntG9DQAmwqRS0BIJxcz771jRsPkEj6jbUbHXOLgnw7z2AyYUPqvpK53eoc3xdK5ZviokxhS-HG9z1ZGTyKqRo7ct_LfKfJJD",
    )

    @Test fun `opens the list the page on the phone sends`() {
        assertThat(TvPhoneLink(key = key).open(sealed)).containsExactly("https://one.example/manifest.json", "https://two.example/ü").inOrder()
    }

    @Test fun `refuses a list locked with another key, changed or cut short`() {
        assertThat(TvPhoneLink().open(sealed)).isNull()
        assertThat(TvPhoneLink(key = key).open(sealed.clone().also { it[20] = (it[20] + 1).toByte() })).isNull()
        assertThat(TvPhoneLink(key = key).open(ByteArray(4))).isNull()
    }

    @Test fun `every code is new and has the form the page reads`() {
        val address = TvPhoneLink().address
        assertThat(address).matches("https://tvaddons\\.clashgram\\.org/#[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}")
        assertThat(TvPhoneLink().address).isNotEqualTo(address)
    }
}
