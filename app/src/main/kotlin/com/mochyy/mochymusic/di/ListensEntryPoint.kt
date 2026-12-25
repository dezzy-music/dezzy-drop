package com.mochyy.mochymusic.di

import com.mochyy.mochymusic.db.MusicDatabase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** for Dezzy Connect, a plain object that shares what was listened to with the person's own computer */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ListensEntryPoint {
    fun musicDatabase(): MusicDatabase
}
