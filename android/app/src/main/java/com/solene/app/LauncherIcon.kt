package com.solene.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Swaps the launcher icon by enabling one of the two activity-aliases in the manifest. */
object LauncherIcon {
    const val DEFAULT_ALIAS = "com.solene.app.LauncherDefault"
    const val PLAIN_ALIAS = "com.solene.app.LauncherPlain"

    fun aliasFor(plain: Boolean): String = if (plain) PLAIN_ALIAS else DEFAULT_ALIAS

    fun apply(context: Context, plain: Boolean) {
        // Enable first, so the app never has zero launcher entries.
        setState(context, aliasFor(plain), PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        setState(context, aliasFor(!plain), PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
    }

    private fun setState(context: Context, alias: String, state: Int) {
        val component = ComponentName(context, alias)
        if (context.packageManager.getComponentEnabledSetting(component) == state) return
        context.packageManager.setComponentEnabledSetting(
            component,
            state,
            PackageManager.DONT_KILL_APP,
        )
    }
}
