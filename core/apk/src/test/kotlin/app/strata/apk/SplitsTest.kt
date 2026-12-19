package app.strata.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SplitsTest {
    private fun part(split: String, bytes: Long = 10) = SplitPart(if (split.isEmpty()) "base.apk" else "$split.apk", split, bytes)
    private val phone = SplitDevice(listOf("arm64-v8a", "armeabi-v7a", "armeabi"), dpi = 450, languages = listOf("en-IN", "hi-IN"))

    @Test fun sortsByName() {
        assertEquals(SplitKind.BASE, Splits.kindOf(""))
        assertEquals(SplitKind.ABI, Splits.kindOf("config.arm64_v8a"))
        assertEquals(SplitKind.DENSITY, Splits.kindOf("config.xxhdpi"))
        assertEquals(SplitKind.LANGUAGE, Splits.kindOf("config.de"))
        assertEquals(SplitKind.LANGUAGE, Splits.kindOf("config.pt_BR"))
        assertEquals(SplitKind.FEATURE, Splits.kindOf("feature_camera"))
        assertEquals(SplitKind.DENSITY, Splits.kindOf("feature_camera.config.hdpi"))
    }

    @Test fun guessesFromFileNames() {
        assertEquals("", Splits.fromName("base.apk"))
        assertEquals("config.arm64_v8a", Splits.fromName("split_config.arm64_v8a.apk"))
        assertEquals("config.en", Splits.fromName("config.en.apk"))
        assertEquals("feature_camera", Splits.fromName("split_feature_camera.apk"))
    }

    @Test fun picksWhatThePhoneNeeds() {
        val parts = listOf(
            part("", 100), part("config.arm64_v8a"), part("config.armeabi_v7a"), part("config.x86_64"),
            part("config.hdpi"), part("config.xxhdpi"), part("config.xxxhdpi"),
            part("config.en"), part("config.hi"), part("config.de"), part("feature_camera"),
        )
        val choice = Splits.choose(parts, phone)
        assertNull(choice.problem)
        assertEquals(
            setOf("", "config.arm64_v8a", "config.xxhdpi", "config.en", "config.hi", "feature_camera"),
            choice.install.map { it.split }.toSet(),
        )
        assertEquals(5, choice.leftOut.size)
    }

    @Test fun fallsBackWhenNothingMatches() {
        val choice = Splits.choose(
            listOf(part("", 100), part("config.ldpi"), part("config.mdpi"), part("config.fr"), part("config.en")),
            SplitDevice(listOf("arm64-v8a"), dpi = 640, languages = listOf("ja")),
        )
        assertEquals(setOf("", "config.mdpi", "config.en"), choice.install.map { it.split }.toSet())
    }

    @Test fun saysWhenNoProcessorFits() {
        val choice = Splits.choose(listOf(part("", 100), part("config.x86"), part("config.x86_64")), phone)
        assertNotNull(choice.problem)
    }

    @Test fun featureConfigsAreChosenPerFeature() {
        val choice = Splits.choose(
            listOf(part("", 100), part("config.xxhdpi"), part("cam"), part("cam.config.xxhdpi"), part("cam.config.hdpi")),
            phone,
        )
        assertEquals(setOf("", "config.xxhdpi", "cam", "cam.config.xxhdpi"), choice.install.map { it.split }.toSet())
    }
}
