package com.lastwave.app.ui.skin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinSheet
import com.lastwave.app.ui.navigation.AppRouteNavBridge
import com.lastwave.app.ui.navigation.Screen

/** What [SkinActions.go] holds to open the player picker. */
internal const val SKIN_PLAYERS = "players"

/** Opens `sheet:<id>`, `page:<id>` or the player picker. */
internal fun SkinPage.go(target: String) {
    actions.go = target
}

/** What a screen reader says for a tap that opens [target]. */
internal fun SkinPage.goLabel(target: String): String {
    val id = target.substringAfter(':')
    return skin.sheets.firstOrNull { it.id == id }?.title ?: skin.pages.firstOrNull { it.id == id }?.title ?: id
}

/** Whatever [SkinPage.go] asked for; sits inside the page's locals so a sheet's blocks read them too. */
@Composable
internal fun SkinGoHost(page: SkinPage) {
    val go = page.actions.go ?: return
    val done = { if (page.actions.go == go) page.actions.go = null }
    val id = go.substringAfter(':')
    val sheet = page.skin.sheets.firstOrNull { it.id == id }
    when {
        go == SKIN_PLAYERS -> SkinPlayerPicker(done)
        go.startsWith("sheet:") && sheet != null -> SkinSheetView(sheet, page, done)
        go.startsWith("page:") -> {
            val bridge: AppRouteNavBridge = hiltViewModel()
            LaunchedEffect(go) {
                page.onCollapse()
                bridge.routeNavigator.navigateTo(Screen.SkinPage.createRoute(id))
                done()
            }
        }
        else -> LaunchedEffect(go) { done() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkinSheetView(sheet: SkinSheet, page: SkinPage, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val corner = sheet.corner?.let { RoundedCornerShape(topStart = it.dp, topEnd = it.dp) }
    val scrim = sheet.dim?.let { Color.Black.copy(alpha = it) } ?: BottomSheetDefaults.ScrimColor
    val handle: (@Composable () -> Unit)? = if (sheet.handle) { { BottomSheetDefaults.DragHandle() } } else null
    val content: @Composable ColumnScope.() -> Unit = { SkinSheetBody(sheet, page) }
    if (sheet.own) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = state,
            shape = corner ?: RectangleShape,
            containerColor = Color.Transparent,
            scrimColor = scrim,
            dragHandle = handle,
            content = content,
        )
    } else {
        SkinModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = state,
            shape = corner ?: BottomSheetDefaults.ExpandedShape,
            scrimColor = scrim,
            dragHandle = handle,
            content = content,
        )
    }
}

/** A sheet with a height places its blocks freely, like a player page; one that fits stacks them. */
@Composable
private fun SkinSheetBody(sheet: SkinSheet, page: SkinPage) {
    val height = sheet.height?.let { (LocalConfiguration.current.screenHeightDp * it).dp }
    Box(Modifier.fillMaxWidth().then(if (height != null) Modifier.height(height) else Modifier)) {
        sheet.background?.let { SkinPlayerBackground(page.skin, it, page.track, Modifier.matchParentSize()) }
        if (height != null) {
            SkinFreePage(page, sheet.elements, Modifier.fillMaxSize().navigationBarsPadding())
        } else {
            val area = remember { SkinArea() }
            CompositionLocalProvider(LocalSkinArea provides area) {
                Column(
                    Modifier.fillMaxWidth().measureSkinArea(area).navigationBarsPadding().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    sheet.elements.forEach { if (page.shows(it)) SkinElementView(it, page, Modifier) }
                }
            }
        }
    }
}

/** The skin's rows over the app's own in the player's overflow menu, and the way to its player picker. */
@Composable
internal fun SkinMenuRows(page: SkinPage, dismiss: () -> Unit) {
    val rows = page.spec.menu.filter { row -> row.conditions.all { condition -> condition.holds { page.state(it) } } }
    val picker = page.skin.hasPlayerChoice
    if (rows.isEmpty() && !picker) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        rows.forEach { row ->
            val file = remember(page.skin, row.icon) { page.skin.file(row.icon) }
            SkinMenuRowItem(
                title = row.title ?: row.action?.let { actionLabel(it, page) }.orEmpty(),
                icon = {
                    when {
                        file != null -> AsyncImage(model = file, contentDescription = null, modifier = Modifier.size(24.dp))
                        row.action != null -> Icon(page.icon(row.action), contentDescription = null)
                    }
                },
            ) {
                dismiss()
                row.action?.let(page::run)
                row.go?.let(page::go)
            }
        }
        if (picker) {
            SkinMenuRowItem(stringResource(R.string.skin_players_title), { Icon(Icons.Rounded.Palette, contentDescription = null) }) {
                dismiss()
                page.go(SKIN_PLAYERS)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
    }
}

@Composable
private fun SkinMenuRowItem(title: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        leadingContent = icon,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    )
}
