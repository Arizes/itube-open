package org.itubeopen.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VideoEntity::class,
        PlaylistEntity::class,
        PlaylistVideoCrossRef::class,
        SearchHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ITubeDatabase : RoomDatabase() {
    abstract fun dao(): ITubeDao

    companion object {
        @Volatile
        private var INSTANCE: ITubeDatabase? = null

        fun getInstance(context: Context): ITubeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ITubeDatabase::class.java,
                    "itube_open.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
