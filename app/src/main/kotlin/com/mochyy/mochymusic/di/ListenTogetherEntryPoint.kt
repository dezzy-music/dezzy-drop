package com.mochyy.mochymusic.di

import com.mochyy.mochymusic.listentogether.ListenTogetherClient
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** lets plain composables (the mini player chip, song menus) reach the one Listen together client without a view model */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ListenTogetherEntryPoint {
    fun listenTogetherClient(): ListenTogetherClient
}
