package com.solene.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LauncherIconTest {
    @Test
    fun plainSettingPicksPlainAlias() {
        assertEquals(LauncherIcon.PLAIN_ALIAS, LauncherIcon.aliasFor(true))
        assertEquals(LauncherIcon.DEFAULT_ALIAS, LauncherIcon.aliasFor(false))
        assertNotEquals(LauncherIcon.aliasFor(true), LauncherIcon.aliasFor(false))
    }
}
