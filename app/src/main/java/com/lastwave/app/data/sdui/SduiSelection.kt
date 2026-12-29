package com.lastwave.app.data.sdui

import java.util.concurrent.TimeUnit

/** Everything the choice of campaigns depends on, except the time. */
data class SduiState(
    val document: SduiDocument = SduiDocument(1800L, emptyList()),
    /** Device clock at the last successful check. */
    val checkedAt: Long = 0L,
    /** Server clock minus device clock, for phones whose clock is wrong. */
    val clockOffset: Long = 0L,
    /** Campaigns the user closed or finished with. */
    val hidden: Set<String> = emptySet(),
    /** Keys of the campaigns that killed the app; dropped early so the next best one takes their place. */
    val blocked: Set<String> = emptySet(),
    /** Random per install and never sent; spreads `percent` rollouts. */
    val seed: String = "",
    val preview: SduiCampaign? = null,
) {
    /** The campaigns to show, best first. */
    fun shown(surface: String, device: SduiDevice, now: Long): List<SduiCampaign> {
        val live = if (now - checkedAt !in -STALE_MS..STALE_MS) emptyList() else document.campaigns.filter {
            it.surface == surface && it.id !in hidden && it.key !in blocked && it.runsAt(now + clockOffset) && it.target.matches(device) &&
                bucket(it.id) < it.target.percent
        }.sortedByDescending { it.priority }.take(LIMIT[surface] ?: 1)
        return listOfNotNull(preview?.takeIf { it.surface == surface }) + live
    }

    /** Milliseconds until a start, an end or staleness can change [shown]. */
    fun nextChange(now: Long): Long? = document.campaigns
        .flatMap { listOfNotNull(it.startsAt, it.endsAt) }
        .map { it - clockOffset }
        .plus(checkedAt + STALE_MS + 1)
        .filter { it > now }
        .minOrNull()?.minus(now)

    private fun bucket(id: String) = Math.floorMod((seed + id).hashCode(), 100)

    private fun SduiCampaign.runsAt(time: Long) = (startsAt ?: 0L) <= time && time < (endsAt ?: Long.MAX_VALUE)

    private fun SduiTarget.matches(device: SduiDevice) =
        device.version in minVersion..maxVersion && device.sdk >= minSdk &&
            (form == null || (form == "tablet") == device.tablet) &&
            (languages.isEmpty() || device.language in languages || device.language.substringBefore('-') in languages)

    companion object {
        /** Without a successful check for this long nothing shows: a takedown may have been missed. */
        val STALE_MS = TimeUnit.HOURS.toMillis(72)
        private val LIMIT = mapOf("home" to 1, "settings" to 2)
    }
}
