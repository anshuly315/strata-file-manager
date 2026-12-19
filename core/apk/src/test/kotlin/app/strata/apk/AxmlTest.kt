package app.strata.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Read against a small real APK made with the Android SDK's own tool (see the fixture's source in the test notes). */
class AxmlTest {
    private fun bytes(name: String) = javaClass.getResourceAsStream("/$name")!!.readBytes()
    private val table = ResourceTable.parse(bytes("fixture-resources.arsc"))!!
    private val root = Axml.parse(bytes("fixture-manifest.bin")) { table.name(it) }!!

    @Test fun readsTheManifestsOwnFacts() {
        assertEquals("manifest", root.name)
        assertEquals("dev.example.fixture", root.attr("package"))
        assertEquals("42", root.attr("versionCode"))
        assertEquals("1.4.2", root.attr("versionName"))
        val sdk = root.all("uses-sdk").single()
        assertEquals("24", sdk.attr("minSdkVersion"))
        assertEquals("35", sdk.attr("targetSdkVersion"))
    }

    @Test fun readsPermissionsAndComponents() {
        assertEquals(
            listOf("android.permission.INTERNET", "android.permission.CAMERA", "android.permission.WRITE_EXTERNAL_STORAGE"),
            root.all("uses-permission").map { it.attr("name") },
        )
        assertEquals("28", root.all("uses-permission")[2].attr("maxSdkVersion"))
        val app = root.all("application").single()
        assertEquals("true", app.attr("debuggable"))
        assertEquals("false", app.attr("allowBackup"))
        assertEquals(listOf(".MainActivity", "dev.example.fixture.ui.Second"), app.all("activity").map { it.attr("name") })
        assertEquals("true", app.all("activity")[0].attr("exported"))
        assertEquals("android.intent.action.MAIN", app.all("activity")[0].all("intent-filter").single().all("action").single().attr("name"))
        assertEquals("android.permission.BIND_JOB_SERVICE", app.all("service").single().attr("permission"))
        assertEquals("dev.example.fixture.files", app.all("provider").single().attr("authorities"))
        assertEquals("hello & <world>", app.all("meta-data").single().attr("value"))
    }

    @Test fun namesAReferenceFromTheResourceTable() {
        val label = root.all("application").single().attr("label")
        assertEquals("@string/app_name", label)
        assertEquals("Fixture App", table.resolve(label!!))
        assertEquals("plain", table.resolve("plain"))
        // Without a table the number is still shown.
        val bare = Axml.parse(bytes("fixture-manifest.bin"))!!
        assertTrue(bare.all("application").single().attr("label")!!.startsWith("@0x7f"))
    }

    @Test fun writesXmlThatReadsLikeTheSource() {
        val text = Axml.text(root)
        assertTrue(text.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<manifest"))
        assertTrue(text.contains("xmlns:android=\"http://schemas.android.com/apk/res/android\""))
        assertTrue(text.contains("<uses-permission android:name=\"android.permission.INTERNET\" />"))
        assertTrue(text.contains("android:value=\"hello &amp; &lt;world&gt;\""))
        assertTrue(text.trimEnd().endsWith("</manifest>"))
    }

    @Test fun theBuiltInAttributeNumbersMatchARealManifest() {
        // The fixture keeps its names, so every number its map gives can be checked against the name beside it.
        val data = bytes("fixture-manifest.bin")
        val b = Bytes(data)
        var at = 8
        var pool: StringPool? = null
        var checked = 0
        while (at < data.size) {
            val chunk = b.chunk(at)!!
            if (chunk.type == 0x0001) pool = StringPool(b, chunk)
            if (chunk.type == 0x0180) {
                for (i in 0 until (chunk.size - chunk.headerSize) / 4) {
                    val known = AndroidAttrs.name(b.i32(chunk.body + i * 4)) ?: continue
                    assertEquals(pool!![i], known)
                    checked++
                }
            }
            at = chunk.end
        }
        assertTrue("checked $checked", checked >= 12)
    }

    @Test fun readsTheResourceTable() {
        val byPath = table.all.associateBy { it.path }
        assertEquals("Fixture App", byPath["string/app_name"]?.value)
        assertEquals("Hello there", byPath["string/hello"]?.value)
        assertEquals("#ff3366", byPath["color/brand"]?.value?.lowercase()?.replace("#ffff3366", "#ff3366"))
        assertEquals("true", byPath["bool/flag"]?.value)
        assertEquals("42", byPath["integer/answer"]?.value)
        assertEquals(0x7f, byPath["string/app_name"]!!.id ushr 24)
    }

    @Test fun refusesWhatIsNotBinaryXml() {
        assertNull(Axml.parse("<manifest/>".toByteArray()))
        assertNull(ResourceTable.parse(ByteArray(4)))
        assertFalse(Axml.isBinary("<?xml".toByteArray()))
        assertTrue(Axml.isBinary(bytes("fixture-manifest.bin")))
        // A file cut short gives what it can and does not throw.
        val half = bytes("fixture-manifest.bin").let { it.copyOf(it.size / 2) }
        assertNotNull(runCatching { Axml.parse(half) }.getOrThrow().let { true })
    }
}
