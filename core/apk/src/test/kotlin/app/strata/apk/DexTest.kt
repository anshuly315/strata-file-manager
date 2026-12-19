package app.strata.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DexTest {
    /** A minimal DEX file: a header, string, type and class tables, and the strings. Enough for the reader. */
    private fun dex(classes: List<Pair<String, String?>>, flags: Int = 1): ByteArray {
        val descriptors = (classes.map { it.first } + classes.mapNotNull { it.second }).distinct()
        val stringsAt = 0x70
        val typesAt = stringsAt + 4 * descriptors.size
        val classesAt = typesAt + 4 * descriptors.size
        val dataAt = classesAt + 32 * classes.size
        val data = ByteArrayOutputStream()
        val stringOffsets = descriptors.map { d ->
            val off = dataAt + data.size()
            data.write(d.length) // ULEB128, one byte for short names
            data.write(d.toByteArray())
            data.write(0)
            off
        }
        val out = ByteBuffer.allocate(dataAt + data.size()).order(ByteOrder.LITTLE_ENDIAN)
        out.put("dex\n035\u0000".toByteArray())
        out.putInt(0x38, descriptors.size); out.putInt(0x3C, stringsAt)
        out.putInt(0x40, descriptors.size); out.putInt(0x44, typesAt)
        out.putInt(0x60, classes.size); out.putInt(0x64, classesAt)
        stringOffsets.forEachIndexed { i, off -> out.putInt(stringsAt + 4 * i, off) }
        descriptors.indices.forEach { i -> out.putInt(typesAt + 4 * i, i) }
        classes.forEachIndexed { k, (name, sup) ->
            val at = classesAt + 32 * k
            out.putInt(at, descriptors.indexOf(name))
            out.putInt(at + 4, flags)
            out.putInt(at + 8, sup?.let { descriptors.indexOf(it) } ?: -1)
        }
        out.position(dataAt); out.put(data.toByteArray())
        return out.array()
    }

    @Test fun readsClassNamesAndParents() {
        val classes = Dex.classes(dex(listOf("Lcom/example/app/Main;" to "Landroid/app/Activity;", "Lcom/example/app/util/Strings;" to "Ljava/lang/Object;")))
        assertEquals(listOf("com.example.app.Main", "com.example.app.util.Strings"), classes.map { it.name })
        assertEquals("android.app.Activity", classes[0].superName)
        assertEquals("com.example.app", classes[0].packageName)
        assertEquals("Main", classes[0].simpleName)
    }

    @Test fun objectHasNoParent() {
        assertNull(Dex.classes(dex(listOf("Ljava/lang/Object;" to null)))[0].superName)
    }

    @Test fun refusesWhatIsNotDex() {
        assertFalse(Dex.isDex(ByteArray(200)))
        assertTrue(runCatching { Dex.classes(ByteArray(200)) }.isFailure)
    }

    @Test fun refusesATableThatRunsPastTheEnd() {
        val bad = dex(listOf("La/B;" to null))
        ByteBuffer.wrap(bad).order(ByteOrder.LITTLE_ENDIAN).putInt(0x60, 100_000)
        assertTrue(runCatching { Dex.classes(bad) }.isFailure)
    }

    @Test fun decodesModifiedUtf8() {
        val text = "Café"
        val bytes = text.toByteArray(Charsets.UTF_8) // the same as modified UTF-8 for these letters
        assertEquals(text, Dex.mutf8(bytes, 0, bytes.size))
    }

    @Test fun findsTrackersByPackage() {
        val hits = Trackers.find(listOf("com.appsflyer.AppsFlyerLib", "com.appsflyer.internal.X", "com.google.firebase.crashlytics.FirebaseCrashlytics", "com.example.Main", "com.appsflyerish.Nope"))
        assertEquals(listOf("AppsFlyer" to 2, "Google Crashlytics" to 1), hits.map { it.tracker.name to it.classes })
    }

    @Test fun readsAllCodeFilesAndLibrariesInAnApk() {
        val apk = File.createTempFile("code", ".apk").apply { deleteOnExit() }
        ZipOutputStream(apk.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            put("classes.dex", dex(listOf("Lcom/example/Main;" to null)))
            put("classes2.dex", dex(listOf("Lcom/onesignal/OneSignal;" to null)))
            put("classes3.dex", ByteArray(10))
            put("lib/arm64-v8a/libfoo.so", ByteArray(5))
            put("lib/x86_64/libfoo.so", ByteArray(6))
        }
        val code = ApkCode.read(apk)
        assertEquals(setOf("com.example.Main", "com.onesignal.OneSignal"), code.classes.map { it.name }.toSet())
        assertEquals(listOf("classes3.dex"), code.unreadable)
        assertEquals(listOf("OneSignal"), code.trackers.map { it.tracker.name })
        assertEquals(listOf("arm64-v8a/libfoo.so", "x86_64/libfoo.so"), code.libraries.map { "${it.abi}/${it.name}" })
        assertEquals(listOf("com.example", "com.onesignal"), code.packages.keys.toList())
    }

    @Test fun groupsPermissionsLikeThePhone() {
        val groups = Permissions.grouped(listOf("android.permission.INTERNET", "android.permission.CAMERA", "android.permission.ACCESS_FINE_LOCATION"))
        assertEquals(listOf("Location", "Camera", "Other"), groups.map { it.first })
        assertTrue(Permissions.info("android.permission.CAMERA").sensitive)
        assertFalse(Permissions.info("android.permission.INTERNET").sensitive)
    }
}
