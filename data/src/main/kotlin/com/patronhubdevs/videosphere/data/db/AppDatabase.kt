package com.patronhubdevs.videosphere.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        VideoEntity::class, FavoriteEntity::class, HistoryEntity::class, PlaylistEntity::class,
        PlaylistItemEntity::class, HiddenEntity::class, SafRootEntity::class, VaultItemEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun userDao(): UserDao

    companion object {
        const val NAME = "videosphere.db"
    }
}
