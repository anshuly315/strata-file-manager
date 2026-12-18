package app.strata.vfs

/** One node of a JSON or XML file shown as a tree. */
class TreeNode(val name: String, val value: String?, val kind: Kind, val children: List<TreeNode> = emptyList()) {
    enum class Kind { OBJECT, ARRAY, TEXT, NUMBER, WORD, ELEMENT, ATTRIBUTE }

    /** How many nodes hang under this one, itself not counted. */
    val size: Int by lazy { children.sumOf { 1 + it.size } }
}

class DataFormatException(message: String) : Exception(message)

/** Reads JSON and XML into a [TreeNode] tree. */
object DataTree {
    private const val MAX_DEPTH = 200

    /** "json" or "xml" by what [text] starts with, or null. */
    fun kindOf(text: String): String? = when (text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').firstOrNull()) {
        '{', '[' -> "json"
        '<' -> "xml"
        else -> null
    }

    fun json(text: String): TreeNode {
        val p = JsonReader(text)
        p.space()
        val root = p.value("", 0)
        p.space()
        if (p.at < text.length) p.fail("something follows the end of the data")
        return root
    }

    private class JsonReader(val s: String) {
        var at = 0

        fun fail(why: String): Nothing {
            val line = s.take(at.coerceAtMost(s.length)).count { it == '\n' } + 1
            throw DataFormatException("Line $line: $why")
        }

        fun space() {
            while (at < s.length && (s[at] == ' ' || s[at] == '\n' || s[at] == '\r' || s[at] == '\t' || s[at] == '\uFEFF')) at++
        }

        fun value(name: String, depth: Int): TreeNode {
            if (depth > MAX_DEPTH) fail("nested more than $MAX_DEPTH deep")
            if (at >= s.length) fail("the data ends too soon")
            return when (val c = s[at]) {
                '{' -> {
                    at++
                    val kids = ArrayList<TreeNode>()
                    space()
                    if (at < s.length && s[at] == '}') { at++ } else {
                        while (true) {
                            space()
                            if (at >= s.length || s[at] != '"') fail("a name in quotes is expected")
                            val key = string()
                            space()
                            if (at >= s.length || s[at] != ':') fail("\":\" is expected after \"$key\"")
                            at++
                            space()
                            kids += value(key, depth + 1)
                            space()
                            if (at >= s.length) fail("the data ends inside { }")
                            if (s[at] == ',') { at++; continue }
                            if (s[at] == '}') { at++; break }
                            fail("\",\" or \"}\" is expected")
                        }
                    }
                    TreeNode(name, null, TreeNode.Kind.OBJECT, kids)
                }
                '[' -> {
                    at++
                    val kids = ArrayList<TreeNode>()
                    space()
                    if (at < s.length && s[at] == ']') { at++ } else {
                        while (true) {
                            space()
                            kids += value("${kids.size}", depth + 1)
                            space()
                            if (at >= s.length) fail("the data ends inside [ ]")
                            if (s[at] == ',') { at++; continue }
                            if (s[at] == ']') { at++; break }
                            fail("\",\" or \"]\" is expected")
                        }
                    }
                    TreeNode(name, null, TreeNode.Kind.ARRAY, kids)
                }
                '"' -> TreeNode(name, string(), TreeNode.Kind.TEXT)
                else -> {
                    val start = at
                    while (at < s.length && s[at] !in ",]} \n\r\t") at++
                    val word = s.substring(start, at)
                    when {
                        word == "true" || word == "false" || word == "null" -> TreeNode(name, word, TreeNode.Kind.WORD)
                        word.toDoubleOrNull() != null && (c == '-' || c.isDigit()) -> TreeNode(name, word, TreeNode.Kind.NUMBER)
                        else -> { at = start; fail("\"${word.take(20)}\" is not a value") }
                    }
                }
            }
        }

        fun string(): String {
            at++ // the opening quote
            val out = StringBuilder()
            while (true) {
                if (at >= s.length) fail("a text in quotes is not closed")
                val c = s[at++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (at >= s.length) fail("a text in quotes is not closed")
                        when (val e = s[at++]) {
                            'n' -> out.append('\n'); 't' -> out.append('\t'); 'r' -> out.append('\r')
                            'b' -> out.append('\b'); 'f' -> out.append('\u000C')
                            'u' -> {
                                val hex = s.substring(at, minOf(at + 4, s.length))
                                val code = hex.takeIf { it.length == 4 }?.toIntOrNull(16) ?: fail("\"\\u$hex\" is not a character")
                                out.append(code.toChar()); at += 4
                            }
                            else -> out.append(e)
                        }
                    }
                    else -> out.append(c)
                }
            }
        }
    }

    /**
     * XML as a tree: each element with its attributes first, then what is inside it. Text alone inside an
     * element becomes that element's value. Nothing outside the file is fetched while reading it.
     */
    fun xml(bytes: ByteArray): TreeNode {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        // A file must not be able to make the reader fetch other files or web addresses.
        for (feature in listOf(
            "http://apache.org/xml/features/disallow-doctype-decl" to false,
            "http://xml.org/sax/features/external-general-entities" to false,
            "http://xml.org/sax/features/external-parameter-entities" to false,
            "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false,
        )) runCatching { factory.setFeature(feature.first, feature.second) }
        runCatching { factory.isXIncludeAware = false }
        runCatching { factory.isExpandEntityReferences = false }
        val doc = try {
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
            builder.setErrorHandler(null)
            builder.parse(java.io.ByteArrayInputStream(bytes))
        } catch (e: org.xml.sax.SAXParseException) {
            throw DataFormatException("Line ${e.lineNumber}: ${e.message ?: "not well-formed XML"}")
        } catch (e: Exception) {
            throw DataFormatException(e.message ?: "This is not well-formed XML")
        }
        val root = doc.documentElement ?: throw DataFormatException("The file has no elements")
        return element(root, 0)
    }

    private fun element(e: org.w3c.dom.Element, depth: Int): TreeNode {
        if (depth > MAX_DEPTH) throw DataFormatException("Nested more than $MAX_DEPTH deep")
        val kids = ArrayList<TreeNode>()
        val attributes = e.attributes
        for (i in 0 until attributes.length) {
            val a = attributes.item(i)
            kids += TreeNode(a.nodeName, a.nodeValue, TreeNode.Kind.ATTRIBUTE)
        }
        val texts = ArrayList<String>()
        var elements = 0
        val inside = e.childNodes
        for (i in 0 until inside.length) {
            val n = inside.item(i)
            when (n.nodeType) {
                org.w3c.dom.Node.ELEMENT_NODE -> { kids += element(n as org.w3c.dom.Element, depth + 1); elements++ }
                org.w3c.dom.Node.TEXT_NODE, org.w3c.dom.Node.CDATA_SECTION_NODE -> n.nodeValue?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    // Text between elements keeps its place; text alone is the element's value.
                    texts += it
                    kids += TreeNode("text", it, TreeNode.Kind.TEXT)
                }
            }
        }
        if (elements == 0 && texts.isNotEmpty()) {
            return TreeNode(e.nodeName, texts.joinToString(" "), TreeNode.Kind.ELEMENT, kids.filter { it.kind == TreeNode.Kind.ATTRIBUTE })
        }
        return TreeNode(e.nodeName, null, TreeNode.Kind.ELEMENT, kids)
    }
}

/** What a font file says about itself. */
class FontFacts(
    /** "TrueType", "OpenType (PostScript outlines)" or the like. */
    val kind: String,
    /** How many fonts the file holds; more than one for a collection (.ttc). The facts are the first one's. */
    val fontsInFile: Int,
    val family: String?,
    val style: String?,
    val fullName: String?,
    val version: String?,
    val postScriptName: String?,
    val maker: String?,
    val designer: String?,
    val copyright: String?,
    val licence: String?,
    val glyphs: Int,
    val unitsPerEm: Int,
) {
    companion object {
        /** Reads the tables of a TrueType or OpenType font. Null if [bytes] is not one. */
        fun read(bytes: ByteArray): FontFacts? = try { parse(bytes) } catch (_: IndexOutOfBoundsException) { null }

        private fun parse(b: ByteArray): FontFacts? {
            fun u16(at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
            fun u32(at: Int) = (u16(at).toLong() shl 16) or u16(at + 2).toLong()
            fun tag(at: Int) = String(b, at, 4, Charsets.ISO_8859_1)
            if (b.size < 12) return null
            var start = 0
            var fonts = 1
            if (tag(0) == "ttcf") {
                fonts = u32(8).toInt()
                if (fonts < 1) return null
                start = u32(12).toInt()
            }
            val kind = when (tag(start)) {
                "OTTO" -> "OpenType (PostScript outlines)"
                "true", "\u0000\u0001\u0000\u0000" -> "TrueType"
                else -> return null
            }
            val tables = HashMap<String, Int>()
            for (i in 0 until u16(start + 4)) {
                val record = start + 12 + i * 16
                tables[tag(record)] = u32(record + 8).toInt()
            }
            // Names: the Windows English one if there is one, else any Unicode one, else the old Mac one.
            val names = HashMap<Int, Pair<Int, String>>()
            tables["name"]?.let { name ->
                val count = u16(name + 2)
                val strings = name + u16(name + 4)
                for (i in 0 until count) {
                    val r = name + 6 + i * 12
                    val platform = u16(r)
                    val language = u16(r + 4)
                    val id = u16(r + 6)
                    val length = u16(r + 8)
                    val at = strings + u16(r + 10)
                    if (at + length > b.size) continue
                    val rank = when {
                        platform == 3 && language == 0x409 -> 3
                        platform == 3 || platform == 0 -> 2
                        platform == 1 && language == 0 -> 1
                        else -> continue
                    }
                    if ((names[id]?.first ?: 0) >= rank) continue
                    val text = String(b, at, length, if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE).trim()
                    if (text.isNotEmpty()) names[id] = rank to text
                }
            }
            fun name(id: Int) = names[id]?.second
            return FontFacts(
                kind = kind, fontsInFile = fonts,
                family = name(16) ?: name(1), style = name(17) ?: name(2), fullName = name(4), version = name(5),
                postScriptName = name(6), maker = name(8), designer = name(9), copyright = name(0), licence = name(13),
                glyphs = tables["maxp"]?.let { u16(it + 4) } ?: 0,
                unitsPerEm = tables["head"]?.let { u16(it + 18) } ?: 0,
            )
        }
    }
}

/** How one path differs between two archives. */
class EntryDifference(val path: String, val kind: Kind, val sizeFirst: Long, val sizeSecond: Long) {
    enum class Kind { ONLY_FIRST, ONLY_SECOND, DIFFERENT_SIZE }
}

class ArchiveComparison(val differences: List<EntryDifference>, val sameCount: Int)

object ArchiveCompare {
    /** Every file in [listing], folders left out, by its path inside the archive. */
    fun files(listing: ArchiveListing): Map<String, Long> =
        listing.children.values.flatten().filter { !it.isDirectory }.associate { it.path to it.size }

    /**
     * Compares two archives by the files they hold. Files in both with the same size count as the same:
     * the names and sizes are compared, not every byte inside.
     */
    fun compare(first: Map<String, Long>, second: Map<String, Long>): ArchiveComparison {
        val out = ArrayList<EntryDifference>()
        var same = 0
        for ((path, size) in first) {
            val other = second[path]
            when {
                other == null -> out += EntryDifference(path, EntryDifference.Kind.ONLY_FIRST, size, -1)
                other != size -> out += EntryDifference(path, EntryDifference.Kind.DIFFERENT_SIZE, size, other)
                else -> same++
            }
        }
        for ((path, size) in second) if (path !in first) out += EntryDifference(path, EntryDifference.Kind.ONLY_SECOND, -1, size)
        return ArchiveComparison(out.sortedBy { it.path.lowercase() }, same)
    }
}
