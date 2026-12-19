package app.strata.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkFactsTest {
    private fun fixture(): File = File.createTempFile("fixture", ".apk").apply {
        deleteOnExit()
        writeBytes(ApkFactsTest::class.java.getResourceAsStream("/fixture.apk")!!.readBytes())
    }

    @Test fun readsARealApk() {
        val facts = ApkFacts.read(fixture())
        val m = facts.manifest!!
        assertEquals("dev.example.fixture", m.packageName)
        assertEquals(42L, m.versionCode)
        assertEquals("1.4.2", m.versionName)
        assertEquals(24, m.minSdk)
        assertEquals(35, m.targetSdk)
        assertEquals("Fixture App", facts.label)
        assertTrue(m.debuggable)
        assertFalse(m.allowBackup)
        assertTrue(m.cleartextTraffic)
        assertEquals(3, m.permissions.size)
        // The camera is asked for but not required.
        assertEquals(emptyList<String>(), m.requiredFeatures)
        assertNull(m.split)
        assertTrue(facts.manifestXml!!.contains("android:label=\"@string/app_name\""))
        assertEquals(0, facts.dexFiles)
        assertEquals(emptyList<String>(), facts.abis)
        // Unsigned: the SDK tool only packs it.
        assertFalse(facts.signing.any)
        assertEquals(listOf("Resources"), facts.groups.map { it.label })
    }

    @Test fun componentsGetFullNamesAndTheirOpenness() {
        val parts = ApkFacts.read(fixture()).manifest!!.components
        assertEquals(
            listOf("dev.example.fixture.MainActivity", "dev.example.fixture.ui.Second", "dev.example.fixture.Sync", "dev.example.fixture.Boot", "dev.example.fixture.Files"),
            parts.map { it.name },
        )
        assertEquals(listOf(true, false, true, true, false), parts.map { it.exported })
        assertTrue(parts[0].launcher)
        assertEquals("android.permission.BIND_JOB_SERVICE", parts[2].permission)
        assertEquals(listOf("android.intent.action.BOOT_COMPLETED"), parts[3].actions)
        assertEquals(Component.Kind.PROVIDER, parts[4].kind)
    }

    @Test fun contentsAreSortedIntoGroups() {
        assertEquals("Code", ApkFacts.groupOf("classes2.dex"))
        assertEquals("Assets", ApkFacts.groupOf("assets/x/classes.dex"))
        assertEquals("Native libraries", ApkFacts.groupOf("lib/arm64-v8a/libx.so"))
        assertEquals("Resources", ApkFacts.groupOf("res/drawable/a.png"))
        assertEquals("Signature", ApkFacts.groupOf("META-INF/CERT.RSA"))
        assertEquals("Other", ApkFacts.groupOf("META-INF/services/x"))
    }

    @Test fun recognisesToolkitsAndPackersByTheirFiles() {
        val flutter = listOf("lib/arm64-v8a/libflutter.so", "lib/arm64-v8a/libapp.so", "kotlin/kotlin.kotlin_builtins")
        assertEquals(listOf("Flutter", "Kotlin"), Recognise.madeWith(flutter))
        assertEquals(emptyList<String>(), Recognise.protection(flutter))
        assertEquals(listOf("360 Jiagu"), Recognise.protection(listOf("assets/libjiagu.so", "classes.dex")))
        assertEquals(listOf("Play Integrity protection (pairip)"), Recognise.protection(listOf("lib/arm64-v8a/libpairipcore.so")))
    }

    @Test fun countsCodeFilesAbisAndV1Signing() {
        // A zip shaped like an APK: two code files whose headers give 100 and 23 methods, and the v1 files.
        val file = File.createTempFile("shaped", ".apk").apply { deleteOnExit() }
        fun dex(methods: Int) = ByteArray(112).also { java.nio.ByteBuffer.wrap(it).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(88, methods) }
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, data) in listOf(
                "classes.dex" to dex(100), "classes2.dex" to dex(23),
                "lib/arm64-v8a/libx.so" to ByteArray(10), "lib/armeabi-v7a/libx.so" to ByteArray(10),
                "META-INF/CERT.SF" to ByteArray(1), "META-INF/CERT.RSA" to ByteArray(1),
            )) {
                zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry()
            }
        }
        val facts = ApkFacts.read(file)
        assertEquals(2, facts.dexFiles)
        assertEquals(123, facts.methods)
        assertEquals(listOf("arm64-v8a", "armeabi-v7a"), facts.abis)
        assertTrue(facts.signing.v1)
        assertFalse(facts.signing.v2)
        assertNull(facts.manifest)
        assertEquals(listOf("Code", "Native libraries", "Signature"), facts.groups.map { it.label })
    }
}
