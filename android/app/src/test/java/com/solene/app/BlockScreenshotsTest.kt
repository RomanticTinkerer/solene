package com.solene.app

import org.junit.Assert.assertEquals
import org.junit.Test

class BlockScreenshotsTest {
    @Test
    fun allowScreenshotsAlwaysWinsOtherwiseAnyPrivacySettingBlocks() {
        for (hide in listOf(false, true)) for (lock in listOf(false, true)) {
            assertEquals(false, blockScreenshots(hide, lock, allowScreenshots = true))
            assertEquals(hide || lock, blockScreenshots(hide, lock, allowScreenshots = false))
        }
    }
}
