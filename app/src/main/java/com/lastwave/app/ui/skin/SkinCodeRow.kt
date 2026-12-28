package com.lastwave.app.ui.skin

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.lastwave.app.ui.skin.SkinModalBottomSheet as ModalBottomSheet
import com.lastwave.app.ui.theme.ThemedSwitch as Switch
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinCodeConsent
import com.lastwave.app.data.skin.SkinCodeRef
import com.lastwave.app.data.skin.SkinCodeStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The switch for a skin's code; turning it on asks first. Draws nothing for a skin without code. */
@Composable
internal fun SkinCodeRow(skin: Skin) {
    if (skin.code == null) return
    val context = LocalContext.current.applicationContext
    val consent = remember { SkinCodeConsent(context) }
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1
    // Null while reading, empty for a file that can't be used.
    val fingerprint by produceState<String?>(null, skin.id, skin.stamp, skin.code) {
        value = withContext(Dispatchers.IO) { consent.read(skin)?.let(SkinCodeRef::fingerprint).orEmpty() }
    }
    var status by remember(skin.id) { mutableStateOf(SkinCodeStatus.OFF) }
    DisposableEffect(skin.id, fingerprint) {
        val update = { status = consent.status(skin.id, fingerprint.orEmpty()) }
        // Also follows the player, which stops code that keeps crashing.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update() }
        update()
        consent.watch(listener)
        onDispose { consent.unwatch(listener) }
    }
    // The fingerprint the sheet was opened for: the user's yes is for exactly that file.
    var asking by remember(skin.id) { mutableStateOf<String?>(null) }
    val on = supported && status == SkinCodeStatus.ON
    val usable = supported && !fingerprint.isNullOrEmpty()
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, enabled = usable, role = Role.Switch) { if (it) asking = fingerprint else consent.forget(skin.id) }
            .padding(start = 40.dp),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        headlineContent = { Text(stringResource(R.string.skin_code_title)) },
        supportingContent = {
            Text(
                stringResource(
                    when {
                        !supported -> R.string.skin_code_unsupported
                        fingerprint == "" -> R.string.skin_code_unusable
                        status == SkinCodeStatus.STOPPED -> R.string.skin_code_stopped
                        on -> R.string.skin_code_on
                        else -> R.string.skin_code_off
                    },
                ),
            )
        },
        trailingContent = { Switch(checked = on, onCheckedChange = null, onDragCommit = { if (it) asking = fingerprint else consent.forget(skin.id) }, enabled = usable) },
    )
    asking?.let { allowed ->
        SkinCodeSheet(
            skin.name, allowed,
            onAllow = {
                asking = null
                consent.allow(skin.id, allowed)
            },
            onDismiss = { asking = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkinCodeSheet(name: String, fingerprint: String, onAllow: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.skin_code_ask_title, name), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.skin_code_ask_warning), color = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.skin_code_ask_limits))
            Text(stringResource(R.string.skin_code_ask_again))
            Text(
                stringResource(R.string.skin_code_fingerprint, fingerprint),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Saying no is the prominent choice.
                Button(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
                TextButton(onClick = onAllow) { Text(stringResource(R.string.skin_code_allow)) }
            }
        }
    }
}
