package app.strata.apk

/** One element of a decoded binary XML file. */
class XmlElement(
    val name: String,
    /** Attributes in file order: the name as written ("android:name") and the value as text. */
    val attributes: List<Pair<String, String>>,
    val children: List<XmlElement>,
    val text: String = "",
) {
    /** The attribute called [name], with or without its "android:" in front. */
    fun attr(name: String): String? = attributes.firstOrNull { it.first == name || it.first.substringAfter(':') == name }?.second

    fun all(name: String): List<XmlElement> = children.filter { it.name == name }
}

/**
 * Reads Android's binary XML (an APK's AndroidManifest.xml, its layouts and the rest of res/) back
 * into elements and readable text.
 */
object Axml {
    private const val XML = 0x0003
    private const val STRINGS = 0x0001
    private const val RESOURCE_MAP = 0x0180
    private const val START_NAMESPACE = 0x0100
    private const val START_ELEMENT = 0x0102
    private const val END_ELEMENT = 0x0103
    private const val CDATA = 0x0104
    private const val ANDROID = "http://schemas.android.com/apk/res/android"

    /** True when [data] starts like binary XML rather than XML text. */
    fun isBinary(data: ByteArray): Boolean = data.size >= 8 && data[0].toInt() == 0x03 && data[1].toInt() == 0x00

    /**
     * The root element of [data], or null when it is not binary XML. [names] turns a resource number
     * into its name ("string/app_name"), when a resource table is at hand.
     */
    fun parse(data: ByteArray, names: (Int) -> String? = { null }): XmlElement? {
        val bytes = Bytes(data)
        val file = bytes.chunk(0)?.takeIf { it.type == XML } ?: return null
        var pool: StringPool? = null
        var map = IntArray(0)
        val prefixes = HashMap<String, String>()

        class Open(val name: String, val attributes: List<Pair<String, String>>) {
            val children = ArrayList<XmlElement>()
            val text = StringBuilder()
        }
        val stack = ArrayList<Open>()
        var root: XmlElement? = null
        var at = file.body
        while (at < file.end) {
            val chunk = bytes.chunk(at) ?: break
            val strings = pool
            when (chunk.type) {
                STRINGS -> if (pool == null) pool = StringPool(bytes, chunk)
                RESOURCE_MAP -> map = IntArray((chunk.size - chunk.headerSize) / 4) { bytes.i32(chunk.body + it * 4) }
                START_NAMESPACE -> if (strings != null) prefixes[strings[bytes.i32(chunk.body + 4)]] = strings[bytes.i32(chunk.body)]
                START_ELEMENT -> if (strings != null) {
                    val body = chunk.body
                    val attributeStart = bytes.u16(body + 8)
                    val attributeSize = bytes.u16(body + 10).coerceAtLeast(20)
                    val count = bytes.u16(body + 12)
                    val attributes = ArrayList<Pair<String, String>>(count)
                    for (i in 0 until count) {
                        val a = body + attributeStart + i * attributeSize
                        if (a + 20 > chunk.end) break
                        val ns = bytes.i32(a)
                        val nameIndex = bytes.i32(a + 4)
                        val raw = bytes.i32(a + 8)
                        val value = ResValue(bytes.u8(a + 15), bytes.i32(a + 16))
                        // Tools that shrink an app blank the names out; the resource number still says which it is.
                        val plain = strings[nameIndex].ifEmpty {
                            map.getOrNull(nameIndex)?.let { id -> AndroidAttrs.name(id) ?: "attr_0x%08x".format(id) } ?: "attr_$nameIndex"
                        }
                        val prefix = when {
                            ns >= 0 -> prefixes[strings[ns]] ?: if (strings[ns] == ANDROID) "android" else ""
                            // A blanked name that is one of Android's own belongs to "android:".
                            strings[nameIndex].isEmpty() && map.getOrNull(nameIndex)?.let { it ushr 24 == 1 } == true -> "android"
                            else -> ""
                        }
                        val text = if (value.type == ResValue.STRING && raw >= 0) strings[raw] else value.text({ strings[it] }, names)
                        attributes.add((if (prefix.isEmpty()) plain else "$prefix:$plain") to text)
                    }
                    stack.add(Open(strings[bytes.i32(body + 4)], attributes))
                }
                END_ELEMENT -> stack.removeLastOrNull()?.let { open ->
                    val element = XmlElement(open.name, open.attributes, open.children, open.text.toString().trim())
                    if (stack.isEmpty()) root = element else stack.last().children.add(element)
                }
                CDATA -> if (strings != null) stack.lastOrNull()?.text?.append(strings[bytes.i32(chunk.body)])
            }
            at = chunk.end
        }
        // A file cut short still gives what was read: close whatever is open.
        while (root == null && stack.isNotEmpty()) {
            val open = stack.removeAt(stack.lastIndex)
            val element = XmlElement(open.name, open.attributes, open.children, open.text.toString().trim())
            if (stack.isEmpty()) root = element else stack.last().children.add(element)
        }
        return root?.let { withNamespaces(it, prefixes) }
    }

    /** The root with its xmlns declarations put back, so the text is a complete XML file. */
    private fun withNamespaces(root: XmlElement, prefixes: Map<String, String>): XmlElement {
        val declared = prefixes.entries.filter { it.value.isNotEmpty() }.sortedBy { it.value }.map { "xmlns:${it.value}" to it.key }
        return XmlElement(root.name, declared + root.attributes, root.children, root.text)
    }

    /** [root] as indented XML text. */
    fun text(root: XmlElement): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        write(this, root, 0)
    }

    private fun write(out: StringBuilder, element: XmlElement, depth: Int) {
        val pad = "    ".repeat(depth)
        out.append(pad).append('<').append(element.name)
        when (element.attributes.size) {
            0 -> Unit
            1 -> out.append(' ').append(element.attributes[0].first).append("=\"").append(escape(element.attributes[0].second)).append('"')
            else -> for ((name, value) in element.attributes) {
                out.append('\n').append(pad).append("    ").append(name).append("=\"").append(escape(value)).append('"')
            }
        }
        if (element.children.isEmpty() && element.text.isEmpty()) {
            out.append(" />\n")
            return
        }
        out.append(">\n")
        if (element.text.isNotEmpty()) out.append(pad).append("    ").append(escape(element.text)).append('\n')
        for (child in element.children) write(out, child, depth + 1)
        out.append(pad).append("</").append(element.name).append(">\n")
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (c in text) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\n' -> append("&#10;")
            else -> append(c)
        }
    }
}

/** Android's own attribute numbers for the names a manifest uses most, for manifests with the names blanked. */
internal object AndroidAttrs {
    private val names = mapOf(
        0x01010000 to "theme", 0x01010001 to "label", 0x01010002 to "icon", 0x01010003 to "name",
        0x01010006 to "permission", 0x01010009 to "protectionLevel", 0x0101000b to "sharedUserId",
        0x0101000c to "hasCode", 0x0101000e to "enabled", 0x0101000f to "debuggable", 0x01010010 to "exported",
        0x01010011 to "process", 0x01010012 to "taskAffinity", 0x01010018 to "authorities",
        0x0101001b to "grantUriPermissions", 0x0101001c to "priority", 0x0101001d to "launchMode",
        0x0101001e to "screenOrientation", 0x0101001f to "configChanges", 0x01010024 to "value",
        0x01010025 to "resource", 0x01010026 to "mimeType", 0x01010027 to "scheme", 0x01010028 to "host",
        0x0101020c to "minSdkVersion", 0x0101021b to "versionCode", 0x0101021c to "versionName",
        0x01010270 to "targetSdkVersion", 0x01010271 to "maxSdkVersion", 0x01010280 to "allowBackup",
        0x0101028e to "required", 0x010104ec to "usesCleartextTraffic",
    )

    fun name(id: Int): String? = names[id]
    internal fun all(): Map<Int, String> = names
}
