package app.strata.skin

/**
 * The skins that ship with the app. All are original designs. Each sets its own colours for the kinds of
 * file, chosen to sit with its palette (soft with soft, vivid with vivid), as Refile's themes do.
 */
object BuiltInSkins {
    private val lightBase = Palette()
    private val darkBase = Palette(
        background = "#141218", card = "#211F26", bar = "#211F26", text = "#E6E0E9",
        textSecondary = "#CAC4D0", line = "#49454F", accent = "#D0BCFF", onAccent = "#381E72",
        accent2 = "#CCC2DC", accent3 = "#EFB8C8", folder = "#D0BCFF", error = "#F2B8B5",
        kindImage = "#81C784", kindVideo = "#EF9A9A", kindAudio = "#CE93D8", kindDocument = "#90CAF9",
        kindArchive = "#FFCC80", kindApp = "#80DEEA", kindCode = "#BCAAA4", kindOther = "#B0BEC5",
    )

    /** The standard dark colours, for skins made from outside sources. */
    val darkDefaults: Palette get() = darkBase

    val dynamic = Skin(
        id = "dynamic", name = "Dynamic", author = "Strata",
        description = "Colours from your wallpaper, standard Material 3",
        light = lightBase, dark = darkBase, dynamicColor = true,
    )

    /**
     * Calm and solid: no backdrop picture or gradient, soft cards a shade off the background, warm
     * yellow folders and a clear blue accent. Made after the quiet look of file managers like Refile.
     */
    val slate = Skin(
        id = "slate", name = "Slate", author = "Strata",
        description = "Solid and calm: soft cards, yellow folders, no gradient",
        light = lightBase.copy(
            background = "#F5F6F8", card = "#FFFFFF", bar = "#F5F6F8", text = "#15181C", textSecondary = "#5B626C",
            line = "#E1E4E9", accent = "#2862D6", onAccent = "#FFFFFF", accent2 = "#7A55D6", accent3 = "#0F8C7E",
            folder = "#F2B53A",
            // Saturated, so the white symbol on each type's tile reads clearly.
            kindImage = "#2FAE66", kindVideo = "#E8554D", kindAudio = "#9B63E6", kindDocument = "#3B86F2",
            kindArchive = "#E8982E", kindApp = "#12A9B8", kindCode = "#7D6E63", kindOther = "#6F7E8E",
        ),
        dark = darkBase.copy(
            background = "#111316", card = "#1B1E23", bar = "#111316", text = "#ECEEF1", textSecondary = "#A2A8B2",
            line = "#2A2E35", accent = "#7AB4FF", onAccent = "#00214A", accent2 = "#C1A8FF", accent3 = "#6FD8C8",
            folder = "#F5C04A",
            // Saturated, so the white symbol on each type's tile reads clearly.
            kindImage = "#2FAE66", kindVideo = "#E8554D", kindAudio = "#9B63E6", kindDocument = "#3B86F2",
            kindArchive = "#E8982E", kindApp = "#12A9B8", kindCode = "#7D6E63", kindOther = "#6F7E8E",
        ),
        shape = Shapes(card = 22, thumbnail = 12, dialog = 28, button = 22),
        type = Typography(titleFont = FontChoice.GOOGLE_SANS, bodyFont = FontChoice.GOOGLE_SANS),
        // Files as solid, softly rounded tiles in their type's colour with a white symbol; folders stay folders.
        layout = Layout(
            rowHeight = 64, iconStyle = IconStyle.FILLED, iconSet = IconSet.ROUNDED, iconShape = IconShape.SQUIRCLE,
            bareFolders = true, rowJoined = true,
        ),
    )

    val expressive = Skin(
        id = "expressive", name = "Expressive", author = "Strata",
        description = "Bolder colour, very round cards and springy motion",
        style = SkinStyle.EXPRESSIVE,
        light = lightBase.copy(
            background = "#FFF7FA", card = "#FFE4EE", bar = "#FFD9E6", accent = "#B0206B", onAccent = "#FFFFFF",
            accent2 = "#5B4FC4", accent3 = "#00695C", folder = "#B0206B", line = "#E6BFCF",
            kindImage = "#00875A", kindVideo = "#D6006F", kindAudio = "#7B2CBF", kindDocument = "#2B44FF", kindApp = "#2D7A00", kindArchive = "#A34B00", kindCode = "#5B4FC4",
        ),
        dark = darkBase.copy(
            background = "#1A1115", card = "#2E1B24", bar = "#3A2130", accent = "#FFB0CF", onAccent = "#5E0F38",
            accent2 = "#C5BFFF", accent3 = "#7FD8C8", folder = "#FFB0CF", line = "#5A3F4B",
            kindImage = "#3DDC97", kindVideo = "#FF6FB5", kindAudio = "#C77DFF", kindDocument = "#8FA0FF", kindApp = "#8EE04A", kindArchive = "#FFA94D", kindCode = "#C5BFFF",
        ),
        dynamicColor = false,
        shape = Shapes(card = 28, thumbnail = 16, dialog = 36, button = 28),
        surface = Surfaces(tonalTint = 0.06f),
        type = Typography(titleFont = FontChoice.GOOGLE_SANS, bodyFont = FontChoice.GOOGLE_SANS, scale = 1.04f),
        layout = Layout(rowHeight = 72, iconStyle = IconStyle.FILLED, rowCards = true, iconSet = IconSet.ROUNDED, iconShape = IconShape.SCALLOP),
        motion = Motion(MotionStyle.SPRINGY),
    )

    /**
     * Neumorphic: everything is the background's own soft grey, and cards, rows and buttons stand out of
     * it by light from the top left and shade to the bottom right, like shapes pressed out of clay.
     */
    val clay = Skin(
        id = "clay", name = "Clay", author = "Strata",
        description = "Soft raised cards and buttons, pressed out of the background",
        style = SkinStyle.SOFT,
        light = lightBase.copy(
            background = "#E3E8EF", card = "#E3E8EF", bar = "#E3E8EF", text = "#262D3A", textSecondary = "#545D6E",
            line = "#CBD3DE", accent = "#5468E8", onAccent = "#FFFFFF", accent2 = "#9157D9", accent3 = "#16967F",
            folder = "#EDAE45",
            kindImage = "#2FAE66", kindVideo = "#E8554D", kindAudio = "#9B63E6", kindDocument = "#3B86F2",
            kindArchive = "#E8982E", kindApp = "#12A9B8", kindCode = "#7D6E63", kindOther = "#6F7E8E",
        ),
        dark = darkBase.copy(
            background = "#2A2E35", card = "#2A2E35", bar = "#2A2E35", text = "#E6E9EF", textSecondary = "#A3AAB7",
            line = "#3A3F48", accent = "#8C9AFF", onAccent = "#121A5C", accent2 = "#C6A3FF", accent3 = "#6FD3C0",
            folder = "#F2BA55",
            kindImage = "#2FAE66", kindVideo = "#E8554D", kindAudio = "#9B63E6", kindDocument = "#3B86F2",
            kindArchive = "#E8982E", kindApp = "#12A9B8", kindCode = "#7D6E63", kindOther = "#6F7E8E",
        ),
        shape = Shapes(card = 22, thumbnail = 14, dialog = 28, button = 24),
        type = Typography(titleFont = FontChoice.GOOGLE_SANS, bodyFont = FontChoice.GOOGLE_SANS),
        layout = Layout(
            rowHeight = 68, rowCards = true, iconStyle = IconStyle.FILLED, iconSet = IconSet.ROUNDED, iconShape = IconShape.SQUIRCLE,
            bareFolders = true,
        ),
    )

    val frost = Skin(
        id = "frost", name = "Frost", author = "Strata",
        description = "Frosted glass cards and bars over a soft glow",
        style = SkinStyle.GLASS,
        light = lightBase.copy(
            background = "#EAF2FF", card = "#FFFFFF", bar = "#FFFFFF", text = "#0E1B2E", textSecondary = "#3D4C63",
            line = "#B9C8E0", accent = "#2456D6", onAccent = "#FFFFFF", accent2 = "#7A3FD0", accent3 = "#0B8A8A",
            folder = "#2456D6",
            kindImage = "#2E7D1F", kindVideo = "#C0392B", kindAudio = "#7B3FB8", kindDocument = "#0B6BCB", kindApp = "#00796B", kindArchive = "#9A6200", kindCode = "#3F51B5",
        ),
        dark = darkBase.copy(
            background = "#0A1020", card = "#1B2540", bar = "#141C33", text = "#F0F4FF", textSecondary = "#C3CCE2",
            line = "#3A4666", accent = "#8FB4FF", onAccent = "#0A2260", accent2 = "#C9A6FF", accent3 = "#7FE3E0",
            folder = "#8FB4FF",
            kindImage = "#9BE07A", kindVideo = "#FF9C8A", kindAudio = "#D1A8FF", kindDocument = "#7FB4FF", kindApp = "#6FE0C8", kindArchive = "#F2C46B", kindCode = "#A9B6FF",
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
            kindImage = "#C2410C", kindVideo = "#D61F69", kindAudio = "#7C3AED", kindDocument = "#0369A1", kindApp = "#15803D", kindArchive = "#A16207", kindCode = "#0F766E",
        ),
        dark = darkBase.copy(
            background = "#170C12", card = "#2C1822", bar = "#211019", text = "#FFF1EC", textSecondary = "#E0C3BC",
            line = "#5C3A44", accent = "#FFB088", onAccent = "#4A1800", accent2 = "#FF9CCB", accent3 = "#8CCBFF",
            folder = "#FFB088",
            kindImage = "#FB923C", kindVideo = "#FF4FA3", kindAudio = "#C084FC", kindDocument = "#60A5FA", kindApp = "#4ADE80", kindArchive = "#FACC15", kindCode = "#2EE6D6",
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
            kindImage = "#2E7D1F", kindVideo = "#C0392B", kindAudio = "#7B3FB8", kindDocument = "#0B6BCB", kindApp = "#00796B", kindArchive = "#9A6200", kindCode = "#3F51B5",
        ),
        dark = darkBase.copy(
            background = "#04141A", card = "#0E2A33", bar = "#0A2029", text = "#EAFBFF", textSecondary = "#B5D3DA",
            line = "#27505C", accent = "#5EEAD4", onAccent = "#00352E", accent2 = "#7CB8FF", accent3 = "#D3A4FF",
            folder = "#5EEAD4",
            kindImage = "#9BE07A", kindVideo = "#FF9C8A", kindAudio = "#D1A8FF", kindDocument = "#7FB4FF", kindApp = "#6FE0C8", kindArchive = "#F2C46B", kindCode = "#A9B6FF",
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
        description = "Pure black for OLED screens with one bright accent; crisp white in light mode",
        light = lightBase.copy(
            background = "#FFFFFF", card = "#F4F4F5", bar = "#FFFFFF", text = "#0A0A0A", textSecondary = "#5C5C5C",
            line = "#E2E2E2", accent = "#007AA8", onAccent = "#FFFFFF", accent2 = "#4C5BD4", accent3 = "#13865A",
            folder = "#007AA8",
            kindImage = "#0F8A5F", kindVideo = "#D03B3B", kindAudio = "#8B3FD9", kindDocument = "#2563EB", kindApp = "#007AA8", kindArchive = "#9A7410", kindCode = "#5B6770",
        ),
        dark = darkBase.copy(
            background = "#000000", card = "#0D0D0D", bar = "#000000", text = "#F2F2F2", textSecondary = "#A8A8A8",
            line = "#262626", accent = "#4DD0FF", onAccent = "#00293A", accent2 = "#9AA7FF", accent3 = "#7CF2B4",
            folder = "#4DD0FF",
            kindImage = "#6EE7B7", kindVideo = "#F87171", kindAudio = "#C084FC", kindDocument = "#93C5FD", kindApp = "#4DD0FF", kindArchive = "#D6B85A", kindCode = "#9DA8AE",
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
            kindImage = "#4C7556", kindVideo = "#A04646", kindAudio = "#6A5A8C", kindDocument = "#3E5F86", kindApp = "#5A7436", kindArchive = "#8A6420", kindCode = "#5E5850",
        ),
        dark = darkBase.copy(
            background = "#1E1B16", card = "#28241D", bar = "#231F19", text = "#EDE5D6", textSecondary = "#B9AF9C",
            line = "#40392E", accent = "#E8A06B", onAccent = "#3A1A04", accent2 = "#A9C48F", accent3 = "#8FB8D6",
            folder = "#E0B36A",
            kindImage = "#8DBB97", kindVideo = "#E39A92", kindAudio = "#B3A3D6", kindDocument = "#93B3D8", kindApp = "#A9C47F", kindArchive = "#D9B26A", kindCode = "#B8B0A4",
        ),
        shape = Shapes(card = 6, thumbnail = 4, dialog = 10, button = 6),
        surface = Surfaces(outline = 1f),
        type = Typography(titleFont = FontChoice.NEWSREADER, bodyFont = FontChoice.LITERATA),
        layout = Layout(iconStyle = IconStyle.PLAIN, dividers = true),
    )

    /** The day colours of the Dracula theme that used to be here: its Alucard palette, MIT licence, https://draculatheme.com */
    val cream = Skin(
        id = "cream", name = "Cream", author = "Strata (Alucard palette, MIT)",
        description = "Cream pages with white cards, pink folders and green links; warm brown at night",
        light = lightBase.copy(
            background = "#FFFBEB", card = "#FFFFFF", bar = "#F5F0DC", text = "#1F1F1F", textSecondary = "#635D97",
            line = "#E6E0C8", accent = "#14710A", onAccent = "#FFFFFF", accent2 = "#A3144D", accent3 = "#644AC9",
            folder = "#A3144D",
            kindImage = "#4C7556", kindVideo = "#A04646", kindAudio = "#6A5A8C", kindDocument = "#3E5F86", kindApp = "#5A7436", kindArchive = "#8A6420", kindCode = "#5E5850",
            parts = mapOf(
                Part.TAB_SELECTED to "#A3144D", Part.TAB_MARKER to "#A3144D", Part.PATH_CURRENT to "#A3144D",
                Part.PROGRESS to "#A3144D", Part.SELECTED_ROW to "#EDE6CF",
            ),
        ),
        dark = darkBase.copy(
            background = "#1E1B16", card = "#28241D", bar = "#231F19", text = "#EDE5D6", textSecondary = "#B9AF9C",
            line = "#40392E", accent = "#A9C48F", onAccent = "#1B2A10", accent2 = "#E8A0B8", accent3 = "#B3A3D6",
            folder = "#E8A0B8",
            kindImage = "#8DBB97", kindVideo = "#E39A92", kindAudio = "#B3A3D6", kindDocument = "#93B3D8", kindApp = "#A9C47F", kindArchive = "#D9B26A", kindCode = "#B8B0A4",
        ),
        shape = Shapes(card = 18),
        layout = Layout(iconStyle = IconStyle.PLAIN),
    )

    /** Catppuccin palette (Latte and Mocha), MIT licence, https://catppuccin.com */
    val pastel = Skin(
        id = "pastel", name = "Pastel", author = "Strata (Catppuccin palette, MIT)",
        description = "Soft pastels: Latte in light mode, Mocha in dark",
        light = lightBase.copy(
            background = "#EFF1F5", card = "#E6E9EF", bar = "#DCE0E8", text = "#4C4F69", textSecondary = "#5C5F77",
            line = "#BCC0CC", accent = "#8839EF", onAccent = "#FFFFFF", accent2 = "#1E66F5", accent3 = "#D20F39",
            folder = "#8839EF", error = "#C00D34",
            kindImage = "#40A02B", kindVideo = "#D20F39", kindAudio = "#8839EF", kindDocument = "#1E66F5", kindApp = "#179299", kindArchive = "#FE640B", kindCode = "#DD7878",
        ),
        dark = darkBase.copy(
            background = "#1E1E2E", card = "#313244", bar = "#181825", text = "#CDD6F4", textSecondary = "#BAC2DE",
            line = "#45475A", accent = "#CBA6F7", onAccent = "#1E1E2E", accent2 = "#89B4FA", accent3 = "#F5C2E7",
            folder = "#CBA6F7", error = "#F38BA8",
            kindImage = "#A6E3A1", kindVideo = "#F38BA8", kindAudio = "#CBA6F7", kindDocument = "#89B4FA", kindApp = "#94E2D5", kindArchive = "#FAB387", kindCode = "#F2CDCD",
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
            kindImage = "#4F7A35", kindVideo = "#A8323D", kindAudio = "#8F5A85", kindDocument = "#3F6A94", kindApp = "#2F7E8C", kindArchive = "#A0522D", kindCode = "#8A6A12",
        ),
        dark = darkBase.copy(
            background = "#2E3440", card = "#3B4252", bar = "#292E39", text = "#ECEFF4", textSecondary = "#D8DEE9",
            line = "#4C566A", accent = "#88C0D0", onAccent = "#2E3440", accent2 = "#81A1C1", accent3 = "#B48EAD",
            folder = "#88C0D0", error = "#E5A0A6",
            kindImage = "#A3BE8C", kindVideo = "#BF616A", kindAudio = "#B48EAD", kindDocument = "#81A1C1", kindApp = "#88C0D0", kindArchive = "#D08770", kindCode = "#EBCB8B",
        ),
        shape = Shapes(card = 10, thumbnail = 6, dialog = 16, button = 10),
        type = Typography(titleFont = FontChoice.INTER, bodyFont = FontChoice.INTER),
    )

    val neon = Skin(
        id = "neon", name = "Neon", author = "Strata",
        description = "Violet with pink and cyan glass cards; pastel glass in light mode",
        style = SkinStyle.GLASS,
        light = lightBase.copy(
            background = "#F7EEFF", card = "#FFFFFF", bar = "#F1E4FF", text = "#2A0F45", textSecondary = "#6B4F86",
            line = "#DCC5F2", accent = "#C81E8E", onAccent = "#FFFFFF", accent2 = "#08808A", accent3 = "#9A6A00",
            folder = "#08808A",
            kindImage = "#12965A", kindVideo = "#C81E8E", kindAudio = "#8A3FD1", kindDocument = "#2F6FD6", kindApp = "#08808A", kindArchive = "#9A6A00", kindCode = "#6A55C9",
        ),
        dark = darkBase.copy(
            background = "#120822", card = "#2A1548", bar = "#1A0C33", text = "#FBEFFF", textSecondary = "#D3BCEB",
            line = "#5A2F8C", accent = "#FF5CC8", onAccent = "#3D0030", accent2 = "#36E6F0", accent3 = "#FFD45C",
            folder = "#36E6F0",
            kindImage = "#7CFFB2", kindVideo = "#FF5CC8", kindAudio = "#C77DFF", kindDocument = "#6AB8FF", kindApp = "#36E6F0", kindArchive = "#FFD45C", kindCode = "#B8A6FF",
        ),
        shape = Shapes(card = 14, thumbnail = 8, dialog = 20, button = 14),
        surface = Surfaces(cardOpacity = 0.6f, barOpacity = 0.7f, blur = 18, outline = 1.5f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#2B0A5C", "#8A1470", "#FF6A3D"), dim = 0.45f, lightColors = listOf("#FBE3F5", "#EADFFF", "#DDF5F8")),
        type = Typography(titleFont = FontChoice.POPPINS, bodyFont = FontChoice.MANROPE),
        layout = Layout(rowCards = true, iconStyle = IconStyle.GRADIENT, iconSet = IconSet.SHARP, iconShape = IconShape.HEXAGON),
        motion = Motion(MotionStyle.SPRINGY),
        glass = Glass.Soft,
    )

    val terminal = Skin(
        id = "terminal", name = "Terminal", author = "Strata",
        description = "Green on black in monospace with square corners; dark green on pale green in light mode",
        style = SkinStyle.FLAT,
        light = lightBase.copy(
            background = "#F1F6EC", card = "#FBFDF8", bar = "#E7F0E0", text = "#0F3A12", textSecondary = "#3F6B42",
            line = "#C5D9C0", accent = "#0F7A2E", onAccent = "#FFFFFF", accent2 = "#806400", accent3 = "#00708A",
            folder = "#806400", error = "#B3261E",
            kindImage = "#1F8A4C", kindVideo = "#C0362C", kindAudio = "#7A3FC0", kindDocument = "#2460B0", kindApp = "#007A80", kindArchive = "#A0600A", kindCode = "#0F7A2E", kindOther = "#5E735C",
        ),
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
        layout = Layout(progress = ProgressBars.BLOCKS, rowHeight = 52, iconStyle = IconStyle.PLAIN, dividers = true, iconSet = IconSet.SHARP),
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
        layout = Layout(progress = ProgressBars.BLOCKS, rowHeight = 48, iconStyle = IconStyle.PLAIN, dividers = true, selected = SelectedRow.BAR),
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

    // ---- Skins with a drawn scene behind the files. The drawings are Strata's own. ----

    val northernLights = Skin(
        id = "northern-lights", name = "Northern Lights", author = "Strata",
        description = "Frosted glass under a green and violet night sky, or a pale dawn in light mode, with very round corners",
        style = SkinStyle.GLASS,
        light = lightBase.copy(
            background = "#EDF8F4", card = "#FFFFFF", bar = "#E2F3ED", text = "#0B2A24", textSecondary = "#4A6B63",
            line = "#C6E1D8", accent = "#0B7F5E", onAccent = "#FFFFFF", accent2 = "#5B4FD6", accent3 = "#0A72A6",
            folder = "#0B7F5E",
            kindImage = "#1F8A4C", kindVideo = "#C2306E", kindAudio = "#7444C9", kindDocument = "#2C6CC0", kindApp = "#0B7F5E", kindArchive = "#A0640A", kindCode = "#4A5A9C",
        ),
        dark = darkBase.copy(
            background = "#04121A", card = "#0F2A30", bar = "#0A1F26", text = "#ECFFF8", textSecondary = "#B4D6CC",
            line = "#2C5A55", accent = "#6CF5C2", onAccent = "#003826", accent2 = "#A79BFF", accent3 = "#62CCFF",
            folder = "#6CF5C2",
            kindImage = "#9AF0B8", kindVideo = "#FF9EC4", kindAudio = "#C7A8FF", kindDocument = "#8FC8FF", kindApp = "#7FE7C4", kindArchive = "#FFD28A", kindCode = "#B7C3F0",
        ),
        shape = Shapes(card = 30, thumbnail = 16, dialog = 36, button = 28),
        surface = Surfaces(cardOpacity = 0.5f, barOpacity = 0.55f, blur = 26, outline = 1f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#062B2A", "#0E6B5C", "#3B2A7A", "#0A0F2A"), dim = 0.2f, scene = Scene.STARS, lightColors = listOf("#DDF6EC", "#CBEEE3", "#E2DCFA", "#F3F5FF")),
        type = Typography(titleFont = FontChoice.MANROPE, bodyFont = FontChoice.MANROPE),
        layout = Layout(rowCards = true, iconSet = IconSet.ROUNDED, iconShape = IconShape.SQUIRCLE, iconStyle = IconStyle.GRADIENT),
        motion = Motion(MotionStyle.SPRINGY),
        glass = Glass.Frosted,
    )

    val drafting = Skin(
        id = "drafting", name = "Drafting", author = "Strata",
        description = "A drawing board: fine grid, thin outlines, monospace and a yellow marker",
        style = SkinStyle.FLAT,
        light = lightBase.copy(
            background = "#F4F8FF", card = "#FFFFFF", bar = "#E3EDFF", text = "#123A7A", textSecondary = "#3D5F96",
            line = "#9DBAE8", accent = "#1D4E9E", onAccent = "#FFFFFF", accent2 = "#8A6500", accent3 = "#A8323D",
            folder = "#B88A00",
        ),
        dark = darkBase.copy(
            background = "#123A7A", card = "#17468F", bar = "#0F3168", text = "#EEF4FF", textSecondary = "#C5D8F7",
            line = "#6F9BE0", accent = "#FFD84A", onAccent = "#2B2200", accent2 = "#9FE3FF", accent3 = "#FFB3B3",
            folder = "#FFD84A", error = "#FFC2C2",
        ),
        shape = Shapes(card = 2, thumbnail = 2, dialog = 4, button = 2),
        surface = Surfaces(cardOpacity = 0.82f, outline = 1f),
        backdrop = Backdrop(scene = Scene.GRID),
        type = Typography(titleFont = FontChoice.MONO, bodyFont = FontChoice.MONO, scale = 0.96f),
        // One ink for every kind of file, as a blueprint is drawn.
        layout = Layout(rowHeight = 56, iconStyle = IconStyle.OUTLINED, iconSet = IconSet.OUTLINED, rowCards = true, selected = SelectedRow.OUTLINE, oneKindColor = true),
        bars = Bars(upperCase = true),
    )

    val blossom = Skin(
        id = "blossom", name = "Blossom", author = "Strata",
        description = "Petals over soft pink paper with a rose accent",
        light = lightBase.copy(
            background = "#FFF4F6", card = "#FFFFFF", bar = "#FFE6EC", text = "#3A2530", textSecondary = "#6E5560",
            line = "#F0C9D3", accent = "#B8466D", onAccent = "#FFFFFF", accent2 = "#5F7A3C", accent3 = "#9A6426",
            folder = "#D9799A",
            kindImage = "#4F8A6A", kindVideo = "#B03A62", kindAudio = "#7C5BA6", kindDocument = "#4A6FA5", kindApp = "#5E8A3A", kindArchive = "#A8742A", kindCode = "#75606A",
        ),
        dark = darkBase.copy(
            background = "#1F1418", card = "#2C1D23", bar = "#26181D", text = "#FBE9EE", textSecondary = "#D3B5BF",
            line = "#4F343E", accent = "#F2A0BA", onAccent = "#4A1026", accent2 = "#B9CF9A", accent3 = "#E6BE8A",
            folder = "#F2A0BA",
            kindImage = "#9FD3B4", kindVideo = "#F2A7BE", kindAudio = "#C8B3E8", kindDocument = "#A9C2EA", kindApp = "#B9D69A", kindArchive = "#E8C38A", kindCode = "#C4A9B1",
        ),
        shape = Shapes(card = 22, thumbnail = 12, dialog = 28, button = 22),
        surface = Surfaces(cardOpacity = 0.86f, barOpacity = 0.9f),
        backdrop = Backdrop(scene = Scene.PETALS),
        type = Typography(titleFont = FontChoice.LORA, bodyFont = FontChoice.NUNITO_SANS),
        layout = Layout(rowHeight = 68, rowCards = true, iconSet = IconSet.ROUNDED, iconShape = IconShape.SCALLOP),
    )

    val sunsetDrive = Skin(
        id = "sunset-drive", name = "Sunset Drive", author = "Strata",
        description = "A striped sun over a glowing road, with pink and cyan glass; a peach dawn in light mode",
        style = SkinStyle.GLASS,
        light = lightBase.copy(
            background = "#FFF1F7", card = "#FFFFFF", bar = "#FFE6F1", text = "#2B0B3A", textSecondary = "#6E4A7E",
            line = "#F2CBE0", accent = "#C81B74", onAccent = "#FFFFFF", accent2 = "#08808C", accent3 = "#B35F00",
            folder = "#08808C",
            kindImage = "#B35F00", kindVideo = "#C81B74", kindAudio = "#8A3FD1", kindDocument = "#2563EB", kindApp = "#15803D", kindArchive = "#9A5E07", kindCode = "#08808C",
        ),
        dark = darkBase.copy(
            background = "#140A2A", card = "#2A1650", bar = "#1B0E38", text = "#FFF0FB", textSecondary = "#D9BDF0",
            line = "#6A3AA8", accent = "#FF5FAE", onAccent = "#3B0022", accent2 = "#3DE8F5", accent3 = "#FFB347",
            folder = "#3DE8F5",
            kindImage = "#FFB347", kindVideo = "#FF5FAE", kindAudio = "#C084FC", kindDocument = "#60A5FA", kindApp = "#4ADE80", kindArchive = "#FACC15", kindCode = "#3DE8F5",
        ),
        shape = Shapes(card = 12, thumbnail = 6, dialog = 18, button = 12),
        surface = Surfaces(cardOpacity = 0.55f, barOpacity = 0.6f, blur = 16, outline = 1.5f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#12072B", "#3A0F5E", "#7A1B6E"), dim = 0.1f, scene = Scene.SUNSET, lightColors = listOf("#FFE6D3", "#FFD3E7", "#E8DAFF")),
        type = Typography(titleFont = FontChoice.POPPINS, bodyFont = FontChoice.JOST),
        layout = Layout(rowCards = true, iconStyle = IconStyle.GRADIENT, iconSet = IconSet.SHARP, iconShape = IconShape.DIAMOND),
        motion = Motion(MotionStyle.SPRINGY),
        glass = Glass.Soft,
        bars = Bars(upperCase = true),
    )

    val evergreen = Skin(
        id = "evergreen", name = "Evergreen", author = "Strata",
        description = "Snow falling past a line of firs, in deep green with a berry accent",
        light = lightBase.copy(
            background = "#F3F7F4", card = "#FFFFFF", bar = "#E4EEE7", text = "#17301F", textSecondary = "#476152",
            line = "#C3D6C9", accent = "#B3263A", onAccent = "#FFFFFF", accent2 = "#1F6B45", accent3 = "#8A6500",
            folder = "#2F7D54",
            kindImage = "#2E8A57", kindVideo = "#C2364A", kindAudio = "#8C5AA8", kindDocument = "#2C6CA6", kindApp = "#4E8A1E", kindArchive = "#A65E2B", kindCode = "#5A6B7E",
        ),
        dark = darkBase.copy(
            background = "#0C1A13", card = "#15281E", bar = "#102118", text = "#EDF6F0", textSecondary = "#B5CDBE",
            line = "#2E4A3A", accent = "#FF8E9B", onAccent = "#4A0010", accent2 = "#7FD6A4", accent3 = "#F2C766",
            folder = "#7FD6A4",
            kindImage = "#8FD3A2", kindVideo = "#F2707D", kindAudio = "#C9A2E8", kindDocument = "#9CC6EE", kindApp = "#BCE27E", kindArchive = "#E6A877", kindCode = "#B8C7D9",
        ),
        shape = Shapes(card = 14, thumbnail = 8, dialog = 20, button = 14),
        surface = Surfaces(cardOpacity = 0.88f, barOpacity = 0.92f),
        backdrop = Backdrop(scene = Scene.SNOW),
        type = Typography(titleFont = FontChoice.VOLLKORN, bodyFont = FontChoice.LITERATA),
        layout = Layout(rowHeight = 68, rowCards = true, iconSet = IconSet.ROUNDED, iconShape = IconShape.SHIELD, selected = SelectedRow.BAR),
    )

    val pumpkinNight = Skin(
        id = "pumpkin-night", name = "Pumpkin Night", author = "Strata",
        description = "Orange and green under a moon and stars; a warm autumn morning in light mode",
        light = lightBase.copy(
            background = "#FFF6EC", card = "#FFFFFF", bar = "#FFEEDB", text = "#2A1620", textSecondary = "#6E5560",
            line = "#F0D9C2", accent = "#B85200", onAccent = "#FFFFFF", accent2 = "#3A7F14", accent3 = "#7A4FD0",
            folder = "#C45C00",
            kindImage = "#3A7F14", kindVideo = "#7A4FD0", kindAudio = "#C0362C", kindDocument = "#2A6CD6", kindApp = "#5A8A1C", kindArchive = "#B85C00", kindCode = "#6B5878",
        ),
        dark = darkBase.copy(
            background = "#120B16", card = "#22152A", bar = "#190F20", text = "#FCEFE2", textSecondary = "#CDB6C4",
            line = "#4A2F57", accent = "#FF8A1F", onAccent = "#351500", accent2 = "#8BE04A", accent3 = "#B58CFF",
            folder = "#FF8A1F",
            kindImage = "#5FBF3A", kindVideo = "#9B5CF0", kindAudio = "#E8554D", kindDocument = "#3B86F2", kindApp = "#8BC34A", kindArchive = "#F28C1C", kindCode = "#8E7A99",
        ),
        shape = Shapes(card = 12, thumbnail = 6, dialog = 16, button = 12),
        surface = Surfaces(cardOpacity = 0.8f, barOpacity = 0.85f, outline = 1f),
        backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#2A1240", "#120B16"), scene = Scene.STARS, lightColors = listOf("#FFE7CF", "#FFF6EC")),
        type = Typography(titleFont = FontChoice.JOST, bodyFont = FontChoice.JOST, scale = 1.02f),
        layout = Layout(rowCards = true, iconStyle = IconStyle.FILLED, iconShape = IconShape.SHIELD, badgeStrength = 1.4f),
    )

    val dotMatrix = Skin(
        id = "dot-matrix", name = "Dot Matrix", author = "Strata",
        description = "Black, white and one red, on a field of dots, in monospace capitals",
        style = SkinStyle.FLAT,
        light = lightBase.copy(
            background = "#F2F2F0", card = "#FFFFFF", bar = "#F2F2F0", text = "#111111", textSecondary = "#555555",
            line = "#C9C9C6", accent = "#C8141C", onAccent = "#FFFFFF", accent2 = "#111111", accent3 = "#555555",
            folder = "#111111",
        ),
        dark = darkBase.copy(
            background = "#000000", card = "#111111", bar = "#000000", text = "#F5F5F5", textSecondary = "#A8A8A8",
            line = "#2B2B2B", accent = "#FF4B52", onAccent = "#000000", accent2 = "#F5F5F5", accent3 = "#A8A8A8",
            folder = "#F5F5F5",
        ),
        shape = Shapes(card = 20, thumbnail = 20, dialog = 24, button = 24),
        surface = Surfaces(outline = 1f, cardOpacity = 0.9f),
        backdrop = Backdrop(scene = Scene.DOTS),
        type = Typography(titleFont = FontChoice.MONO, bodyFont = FontChoice.MONO, scale = 0.96f),
        layout = Layout(progress = ProgressBars.BLOCKS, 
            rowCards = true, iconStyle = IconStyle.OUTLINED, iconSet = IconSet.OUTLINED, iconShape = IconShape.CIRCLE,
            selected = SelectedRow.SOLID, oneKindColor = true,
        ),
        bars = Bars(upperCase = true, searchPill = true),
    )

    /**
     * Looks that are one idea in several colours share a tile, as a theme's colour choices do: id to
     * (tile, choice). Ids stay as they were, so a skin somebody already uses is still theirs.
     */
    internal val folds: Map<String, Pair<String, String>> = mapOf(
        "frost" to ("Glass" to "Frost"),
        "crystal" to ("Glass" to "Crystal"),
        "liquid" to ("Glass" to "Liquid"),
        "neon" to ("Glass" to "Neon"),
        "own-lavender-glass" to ("Glass" to "Lavender"),
        "own-platinum-glass" to ("Glass" to "Platinum"),
        "blossom" to ("Seasons" to "Blossom"),
        "sunset-drive" to ("Seasons" to "Sunset Drive"),
        "pumpkin-night" to ("Seasons" to "Pumpkin Night"),
        "evergreen" to ("Seasons" to "Evergreen"),
        "northern-lights" to ("Seasons" to "Northern Lights"),
        "terminal" to ("Mono" to "Terminal"),
        "drafting" to ("Mono" to "Drafting"),
        "dot-matrix" to ("Mono" to "Dot Matrix"),
        "pastel" to ("Soft colours" to "Pastel"),
        "arctic" to ("Soft colours" to "Arctic"),
        "paper" to ("Soft colours" to "Paper"),
        "cream" to ("Soft colours" to "Cream"),
        "classic" to ("Classic" to "Classic"),
        "own-desktop-classic" to ("Classic" to "Desktop"),
    )

    /** Tiles that were several before they were folded into one: the old tile's key to the new one. */
    private val foldedTiles = mapOf(
        "Colour bars" to MixThemes.PLAIN, "Soft accents" to MixThemes.PLAIN, "Night" to MixThemes.PLAIN, "Windows Platinum" to MixThemes.PLAIN,
        "Dracula" to "Soft colours",
    )

    /** Where a favourite kept under an old tile's key lives now; null when the key is still good. */
    fun movedTo(key: String): String? = folds[key]?.first ?: foldedTiles[key]

    val all: List<Skin> = (
        listOf(
            slate, dynamic, expressive, clay, midnight, highContrast,
            frost, crystal, liquid, neon,
            blossom, sunsetDrive, pumpkinNight, evergreen, northernLights,
            terminal, drafting, dotMatrix,
            pastel, arctic, paper, cream,
            classic,
        ) + OwnSkins.all
    ).map { skin -> folds[skin.id]?.let { (tile, choice) -> skin.copy(family = tile, variant = choice) } ?: skin } + MixThemes.all

    fun byId(id: String): Skin? = all.firstOrNull { it.id == id }

    /**
     * What someone gets whose skin is no longer in the app; null when there is nothing like it. Pitch Black, in all its
     * colours, was pure black, as Midnight is. Cream has Dracula's day colours.
     */
    fun insteadOf(id: String): Skin? = when {
        id == "theme-mit-pitch-black" || id.startsWith("theme-mit-pitch-black-") -> byId("midnight")
        id.startsWith("theme-mit-dracula-") -> byId("cream")
        else -> null
    }

    /** The skin a new install starts with. */
    val default: Skin get() = slate
}
