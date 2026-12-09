package com.lastwave.app.ui.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.LocalLiquidGlassBackdrop
import com.lastwave.app.ui.theme.liquidGlass
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Pink = Color(0xFFF107A3)
private val Violet = Color(0xFF7B2FF7)

/** Liquid glass like the mini player when the backdrop is there, else a frosted translucent fill with a light rim. */
@Composable
private fun Modifier.voiceGlass(shape: androidx.compose.ui.graphics.Shape): Modifier {
    val backdrop = LocalLiquidGlassBackdrop.current
    return if (backdrop != null && LocalLiquidGlass.current) {
        this.liquidGlass(backdrop, shape = shape, interactive = true, forceDark = true)
    } else {
        this.clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.07f))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.08f))), shape)
    }
}

/**
 * The one voice entry point. [listen] starts listening; [listening] is true while the mic is open; [reply] is the last line
 * said back ("Playing chill", "Paused"). Everything goes through [VoiceControl], so the DJ, playback, screens and search
 * all share the same commands and the same recogniser guesses.
 */
class VoiceState(val listen: () -> Unit, val listening: Boolean, val reply: String?)

@Composable
fun rememberVoice(prompt: String = "Say a command"): VoiceState {
    val control = hiltViewModel<VoiceHolder>().control
    val scope = rememberCoroutineScope()
    var listening by remember { mutableStateOf(false) }
    var reply by remember { mutableStateOf<String?>(null) }
    val listen = rememberListen(prompt, onState = { listening = it }, onAlternatives = { guesses ->
        scope.launch { reply = runCatching { control.handleAny(guesses) }.getOrDefault("That didn't work") }
    }) { }
    LaunchedEffect(reply) { if (reply != null) { delay(2600); reply = null } }
    return VoiceState(listen, listening, reply)
}

/** Round gradient mic with a pulse while listening and a small reply pill that slides out beside it. */
@Composable
fun VoiceMicButton(modifier: Modifier = Modifier) {
    val v = rememberVoice()
    val t = rememberInfiniteTransition(label = "voice")
    // Three glassy ripples leave the orb one after another while it listens.
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "ripple")
    val breathe by t.animateFloat(0.94f, 1.06f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "breathe")
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = v.reply != null,
            enter = fadeIn() + slideInHorizontally { it / 2 },
            exit = fadeOut() + slideOutHorizontally { it / 2 },
        ) {
            Text(
                v.reply.orEmpty(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp).widthIn(max = 220.dp)
                    .voiceGlass(RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (v.listening) {
                Canvas(Modifier.requiredSize(120.dp)) {
                    val base = 24.dp.toPx()
                    val reach = 36.dp.toPx()
                    for (k in 0 until 3) {
                        val f = (phase + k / 3f) % 1f
                        val r = base + reach * f
                        val fade = (1f - f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color.Transparent, Violet.copy(alpha = 0.10f * fade), Pink.copy(alpha = 0.22f * fade)),
                                center = center, radius = r,
                            ),
                            radius = r,
                        )
                        drawCircle(Color.White.copy(alpha = 0.55f * fade), radius = r, style = Stroke(width = 1.5.dp.toPx()))
                    }
                }
            }
            Box(
                Modifier.size(48.dp).scale(if (v.listening) breathe else 1f)
                    .voiceGlass(CircleShape)
                    .clip(CircleShape)
                    .background(if (v.listening) Brush.linearGradient(listOf(Violet.copy(alpha = 0.45f), Pink.copy(alpha = 0.45f))) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable(onClick = v.listen),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Mic, "Voice control", tint = Color.White) }
        }
    }
}
