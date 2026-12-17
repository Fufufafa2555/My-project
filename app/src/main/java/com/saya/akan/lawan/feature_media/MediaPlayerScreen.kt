package com.saya.akan.lawan.feature_media

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import kotlinx.coroutines.delay

@Composable
fun MediaPlayerScreen(
  viewModel: MediaPlayerViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val snackbarHostState = remember { SnackbarHostState() }

  var isPlaying by remember { mutableStateOf(false) }
  var positionMs by remember { mutableLongStateOf(0L) }
  var durationMs by remember { mutableLongStateOf(0L) }

  LaunchedEffect(uiState.statusMessage) {
    val msg = uiState.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  val openMediaLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      runCatching {
        context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val mime = context.contentResolver.getType(it) ?: "audio/*"
      var name = it.lastPathSegment?.substringAfterLast('/') ?: "media_file"
      context.contentResolver.query(it, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) name = c.getString(idx) ?: name
        }
      }
      viewModel.openExternalUri(it, name, mime)
    }
  }

  val exoPlayer = remember(context) {
    ExoPlayer.Builder(context).build()
  }

  DisposableEffect(exoPlayer) {
    val listener = object : Player.Listener {
      override fun onIsPlayingChanged(playing: Boolean) {
        isPlaying = playing
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) {
          durationMs = exoPlayer.duration.coerceAtLeast(0L)
        } else if (playbackState == Player.STATE_ENDED && !uiState.isLooping && uiState.playlist.size > 1) {
          viewModel.playNext()
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        viewModel.reportError("Gagal memutar media: ${error.localizedMessage ?: error.errorCodeName}")
      }
    }
    exoPlayer.addListener(listener)
    onDispose {
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  DisposableEffect(lifecycleOwner, exoPlayer) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        exoPlayer.pause()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(uiState.resolvedUri, uiState.isVideo) {
    val uri = uiState.resolvedUri
    if (uri != null) {
      positionMs = 0L
      durationMs = 0L
      exoPlayer.setMediaItem(MediaItem.fromUri(uri))
      exoPlayer.prepare()
      exoPlayer.playWhenReady = true
      if (!uiState.isVideo) {
        viewModel.loadAudioMetadata(context, uri, uiState.currentFile?.name ?: "Audio")
      }
    } else {
      exoPlayer.stop()
      exoPlayer.clearMediaItems()
    }
  }

  LaunchedEffect(uiState.playbackSpeed) {
    exoPlayer.setPlaybackSpeed(uiState.playbackSpeed)
  }

  LaunchedEffect(uiState.isLooping) {
    exoPlayer.repeatMode = if (uiState.isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
  }

  LaunchedEffect(exoPlayer, uiState.resolvedUri) {
    while (true) {
      if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_BUFFERING) {
        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        val d = exoPlayer.duration
        if (d > 0L) durationMs = d
      }
      delay(250L)
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      val current = uiState.currentFile
      when {
        current == null -> {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            MonochromeSectionCard(
              title = "Pemutar Media KM Manager",
              subtitle = "Video Player minimalis gaya MT Manager (gestur kecerahan kiri, volume kanan & screenshot) dan Audio Player gaya Apple Music.",
              icon = Icons.Filled.GraphicEq,
            ) {
              Button(
                onClick = { openMediaLauncher.launch(arrayOf("audio/*", "video/*")) },
                modifier = Modifier.testTag("media_pick_file_btn"),
              ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pilih File Audio / Video")
              }
            }
          }
        }

        uiState.isVideo -> {
          MtVideoPlayerView(
            exoPlayer = exoPlayer,
            title = current.name,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            playbackSpeed = uiState.playbackSpeed,
            hasPlaylistMultiple = uiState.playlist.size > 1,
            onPickAnotherFile = { openMediaLauncher.launch(arrayOf("audio/*", "video/*")) },
            onPrev = { viewModel.playPrevious() },
            onNext = { viewModel.playNext() },
            onCycleSpeed = { viewModel.cycleSpeed() },
            onScreenshot = { textureBmp ->
              viewModel.saveVideoScreenshot(
                context = context,
                capturedTextureBitmap = textureBmp,
                mediaUri = uiState.resolvedUri,
                positionMs = positionMs,
                fileName = current.name,
              )
            },
          )
        }

        else -> {
          AppleMusicAudioPlayerView(
            exoPlayer = exoPlayer,
            currentFile = current,
            metadata = uiState.audioMetadata,
            playlist = uiState.playlist,
            currentIndex = uiState.currentIndex,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            playbackSpeed = uiState.playbackSpeed,
            isLooping = uiState.isLooping,
            onPickAnotherFile = { openMediaLauncher.launch(arrayOf("audio/*", "video/*")) },
            onSelectTrack = { viewModel.selectTrack(it) },
            onPrev = { viewModel.playPrevious() },
            onNext = { viewModel.playNext() },
            onCycleSpeed = { viewModel.cycleSpeed() },
            onToggleLoop = { viewModel.toggleLoop() },
          )
        }
      }

      uiState.errorMessage?.let { err ->
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(12.dp),
        ) {
          Text(
            text = err,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(10.dp),
          )
        }
      }
    }
  }
}
