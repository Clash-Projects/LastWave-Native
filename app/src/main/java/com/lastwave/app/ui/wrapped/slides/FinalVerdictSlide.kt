package com.lastwave.app.ui.wrapped.slides

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.app.data.wrapped.CharacterMatchingMethod
import com.lastwave.app.data.wrapped.MusicAgeResultTier
import com.lastwave.app.data.wrapped.WrappedMusicAgeResult
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.RollingNumber
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType

private val AgeLockEase = CubicBezierEasing(0.15f, 0.85f, 0.2f, 1f)

@Composable
fun FinalVerdictSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val v = stats.verdict
    val density = LocalDensity.current
    val portraitSlidePx = with(density) { 55.dp.toPx() }
    val lineRisePx = with(density) { 8.dp.toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        // Layer 01: Multidirectional Theatrical Backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambT = ambientElapsedMsProvider()
            val glowA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 21_000L, ambientAnimated))
            val glowB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 24_000L, ambientAnimated))

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xB8702B32), Color.Transparent),
                    center = Offset(size.width * (-0.06f + 0.16f * glowA), size.height * (0.14f + 0.12f * glowA)),
                    radius = size.maxDimension * 0.50f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xD6203442), Color.Transparent),
                    center = Offset(size.width * (1.06f - 0.16f * glowB), size.height * (0.34f - 0.12f * glowB)),
                    radius = size.maxDimension * 0.54f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x29D8B47A), Color.Transparent),
                    center = Offset(size.width * 0.50f, size.height * 0.52f),
                    radius = size.maxDimension * 0.36f,
                ),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0x5C090D14),
                    0.46f to Color(0x240E151E),
                    1.00f to Color(0xD1090D14),
                ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance(),
        ) {
            // Opening statement cleanly separated below persistent WrappedHeader
            Spacer(Modifier.height(8.dp))
            Text(
                text = buildAnnotatedString {
                    append(v.openingPrefix)
                    append(" ")
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = WrappedColors.VerdictChampagne)) {
                        append(v.openingAccent)
                    }
                },
                style = WrappedType.bodyMd.copy(fontFamily = PlayfairDisplayFont),
                color = WrappedColors.VerdictIvory.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .graphicsLayer {
                        alpha = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 600L, EaseOut, animated = animated)
                    },
            )

            // Constraint-aware body stage: Music Age (top-left) + Portrait/Verdict (prototype or release note)
            val realAge = if (stats.isRealData) {
                stats.musicAgeResult as? WrappedMusicAgeResult.Available
            } else {
                null
            }
            val displayAge = if (stats.isRealData) realAge?.displayedMusicAge else v.musicAge
            val hasCharacterIdentity = !stats.isRealData || (v.characterAvailable && v.characterName.isNotBlank())

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 24.dp, top = 4.dp)
                        .zIndex(1f)
                        .graphicsLayer {
                            alpha = WrappedTimeMath.finiteProgress(
                                elapsedMsProvider(),
                                450L,
                                EaseOut,
                                delayMs = 550L,
                                animated = animated,
                            )
                        },
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = if (stats.isRealData) "MUSIC AGE" else "YOUR MUSIC AGE",
                        style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                        color = WrappedColors.VerdictChampagne,
                    )
                    if (displayAge != null) {
                        RollingNumber(
                            value = displayAge,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontFamily = PlayfairDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (displayAge >= 100) 76.sp else 88.sp,
                                letterSpacing = (-2.5).sp,
                            ),
                            color = WrappedColors.VerdictChampagne.copy(alpha = 0.88f),
                            animated = animated,
                            durationMs = 1400,
                            delayMs = 550,
                            staggerMs = 50,
                            turns = 1,
                            cellHeightFactor = 1.12f,
                            easing = AgeLockEase,
                            elapsedMsProvider = elapsedMsProvider,
                        )
                        Text(
                            text = "YEARS",
                            style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                            color = WrappedColors.VerdictIvory.copy(alpha = 0.85f),
                        )
                        if (realAge != null && realAge.isEstimate) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = when (realAge.resultTier) {
                                    MusicAgeResultTier.TOP_TRACKS_ESTIMATE -> "ESTIMATED · TOP TRACKS"
                                    MusicAgeResultTier.LIMITED_DATA_ESTIMATE -> "LIMITED-DATA ESTIMATE"
                                    else -> ""
                                },
                                style = WrappedType.monoSm.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                color = WrappedColors.VerdictIvory.copy(alpha = 0.62f),
                            )
                        }
                    } else {
                        Text(
                            text = "\u2014",
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = PlayfairDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 84.sp,
                            ),
                            color = WrappedColors.VerdictChampagne.copy(alpha = 0.88f),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Not enough release-year data.",
                            style = WrappedType.bodyMd,
                            color = WrappedColors.VerdictIvory.copy(alpha = 0.78f),
                            modifier = Modifier.widthIn(max = 200.dp),
                        )
                    }
                }

                // Right-Side Character Portrait with isolated Offscreen DstIn feather masks + BlendMode.Lighten
                if (hasCharacterIdentity) {
                    val context = LocalContext.current
                    var remoteArtFailed by remember(v.artworkUrl) { mutableStateOf(false) }
                    val portraitUrl = v.artworkUrl?.takeIf { !remoteArtFailed && stats.isRealData }
                    val hasPreviewRes = !stats.isRealData && v.portraitRes != 0

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .fillMaxWidth(0.84f)
                            .fillMaxHeight(0.76f)
                            .zIndex(2f)
                            .graphicsLayer {
                                val pt = WrappedTimeMath.finiteProgress(
                                    elapsedMsProvider(),
                                    1100L,
                                    WrappedMotionSpec.EditorialEaseOut,
                                    delayMs = 2150L,
                                    animated = animated,
                                )
                                compositingStrategy = CompositingStrategy.Offscreen
                                blendMode = BlendMode.Lighten
                                alpha = pt
                                translationX = (1f - pt) * portraitSlidePx
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.00f to Color.Transparent,
                                        0.18f to Color.Black,
                                        0.56f to Color.Black,
                                        0.82f to Color(0x38000000),
                                        0.97f to Color.Transparent,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0.00f to Color.Transparent,
                                        0.28f to Color(0xF0000000),
                                        0.92f to Color.Black,
                                        1.00f to Color(0xCC000000),
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                    ) {
                        when {
                            portraitUrl != null -> {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(portraitUrl)
                                        .allowHardware(false)
                                        .crossfade(false)
                                        .build(),
                                    contentDescription = v.characterName,
                                    contentScale = ContentScale.Crop,
                                    alignment = BiasAlignment(
                                        horizontalBias = ((v.cropAnchorX - 0.5f) * 2f).coerceIn(-1f, 1f),
                                        verticalBias = ((v.cropAnchorY - 0.5f) * 2f).coerceIn(-1f, 1f),
                                    ),
                                    onError = { remoteArtFailed = true },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            hasPreviewRes -> {
                                Image(
                                    painter = painterResource(v.portraitRes),
                                    contentDescription = v.characterName,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            else -> {
                                // Polished typographic emblem when matched character has no cached/available TMDB image.
                                val initials = remember(v.characterName) {
                                    v.characterName.trim()
                                        .split(Regex("""\s+"""))
                                        .filter { it.isNotBlank() }
                                        .take(2)
                                        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                                        .joinToString("")
                                        .ifBlank { "★" }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = 28.dp, end = 16.dp),
                                    contentAlignment = Alignment.TopEnd,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(136.dp)
                                            .height(136.dp)
                                            .clip(CircleShape)
                                            .border(
                                                1.dp,
                                                WrappedColors.VerdictChampagne.copy(alpha = 0.28f),
                                                CircleShape,
                                            )
                                            .background(WrappedColors.VerdictChampagne.copy(alpha = 0.06f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = initials,
                                            style = androidx.compose.ui.text.TextStyle(
                                                fontFamily = PlayfairDisplayFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 46.sp,
                                                letterSpacing = (-1.0).sp,
                                            ),
                                            color = WrappedColors.VerdictChampagne.copy(alpha = 0.42f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Atmospheric Bottom Vignette
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(3f)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.50f to WrappedColors.VerdictCharcoal.copy(alpha = 0.35f),
                                1.0f to WrappedColors.VerdictCharcoal,
                            ),
                        ),
                )

                // Preserved Lower Billing Block
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .zIndex(4f)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (hasCharacterIdentity) {
                        val matchTagLabel = when {
                            !stats.isRealData -> "YOUR CINEMATIC MATCH"
                            v.matchingMethod == CharacterMatchingMethod.GENRE_BEHAVIOUR_FALLBACK -> "GENRE & BEHAVIOUR MATCH"
                            else -> "YOUR CINEMATIC MATCH"
                        }
                        val charNameFont = when {
                            v.characterName.length > 22 -> 34.sp
                            v.characterName.length > 15 -> 42.sp
                            else -> 50.sp
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.graphicsLayer {
                                val nt = WrappedTimeMath.finiteProgress(
                                    elapsedMsProvider(),
                                    650L,
                                    WrappedMotionSpec.EditorialEaseOut,
                                    delayMs = 2550L,
                                    animated = animated,
                                )
                                alpha = nt
                                translationY = (1f - nt) * lineRisePx
                            },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height(1.dp)
                                        .background(WrappedColors.VerdictChampagne.copy(alpha = 0.6f)),
                                )
                                Text(
                                    text = matchTagLabel,
                                    style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                                    color = WrappedColors.VerdictChampagne,
                                )
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height(1.dp)
                                        .background(WrappedColors.VerdictChampagne.copy(alpha = 0.6f)),
                                )
                            }

                            Text(
                                text = v.characterName,
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = PlayfairDisplayFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = charNameFont,
                                    lineHeight = (charNameFont.value + 4f).sp,
                                    letterSpacing = (-1.2).sp,
                                ),
                                color = WrappedColors.VerdictIvory,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (v.movieMetadata.isNotBlank()) {
                            Text(
                                text = v.movieMetadata.uppercase(),
                                style = WrappedType.monoSm.copy(letterSpacing = 1.5.sp),
                                color = WrappedColors.VerdictIvory.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = 310.dp)
                                    .graphicsLayer {
                                        val mt = WrappedTimeMath.finiteProgress(
                                            elapsedMsProvider(),
                                            550L,
                                            WrappedMotionSpec.EditorialEaseOut,
                                            delayMs = 2800L,
                                            animated = animated,
                                        )
                                        alpha = mt
                                        translationY = (1f - mt) * lineRisePx
                                    },
                            )
                        }

                        Text(
                            text = v.caption,
                            style = WrappedType.bodyMd.copy(
                                fontFamily = PlayfairDisplayFont,
                                fontStyle = FontStyle.Italic,
                                fontSize = if (v.caption.length > 105) 14.sp else WrappedType.bodyMd.fontSize,
                                lineHeight = 20.sp,
                            ),
                            color = WrappedColors.VerdictIvory.copy(alpha = 0.90f),
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 315.dp)
                                .graphicsLayer {
                                    val ct = WrappedTimeMath.finiteProgress(
                                        elapsedMsProvider(),
                                        550L,
                                        WrappedMotionSpec.EditorialEaseOut,
                                        delayMs = 3000L,
                                        animated = animated,
                                    )
                                    alpha = ct
                                    translationY = (1f - ct) * lineRisePx
                                },
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "LISTENING EDITION · ${stats.year}",
                                style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                                color = WrappedColors.VerdictChampagne,
                            )
                            Text(
                                text = v.caption,
                                style = WrappedType.bodyMd.copy(
                                    fontFamily = PlayfairDisplayFont,
                                    fontStyle = FontStyle.Italic,
                                ),
                                color = WrappedColors.VerdictIvory.copy(alpha = 0.86f),
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 310.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = WrappedTimeMath.finiteProgress(
                                    elapsedMsProvider(),
                                    500L,
                                    EaseOut,
                                    delayMs = 3200L,
                                    animated = animated,
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        HorizontalDivider(color = WrappedColors.VerdictChampagne.copy(alpha = 0.25f))
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "LASTWAVE WRAPPED ${stats.year}",
                                style = WrappedType.monoSm.copy(letterSpacing = 1.4.sp),
                                color = WrappedColors.VerdictIvory.copy(alpha = 0.70f),
                            )
                            Text(
                                text = "\u00b7",
                                style = WrappedType.monoSm,
                                color = WrappedColors.VerdictChampagne.copy(alpha = 0.50f),
                            )
                            Text(
                                text = "FIN.",
                                style = WrappedType.monoSm.copy(letterSpacing = 1.4.sp),
                                color = WrappedColors.VerdictChampagne,
                            )
                        }
                    }
                }
            }
        }
    }
}
