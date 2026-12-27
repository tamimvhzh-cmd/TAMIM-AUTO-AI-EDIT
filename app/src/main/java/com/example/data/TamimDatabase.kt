package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ActiveSessionEntity::class,
        ConsumedKeyEntity::class,
        IssuedKeyEntity::class,
        AppSettingsEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class TamimDatabase : RoomDatabase() {
    abstract fun activeSessionDao(): ActiveSessionDao
    abstract fun consumedKeyDao(): ConsumedKeyDao
    abstract fun issuedKeyDao(): IssuedKeyDao
    abstract fun appSettingsDao(): AppSettingsDao

    companion object {
        @Volatile
        private var INSTANCE: TamimDatabase? = null

        fun getInstance(context: Context): TamimDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TamimDatabase::class.java,
                    "tamim_auto_edit_local.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
