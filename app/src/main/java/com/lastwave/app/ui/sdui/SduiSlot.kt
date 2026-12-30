package com.lastwave.app.ui.sdui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.BuildConfig
import com.lastwave.app.R
import com.lastwave.app.data.sdui.SduiAction
import com.lastwave.app.data.sdui.SduiCampaign
import com.lastwave.app.data.sdui.SduiDevice
import com.lastwave.app.data.sdui.SduiGuard
import com.lastwave.app.data.sdui.SduiMetrics
import com.lastwave.app.data.sdui.SduiRepository
import com.lastwave.app.data.update.AppUpdateManager
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import com.lastwave.app.ui.common.isTabletOrWideScreen
import com.lastwave.app.ui.navigation.AppRouteNavigator
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.ui.theme.ThemedIcon
import com.lastwave.app.ui.theme.ThemedIconButton
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay

@HiltViewModel
class SduiViewModel @Inject constructor(
    val campaigns: SduiRepository,
    val guard: SduiGuard,
    private val metrics: SduiMetrics,
    private val navigator: AppRouteNavigator,
    private val updates: AppUpdateManager,
) : ViewModel() {
    fun seen(campaign: SduiCampaign) = metrics.view(campaign)

    fun close(campaign: SduiCampaign) {
        metrics.count(campaign, SduiMetrics.DISMISS)
        campaigns.hide(campaign)
    }

    fun act(context: Context, campaign: SduiCampaign, action: SduiAction, language: String) {
        if (action.type == "dismiss") return close(campaign)
        metrics.count(campaign, SduiMetrics.CLICK)
        fun arg(name: String) = action.args[name]?.get(language).orEmpty()
        // Another app may be missing or refuse; the tap then does nothing.
        runCatching {
            when (action.type) {
                "open" -> sduiRoute(action, language)?.let(navigator::navigateTo)
                "url" -> Uri.parse(arg("url")).takeIf { it.scheme == "https" }?.let {
                    context.startActivity(Intent(Intent.ACTION_VIEW, it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                "share" -> context.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, arg("text")), null)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                "copy" -> (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("LastWave", arg("text")))
                "update" -> updates.checkForUpdate(isSilent = false)
            }
        }
        if (action.dismiss || campaign.hideAfterClick) campaigns.hide(campaign, forGood = campaign.hideAfterClick)
    }
}

/**
 * The place on a screen where published campaigns appear. Without one it takes no space at all.
 * [padding] surrounds the campaigns, so it comes and goes with them.
 */
@Composable
fun SduiSlot(surface: String, padding: PaddingValues, viewModel: SduiViewModel = hiltViewModel()) {
    val configuration = LocalConfiguration.current
    val tablet = isTabletOrWideScreen()
    val device = remember(configuration, tablet) {
        SduiDevice(BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT, tablet, configuration.locales[0].toLanguageTag())
    }
    val wanted by remember(surface, device) { viewModel.campaigns.shown(surface, device) }
        .collectAsStateWithLifecycle(remember { viewModel.campaigns.shownNow(surface, device) })
    // Back on this screen a campaign that already proved harmless is there from the first frame.
    var shown by remember { mutableStateOf(wanted.takeIf { it.all(viewModel.guard::isSafe) }.orEmpty()) }
    val visible = LocalAmbientAnimationsActive.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(wanted, visible, lifecycle) {
        // Composed behind another tab or page it is not drawn, so that time proves nothing.
        if (!visible) {
            shown = shown.filter { it in wanted }
            return@LaunchedEffect
        }
        // Read once: when this is cancelled, `wanted` already holds the next list, and these would stay armed.
        val drawing = wanted
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                shown = viewModel.guard.arm(drawing)
                delay(5000L)
                viewModel.guard.survived(shown)
            } finally {
                viewModel.guard.release(drawing)
            }
        }
    }

    AnimatedContent(
        targetState = shown,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            fadeIn(ExpressiveMotion.effectsDefault()) togetherWith fadeOut(ExpressiveMotion.effectsFast()) using
                SizeTransform { _, _ -> ExpressiveMotion.effectsDefault() }
        },
        contentKey = { list -> list.map { it.key } },
        label = "sdui",
    ) { list ->
        Column(
            Modifier.fillMaxWidth().then(if (list.isEmpty()) Modifier else Modifier.padding(padding)),
            Arrangement.spacedBy(12.dp),
        ) {
            list.forEach { campaign -> key(campaign.key) { Campaign(campaign, device, viewModel) } }
        }
    }
}

/** A refresh of the page also asks for the newest campaigns. */
@Composable
fun SduiRefresh(refreshing: Boolean, viewModel: SduiViewModel = hiltViewModel()) {
    LaunchedEffect(refreshing) { if (refreshing) viewModel.campaigns.refresh() }
}

/** Runs [reveal] when a Home preview was opened, which may be scrolled away or behind a filter. */
@Composable
fun OnHomePreview(viewModel: SduiViewModel = hiltViewModel(), reveal: suspend () -> Unit) {
    val current by rememberUpdatedState(reveal)
    LaunchedEffect(Unit) { for (opened in viewModel.campaigns.homePreviews) current() }
}

@Composable
private fun Campaign(campaign: SduiCampaign, device: SduiDevice, viewModel: SduiViewModel) {
    val android = LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val play = remember { viewModel.campaigns.played.add(campaign.key) }
    val context = remember(device, dark) {
        SduiContext(device.tablet, dark, device.language, play, viewModel.campaigns::now) { action ->
            viewModel.act(android, campaign, action, device.language)
        }
    }
    if (LocalAmbientAnimationsActive.current) LaunchedEffect(Unit) {
        delay(1000L)
        viewModel.seen(campaign)
    }
    val root = campaign.tablet?.takeIf { device.tablet } ?: campaign.root
    val limit = (LocalConfiguration.current.screenHeightDp * 0.75f).coerceAtLeast(320f).dp
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = when (root.look.align) {
            "center" -> Alignment.TopCenter
            "end" -> Alignment.TopEnd
            else -> Alignment.TopStart
        },
    ) {
        // Wraps the card itself, so the close button sits on it on wide screens too.
        Box {
            Box(Modifier.heightIn(max = limit).clipToBounds().wrapContentHeight(Alignment.Top, unbounded = true)) {
                SduiLayout(root, context)
            }
            if (campaign.dismissible) ThemedIconButton({ viewModel.close(campaign) }, Modifier.align(Alignment.TopEnd).size(48.dp)) {
                Box(Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), SkinCornerShape(50)).padding(4.dp)) {
                    ThemedIcon(Icons.Rounded.Close, stringResource(R.string.common_close), Modifier.size(16.dp), MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}
