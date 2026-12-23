package com.lastwave.app.ui.skin

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.SkinCorners
import com.lastwave.app.data.skin.SkinTheme
import org.junit.Test

class SkinShapesTest {
    @Test fun noSkinKeepsEveryShapeAsBuilt() {
        val corners = SkinCornerScale(1f)
        assertThat(corners.single(12.dp)).isEqualTo(RoundedCornerShape(12.dp))
        assertThat(corners.percent(50)).isEqualTo(RoundedCornerShape(50))
        assertThat(corners.corners(28.dp, 28.dp, 0.dp, 0.dp)).isEqualTo(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
        assertThat(corners.single(12.3.dp)).isEqualTo(RoundedCornerShape(12.3.dp))
    }

    @Test fun squareSkinFlattensRadiiAndPills() {
        val corners = SkinCornerScale(0f)
        assertThat(corners.single(12.dp)).isEqualTo(RoundedCornerShape(0.dp))
        assertThat(corners.percent(50)).isEqualTo(RoundedCornerShape(0))
        assertThat(corners.corners(28.dp, 0.dp, 0.dp, 0.dp)).isEqualTo(RoundedCornerShape(0.dp))
    }

    @Test fun roundSkinScalesRadiiButKeepsPills() {
        val corners = SkinCornerScale(1.5f)
        assertThat(corners.single(12.dp)).isEqualTo(RoundedCornerShape(18.dp))
        assertThat(corners.percent(50)).isEqualTo(RoundedCornerShape(50))
    }

    @Test fun cornerFactorFollowsTheTheme() {
        assertThat(SkinTheme().cornerFactor()).isEqualTo(1f)
        assertThat(SkinTheme(corners = SkinCorners.SQUARE, cornerScale = 2f).cornerFactor()).isEqualTo(0f)
        assertThat(SkinTheme(corners = SkinCorners.ROUND, cornerScale = 0.5f).cornerFactor()).isEqualTo(0.75f)
    }
}
