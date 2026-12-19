package app.strata.apk

/** One resource of an app: its number, kind, name and, for a simple one, its value in the default configuration. */
class Resource(val id: Int, val type: String, val name: String, val value: String?) {
    /** "string/app_name". */
    val path get() = "$type/$name"
}

/**
 * An APK's resource table (resources.arsc): which number is which resource, and the values of the
 * simple ones (strings, colours, numbers, flags). Styles and other bundles are listed without a value.
 */
class ResourceTable internal constructor(private val byId: Map<Int, Resource>) {
    val all: List<Resource> get() = byId.values.sortedBy { it.id.toLong() and 0xFFFFFFFFL }

    operator fun get(id: Int): Resource? = byId[id]

    /** "string/app_name" for a resource number, or null when the table has no such resource. */
    fun name(id: Int): String? = byId[id]?.path

    /**
     * What a manifest value stands for: "@string/app_name" becomes the app's name. A value that is not
     * a reference, or points nowhere, comes back as it is. References to references are followed a few steps.
     */
    fun resolve(text: String): String {
        var now = text
        repeat(5) {
            if (!now.startsWith("@")) return now
            val target = byId.values.firstOrNull { "@" + it.path == now } ?: return now
            now = target.value ?: return now
        }
        return now
    }

    companion object {
        private const val TABLE = 0x0002
        private const val STRINGS = 0x0001
        private const val PACKAGE = 0x0200
        private const val TYPE = 0x0201

        /** Reads [data], or returns null when it is not a resource table. Damaged parts are skipped. */
        fun parse(data: ByteArray): ResourceTable? {
            val bytes = Bytes(data)
            val table = bytes.chunk(0)?.takeIf { it.type == TABLE } ?: return null
            val found = HashMap<Int, Resource>()
            // Whether the value kept for a resource came from the default configuration, which wins.
            val fromDefault = HashSet<Int>()
            var values: StringPool? = null
            var at = table.body
            while (at < table.end) {
                val chunk = bytes.chunk(at) ?: break
                when (chunk.type) {
                    STRINGS -> if (values == null) values = StringPool(bytes, chunk)
                    PACKAGE -> runCatching { readPackage(bytes, chunk, values, found, fromDefault) }
                }
                at = chunk.end
            }
            return ResourceTable(found)
        }

        private fun readPackage(bytes: Bytes, pack: Chunk, values: StringPool?, found: HashMap<Int, Resource>, fromDefault: HashSet<Int>) {
            val packageId = bytes.i32(pack.start + 8)
            // After the id comes the package name (128 two-byte characters), then where the two pools are.
            val typePoolAt = pack.start + bytes.i32(pack.start + 12 + 256)
            val keyPoolAt = pack.start + bytes.i32(pack.start + 12 + 256 + 8)
            val types = bytes.chunk(typePoolAt)?.takeIf { it.type == STRINGS }?.let { StringPool(bytes, it) } ?: return
            val keys = bytes.chunk(keyPoolAt)?.takeIf { it.type == STRINGS }?.let { StringPool(bytes, it) } ?: return
            var at = pack.body
            while (at < pack.end) {
                val chunk = bytes.chunk(at) ?: break
                if (chunk.type == TYPE) runCatching { readType(bytes, chunk, packageId, types, keys, values, found, fromDefault) }
                at = chunk.end
            }
        }

        private fun readType(
            bytes: Bytes, chunk: Chunk, packageId: Int, types: StringPool, keys: StringPool, values: StringPool?,
            found: HashMap<Int, Resource>, fromDefault: HashSet<Int>,
        ) {
            val typeId = bytes.u8(chunk.start + 8)
            val flags = bytes.u8(chunk.start + 9)
            val count = bytes.i32(chunk.start + 12)
            val entries = chunk.start + bytes.i32(chunk.start + 16)
            // The configuration this block is for (language, screen, night…): all zero means "any", the default.
            val configAt = chunk.start + 20
            val configSize = bytes.i32(configAt)
            val default = (4 until configSize.coerceAtMost(chunk.headerSize - 20)).all { bytes.u8(configAt + it) == 0 }
            val typeName = types[typeId - 1].ifEmpty { "type$typeId" }
            val sparse = flags and 0x01 != 0
            val short = flags and 0x02 != 0

            fun entry(index: Int, offset: Int) {
                val at = entries + offset
                if (at + 8 > chunk.end) return
                val id = (packageId shl 24) or (typeId shl 16) or index
                val entryFlags = bytes.u16(at + 2)
                val value: String?
                val key: Int
                if (entryFlags and 0x0008 != 0) {
                    // The compact form: the name fits in the first two bytes and the value follows at once.
                    key = bytes.u16(at)
                    value = ResValue(entryFlags ushr 8, bytes.i32(at + 4)).text({ values?.get(it) ?: "" })
                } else {
                    key = bytes.i32(at + 4)
                    value = if (entryFlags and 0x0001 != 0) null else {
                        val v = at + bytes.u16(at)
                        if (v + 8 > chunk.end) null else ResValue(bytes.u8(v + 3), bytes.i32(v + 4)).text({ values?.get(it) ?: "" })
                    }
                }
                if (id in found && (id in fromDefault || !default)) return
                found[id] = Resource(id, typeName, keys[key].ifEmpty { "res_%08x".format(id) }, value)
                if (default) fromDefault.add(id)
            }

            val table = chunk.body
            if (sparse) {
                for (i in 0 until count) entry(bytes.u16(table + i * 4), bytes.u16(table + i * 4 + 2) * 4)
            } else if (short) {
                for (i in 0 until count) {
                    val offset = bytes.u16(table + i * 2)
                    if (offset != 0xFFFF) entry(i, offset * 4)
                }
            } else {
                for (i in 0 until count) {
                    val offset = bytes.i32(table + i * 4)
                    if (offset != -1) entry(i, offset)
                }
            }
        }
    }
}
