package com.solene.app

/**
 * Whether to set FLAG_SECURE. "Allow screenshots" wins over everything else. With app lock on,
 * Recents takes its snapshot before the relock in onStart, so that blanks the window too.
 */
internal fun blockScreenshots(hideAppContent: Boolean, appLockOn: Boolean, allowScreenshots: Boolean): Boolean =
    !allowScreenshots && (hideAppContent || appLockOn)

/** Keeps Hide app content and Allow screenshots in step so toggling either switch takes effect. */
internal fun privacyFlagsAfterHideToggle(hideAppContent: Boolean, appLockOn: Boolean): Pair<Boolean, Boolean> =
    hideAppContent to if (hideAppContent) false else !appLockOn

internal fun privacyFlagsAfterAllowToggle(allowScreenshots: Boolean, appLockOn: Boolean): Pair<Boolean, Boolean> =
    (if (allowScreenshots) false else !appLockOn) to allowScreenshots
