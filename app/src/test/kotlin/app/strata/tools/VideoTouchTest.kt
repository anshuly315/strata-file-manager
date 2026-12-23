package app.strata.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoTouchTest {
    @Test fun `a swipe seeks sideways, and changes light or sound up and down`() {
        assertEquals(VideoSwipe.SEEK, VideoTouch.swipe(30f, 10f, 100f, 1000f))
        assertEquals(VideoSwipe.BRIGHTNESS, VideoTouch.swipe(5f, -30f, 100f, 1000f))
        assertEquals(VideoSwipe.VOLUME, VideoTouch.swipe(5f, -30f, 900f, 1000f))
    }

    @Test fun `seeking stays inside the video`() {
        assertEquals(55_000, VideoTouch.seek(10_000, 0.5f, 600_000))
        assertEquals(0, VideoTouch.seek(10_000, -1f, 600_000))
        assertEquals(20_000, VideoTouch.seek(10_000, 1f, 20_000))
        assertEquals(0, VideoTouch.seek(0, 1f, 0))
    }

    @Test fun `only a place in the middle of a long video is kept`() {
        assertEquals(0, VideoTouch.placeToKeep(20_000, 40_000))
        assertEquals(0, VideoTouch.placeToKeep(2_000, 600_000))
        assertEquals(0, VideoTouch.placeToKeep(595_000, 600_000))
        assertEquals(300_000, VideoTouch.placeToKeep(300_000, 600_000))
    }

    @Test fun `places are kept, moved and forgotten`() {
        var places = VideoPlaces.with(emptyMap(), "/a|b.mp4", 5000)
        assertEquals(5000, VideoPlaces.read(VideoPlaces.write(places))["/a|b.mp4"])
        places = VideoPlaces.with(places, "/a|b.mp4", 0)
        assertEquals(emptyMap<String, Int>(), places)
        for (i in 0..VideoPlaces.KEPT) places = VideoPlaces.with(places, "/v$i", 6000)
        assertEquals(VideoPlaces.KEPT, places.size)
        assertEquals(null, places["/v0"])
    }
}
