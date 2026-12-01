package com.solene.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.solene.app.MainActivity
import com.solene.app.R
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class CycleWidgetText(
    val title: String,
    val subtitle: String,
)

/**
 * Pure text builder for the home screen widget.
 * When [discreet] is true, returns neutral text only.
 */
fun buildCycleWidgetText(
    cycleDay: Int?,
    daysUntilPeriod: Int?,
    discreet: Boolean,
): CycleWidgetText {
    if (discreet) {
        return CycleWidgetText(
            title = "Solene",
            subtitle = "Tap to open",
        )
    }
    if (cycleDay == null || cycleDay <= 0) {
        return CycleWidgetText(
            title = "Solene",
            subtitle = "Open Solene to start",
        )
    }
    val subtitle = when {
        daysUntilPeriod == null -> "Tap to open"
        daysUntilPeriod > 1 -> "Period in $daysUntilPeriod days"
        daysUntilPeriod == 1 -> "Period tomorrow"
        daysUntilPeriod == 0 -> "Period expected today"
        else -> "Period may be late"
    }
    return CycleWidgetText(
        title = "Day $cycleDay of your cycle",
        subtitle = subtitle,
    )
}

/**
 * Small home screen widget showing the current cycle day and next period estimate,
 * or neutral text when discreet notifications are enabled.
 */
class CycleWidgetProvider : AppWidgetProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun cycleRepository(): CycleRepository
        fun userPreferencesRepository(): UserPreferencesRepository
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    WidgetEntryPoint::class.java,
                )
                val repo = entryPoint.cycleRepository()
                val prefs = entryPoint.userPreferencesRepository()
                // Wait until the repository has loaded its snapshot from DataStore.
                repo.updates.first()
                val discreet = prefs.userProfile.first().discreetNotifications
                val text = buildCycleWidgetText(
                    cycleDay = repo.getCurrentCycleDayNumber(),
                    daysUntilPeriod = repo.getFertilityStatus().daysUntilNextPeriod,
                    discreet = discreet,
                )
                appWidgetManager.updateAppWidget(appWidgetIds, buildRemoteViews(context, text))
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildRemoteViews(context: Context, text: CycleWidgetText): RemoteViews {
        val openAppIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return RemoteViews(context.packageName, R.layout.widget_cycle).apply {
            setTextViewText(R.id.widget_title, text.title)
            setTextViewText(R.id.widget_subtitle, text.subtitle)
            setOnClickPendingIntent(R.id.widget_root, pendingIntent)
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, CycleWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val intent = Intent(context, CycleWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }
}
