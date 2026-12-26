package com.lastwave.app.ui.player.lyricsshare

import androidx.annotation.FontRes
import androidx.annotation.StringRes
import com.lastwave.app.R
import java.io.Serializable

/** The card layouts. [classic] ones come from [ShareCardRenderer] and only make still images. */
enum class ShareStyle(@param:StringRes val label: Int, val classic: CardMode? = null) {
    STAGE(R.string.lyshare_style_stage),
    PLAYER(R.string.lyshare_style_player),
    VINYL(R.string.lyshare_style_vinyl),
    POSTER(R.string.lyshare_style_poster),
    POLAROID(R.string.lyshare_style_polaroid),
    CHAT(R.string.lyshare_style_chat),
    NEON(R.string.lyshare_style_neon),
    FILM(R.string.lyshare_style_film),
    QUOTE(R.string.lyshare_style_quote),
    FRONT_PAGE(R.string.lyshare_style_front_page),
    TICKET(R.string.lyshare_style_ticket),
    RECEIPT(R.string.lyshare_style_receipt),
    TERMINAL(R.string.lyshare_style_terminal),
    SONG(R.string.lyshare_mode_song, CardMode.Song),
    LYRICS(R.string.lyshare_mode_lyrics, CardMode.Lyrics),
}

enum class ShareShape(@param:StringRes val label: Int, val width: Int, val height: Int) {
    STORY(R.string.lyshare_shape_story, 1080, 1920),
    PORTRAIT(R.string.lyshare_shape_portrait, 1080, 1350),
    SQUARE(R.string.lyshare_shape_square, 1080, 1080),
    WIDE(R.string.lyshare_shape_wide, 1920, 1080),
}

enum class ShareBackdrop(@param:StringRes val label: Int) {
    COVER(R.string.lyshare_backdrop_cover),
    CANVAS(R.string.lyshare_backdrop_canvas),
    PHOTO(R.string.lyshare_backdrop_photo),
    COLOR(R.string.lyshare_backdrop_color),
}

/** How a word lights up as it is sung. */
enum class ShareKaraoke(@param:StringRes val label: Int) {
    FILL(R.string.lyshare_karaoke_fill),
    POP(R.string.lyshare_karaoke_pop),
    GLOW(R.string.lyshare_karaoke_glow),
    MARKER(R.string.lyshare_karaoke_marker),
    TYPE(R.string.lyshare_karaoke_type),
}

/** [res] null leaves the font to the style. */
enum class ShareFont(val label: String?, @param:FontRes val res: Int?) {
    AUTO(null, null),
    FLEX("Google Sans", R.font.google_sans_flex),
    BRICOLAGE("Bricolage", R.font.bricolage_grotesque),
    MONTSERRAT("Montserrat", R.font.montserrat),
    OUTFIT("Outfit", R.font.outfit),
    NUNITO("Nunito", R.font.nunito),
    SPACE("Space Grotesk", R.font.space_grotesk),
    PLAYFAIR("Playfair", R.font.playfair_display_700_normal),
    PLAYFAIR_ITALIC("Playfair Italic", R.font.playfair_display_600_italic),
    FRAUNCES("Fraunces", R.font.fraunces_800_normal),
    FRAUNCES_ITALIC("Fraunces Italic", R.font.fraunces_400_italic),
    MONO("Space Mono", R.font.space_mono_700_normal),
}

enum class ShareAlign(@param:StringRes val label: Int) {
    AUTO(R.string.lyshare_auto),
    START(R.string.lyshare_align_start),
    CENTER(R.string.lyshare_align_center),
    END(R.string.lyshare_align_end),
}

/** Everything the user can change about a card or clip. */
data class ShareDesign(
    val style: ShareStyle = ShareStyle.STAGE,
    val shape: ShareShape = ShareShape.STORY,
    val backdrop: ShareBackdrop = ShareBackdrop.COVER,
    val photo: SharePhoto? = null,
    val color: Int = ColorContrastHelper.BRAND_LIME,
    /** Colour of the words; null picks one that reads on the card. */
    val textColor: Int? = null,
    val blur: Float = 0.25f,
    val dim: Float = 0.35f,
    val font: ShareFont = ShareFont.AUTO,
    val align: ShareAlign = ShareAlign.AUTO,
    val textScale: Float = 1f,
    val karaoke: ShareKaraoke = ShareKaraoke.FILL,
    val showCover: Boolean = true,
    val showTitle: Boolean = true,
    val showLogo: Boolean = true,
) : Serializable

/** What one clip pixel of blur is at full strength, on a card 1080 wide. */
internal const val MAX_BLUR_PX = 48f
