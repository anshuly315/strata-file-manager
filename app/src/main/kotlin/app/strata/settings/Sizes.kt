package app.strata.settings

import android.content.Context
import android.text.format.Formatter
import java.util.Locale

/**
 * File sizes in words, in the units chosen in Settings: thousands as Android counts (1 MB = 1,000,000
 * bytes) or 1024s as Windows counts (1 MB = 1,048,576 bytes).
 */
object Sizes {
    private val units = listOf("B", "KB", "MB", "GB", "TB", "PB")

    fun short(context: Context, bytes: Long): String =
        if (AppSettings.binarySizes) binary(bytes) else Formatter.formatShortFileSize(context, bytes)

    fun long(context: Context, bytes: Long): String =
        if (AppSettings.binarySizes) binary(bytes) else Formatter.formatFileSize(context, bytes)

    /** 1024-based, with one decimal under 10 and none above, as Explorer shows. */
    fun binary(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
        return if (value < 10) String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
        else String.format(Locale.getDefault(), "%.0f %s", value, units[unit])
    }
}
