// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.di

import com.kestrel.data.remote.GitHubRepoDiscoveryService
import com.kestrel.data.repository.AiCuratorRepositoryImpl
import com.kestrel.data.repository.HomeServerRepositoryImpl
import com.kestrel.data.repository.IntegrationRepositoryImpl
import com.kestrel.domain.repository.AiCuratorRepository
import com.kestrel.domain.repository.GitHubRepoBrowserRepository
import com.kestrel.domain.repository.HomeServerRepository
import com.kestrel.domain.repository.IntegrationRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class KestrelNextDataModule {

    @Binds
    @Singleton
    abstract fun bindHomeServerRepository(impl: HomeServerRepositoryImpl): HomeServerRepository

    @Binds
    @Singleton
    abstract fun bindIntegrationRepository(impl: IntegrationRepositoryImpl): IntegrationRepository

    @Binds
    @Singleton
    abstract fun bindAiCuratorRepository(impl: AiCuratorRepositoryImpl): AiCuratorRepository

    @Binds
    @Singleton
    abstract fun bindGitHubRepoBrowserRepository(impl: GitHubRepoDiscoveryService): GitHubRepoBrowserRepository
}
