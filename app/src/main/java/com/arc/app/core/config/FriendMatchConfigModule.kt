package com.arc.app.core.config

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FriendMatchConfigModule {

    @Provides
    @Singleton
    fun provideFriendMatchFlagsProvider(): FriendMatchFlagsProvider = SafeDefaultFriendMatchFlagsProvider()
}
