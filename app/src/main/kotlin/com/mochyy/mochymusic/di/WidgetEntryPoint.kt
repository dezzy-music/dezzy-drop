package com.mochyy.mochymusic.di

import com.mochyy.mochymusic.widget.estilo.WidgetDrawer
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** for the widget receivers and the style picker, which aren't Hilt view models */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun widgetDrawer(): WidgetDrawer
}
