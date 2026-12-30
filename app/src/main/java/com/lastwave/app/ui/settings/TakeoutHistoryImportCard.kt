package com.lastwave.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.history.TakeoutHistoryImport
import com.lastwave.app.data.history.TakeoutHistoryImportState
import com.lastwave.app.data.history.TakeoutImportResult
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.theme.ExpressivePillShape
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.lastwave.app.ui.theme.ThemedButton as Button
import com.lastwave.app.ui.theme.ThemedOutlinedButton as OutlinedButton

@HiltViewModel
class TakeoutHistoryImportViewModel @Inject constructor(
    private val importer: TakeoutHistoryImport,
) : ViewModel() {
    val state = importer.state

    fun start(uri: Uri) = importer.start(uri)

    fun cancel() = importer.cancel()
}

@Composable
internal fun TakeoutHistoryImportCard(
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    viewModel: TakeoutHistoryImportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // The app-owned import opens the stream immediately; no persisted URI grant is needed.
        if (uri != null) viewModel.start(uri)
    }
    TakeoutHistoryImportContent(
        state = state,
        onPickFile = {
            // Providers can label JSON/ZIP as octet-stream or text/plain. Validate content in the importer.
            picker.launch(arrayOf("*/*"))
        },
        onCancel = viewModel::cancel,
        modifier = modifier,
        isHighlighted = isHighlighted,
    )
}

@Composable
internal fun TakeoutHistoryImportContent(
    state: TakeoutHistoryImportState,
    onPickFile: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
) {
    SkinCard(
        shape = CardOuterShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = modifier
            .fillMaxWidth()
            .settingHighlightGlow(isHighlighted = isHighlighted, shape = CardOuterShape),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.takeout_history_import_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.takeout_history_import_instructions),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.takeout_history_import_music_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val statusRes = when {
                state.running -> R.string.takeout_history_import_running
                state.result == TakeoutImportResult.COMPLETED -> R.string.takeout_history_import_completed
                state.result == TakeoutImportResult.CANCELLED -> R.string.takeout_history_import_cancelled
                state.result == TakeoutImportResult.FAILED -> R.string.takeout_history_import_failed
                else -> null
            }
            if (statusRes != null) {
                Text(
                    stringResource(statusRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (!state.running && state.result == TakeoutImportResult.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.takeout_history_import_processed, state.processed), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.takeout_history_import_imported, state.imported), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.takeout_history_import_duplicates, state.duplicates), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.takeout_history_import_invalid, state.invalid), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.takeout_history_import_ignored, state.ignored), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (state.running) {
                val progressLabel = stringResource(R.string.takeout_history_import_running)
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = progressLabel },
                )
                OutlinedButton(
                    onClick = onCancel,
                    shape = ExpressivePillShape,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.common_cancel)) }
            } else {
                if (state.result != TakeoutImportResult.IDLE) {
                    Text(
                        stringResource(R.string.takeout_history_import_retained_batches),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onPickFile,
                    shape = ExpressivePillShape,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.takeout_history_import_choose_file)) }
            }
        }
    }
}
