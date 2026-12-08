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

    @Test
    fun togglingHideOrAllowScreenshotsTakesEffectImmediately() {
        val (hideOn, allowAfterHideOn) = privacyFlagsAfterHideToggle(hideAppContent = true, appLockOn = false)
        assertEquals(true to false, hideOn to allowAfterHideOn)
        assertEquals(true, blockScreenshots(hideOn, appLockOn = false, allowScreenshots = allowAfterHideOn))

        val (hideOff, allowAfterHideOff) = privacyFlagsAfterHideToggle(hideAppContent = false, appLockOn = false)
        assertEquals(false to true, hideOff to allowAfterHideOff)
        assertEquals(false, blockScreenshots(hideOff, appLockOn = false, allowScreenshots = allowAfterHideOff))

        val (hideAfterAllowOff, allowOff) = privacyFlagsAfterAllowToggle(allowScreenshots = false, appLockOn = false)
        assertEquals(true to false, hideAfterAllowOff to allowOff)
        assertEquals(true, blockScreenshots(hideAfterAllowOff, appLockOn = false, allowScreenshots = allowOff))

        val (hideAfterAllowOn, allowOn) = privacyFlagsAfterAllowToggle(allowScreenshots = true, appLockOn = true)
        assertEquals(false to true, hideAfterAllowOn to allowOn)
        assertEquals(false, blockScreenshots(hideAfterAllowOn, appLockOn = true, allowScreenshots = allowOn))

        // With app lock on, turning Hide app content off still blanks Recents via app lock.
        val (hideOffLock, allowLock) = privacyFlagsAfterHideToggle(hideAppContent = false, appLockOn = true)
        assertEquals(false to false, hideOffLock to allowLock)
        assertEquals(true, blockScreenshots(hideOffLock, appLockOn = true, allowScreenshots = allowLock))
    }
}
