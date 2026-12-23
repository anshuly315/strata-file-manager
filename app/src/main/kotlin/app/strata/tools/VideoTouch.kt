package app.strata.tools

import android.content.Context

/** What a swipe over the video does, decided once by where and how it starts. */
enum class VideoSwipe { SEEK, BRIGHTNESS, VOLUME }

/** The arithmetic of the video player's touches, apart from the screen so it can be tested. */
object VideoTouch {
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

    /** How far a double tap goes. */
    const val JUMP_MS = 10_000

    /** Sideways seeks; up and down changes brightness on the left half and volume on the right. */
    fun swipe(dx: Float, dy: Float, startX: Float, width: Float): VideoSwipe = when {
        kotlin.math.abs(dx) >= kotlin.math.abs(dy) -> VideoSwipe.SEEK
        startX < width / 2 -> VideoSwipe.BRIGHTNESS
        else -> VideoSwipe.VOLUME
    }

    /** Where a sideways swipe over [part] of the width leads: the whole width is 90 s, or a short video's full length. */
    fun seek(from: Int, part: Float, length: Int): Int =
        (from + part * minOf(length, 90_000)).toInt().coerceIn(0, length.coerceAtLeast(0))

    /** A level from 0 to 1 after an upward swipe over [part] of the height. */
    fun level(from: Float, part: Float): Float = (from + part * 1.2f).coerceIn(0f, 1f)

    /** The place worth coming back to: not the first seconds, nor the end, nor in a short clip. 0 means the start. */
    fun placeToKeep(position: Int, length: Int): Int =
        if (length < 60_000 || position < 5_000 || position > length - 10_000) 0 else position
}

/** Where each video was left, for the last [KEPT] of them. */
object VideoPlaces {
    const val KEPT = 100

    fun read(saved: String): LinkedHashMap<String, Int> {
        val places = LinkedHashMap<String, Int>()
        for (line in saved.split('\n')) {
            val at = line.substringBefore('|').toIntOrNull() ?: continue
            places[line.substringAfter('|')] = at
        }
        return places
    }

    /** [path] goes to the end as the newest; the oldest fall off. A place of 0 forgets it. */
    fun with(places: Map<String, Int>, path: String, at: Int): Map<String, Int> {
        val next = LinkedHashMap(places)
        next.remove(path)
        if (at > 0 && '\n' !in path) next[path] = at
        while (next.size > KEPT) next.remove(next.keys.first())
        return next
    }

    fun write(places: Map<String, Int>): String = places.entries.joinToString("\n") { "${it.value}|${it.key}" }

    fun get(context: Context, path: String): Int = read(prefs(context).getString("places", "").orEmpty())[path] ?: 0

    fun keep(context: Context, path: String, at: Int) {
        val places = read(prefs(context).getString("places", "").orEmpty())
        prefs(context).edit().putString("places", write(with(places, path, at))).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("video", Context.MODE_PRIVATE)
}
