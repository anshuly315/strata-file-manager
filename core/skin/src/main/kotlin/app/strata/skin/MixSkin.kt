package app.strata.skin

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Reads the colours of a MiXplorer skin: a .mit file (a zip) or the properties.xml inside it,
 * a list of entries such as `<entry key="bg_page">#fafafa</entry>`. Only colours and a few
 * switches are taken; a skin's pictures and fonts are left behind.
 */
object MixSkin {
    private val entry = Regex("""<entry\s+key\s*=\s*"([^"]+)"\s*>([^<]*)</entry>""")
    private val comment = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)

    /** True if [bytes] start like a zip file. */
    fun isZip(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    /** True if [text] looks like a MiXplorer properties file. */
    fun isProperties(text: String): Boolean = "<properties" in text && "<entry" in text

    /** The skin inside a .mit file. Throws [IllegalArgumentException] if there is none. */
    fun fromMit(bytes: ByteArray, fallbackName: String): Skin {
        var xml: String? = null
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (!e.isDirectory && e.name.substringAfterLast('/').equals("properties.xml", ignoreCase = true)) {
                        xml = zip.readBytes().decodeToString()
                        break
                    }
                }
            }
        } catch (e: Exception) {
            throw IllegalArgumentException("That file can't be opened as a skin")
        }
        return fromProperties(xml ?: throw IllegalArgumentException("That file has no properties.xml, so it isn't a MiXplorer skin"), fallbackName)
    }

    fun fromProperties(xml: String, fallbackName: String): Skin {
        val values = HashMap<String, String>()
        for (m in entry.findAll(comment.replace(xml, ""))) {
            // Later entries win, as in the file; keys come in either case.
            values[m.groupValues[1].trim().lowercase()] = m.groupValues[2].trim()
        }
        return fromValues(values, fallbackName)
    }

    /** The skin a MiXplorer skin's entries describe; [values] has lower-case keys. */
    fun fromValues(values: Map<String, String>, fallbackName: String): Skin {
        // MiXplorer writes "not set" as a colour with no opacity at all (#000003E9). Such a colour says
        // nothing, so the next key or Strata's own choice stands in for it.
        fun colour(vararg keys: String): Int? =
            keys.firstNotNullOfOrNull { k -> values[k]?.let { Colors.parse(it) }?.takeIf { it ushr 24 != 0 } }
        fun flag(key: String): Boolean = values[key]?.lowercase() in setOf("true", "yes", "1")

        val page = colour("bg_page") ?: throw IllegalArgumentException("That skin has no page colour (bg_page), so it can't be read")
        val isDark = Colors.luminance(page) < 0.4
        val text = colour("text_grid_primary") ?: Colors.onColor(page)
        val bar = colour("bg_bar_main") ?: page
        val accent = Colors.ensureContrast(
            // A see-through pressed tint (#64 + the bar's blue) still names the accent: its colour at full strength.
            colour("tint_popup_controls_pressed", "highlight_popup_controls", "tint_tab_indicator_selected", "tint_progress_bar")
                ?.let { it or (0xFF shl 24) }
                ?: if (Colors.contrast(bar, page) >= 1.5) bar else text,
            page, 3.0,
        )
        val base = if (isDark) BuiltInSkins.darkDefaults else Palette()
        val popup = colour("tint_popup_bg")
        // MiXplorer tints its item frames with tint_grid_item. Close to the page it is a fine card; a
        // loud one (bright blue on black) becomes a faint wash of that colour, not a solid block.
        val itemTint = colour("tint_grid_item")?.takeIf { it ushr 24 > 200 }
        val card = when {
            itemTint == null -> Colors.mix(page, text, 0.06f)
            Colors.contrast(itemTint, page) <= 1.6 -> itemTint
            else -> Colors.mix(page, itemTint, if (isDark) 0.16f else 0.1f)
        }

        val parts = LinkedHashMap<Part, String>()
        /** Keeps a text colour only if it can be read on what it sits on. */
        fun readable(part: Part, on: Int, vararg keys: String) {
            val c = colour(*keys) ?: return
            if (Colors.contrast(opaque(c, on), on) >= 2.5) parts[part] = Colors.toHex(opaque(c, on))
        }
        fun plain(part: Part, vararg keys: String) {
            colour(*keys)?.let { parts[part] = Colors.toHex(it) }
        }
        val tabBar = colour("bg_bar_tab")?.let { opaque(it, bar) } ?: bar
        readable(Part.BAR_TEXT, bar, "text_bar_main_primary")
        readable(Part.BAR_ICONS, bar, "tint_bar_main_icons")
        readable(Part.SEARCH_TEXT, bar, "text_filter_box", "text_bar_main_primary")
        if (tabBar != bar) parts[Part.TAB_BAR] = Colors.toHex(tabBar)
        readable(Part.TAB_TEXT, tabBar, "text_bar_tab_default")
        readable(Part.TAB_SELECTED, tabBar, "text_bar_tab_selected")
        readable(Part.TAB_MARKER, tabBar, "tint_tab_indicator_selected", "tint_tab_indicator")
        readable(Part.PATH_TEXT, page, "text_breadcrumb")
        readable(Part.PATH_CURRENT, page, "text_breadcrumb_selected")
        readable(Part.FILE_DETAILS, page, "text_grid_secondary")
        plain(Part.SELECTED_ROW, "highlight_grid_item")
        plain(Part.DIVIDER, "tint_divider_files")
        if (popup != null && Colors.contrast(text, popup) >= 4.5) {
            parts[Part.DIALOG] = Colors.toHex(popup)
            parts[Part.MENU] = Colors.toHex(popup)
        }
        plain(Part.PROGRESS, "tint_progress_bar")
        plain(Part.PROGRESS_TRACK, "tint_progress_track")

        val palette = ContrastCheck.fix(
            base.copy(
                background = Colors.toHex(page),
                card = Colors.toHex(card),
                bar = Colors.toHex(opaque(bar, page)),
                text = Colors.toHex(text),
                textSecondary = Colors.toHex(colour("text_grid_secondary") ?: Colors.mix(text, page, 0.35f)),
                line = Colors.toHex(opaque(colour("tint_divider_files", "tint_page_separator") ?: Colors.mix(page, text, 0.15f), page)),
                accent = Colors.toHex(accent),
                onAccent = Colors.toHex(Colors.onColor(accent)),
                accent2 = Colors.toHex(colour("tint_tab_indicator_selected") ?: accent),
                accent3 = Colors.toHex(colour("text_link") ?: accent),
                folder = Colors.toHex(opaque(colour("tint_folder") ?: accent, page)),
                kindOther = colour("tint_file")?.let { Colors.toHex(opaque(it, page)) } ?: base.kindOther,
            ),
        ).copy(parts = parts)

        val name = values["title"]?.takeIf { it.isNotBlank() } ?: fallbackName
        val corner = values["thumb_rounded_corner"]?.toIntOrNull()?.coerceIn(0, 100)
        return Skin(
            id = "mix-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "skin" },
            name = name.take(40),
            author = values["author"].orEmpty().take(40),
            description = "Colours from a MiXplorer skin",
            style = SkinStyle.FLAT,
            light = if (isDark) null else palette,
            dark = if (isDark) palette else null,
            shape = Shapes(card = 4, thumbnail = corner?.let { it * 24 / 100 } ?: 8, dialog = 8, button = 6),
            layout = Layout(rowHeight = 56, dividers = "tint_divider_files" in values, boldNames = flag("bold_grid_primary_text")),
            bars = Bars(upperCase = false),
        )
    }

    /** [c] laid over [under], for colours that carry transparency. */
    private fun opaque(c: Int, under: Int): Int {
        val a = (c ushr 24) / 255f
        return if (a >= 0.999f) c else Colors.mix(under, c or (0xFF shl 24), a)
    }
}
