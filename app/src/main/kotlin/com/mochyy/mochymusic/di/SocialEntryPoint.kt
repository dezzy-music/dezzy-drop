package com.mochyy.mochymusic.di

import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** for the chat sync worker and the notification reply box, which Hilt doesn't build */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SocialEntryPoint {
    fun social(): SocialRepository

    fun feed(): SocialFeed
}
