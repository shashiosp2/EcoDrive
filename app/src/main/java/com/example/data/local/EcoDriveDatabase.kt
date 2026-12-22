package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DriveEntity::class],
    version = 1,
    exportSchema = false
)
abstract class EcoDriveDatabase : RoomDatabase() {
    abstract fun driveDao(): DriveDao

    companion object {
        const val DB_NAME = "ecodrive.db"

        @Volatile
        private var instance: EcoDriveDatabase? = null

        fun getInstance(context: Context): EcoDriveDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    EcoDriveDatabase::class.java,
                    DB_NAME
                ).build().also { instance = it }
            }
    }
}
