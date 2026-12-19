package app.strata.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ApkAdviceTest {
    private val facts = File.createTempFile("fixture", ".apk").let { file ->
        file.deleteOnExit()
        file.writeBytes(ApkAdviceTest::class.java.getResourceAsStream("/fixture.apk")!!.readBytes())
        ApkFacts.read(file)
    }
    private val phone = Device(35, listOf("arm64-v8a", "armeabi-v7a"))
    private fun notes(abis: List<String> = emptyList(), device: Device = phone, signer: String? = "AA", installed: String? = null) =
        ApkAdvice.notes(facts, abis, device, signer, installed)

    @Test fun aSignedFittingApkOnlyGetsTheMildNotes() {
        val notes = notes()
        assertTrue(notes.none { it.stops })
        // The fixture is a debug build, allows plain web traffic, and has a receiver open to all
        // (its open service asks for a permission, so it does not count).
        assertEquals(3, notes.size)
        assertTrue(notes.any { "debug build" in it.text })
        assertTrue(notes.any { it.text.startsWith("One of its parts") })
    }

    @Test fun whatStopsAnInstallIsSaid() {
        assertTrue(notes(signer = null).first().let { it.stops && "isn't signed" in it.text })
        assertTrue(notes(installed = "BB").any { it.stops && "different key" in it.text })
        assertTrue(notes(installed = "AA").none { it.stops })
        assertTrue(notes(device = Device(21, phone.abis)).any { it.stops && "newer Android" in it.text })
        assertTrue(notes(abis = listOf("x86")).any { it.stops && "x86" in it.text })
        assertTrue(notes(abis = listOf("x86", "arm64-v8a")).none { it.stops })
    }
}
