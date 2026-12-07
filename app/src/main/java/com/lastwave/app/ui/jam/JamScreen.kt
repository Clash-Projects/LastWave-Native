package com.lastwave.app.ui.jam

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.jam.ChatMessagePayload
import com.lastwave.app.data.jam.JamProtocolConstants
import com.lastwave.app.data.jam.JamRepository
import com.lastwave.app.data.jam.ParticipantPayload
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.common.HeaderActionIcon
import com.lastwave.app.ui.common.PredictiveBackScreen
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.liquidGlassChrome

private fun formatMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format("%02d:%02d", min, sec)
}

@Composable
fun JamScreen(
    viewModel: LastWaveJamViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
    onBack: () -> Unit,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val cooldownUntil by viewModel.cooldownUntilMs.collectAsStateWithLifecycle()
    val roomCounts by viewModel.roomCounts.collectAsStateWithLifecycle()
    val locked = cooldownUntil > 0L
    // Refresh the "N listening" counts while on the join screen.
    LaunchedEffect(uiState.isConnected) {
        while (!uiState.isConnected) {
            viewModel.refreshRoomCounts()
            kotlinx.coroutines.delay(15_000L)
        }
    }
    var replyTo by remember { mutableStateOf<ChatMessagePayload?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    // High contrast adaptive theme colors: deep rich green in light mode, neon lime in dark mode
    val isDark = LocalIsDarkTheme.current
    val jamAccent = if (isDark) Color(0xFFC9FB00) else Color(0xFF2E6B12)
    val onJamAccent = if (isDark) Color(0xFF012226) else Color.White
    val jamAccentContainer = if (isDark) Color(0xFFC9FB00).copy(alpha = 0.16f) else Color(0xFF2E6B12).copy(alpha = 0.12f)
    val onJamAccentContainer = if (isDark) Color(0xFFC9FB00) else Color(0xFF2E6B12)
    val liveGreen = if (isDark) Color(0xFF22C55E) else Color(0xFF16A34A)

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var setupModeIndex by remember { mutableIntStateOf(0) } // 0 = Join, 1 = Create
    var chatInputText by remember { mutableStateOf("") }
    var showAdvancedServer by remember { mutableStateOf(false) }
    var customServerUrlInput by remember(uiState.serverUrl) { mutableStateOf(uiState.serverUrl) }

    val chatListState = rememberLazyListState()

    LaunchedEffect(chatMessages.size) {
        if (chatMessages.isNotEmpty()) {
            chatListState.animateScrollToItem(chatMessages.size - 1)
        }
    }

    PredictiveBackScreen(onBack = onBack) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            GlassHeaderLayout(
                modifier = Modifier
                    .fillMaxSize()
                    .adaptiveContentWidth(maxWidth = 860.dp),
                header = { headerModifier, headerBackdrop ->
                // Top Header with live status badge
                ExpressiveHeader(
                    modifier = headerModifier,
                    backdrop = headerBackdrop,
                    title = localizationContext.getString(com.lastwave.app.R.string.menu_quick_jam),
                    subtitle = if (uiState.isConnected) (uiState.roomName.ifEmpty { com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.jam_room_value, (uiState.roomCode).toString()) }) else localizationContext.getString(com.lastwave.app.R.string.common_listen_together_in_real_time),
                    onBack = onBack,
                    actions = {
                        if (uiState.isConnected) {
                            val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                            val pulseAlpha by infiniteTransition.animateFloat(
                                initialValue = 0.4f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(1000, easing = LinearEasing),
                                    repeatMode = RepeatMode.Reverse,
                                ),
                                label = "pulseAlpha",
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(liveGreen.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .alpha(pulseAlpha)
                                        .clip(CircleShape)
                                        .background(liveGreen),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = localizationContext.getString(com.lastwave.app.R.string.jam_live),
                                    color = liveGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            HeaderActionIcon(
                                icon = Icons.Rounded.Dns,
                                contentDescription = localizationContext.getString(com.lastwave.app.R.string.jam_server_settings),
                                onClick = { showAdvancedServer = !showAdvancedServer },
                            )
                        }
                    },
                )
                },
            ) { headerInset ->
            Column(Modifier.fillMaxSize()) {

                // ==========================================
                // DISCONNECTED / SETUP VIEW (Simple & Minimal)
                // ==========================================
                if (!uiState.isConnected) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .imePadding()
                            .padding(top = headerInset)
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        // Segmented Action Bar: Join Room vs Create Room
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(
                                    if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                )
                                .padding(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (setupModeIndex == 0) jamAccent else Color.Transparent)
                                    .clickable { setupModeIndex = 0 }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = localizationContext.getString(com.lastwave.app.R.string.jam_join_room),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (setupModeIndex == 0) onJamAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (setupModeIndex == 1) jamAccent else Color.Transparent)
                                    .clickable { setupModeIndex = 1 }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = localizationContext.getString(com.lastwave.app.R.string.jam_create_room),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (setupModeIndex == 1) onJamAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Display Name Input
                        OutlinedTextField(
                            value = uiState.pendingDisplayName,
                            onValueChange = viewModel::setPendingDisplayName,
                            label = { Text(localizationContext.getString(com.lastwave.app.R.string.jam_your_display_name)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = jamAccent)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = jamAccent,
                                focusedLabelColor = jamAccent,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                            ),
                        )

                        // Mode Specific Form
                        if (setupModeIndex == 0) {
                            // ALWAYS-ON ROOMS (INDIA / WORLD)
                            JamStationsList(
                                accent = jamAccent,
                                onAccent = onJamAccent,
                                enabled = !uiState.isConnecting,
                                onJoin = { viewModel.joinJamSession(it) },
                                counts = roomCounts,
                            )

                            // JOIN ROOM FORM
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = uiState.pendingInputCode,
                                    onValueChange = { viewModel.setPendingCode(it.take(8)) },
                                    label = { Text(localizationContext.getString(com.lastwave.app.R.string.jam_room_code_label)) },
                                    placeholder = { Text(localizationContext.getString(com.lastwave.app.R.string.jam_e_g_wave01)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Characters,
                                        imeAction = ImeAction.Done,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { viewModel.joinJamSession() }
                                    ),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = jamAccent,
                                        focusedLabelColor = jamAccent,
                                    ),
                                )

                                OutlinedButton(
                                    onClick = {
                                        val clip = clipboard.getText()?.text?.trim()
                                        if (!clip.isNullOrBlank()) {
                                            val cleanCode = com.lastwave.app.data.jam.parseJamCode(clip).take(8)
                                            viewModel.setPendingCode(cleanCode)
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.height(54.dp),
                                ) {
                                    Text(localizationContext.getString(com.lastwave.app.R.string.imp_paste_cd))
                                }
                            }

                            Button(
                                onClick = { viewModel.joinJamSession() },
                                enabled = !uiState.isConnecting && uiState.pendingInputCode.isNotBlank(),
                                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(14.dp)),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = jamAccent,
                                    contentColor = onJamAccent,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                if (uiState.isConnecting) {
                                    ExpressiveInlineLoadingIndicator(size = 20.dp, color = onJamAccent)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(localizationContext.getString(com.lastwave.app.R.string.jam_connecting_status), fontWeight = FontWeight.Bold)
                                } else {
                                    Text(localizationContext.getString(com.lastwave.app.R.string.jam_join_jam_room), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                            }
                        } else {
                            // CREATE ROOM FORM
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                    .padding(4.dp),
                            ) {
                                val isCollab = uiState.roomMode == JamProtocolConstants.MODE_COLLABORATIVE
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isCollab) jamAccent else Color.Transparent)
                                        .clickable { viewModel.setPendingRoomMode(JamProtocolConstants.MODE_COLLABORATIVE) }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = localizationContext.getString(com.lastwave.app.R.string.jam_collaborative),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isCollab) onJamAccent else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (!isCollab) jamAccent else Color.Transparent)
                                        .clickable { viewModel.setPendingRoomMode(JamProtocolConstants.MODE_HOST_ONLY) }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = localizationContext.getString(com.lastwave.app.R.string.jam_host_only),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (!isCollab) onJamAccent else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }

                            Button(
                                onClick = { viewModel.startJamSession() },
                                enabled = !uiState.isConnecting,
                                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(14.dp)),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = jamAccent,
                                    contentColor = onJamAccent,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                if (uiState.isConnecting) {
                                    ExpressiveInlineLoadingIndicator(size = 20.dp, color = onJamAccent)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(localizationContext.getString(com.lastwave.app.R.string.jam_creating), fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(localizationContext.getString(com.lastwave.app.R.string.jam_create_jam_room), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                            }
                        }

                        // Error message banner
                        uiState.errorMessage?.let { error ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            ) {
                                Text(
                                    text = error,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(14.dp),
                                    fontSize = 13.sp,
                                )
                            }
                        }

                        // Advanced Server URL Settings (Collapsed by default)
                        AnimatedVisibility(visible = showAdvancedServer) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(text = localizationContext.getString(com.lastwave.app.R.string.jam_sync_server_address), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    OutlinedTextField(
                                        value = customServerUrlInput,
                                        onValueChange = { customServerUrlInput = it },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                viewModel.setCustomServerUrl(customServerUrlInput)
                                                Toast.makeText(context, localizationContext.getString(com.lastwave.app.R.string.jam_server_url_updated), Toast.LENGTH_SHORT).show()
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = jamAccent,
                                                contentColor = onJamAccent,
                                            ),
                                        ) {
                                            Text(localizationContext.getString(com.lastwave.app.R.string.common_save))
                                        }
                                        TextButton(
                                            onClick = {
                                                viewModel.resetServerUrl()
                                                customServerUrlInput = JamRepository.DEFAULT_JAM_SERVER_WS
                                            },
                                        ) {
                                            Text(localizationContext.getString(com.lastwave.app.R.string.common_reset))
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                } else {
                    // ==========================================
                    // ACTIVE JAM ROOM VIEW (Simple & Minimal)
                    // ==========================================
                    Column(modifier = Modifier.fillMaxSize().padding(top = headerInset)) {
                        // Sleek Segmented Pill Tab Selector
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                )
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.jam_controls) to null,
                                com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.jam_chat) to if (chatMessages.isNotEmpty()) chatMessages.size else null,
                                com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.common_share) to null,
                                com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.jam_panel) to uiState.participants.size,
                            ).forEachIndexed { index, (label, count) ->
                                val selected = selectedTabIndex == index
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(if (selected) jamAccent else Color.Transparent)
                                        .clickable { selectedTabIndex = index }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val displayLabel = if (count != null && count > 0) "$label $count" else label
                                    Text(
                                        text = displayLabel,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) onJamAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        JamNoticeBanner(
                            notice = notice,
                            onDismiss = viewModel::clearNotice,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )

                        // ==========================================
                        // TAB 0: CONTROLS (Pure, Focused Player)
                        // ==========================================
                        if (selectedTabIndex == 0) {
                            val canControl = uiState.isHost || uiState.roomMode == JamProtocolConstants.MODE_COLLABORATIVE
                            // Resuming is always allowed; only pausing is locked during the cooldown.
                            val canPlayPause = canControl && !(locked && uiState.isPlaying)

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 24.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Spacer(modifier = Modifier.height(8.dp))

                                // Floating Artwork
                                Box(
                                    modifier = Modifier
                                        .size(190.dp)
                                        .clip(RoundedCornerShape(22.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ArtworkImage(
                                        name = uiState.currentTrackTitle,
                                        artist = uiState.currentTrackArtist,
                                        embeddedUrl = uiState.currentArtworkUrl,
                                        fallbackIcon = Icons.Rounded.MusicNote,
                                        modifier = Modifier.size(190.dp),
                                    )
                                }

                                Spacer(modifier = Modifier.height(20.dp))

                                // Song Title & Artist
                                Text(
                                    text = uiState.currentTrackTitle.ifBlank { com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.jam_no_track_playing) },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .basicMarquee(),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = uiState.currentTrackArtist.ifBlank { com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.jam_jam_timeline) },
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )

                                Spacer(modifier = Modifier.height(20.dp))

                                // Minimal Timeline Seek Slider
                                var isDraggingSlider by remember { mutableStateOf(false) }
                                var sliderPosition by remember { mutableFloatStateOf(0f) }
                                val jamProgress by viewModel.progress.collectAsStateWithLifecycle()

                                LaunchedEffect(jamProgress.positionMs) {
                                    if (!isDraggingSlider) {
                                        sliderPosition = jamProgress.positionMs.toFloat()
                                    }
                                }

                                val maxDuration = jamProgress.durationMs.coerceAtLeast(1L).toFloat()
                                Slider(
                                    value = sliderPosition.coerceIn(0f, maxDuration),
                                    onValueChange = {
                                        isDraggingSlider = true
                                        sliderPosition = it
                                    },
                                    onValueChangeFinished = {
                                        isDraggingSlider = false
                                        viewModel.seekTo(sliderPosition.toLong())
                                    },
                                    valueRange = 0f..maxDuration,
                                    enabled = canControl && jamProgress.durationMs > 0L,
                                    colors = SliderDefaults.colors(
                                        thumbColor = jamAccent,
                                        activeTrackColor = jamAccent,
                                        inactiveTrackColor = jamAccent.copy(alpha = 0.2f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = formatMs(sliderPosition.toLong()),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Text(
                                        text = formatMs(jamProgress.durationMs),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }

                                Spacer(modifier = Modifier.height(20.dp))

                                // Transport Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(
                                        onClick = { viewModel.skipPrevious() },
                                        enabled = canControl && !locked,
                                        modifier = Modifier.size(50.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SkipPrevious,
                                            contentDescription = localizationContext.getString(com.lastwave.app.R.string.desc_previous),
                                            tint = if (canControl) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(24.dp))

                                    Surface(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .clickable(enabled = canPlayPause) { viewModel.togglePlayback() },
                                        color = if (canPlayPause) jamAccent else jamAccent.copy(alpha = 0.4f),
                                        shape = CircleShape,
                                        shadowElevation = 2.dp,
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (uiState.isPlaying) localizationContext.getString(com.lastwave.app.R.string.wave_widget_pause) else localizationContext.getString(com.lastwave.app.R.string.wave_widget_play),
                                                tint = onJamAccent,
                                                modifier = Modifier.size(34.dp),
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(24.dp))

                                    IconButton(
                                        onClick = { viewModel.skipNext() },
                                        enabled = canControl && !locked,
                                        modifier = Modifier.size(50.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SkipNext,
                                            contentDescription = localizationContext.getString(com.lastwave.app.R.string.desc_next),
                                            tint = if (canControl) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }

                                JamCooldownHint(cooldownUntil, Modifier.padding(top = 8.dp))

                                Spacer(modifier = Modifier.height(24.dp))

                                // Mode Chip (Tap to toggle if host)
                                Surface(
                                    shape = CircleShape,
                                    color = jamAccentContainer,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(enabled = uiState.isHost && !uiState.isRadio) {
                                            val newMode = if (uiState.roomMode == JamProtocolConstants.MODE_COLLABORATIVE)
                                                JamProtocolConstants.MODE_HOST_ONLY else JamProtocolConstants.MODE_COLLABORATIVE
                                            viewModel.changeActiveRoomMode(newMode)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(liveGreen)
                                        )
                                        Text(
                                            text = when {
                                                uiState.isRadio && uiState.stationAuto -> localizationContext.getString(com.lastwave.app.R.string.jam_live_station_auto_radio)
                                                uiState.isRadio -> localizationContext.getString(com.lastwave.app.R.string.jam_live_station_admin_in_control)
                                                uiState.roomMode == JamProtocolConstants.MODE_COLLABORATIVE -> localizationContext.getString(com.lastwave.app.R.string.jam_collaborative_anyone_can_control)
                                                else -> localizationContext.getString(com.lastwave.app.R.string.jam_host_only_only_host_controls)
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = onJamAccentContainer,
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(24.dp))

                                JamUpNext(
                                    queue = uiState.queue,
                                    isAdmin = uiState.isMainHost,
                                    accent = jamAccent,
                                )
                            }
                        }

                        // ==========================================
                        // TAB 1: CHAT (Clean Message Stream)
                        // ==========================================
                        if (selectedTabIndex == 1) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .imePadding(),
                            ) {
                                LazyColumn(
                                    state = chatListState,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(vertical = 12.dp),
                                ) {
                                    if (chatMessages.isEmpty()) {
                                        item {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 48.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = localizationContext.getString(com.lastwave.app.R.string.jam_no_messages_yet_say_hello),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontSize = 13.sp,
                                                )
                                            }
                                        }
                                    } else {
                                        items(chatMessages, key = { it.id.ifEmpty { it.timestamp.toString() + it.userId } }) { msg ->
                                            val isMe = msg.userId == uiState.myUserId
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalAlignment = if (isMe) Alignment.End else Alignment.Start,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    Text(
                                                        text = if (isMe) localizationContext.getString(com.lastwave.app.R.string.jam_you_label) else msg.userName,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (msg.isHost) jamAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    if (msg.isHost) {
                                                        Text(
                                                            text = localizationContext.getString(com.lastwave.app.R.string.jam_host_badge),
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = jamAccent,
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (isMe) {
                                                        IconButton(onClick = { replyTo = msg }, modifier = Modifier.size(32.dp)) {
                                                            Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = localizationContext.getString(com.lastwave.app.R.string.jam_reply), modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(
                                                            topStart = 14.dp,
                                                            topEnd = 14.dp,
                                                            bottomStart = if (isMe) 14.dp else 2.dp,
                                                            bottomEnd = if (isMe) 2.dp else 14.dp,
                                                        ),
                                                        color = if (isMe) jamAccent else MaterialTheme.colorScheme.surfaceVariant,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    ) {
                                                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                                            msg.replyTo?.let { ReplyQuote(it, if (isMe) onJamAccent else jamAccent) }
                                                            Text(
                                                                text = msg.text,
                                                                fontSize = 14.sp,
                                                                color = if (isMe) onJamAccent else MaterialTheme.colorScheme.onSurface,
                                                            )
                                                        }
                                                    }
                                                    if (!isMe) {
                                                        IconButton(onClick = { replyTo = msg }, modifier = Modifier.size(32.dp)) {
                                                            Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = localizationContext.getString(com.lastwave.app.R.string.jam_reply), modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                replyTo?.let { target ->
                                    ReplyPreviewBar(
                                        message = target,
                                        accent = jamAccent,
                                        onCancel = { replyTo = null },
                                    )
                                }

                                // Minimalist floating pill chat input
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.surface,
                                    shadowElevation = 4.dp,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedTextField(
                                            value = chatInputText,
                                            onValueChange = { chatInputText = it },
                                            placeholder = { Text(localizationContext.getString(com.lastwave.app.R.string.jam_say_something), fontSize = 13.sp) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(24.dp),
                                            modifier = Modifier.weight(1f),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                            keyboardActions = KeyboardActions(
                                                onSend = {
                                                    if (chatInputText.isNotBlank()) {
                                                        viewModel.sendChat(chatInputText, replyTo?.id)
                                                        chatInputText = ""
                                                        replyTo = null
                                                    }
                                                }
                                            ),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = jamAccent,
                                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                            ),
                                        )

                                        Surface(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    if (chatInputText.isNotBlank()) {
                                                        viewModel.sendChat(chatInputText, replyTo?.id)
                                                        chatInputText = ""
                                                        replyTo = null
                                                    }
                                                },
                                            shape = CircleShape,
                                            color = jamAccent,
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Send,
                                                    contentDescription = localizationContext.getString(com.lastwave.app.R.string.jam_send),
                                                    tint = onJamAccent,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // ==========================================
                        // TAB 2: SHARE (Minimalist Hero Code)
                        // ==========================================
                        if (selectedTabIndex == 2) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))

                                Text(
                                    text = if (uiState.roomName.isEmpty()) localizationContext.getString(com.lastwave.app.R.string.jam_room_code_heading) else localizationContext.getString(com.lastwave.app.R.string.jam_value_room_code, (uiState.roomName.uppercase()).toString()),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    letterSpacing = 2.sp,
                                )

                                Text(
                                    text = uiState.roomCode,
                                    fontSize = 42.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = jamAccent,
                                    letterSpacing = 4.sp,
                                    modifier = Modifier.clickable {
                                        clipboard.setText(AnnotatedString(uiState.roomCode))
                                        Toast.makeText(context, localizationContext.getString(com.lastwave.app.R.string.jam_room_code_copied), Toast.LENGTH_SHORT).show()
                                    },
                                )

                                Text(
                                    text = localizationContext.getString(com.lastwave.app.R.string.jam_friends_can_join_with_this_code_or_invite_link_to_listen_synchronously),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(uiState.roomCode))
                                            Toast.makeText(context, localizationContext.getString(com.lastwave.app.R.string.jam_room_code_copied), Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(localizationContext.getString(com.lastwave.app.R.string.jam_copy_code))
                                    }

                                    Button(
                                        onClick = { viewModel.shareInvite(uiState.roomCode) },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = jamAccent,
                                            contentColor = onJamAccent,
                                        ),
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(localizationContext.getString(com.lastwave.app.R.string.jam_share_invite))
                                    }
                                }
                            }
                        }

                        // ==========================================
                        // TAB 3: PANEL (Clean Listeners Roster)
                        // ==========================================
                        if (selectedTabIndex == 3) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = localizationContext.getString(com.lastwave.app.R.string.jam_listeners_value, (uiState.participants.size).toString()),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )

                                    if (uiState.isHost) {
                                        Text(
                                            text = when {
                                                uiState.isRadio -> localizationContext.getString(com.lastwave.app.R.string.jam_you_are_the_station_admin)
                                                uiState.isMainHost -> localizationContext.getString(com.lastwave.app.R.string.jam_you_are_host)
                                                else -> localizationContext.getString(com.lastwave.app.R.string.jam_you_are_co_host)
                                            },
                                            fontSize = 12.sp,
                                            color = jamAccent,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                LazyColumn(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(bottom = 12.dp),
                                ) {
                                    items(uiState.participants, key = { it.userId }) { p ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(
                                                    if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                                )
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                modifier = Modifier.size(36.dp),
                                                shape = CircleShape,
                                                color = if (p.isHost) jamAccentContainer else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = p.name.take(1).uppercase(),
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp,
                                                        color = if (p.isHost) onJamAccentContainer else MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(12.dp))

                                            Text(
                                                text = p.name + if (p.userId == uiState.myUserId) localizationContext.getString(com.lastwave.app.R.string.jam_you_suffix) else "",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                modifier = Modifier.weight(1f),
                                            )

                                            if (p.isHost) {
                                                Text(
                                                    text = roleBadge(p, uiState.isRadio),
                                                    color = jamAccent,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(jamAccentContainer)
                                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                                )
                                            }
                                            HostActionButton(
                                                participant = p,
                                                myUserId = uiState.myUserId,
                                                isMainHost = uiState.isMainHost,
                                                coHostId = uiState.coHostId,
                                                accent = jamAccent,
                                                onGrant = viewModel::grantHost,
                                                onRevoke = viewModel::revokeHost,
                                                isRadio = uiState.isRadio,
                                                onMakeAdmin = viewModel::makeAdmin,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedButton(
                                    onClick = { viewModel.leaveSession() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (uiState.isHost) localizationContext.getString(com.lastwave.app.R.string.jam_end_jam_session) else localizationContext.getString(com.lastwave.app.R.string.jam_leave_jam_session), fontWeight = FontWeight.Bold)
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
            }
        }
    }
}
