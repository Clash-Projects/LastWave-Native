package com.lastwave.app.ui.skin

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinBubble
import com.lastwave.app.data.skin.SkinBubbleLayout
import com.lastwave.app.data.skin.SkinMenuItem

/** A free-form element's menu in the skin's own bubble, over a dimmed and, on Android 12+, blurred app. */
@Composable
internal fun SkinBubbleMenu(look: SkinBubble, items: List<SkinMenuItem>, page: SkinPage, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val blurPx = with(LocalDensity.current) { look.blur.dp.roundToPx() }
        SideEffect {
            window?.setDimAmount(look.dim)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0) {
                window?.let {
                    it.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    it.attributes = it.attributes.apply { blurBehindRadius = blurPx }
                }
            }
        }
        val fill = look.fill?.toColor() ?: MaterialTheme.colorScheme.surfaceContainerHigh
        val ink = look.ink?.toColor() ?: inkOn(fill)
        val shape = RoundedCornerShape(look.corner.dp)
        val border = if (look.borderWidth > 0f) BorderStroke(look.borderWidth.dp, look.borderColor?.toColor() ?: MaterialTheme.colorScheme.outline) else null
        val pick = { item: SkinMenuItem ->
            onDismiss()
            item.action?.let { page.run(it) }
            item.toggle?.let { page.toggle(it) }
            Unit
        }
        // A tap beside the bubble closes it, as outside a dropdown.
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.skin_chrome_close_menu), onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            when (look.layout) {
                SkinBubbleLayout.STACK -> Column(Modifier.widthIn(min = 200.dp, max = 320.dp).surface(fill, shape, border)) {
                    items.forEach { BubbleItem(it, page, ink, pick, Modifier.fillMaxWidth()) }
                }
                SkinBubbleLayout.PILL -> Row(Modifier.padding(16.dp).surface(fill, RoundedCornerShape(50), border).horizontalScroll(rememberScrollState())) {
                    items.forEach { BubbleItem(it, page, ink, pick, Modifier, iconOnly = true) }
                }
                SkinBubbleLayout.CARD -> Column(Modifier.widthIn(min = 200.dp, max = 320.dp), Arrangement.spacedBy(8.dp)) {
                    items.forEach { BubbleItem(it, page, ink, pick, Modifier.fillMaxWidth().surface(fill, shape, border)) }
                }
                SkinBubbleLayout.GRID -> Column(Modifier.padding(24.dp).surface(fill, shape, border).padding(8.dp)) {
                    items.chunked(look.columns).forEach { row ->
                        Row {
                            row.forEach { BubbleItem(it, page, ink, pick, Modifier.weight(1f, fill = false).widthIn(min = 72.dp), stacked = true) }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.surface(fill: Color, shape: Shape, border: BorderStroke?) =
    clip(shape).background(fill).then(if (border != null) Modifier.border(border, shape) else Modifier)

@Composable
private fun BubbleItem(
    item: SkinMenuItem,
    page: SkinPage,
    ink: Color,
    pick: (SkinMenuItem) -> Unit,
    modifier: Modifier,
    iconOnly: Boolean = false,
    stacked: Boolean = false,
) {
    val label = item.action?.let { actionLabel(it, page) } ?: item.toggle.orEmpty()
    val icon = item.action?.let { page.icon(it) }
    val tap = Modifier.clickable(role = Role.Button, onClickLabel = label) { pick(item) }
    when {
        iconOnly && icon != null -> Box(modifier.size(52.dp).then(tap), Alignment.Center) {
            Icon(icon, contentDescription = label, tint = ink)
        }
        stacked -> Column(modifier.then(tap).padding(12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            icon?.let { Icon(it, contentDescription = null, tint = ink) }
            Text(label, color = ink, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        else -> Row(modifier.heightIn(min = 48.dp).then(tap).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            icon?.let { Icon(it, contentDescription = null, tint = ink) }
            Text(label, color = ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
