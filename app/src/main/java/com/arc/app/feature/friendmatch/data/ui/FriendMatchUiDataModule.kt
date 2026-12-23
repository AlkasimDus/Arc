package com.arc.app.feature.friendmatch.data.ui

import com.arc.app.feature.friendmatch.ui.common.FriendMatchUiGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FriendMatchUiDataModule {

    @Provides
    @Singleton
    fun provideFriendMatchUiGateway(
        gateway: SupabaseFriendMatchUiGateway,
    ): FriendMatchUiGateway = gateway
}
