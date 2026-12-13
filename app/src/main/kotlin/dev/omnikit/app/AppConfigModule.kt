package dev.omnikit.app

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

@Module
@InstallIn(SingletonComponent::class)
object AppConfigModule {
    @Provides
    @Named("youtubeEnabled")
    fun provideYoutubeEnabled(): Boolean = BuildConfig.YOUTUBE_ENABLED
}
