package app.strata.skin

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A skin is plain data: everything the UI draws reads from one of these.
 * Built-in skins, user edits and imported files all use this same shape.
 */
@Serializable
data class Skin(
    val id: String,
    val name: String,
    val author: String = "",
    val description: String = "",
    /** Component style family. */
    val style: SkinStyle = SkinStyle.MATERIAL,
    /** Colours for light mode; null means the skin is dark only. */
    val light: Palette? = null,
    /** Colours for dark mode; null means the skin is light only. */
    val dark: Palette? = null,
    /** Take the accent family from the wallpaper (Android 12+) instead of the palette. */
    val dynamicColor: Boolean = false,
    val shape: Shapes = Shapes(),
    val surface: Surfaces = Surfaces(),
    val backdrop: Backdrop = Backdrop(),
    val type: Typography = Typography(),
    val layout: Layout = Layout(),
    val motion: Motion = Motion(),
    /** How glass bars and buttons look when [style] is GLASS. */
    val glass: Glass = Glass(),
    val bars: Bars = Bars(),
    /**
     * Skins that are colour choices of one theme share a family (such as MiXplorer's Dracula Pink and
     * Dracula Purple) and show as one tile; [variant] names this one's colour.
     */
    val family: String? = null,
    val variant: String? = null,
) {
    fun palette(systemDark: Boolean): Palette =
        (if (systemDark) dark ?: light else light ?: dark) ?: Palette()

    fun isDark(systemDark: Boolean): Boolean = if (systemDark) dark != null else light == null
}

@Serializable
/** SOFT is neumorphic: cards and buttons in the background's own colour, raised by a light and a dark shadow. */
enum class SkinStyle { MATERIAL, EXPRESSIVE, GLASS, FLAT, SOFT }

/** Colours as "#RRGGBB" or "#AARRGGBB". */
@Serializable
data class Palette(
    val background: String = "#FFFBFE",
    val card: String = "#F3EDF7",
    val bar: String = "#F3EDF7",
    val text: String = "#1C1B1F",
    val textSecondary: String = "#49454F",
    val line: String = "#CAC4D0",
    val accent: String = "#6750A4",
    val onAccent: String = "#FFFFFF",
    val accent2: String = "#625B71",
    val accent3: String = "#7D5260",
    val folder: String = "#6750A4",
    val error: String = "#B3261E",
    /** Per-kind file icon colours. */
    val kindImage: String = "#2E7D32",
    val kindVideo: String = "#C62828",
    val kindAudio: String = "#6A1B9A",
    val kindDocument: String = "#1565C0",
    val kindArchive: String = "#EF6C00",
    val kindApp: String = "#00838F",
    val kindCode: String = "#4E342E",
    val kindOther: String = "#546E7A",
    /**
     * Colours for single parts of the screen. A part that isn't listed takes its colour from
     * the roles above, so a skin can set as few or as many as it likes.
     */
    val parts: Map<Part, String> = emptyMap(),
)

/** A part of the screen that can have a colour of its own, grouped the way the editor lists them. */
@Serializable
enum class Part(val label: String, val group: String) {
    BAR_TEXT("Title", "Title bar"),
    BAR_ICONS("Buttons", "Title bar"),
    SEARCH_TEXT("Search text", "Title bar"),
    TAB_BAR("Background", "Tabs"),
    TAB_TEXT("Tab names", "Tabs"),
    TAB_SELECTED("Open tab's name", "Tabs"),
    TAB_MARKER("Open tab's marker", "Tabs"),
    PATH_TEXT("Folders on the way", "Path"),
    PATH_CURRENT("Current folder", "Path"),
    FILE_NAME("Names", "File list"),
    FILE_DETAILS("Size and date", "File list"),
    SELECTED_ROW("Selected row", "File list"),
    DIVIDER("Lines between rows", "File list"),
    DIALOG("Dialog background", "Dialogs and menus"),
    MENU("Menu background", "Dialogs and menus"),
    SNACKBAR("Message strip", "Dialogs and menus"),
    SNACKBAR_TEXT("Message text", "Dialogs and menus"),
    BUTTON("Round button", "Buttons and progress"),
    BUTTON_CONTENT("Round button's label", "Buttons and progress"),
    PROGRESS("Progress bar", "Buttons and progress"),
    PROGRESS_TRACK("Progress track", "Buttons and progress"),
}

/** The title bar and the tabs under it. */
@Serializable
data class Bars(
    /** Fill the title bar with the accent colour. Glass skins keep their glass. */
    val accentTitle: Boolean = false,
    /** Titles and tab names in capitals. */
    val upperCase: Boolean = false,
    /** The search field as a pill instead of a box. */
    val searchPill: Boolean = false,
)

@Serializable
data class Shapes(
    /** Corner radius in dp. */
    val card: Int = 16,
    val thumbnail: Int = 8,
    val dialog: Int = 28,
    val button: Int = 20,
)

@Serializable
data class Surfaces(
    /** 0..1; below 1 the backdrop shows through cards. */
    val cardOpacity: Float = 1f,
    /** 0..1 opacity for top and bottom bars. */
    val barOpacity: Float = 1f,
    /** Blur radius in dp behind translucent surfaces (Android 12+). 0 = off. */
    val blur: Int = 0,
    /** Outline width in dp around cards. 0 = none. */
    val outline: Float = 0f,
    /** 0..1 amount of accent mixed into cards and bars. */
    val tonalTint: Float = 0f,
)

@Serializable
data class Backdrop(
    val kind: BackdropKind = BackdropKind.NONE,
    /** Gradient stops, top to bottom, when kind is GRADIENT. */
    val colors: List<String> = emptyList(),
    /** content:// or file path of a photo, when kind is PHOTO. */
    val image: String = "",
    /** 0..1 fade toward the background colour. */
    val dim: Float = 0f,
    /** Blur radius in dp of the photo (Android 12+). */
    val blur: Int = 0,
    /** A drawing laid over the backdrop, in the skin's own colours. */
    val scene: Scene = Scene.NONE,
    /** Gradient stops for the skin's light colours; empty means [colors] serve both. */
    val lightColors: List<String> = emptyList(),
) {
    /** The gradient stops to draw under light or dark colours. */
    fun stops(dark: Boolean): List<String> = if (!dark && lightColors.size >= 2) lightColors else colors
}

@Serializable
enum class BackdropKind { NONE, GRADIENT, PHOTO }

/** Drawings a skin can put behind the files. All are drawn by the app in the skin's colours. */
@Serializable
enum class Scene(val label: String) {
    NONE("None"),
    GRID("Drafting grid"),
    DOTS("Dot matrix"),
    STARS("Night sky"),
    SUNSET("Sunset road"),
    PETALS("Petals"),
    SNOW("Snow"),
}

@Serializable
data class Typography(
    val titleFont: FontChoice = FontChoice.SYSTEM,
    val bodyFont: FontChoice = FontChoice.SYSTEM,
    /** Multiplier on all text sizes. */
    val scale: Float = 1f,
)

/** A font a skin can ask for: the phone's own, or one of the fonts that ship with the app. */
@Serializable
enum class FontChoice(val label: String, val note: String) {
    SYSTEM("System", "Your phone's own font"),
    SANS("Sans", "The phone's plain sans-serif"),
    SERIF("Serif", "The phone's serif"),
    MONO("Mono", "Fixed-width, like a terminal"),
    GOOGLE_SANS("Google Sans", "Round and friendly"),
    INTER("Inter", "Neutral and crisp"),
    MANROPE("Manrope", "Modern and neat"),
    NUNITO_SANS("Nunito Sans", "Soft and rounded"),
    POPPINS("Poppins", "Round, bold and geometric"),
    JOST("Jost", "Geometric and elegant"),
    LEXEND("Lexend", "Wide and easy to read"),
    ATKINSON("Atkinson Hyperlegible", "Very clear letters, good for low vision"),
    LORA("Lora", "A calm, brushed serif"),
    LITERATA("Literata", "A serif made for reading on screens"),
    NEWSREADER("Newsreader", "A newspaper serif"),
    VOLLKORN("Vollkorn", "A sturdy, bookish serif"),
}

@Serializable
data class Layout(
    /** Row height in dp for list view. */
    val rowHeight: Int = 64,
    val iconStyle: IconStyle = IconStyle.TONAL,
    val dividers: Boolean = false,
    /** Draw each list row on its own card. */
    val rowCards: Boolean = false,
    /**
     * Draw plain rows as one joined list: each row on its own surface, big corners on the outside of
     * the list and small ones between rows. Not used with [rowCards], [dividers] or sharp corners.
     */
    val rowJoined: Boolean = true,
    /** Which drawing of each file icon to use. */
    val iconSet: IconSet = IconSet.FILLED,
    /**
     * With [IconSet.CUSTOM]: the person's imported pack this skin uses, and another for dark mode.
     * Null means whichever pack was chosen last.
     */
    val iconPack: String? = null,
    val iconPackDark: String? = null,
    /** The outline of the badge behind each file icon. */
    val iconShape: IconShape = IconShape.SKIN,
    /** How a selected row is marked. */
    val selected: SelectedRow = SelectedRow.WASH,
    /** Multiplier on the size of file icons. */
    val iconScale: Float = 1f,
    /** Multiplier on how strongly a tonal badge is coloured. */
    val badgeStrength: Float = 1f,
    /** Every kind of file in the accent colour instead of a colour per kind. */
    val oneKindColor: Boolean = false,
    /** File and folder names in bold. */
    val boldNames: Boolean = false,
    /** Folders drawn as a larger symbol with no badge behind them, like a desktop. */
    val bareFolders: Boolean = false,
    /** Files drawn as a larger type symbol with no badge. Photos and videos keep their thumbnails. */
    val bareFiles: Boolean = false,
    /** How bars that fill up are drawn. Null: as [progressBars] works out. */
    val progress: ProgressBars? = null,
)

/** A bar that fills up: storage in use, a copy under way. */
@Serializable
enum class ProgressBars(val label: String) {
    SOLID("Solid"),
    /** Small separate blocks, like a battery meter. */
    BLOCKS("Blocks"),
    WAVY("Wavy"),
}

/** How this skin's bars are drawn. A copy of a skin made before there was a choice is known by its icon pack. */
val Skin.progressBars: ProgressBars
    get() = layout.progress ?: when {
        layout.iconPack != null && MixThemes.all.any { it.layout.progress != null && it.layout.iconPack == layout.iconPack } ->
            MixThemes.all.first { it.layout.progress != null && it.layout.iconPack == layout.iconPack }.layout.progress!!
        style == SkinStyle.EXPRESSIVE -> ProgressBars.WAVY
        else -> ProgressBars.SOLID
    }

@Serializable
enum class SelectedRow(val label: String) {
    /** A light wash of the accent. */
    WASH("Wash"),
    /** Filled with the accent. */
    SOLID("Filled"),
    /** A ring in the accent. */
    OUTLINE("Outline"),
    /** A bar in the accent down the leading edge. */
    BAR("Edge bar"),
}

/** The badge behind a file icon. */
@Serializable
enum class IconStyle(val label: String) {
    /** A soft wash of the icon's colour. */
    TONAL("Tonal"),
    /** The icon's colour, solid, with the icon cut out in white or black. */
    FILLED("Solid"),
    /** No badge: just the icon, larger. */
    PLAIN("None"),
    /** A thin ring in the icon's colour. */
    OUTLINED("Ring"),
    /** The icon's colour fading from light to deep. */
    GRADIENT("Gradient"),
}

/**
 * The five drawings of the Material icons, then six full-colour icon packs ([pack]): pictures of every
 * folder, file type and button, rendered from open icon sets (see assets/iconpacks/CREDITS.md). The packs
 * ignore the badge. The enum names MAC, WINDOWS and UBUNTU are kept so saved skins still load.
 */
@Serializable
enum class IconSet(val label: String, val pack: String? = null) {
    FILLED("Filled"),
    OUTLINED("Outlined"),
    ROUNDED("Rounded"),
    SHARP("Sharp"),
    TWO_TONE("Two-tone"),
    MAC("Big Sur", "bigsur"),
    WINDOWS("Eleven", "eleven"),
    UBUNTU("Yaru", "yaru"),
    PAPIRUS("Papirus", "papirus"),
    MATERIAL_COLOR("Material colour", "material"),
    ELEVEN_FLAT("Eleven flat", "elevenflat"),
    /** Windows 11's own icons. Only in builds made with tools/iconpacks/windows11.py; never shipped. */
    WINDOWS_11("Windows 11", "windows"),
    /** The person's own imported pack, whichever one they chose last. */
    CUSTOM("Your pack", "custom"),
    ;

    /** True for the full-colour packs, which draw pictures rather than a symbol on a badge. */
    val drawn: Boolean get() = pack != null
}

@Serializable
enum class IconShape(val label: String) {
    /** The skin's own thumbnail corners. */
    SKIN("Skin's corners"),
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    HEXAGON("Hexagon"),
    SCALLOP("Scallop"),
    DIAMOND("Diamond"),
    SHIELD("Shield"),
}

/** How the skin moves. */
@Serializable
data class Motion(
    val style: MotionStyle = MotionStyle.SMOOTH,
    /** Multiplier on how quickly things move: 1 = normal, 2 = twice as quick. */
    val speed: Float = 1f,
)

/** NONE: nothing moves. SMOOTH: glides with no bounce. SPRINGY: lands a little past and settles. */
@Serializable
enum class MotionStyle { NONE, SMOOTH, SPRINGY }

/**
 * The glass of a GLASS skin (Android 13+). The four built-in looks ([Soft], [Frosted], [Crystal], [Liquid])
 * are the looks of Lede's glass settings.
 */
@Serializable
data class Glass(
    /** Blur radius in dp of what is behind the glass. */
    val blur: Float = 14f,
    /** 0..1 of white (black in dark mode) laid over the glass. */
    val frost: Float = 0.27f,
    /** 0..1 of the skin's accent laid over the glass. */
    val tint: Float = 0f,
    /** Colour strength of what is behind: 1 = unchanged. */
    val saturation: Float = 1.5f,
    /** 0..1 fine frosted noise. */
    val grain: Float = 0f,
    /** 0..1 sheen down from the top edge. */
    val shine: Float = 0.08f,
    /** 0..1 brightness of the edge; 0 = no edge. */
    val rim: Float = 0.85f,
    /** Bend what is behind at the edges, like thick glass. */
    val refraction: Boolean = true,
    /** The selected tab's pill slides between tabs. */
    val slidingTabs: Boolean = true,
) {
    companion object {
        /** Nearly solid, a gentle blur. */
        val Soft = Glass(blur = 10f, frost = 0.55f, tint = 0.06f, saturation = 1.2f, grain = 0.02f, shine = 0.05f, rim = 0.7f, refraction = false)
        /** Milky and grainy; what is behind turns to colour. */
        val Frosted = Glass(blur = 30f, frost = 0.40f, tint = 0.06f, saturation = 1.4f, grain = 0.14f, shine = 0.10f, rim = 0.85f, refraction = false)
        /** Clear, with a bright rim and shine. */
        val Crystal = Glass(blur = 3f, frost = 0.10f, tint = 0f, saturation = 1.3f, grain = 0f, shine = 0.32f, rim = 1f, refraction = true)
        /** Clear glass that bends light at its edges. */
        val Liquid = Glass(blur = 6f, frost = 0.16f, tint = 0f, saturation = 1.6f, grain = 0f, shine = 0.14f, rim = 0.9f, refraction = true)
    }
}

object SkinJson {
    val format: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encode(skin: Skin): String = format.encodeToString(Skin.serializer(), skin)

    /** Parses and validates; throws [IllegalArgumentException] with a readable reason. */
    fun decode(text: String): Skin {
        val skin = try {
            format.decodeFromString(Skin.serializer(), text)
        } catch (e: Exception) {
            throw IllegalArgumentException("This isn't a valid skin file: ${e.message?.lineSequence()?.firstOrNull()}")
        }
        require(skin.id.isNotBlank() && skin.name.isNotBlank()) { "A skin needs an id and a name" }
        require(skin.light != null || skin.dark != null) { "A skin needs light or dark colours" }
        listOfNotNull(skin.light, skin.dark).forEach { p ->
            allColors(p).forEach { (key, value) ->
                requireNotNull(Colors.parse(value)) { "\"$value\" for $key isn't a colour like #RRGGBB" }
            }
            p.parts.forEach { (part, value) ->
                requireNotNull(Colors.parse(value)) { "\"$value\" for ${part.name} isn't a colour like #RRGGBB" }
            }
        }
        (skin.backdrop.colors + skin.backdrop.lightColors).forEach { requireNotNull(Colors.parse(it)) { "\"$it\" isn't a colour like #RRGGBB" } }
        return skin
    }

    private fun allColors(p: Palette): List<Pair<String, String>> = listOf(
        "background" to p.background, "card" to p.card, "bar" to p.bar, "text" to p.text,
        "textSecondary" to p.textSecondary, "line" to p.line, "accent" to p.accent,
        "onAccent" to p.onAccent, "accent2" to p.accent2, "accent3" to p.accent3,
        "folder" to p.folder, "error" to p.error, "kindImage" to p.kindImage,
        "kindVideo" to p.kindVideo, "kindAudio" to p.kindAudio, "kindDocument" to p.kindDocument,
        "kindArchive" to p.kindArchive, "kindApp" to p.kindApp, "kindCode" to p.kindCode,
        "kindOther" to p.kindOther,
    )
}
