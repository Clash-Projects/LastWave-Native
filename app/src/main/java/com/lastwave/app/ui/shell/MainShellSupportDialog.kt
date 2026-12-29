package com.lastwave.app.ui.shell

import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.Send
import com.lastwave.app.R
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun JoinSupportDialog(
    onDismiss: () -> Unit,
) {
    val textContext = LocalContext.current

    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = SkinCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = textContext.getString(R.string.profile_join_support),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = textContext.getString(R.string.profile_connect_with_us),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = textContext.getString(R.string.common_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = textContext.getString(R.string.set_community_support_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(2.dp))

                // Telegram Channel: MaterialYouApp
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SkinCornerShape(14.dp))
                        .clickable {
                            openMaterialYouChannel(context)
                            onDismiss()
                        },
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.70f),
                    shape = SkinCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF24A1DE).copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = textContext.getString(R.string.profile_material_you_channel),
                                    tint = Color(0xFF24A1DE),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = textContext.getString(R.string.profile_material_you_apps),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "t.me/MaterialYouApp",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                // Telegram Support: ClashProjects
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SkinCornerShape(14.dp))
                        .clickable {
                            openTelegramSupport(context)
                            onDismiss()
                        },
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.70f),
                    shape = SkinCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF24A1DE).copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = textContext.getString(R.string.profile_telegram_support),
                                    tint = Color(0xFF24A1DE),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = textContext.getString(R.string.profile_clashprojects_support),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = textContext.getString(R.string.profile_clashprojects_on_telegram),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                // Discord Community
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SkinCornerShape(14.dp))
                        .clickable {
                            openDiscordSupport(context)
                            onDismiss()
                        },
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.70f),
                    shape = SkinCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF5865F2).copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = textContext.getString(R.string.set_discord_support),
                                    tint = Color(0xFF5865F2),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = textContext.getString(R.string.profile_lastwave_discord),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = textContext.getString(R.string.profile_community_and_discussions),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = onDismiss,
                shape = SkinCornerShape(14.dp),
            ) {
                Text(
                    text = textContext.getString(R.string.common_close),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
    )
}

private fun openMaterialYouChannel(context: android.content.Context) {
    val tgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=MaterialYouApp")).apply {
        setPackage("org.telegram.messenger")
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val genericTgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=MaterialYouApp")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val webIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/MaterialYouApp")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val success = runCatching { context.startActivity(tgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(genericTgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(webIntent); true }.getOrDefault(false)
    if (!success) {
        android.widget.Toast.makeText(context, com.lastwave.app.util.AppLocaleManager.wrap(context).getString(R.string.profile_no_browser), android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun openTelegramSupport(context: android.content.Context) {
    val tgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=clashprojects")).apply {
        setPackage("org.telegram.messenger")
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val genericTgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=clashprojects")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val webIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/clashprojects")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val success = runCatching { context.startActivity(tgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(genericTgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(webIntent); true }.getOrDefault(false)
    if (!success) {
        android.widget.Toast.makeText(context, com.lastwave.app.util.AppLocaleManager.wrap(context).getString(R.string.profile_no_browser), android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun openDiscordSupport(context: android.content.Context) {
    val discordIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://discord.gg/DmyM2p2fMe")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val success = runCatching { context.startActivity(discordIntent); true }.getOrDefault(false)
    if (!success) {
        android.widget.Toast.makeText(context, com.lastwave.app.util.AppLocaleManager.wrap(context).getString(R.string.profile_browser_hint), android.widget.Toast.LENGTH_SHORT).show()
    }
}
