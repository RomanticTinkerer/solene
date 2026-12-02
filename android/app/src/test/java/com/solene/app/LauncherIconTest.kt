package com.solene.app

import com.solene.app.data.datastore.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LauncherIconTest {
    @Test
    fun plainSettingPicksPlainAlias() {
        assertEquals(LauncherIcon.PLAIN_ALIAS, LauncherIcon.aliasFor(true))
        assertEquals(LauncherIcon.DEFAULT_ALIAS, LauncherIcon.aliasFor(false))
        assertNotEquals(LauncherIcon.aliasFor(true), LauncherIcon.aliasFor(false))
    }

    @Test
    fun manifestHasExactlyOneEnabledLauncherAliasMatchingDefault() {
        val manifest = listOf(
            File("src/main/AndroidManifest.xml"),
            File("android/app/src/main/AndroidManifest.xml"),
        ).firstOrNull { it.exists() } ?: error("Could not locate AndroidManifest.xml")

        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(manifest)
        val androidNs = "http://schemas.android.com/apk/res/android"
        val appPkg = doc.documentElement.getAttribute("package").ifBlank { "com.solene.app" }

        fun Element.hasLauncherFilter(): Boolean {
            val filters = getElementsByTagName("intent-filter")
            for (i in 0 until filters.length) {
                val filter = filters.item(i) as Element
                val actions = filter.getElementsByTagName("action")
                val categories = filter.getElementsByTagName("category")
                val hasMain = (0 until actions.length).any {
                    (actions.item(it) as Element).getAttributeNS(androidNs, "name") == "android.intent.action.MAIN"
                }
                val hasLauncher = (0 until categories.length).any {
                    (categories.item(it) as Element).getAttributeNS(androidNs, "name") == "android.intent.category.LAUNCHER"
                }
                if (hasMain && hasLauncher) return true
            }
            return false
        }

        val activities = doc.getElementsByTagName("activity")
        for (i in 0 until activities.length) {
            assertFalse(
                "MainActivity should not declare a LAUNCHER intent-filter directly",
                (activities.item(i) as Element).hasLauncherFilter(),
            )
        }

        val aliases = doc.getElementsByTagName("activity-alias")
        val launcherAliases = (0 until aliases.length)
            .map { aliases.item(it) as Element }
            .filter { it.hasLauncherFilter() }
            .map { element ->
                val rawName = element.getAttributeNS(androidNs, "name")
                val fullName = if (rawName.startsWith(".")) "$appPkg$rawName" else rawName
                val enabled = element.getAttributeNS(androidNs, "enabled").ifBlank { "true" }.toBoolean()
                fullName to enabled
            }

        assertEquals(setOf(LauncherIcon.DEFAULT_ALIAS, LauncherIcon.PLAIN_ALIAS), launcherAliases.map { it.first }.toSet())
        val enabledAliases = launcherAliases.filter { it.second }.map { it.first }
        assertEquals(listOf(LauncherIcon.aliasFor(UserProfile().plainAppIcon)), enabledAliases)
        assertTrue(UserProfile().plainAppIcon)
    }
}
