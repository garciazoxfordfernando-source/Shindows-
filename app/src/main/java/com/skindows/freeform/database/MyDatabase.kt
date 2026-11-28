package com.skindows.freeform.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FreeFormAppsEntity::class,
        WindowProfileEntity::class,
        NotificationAppsEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class MyDatabase : RoomDatabase() {
    abstract fun freeFormAppsDao(): FreeFormAppsDao
    abstract fun windowProfileDao(): WindowProfileDao
    abstract fun notificationAppsDao(): NotificationAppsDao

    companion object {
        @Volatile
        private var instance: MyDatabase? = null

        fun getInstance(context: Context): MyDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MyDatabase::class.java,
                    "skindows_database.db"
                )
                    .addMigrations(*DatabaseMigrations.ALL)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
