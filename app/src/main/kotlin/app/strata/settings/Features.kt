package app.strata.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * A part of Strata that can be switched off, so the app holds only what its owner uses. A viewer that is off
 * hands its files to another app; a tool that is off is gone from Home, the side panel and the menus.
 */
enum class Feature(val label: String, val note: String, val group: String) {
    PHOTOS("Photo viewer", "Pictures, slide show, editing", OPENING),
    VIDEOS("Video player", "", OPENING),
    MUSIC("Music player", "Songs, playlists, equaliser", OPENING),
    PDF("PDF viewer", "", OPENING),
    BOOKS("Book readers", "EPUB books and comics", OPENING),
    TEXT("Text editor", "Text, code, Markdown, tables", OPENING),
    WEB("Web page viewer", "HTML files", OPENING),
    DATABASES("Database viewer", "", OPENING),
    FONTS("Font viewer", "", OPENING),
    APK("App file details", "What is inside an APK, before installing", OPENING),

    CLEANUP("Clean up", "Free up space", TOOLS),
    ANALYSER("Analyser", "Space by folder", TOOLS),
    APPS("Installed apps", "Back up, remove", TOOLS),
    VAULT("Vault", "Locked files", TOOLS),
    SHARING("Share this phone", "Web, FTP, SFTP, Windows", TOOLS),
    LOCALSEND("LocalSend", "To and from nearby devices", TOOLS),
    CAST("Play on a TV", "Films, songs and photos over Wi-Fi", TOOLS),
    LOCKED("Encrypted folders", "Cryptomator, gocryptfs, EncFS", TOOLS),
    NETWORK("Network", "Cloud drives and servers", TOOLS),
    COMPARE("Compare", "Files or folders", TOOLS),
    JOIN_PDF("Join PDFs", "", TOOLS),
    AI_NAMES("AI names", "Suggest names", TOOLS),
    ELEVATED("Elevated access", "Root and Shizuku", TOOLS),
    TERMINAL("Terminal and Logcat", "", TOOLS),
}

private const val OPENING = "Opening files"
private const val TOOLS = "Tools"

object Features {
    /** The features switched off. Everything is on until its owner says otherwise. */
    var off by mutableStateOf(emptySet<Feature>())
        private set

    fun on(feature: Feature): Boolean = feature !in off

    fun load(context: Context) {
        off = read(prefs(context).getString("features.off", "").orEmpty())
    }

    fun set(context: Context, feature: Feature, on: Boolean) {
        off = if (on) off - feature else off + feature
        prefs(context).edit().putString("features.off", write(off)).apply()
    }

    /** A name this version doesn't know (a feature taken out since) is passed over. */
    fun read(saved: String): Set<Feature> =
        saved.split('|').mapNotNull { name -> Feature.entries.firstOrNull { it.name == name } }.toSet()

    fun write(off: Set<Feature>): String = off.sortedBy { it.ordinal }.joinToString("|") { it.name }

    private fun prefs(context: Context) = context.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE)
}
