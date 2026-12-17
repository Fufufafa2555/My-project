package com.saya.akan.lawan.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    BookmarkEntity::class,
    DirectoryHistoryEntity::class,
    RecentFileEntity::class,
    BuildWorkspaceEntity::class,
  ],
  version = 1,
  exportSchema = false,
)
abstract class MkDatabase : RoomDatabase() {
  abstract fun bookmarkDao(): BookmarkDao
  abstract fun directoryHistoryDao(): DirectoryHistoryDao
  abstract fun recentFileDao(): RecentFileDao
  abstract fun buildWorkspaceDao(): BuildWorkspaceDao

  companion object {
    @Volatile
    private var INSTANCE: MkDatabase? = null

    fun getInstance(context: Context): MkDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          MkDatabase::class.java,
          "mk_manager_local.db",
        ).build().also { INSTANCE = it }
      }
    }
  }
}
