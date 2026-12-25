package app.strata.tools

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/** The kinds of code the editor colours, chosen by the file's ending. */
enum class CodeKind { C_LIKE, JSON, MARKUP, HASH, CSS, SQL, NONE;

    companion object {
        fun of(name: String): CodeKind = when (name.substringAfterLast('.', "").lowercase()) {
            "kt", "kts", "java", "js", "mjs", "cjs", "ts", "tsx", "jsx", "c", "h", "cpp", "cc", "hpp", "cs", "go", "rs", "swift", "dart", "gradle", "groovy", "scala", "php" -> C_LIKE
            "json", "jsonc", "json5", "geojson" -> JSON
            "xml", "html", "htm", "svg", "xhtml", "plist", "xsl", "kml", "gpx" -> MARKUP
            "py", "sh", "bash", "zsh", "yaml", "yml", "toml", "ini", "conf", "cfg", "properties", "prop", "rb", "pl", "r", "env", "gitignore", "mk", "dockerfile" -> HASH
            "css", "scss", "less" -> CSS
            "sql" -> SQL
            else -> NONE
        }
    }
}

/** The colours for each kind of token, picked to read on a dark or a light background. */
class CodePalette(val comment: Color, val string: Color, val number: Color, val keyword: Color, val tag: Color, val attribute: Color, val key: Color) {
    /** The same colours, each passed through [fit] so that it reads on the page it is shown on. */
    fun fitted(fit: (Color) -> Color) =
        CodePalette(fit(comment), fit(string), fit(number), fit(keyword), fit(tag), fit(attribute), fit(key))

    companion object {
        val dark = CodePalette(Color(0xFF7F8C98), Color(0xFFA5D6A7), Color(0xFFFFCC80), Color(0xFFCE93D8), Color(0xFF81D4FA), Color(0xFFFFE082), Color(0xFF90CAF9))
        val light = CodePalette(Color(0xFF6A737D), Color(0xFF2E7D32), Color(0xFFB45309), Color(0xFF7B1FA2), Color(0xFF0369A1), Color(0xFF9A6700), Color(0xFF1D4ED8))
    }
}

private val C_KEYWORDS = setOf(
    "abstract", "as", "async", "await", "break", "case", "catch", "class", "const", "continue", "data", "default", "defer", "do", "else",
    "enum", "export", "extends", "false", "final", "finally", "fn", "for", "fun", "func", "function", "go", "if", "impl", "implements",
    "import", "in", "interface", "is", "let", "match", "mod", "mut", "namespace", "new", "null", "nil", "object", "open", "override", "package",
    "private", "protected", "pub", "public", "return", "sealed", "self", "static", "struct", "super", "suspend", "switch", "this", "throw",
    "throws", "trait", "true", "try", "type", "typeof", "use", "val", "var", "void", "when", "where", "while", "yield", "int", "long",
    "float", "double", "char", "bool", "boolean", "string", "String", "Int", "Long", "Boolean", "Unit", "lateinit", "companion", "internal",
    "inline", "operator", "undefined", "elif", "until",
)
private val HASH_KEYWORDS = setOf(
    "and", "as", "assert", "break", "case", "class", "continue", "def", "del", "do", "done", "elif", "else", "esac", "except", "export",
    "False", "fi", "finally", "for", "from", "function", "global", "if", "import", "in", "is", "lambda", "local", "None", "not", "or",
    "pass", "raise", "return", "then", "True", "try", "while", "with", "yield", "true", "false", "null", "yes", "no", "on", "off", "echo",
)
private val SQL_KEYWORDS = setOf(
    "select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create", "table", "drop", "alter", "add", "index",
    "join", "left", "right", "inner", "outer", "on", "and", "or", "not", "null", "is", "as", "order", "by", "group", "having", "limit",
    "primary", "key", "foreign", "references", "default", "unique", "distinct", "union", "all", "case", "when", "then", "else", "end",
    "integer", "text", "real", "blob", "varchar", "int", "begin", "commit", "view", "trigger", "exists", "in", "like", "asc", "desc",
)

/** One coloured stretch of the text. */
data class CodeSpan(val start: Int, val end: Int, val style: SpanStyle)

/** Finds the coloured stretches in [text]. Kept simple: a quick scan, not a full parser. */
fun codeSpans(text: CharSequence, kind: CodeKind, p: CodePalette): List<CodeSpan> {
    if (kind == CodeKind.NONE) return emptyList()
    val out = ArrayList<CodeSpan>()
    val comment = SpanStyle(color = p.comment, fontStyle = FontStyle.Italic)
    val string = SpanStyle(color = p.string)
    val number = SpanStyle(color = p.number)
    val keyword = SpanStyle(color = p.keyword, fontWeight = FontWeight.SemiBold)
    val n = text.length
    var i = 0
    fun add(s: Int, e: Int, st: SpanStyle) { if (e > s) out += CodeSpan(s, e, st) }
    fun quoted(q: Char): Int { // returns end index after the closing quote (or line end)
        var j = i + 1
        while (j < n) {
            val c = text[j]
            if (c == '\\') { j += 2; continue }
            if (c == q) return j + 1
            if (c == '\n' && q != '`') return j
            j++
        }
        return n
    }
    if (kind == CodeKind.MARKUP) {
        val tag = SpanStyle(color = p.tag)
        val attr = SpanStyle(color = p.attribute)
        while (i < n) {
            if (text.startsWith("<!--", i)) {
                val e = text.indexOf("-->", i).let { if (it < 0) n else it + 3 }
                add(i, e, comment); i = e; continue
            }
            if (text[i] == '<') {
                var j = i + 1
                if (j < n && (text[j] == '/' || text[j] == '?' || text[j] == '!')) j++
                while (j < n && (text[j].isLetterOrDigit() || text[j] in ":-_.")) j++
                add(i, j, tag)
                i = j
                while (i < n && text[i] != '>') {
                    val c = text[i]
                    when {
                        c == '"' || c == '\'' -> { val e = quoted(c); add(i, e, string); i = e }
                        c.isLetter() -> { var j2 = i; while (j2 < n && (text[j2].isLetterOrDigit() || text[j2] in ":-_.")) j2++; add(i, j2, attr); i = j2 }
                        else -> i++
                    }
                }
                if (i < n) { add(i, i + 1, tag); i++ }
                continue
            }
            i++
        }
        return out
    }
    val key = SpanStyle(color = p.key)
    val words = when (kind) {
        CodeKind.C_LIKE -> C_KEYWORDS
        CodeKind.HASH -> HASH_KEYWORDS
        CodeKind.SQL -> SQL_KEYWORDS
        CodeKind.JSON -> setOf("true", "false", "null")
        else -> emptySet()
    }
    var lineStart = true
    while (i < n) {
        val c = text[i]
        val slashComments = kind == CodeKind.C_LIKE || kind == CodeKind.CSS || kind == CodeKind.JSON
        when {
            c == '\n' -> { lineStart = true; i++; continue }
            slashComments && c == '/' && i + 1 < n && text[i + 1] == '/' && kind != CodeKind.CSS -> {
                val e = text.indexOf('\n', i).let { if (it < 0) n else it }; add(i, e, comment); i = e
            }
            slashComments && c == '/' && i + 1 < n && text[i + 1] == '*' -> {
                val e = text.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }; add(i, e, comment); i = e
            }
            kind == CodeKind.HASH && (c == '#' || (c == ';' && lineStart)) -> {
                val e = text.indexOf('\n', i).let { if (it < 0) n else it }; add(i, e, comment); i = e
            }
            kind == CodeKind.SQL && c == '-' && i + 1 < n && text[i + 1] == '-' -> {
                val e = text.indexOf('\n', i).let { if (it < 0) n else it }; add(i, e, comment); i = e
            }
            c == '"' || c == '\'' || (c == '`' && kind == CodeKind.C_LIKE) -> {
                val e = quoted(c)
                // In JSON, a string followed by ':' is a key.
                var k = e
                while (k < n && (text[k] == ' ' || text[k] == '\t')) k++
                add(i, e, if (kind == CodeKind.JSON && k < n && text[k] == ':') key else string)
                i = e
            }
            c.isDigit() && (i == 0 || !(text[i - 1].isLetterOrDigit() || text[i - 1] == '_')) -> {
                var j = i
                while (j < n && (text[j].isLetterOrDigit() || text[j] == '.' || text[j] == '_')) j++
                add(i, j, number); i = j
            }
            c.isLetter() || c == '_' || c == '@' -> {
                var j = i + 1
                while (j < n && (text[j].isLetterOrDigit() || text[j] == '_' || text[j] == '-' && kind == CodeKind.CSS)) j++
                val word = text.subSequence(i, j).toString()
                when {
                    c == '@' -> add(i, j, keyword)
                    word in words || (kind == CodeKind.SQL && word.lowercase() in words) -> add(i, j, keyword)
                    // "key:" or "key =" at the start of a line in YAML, TOML, INI and properties files.
                    kind == CodeKind.HASH && lineStart && j < n && (text[j] == ':' || text[j] == '=' || text[j] == ' ' && text.getOrNull(j + 1) == '=') -> add(i, j, key)
                    kind == CodeKind.CSS && j < n && text[j] == ':' -> add(i, j, key)
                }
                i = j
            }
            else -> i++
        }
        if (c != ' ' && c != '\t') lineStart = false
    }
    return out
}

/** Colours code as it is shown, without changing the text itself. Off for very big files, to stay quick. */
class CodeColouring(private val kind: CodeKind, private val palette: CodePalette) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        if (length > MAX_CHARS) return
        for (span in codeSpans(asCharSequence(), kind, palette)) {
            addStyle(span.style, span.start, span.end)
        }
    }

    companion object {
        const val MAX_CHARS = 300_000
    }
}
