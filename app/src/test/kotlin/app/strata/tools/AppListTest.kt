package app.strata.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppListTest {
    @Test fun `a list comes back as it was`() {
        val apps = listOf(ListedApp("Kamera हिंदी", "com.example.cam", "1.2"), ListedApp("Tab\tname", "org.other_app.x", ""))
        assertEquals(listOf(apps[0], apps[1].copy(label = "Tab name")), AppList.read(AppList.write(apps)))
        assertEquals(2, AppList.read(AppList.write(apps).replace("\n", "\r\n"))!!.size)
    }

    @Test fun `other files and odd lines are not taken`() {
        assertNull(AppList.read("hello\nworld"))
        assertEquals(listOf("a.b"), AppList.read("# Strata app list\nGood\ta.b\t1\nBad\thttp://x/?a=b\t1\nshort\n")!!.map { it.packageName })
    }
}
