package com.lastwave.app.ui.skin

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinStartup
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Once per process: a cold start, not every rotation or return from the background.
private var introPlayed = false

/**
 * The skin's intro, over the app while it loads underneath; it never holds anything up. [ready] turns true
 * when the launch splash is gone, and the skin that is on at that moment decides whether there is one.
 */
@Composable
internal fun SkinIntro(skin: Skin?, ready: Boolean) {
    var playing by remember { mutableStateOf<Pair<Skin, SkinStartup>?>(null) }
    LaunchedEffect(ready) {
        if (!ready || introPlayed) return@LaunchedEffect
        introPlayed = true
        playing = skin?.let { on -> on.startup?.let { on to it } }
    }
    val (on, startup) = playing ?: return
    var visible by remember { mutableStateOf(true) }
    val text = remember(startup) { startup.lines.joinToString("\n") }
    val typed = remember { Animatable(0f) }
    val shown by remember { derivedStateOf { text.take(typed.value.toInt()) } }
    var shaderOn by remember { mutableStateOf(startup.shader != null && startup.shaderSeconds > 0f) }
    var cursorOn by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val ms = (startup.seconds * 1000).toInt()
        val shaderMs = if (shaderOn) (startup.shaderSeconds * 1000).toInt().coerceAtMost(ms - FADE_MS - MIN_LINES_MS).coerceAtLeast(0) else 0
        launch {
            delay(shaderMs.toLong())
            shaderOn = false
            // Typed in the first part, so the last line can be read before it fades.
            val typing = startup.letterMs?.let { text.length * it }?.coerceAtMost(ms - shaderMs - FADE_MS) ?: ((ms - shaderMs) * 0.6f).toInt()
            typed.animateTo(text.length.toFloat(), tween(typing, easing = LinearEasing))
        }
        delay(ms - FADE_MS.toLong())
        visible = false
    }
    if (startup.cursor) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(BLINK_MS)
                cursorOn = !cursorOn
            }
        }
    }
    val font = rememberSkinFont(on, startup.font)
    AnimatedVisibility(visible, enter = EnterTransition.None, exit = fadeOut(tween(FADE_MS))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(startup.background?.toColor() ?: MaterialTheme.colorScheme.background)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.skin_intro_skip)) { visible = false },
            Alignment.Center,
        ) {
            if (shaderOn) {
                SkinShaderBox(on, startup.shader, Modifier.matchParentSize()) {}
            } else Column(Modifier.fillMaxWidth().padding(32.dp), Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally) {
                remember(on, startup.image) { on.file(startup.image) }?.let {
                    AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.heightIn(max = 240.dp))
                }
                if (text.isNotEmpty()) {
                    Text(
                        if (startup.cursor && cursorOn) shown + CURSOR else shown,
                        color = startup.color?.toColor() ?: MaterialTheme.colorScheme.onBackground,
                        fontSize = startup.size.sp,
                        fontFamily = font,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private const val FADE_MS = 250
private const val MIN_LINES_MS = 300
private const val BLINK_MS = 500L
private const val CURSOR = "\u2588"
