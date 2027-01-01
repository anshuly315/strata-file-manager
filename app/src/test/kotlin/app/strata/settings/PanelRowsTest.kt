package app.strata.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Which rows the side panel has, and that a choice is still there after a restart. */
class PanelRowsTest {
    private val saved = HashMap<String, Any?>()

    private val context = object : ContextWrapper(null) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
    }

    private val editor: SharedPreferences.Editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { me, method, args ->
        when {
            method.name == "remove" -> { saved.remove(args[0]); me }
            method.name.startsWith("put") -> { saved[args[0] as String] = args[1]; me }
            method.name == "commit" -> true
            else -> null
        }
    } as SharedPreferences.Editor

    private val prefs: SharedPreferences = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
        when {
            method.name == "edit" -> editor
            method.name.startsWith("get") && args?.size == 2 -> saved[args[0]] ?: args[1]
            else -> null
        }
    } as SharedPreferences

    private fun restart(context: Context) = Customise.load(context)

    @Test
    fun `the usual folders and Network are out until asked for`() {
        restart(context)
        val out = PanelRow.entries.filterNot(Customise::rowShown).map { it.label }
        assertEquals(listOf("Downloads", "Camera", "Pictures", "Documents", "Music", "Movies", "Network screen"), out)
        assertTrue(Customise.accountShown("new"))
    }

    @Test
    fun `someone's own order gets the Network section where it belongs`() {
        assertEquals(Customise.SECTIONS, Customise.withNewSections(emptyList()))
        assertEquals(Customise.SECTIONS, Customise.withNewSections(Customise.SECTIONS - "Network"))
        val own = listOf("Tools", "Places", "Folder tree", "Collections", "Smart folders", "Bookmarks", "Tags", "Workspaces", "Recent folders")
        assertEquals(listOf("Tools", "Places", "Network") + own.drop(2), Customise.withNewSections(own))
    }

    @Test
    fun `a choice outlives a restart and goes when it is the usual one again`() {
        restart(context)
        Customise.setRowShown(context, PanelRow.NETWORK, true)
        Customise.setRowShown(context, PanelRow.VAULT, false)
        Customise.setAccountShown(context, "a1", false)
        restart(context)
        assertTrue(Customise.rowShown(PanelRow.NETWORK))
        assertFalse(Customise.rowShown(PanelRow.VAULT))
        assertFalse(Customise.accountShown("a1"))
        assertTrue(Customise.accountShown("a2"))
        Customise.setRowShown(context, PanelRow.NETWORK, false)
        Customise.setRowShown(context, PanelRow.VAULT, true)
        Customise.setAccountShown(context, "a1", true)
        assertTrue(Customise.rowChoices.isEmpty())
    }
}
