package com.lastwave.app.ui.support

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.support.SupportPromptAction
import com.lastwave.app.ui.common.ExpressiveMotion

internal data class SupportPromptUiState(
    val session: SupportPromptSession,
    val artworkVisible: Boolean,
    val onDismiss: () -> Unit,
    val onOptOut: () -> Unit,
    val onAction: (SupportPromptAction) -> Unit,
)

internal val LocalSupportPrompt = staticCompositionLocalOf<SupportPromptUiState?> { null }

@Composable
internal fun SupportPromptHost(
    artworkVisible: Boolean,
    content: @Composable () -> Unit,
) {
    val viewModel: SupportPromptViewModel = hiltViewModel()
    val controller = viewModel.controller
    val session by controller.session.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    DisposableEffect(owner, context, controller) {
        fun updateVisibility() = controller.setForeground(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val observer = LifecycleEventObserver { _, _ -> updateVisibility() }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) controller.setForeground(false)
                else updateVisibility()
            }
        }
        owner.lifecycle.addObserver(observer)
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        updateVisibility()
        onDispose {
            controller.setForeground(false)
            owner.lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    val prompt = remember(session, artworkVisible, controller) {
        session?.let { SupportPromptUiState(it, artworkVisible, controller::dismiss, controller::optOut, controller::action) }
    }
    var lastPrompt by remember { mutableStateOf<SupportPromptUiState?>(null) }
    SideEffect { if (prompt != null) lastPrompt = prompt }
    val displayed = prompt ?: lastPrompt
    var expanded by rememberSaveable(displayed?.session?.shownAtElapsedMs) { mutableStateOf(false) }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    CompositionLocalProvider(LocalSupportPrompt provides prompt) {
        Box(Modifier.fillMaxSize()) {
            content()
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
                AnimatedVisibility(
                    visible = prompt != null && !artworkVisible,
                    modifier = Modifier.align(Alignment.CenterEnd),
                    enter = slideInHorizontally(ExpressiveMotion.spatialSlow()) { it * direction } + fadeIn(),
                    exit = slideOutHorizontally(ExpressiveMotion.spatialDefault()) { it * direction } + fadeOut(),
                ) {
                    if (displayed != null) {
                        AnimatedContent(
                            targetState = expanded,
                            transitionSpec = {
                                (fadeIn(ExpressiveMotion.effectsDefault()) + scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.94f)) togetherWith
                                    (fadeOut(ExpressiveMotion.effectsFast()) + scaleOut(ExpressiveMotion.spatialDefault(), targetScale = 0.94f))
                            },
                            label = "supportExpand",
                        ) { showContent ->
                            if (showContent) {
                                SupportCard(
                                    shownAtElapsedMs = displayed.session.shownAtElapsedMs,
                                    onDismiss = displayed.onDismiss,
                                    onOptOut = displayed.onOptOut,
                                    onAction = displayed.onAction,
                                    modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth()
                                        .heightIn(max = minOf(maxHeight, 420.dp)).fillMaxHeight(),
                                )
                            } else {
                                SupportCompactCard(
                                    shownAtElapsedMs = displayed.session.shownAtElapsedMs,
                                    onExpand = { expanded = true },
                                    onDismiss = displayed.onDismiss,
                                    onOptOut = displayed.onOptOut,
                                    modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    BackHandler(enabled = session != null && !artworkVisible && !expanded) { controller.dismiss() }
}

@Composable
internal fun SupportPromptArtwork(
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    val prompt = LocalSupportPrompt.current?.takeIf { it.artworkVisible }
    AnimatedContent(
        targetState = prompt,
        modifier = modifier,
        contentKey = { it != null },
        transitionSpec = {
            (fadeIn(ExpressiveMotion.effectsDefault()) + scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.94f)) togetherWith
                (fadeOut(ExpressiveMotion.effectsFast()) + scaleOut(ExpressiveMotion.spatialDefault(), targetScale = 0.94f))
        },
        label = "supportArtworkSwap",
    ) { displayed ->
        if (displayed == null) {
            content()
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SupportCard(
                    shownAtElapsedMs = displayed.session.shownAtElapsedMs,
                    onDismiss = displayed.onDismiss,
                    onOptOut = displayed.onOptOut,
                    onAction = displayed.onAction,
                    accent = accent,
                    modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth()
                        .heightIn(max = 400.dp).fillMaxHeight(),
                )
            }
        }
    }
}
