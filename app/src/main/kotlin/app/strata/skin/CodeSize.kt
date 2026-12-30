package app.strata.skin

import androidx.compose.ui.unit.sp

/**
 * Sizes of text in fixed-width letters, where a screen shows as much as it can: a log, a terminal, the bytes of a file.
 * Everything else takes its size from MaterialTheme.typography. Never below 11.
 */
object CodeSize {
    /** Line numbers beside a text. */
    val NUMBER = 11.sp
    /** A log's lines, with the room between them. */
    val LOG = 11.5.sp
    val LOG_LINE = 15.sp
    /** What a command printed. */
    val OUTPUT = 12.5.sp
    val OUTPUT_LINE = 17.sp
    /** A command or an address among other words. */
    val SMALL = 12.sp
    /** Text and code to read. */
    val TEXT = 13.sp
    /** Single bytes, which are tapped. */
    val BYTE = 14.sp
}
