package com.saya.akan.lawan.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val label: String,
  val pathOrUri: String,
  val sourceName: String,
  val treeRootUri: String? = null,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "directory_history")
data class DirectoryHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val label: String,
  val pathOrUri: String,
  val sourceName: String,
  val treeRootUri: String? = null,
  val visitedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recent_files")
data class RecentFileEntity(
  @PrimaryKey val pathOrUri: String,
  val name: String,
  val extension: String,
  val sourceName: String,
  val treeRootUri: String? = null,
  val sizeBytes: Long,
  val openedInTool: String,
  val openedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "build_workspaces")
data class BuildWorkspaceEntity(
  @PrimaryKey val workspaceId: String,
  val name: String,
  val sourceApkName: String,
  val sourceApkPathOrUri: String,
  val workspaceDirPath: String,
  val pendingEditsCount: Int = 0,
  val lastBuiltApkPath: String? = null,
  val updatedAt: Long = System.currentTimeMillis(),
)
