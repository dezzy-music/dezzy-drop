// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PlayerCache

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MusicCache

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadCache
