package com.lastwave.app.ui.wrapped.slides

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.ui.theme.LayerBackdrop
import com.lastwave.app.ui.theme.isDeviceGlassCapable
import com.lastwave.app.ui.theme.layerBackdropCompat
import com.lastwave.app.ui.theme.rememberLayerBackdrop
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.WrappedGlassPlaque
import com.lastwave.app.ui.wrapped.components.WrappedTrackArtwork
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.ArchetypeId
import com.lastwave.app.ui.wrapped.data.ArchetypeVariant
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState

@Composable
fun YearSummarySlide(
    stats: WrappedStats,
    archetype: ArchetypeId,
    animated: Boolean,
    elapsedMsProvider: () -> Long = { 0L },
    legacyBlurBitmap: ImageBitmap? = null,
    modifier: Modifier = Modifier,
) {
    val topSong = stats.songs.firstOrNull()
    val variant: ArchetypeVariant = stats.archetypes[archetype] ?: stats.archetypes.getValue(ArchetypeId.NIGHT_RIDER)
    val isSun = archetype == ArchetypeId.SUN_BRINGER
    val glassCapable = isDeviceGlassCapable()
    val useLiquidPlaque = glassCapable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val plaqueLiquidState = if (useLiquidPlaque) rememberLiquidState() else null
    val rawBackdrop = rememberLayerBackdrop()
    val plaqueBackdrop = if (glassCapable && !useLiquidPlaque) rawBackdrop else null

    Box(modifier = modifier.fillMaxSize()) {
        // Layer 02: Recognizable Top-Song Artwork Atmosphere (50-60% blur reduction + sibling capture)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .graphicsLayer {
                    alpha = WrappedTimeMath.finiteProgress(
                        elapsedMsProvider(),
                        800L,
                        WrappedMotionSpec.EditorialEaseOut,
                        animated = animated,
                    )
                }
                .then(
                    when {
                        plaqueLiquidState != null -> Modifier.liquefiable(plaqueLiquidState)
                        plaqueBackdrop != null -> Modifier.layerBackdropCompat(plaqueBackdrop)
                        else -> Modifier
                    },
                )
                .background(WrappedColors.AfterHoursBase),
        ) {
            val saturateMatrix = remember { ColorMatrix().apply { setToSaturation(1.25f) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                WrappedTrackArtwork(
                    track = topSong,
                    contentDescription = "Blurred soundtrack atmosphere",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.14f
                            scaleY = 1.14f
                            alpha = 0.86f
                        }
                        .blur(12.dp, BlurredEdgeTreatment.Unbounded),
                )
            } else if (legacyBlurBitmap != null) {
                Image(
                    bitmap = legacyBlurBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.colorMatrix(saturateMatrix),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.14f
                            scaleY = 1.14f
                            alpha = 0.88f
                        },
                )
            } else if (!stats.isRealData) {
                Image(
                    painter = painterResource(R.drawable.wrapped_bg_after_hours_blur),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.colorMatrix(saturateMatrix),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.14f
                            scaleY = 1.14f
                            alpha = 0.88f
                        },
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to WrappedColors.DarkSurfaceLowest.copy(alpha = 0.34f),
                            0.5f to WrappedColors.DarkSurfaceLowest.copy(alpha = 0.14f),
                            1.0f to WrappedColors.DarkSurfaceLowest.copy(alpha = 0.44f),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            if (isSun) {
                                listOf(WrappedColors.GoldenAmber.copy(alpha = 0.16f), Color.Transparent, Color(0x26F97316))
                            } else {
                                listOf(Color(0x285E0B15), Color.Transparent, Color(0x20F97316))
                            },
                        ),
                    ),
            )
        }

        // Isolated Export-Ready Frosted Glass Summary Poster Surface cleanly inside chrome clearance
        Box(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            YearSummaryPosterCard(
                stats = stats,
                variant = variant,
                animated = animated,
                elapsedMsProvider = elapsedMsProvider,
                liquidState = plaqueLiquidState,
                backdrop = plaqueBackdrop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun YearSummaryPosterCard(
    stats: WrappedStats,
    variant: ArchetypeVariant,
    animated: Boolean,
    elapsedMsProvider: () -> Long = { 0L },
    liquidState: LiquidState? = null,
    backdrop: LayerBackdrop? = null,
    modifier: Modifier = Modifier,
) {
    val topSong = stats.songs.firstOrNull()
    val density = LocalDensity.current
    val plaqueRisePx = with(density) { 16.dp.toPx() }
    val sectionRisePx = with(density) { 8.dp.toPx() }

    WrappedGlassPlaque(
        liquidState = liquidState,
        backdrop = backdrop,
        modifier = modifier.graphicsLayer {
            val plaqueProgress = WrappedTimeMath.finiteProgress(
                elapsedMsProvider(),
                1000L,
                WrappedMotionSpec.EditorialEaseOut,
                delayMs = 150L,
                animated = animated,
            )
            val plaqueScale = 0.94f + 0.06f * plaqueProgress
            alpha = plaqueProgress
            translationY = (1f - plaqueProgress) * plaqueRisePx
            scaleX = plaqueScale
            scaleY = plaqueScale
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Stage 01: Poster Masthead & Soundtrack of the Year
            Column(
                modifier = Modifier.graphicsLayer {
                    val p = WrappedTimeMath.finiteProgress(
                        elapsedMsProvider(),
                        500L,
                        WrappedMotionSpec.EditorialEaseOut,
                        delayMs = 450L,
                        animated = animated,
                    )
                    alpha = p
                    translationY = (1f - p) * sectionRisePx
                },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ANNUAL ARCHIVE",
                        style = WrappedType.monoSm.copy(letterSpacing = 1.4.sp),
                        color = WrappedColors.IridescentPlatinum.copy(alpha = 0.85f),
                    )
                    Text(
                        text = "WRAPPED ${stats.year}",
                        style = WrappedType.monoSm.copy(letterSpacing = 1.4.sp),
                        color = WrappedColors.SupernovaChampagne,
                    )
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.2f))
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    WrappedTrackArtwork(
                        track = topSong,
                        contentDescription = "${topSong?.title ?: "Track"} cover",
                        modifier = Modifier
                            .size(72.dp)
                            .shadow(10.dp, RoundedCornerShape(3.dp))
                            .clip(RoundedCornerShape(3.dp))
                            .border(1.dp, WrappedColors.IridescentPlatinum.copy(alpha = 0.3f), RoundedCornerShape(3.dp)),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "SOUNDTRACK OF THE YEAR",
                            style = WrappedType.monoSm.copy(letterSpacing = 1.2.sp),
                            color = WrappedColors.SupernovaChampagne,
                        )
                        Text(
                            text = topSong?.title ?: "—",
                            style = WrappedType.displayMdMobile.copy(fontSize = 23.sp, lineHeight = 27.sp),
                            color = WrappedColors.IridescentPlatinum,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = topSong?.artist ?: "—",
                            style = WrappedType.titleMd,
                            color = WrappedColors.IridescentPlatinum.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.2f))
            }

            // Stage 02: Primary Listening Statistics
            Column(
                modifier = Modifier.graphicsLayer {
                    val p = WrappedTimeMath.finiteProgress(
                        elapsedMsProvider(),
                        500L,
                        WrappedMotionSpec.EditorialEaseOut,
                        delayMs = 700L,
                        animated = animated,
                    )
                    alpha = p
                    translationY = (1f - p) * sectionRisePx
                },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = WrappedMockData.formatCount(stats.minutes),
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = PlayfairDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 42.sp,
                                lineHeight = 42.sp,
                                letterSpacing = (-1.4).sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = WrappedColors.IridescentPlatinum,
                        )
                        Text(
                            text = "MINUTES LISTENED",
                            style = WrappedType.monoSm.copy(letterSpacing = 1.2.sp),
                            color = WrappedColors.IridescentPlatinum.copy(alpha = 0.80f),
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val genreLabel = when {
                            !stats.topGenreAvailable -> "TOP GENRE"
                            stats.topGenreScope == com.lastwave.app.data.wrapped.WrappedGenreScope.ALL_TIME -> "TOP GENRE · ALL-TIME EST."
                            stats.topGenreIsApproximate -> "TOP GENRE · EST."
                            else -> "TOP GENRE"
                        }
                        val adaptiveGenreSize = when {
                            stats.topGenre.length > 18 -> 20.sp
                            stats.topGenre.length > 13 -> 24.sp
                            else -> WrappedType.headlineLg.fontSize
                        }
                        Text(
                            text = genreLabel,
                            style = WrappedType.monoSm.copy(letterSpacing = 1.2.sp),
                            color = WrappedColors.IridescentPlatinum.copy(alpha = 0.80f),
                        )
                        Text(
                            text = stats.topGenre,
                            style = WrappedType.headlineLg.copy(
                                fontFamily = PlayfairDisplayFont,
                                fontStyle = FontStyle.Italic,
                                fontSize = adaptiveGenreSize,
                                lineHeight = (adaptiveGenreSize.value + 4f).sp,
                            ),
                            color = if (stats.topGenreAvailable) {
                                WrappedColors.SupernovaChampagne
                            } else {
                                WrappedColors.IridescentPlatinum.copy(alpha = 0.55f)
                            },
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 188.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.2f))
            }

            // Stage 03: Dual Top Five Artists & Songs Columns
            Column(
                modifier = Modifier.graphicsLayer {
                    val p = WrappedTimeMath.finiteProgress(
                        elapsedMsProvider(),
                        600L,
                        WrappedMotionSpec.EditorialEaseOut,
                        delayMs = 950L,
                        animated = animated,
                    )
                    alpha = p
                    translationY = (1f - p) * sectionRisePx
                },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RankedMiniList(
                        heading = "TOP ARTISTS",
                        headingColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.85f),
                        items = stats.artists.map { it.name },
                        modifier = Modifier.weight(1f),
                    )
                    VerticalDivider(
                        color = WrappedColors.IridescentPlatinum.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxHeight(),
                    )
                    RankedMiniList(
                        heading = "TOP SONGS",
                        headingColor = WrappedColors.SupernovaChampagne,
                        items = stats.songs.map { it.title },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.2f))
            }

            // Stage 04: Synchronized Listening Archetype Signature + Sculpture
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = WrappedTimeMath.finiteProgress(
                            elapsedMsProvider(),
                            700L,
                            WrappedMotionSpec.EditorialEaseOut,
                            delayMs = 1200L,
                            animated = animated,
                        )
                        val s = 0.96f + 0.04f * p
                        alpha = p
                        scaleX = s
                        scaleY = s
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "LISTENING ARCHETYPE",
                        style = WrappedType.monoSm.copy(letterSpacing = 1.2.sp),
                        color = WrappedColors.SupernovaChampagne,
                    )
                    Text(
                        text = "${variant.prefix} ${variant.title}",
                        style = WrappedType.headlineLg,
                        color = WrappedColors.IridescentPlatinum,
                    )
                }
                Image(
                    painter = painterResource(variant.foregroundRes),
                    contentDescription = "${variant.prefix} ${variant.title} emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(92.dp),
                )
            }

            // Stage 05: Minimal Editorial Footer
            Column(
                modifier = Modifier.graphicsLayer {
                    alpha = WrappedTimeMath.finiteProgress(
                        elapsedMsProvider(),
                        450L,
                        WrappedMotionSpec.EditorialEaseOut,
                        delayMs = 1450L,
                        animated = animated,
                    )
                },
            ) {
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.15f))
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "LASTWAVE WRAPPED",
                        style = WrappedType.monoSm.copy(letterSpacing = 1.4.sp),
                        color = WrappedColors.IridescentPlatinum.copy(alpha = 0.65f),
                    )
                    Text(
                        text = "${stats.year} ARCHIVE",
                        style = WrappedType.monoSm.copy(letterSpacing = 1.4.sp),
                        color = WrappedColors.IridescentPlatinum.copy(alpha = 0.65f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RankedMiniList(
    heading: String,
    headingColor: Color,
    items: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = heading,
            style = WrappedType.monoSm.copy(letterSpacing = 1.2.sp),
            color = headingColor,
        )
        items.forEachIndexed { idx, label ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = WrappedMockData.slideOrder(idx),
                    style = WrappedType.monoSm.copy(fontSize = 10.sp),
                    color = if (idx == 0) WrappedColors.SupernovaChampagne else WrappedColors.IridescentPlatinum.copy(alpha = 0.78f),
                )
                Text(
                    text = label,
                    style = if (idx == 0) {
                        WrappedType.labelLg.copy(fontFamily = PlayfairDisplayFont)
                    } else {
                        WrappedType.bodyMd.copy(fontSize = 13.sp, lineHeight = 16.sp)
                    },
                    color = if (idx == 0) WrappedColors.IridescentPlatinum else WrappedColors.IridescentPlatinum.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
