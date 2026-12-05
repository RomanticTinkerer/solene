package com.solene.app

/**
 * Whether to set FLAG_SECURE. "Allow screenshots" wins over everything else. With app lock on,
 * Recents takes its snapshot before the relock in onStart, so that blanks the window too.
 */
internal fun blockScreenshots(hideAppContent: Boolean, appLockOn: Boolean, allowScreenshots: Boolean): Boolean =
    !allowScreenshots && (hideAppContent || appLockOn)
