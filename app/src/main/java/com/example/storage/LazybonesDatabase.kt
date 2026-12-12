package com.example.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SavedTvEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LazybonesDatabase : RoomDatabase() {
    abstract fun savedTvDao(): SavedTvDao

    companion object {
        @Volatile
        private var INSTANCE: LazybonesDatabase? = null

        fun getInstance(context: Context): LazybonesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LazybonesDatabase::class.java,
                    "lazybones_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
