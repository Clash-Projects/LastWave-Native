package com.lastwave.app.ui.skin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
fun MarketplaceScreen(onBack: () -> Unit, onEditTheme: (String) -> Unit) {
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
        if (tab == 0) SkinsScreen(onBack, onEditTheme, tabs) else SoundModulesScreen(onBack, tabs)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarketplaceTopBar(onBack: () -> Unit, tabs: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Column {
        TopAppBar(
            title = { Text(stringResource(R.string.marketplace_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.storage_back))
                }
            },
            actions = actions,
        )
        tabs()
    }
}
