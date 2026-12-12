package dev.omnikit.core.data.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.OmniDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun provideOmniDatabase(
        @ApplicationContext context: Context,
    ): OmniDatabase =
        Room
            .databaseBuilder(context, OmniDatabase::class.java, "omnikit.db")
            .build()

    @Provides
    fun provideJobDao(database: OmniDatabase): JobDao = database.jobDao()
}
