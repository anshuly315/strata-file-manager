package app.strata.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What Android's backup may take is exactly what Strata's own settings backup takes: nothing secret. (Audit S2.) */
class BackupRulesTest {
    private fun included(file: String): List<List<String>> {
        val text = listOf("src/main/res/xml/$file", "app/src/main/res/xml/$file").map(::File).first { it.isFile }.readText()
        assertTrue("$file must list what to take, not what to leave", !text.contains("<exclude"))
        // One list per section.
        return text.split("<cloud-backup>", "<device-transfer>", "<full-backup-content>").drop(1).map { part ->
            Regex("""<include domain="(\w+)" path="([^"]+)"""").findAll(part).map {
                assertEquals("sharedpref", it.groupValues[1])
                it.groupValues[2].removeSuffix(".xml")
            }.toList().sorted()
        }
    }

    @Test
    fun onlyTheSecretFreeSettingsLeaveThePhone() {
        val safe = SettingsBackup.FILES.sorted()
        assertEquals(listOf(safe), included("backup_rules.xml"))
        assertEquals(listOf(safe, safe), included("data_extraction_rules.xml"))
        for (secret in listOf("applock", "automation", "vault", "peoplekeys", "signing", "naming_ai", "share", "widgets")) assertTrue(secret, secret !in safe)
    }

    @Test
    fun theManifestPointsAtBothRuleFiles() {
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).first { it.isFile }.readText()
        assertTrue(manifest.contains("""android:fullBackupContent="@xml/backup_rules""""))
        assertTrue(manifest.contains("""android:dataExtractionRules="@xml/data_extraction_rules""""))
    }
}
