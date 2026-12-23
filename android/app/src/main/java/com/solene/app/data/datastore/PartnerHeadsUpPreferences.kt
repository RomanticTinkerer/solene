package com.solene.app.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal val PARTNER_PERIOD_HEADS_UP = booleanPreferencesKey("partner_period_heads_up")
internal val PARTNER_HEADS_UP_DISCREET = booleanPreferencesKey("partner_heads_up_discreet")

// Older versions kept their own copy of the update here. Only removed now, never read.
internal val PARTNER_HEADS_UP_NAME = stringPreferencesKey("partner_heads_up_name")
internal val PARTNER_HEADS_UP_DATE = stringPreferencesKey("partner_heads_up_date")

/** The partner's opt-in for the "period in about 3 days" heads-up. Off until they turn it on. */
val Context.partnerPeriodHeadsUp: Flow<Boolean>
    get() = soleneDataStore.data.map { it[PARTNER_PERIOD_HEADS_UP] ?: false }

suspend fun Context.setPartnerPeriodHeadsUp(enabled: Boolean) {
    soleneDataStore.edit { it[PARTNER_PERIOD_HEADS_UP] = enabled }
}

/** Whether the partner's heads-up stays neutral after unlock. Off by default; lock screen stays private either way. */
val Context.partnerHeadsUpDiscreet: Flow<Boolean>
    get() = soleneDataStore.data.map { it[PARTNER_HEADS_UP_DISCREET] ?: false }

suspend fun Context.setPartnerHeadsUpDiscreet(discreet: Boolean) {
    soleneDataStore.edit { it[PARTNER_HEADS_UP_DISCREET] = discreet }
}
