// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "subscription_groups")
data class SubscriptionGroupEntity(
    @PrimaryKey val name: String,
    val channelIds: String = "",
    val sortOrder: Int = 0
)
