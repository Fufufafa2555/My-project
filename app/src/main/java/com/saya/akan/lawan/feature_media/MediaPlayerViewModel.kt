package com.saya.akan.lawan.feature_media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.core.GalleryMediaSaver
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.domain.categorizeExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class AudioMetadataInfo(
  val title: String,
  val artist: String,
  val album: String,
  val artwork: Bitmap? = null,
)

data class MediaPlayerUiState(
  val currentFile: FileNode? = null,
  val playlist: List<FileNode> = emptyList(),
  val currentIndex: Int = -1,
  val resolvedUri: Uri? = null,
  val isVideo: Boolean = false,
  val playbackSpeed: Float = 1.0f,
  val isLooping: Boolean = false,
  val audioMetadata: AudioMetadataInfo? = null,
  val statusMessage: String? = null,
  val errorMessage: String? = null,
)

class MediaPlayerViewModel(
  private val repository: FileWorkspaceRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(MediaPlayerUiState())
  val uiState: StateFlow<MediaPlayerUiState> = _uiState.asStateFlow()

  fun openMediaNode(node: FileNode, siblingMedia: List<FileNode> = emptyList()) {
    val cleanPlaylist = if (siblingMedia.isNotEmpty()) {
      siblingMedia.filter { !it.isDirectory && (it.category == FileCategory.AUDIO || it.category == FileCategory.VIDEO) }
    } else {
      listOf(node)
    }
    val finalList = if (cleanPlaylist.any { it.id == node.id }) cleanPlaylist else listOf(node) + cleanPlaylist
    val idx = finalList.indexOfFirst { it.id == node.id }.coerceAtLeast(0)
    activateTrack(finalList, idx)
  }

  fun openExternalUri(uri: Uri, displayName: String, mimeType: String) {
    val ext = displayName.substringAfterLast('.', "")
    val category = categorizeExtension(ext, false, mimeType)
    val finalCategory = if (category == FileCategory.VIDEO || mimeType.startsWith("video/")) {
      FileCategory.VIDEO
    } else {
      FileCategory.AUDIO
    }
    val node = FileNode(
      id = uri.toString(),
      name = displayName,
      pathOrUri = uri.toString(),
      isDirectory = false,
      sizeBytes = 0L,
      lastModifiedMillis = System.currentTimeMillis(),
      mimeType = mimeType,
      extension = ext,
      category = finalCategory,
      source = StorageSource.SAF_TREE,
    )
    openMediaNode(node, listOf(node))
  }

  fun loadAudioMetadata(context: Context, uri: Uri, fallbackName: String) {
    viewModelScope.launch {
      val info = withContext(Dispatchers.IO) {
        val mmr = MediaMetadataRetriever()
        runCatching {
          mmr.setDataSource(context, uri)
          val title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() } ?: fallbackName.substringBeforeLast('.')
          val artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: "KM Audio Library"
          val album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            ?.takeIf { it.isNotBlank() } ?: fallbackName
          val artBytes = mmr.embeddedPicture
          val artBmp = artBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
          AudioMetadataInfo(title = title, artist = artist, album = album, artwork = artBmp)
        }.getOrElse {
          AudioMetadataInfo(
            title = fallbackName.substringBeforeLast('.'),
            artist = "KM Audio Library",
            album = fallbackName,
          )
        }.also {
          runCatching { mmr.release() }
        }
      }
      _uiState.update { it.copy(audioMetadata = info) }
    }
  }

  fun saveVideoScreenshot(
    context: Context,
    capturedTextureBitmap: Bitmap?,
    mediaUri: Uri?,
    positionMs: Long,
    fileName: String,
  ) {
    viewModelScope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          val bmp = capturedTextureBitmap ?: run {
            requireNotNull(mediaUri) { "URI video tidak tersedia" }
            val mmr = MediaMetadataRetriever()
            try {
              mmr.setDataSource(context, mediaUri)
              mmr.getFrameAtTime(positionMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.frameAtTime
                ?: error("Frame video tidak dapat diambil")
            } finally {
              runCatching { mmr.release() }
            }
          }
          val baseName = "Screenshot_${fileName.substringBeforeLast('.')}"
          GalleryMediaSaver.saveJpegToGallery(
            context = context,
            bitmap = bmp,
            subFolder = "KM_Screenshots",
            fileNameWithoutExt = baseName,
            quality = 95,
          )
        }
      }.onSuccess { saved ->
        _uiState.update {
          it.copy(statusMessage = "Screenshot tersimpan ke Galeri: ${saved.displayPath}")
        }
      }.onFailure { err ->
        _uiState.update {
          it.copy(statusMessage = "Gagal screenshot: ${err.message}")
        }
      }
    }
  }

  fun selectTrack(index: Int) {
    val list = _uiState.value.playlist
    if (index !in list.indices) return
    activateTrack(list, index)
  }

  fun playNext() {
    val list = _uiState.value.playlist
    if (list.isEmpty()) return
    val next = (_uiState.value.currentIndex + 1) % list.size
    activateTrack(list, next)
  }

  fun playPrevious() {
    val list = _uiState.value.playlist
    if (list.isEmpty()) return
    val prev = if (_uiState.value.currentIndex <= 0) list.lastIndex else _uiState.value.currentIndex - 1
    activateTrack(list, prev)
  }

  fun cycleSpeed() {
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val cur = _uiState.value.playbackSpeed
    val next = speeds[(speeds.indexOf(cur) + 1) % speeds.size]
    _uiState.update { it.copy(playbackSpeed = next) }
  }

  fun toggleLoop() {
    _uiState.update { it.copy(isLooping = !it.isLooping) }
  }

  fun reportError(message: String) {
    _uiState.update { it.copy(errorMessage = message) }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  private fun activateTrack(list: List<FileNode>, index: Int) {
    val target = list[index]
    val uri = if (target.source == StorageSource.LOCAL_WORKSPACE || target.pathOrUri.startsWith("/")) {
      Uri.fromFile(File(target.pathOrUri))
    } else {
      Uri.parse(target.pathOrUri)
    }
    val isVideo = target.category == FileCategory.VIDEO || target.mimeType.startsWith("video/")
    _uiState.update {
      it.copy(
        currentFile = target,
        playlist = list,
        currentIndex = index,
        resolvedUri = uri,
        isVideo = isVideo,
        audioMetadata = null,
        errorMessage = null,
      )
    }
    viewModelScope.launch {
      repository.recordRecentFile(target, if (isVideo) "Video Player" else "Audio Player")
    }
  }
}
