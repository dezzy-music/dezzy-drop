// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.videoplayer.info

object WatchActionOrder {
    val LEGACY_DEFAULT: List<String> = emptyList()
    fun serialize(order: List<String>): String = order.joinToString(",")
}
