package com.solene.app.widget

import android.app.AlarmManager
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
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.pregnancy.PregnancyDates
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
import java.time.Clock
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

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
    pregnant: Boolean = false,
    gestationalAge: PregnancyDates.GestationalAge? = null,
    daysUntilDue: Int? = null,
): CycleWidgetText {
    if (discreet) {
        return CycleWidgetText(
            title = "Solene",
            subtitle = "Tap to open",
        )
    }
    if (pregnant) {
        // A due date more than 280 days out is real, but gestational age is null until week 0.
        val title = when {
            gestationalAge != null -> gestationalAge.format()
            daysUntilDue != null -> "Before week 0"
            else -> "Pregnancy mode"
        }
        return CycleWidgetText(title = title, subtitle = pregnancyDaysText(daysUntilDue))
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

private fun pregnancyDaysText(daysUntilDue: Int?): String = when {
    daysUntilDue == null -> "Tap to open"
    daysUntilDue > 1 -> "$daysUntilDue days to go"
    daysUntilDue == 1 -> "1 day to go"
    daysUntilDue == 0 -> "Due today"
    daysUntilDue == -1 -> "1 day past due"
    else -> "${-daysUntilDue} days past due"
}

/** Pure text builder for the home screen widget in partner mode. Neutral when [discreet] is true. */
fun buildPartnerWidgetText(
    partnerName: String?,
    snapshot: PartnerSnapshot?,
    today: LocalDate,
    discreet: Boolean,
): CycleWidgetText {
    if (discreet || snapshot == null) {
        return CycleWidgetText(title = "Solene", subtitle = "Tap to open")
    }
    val label = partnerName?.trim()?.takeIf { it.isNotEmpty() } ?: "Your partner"
    val daysAgo = ChronoUnit.DAYS.between(snapshot.atTime().toLocalDate(), today).coerceAtLeast(0)
    snapshot.week?.let { week ->
        return CycleWidgetText(
            title = "$label · Week ${week + daysAgo / 7}",
            subtitle = "Pregnancy",
        )
    }
    val daysUntilPeriod = snapshot.period
        ?.let { runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(it)).toInt() }.getOrNull() }
    val subtitle = when {
        daysUntilPeriod == null -> "Tap to open"
        daysUntilPeriod > 1 -> "Period in $daysUntilPeriod days"
        daysUntilPeriod == 1 -> "Period tomorrow"
        daysUntilPeriod == 0 -> "Period expected today"
        else -> "Period may be late"
    }
    return CycleWidgetText(
        title = "$label · Day ${snapshot.day + daysAgo}",
        subtitle = subtitle,
    )
}

/** One minute after the next local midnight, so the cycle day has rolled over. */
fun nextWidgetRefresh(now: ZonedDateTime): ZonedDateTime =
    now.toLocalDate().plusDays(1).atStartOfDay(now.zone).plusMinutes(1)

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
        fun partnerStore(): PartnerStore
        fun clock(): Clock
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        scheduleMidnightUpdate(context, appWidgetIds)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { update(context, appWidgetManager, appWidgetIds) }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        PendingIntent.getBroadcast(
            context,
            MIDNIGHT_REQUEST_CODE,
            updateIntent(context, intArrayOf()),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )?.let { context.getSystemService(AlarmManager::class.java)?.cancel(it) }
    }

    /**
     * The cycle day changes at midnight but nothing else triggers an update then,
     * so ask for one just after. Inexact, so no exact-alarm permission.
     */
    private fun scheduleMidnightUpdate(context: Context, ids: IntArray) {
        val nextMidnight = nextWidgetRefresh(ZonedDateTime.now()).toInstant().toEpochMilli()
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            MIDNIGHT_REQUEST_CODE,
            updateIntent(context, ids),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, nextMidnight, pendingIntent)
    }

    private suspend fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetEntryPoint::class.java,
        )
        val repo = entryPoint.cycleRepository()
        val prefs = entryPoint.userPreferencesRepository()
        val partnerStore = entryPoint.partnerStore()
        // Wait until the repository has loaded its snapshot from DataStore.
        repo.updates.first()
        val discreet = prefs.userProfile.first().discreetNotifications
        val partner = partnerStore.settings.first()
        val today = LocalDate.now(entryPoint.clock())
        val text = if (partner.role == PartnerRole.PARTNER) {
            buildPartnerWidgetText(
                partnerName = partner.partnerName,
                snapshot = partnerStore.latestSnapshot.first(),
                today = today,
                discreet = discreet,
            )
        } else {
            val pregnancy = repo.getActivePregnancy()
            val due = pregnancy?.let { PregnancyDates.parseDate(it.dueDate) }
            buildCycleWidgetText(
                cycleDay = repo.getCurrentCycleDayNumber(),
                daysUntilPeriod = repo.getFertilityStatus().daysUntilNextPeriod,
                discreet = discreet,
                pregnant = pregnancy != null,
                gestationalAge = due?.let { PregnancyDates.gestationalAge(it, today) },
                daysUntilDue = due?.let { ChronoUnit.DAYS.between(today, it).toInt() },
            )
        }
        appWidgetManager.updateAppWidget(appWidgetIds, buildRemoteViews(context, text))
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
        private const val MIDNIGHT_REQUEST_CODE = 0x5011

        private fun updateIntent(context: Context, ids: IntArray) =
            Intent(context, CycleWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }

        fun requestUpdate(context: Context) {
            // Null on devices without widget support.
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, CycleWidgetProvider::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(updateIntent(context, ids))
        }
    }
}
