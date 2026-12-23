package com.lastwave.app.ui.skin

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.lastwave.app.R

/** Why the setting being drawn can't be changed now, for its card to say; null when it can. */
internal val LocalSettingLock = compositionLocalOf<String?> { null }

/**
 * A setting that a skin on takes over, by the name [com.lastwave.app.data.skin.SkinSet.locks] gives it: shown
 * greyed out with the skin's name until that part of the skin is off. [card] false is for a control
 * that is not one of the settings cards, which know how to do this themselves.
 */
@Composable
internal fun SkinLocked(setting: String, card: Boolean = true, content: @Composable () -> Unit) {
    val skins = LocalSkins.current
    val skin = remember(skins) { skins.locks }[setting]
    val lock = skin?.let { stringResource(R.string.skin_controlled_by, it) }
    if (lock == null || card) {
        CompositionLocalProvider(LocalSettingLock provides lock, content = content)
        return
    }
    Column {
        Box(
            Modifier
                .alpha(0.45f)
                // A screen reader hears the line below in place of controls that do nothing.
                .clearAndSetSemantics {}
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.pressed != it.previousPressed) it.consume() }
                    }
                },
        ) { content() }
        Text(
            lock,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
}
