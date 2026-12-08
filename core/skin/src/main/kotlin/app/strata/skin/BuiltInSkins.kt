package app.strata.skin

/** The skins that ship with the app. All are original designs. */
object BuiltInSkins {
    private val lightBase = Palette()
    private val darkBase = Palette(
        background = "#141218", card = "#211F26", bar = "#211F26", text = "#E6E0E9",
        textSecondary = "#CAC4D0", line = "#49454F", accent = "#D0BCFF", onAccent = "#381E72",
        accent2 = "#CCC2DC", accent3 = "#EFB8C8", folder = "#D0BCFF", error = "#F2B8B5",
        kindImage = "#81C784", kindVideo = "#EF9A9A", kindAudio = "#CE93D8", kindDocument = "#90CAF9",
        kindArchive = "#FFCC80", kindApp = "#80DEEA", kindCode = "#BCAAA4", kindOther = "#B0BEC5",
    )

    val dynamic = Skin(
        id = "dynamic", name = "Dynamic", author = "Strata",
        description = "Colours from your wallpaper, standard Material 3",
        light = lightBase, dark = darkBase, dynamicColor = true,
    )

    val expressive = Skin(
        id = "expressive", name = "Expressive", author = "Strata",
        description = "Bolder colour, very round cards and springy motion",
        style = SkinStyle.EXPRESSIVE,
        light = lightBase.copy(
            background = "#FFF7FA", card = "#FFE4EE", bar = "#FFD9E6", accent = "#B0206B", onAccent = "#FFFFFF",
            accent2 = "#5B4FC4", accent3 = "#00695C", folder = "#B0206B", line = "#E6BFCF",
        ),
        dark = darkBase.copy(
            background = "#1A1115", card = "#2E1B24", bar = "#3A2130", accent = "#FFB0CF", onAccent = "#5E0F38",
            accent2 = "#C5BFFF", accent3 = "#7FD8C8", folder = "#FFB0CF", line = "#5A3F4B",
        ),
        dynamicColor = false,
        shape = Shapes(card = 28, thumbnail = 16, dialog = 36, button = 28),
        surface = Surfaces(tonalTint = 0.06f),
        type = Typography(titleFont = FontChoice.GOOGLE_SANS, bodyFont = FontChoice.GOOGLE_SANS, scale = 1.04f),
        layout = Layout(rowHeight = 72, iconStyle = IconStyle.FILLED, rowCards = true, iconSet = IconSet.ROUNDED, iconShape = IconShape.SCALLOP),
        motion = Motion(MotionStyle.SPRINGY),
    )

    val frost = Skin(
        id = "frost", name = "Frost", author = "Strata",
        description = "Frosted glass cards and bars over a soft glow",
        style = SkinStyle.GLASS,
        light = lightBase.copy(
            background = "#EAF2FF", card = "#FFFFFF", bar = "#FFFFFF", text = "#0E1B2E", textSecondary = "#3D4C63",
            line = "#B9C8E0", accent = "#2456D6", onAccent = "#FFFFFF", accent2 = "#7A3FD0", accent3 = "#0B8A8A",
            folder = "#2456D6",
        ),
        dark = darkBase.copy(
            background = "#0A1020", card = "#1B2540", bar = "#141C33", text = "#F0F4FF", textSecondary = "#C3CCE2",
            line = "#3A4666", accent = "#8FB4FF", onAccent = "#0A2260", accent2 = "#C9A6FF", accent3 = "#7FE3E0",
            folder = "#8FB4FF",
        ),
        shape = Shapes(card = 24, thumbnail = 12, dialog = 32, button = 24),
        surface = Surfaces(cardOpacity = 0.55f, barOpacity = 0.6f, blur = 24, outline = 1f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#3B6CF6", "#8A4DE8", "#12B5B0"), dim = 0.35f),
        type = Typography(titleFont = FontChoice.MANROPE, bodyFont = FontChoice.MANROPE),
        layout = Layout(rowCards = true, iconSet = IconSet.ROUNDED, iconShape = IconShape.SQUIRCLE),
        glass = Glass.Frosted,
    )

    val crystal = Skin(
        id = "crystal", name = "Crystal", author = "Strata",
        description = "Clear glass with a bright rim and shine over a sunset",
        style = SkinStyle.GLASS,
        light = lightBase.copy(
            background = "#FFF3EC", card = "#FFFFFF", bar = "#FFFFFF", text = "#2A1410", textSecondary = "#5E413A",
            line = "#E8C4B8", accent = "#C2410C", onAccent = "#FFFFFF", accent2 = "#9D2C6B", accent3 = "#1D6FA3",
            folder = "#C2410C",
        ),
        dark = darkBase.copy(
            background = "#170C12", card = "#2C1822", bar = "#211019", text = "#FFF1EC", textSecondary = "#E0C3BC",
            line = "#5C3A44", accent = "#FFB088", onAccent = "#4A1800", accent2 = "#FF9CCB", accent3 = "#8CCBFF",
            folder = "#FFB088",
        ),
        shape = Shapes(card = 26, thumbnail = 14, dialog = 34, button = 28),
        surface = Surfaces(cardOpacity = 0.5f, barOpacity = 0.55f, blur = 3, outline = 1f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#FF8A3D", "#E0457B", "#5B3FD6"), dim = 0.4f),
        type = Typography(titleFont = FontChoice.JOST, bodyFont = FontChoice.JOST, scale = 1.04f),
        layout = Layout(rowCards = true, iconStyle = IconStyle.OUTLINED, iconSet = IconSet.OUTLINED, iconShape = IconShape.CIRCLE),
        motion = Motion(MotionStyle.SPRINGY),
        glass = Glass.Crystal,
    )

    val liquid = Skin(
        id = "liquid", name = "Liquid", author = "Strata",
        description = "Clear glass that bends what is behind it, over deep sea colours",
        style = SkinStyle.GLASS,
        light = lightBase.copy(
            background = "#E6FAF6", card = "#FFFFFF", bar = "#FFFFFF", text = "#062521", textSecondary = "#2F504B",
            line = "#A9D9D0", accent = "#00796B", onAccent = "#FFFFFF", accent2 = "#1565C0", accent3 = "#7B3FB5",
            folder = "#00796B",
        ),
        dark = darkBase.copy(
            background = "#04141A", card = "#0E2A33", bar = "#0A2029", text = "#EAFBFF", textSecondary = "#B5D3DA",
            line = "#27505C", accent = "#5EEAD4", onAccent = "#00352E", accent2 = "#7CB8FF", accent3 = "#D3A4FF",
            folder = "#5EEAD4",
        ),
        shape = Shapes(card = 28, thumbnail = 14, dialog = 36, button = 28),
        surface = Surfaces(cardOpacity = 0.5f, barOpacity = 0.55f, blur = 6, outline = 1f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#00C2A8", "#1273DE", "#5B2FC9"), dim = 0.4f),
        type = Typography(titleFont = FontChoice.NUNITO_SANS, bodyFont = FontChoice.NUNITO_SANS),
        layout = Layout(rowCards = true, iconStyle = IconStyle.GRADIENT, iconSet = IconSet.ROUNDED, iconShape = IconShape.SQUIRCLE),
        motion = Motion(MotionStyle.SPRINGY),
        glass = Glass.Liquid,
    )

    val midnight = Skin(
        id = "midnight", name = "Midnight", author = "Strata",
        description = "Pure black for OLED screens with one bright accent",
        dark = darkBase.copy(
            background = "#000000", card = "#0D0D0D", bar = "#000000", text = "#F2F2F2", textSecondary = "#A8A8A8",
            line = "#262626", accent = "#4DD0FF", onAccent = "#00293A", accent2 = "#9AA7FF", accent3 = "#7CF2B4",
            folder = "#4DD0FF",
        ),
        surface = Surfaces(outline = 1f),
        type = Typography(titleFont = FontChoice.INTER, bodyFont = FontChoice.INTER),
        layout = Layout(dividers = true, iconStyle = IconStyle.OUTLINED, iconSet = IconSet.OUTLINED, iconShape = IconShape.CIRCLE),
    )

    val paper = Skin(
        id = "paper", name = "Paper", author = "Strata",
        description = "Warm off-white with serif titles and flat cards",
        style = SkinStyle.FLAT,
        light = lightBase.copy(
            background = "#F7F1E5", card = "#FFFAF0", bar = "#F0E8D8", text = "#2B2620", textSecondary = "#5F574B",
            line = "#D8CDB8", accent = "#9A4A1C", onAccent = "#FFFFFF", accent2 = "#4F6B3A", accent3 = "#2F5D7C",
            folder = "#B57B2E",
        ),
        dark = darkBase.copy(
            background = "#1E1B16", card = "#28241D", bar = "#231F19", text = "#EDE5D6", textSecondary = "#B9AF9C",
            line = "#40392E", accent = "#E8A06B", onAccent = "#3A1A04", accent2 = "#A9C48F", accent3 = "#8FB8D6",
            folder = "#E0B36A",
        ),
        shape = Shapes(card = 6, thumbnail = 4, dialog = 10, button = 6),
        surface = Surfaces(outline = 1f),
        type = Typography(titleFont = FontChoice.NEWSREADER, bodyFont = FontChoice.LITERATA),
        layout = Layout(iconStyle = IconStyle.PLAIN, dividers = true),
    )

    /** Catppuccin palette (Latte and Mocha), MIT licence, https://catppuccin.com */
    val pastel = Skin(
        id = "pastel", name = "Pastel", author = "Strata (Catppuccin palette, MIT)",
        description = "Soft pastels: Latte in light mode, Mocha in dark",
        light = lightBase.copy(
            background = "#EFF1F5", card = "#E6E9EF", bar = "#DCE0E8", text = "#4C4F69", textSecondary = "#5C5F77",
            line = "#BCC0CC", accent = "#8839EF", onAccent = "#FFFFFF", accent2 = "#1E66F5", accent3 = "#D20F39",
            folder = "#8839EF", error = "#C00D34",
        ),
        dark = darkBase.copy(
            background = "#1E1E2E", card = "#313244", bar = "#181825", text = "#CDD6F4", textSecondary = "#BAC2DE",
            line = "#45475A", accent = "#CBA6F7", onAccent = "#1E1E2E", accent2 = "#89B4FA", accent3 = "#F5C2E7",
            folder = "#CBA6F7", error = "#F38BA8",
        ),
        shape = Shapes(card = 18),
        type = Typography(titleFont = FontChoice.LEXEND, bodyFont = FontChoice.NUNITO_SANS),
        layout = Layout(iconSet = IconSet.TWO_TONE, iconShape = IconShape.CIRCLE),
        motion = Motion(MotionStyle.SPRINGY),
    )

    /** Nord palette, MIT licence, https://www.nordtheme.com */
    val arctic = Skin(
        id = "arctic", name = "Arctic", author = "Strata (Nord palette, MIT)",
        description = "Cool blue-greys with a frost-blue accent",
        light = lightBase.copy(
            background = "#ECEFF4", card = "#E5E9F0", bar = "#D8DEE9", text = "#2E3440", textSecondary = "#434C5E",
            line = "#C2CAD8", accent = "#3F6A94", onAccent = "#FFFFFF", accent2 = "#5E81AC", accent3 = "#8F5A85",
            folder = "#3F6A94", error = "#A8323D",
        ),
        dark = darkBase.copy(
            background = "#2E3440", card = "#3B4252", bar = "#292E39", text = "#ECEFF4", textSecondary = "#D8DEE9",
            line = "#4C566A", accent = "#88C0D0", onAccent = "#2E3440", accent2 = "#81A1C1", accent3 = "#B48EAD",
            folder = "#88C0D0", error = "#E5A0A6",
        ),
        shape = Shapes(card = 10, thumbnail = 6, dialog = 16, button = 10),
        type = Typography(titleFont = FontChoice.INTER, bodyFont = FontChoice.INTER),
    )

    val neon = Skin(
        id = "neon", name = "Neon", author = "Strata",
        description = "Dark violet with pink and cyan glass cards",
        style = SkinStyle.GLASS,
        dark = darkBase.copy(
            background = "#120822", card = "#2A1548", bar = "#1A0C33", text = "#FBEFFF", textSecondary = "#D3BCEB",
            line = "#5A2F8C", accent = "#FF5CC8", onAccent = "#3D0030", accent2 = "#36E6F0", accent3 = "#FFD45C",
            folder = "#36E6F0",
        ),
        shape = Shapes(card = 14, thumbnail = 8, dialog = 20, button = 14),
        surface = Surfaces(cardOpacity = 0.6f, barOpacity = 0.7f, blur = 18, outline = 1.5f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#2B0A5C", "#8A1470", "#FF6A3D"), dim = 0.45f),
        type = Typography(titleFont = FontChoice.POPPINS, bodyFont = FontChoice.MANROPE),
        layout = Layout(rowCards = true, iconStyle = IconStyle.GRADIENT, iconSet = IconSet.SHARP, iconShape = IconShape.HEXAGON),
        motion = Motion(MotionStyle.SPRINGY),
        glass = Glass.Soft,
    )

    val terminal = Skin(
        id = "terminal", name = "Terminal", author = "Strata",
        description = "Green on black in monospace with square corners",
        style = SkinStyle.FLAT,
        dark = darkBase.copy(
            background = "#050805", card = "#0B110B", bar = "#050805", text = "#B6F5B0", textSecondary = "#7DBE78",
            line = "#1F3A1F", accent = "#39FF6A", onAccent = "#002A0C", accent2 = "#F5E663", accent3 = "#63D3F5",
            folder = "#F5E663", error = "#FF7B72",
            kindImage = "#7DE3A0", kindVideo = "#FF9E9E", kindAudio = "#D7A6FF", kindDocument = "#8FC8FF",
            kindArchive = "#FFC777", kindApp = "#7FE9F0", kindCode = "#39FF6A", kindOther = "#9DB59B",
        ),
        shape = Shapes(card = 0, thumbnail = 0, dialog = 2, button = 2),
        surface = Surfaces(outline = 1f),
        type = Typography(titleFont = FontChoice.MONO, bodyFont = FontChoice.MONO, scale = 0.96f),
        layout = Layout(rowHeight = 52, iconStyle = IconStyle.PLAIN, dividers = true, iconSet = IconSet.SHARP),
        motion = Motion(MotionStyle.SMOOTH, speed = 1.6f),
    )

    val classic = Skin(
        id = "classic", name = "Classic", author = "Strata",
        description = "Dense rows, flat coloured bars and small icons",
        style = SkinStyle.FLAT,
        light = lightBase.copy(
            background = "#FAFAFA", card = "#FFFFFF", bar = "#1565C0", text = "#212121", textSecondary = "#5F6368",
            line = "#E0E0E0", accent = "#1565C0", onAccent = "#FFFFFF", accent2 = "#00796B", accent3 = "#AD1457",
            folder = "#F2A72B",
        ),
        dark = darkBase.copy(
            background = "#121212", card = "#1C1C1C", bar = "#0D2C4F", text = "#EDEDED", textSecondary = "#B0B0B0",
            line = "#2E2E2E", accent = "#82B7F5", onAccent = "#0A2A4D", accent2 = "#80CBC4", accent3 = "#F48FB1",
            folder = "#F5C063",
        ),
        shape = Shapes(card = 4, thumbnail = 2, dialog = 6, button = 4),
        layout = Layout(rowHeight = 48, iconStyle = IconStyle.PLAIN, dividers = true),
        motion = Motion(MotionStyle.SMOOTH, speed = 1.3f),
    )

    val highContrast = Skin(
        id = "high-contrast", name = "High contrast", author = "Strata",
        description = "Maximum readability: strong text and clear outlines",
        style = SkinStyle.FLAT,
        light = lightBase.copy(
            background = "#FFFFFF", card = "#FFFFFF", bar = "#FFFFFF", text = "#000000", textSecondary = "#1F1F1F",
            line = "#000000", accent = "#0033A0", onAccent = "#FFFFFF", accent2 = "#5B0080", accent3 = "#7A0019",
            folder = "#0033A0", error = "#8C0000",
            kindImage = "#0B4F10", kindVideo = "#7A0000", kindAudio = "#4A0072", kindDocument = "#00337A",
            kindArchive = "#6B3A00", kindApp = "#004D54", kindCode = "#3E2723", kindOther = "#263238",
        ),
        dark = darkBase.copy(
            background = "#000000", card = "#000000", bar = "#000000", text = "#FFFFFF", textSecondary = "#EDEDED",
            line = "#FFFFFF", accent = "#FFE14D", onAccent = "#000000", accent2 = "#7CE8FF", accent3 = "#FFA6E6",
            folder = "#FFE14D", error = "#FFB3B3",
            kindImage = "#A5F2A9", kindVideo = "#FFB3B3", kindAudio = "#E6B8FF", kindDocument = "#B3D9FF",
            kindArchive = "#FFD699", kindApp = "#A6F2F7", kindCode = "#E0CFC9", kindOther = "#D5DEE2",
        ),
        shape = Shapes(card = 8, thumbnail = 4, dialog = 8, button = 8),
        surface = Surfaces(outline = 2f),
        type = Typography(titleFont = FontChoice.ATKINSON, bodyFont = FontChoice.ATKINSON, scale = 1.08f),
        layout = Layout(rowHeight = 68, iconStyle = IconStyle.PLAIN, dividers = true),
    )

    val all: List<Skin> = listOf(
        dynamic, expressive, frost, crystal, liquid, midnight, paper, pastel, arctic, neon, terminal, classic, highContrast,
    )

    fun byId(id: String): Skin? = all.firstOrNull { it.id == id }
}
