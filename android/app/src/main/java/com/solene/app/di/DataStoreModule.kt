package com.solene.app.di

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.solene.app.data.backup.AutoBackupStore
import com.solene.app.data.crypto.dataLock
import com.solene.app.data.cycle.CycleDayStore
import com.solene.app.data.cycle.RoomCycleDayStore
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.appointmentPreviewFile
import com.solene.app.data.datastore.pregnancyPreviewSnapshotFile
import com.solene.app.data.datastore.profilePhotoFile
import com.solene.app.data.datastore.soleneDataStore
import com.solene.app.data.partner.PartnerStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module providing the DataStore-backed UserPreferencesRepository.
 */
@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    @Provides
    @Singleton
    fun provideCycleDayStore(@ApplicationContext context: Context): CycleDayStore =
        RoomCycleDayStore(context)

    @Provides
    @Singleton
    fun provideUserPreferencesRepository(
        @ApplicationContext context: Context,
        partnerStore: PartnerStore,
        autoBackupStore: AutoBackupStore,
        dayStore: CycleDayStore,
    ): UserPreferencesRepository {
        return UserPreferencesRepository(
            dataStore = context.soleneDataStore,
            profilePhoto = profilePhotoFile(context),
            onWipe = {
                partnerStore.wipe()
                autoBackupStore.forgetAccess()
                // A reminder left in the shade shows old details, and its buttons would log into the empty app.
                NotificationManagerCompat.from(context).cancelAll()
            },
            pregnancyPreviewSnapshot = pregnancyPreviewSnapshotFile(context),
            appointmentPreviewFile = appointmentPreviewFile(context),
            dayStore = dayStore,
            migrateLegacy = true,
            dataLock = context.dataLock,
        )
    }
}
