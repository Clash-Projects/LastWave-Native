package com.lastwave.app.ui.wrapped.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Reserves navigation-bar + cutout insets plus persistent WrappedFooterNav height. */
@Composable
fun Modifier.wrappedFooterClearance(): Modifier =
    windowInsetsPadding(
        WindowInsets.navigationBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
    ).padding(bottom = 64.dp)

@Composable
fun WrappedFooterNav(
    onPrev: () -> Unit,
    onNext: () -> Unit,
    prevColor: Color,
    nextColor: Color,
    prevLabel: String = "Prev",
    nextLabel: String = "Next",
    nextIsReplay: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val animPrev by animateColorAsState(prevColor, tween(220), label = "ftrPrev")
    val animNext by animateColorAsState(nextColor, tween(220), label = "ftrNext")

    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FooterActionButton(
            label = prevLabel,
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            leadingIcon = true,
            color = animPrev,
            onClick = onPrev,
        )
        FooterActionButton(
            label = nextLabel,
            icon = if (nextIsReplay) Icons.Rounded.Refresh else Icons.AutoMirrored.Rounded.ArrowForward,
            leadingIcon = false,
            color = animNext,
            onClick = onNext,
        )
    }
}

@Composable
private fun FooterActionButton(
    label: String,
    icon: ImageVector,
    leadingIcon: Boolean,
    color: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .padding(vertical = 4.dp)
            .prismCapsule(primary = !leadingIcon)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leadingIcon) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        }
        Text(
            text = label.uppercase(),
            style = PrismType.mono.copy(letterSpacing = 2.2.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            color = color,
        )
        if (!leadingIcon) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        }
    }
}
