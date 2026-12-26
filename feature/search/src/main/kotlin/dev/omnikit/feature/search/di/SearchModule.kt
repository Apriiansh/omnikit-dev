package dev.omnikit.feature.search.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.omnikit.feature.search.data.AppSearchChunkStore
import dev.omnikit.feature.search.data.DataStoreSearchIndexMetadataStore
import dev.omnikit.feature.search.data.SearchChunkStore
import dev.omnikit.feature.search.data.SearchIndexMetadataStore
import dev.omnikit.feature.search.engine.AndroidFileContentExtractor
import dev.omnikit.feature.search.engine.ContentExtractor
import dev.omnikit.feature.search.engine.EmbeddingGateway
import dev.omnikit.feature.search.engine.FileSourceScanner
import dev.omnikit.feature.search.engine.MlKitEmbeddingGateway
import dev.omnikit.feature.search.engine.SafFileScanner
import dev.omnikit.feature.search.ui.AndroidUriPermissionController
import dev.omnikit.feature.search.ui.UriPermissionController
import dev.omnikit.feature.search.worker.SearchWorkScheduler
import dev.omnikit.feature.search.worker.WorkManagerSearchWorkScheduler
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SearchModule {
    @Binds
    @Singleton
    abstract fun bindMetadataStore(impl: DataStoreSearchIndexMetadataStore): SearchIndexMetadataStore

    @Binds
    @Singleton
    abstract fun bindChunkStore(impl: AppSearchChunkStore): SearchChunkStore

    @Binds
    @Singleton
    abstract fun bindEmbeddingGateway(impl: MlKitEmbeddingGateway): EmbeddingGateway

    @Binds
    @Singleton
    abstract fun bindFileScanner(impl: SafFileScanner): FileSourceScanner

    @Binds
    @Singleton
    abstract fun bindContentExtractor(impl: AndroidFileContentExtractor): ContentExtractor

    @Binds
    @Singleton
    abstract fun bindWorkScheduler(impl: WorkManagerSearchWorkScheduler): SearchWorkScheduler

    @Binds
    @Singleton
    abstract fun bindPermissionController(impl: AndroidUriPermissionController): UriPermissionController
}
