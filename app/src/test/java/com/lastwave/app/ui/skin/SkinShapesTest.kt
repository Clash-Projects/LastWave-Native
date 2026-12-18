package com.lastwave.app.ui.skin

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.SkinCorners
import com.lastwave.app.data.skin.SkinTheme
import org.junit.After
import org.junit.Test

class SkinShapesTest {
    @After fun reset() {
        SkinShapes.factor = 1f
    }

    @Test fun noSkinKeepsEveryShapeAsBuilt() {
        SkinShapes.factor = 1f
        assertThat(SkinCornerShape(12.dp)).isEqualTo(RoundedCornerShape(12.dp))
        assertThat(SkinCornerShape(50)).isEqualTo(RoundedCornerShape(50))
        assertThat(SkinCornerShape(topStart = 28.dp, topEnd = 28.dp)).isEqualTo(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
        assertThat(SkinCornerShape(12.3.dp)).isEqualTo(RoundedCornerShape(12.3.dp))
    }

    @Test fun squareSkinFlattensRadiiAndPills() {
        SkinShapes.factor = 1f
        SkinCornerShape(12.dp)
        SkinShapes.factor = 0f
        assertThat(SkinCornerShape(12.dp)).isEqualTo(RoundedCornerShape(0.dp))
        assertThat(SkinCornerShape(50)).isEqualTo(RoundedCornerShape(0))
        assertThat(SkinCornerShape(topStart = 28.dp)).isEqualTo(RoundedCornerShape(0.dp))
    }

    @Test fun roundSkinScalesRadiiButKeepsPills() {
        SkinShapes.factor = 1.5f
        assertThat(SkinCornerShape(12.dp)).isEqualTo(RoundedCornerShape(18.dp))
        assertThat(SkinCornerShape(50)).isEqualTo(RoundedCornerShape(50))
    }

    @Test fun cornerFactorFollowsTheTheme() {
        assertThat(SkinTheme().cornerFactor()).isEqualTo(1f)
        assertThat(SkinTheme(corners = SkinCorners.SQUARE, cornerScale = 2f).cornerFactor()).isEqualTo(0f)
        assertThat(SkinTheme(corners = SkinCorners.ROUND, cornerScale = 0.5f).cornerFactor()).isEqualTo(0.75f)
    }
}
