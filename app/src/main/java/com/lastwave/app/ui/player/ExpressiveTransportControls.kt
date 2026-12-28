package com.lastwave.app.ui.player

import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import com.lastwave.app.ui.theme.LiquidGlassSurface
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.local.NowPlayingDesign
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.ui.common.ExpressiveMotion
import kotlinx.coroutines.launch

@Composable
internal fun ExpressiveTransportControls(
    design: NowPlayingDesign,
    state: MusicPlayerState,
    player: MusicPlayer,
    isTranslucent: Boolean = false,
) {
    val shape: Shape = when (design) {
        NowPlayingDesign.ORBIT -> CircleShape
        NowPlayingDesign.MOSAIC -> SkinCornerShape(topStart = 32.dp, topEnd = 8.dp, bottomEnd = 32.dp, bottomStart = 8.dp)
        NowPlayingDesign.FOCUS -> SkinCornerShape(50)
        else -> SkinCornerShape(24.dp)
    }
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, ExpressiveMotion.spatialSpring(), label = "transportPress")
    val playPulse = remember { Animatable(1f) }
    val expressiveCorner by animateDpAsState(
        targetValue = when {
            design == NowPlayingDesign.ORBIT -> 50.dp
            state.isPlaying -> 18.dp
            else -> 32.dp
        },
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "expressivePlayCorner",
    )
    val playShape: Shape = when (design) {
        NowPlayingDesign.ORBIT -> CircleShape
        NowPlayingDesign.MOSAIC -> SkinCornerShape(
            topStart = expressiveCorner,
            topEnd = 10.dp,
            bottomEnd = expressiveCorner,
            bottomStart = 10.dp,
        )
        else -> SkinCornerShape(expressiveCorner)
    }
    val previousInteraction = remember { MutableInteractionSource() }
    val previousPressed by previousInteraction.collectIsPressedAsState()
    val previousScale by animateFloatAsState(if (previousPressed) 0.88f else 1f, ExpressiveMotion.spatialSpring(), label = "previousPress")
    val prevNudge = remember { Animatable(0f) }
    val nextInteraction = remember { MutableInteractionSource() }
    val nextPressed by nextInteraction.collectIsPressedAsState()
    val nextScale by animateFloatAsState(if (nextPressed) 0.88f else 1f, ExpressiveMotion.spatialSpring(), label = "nextPress")
    val nextNudge = remember { Animatable(0f) }
    val scheme = MaterialTheme.colorScheme
    val glass = LocalLiquidGlass.current
    val foreground = LocalPlayerForeground.current
    val solidContainer = LocalPlayerButtonContainer.current
    val solidContent = LocalPlayerButtonContent.current
    val useTranslucent = glass || isTranslucent
    val sideColor = liquidGlassContainerColor(
        if (!useTranslucent && solidContainer != null) solidContainer else foreground.copy(alpha = 0.14f),
    )
    val sideContent = if (!useTranslucent && solidContent != null) solidContent else foreground
    val primaryColor = if (useTranslucent) foreground.copy(alpha = 0.14f) else scheme.primary
    val primaryContent = if (useTranslucent) foreground else scheme.onPrimary
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        LiquidGlassSurface(
            onClick = hapticClick {
                scope.launch {
                    prevNudge.snapTo(-10f)
                    prevNudge.animateTo(0f, ExpressiveMotion.spatialFast())
                }
                player.previous()
            },
            shape = shape,
            color = sideColor,
            contentColor = sideContent,
            glassModifier = Modifier.liquidGlassChrome(shape, glass, LiquidGlassPreset.PlayerControls, interactionSource = previousInteraction),
            interactionSource = previousInteraction,
            modifier = Modifier.size(52.dp).graphicsLayer { scaleX = previousScale; scaleY = previousScale },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(if (LocalIosTheme.current) 36.dp else 28.dp).graphicsLayer { translationX = prevNudge.value })
            }
        }
        LiquidGlassSurface(
            onClick = hapticClick {
                scope.launch {
                    playPulse.snapTo(1.07f)
                    playPulse.animateTo(1f, spring(dampingRatio = 0.50f, stiffness = 420f))
                }
                player.togglePlayPause()
            },
            glassModifier = Modifier.liquidGlassChrome(playShape, glass, LiquidGlassPreset.PlayerControls, interactionSource = interaction),
            interactionSource = interaction,
            shape = playShape,
            color = liquidGlassContainerColor(primaryColor),
            contentColor = primaryContent,
            modifier = Modifier.weight(1f, fill = false)
                .widthIn(min = 64.dp, max = if (design == NowPlayingDesign.ORBIT) 80.dp else if (design == NowPlayingDesign.FOCUS) 112.dp else 160.dp)
                .height(if (design == NowPlayingDesign.FOCUS) 64.dp else 72.dp)
                .playerLikePauseTarget()
                .graphicsLayer {
                    val s = scale * playPulse.value
                    scaleX = s
                    scaleY = s
                },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.isBuffering) CircularProgressIndicator(Modifier.size(28.dp), color = primaryContent)
                else AnimatedContent(
                    targetState = state.isPlaying,
                    transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.82f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.82f)) },
                    label = "playPauseIcon",
                ) { isPlaying ->
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (isPlaying) "Pause" else "Play",
                        Modifier.size(36.dp),
                    )
                }
            }
        }
        LiquidGlassSurface(
            onClick = hapticClick {
                scope.launch {
                    nextNudge.snapTo(10f)
                    nextNudge.animateTo(0f, ExpressiveMotion.spatialFast())
                }
                player.next()
            },
            shape = shape,
            color = sideColor,
            contentColor = sideContent,
            glassModifier = Modifier.liquidGlassChrome(shape, glass, LiquidGlassPreset.PlayerControls, interactionSource = nextInteraction),
            interactionSource = nextInteraction,
            modifier = Modifier.size(52.dp).playerLikeNextTarget().graphicsLayer { scaleX = nextScale; scaleY = nextScale },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(if (LocalIosTheme.current) 36.dp else 28.dp).graphicsLayer { translationX = nextNudge.value })
            }
        }
    }
}
