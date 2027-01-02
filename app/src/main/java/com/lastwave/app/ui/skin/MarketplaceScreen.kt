package com.lastwave.app.ui.skin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import com.lastwave.app.ui.common.groupContainer
import com.lastwave.app.ui.common.groupShape
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.ExpressiveHeader
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.ui.common.ConnectedButtonGroup
import com.lastwave.app.ui.common.ConnectedButtonItem
import com.lastwave.app.ui.sound.SoundModulesScreen

/** Everything that can be added to the app, in one place: themes on one tab, sound modules on the other. */
@Composable
fun MarketplaceScreen(onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = @Composable {
        ConnectedButtonGroup(
            items = listOf(
                ConnectedButtonItem(stringResource(R.string.skin_title), Icons.Rounded.Style),
                ConnectedButtonItem(stringResource(R.string.sound_title), Icons.Rounded.GraphicEq),
            ),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    // Each tab keeps its scroll position while the other is shown.
    rememberSaveableStateHolder().SaveableStateProvider(tab) {
        if (tab == 0) SkinsScreen(onBack, tabs) else SoundModulesScreen(onBack, tabs)
    }
}

@Composable
internal fun MarketplaceTopBar(onBack: () -> Unit, tabs: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit) {
    ExpressiveHeader(
        title = stringResource(R.string.marketplace_title),
        onBack = onBack,
        bottomContent = { tabs() },
        actions = actions,
    )
}

@Composable
internal fun MarketSegment(index: Int, count: Int, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = GroupGap),
        shape = groupShape(groupPositionFor(index, count)),
        color = groupContainer,
    ) {
        Column { content() }
    }
}
