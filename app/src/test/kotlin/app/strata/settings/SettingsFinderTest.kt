package app.strata.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Settings are spread over nine pages: every one of them has to be on its page and to be found by the search. */
class SettingsFinderTest {
    private fun titles(typed: String) = SettingsFinder.find(typed).map { it.title }

    @Test
    fun everySettingIsFoundByItsTitle() {
        for (s in Setting.entries) assertTrue(s.title, SettingsFinder.find(s.title).any { it.spot == s.name && it.group == s.group })
        for (f in Feature.entries) assertTrue(f.label, SettingsFinder.find(f.label).any { it.spot == f.name && it.group == SettingsGroup.FEATURES })
    }

    /** A setting in the list but on no page would be a dead end. The rows are read as text: they can't be drawn here. */
    @Test
    fun everySettingHasARow() {
        val rows = File("src/main/kotlin/app/strata/settings/SettingsRows.kt").readText()
        for (s in Setting.entries) assertTrue(s.name, Regex("Setting\\.${s.name}\\b").containsMatchIn(rows))
    }

    @Test
    fun everyPartIsOnTheFirstPageOnce() = assertEquals(SettingsGroup.entries.toList(), SettingsGroup.cards.flatten())

    /** The search tells rows apart by these names. */
    @Test
    fun noTwoRowsShareAName() {
        val names = Setting.entries.map { it.name } + Feature.entries.map { it.name }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun otherNamesAndSeveralWordsWork() {
        // The search index only shares their page, so it comes last.
        assertEquals(listOf("Keep deleted files for", "Most the bin may hold", "Search index"), titles("recycle BIN"))
        assertTrue("Light and dark" in titles("night"))
        assertTrue("Pictures of files" in titles("thumb"))
        assertTrue("App lock" in titles("finger"))
        // A title that matches comes before one that only has another name.
        assertEquals("Date format", titles("date").first())
    }

    @Test
    fun wordsAreMatchedFromTheirStart() {
        // "lock" is not in "clock", and nothing typed finds nothing.
        assertTrue("Light and dark" !in titles("lock"))
        assertEquals(emptyList<String>(), titles("  "))
        assertEquals(emptyList<String>(), titles("zebra"))
    }
}
