package com.lastwave.app.ui.update

import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.update.AppUpdateManager
import com.lastwave.app.data.update.UpdateInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

@HiltViewModel
class AppUpdateDialogViewModel @Inject constructor(
    val manager: AppUpdateManager,
) : ViewModel() {
    val info = manager.updateInfo
}

/**
 * The in-app update dialog, as on desktop: opens by itself when a new release
 * is found on launch, and from Settings' "Update Ready". Update now downloads
 * and installs the APK inside the app, as in Metrolist. Hosted once at the app root.
 */
@Composable
fun AppUpdateDialogHost(viewModel: AppUpdateDialogViewModel = hiltViewModel()) {
    val info by viewModel.info.collectAsStateWithLifecycle()
    if (!info.showDialog || !info.isUpdateAvailable) return
    val context = LocalContext.current
    val manager = viewModel.manager
    AppUpdateDialog(
        info = info,
        onUpdate = { manager.startUpdate(context) },
        onCancelDownload = manager::cancelDownload,
        onOpenGitHub = { manager.openReleasePage(context) },
        onClose = { skipThisVersion ->
            manager.cancelDownload()
            if (skipThisVersion) manager.dismissUpdate(info.latestVersion)
            manager.hideDialog()
        },
    )
}

/**
 * Header and actions stay pinned; only the changelog scrolls between them, so on
 * any screen the buttons are reachable and every control spans the full width
 * (nothing wraps into an offset row).
 */
@Composable
private fun AppUpdateDialog(
    info: UpdateInfo,
    onUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenGitHub: () -> Unit,
    onClose: (skipThisVersion: Boolean) -> Unit,
) {
    var skipThisVersion by rememberSaveable { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { onClose(skipThisVersion) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 16.dp, vertical = 24.dp), contentAlignment = Alignment.Center) {
            // Landscape phones or large text: pinned header and actions may not fit, so drop the
            // icon and scroll the whole dialog instead of only the changelog.
            val compact = maxHeight < 520.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val dialogScroll = rememberScrollState()
            val notesScroll = rememberScrollState()
            Surface(
                shape = SkinCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .then(if (compact) Modifier.verticalScroll(dialogScroll) else Modifier)
                        .padding(vertical = 24.dp),
                ) {
                    UpdateHeader(info, compact, Modifier.padding(horizontal = 24.dp))

                    val linkColor = MaterialTheme.colorScheme.primary
                    val blocks = remember(info.releaseNotes, linkColor) { releaseNotesBlocks(info.releaseNotes, linkColor) }
                    Column(
                        Modifier
                            .then(if (compact) Modifier else Modifier.weight(1f, fill = false))
                            .padding(top = 20.dp)
                            .then(if (compact) Modifier else Modifier.verticalScroll(notesScroll))
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (info.releaseTitle.isNotBlank() && !info.releaseTitle.contains(info.latestVersion)) {
                            Text(info.releaseTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        if (blocks.isEmpty()) {
                            Text(
                                "No release notes were published for this version.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        blocks.forEachIndexed { index, block -> ReleaseNoteBlock(block, first = index == 0) }
                    }

                    UpdateActions(
                        info = info,
                        skipThisVersion = skipThisVersion,
                        onSkipChange = { skipThisVersion = it },
                        onUpdate = onUpdate,
                        onCancelDownload = onCancelDownload,
                        onOpenGitHub = onOpenGitHub,
                        onLater = { onClose(skipThisVersion) },
                        modifier = Modifier.padding(horizontal = 24.dp).padding(top = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateHeader(info: UpdateInfo, compact: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!compact) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(56.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Text(
            "Update available",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            "v${info.latestVersion}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        val details = listOfNotNull(
            info.currentVersion.takeIf { it.isNotBlank() }?.let { "You have v$it" },
            formatReleaseDate(info.publishedAt),
        ).joinToString("  •  ")
        if (details.isNotEmpty()) {
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun ReleaseNoteBlock(block: NoteBlock, first: Boolean) {
    val body = MaterialTheme.typography.bodyMedium
    when (block) {
        is NoteBlock.Heading -> Text(
            block.text,
            style = if (block.level <= 2) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = if (first) 0.dp else 10.dp),
        )
        is NoteBlock.Bullet -> Row(Modifier.padding(start = (block.depth * 16).dp)) {
            Text("•", style = body, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(16.dp))
            Text(block.text, style = body, modifier = Modifier.weight(1f))
        }
        is NoteBlock.Paragraph -> Text(block.text, style = body)
        NoteBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
        NoteBlock.Gap -> Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun UpdateActions(
    info: UpdateInfo,
    skipThisVersion: Boolean,
    onSkipChange: (Boolean) -> Unit,
    onUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenGitHub: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        info.downloadFileName?.let { name ->
            Text(
                if (info.downloadSizeBytes > 0) "$name  •  ${formatBytes(info.downloadSizeBytes)}" else name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        info.downloadProgress?.let { progress ->
            LinearWavyProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
        }
        info.installError?.let { error ->
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val downloading = info.downloadProgress != null
        Button(
            onClick = if (downloading) onCancelDownload else onUpdate,
            enabled = !info.isInstalling,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(
                when {
                    downloading -> "Cancel  •  ${info.downloadProgress}%"
                    info.isInstalling -> "Installing…"
                    info.readyToInstall -> "Install"
                    else -> "Update now"
                },
                maxLines = 1,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onLater, modifier = Modifier.weight(1f)) {
                Text("Later", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onOpenGitHub, modifier = Modifier.weight(1f)) {
                Text("View on GitHub", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(value = skipThisVersion, role = Role.Checkbox, onValueChange = onSkipChange),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Checkbox(checked = skipThisVersion, onCheckedChange = null)
            Text(
                "Skip this version",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatReleaseDate(isoInstant: String): String? = runCatching {
    Instant.parse(isoInstant)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}.getOrNull()
