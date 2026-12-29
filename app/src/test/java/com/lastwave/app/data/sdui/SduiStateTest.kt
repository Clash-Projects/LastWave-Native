package com.lastwave.app.data.sdui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SduiStateTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val phone = SduiDevice(version = 45, sdk = 34, tablet = false, language = "pt-BR")

    private fun campaign(
        id: String, priority: Int = 50, startsAt: Long? = null, endsAt: Long? = null,
        surface: String = "home", target: SduiTarget = SduiTarget(),
    ) = SduiCampaign(
        id, 1, surface, priority, startsAt, endsAt, dismissible = true, hideAfterClick = false, target = target,
        root = SduiNode(SduiLook(), SduiContent.Spacer(null)), tablet = null,
    )

    private fun state(vararg campaigns: SduiCampaign) = SduiState(SduiDocument(1800, campaigns.toList()), checkedAt = now, seed = "s")
    private fun SduiState.ids(surface: String = "home", device: SduiDevice = phone, at: Long = now) = shown(surface, device, at).map { it.id }

    @Test
    fun `the best eligible campaigns show, as many as the place allows`() {
        assertThat(state(campaign("a"), campaign("b", priority = 80)).ids()).containsExactly("b")
        val settings = state(*Array(3) { campaign("$it", priority = it, surface = "settings") })
        assertThat(settings.ids("settings")).containsExactly("2", "1").inOrder()
        assertThat(state(campaign("a"), campaign("b", priority = 80)).copy(hidden = setOf("b")).ids()).containsExactly("a")
        // One that killed the app must not keep the only place on Home.
        assertThat(state(campaign("a"), campaign("b", priority = 80).copy(rev = 7)).copy(blocked = setOf(campaign("b").copy(rev = 7).key)).ids()).containsExactly("a")
        assertThat(state(campaign("a")).ids("somewhere")).isEmpty()
    }

    @Test
    fun `campaigns start and end on server time`() {
        val s = state(campaign("a", startsAt = now + hour, endsAt = now + 2 * hour))
        assertThat(s.ids()).isEmpty()
        assertThat(s.nextChange(now)).isEqualTo(hour)
        assertThat(s.ids(at = now + hour)).containsExactly("a")
        assertThat(s.nextChange(now + hour)).isEqualTo(hour)
        assertThat(s.ids(at = now + 2 * hour)).isEmpty()
        assertThat(s.copy(clockOffset = hour).ids()).containsExactly("a")
    }

    @Test
    fun `one closed for the day returns at the next midnight`() {
        val midnight = SduiState.tomorrow(now)
        assertThat(midnight - now).isIn(com.google.common.collect.Range.openClosed(0L, 25 * hour))
        val closed = state(campaign("a")).copy(snoozed = mapOf("a" to midnight))
        assertThat(closed.ids()).isEmpty()
        assertThat(closed.nextChange(now)).isEqualTo(midnight - now)
        assertThat(closed.ids(at = midnight)).containsExactly("a")
    }

    @Test
    fun `nothing shows after three days without the server`() {
        assertThat(state(campaign("a")).ids(at = now + 71 * hour)).containsExactly("a")
        assertThat(state(campaign("a")).ids(at = now + 73 * hour)).isEmpty()
        assertThat(state(campaign("a")).copy(checkedAt = 0).ids()).isEmpty()
    }

    @Test
    fun `targets are checked on the phone`() {
        fun fits(target: SduiTarget, device: SduiDevice = phone) = state(campaign("a", target = target)).ids(device = device).isNotEmpty()
        assertThat(fits(SduiTarget(minVersion = 45, maxVersion = 45, minSdk = 34, form = "phone", languages = listOf("en", "pt")))).isTrue()
        assertThat(fits(SduiTarget(maxVersion = 44))).isFalse()
        assertThat(fits(SduiTarget(minSdk = 35))).isFalse()
        assertThat(fits(SduiTarget(form = "tablet"))).isFalse()
        assertThat(fits(SduiTarget(form = "tablet"), phone.copy(tablet = true))).isTrue()
        assertThat(fits(SduiTarget(languages = listOf("en")))).isFalse()
    }

    @Test
    fun `a rollout reaches its share, and raising it keeps everyone who had it`() {
        val phones = List(4000) { "seed$it" }
        fun reached(percent: Int) = phones.filter { seed ->
            state(campaign("a", target = SduiTarget(percent = percent))).copy(seed = seed).ids().isNotEmpty()
        }.toSet()
        val tenth = reached(10)
        assertThat(tenth.size).isIn(com.google.common.collect.Range.closed(300, 500))
        assertThat(reached(50)).containsAtLeastElementsIn(tenth)
        assertThat(reached(100)).hasSize(phones.size)
    }

    @Test
    fun `a preview comes first and ignores every rule`() {
        val preview = campaign("p", target = SduiTarget(maxVersion = 1)).copy(preview = true)
        assertThat(state(campaign("a")).copy(preview = preview).ids()).containsExactly("p", "a").inOrder()
    }
}
