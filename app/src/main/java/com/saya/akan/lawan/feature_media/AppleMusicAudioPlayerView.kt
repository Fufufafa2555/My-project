package com.saya.akan.lawan.feature_media

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun AppleMusicAudioPlayerView(
  exoPlayer: ExoPlayer,
  currentFile: FileNode,
  metadata: AudioMetadataInfo?,
  playlist: List<FileNode>,
  currentIndex: Int,
  isPlaying: Boolean,
  positionMs: Long,
  durationMs: Long,
  playbackSpeed: Float,
  isLooping: Boolean,
  onPickAnotherFile: () -> Unit,
  onSelectTrack: (Int) -> Unit,
  onPrev: () -> Unit,
  onNext: () -> Unit,
  onCycleSpeed: () -> Unit,
  onToggleLoop: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val audioManager = remember(context) {
    context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  }
  val maxVol = remember(audioManager) { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
  var volumeFraction by remember {
    mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat())
  }
  var showQueue by remember { mutableStateOf(false) }

  // Apple Music style artwork scale animation when playing vs paused
  val artworkScale by animateFloatAsState(
    targetValue = if (isPlaying) 1.0f else 0.88f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
    label = "appleMusicArtScale",
  )

  val appleBackdrop = remember {
    Brush.verticalGradient(
      colors = listOf(
        Color(0xFF3A1219), // Deep Apple Music crimson top bloom
        Color(0xFF1C1418),
        Color(0xFF0E0E10),
      )
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(appleBackdrop)
      .padding(horizontal = 24.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Top subtle pill handle + File Picker trigger
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Spacer(Modifier.width(48.dp))
      Box(
        modifier = Modifier
          .width(38.dp)
          .height(5.dp)
          .clip(RoundedCornerShape(50))
          .background(Color.White.copy(alpha = 0.28f)),
      )
      IconButton(onClick = onPickAnotherFile, modifier = Modifier.testTag("media_pick_file_btn")) {
        Icon(Icons.Filled.FolderOpen, contentDescription = "Pilih audio lain", tint = Color.White.copy(alpha = 0.85f))
      }
    }

    Spacer(Modifier.height(10.dp))

    if (!showQueue) {
      // Large Elevated Square Artwork (Apple Music Hero)
      Box(
        modifier = Modifier
          .weight(1f, fill = false)
          .widthIn(max = 270.dp)
          .aspectRatio(1f)
          .scale(artworkScale)
          .shadow(elevation = if (isPlaying) 24.dp else 8.dp, shape = RoundedCornerShape(18.dp))
          .clip(RoundedCornerShape(18.dp))
          .background(
            Brush.linearGradient(
              listOf(Color(0xFFFA233B), Color(0xFF9E1528), Color(0xFF28161B)),
            )
          ),
        contentAlignment = Alignment.Center,
      ) {
        val art = metadata?.artwork
        if (art != null) {
          Image(
            bitmap = art.asImageBitmap(),
            contentDescription = "Album artwork",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.Album,
            contentDescription = "Audio cover",
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(96.dp),
          )
        }
      }

      Spacer(Modifier.height(22.dp))
    }

    // Track Title & Artist + Lossless/Format Pill (Apple Music alignment)
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = metadata?.title ?: currentFile.name.substringBeforeLast('.'),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag("apple_audio_title"),
        )
        Spacer(Modifier.height(2.dp))
        Text(
          text = metadata?.artist ?: currentFile.name,
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(alpha = 0.68f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(Modifier.width(10.dp))
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color.White.copy(alpha = 0.12f),
      ) {
        Text(
          text = currentFile.extension.ifBlank { "AUDIO" }.uppercase(),
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
          color = Color.White.copy(alpha = 0.9f),
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }

    Spacer(Modifier.height(10.dp))

    // Scrubber + Elapsed / Remaining Timestamps
    val safeDur = durationMs.coerceAtLeast(1L)
    Slider(
      value = positionMs.coerceIn(0L, safeDur).toFloat(),
      onValueChange = { exoPlayer.seekTo(it.toLong()) },
      valueRange = 0f..safeDur.toFloat(),
      colors = SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = Color.White.copy(alpha = 0.92f),
        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
      ),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("media_seek_slider"),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = formatAppleTime(positionMs),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
        color = Color.White.copy(alpha = 0.65f),
      )
      val remaining = (durationMs - positionMs).coerceAtLeast(0L)
      Text(
        text = "-${formatAppleTime(remaining)}",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
        color = Color.White.copy(alpha = 0.65f),
      )
    }

    Spacer(Modifier.height(14.dp))

    // Classic Apple Music Bold Transport Row: Rewind | Play/Pause | FastForward
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = {
          if (playlist.size > 1 && exoPlayer.currentPosition < 4000L) {
            onPrev()
          } else {
            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
          }
        },
        modifier = Modifier.size(56.dp),
      ) {
        Icon(
          Icons.Filled.FastRewind,
          contentDescription = "Sebelumnya / Mundur",
          tint = Color.White,
          modifier = Modifier.size(34.dp),
        )
      }

      IconButton(
        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
        modifier = Modifier
          .size(68.dp)
          .testTag("media_play_pause_btn"),
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription = if (isPlaying) "Jeda" else "Putar",
          tint = Color.White,
          modifier = Modifier.size(52.dp),
        )
      }

      IconButton(
        onClick = {
          if (playlist.size > 1) onNext()
          else exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
        },
        modifier = Modifier.size(56.dp),
      ) {
        Icon(
          Icons.Filled.FastForward,
          contentDescription = "Berikutnya / Maju",
          tint = Color.White,
          modifier = Modifier.size(34.dp),
        )
      }
    }

    Spacer(Modifier.height(10.dp))

    // Apple Music Volume Bar
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        Icons.AutoMirrored.Filled.VolumeDown,
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.6f),
        modifier = Modifier.size(18.dp),
      )
      Slider(
        value = volumeFraction,
        onValueChange = { v ->
          volumeFraction = v.coerceIn(0f, 1f)
          val target = (volumeFraction * maxVol).toInt().coerceIn(0, maxVol)
          audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        },
        colors = SliderDefaults.colors(
          thumbColor = Color.White,
          activeTrackColor = Color.White.copy(alpha = 0.85f),
          inactiveTrackColor = Color.White.copy(alpha = 0.22f),
        ),
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 6.dp),
      )
      Icon(
        Icons.AutoMirrored.Filled.VolumeUp,
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.6f),
        modifier = Modifier.size(18.dp),
      )
    }

    // Bottom Actions Row: Speed, Repeat, Queue
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(onClick = onCycleSpeed) {
        Icon(Icons.Filled.Speed, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("${playbackSpeed}x", color = Color.White.copy(alpha = 0.85f))
      }

      IconButton(onClick = onToggleLoop) {
        Icon(
          imageVector = if (isLooping) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
          contentDescription = "Ulangi lagu",
          tint = if (isLooping) Color(0xFFFA233B) else Color.White.copy(alpha = 0.72f),
        )
      }

      IconButton(
        onClick = { showQueue = !showQueue },
        modifier = Modifier.testTag("apple_audio_queue_btn"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.QueueMusic,
          contentDescription = "Antrean berikutnya",
          tint = if (showQueue) Color(0xFFFA233B) else Color.White.copy(alpha = 0.72f),
        )
      }
    }

    // Up Next Queue Drawer inside Audio Player
    AnimatedVisibility(
      visible = showQueue,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      LazyColumn(
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        itemsIndexed(playlist, key = { i, f -> "aq_${i}_${f.id}" }) { idx, track ->
          val active = idx == currentIndex
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (active) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
            border = if (active) BorderStroke(1.dp, Color(0xFFFA233B)) else null,
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onSelectTrack(idx) },
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (active) Icons.Filled.GraphicEq else Icons.Filled.Album,
                contentDescription = null,
                tint = if (active) Color(0xFFFA233B) else Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = track.name,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }
  }
}

private fun formatAppleTime(millis: Long): String {
  if (millis <= 0L) return "0:00"
  val totalSec = millis / 1000L
  val mins = totalSec / 60L
  val secs = totalSec % 60L
  return String.format(java.util.Locale.US, "%d:%02d", mins, secs)
}
