package app.strata.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ServerSocket
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.random.Random

class FolderZipTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun aFolderComesAsOneWholeZip() {
        val big = Random(7).nextBytes(300_000)
        File(temp.root, "Trip/day 1").mkdirs()
        File(temp.root, "Trip/day 1/ü.bin").writeBytes(big)
        File(temp.root, "Trip/empty").mkdir()
        File(temp.root, "other.txt").writeText("not in it")
        val port = ServerSocket(0).use { it.localPort }
        HttpShare(ShareSettings(temp.root, port)).use { share ->
            share.start()
            assertTrue("Trip/?zip" in URL("http://127.0.0.1:$port/").readText())
            val got = LinkedHashMap<String, ByteArray>()
            ZipInputStream(URL("http://127.0.0.1:$port/Trip/?zip").openStream()).use { zip ->
                while (true) { val e = zip.nextEntry ?: break; got[e.name] = zip.readBytes() }
            }
            assertEquals(setOf("Trip/", "Trip/day 1/", "Trip/day 1/ü.bin", "Trip/empty/"), got.keys)
            assertTrue(big.contentEquals(got["Trip/day 1/ü.bin"]!!))
        }
    }
}
