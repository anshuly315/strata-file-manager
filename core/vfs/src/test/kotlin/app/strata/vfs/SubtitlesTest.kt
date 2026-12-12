package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitlesTest {
    @Test
    fun subRip() {
        val srt = "﻿1\r\n00:00:01,000 --> 00:00:02,500\r\n<i>Hello</i> there\r\n\r\n2\r\n00:00:03,000 --> 00:00:04,000\r\nLine one\r\nLine two\r\n"
        val cues = Subtitles.parse(srt, "srt")
        assertEquals(listOf(Cue(1000, 2500, "Hello there"), Cue(3000, 4000, "Line one\nLine two")), cues)
        assertNull(Subtitles.at(cues, 999))
        assertEquals("Hello there", Subtitles.at(cues, 1000))
        assertNull(Subtitles.at(cues, 2700))
        assertEquals("Line one\nLine two", Subtitles.at(cues, 3999))
    }

    @Test
    fun webVtt() {
        val vtt = "WEBVTT\n\nNOTE a note\n\nintro\n00:01.000 --> 00:02.000 align:start\nHi &amp; bye\n\n01:00:00.000 --> 01:00:01.000\n<v Roger>Late</v>\n"
        val cues = Subtitles.parse(vtt, "vtt")
        assertEquals(listOf(Cue(1000, 2000, "Hi & bye"), Cue(3_600_000, 3_601_000, "Late")), cues)
    }

    @Test
    fun subStation() {
        val ass = """
            [Script Info]
            Title: x
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.50,0:00:03.00,Default,,0,0,0,,{\i1}Hello,{\i0} world\Nagain
        """.trimIndent()
        assertEquals(listOf(Cue(1500, 3000, "Hello, world\nagain")), Subtitles.parse(ass, "ass"))
    }

    @Test
    fun overlappingCuesShowTogether() {
        val cues = listOf(Cue(0, 10_000, "Long"), Cue(2000, 3000, "Short"))
        assertEquals("Long\nShort", Subtitles.at(cues, 2500))
        assertEquals("Long", Subtitles.at(cues, 5000))
    }

    @Test
    fun findsSubtitlesBesideTheVideo() {
        val names = listOf("Film.mkv", "Film.en.srt", "Film.srt", "Other.srt", "Film.txt", "film_hindi.vtt")
        assertEquals(listOf("Film.srt", "Film.en.srt", "film_hindi.vtt"), Subtitles.matching("Film.mkv", names))
    }
}
