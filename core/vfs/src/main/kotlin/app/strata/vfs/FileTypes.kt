package app.strata.vfs

/** The groups the home screen sorts files into. */
enum class Category(val label: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    APPS("Installation files"),
    ARCHIVES("Archives"),
}

/** Which extensions count as which kind of file. Extensions are lower case, without the dot. */
object FileTypes {
    val images = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "tiff", "raw", "dng")
    val videos = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "flv", "wmv")
    val audio = setOf("mp3", "flac", "ogg", "opus", "wav", "m4a", "aac", "wma", "mid", "amr")
    val documents = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "rtf", "epub", "md", "csv")
    val archives = setOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz", "zst", "tzst", "lz4", "deb", "cpio", "tgz", "iso", "jar")
    val apps = setOf("apk", "apks", "xapk", "apkm", "aab")
    val code = setOf(
        "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "h", "cpp", "hpp", "cs", "go", "rs", "rb", "php",
        "html", "css", "xml", "json", "yaml", "yml", "toml", "sh", "bat", "sql", "gradle", "lua", "dart", "swift",
    )

    /** The home category for a file with this extension, or null if it belongs to none. */
    fun category(extension: String): Category? = when (extension) {
        in images -> Category.IMAGES
        in videos -> Category.VIDEOS
        in audio -> Category.AUDIO
        in documents -> Category.DOCUMENTS
        in apps -> Category.APPS
        in archives -> Category.ARCHIVES
        else -> null
    }
}
