package com.lastwave.app.ui.wrapped.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.ui.wrapped.theme.WrappedType

/** Reserves status-bar + cutout insets plus persistent WrappedHeader height for slide foregrounds. */
@Composable
fun Modifier.wrappedHeaderClearance(): Modifier =
    windowInsetsPadding(
        WindowInsets.statusBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ).padding(top = 92.dp)

/**
 * Single persistent top story header rendered outside slide transition animations so
 * logos, chapter titles, progress bars, and controls never ghost across transitions.
 */
@Composable
fun WrappedHeader(
    slideIndex: Int,
    totalSlides: Int,
    label: String,
    labelColor: Color,
    barActiveColor: Color,
    barCurrentColor: Color = barActiveColor,
    barInactiveColor: Color,
    buttonContainerColor: Color,
    buttonContentColor: Color,
    activeProgressProvider: () -> Float,
    isCompleted: Boolean = false,
    onGoTo: (Int) -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animLabelColor by animateColorAsState(labelColor, tween(220), label = "hdrLabel")
    val animActiveColor by animateColorAsState(barActiveColor, tween(220), label = "hdrActive")
    val animCurrentColor by animateColorAsState(barCurrentColor, tween(220), label = "hdrCurr")
    val animInactiveColor by animateColorAsState(barInactiveColor, tween(220), label = "hdrInactive")
    val animBtnContainer by animateColorAsState(buttonContainerColor, tween(220), label = "hdrBtnBg")
    val animBtnContent by animateColorAsState(buttonContentColor, tween(220), label = "hdrBtnFg")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .padding(top = 12.dp, start = 24.dp, end = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 10-segment timed Stories progress strip; active segment updates in Canvas draw phase
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in 0 until totalSlides) {
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onGoTo(i) },
                        )
                        .semantics { contentDescription = "Slide ${i + 1}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                    ) {
                        val radius = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                            color = animInactiveColor,
                            cornerRadius = radius,
                        )
                        val fillFraction = when {
                            i < slideIndex -> 1f
                            i == slideIndex -> if (isCompleted) 1f else activeProgressProvider().coerceIn(0f, 1f)
                            else -> 0f
                        }
                        if (fillFraction > 0f) {
                            drawRoundRect(
                                color = if (i == slideIndex) animCurrentColor else animActiveColor,
                                size = Size(width = size.width * fillFraction, height = size.height),
                                cornerRadius = radius,
                            )
                        }
                    }
                }
            }
        }

        // Top-left official LastWave default logo + slide/brand label + Share / Close controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.wrapped_logo_default),
                    contentDescription = "LastWave",
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = label.uppercase(),
                    style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                    color = animLabelColor,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                HeaderActionIcon(
                    icon = Icons.Rounded.IosShare,
                    contentDescription = "Share slide",
                    containerColor = animBtnContainer,
                    contentColor = animBtnContent,
                    onClick = onShare,
                )
                HeaderActionIcon(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close recap",
                    containerColor = animBtnContainer,
                    contentColor = animBtnContent,
                    onClick = onClose,
                )
            }
        }
    }
}

@Composable
private fun HeaderActionIcon(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
