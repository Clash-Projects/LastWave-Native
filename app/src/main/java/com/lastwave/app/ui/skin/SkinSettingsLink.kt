package com.lastwave.app.ui.skin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinAppPage
import com.lastwave.app.data.skin.visibleBlocks
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SectionLabel
import com.lastwave.app.ui.settings.SettingsActionCard
import com.lastwave.app.ui.settings.SettingsGroup
import com.lastwave.app.ui.settings.SettingsTab
import java.util.concurrent.atomic.AtomicReference

/** Where Settings should open next, set by a skin page's settings blocks just before they open it. */
internal object SkinSettingsLink {
    private val pending = AtomicReference<Pair<SettingsTab, String?>?>(null)

    fun open(tab: SettingsTab, entry: String?) = pending.set(tab to entry)

    fun take(): Pair<SettingsTab, String?>? = pending.getAndSet(null)
}

/** The on skin's own pages that ask to be listed in Settings. */
@Composable
internal fun skinSettingsPages(): List<SkinAppPage> {
    val skin = LocalSkin.current ?: return emptyList()
    return remember(skin) { skin.pages.filter { it.inSettings && it.visibleBlocks(skin).isNotEmpty() } }
}

internal fun LazyListScope.skinSettingsRows(pages: List<SkinAppPage>) {
    if (pages.isEmpty()) return
    item {
        val navigate = LocalSkinNavigate.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel(stringResource(R.string.skin_page_settings_section))
            SettingsGroup(rowCount = pages.size) { index, position ->
                val page = pages[index]
                SettingsActionCard(
                    icon = Icons.Rounded.Palette,
                    iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                    iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                    title = page.title.ifBlank { page.id },
                    subtitle = "",
                    onClick = { navigate(Screen.SkinPage.createRoute(page.id)) },
                    position = position,
                )
            }
        }
    }
}
