package app.strata.settings

import app.strata.tools.BuiltIn
import app.strata.tools.Tools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturesTest {
    @Test fun `what is switched off is kept and read back`() {
        val off = setOf(Feature.VAULT, Feature.MUSIC, Feature.TERMINAL)
        assertEquals(off, Features.read(Features.write(off)))
        assertEquals(emptySet<Feature>(), Features.read(""))
    }

    @Test fun `a name from another version is passed over`() {
        assertEquals(setOf(Feature.PDF), Features.read("GONE|PDF|"))
    }

    @Test fun `every viewer but archives and hex belongs to a feature`() {
        for (viewer in BuiltIn.entries) {
            if (viewer == BuiltIn.ARCHIVE || viewer == BuiltIn.HEX) assertNull(Tools.featureOf(viewer))
            else assertTrue("$viewer has no feature", Tools.featureOf(viewer) != null)
        }
    }

    @Test fun `every feature has a name and a group`() {
        for (feature in Feature.entries) assertTrue(feature.label.isNotBlank() && feature.group.isNotBlank())
    }
}
