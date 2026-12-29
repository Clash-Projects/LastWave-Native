package com.lastwave.app.ui.theme

import androidx.compose.ui.res.vectorResource
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import com.lastwave.app.R

// Adapted from Rapleify 115cdd8, AppIcon.kt. Resolve at draw time so remembered
// menu entries, tabs and player actions can keep their original ImageVector.
@DrawableRes
internal fun cupertinoSymbol(name: String, navigationTab: Boolean = false): Int? = when (name) {
    "AccountCircle" -> R.drawable.ic_cupertino_person_circle_outline
    "Add" -> R.drawable.ic_cupertino_add_outline
    "AddCircleOutline", "PlaylistAdd" -> R.drawable.ic_cupertino_add_circle_outline
    "Album" -> R.drawable.ic_cupertino_disc_outline
    "AllInclusive" -> R.drawable.ic_cupertino_infinite_outline
    "Android" -> R.drawable.ic_cupertino_logo_android
    "Apps" -> R.drawable.ic_cupertino_apps_outline
    "ArrowBack" -> R.drawable.ic_cupertino_back
    "ArrowDownward", "VerticalAlignBottom" -> R.drawable.ic_cupertino_arrow_down_outline
    "ArrowForward", "ArrowForwardIos", "ChevronRight" -> R.drawable.ic_cupertino_forward
    "ArrowUpward" -> R.drawable.ic_cupertino_arrow_up_outline
    "Audiotrack", "MusicNote" -> R.drawable.ic_cupertino_musical_note
    "AutoAwesome" -> R.drawable.ic_cupertino_sparkles_outline
    "Backup", "CloudUpload" -> R.drawable.ic_cupertino_cloud_upload_outline
    "BarChart" -> R.drawable.ic_cupertino_bar_chart_outline
    "BatterySaver" -> R.drawable.ic_cupertino_battery_half_outline
    "Bedtime", "DarkMode" -> R.drawable.ic_cupertino_moon
    "Block" -> R.drawable.ic_cupertino_ban_outline
    "Bolt" -> R.drawable.ic_cupertino_flash_outline
    "BookmarkAdd" -> R.drawable.ic_cupertino_bookmark
    "BrightnessAuto", "LightMode", "WbSunny" -> R.drawable.ic_cupertino_sunny_outline
    "BubbleChart" -> R.drawable.ic_cupertino_ellipse_outline
    "BugReport" -> R.drawable.ic_cupertino_bug
    "CalendarMonth", "DateRange" -> R.drawable.ic_cupertino_calendar_outline
    "Campaign" -> R.drawable.ic_cupertino_notifications
    "Casino" -> R.drawable.ic_cupertino_dice_outline
    "Cast", "CastConnected" -> R.drawable.ic_cupertino_cast
    "Category" -> R.drawable.ic_cupertino_shapes_outline
    "Check" -> R.drawable.ic_cupertino_check
    "CheckCircle" -> R.drawable.ic_cupertino_check_circle
    "Checklist" -> R.drawable.ic_cupertino_list_circle_outline
    "Clear", "Close" -> R.drawable.ic_cupertino_close_outline
    "Cloud" -> R.drawable.ic_cupertino_cloud
    "CloudDownload" -> R.drawable.ic_cupertino_cloud_download_outline
    "CloudOff" -> R.drawable.ic_cupertino_cloud_offline_outline
    "CloudSync", "Sync" -> R.drawable.ic_cupertino_sync_outline
    "Code" -> R.drawable.ic_cupertino_code
    "Coffee" -> R.drawable.ic_cupertino_cafe_outline
    "Palette" -> R.drawable.ic_cupertino_color_palette
    "Colorize" -> R.drawable.ic_cupertino_color_wand_outline
    "Devices" -> R.drawable.ic_cupertino_phone_portrait
    "Computer" -> R.drawable.ic_cupertino_desktop_outline
    "ContentCopy" -> R.drawable.ic_cupertino_copy
    "ContentPaste" -> R.drawable.ic_cupertino_clipboard_outline
    "Contrast" -> R.drawable.ic_cupertino_contrast_outline
    "CreateNewFolder" -> R.drawable.ic_cupertino_folder_open
    "Dashboard" -> R.drawable.ic_cupertino_grid_outline
    "Delete", "DeleteOutline" -> R.drawable.ic_cupertino_remove
    "DeleteSweep" -> R.drawable.ic_cupertino_trash_bin_outline
    "Description" -> R.drawable.ic_cupertino_document_text_outline
    "Dns" -> R.drawable.ic_cupertino_server_outline
    "Download", "FileDownload" -> R.drawable.ic_cupertino_download_outline
    "DownloadDone" -> R.drawable.ic_cupertino_checkmark_done_outline
    "Downloading", "SystemUpdate" -> R.drawable.ic_cupertino_arrow_down_circle_outline
    "DragHandle" -> R.drawable.ic_cupertino_reorder_two_outline
    "Edit" -> R.drawable.ic_cupertino_create_outline
    "BrandingWatermark" -> R.drawable.ic_launcher_logo
    "Tune" -> R.drawable.ic_cupertino_tune
    "ErrorOutline" -> R.drawable.ic_cupertino_error
    "ExpandLess", "KeyboardArrowUp" -> R.drawable.ic_cupertino_chevron_up_outline
    "ExpandMore", "KeyboardArrowDown" -> R.drawable.ic_cupertino_chevron_down_outline
    "Explore" -> R.drawable.ic_cupertino_compass_outline
    "Extension" -> R.drawable.ic_cupertino_extension_puzzle_outline
    "FastForward" -> R.drawable.ic_cupertino_play_forward
    "FastRewind" -> R.drawable.ic_cupertino_play_back
    "Favorite" -> R.drawable.ic_cupertino_heart
    "FavoriteBorder" -> R.drawable.ic_cupertino_heart_outline
    "FilterTiltShift" -> R.drawable.ic_cupertino_aperture_outline
    "Folder" -> R.drawable.ic_cupertino_folder_outline
    "FolderOpen" -> R.drawable.ic_cupertino_folder_open_outline
    "FormatListBulleted" -> R.drawable.ic_cupertino_list_outline
    "FormatQuote" -> R.drawable.ic_cupertino_lyrics_quote
    "FormatSize", "TextFields" -> R.drawable.ic_cupertino_text_outline
    "Forward10" -> R.drawable.ic_cupertino_forward_10
    "Forward30" -> R.drawable.ic_cupertino_forward_30
    "Fullscreen" -> R.drawable.ic_cupertino_expand_outline
    "FullscreenExit" -> R.drawable.ic_cupertino_contract_outline
    "GraphicEq" -> R.drawable.ic_cupertino_pulse_outline
    "Group", "People" -> R.drawable.ic_cupertino_people_outline
    "Headphones", "Headset" -> R.drawable.ic_cupertino_headset
    "HighQuality" -> R.drawable.ic_cupertino_hd
    "History" -> R.drawable.ic_cupertino_restore
    "Home" -> R.drawable.ic_cupertino_home
    "HomeOutline" -> R.drawable.ic_cupertino_home_outline
    "Hub" -> R.drawable.ic_cupertino_git_network_outline
    "Image" -> R.drawable.ic_cupertino_image_outline
    "Info" -> R.drawable.ic_cupertino_info
    "IosShare", "Share" -> R.drawable.ic_cupertino_share
    "Key" -> R.drawable.ic_cupertino_vpn_key
    "Translate" -> R.drawable.ic_cupertino_language_outline
    "Leaderboard" -> R.drawable.ic_cupertino_statistics
    "LibraryMusic" -> R.drawable.ic_cupertino_collection
    "LinearScale" -> R.drawable.ic_cupertino_options_outline
    "Link" -> R.drawable.ic_cupertino_link_outline
    "Lock" -> R.drawable.ic_cupertino_lock
    "LockOpen" -> R.drawable.ic_cupertino_lock_open_outline
    "Logout" -> R.drawable.ic_cupertino_log_out_outline
    "Lyrics" -> R.drawable.ic_cupertino_reader_outline
    "Menu" -> R.drawable.ic_cupertino_menu_outline
    "Mic" -> R.drawable.ic_cupertino_mic_outline
    "MoreHoriz", "MoreVert" -> R.drawable.ic_cupertino_more
    "MusicOff", "VolumeMute" -> R.drawable.ic_cupertino_volume_off_outline
    "MyLocation" -> R.drawable.ic_cupertino_locate_outline
    "NewReleases" -> R.drawable.ic_cupertino_ribbon_outline
    "NotificationsActive" -> R.drawable.ic_cupertino_notifications
    "Notifications" -> R.drawable.ic_cupertino_notifications_outline
    "OpenInNew" -> R.drawable.ic_cupertino_open
    "Pause" -> R.drawable.ic_cupertino_pause_bars
    "Payments" -> R.drawable.ic_cupertino_card_outline
    "Person" -> R.drawable.ic_cupertino_person
    "PersonOutline" -> R.drawable.ic_cupertino_person_outline
    "PhotoLibrary" -> R.drawable.ic_cupertino_images_outline
    "PlayArrow" -> R.drawable.ic_cupertino_play
    "PlayCircle" -> R.drawable.ic_cupertino_play_circle
    "Podcasts" -> R.drawable.ic_cupertino_mic_circle_outline
    "PushPin" -> R.drawable.ic_cupertino_pin_outline
    "QueueMusic" -> if (navigationTab) R.drawable.ic_cupertino_collection else R.drawable.ic_cupertino_musical_notes
    "QueuePlayNext" -> R.drawable.ic_cupertino_queue_plus
    "Radio", "SurroundSound" -> R.drawable.ic_cupertino_radio_outline
    "Refresh" -> R.drawable.ic_cupertino_refresh
    "Repeat" -> R.drawable.ic_cupertino_repeat_outline
    "RepeatOne" -> R.drawable.ic_cupertino_repeat_one
    "Replay10" -> R.drawable.ic_cupertino_replay_10
    "Replay30" -> R.drawable.ic_cupertino_replay_30
    "Replay" -> R.drawable.ic_cupertino_refresh_outline
    "Reply" -> R.drawable.ic_cupertino_return_up_back_outline
    "RestartAlt" -> R.drawable.ic_cupertino_restart
    "Save" -> R.drawable.ic_cupertino_save_outline
    "Schedule" -> R.drawable.ic_cupertino_clock
    "ScreenRotation" -> R.drawable.ic_cupertino_rotation
    "Search" -> R.drawable.ic_cupertino_magnifier
    "SearchOff" -> R.drawable.ic_cupertino_search_circle_outline
    "Sell" -> R.drawable.ic_cupertino_pricetag_outline
    "Send" -> R.drawable.ic_cupertino_paper_plane_outline
    "Settings" -> R.drawable.ic_cupertino_settings
    "Shuffle" -> R.drawable.ic_cupertino_shuffle_outline
    "SignalCellularAlt" -> R.drawable.ic_cupertino_signal
    "SkipNext" -> R.drawable.ic_cupertino_play_forward
    "SkipPrevious" -> R.drawable.ic_cupertino_play_back
    "SmartDisplay" -> R.drawable.ic_cupertino_videocam_outline
    "Sort" -> R.drawable.ic_cupertino_filter_outline
    "SpeakerPhone", "StayCurrentPortrait" -> R.drawable.ic_cupertino_phone_portrait_outline
    "Speed" -> R.drawable.ic_cupertino_speedometer_outline
    "Star" -> R.drawable.ic_cupertino_star
    "StarOutline" -> R.drawable.ic_cupertino_star_outline
    "StopCircle" -> R.drawable.ic_cupertino_stop_circle
    "Storefront" -> R.drawable.ic_cupertino_storefront_outline
    "Style", "Subscriptions" -> R.drawable.ic_cupertino_albums_outline
    "Subtitles" -> R.drawable.ic_cupertino_chatbox_outline
    "SwapHoriz" -> R.drawable.ic_cupertino_swap_horizontal_outline
    "SwapVert" -> R.drawable.ic_cupertino_swap_vertical_outline
    "SwitchAccount" -> R.drawable.ic_cupertino_people_circle_outline
    "SyncDisabled" -> R.drawable.ic_cupertino_sync_circle_outline
    "ThumbDown" -> R.drawable.ic_cupertino_thumbs_down
    "ThumbUp" -> R.drawable.ic_cupertino_thumbs_up
    "Timer" -> R.drawable.ic_cupertino_alarm
    "TrendingUp" -> R.drawable.ic_cupertino_trending_up_outline
    "TuneOutline" -> R.drawable.ic_cupertino_tune_outline
    "Usb" -> R.drawable.ic_cupertino_hardware_chip_outline
    "Verified" -> R.drawable.ic_cupertino_verified
    "Vibration" -> R.drawable.ic_cupertino_phone_portrait
    "VideoLibrary" -> R.drawable.ic_cupertino_film_outline
    "Visibility" -> R.drawable.ic_cupertino_eye_outline
    "VisibilityOff" -> R.drawable.ic_cupertino_eye_off_outline
    "VolumeDown" -> R.drawable.ic_cupertino_volume_low_outline
    "VolumeOff" -> R.drawable.ic_cupertino_volume_mute_outline
    "VolumeUp" -> R.drawable.ic_cupertino_volume_high_outline
    "Watch" -> R.drawable.ic_cupertino_watch_outline
    "Whatshot" -> R.drawable.ic_cupertino_flame_outline
    "Wifi" -> R.drawable.ic_cupertino_wifi
    "Abc" -> R.drawable.ic_cupertino_latin
    "Animation" -> R.drawable.ic_cupertino_sparkles_outline
    "Article" -> R.drawable.ic_cupertino_document_text_outline
    "AspectRatio" -> R.drawable.ic_cupertino_expand_outline
    "BatteryChargingFull" -> R.drawable.ic_cupertino_battery_charging
    "BlurOn" -> R.drawable.ic_cupertino_back_blur
    "ColorLens" -> R.drawable.ic_cupertino_color_filter_outline
    "Cookie" -> R.drawable.ic_cupertino_shield_outline
    "DataUsage" -> R.drawable.ic_cupertino_data_usage
    "DownloadForOffline" -> R.drawable.ic_cupertino_arrow_down_circle
    "FormatAlignCenter" -> R.drawable.ic_cupertino_align_center
    "Forum" -> R.drawable.ic_cupertino_chatbubbles_outline
    "Gradient" -> R.drawable.ic_cupertino_partly_sunny_outline
    "HourglassEmpty" -> R.drawable.ic_cupertino_hourglass_outline
    "Language" -> R.drawable.ic_cupertino_globe_outline
    "Memory" -> R.drawable.ic_cupertino_hardware_chip_outline
    "MonitorHeart" -> R.drawable.ic_cupertino_heart_outline
    "MoveToInbox" -> R.drawable.ic_cupertino_import
    "Equalizer" -> R.drawable.ic_cupertino_multitrack
    "Opacity" -> R.drawable.ic_cupertino_water_outline
    "PlaylistPlay" -> R.drawable.ic_cupertino_play_list
    "Restore" -> R.drawable.ic_cupertino_restore
    "ShortText" -> R.drawable.ic_cupertino_short_text
    "SmartButton" -> R.drawable.ic_cupertino_toggle_outline
    "SpatialAudio" -> R.drawable.ic_cupertino_headset
    "Speaker" -> R.drawable.ic_cupertino_speaker_phone
    "Storage" -> R.drawable.ic_cupertino_server_outline
    "Troubleshoot" -> R.drawable.ic_cupertino_search_circle_outline
    "Videocam" -> R.drawable.ic_cupertino_videocam_outline
    "ViewCarousel" -> R.drawable.ic_cupertino_layers_outline
    "ViewQuilt" -> R.drawable.ic_cupertino_grid_outline
    "Wallpaper" -> R.drawable.ic_cupertino_image_outline
    "Warning" -> R.drawable.ic_cupertino_error
    "Waves" -> R.drawable.ic_cupertino_waveform
    "Widgets" -> R.drawable.ic_cupertino_apps_outline
    else -> null // Custom quality, service and skin artwork.
}

@Composable
internal fun ThemedIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    tabSelected: Boolean? = null,
) {
    if (!LocalIosTheme.current) {
        Icon(imageVector, contentDescription, modifier, tint)
        return
    }
    val name = imageVector.name.substringAfterLast('.')
    val symbol = when {
        tabSelected == false && name == "Home" -> "HomeOutline"
        name == "Tune" && imageVector.name.contains("Outlined") -> "TuneOutline"
        else -> name
    }
    val resource = cupertinoSymbol(symbol, navigationTab = tabSelected != null)
    if (resource == null) {
        Icon(imageVector, contentDescription, modifier, tint)
        return
    }
    val optical = if (tabSelected == null) {
        // The larger insets on the 512-unit line icons make them look light at 24dp.
        val factor = when (symbol) {
            "Search", "MoreVert", "MoreHoriz", "SkipNext", "SkipPrevious", "ThumbUp", "ThumbDown" -> 1f
            "Settings", "Tune", "Cloud", "Palette", "Download", "NotificationsActive" -> 1.09f
            else -> 1.04f
        }
        modifier.graphicsLayer { scaleX = factor; scaleY = factor }
    } else {
        val scale = animateFloatAsState(
            if (tabSelected) 1.08f else 1f,
            spring(dampingRatio = 0.60f, stiffness = 380f),
            label = "tabSymbolScale",
        )
        val correction = if (name == "Home") 1.04f else 1f
        modifier.graphicsLayer {
            scaleX = scale.value * correction
            scaleY = scaleX
        }
    }
    Icon(painterResource(resource), contentDescription, optical, tint)
}

@Composable
internal fun ThemedIcon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = Icon(painter, contentDescription, modifier, tint)

// Keep the generic music/list symbol for playlist covers. Only a queue action gets the plus.
@Composable
internal fun addQueueIcon(material: ImageVector): ImageVector =
    if (LocalIosTheme.current) ImageVector.vectorResource(R.drawable.ic_cupertino_queue_plus) else material
