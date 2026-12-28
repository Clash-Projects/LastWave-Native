package com.lastwave.app.ui.wrapped.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Refresh
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

/** Reserves navigation-bar + cutout insets plus persistent WrappedFooterNav height. */
@Composable
fun Modifier.wrappedFooterClearance(): Modifier =
    windowInsetsPadding(
        WindowInsets.navigationBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
    ).padding(bottom = 80.dp)

/** Round tonal back button and a filled pill for the forward action, coloured by the slide. */
@Composable
fun WrappedFooterNav(
    onPrev: () -> Unit,
    onNext: () -> Unit,
    nextLabel: String = "Next",
    nextIsReplay: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalWrappedPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(
            onClick = onPrev,
            modifier = Modifier.size(56.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = palette.fg.copy(alpha = 0.14f),
                contentColor = palette.fg,
            ),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous slide")
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onNext,
            modifier = Modifier.height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.base),
            contentPadding = ButtonDefaults.ContentPadding,
        ) {
            Text(nextLabel, style = Xp.label.copy(fontSize = Xp.body.fontSize))
            Spacer(Modifier.width(8.dp))
            Icon(
                if (nextIsReplay) Icons.Rounded.Refresh else Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
