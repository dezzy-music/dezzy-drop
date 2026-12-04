// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.local.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration14To15 : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS subscription_groups (
                name TEXT NOT NULL PRIMARY KEY,
                channelIds TEXT NOT NULL DEFAULT '',
                sortOrder INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
    }
}
