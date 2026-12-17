package com.saya.akan.lawan.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
  @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
  fun observeAll(): Flow<List<BookmarkEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(item: BookmarkEntity)

  @Query("DELETE FROM bookmarks WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM bookmarks WHERE pathOrUri = :pathOrUri")
  suspend fun deleteByPath(pathOrUri: String)
}

@Dao
interface DirectoryHistoryDao {
  @Query("SELECT * FROM directory_history ORDER BY visitedAt DESC LIMIT 50")
  fun observeRecent(): Flow<List<DirectoryHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(item: DirectoryHistoryEntity)

  @Query("DELETE FROM directory_history WHERE pathOrUri = :pathOrUri")
  suspend fun deleteByPath(pathOrUri: String)

  @Query("DELETE FROM directory_history")
  suspend fun clearAll()
}

@Dao
interface RecentFileDao {
  @Query("SELECT * FROM recent_files ORDER BY openedAt DESC LIMIT 40")
  fun observeRecent(): Flow<List<RecentFileEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: RecentFileEntity)

  @Query("DELETE FROM recent_files")
  suspend fun clearAll()
}

@Dao
interface BuildWorkspaceDao {
  @Query("SELECT * FROM build_workspaces ORDER BY updatedAt DESC")
  fun observeAll(): Flow<List<BuildWorkspaceEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: BuildWorkspaceEntity)

  @Query("DELETE FROM build_workspaces WHERE workspaceId = :workspaceId")
  suspend fun deleteById(workspaceId: String)
}
