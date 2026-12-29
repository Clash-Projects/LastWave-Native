package com.lastwave.app.ui.common

import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * Shared Material You Expressive header action button (Shuffle / Add to Queue).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveHeaderIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current

    FilledTonalIconButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = modifier.size(38.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun ExpressiveShuffleButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) = ExpressiveHeaderIconButton(
    icon = Icons.Rounded.Shuffle,
    onClick = onClick,
    contentDescription = contentDescription,
    modifier = modifier,
)

@Composable
fun ExpressiveAddToQueueButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) = ExpressiveHeaderIconButton(
    icon = if (com.lastwave.app.ui.theme.LocalIosTheme.current) Icons.Rounded.QueuePlayNext
        else Icons.AutoMirrored.Rounded.PlaylistPlay,
    onClick = onClick,
    contentDescription = contentDescription,
    modifier = modifier,
)
