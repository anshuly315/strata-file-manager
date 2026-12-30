package app.strata.skin

import androidx.compose.ui.graphics.Color

/**
 * The bright two-colour badges of tiles and places, lighter then deeper, the same in every skin: gradient skins paint them
 * as they are, the others take their hue from them. One table, so Pictures is one blue on Home, in the side panel and on an
 * app's own page. Which place has which colour is said where the places are listed.
 */
enum class Vivid(light: Long, deep: Long) {
    BLUE(0xFF4FB6FF, 0xFF1F7AEC),
    CORAL(0xFFFF8A5C, 0xFFF2512A),
    PINK(0xFFFF6FA5, 0xFFE0267A),
    AMBER(0xFFFFC53D, 0xFFF68B0B),
    GREEN(0xFF5FD67B, 0xFF239B4E),
    VIOLET(0xFFA98BF5, 0xFF6C47D9),
    TEAL(0xFF35C9C1, 0xFF0E9AA7),
    RED(0xFFFF7B7B, 0xFFD93C3C),
    INDIGO(0xFF8C9BFF, 0xFF4B5BE0),
    SLATE(0xFF8FA3B8, 0xFF55697F),
    SKY(0xFF5CC8FF, 0xFF2A8DF0),
    ORANGE(0xFFFFA24D, 0xFFEE6A1B),
    PURPLE(0xFF9C8CFF, 0xFF6A4BE0),
    IRIS(0xFF9B87FF, 0xFF5B3FD9),
    GRAPHITE(0xFF6B7280, 0xFF3F4652),
    IRON(0xFF6B7684, 0xFF3A434F),
    GREY(0xFF9AA8B6, 0xFF5F6E7E),
    STEEL(0xFF6FA8DC, 0xFF35699C),
    CORNFLOWER(0xFF5C9DFF, 0xFF2F6FEB),
    ROYAL(0xFF5C9DFF, 0xFF2A5BE0),
    HAZE(0xFF7FC4FF, 0xFF3A86D6),
    GOLD(0xFFFFD54F, 0xFFF0A000),
    HONEY(0xFFFFD45C, 0xFFE8A20C),
    ROSE(0xFFFF8AD0, 0xFFD6479F),
    BROWN(0xFFD2A77F, 0xFF96693F),
    LILAC(0xFFB79BFF, 0xFF7A55E0),
    MINT(0xFF6EDC8C, 0xFF2AA457),
    ORCHID(0xFFC08CFF, 0xFF7A3FE0),

    // The colours people know a service by.
    DRIVE(0xFF4FB6FF, 0xFF1A73E8),
    DROPBOX(0xFF5C9DFF, 0xFF0061FE),
    ONEDRIVE(0xFF52B4F5, 0xFF0A6CCB),
    MEGA(0xFFFF6B6B, 0xFFD9272E),
    S3(0xFFFFB04D, 0xFFE8730C),
    ;

    val light = Color(light)
    val deep = Color(deep)
    val pair: Pair<Color, Color> get() = light to deep
}
