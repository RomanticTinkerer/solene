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
import com.solene.app.text.ResText
import com.solene.app.text.plural
import com.solene.app.text.resolve
import com.solene.app.text.text
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.dataReadable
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
    val title: ResText,
    val subtitle: ResText,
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
            title = text(R.string.app_name),
            subtitle = text(R.string.widget_tap_to_open),
        )
    }
    if (pregnant) {
        // A due date more than 280 days out is real, but gestational age is null until week 0.
        val title = when {
            gestationalAge != null -> text(R.string.preg_week_day, gestationalAge.weeks, gestationalAge.days)
            daysUntilDue != null -> text(R.string.widget_before_week_0)
            else -> text(R.string.widget_pregnancy_mode)
        }
        return CycleWidgetText(title = title, subtitle = pregnancyDaysText(daysUntilDue))
    }
    if (cycleDay == null || cycleDay <= 0) {
        return CycleWidgetText(
            title = text(R.string.app_name),
            subtitle = text(R.string.widget_open_to_start),
        )
    }
    val subtitle = when {
        daysUntilPeriod == null -> text(R.string.widget_tap_to_open)
        daysUntilPeriod > 1 -> plural(R.plurals.widget_period_in_days, daysUntilPeriod, daysUntilPeriod)
        daysUntilPeriod == 1 -> text(R.string.widget_period_tomorrow)
        daysUntilPeriod == 0 -> text(R.string.widget_period_today)
        else -> text(R.string.widget_period_late)
    }
    return CycleWidgetText(
        title = text(R.string.widget_day_of_cycle, cycleDay),
        subtitle = subtitle,
    )
}

private fun pregnancyDaysText(daysUntilDue: Int?): ResText = when {
    daysUntilDue == null -> text(R.string.widget_tap_to_open)
    daysUntilDue > 0 -> plural(R.plurals.widget_days_to_go, daysUntilDue, daysUntilDue)
    daysUntilDue == 0 -> text(R.string.widget_due_today)
    else -> plural(R.plurals.widget_days_past_due, -daysUntilDue, -daysUntilDue)
}

/** Pure text builder for the home screen widget in partner mode. Neutral when [discreet] is true. */
fun buildPartnerWidgetText(
    partnerName: String?,
    snapshot: PartnerSnapshot?,
    today: LocalDate,
    discreet: Boolean,
): CycleWidgetText {
    if (discreet || snapshot == null) {
        return CycleWidgetText(title = text(R.string.app_name), subtitle = text(R.string.widget_tap_to_open))
    }
    if (snapshot.nothingToShow) {
        return CycleWidgetText(title = text(R.string.app_name), subtitle = text(R.string.partner_nothing_now))
    }
    val label = partnerName?.trim()?.takeIf { it.isNotEmpty() }
    val name = label ?: ""
    val daysAgo = ChronoUnit.DAYS.between(snapshot.atTime().toLocalDate(), today).coerceAtLeast(0).toInt()
    snapshot.pregnancyDays(today)?.let { days ->
        val title = if (label == null) {
            text(R.string.widget_partner_week, text(R.string.widget_your_partner), days / 7)
        } else {
            text(R.string.widget_partner_week, name, days / 7)
        }
        return CycleWidgetText(title = title, subtitle = text(R.string.widget_pregnancy))
    }
    val daysUntilPeriod = snapshot.period
        ?.let { runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(it)).toInt() }.getOrNull() }
    val subtitle = when {
        daysUntilPeriod == null -> text(R.string.widget_tap_to_open)
        daysUntilPeriod > 1 -> plural(R.plurals.widget_period_in_days, daysUntilPeriod, daysUntilPeriod)
        daysUntilPeriod == 1 -> text(R.string.widget_period_tomorrow)
        daysUntilPeriod == 0 -> text(R.string.widget_period_today)
        else -> text(R.string.widget_period_late)
    }
    val title = if (label == null) {
        text(R.string.widget_partner_day, text(R.string.widget_your_partner), snapshot.day + daysAgo)
    } else {
        text(R.string.widget_partner_day, name, snapshot.day + daysAgo)
    }
    return CycleWidgetText(title = title, subtitle = subtitle)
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
        // Keeps what it showed while the data can't be opened.
        if (!context.dataReadable()) return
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
            setTextViewText(R.id.widget_title, context.resolve(text.title))
            setTextViewText(R.id.widget_subtitle, context.resolve(text.subtitle))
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
