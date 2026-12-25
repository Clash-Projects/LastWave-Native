package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChromeCollapseChoreographyTest {

    @Test
    fun expandedRestShowsFullBarWithZeroTransform() {
        val frame = computeNavCollapseFrame(0f)
        assertThat(frame.shrinkFraction).isEqualTo(0f)
        assertThat(frame.slideFraction).isEqualTo(0f)
        assertThat(frame.otherTabsAlpha).isEqualTo(1f)
        assertThat(frame.labelAlpha).isEqualTo(1f)
        assertThat(frame.indicatorAlpha).isEqualTo(1f)
        assertThat(frame.iconCenterFraction).isEqualTo(0f)
        assertThat(computeDockBesidePillShiftXFraction(0f)).isEqualTo(0f)
        assertThat(computeDockBesidePillShiftYFraction(0f)).isEqualTo(0f)

        val geom = computeNavCollapseGeometry(
            frame = frame,
            barWidthPx = 360f,
            barHeightPx = 64f,
            safeWidthPx = 412f,
            pillSizePx = 56f,
            barBottomMarginPx = 10f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = 63f,
            restIconCenterY = 24f,
            isLtr = true,
        )
        assertThat(geom.capsuleWidthPx).isEqualTo(360f)
        assertThat(geom.capsuleHeightPx).isEqualTo(64f)
        assertThat(geom.capsuleLeftPx).isEqualTo(0f)
        assertThat(geom.capsuleTopPx).isEqualTo(0f)
        assertThat(geom.iconTranslationX).isWithin(0.001f).of(0f)
        assertThat(geom.iconTranslationY).isWithin(0.001f).of(0f)
    }

    @Test
    fun stageOneShrinksFromRightIntoSingleCenteredFeedIconBeforeSliding() {
        val midFrame = computeNavCollapseFrame(0.25f)
        assertThat(midFrame.shrinkFraction).isGreaterThan(0.35f)
        assertThat(midFrame.slideFraction).isEqualTo(0f)
        assertThat(midFrame.otherTabsAlpha).isEqualTo(0f)
        assertThat(midFrame.labelAlpha).isEqualTo(0f)
        assertThat(midFrame.iconCenterFraction).isGreaterThan(0.4f)
        assertThat(computeDockBesidePillShiftXFraction(0.25f)).isEqualTo(0f)
        assertThat(computeDockBesidePillShiftYFraction(0.25f)).isEqualTo(0f)

        val endStageOne = computeNavCollapseFrame(0.50f)
        assertThat(endStageOne.shrinkFraction).isGreaterThan(0.95f)
        assertThat(endStageOne.slideFraction).isEqualTo(0f)
        assertThat(endStageOne.indicatorAlpha).isEqualTo(0f)
        assertThat(endStageOne.iconCenterFraction).isEqualTo(1f)
        assertThat(computeDockBesidePillShiftYFraction(0.50f)).isEqualTo(0f)

        val restX = 63f
        val restY = 24f
        val geom = computeNavCollapseGeometry(
            frame = endStageOne,
            barWidthPx = 360f,
            barHeightPx = 64f,
            safeWidthPx = 412f,
            pillSizePx = 56f,
            barBottomMarginPx = 10f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = restX,
            restIconCenterY = restY,
            isLtr = true,
        )
        // Left edge remains anchored at bar start (0f) while right edge pulls inward.
        assertThat(geom.capsuleLeftPx).isEqualTo(0f)
        assertThat(restX + geom.iconTranslationX).isWithin(0.01f).of(28f)
        assertThat(restY + geom.iconTranslationY).isWithin(0.01f).of(64f - 28f)
    }

    @Test
    fun stageTwoSlidesCapsuleAndIconTogetherToStartCornerInLtrAndRtl() {
        val midFrame = computeNavCollapseFrame(0.75f)
        val shiftX = computeDockBesidePillShiftXFraction(0.75f)
        val shiftY = computeDockBesidePillShiftYFraction(0.75f)
        assertThat(midFrame.shrinkFraction).isEqualTo(1f)
        assertThat(midFrame.slideFraction).isGreaterThan(0.45f)
        assertThat(shiftX).isGreaterThan(shiftY)

        // Centered narrow MD3 dock (236dp on 412dp screen -> startX = 88dp) slides left to 14dp.
        val settled = computeNavCollapseFrame(1f)
        val restX = 38f
        val restY = 30f
        val ltr = computeNavCollapseGeometry(
            frame = settled,
            barWidthPx = 236f,
            barHeightPx = 60f,
            safeWidthPx = 412f,
            pillSizePx = 56f,
            barBottomMarginPx = 12f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = restX,
            restIconCenterY = restY,
            isLtr = true,
        )
        val barStartLtr = (412f - 236f) * 0.5f
        assertThat(ltr.capsuleWidthPx).isEqualTo(56f)
        assertThat(ltr.capsuleHeightPx).isEqualTo(56f)
        assertThat(barStartLtr + ltr.capsuleLeftPx).isWithin(0.01f).of(14f)
        assertThat(restX + ltr.iconTranslationX).isWithin(0.01f).of(ltr.capsuleLeftPx + 28f)
        assertThat(restY + ltr.iconTranslationY).isWithin(0.01f).of(ltr.capsuleTopPx + 28f)

        val rtl = computeNavCollapseGeometry(
            frame = settled,
            barWidthPx = 236f,
            barHeightPx = 60f,
            safeWidthPx = 412f,
            pillSizePx = 56f,
            barBottomMarginPx = 12f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = 236f - 38f,
            restIconCenterY = restY,
            isLtr = false,
        )
        assertThat(barStartLtr + rtl.capsuleLeftPx + rtl.capsuleWidthPx).isWithin(0.01f).of(412f - 14f)
        assertThat((236f - 38f) + rtl.iconTranslationX).isWithin(0.01f).of(rtl.capsuleLeftPx + 28f)
    }

    @Test
    fun flatBarLiftsOutOfGestureInsetDuringStageOneAndLandsCenteredInBothDirections() {
        val barW = 412f
        val barH = 104f // 80dp bar + 24dp gesture inset
        val inset = 24f
        val restX = 68f
        val restY = 28f

        val rest = computeFlatNavCollapseGeometry(
            frame = computeNavCollapseFrame(0f),
            barWidthPx = barW,
            barHeightPx = barH,
            bottomInsetPx = inset,
            pillSizePx = 56f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = restX,
            restIconCenterY = restY,
            isLtr = true,
        )
        assertThat(rest.capsuleWidthPx).isEqualTo(barW)
        assertThat(rest.capsuleHeightPx).isEqualTo(barH)
        assertThat(rest.capsuleLeftPx).isEqualTo(0f)
        assertThat(rest.capsuleTopPx).isEqualTo(0f)

        val endStageOne = computeFlatNavCollapseGeometry(
            frame = computeNavCollapseFrame(0.56f),
            barWidthPx = barW,
            barHeightPx = barH,
            bottomInsetPx = inset,
            pillSizePx = 56f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = restX,
            restIconCenterY = restY,
            isLtr = true,
        )
        // Bottom edge already lifted to 12dp above the 24dp gesture inset (no dip into gesture bar).
        assertThat(endStageOne.capsuleTopPx + endStageOne.capsuleHeightPx).isWithin(0.01f).of(barH - inset - 12f)

        val settledLtr = computeFlatNavCollapseGeometry(
            frame = computeNavCollapseFrame(1f),
            barWidthPx = barW,
            barHeightPx = barH,
            bottomInsetPx = inset,
            pillSizePx = 56f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = restX,
            restIconCenterY = restY,
            isLtr = true,
        )
        assertThat(settledLtr.capsuleLeftPx).isWithin(0.01f).of(14f)
        assertThat(settledLtr.capsuleTopPx + settledLtr.capsuleHeightPx).isWithin(0.01f).of(barH - inset - 12f)
        assertThat(restX + settledLtr.iconTranslationX).isWithin(0.01f).of(settledLtr.capsuleLeftPx + 28f)
        assertThat(restY + settledLtr.iconTranslationY).isWithin(0.01f).of(settledLtr.capsuleTopPx + 28f)

        val settledRtl = computeFlatNavCollapseGeometry(
            frame = computeNavCollapseFrame(1f),
            barWidthPx = barW,
            barHeightPx = barH,
            bottomInsetPx = inset,
            pillSizePx = 56f,
            targetStartMarginPx = 14f,
            targetBottomMarginPx = 12f,
            restIconCenterX = barW - restX,
            restIconCenterY = restY,
            isLtr = false,
        )
        assertThat(settledRtl.capsuleLeftPx + settledRtl.capsuleWidthPx).isWithin(0.01f).of(barW - 14f)
        assertThat(settledRtl.capsuleTopPx + settledRtl.capsuleHeightPx).isWithin(0.01f).of(barH - inset - 12f)
        assertThat((barW - restX) + settledRtl.iconTranslationX).isWithin(0.01f).of(settledRtl.capsuleLeftPx + 28f)
        assertThat(restY + settledRtl.iconTranslationY).isWithin(0.01f).of(settledRtl.capsuleTopPx + 28f)
    }
}
