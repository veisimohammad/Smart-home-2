package com.example.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        RelayMetadataEntity::class,
        SceneEntity::class,
        EventLogEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class SmartHomeDatabase : RoomDatabase() {
    abstract fun relayMetadataDao(): RelayMetadataDao
    abstract fun sceneDao(): SceneDao
    abstract fun eventLogDao(): EventLogDao

    companion object {
        @Volatile
        private var INSTANCE: SmartHomeDatabase? = null

        fun getInstance(context: Context): SmartHomeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SmartHomeDatabase::class.java,
                    "smart_home_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
