package com.solene.app.di

import android.content.Context
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.data.repository.UserCycleRepository
import com.solene.app.data.time.SoleneClock
import com.solene.app.domain.repository.CycleRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

/**
 * Hilt module binding the repository interface to its implementation.
 *
 * Uses [UserCycleRepository] with on-device XGBoost predictions — no stock/mock cycles.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindCycleRepository(
        impl: UserCycleRepository
    ): CycleRepository

    @Binds
    abstract fun bindClock(impl: SoleneClock): Clock

    companion object {
        @Provides
        @Singleton
        fun provideArticleRepository(
            @ApplicationContext context: Context,
        ): ArticleRepository = ArticleRepository(context)
    }
}
