package com.lastwave.app.ui.skin

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.ui.platform.LocalView
import com.lastwave.app.ui.theme.oledPanel
import com.lastwave.app.ui.theme.floatingBackdrop
import com.lastwave.app.ui.theme.floatingGlass
import androidx.compose.foundation.layout.Column
import com.lastwave.app.ui.theme.LocalIosTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.skin.SkinColor
import com.lastwave.app.data.skin.SkinColors
import com.lastwave.app.data.skin.SkinPanel

// Material's sheet, menu and dialog with the skin's look laid over what the screen asked for.
// Same parameters as Material's, so a screen swaps its import and nothing else.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkinModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    dismissOnBack: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val panel = LocalSkin.current?.chrome?.sheet
    val source = if (panel == null && containerColor != Color.Transparent) floatingBackdrop() else null
    val sheetShape = panel?.corner?.let { RoundedCornerShape(topStart = it.dp, topEnd = it.dp) } ?: shape
    val scope = rememberCoroutineScope()
    SkinPanelTheme(panel) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !dismissOnBack),
            shape = sheetShape,
            containerColor = when {
                source != null -> Color.Transparent
                containerColor == Color.Transparent -> Color.Transparent
                panel == null && MaterialTheme.colorScheme.background == Color.Black -> MaterialTheme.colorScheme.oledPanel
                else -> panel?.surface?.toColor() ?: containerColor
            },
            contentColor = panel?.readableInk()?.toColor() ?: contentColor,
            scrimColor = panel?.dim?.let { Color.Black.copy(alpha = it) } ?: scrimColor,
            dragHandle = when {
                panel != null -> sheetTop(panel, sheetShape, dragHandle)
                source != null -> null
                else -> dragHandle
            },
            contentWindowInsets = if (source == null) contentWindowInsets else ({ WindowInsets(0, 0, 0, 0) }),
        ) {
            if (dismissOnBack) {
                // The host page can supply its own predictive-back dispatcher. Bind
                // to this dialog window instead. The IME and any nested window take
                // precedence, and only a committed Back invokes the dismiss action.
                val view = LocalView.current
                val owner = view.rootView.findViewTreeOnBackPressedDispatcherOwner()
                    ?: LocalOnBackPressedDispatcherOwner.current
                if (owner != null) CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides owner) {
                    BackHandler {
                        scope.launch {
                            sheetState.hide()
                            if (!sheetState.isVisible) onDismissRequest()
                        }
                    }
                }
            }
            if (source == null) {
                content()
            } else {
                // One pane for handle, body and insets: separate panes showed as a hard-edged box.
                // It sits here because Material moves the sheet inside its own modifier.
                Column(Modifier.fillMaxWidth().floatingGlass(sheetShape, source).windowInsetsPadding(contentWindowInsets())) {
                    if (dragHandle != null) {
                        Box(
                            Modifier.align(Alignment.CenterHorizontally).clickable {
                                scope.launch {
                                    if (sheetState.currentValue == SheetValue.PartiallyExpanded) {
                                        sheetState.expand()
                                    } else {
                                        sheetState.hide()
                                        onDismissRequest()
                                    }
                                }
                            },
                        ) { dragHandle() }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
fun SkinDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = MenuDefaults.containerColor,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val panel = LocalSkin.current?.chrome?.menu
    val source = if (panel == null && expanded) floatingBackdrop() else null
    val menuShape = panel?.corner?.let { RoundedCornerShape(it.dp) }
        ?: if (source != null || LocalIosTheme.current) SkinCornerShape(20.dp) else shape
    SkinPanelTheme(panel) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier.floatingGlass(menuShape, source),
            shape = menuShape,
            containerColor = when {
                source != null -> Color.Transparent
                panel == null && MaterialTheme.colorScheme.background == Color.Black -> MaterialTheme.colorScheme.oledPanel
                else -> panel?.surface?.toColor() ?: containerColor
            },
            tonalElevation = if (source == null) tonalElevation else 0.dp,
            shadowElevation = shadowElevation,
            border = panel?.border() ?: if (source == null) border else null,
            content = content,
        )
    }
}

@Composable
fun SkinAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
) {
    val panel = LocalSkin.current?.chrome?.dialog
    val source = if (panel == null) floatingBackdrop() else null
    val dialogShape = panel?.corner?.let { RoundedCornerShape(it.dp) } ?: shape
    SkinPanelTheme(panel) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = panel?.border()?.let { modifier.border(it, dialogShape) } ?: modifier.floatingGlass(dialogShape, source),
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            shape = dialogShape,
            containerColor = if (source != null) Color.Transparent else panel?.surface?.toColor() ?: if (MaterialTheme.colorScheme.background == Color.Black) MaterialTheme.colorScheme.oledPanel else containerColor,
        )
    }
}

/** Everything inside a skinned panel reads the panel's own colours from the theme. */
@Composable
private fun SkinPanelTheme(panel: SkinPanel?, content: @Composable () -> Unit) {
    if (panel == null) {
        content()
        return
    }
    val scheme = MaterialTheme.colorScheme
    val outlined = LocalSkinOutline.current != null
    // MaterialTheme would put Material's ripple back over the skin's own press effect.
    val indication = LocalIndication.current
    MaterialTheme(
        colorScheme = remember(panel, scheme, outlined) {
            scheme.withSkin(SkinColors(surface = panel.surface, ink = panel.readableInk(), accent = panel.accent), outlined)
        },
        motionScheme = MaterialTheme.motionScheme,
    ) {
        CompositionLocalProvider(LocalIndication provides indication, content = content)
    }
}

/** A surface given without an ink gets black or white text, whichever reads on it. */
private fun SkinPanel.readableInk(): SkinColor? =
    ink ?: surface?.let { SkinColor(inkOn(it.toColor()).toArgb().toLong()) }

@Composable
private fun SkinPanel.border(): BorderStroke? =
    if (borderWidth > 0f) BorderStroke(borderWidth.dp, borderColor?.toColor() ?: MaterialTheme.colorScheme.outline) else null

/**
 * The handle, and the sheet's border with it: Material moves a sheet by an offset inside the modifier
 * it is given, so a border put there would stay at the top of the screen. This slot moves with the
 * sheet, which clips whatever runs past its edges.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun sheetTop(panel: SkinPanel, shape: Shape, handle: @Composable (() -> Unit)?): @Composable (() -> Unit)? {
    val handleColor = panel.handleColor
    val grip: @Composable (() -> Unit)? = if (handle == null || !panel.handle) {
        null
    } else if (handleColor != null) {
        @Composable { BottomSheetDefaults.DragHandle(color = handleColor.toColor()) }
    } else {
        handle
    }
    val border = panel.border() ?: return grip
    val top: @Composable () -> Unit = {
        Box(
            Modifier.fillMaxWidth().heightIn(min = border.width).drawBehind {
                // Half of the line falls outside the sheet and is clipped away.
                val outline = shape.createOutline(Size(size.width, 10_000.dp.toPx()), layoutDirection, this)
                drawOutline(outline, border.brush, style = Stroke(border.width.toPx() * 2))
            },
            contentAlignment = Alignment.TopCenter,
        ) { grip?.invoke() }
    }
    return top
}
