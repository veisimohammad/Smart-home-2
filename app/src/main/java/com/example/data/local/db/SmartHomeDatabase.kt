package com.example.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RelayMetadataEntity::class,
        SceneEntity::class,
        EventLogEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class SmartHomeDatabase : RoomDatabase() {
    abstract fun relayMetadataDao(): RelayMetadataDao
    abstract fun sceneDao(): SceneDao
    abstract fun eventLogDao(): EventLogDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scenes ADD COLUMN commandDelaysJson TEXT NOT NULL DEFAULT '{}' ")
                db.execSQL("ALTER TABLE scenes ADD COLUMN scheduleJson TEXT NOT NULL DEFAULT '{}' ")
            }
        }

        @Volatile
        private var INSTANCE: SmartHomeDatabase? = null

        fun getInstance(context: Context): SmartHomeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SmartHomeDatabase::class.java,
                    "smart_home_db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
