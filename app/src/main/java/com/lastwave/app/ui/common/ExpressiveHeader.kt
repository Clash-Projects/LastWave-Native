package com.lastwave.app.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.IosHeaderButton
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.data.skin.SkinTopBar
import com.lastwave.app.ui.skin.LocalSkin
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lastwave.app.ui.theme.Backdrop
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import com.lastwave.app.ui.theme.headerLiquidGlass
import com.lastwave.app.ui.theme.GlassEdge
import com.lastwave.app.ui.theme.hideGlassEdgeRim
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.rememberLayerBackdrop

/** Only the bottom corners are rounded (24dp) for smooth full-bleed top alignment. */
private val HeaderShape @Composable @ReadOnlyComposable get() = SkinCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)

/**
 * Theme-tinted wash for the glass to blur when no content sits under the
 * header. Over the flat page colour the glass had nothing to refract and
 * read as a black bar.
 */
@Composable
internal fun headerGlassWash(): Brush {
    val scheme = MaterialTheme.colorScheme
    return Brush.horizontalGradient(
        listOf(
            scheme.primary.copy(alpha = 0.20f),
            scheme.tertiary.copy(alpha = 0.08f),
            scheme.secondary.copy(alpha = 0.16f),
        ),
    )
}

/**
 * The unified top container for all major screens.
 * Uses exact pure Kyant liquid glass chrome matching the navigation bar and player bar.
 * Window-inset aware: content pads for the status bar while the glass extends behind it.
 */
@Composable
fun ExpressiveHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    containerColor: Color = Color.Unspecified,
    backdrop: Backdrop? = null,
    /** Extra row drawn inside the same glass pane, under the title row
     *  (e.g. Home's chip strip), full width with no side padding. */
    bottomContent: (@Composable ColumnScope.() -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val liquidGlass = LocalLiquidGlass.current
    val isGlass = liquidGlass && isLiquidGlassBackdropSupported()
    val isDark = LocalIsDarkTheme.current
    val backgroundColor = MaterialTheme.colorScheme.background.copy(alpha = 1f)
    val topBar = LocalSkin.current?.chrome?.topBar ?: SkinTopBar.DEFAULT
    // Only where the bar is nothing but a title: its buttons stay, so nothing becomes unreachable.
    val hideBar = topBar == SkinTopBar.HIDDEN && onBack != null && titleContent == null && bottomContent == null
    val compact = topBar != SkinTopBar.DEFAULT
    val isCustomColor = hideBar || containerColor != Color.Unspecified
    val isTransparent = hideBar || containerColor == Color.Transparent

    // Local sibling backdrop so ExpressiveHeader is completely decoupled from
    // parent captures and never triggers HWUI render recursion.
    val headerBackdrop = rememberLayerBackdrop {
        drawRect(backgroundColor)
        drawContent()
    }

    val effectiveBackdrop = backdrop ?: headerBackdrop
    val useGlass = isGlass && !isCustomColor && effectiveBackdrop != null

    val resolvedContainerColor = when {
        hideBar -> Color.Transparent
        isCustomColor -> containerColor
        useGlass -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainer
    }

    Box(modifier.fillMaxWidth().zIndex(1f)) {
        if (useGlass && backdrop == null && headerBackdrop != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(HeaderShape)
                    .liquidGlassSource(headerBackdrop),
            ) {
                Box(Modifier.fillMaxSize().background(headerGlassWash()))
            }
        }

        Surface(
            shape = if (isTransparent) RectangleShape else HeaderShape,
            color = resolvedContainerColor,
            tonalElevation = 0.dp,
            shadowElevation = if (useGlass || isTransparent) 0.dp else 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                // Let the glass side rails paint into the screen, beyond the header bounds.
                .graphicsLayer { clip = false }
                .then(
                    if (useGlass && effectiveBackdrop != null) {
                        Modifier.headerLiquidGlass(
                            backdrop = effectiveBackdrop,
                            shape = HeaderShape,
                        )
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (useGlass && !isTransparent) {
                        Modifier.hideGlassEdgeRim(GlassEdge.Top, backgroundColor)
                    } else {
                        Modifier
                    }
                ),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    )
                    .padding(bottom = if (bottomContent != null || compact) 4.dp else 10.dp),
            ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 2.dp, bottom = if (bottomContent != null) 4.dp else 0.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        if (LocalIosTheme.current) {
                            IosHeaderButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                        } else FilledTonalIconButton(
                            onClick = onBack,
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (useGlass) Color.White.copy(alpha = if (isDark) 0.12f else 0.20f)
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = if (useGlass) (if (isDark) Color.White else Color.Black)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(Modifier.width(12.dp))
                    }

                    Column(Modifier.weight(1f)) {
                        if (titleContent != null) {
                            titleContent()
                        } else if (hideBar) {
                            Spacer(Modifier.fillMaxWidth().height(1.dp).semantics { contentDescription = title })
                        } else {
                            Text(
                                title,
                                style = if (compact) MaterialTheme.typography.titleLarge else if (LocalIosTheme.current) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (useGlass) (if (isDark) Color.White else Color.Black)
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        subtitle?.takeUnless { compact }?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (useGlass) (if (isDark) Color.White.copy(alpha = 0.7f) else Color.Black.copy(alpha = 0.7f))
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        actions()
                    }
                }
            }
            bottomContent?.invoke(this)
            }
        }
    }
}

/**
 * A trailing action icon for [ExpressiveHeader] styled with glass-compatible translucent tonal styling
 * or solid tonal container styling when Liquid Glass is off.
 */
@Composable
fun HeaderActionIcon(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
) {
    if (LocalIosTheme.current) {
        IosHeaderButton(onClick) { Icon(icon, contentDescription, Modifier.size(22.dp)) }
        return
    }
    val isGlass = LocalLiquidGlass.current && isLiquidGlassBackdropSupported()
    val isDark = LocalIsDarkTheme.current
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (isGlass) Color.White.copy(alpha = if (isDark) 0.12f else 0.20f)
            else MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = if (isGlass) (if (isDark) Color.White else Color.Black)
            else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Icon(icon, contentDescription = contentDescription)
    }
}

/**
 * A trailing [ExpressiveHeader] action with custom content, such as the profile
 * avatar. The label is set on the merged button so TalkBack announces it even
 * when the content itself is a decorative image.
 */
@Composable
fun HeaderActionButton(
    label: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (LocalIosTheme.current) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { content() }
        return
    }
    IconButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        content()
    }
}
