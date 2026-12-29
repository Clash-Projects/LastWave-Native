package com.lastwave.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R

/** Draws [title] with an "E" right after it when YouTube Music marks the song explicit. */
@Composable
internal fun ExplicitTitle(
    isExplicit: Boolean,
    tagColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    tagSize: TextUnit = 9.sp,
    title: @Composable () -> Unit,
) {
    if (!isExplicit) {
        title()
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.weight(1f, fill = false)) { title() }
            val description = stringResource(R.string.explicit_song)
            Text(
                "E",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = tagSize, lineHeight = tagSize * 1.45f),
                fontWeight = FontWeight.Bold,
                color = tagColor,
                modifier = Modifier
                    .background(tagColor.copy(alpha = 0.18f), RoundedCornerShape(3.dp))
                    .padding(horizontal = 4.dp)
                    .semantics { contentDescription = description },
            )
        }
    }
}

/** Full width as before, except when the tag has to sit right behind the title. */
internal fun Modifier.explicitTitleWidth(isExplicit: Boolean): Modifier =
    if (isExplicit) this else fillMaxWidth()
