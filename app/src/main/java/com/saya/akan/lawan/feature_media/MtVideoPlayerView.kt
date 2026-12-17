package com.saya.akan.lawan.feature_media

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.saya.akan.lawan.R
import com.saya.akan.lawan.ui.theme.MonoFontFamily

private enum class GestureHudType {
  BRIGHTNESS,
  VOLUME,
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun MtVideoPlayerView(
  exoPlayer: ExoPlayer,
  title: String,
  isPlaying: Boolean,
  positionMs: Long,
  durationMs: Long,
  playbackSpeed: Float,
  hasPlaylistMultiple: Boolean,
  onPickAnotherFile: () -> Unit,
  onPrev: () -> Unit,
  onNext: () -> Unit,
  onCycleSpeed: () -> Unit,
  onScreenshot: (Bitmap?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val audioManager = remember(context) {
    context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  }
  val activity = context as? Activity

  var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
  var containerSize by remember { mutableStateOf(IntSize.Zero) }
  var controlsVisible by remember { mutableStateOf(true) }

  var activeHud by remember { mutableStateOf<GestureHudType?>(null) }
  var hudPercent by remember { mutableFloatStateOf(0.5f) }

  val maxVol = remember(audioManager) { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
  var volumeFraction by remember {
    mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat())
  }
  var brightnessFraction by remember {
    mutableFloatStateOf(readInitialBrightness(context, activity))
  }

  // Restore automatic system brightness when leaving video screen
  DisposableEffect(activity) {
    onDispose {
      activity?.window?.let { win ->
        val attrs = win.attributes
        attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        win.attributes = attrs
      }
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(Color.Black)
      .onSizeChanged { containerSize = it }
      .pointerInput(containerSize) {
        detectVerticalDragGestures(
          onDragStart = { offset ->
            val halfW = (containerSize.width / 2f).coerceAtLeast(1f)
            if (offset.x < halfW) {
              activeHud = GestureHudType.BRIGHTNESS
              hudPercent = brightnessFraction
            } else {
              volumeFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
              activeHud = GestureHudType.VOLUME
              hudPercent = volumeFraction
            }
          },
          onDragEnd = { activeHud = null },
          onDragCancel = { activeHud = null },
          onVerticalDrag = { change, dragAmount ->
            change.consume()
            val h = containerSize.height.toFloat().coerceAtLeast(300f)
            val delta = -dragAmount / (h * 0.72f)
            when (activeHud) {
              GestureHudType.BRIGHTNESS -> {
                brightnessFraction = (brightnessFraction + delta).coerceIn(0.05f, 1f)
                hudPercent = brightnessFraction
                activity?.window?.let { win ->
                  val attrs = win.attributes
                  attrs.screenBrightness = brightnessFraction
                  win.attributes = attrs
                }
              }
              GestureHudType.VOLUME -> {
                volumeFraction = (volumeFraction + delta).coerceIn(0f, 1f)
                hudPercent = volumeFraction
                val targetVol = (volumeFraction * maxVol).toInt().coerceIn(0, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
              }
              null -> Unit
            }
          },
        )
      }
      .clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
      ) {
        controlsVisible = !controlsVisible
      }
      .testTag("mt_video_gesture_surface"),
  ) {
    AndroidView(
      factory = { ctx ->
        val inflated = LayoutInflater.from(ctx).inflate(R.layout.view_mt_player, null) as PlayerView
        inflated.player = exoPlayer
        playerViewRef = inflated
        inflated
      },
      update = { view ->
        if (view.player !== exoPlayer) {
          view.player = exoPlayer
        }
        playerViewRef = view
      },
      modifier = Modifier
        .fillMaxSize()
        .testTag("media_video_player_view"),
    )

    // Gesture HUD indicator (Left = Brightness, Right = Volume)
    AnimatedVisibility(
      visible = activeHud != null,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.74f),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (activeHud == GestureHudType.BRIGHTNESS) Icons.Filled.Brightness6 else Icons.Filled.VolumeUp,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
          )
          Text(
            text = "${if (activeHud == GestureHudType.BRIGHTNESS) "Kecerahan" else "Volume"} ${(hudPercent * 100).toInt()}%",
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
            color = Color.White,
          )
        }
      }
    }

    // Minimalist MT-Manager-style Top & Bottom Overlay Controls
    AnimatedVisibility(
      visible = controlsVisible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      Box(modifier = Modifier.fillMaxSize()) {
        // Minimal Top Bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.TopCenter)
            .background(
              Brush.verticalGradient(
                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
              )
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val bmp = (playerViewRef?.videoSurfaceView as? TextureView)?.bitmap
              onScreenshot(bmp)
            },
            modifier = Modifier.testTag("video_screenshot_btn"),
          ) {
            Icon(Icons.Filled.CameraAlt, contentDescription = "Screenshot ke Galeri", tint = Color.White)
          }
          IconButton(onClick = onPickAnotherFile) {
            Icon(Icons.Filled.FolderOpen, contentDescription = "Pilih video lain", tint = Color.White)
          }
        }

        // Subtle Gesture Hint at Middle Edges
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.Center)
            .padding(horizontal = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "↕ Kecerahan",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.45f),
          )
          Text(
            text = "↕ Volume",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.45f),
          )
        }

        // Minimalist Bottom Transport Bar
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .background(
              Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f)),
              )
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
          val maxDur = durationMs.coerceAtLeast(1L).toFloat()
          Slider(
            value = positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
            onValueChange = { exoPlayer.seekTo(it.toLong()) },
            valueRange = 0f..maxDur,
            colors = SliderDefaults.colors(
              thumbColor = Color.White,
              activeTrackColor = Color.White,
              inactiveTrackColor = Color.White.copy(alpha = 0.28f),
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("media_seek_slider"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "${formatVideoTimestamp(positionMs)} / ${formatVideoTimestamp(durationMs)}",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = Color.White.copy(alpha = 0.85f),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
              ) {
                Icon(Icons.Filled.Replay10, contentDescription = "Mundur 10d", tint = Color.White)
              }
              if (hasPlaylistMultiple) {
                IconButton(onClick = onPrev) {
                  Icon(Icons.Filled.SkipPrevious, contentDescription = "Video sebelumnya", tint = Color.White)
                }
              }
              FilledIconButton(
                onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                colors = IconButtonDefaults.filledIconButtonColors(
                  containerColor = Color.White,
                  contentColor = Color.Black,
                ),
                modifier = Modifier
                  .size(48.dp)
                  .clip(CircleShape)
                  .testTag("media_play_pause_btn"),
              ) {
                Icon(
                  imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                  contentDescription = if (isPlaying) "Jeda" else "Putar",
                )
              }
              if (hasPlaylistMultiple) {
                IconButton(onClick = onNext) {
                  Icon(Icons.Filled.SkipNext, contentDescription = "Video berikutnya", tint = Color.White)
                }
              }
              IconButton(
                onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) },
              ) {
                Icon(Icons.Filled.Forward10, contentDescription = "Maju 10d", tint = Color.White)
              }
            }

            TextButton(onClick = onCycleSpeed) {
              Icon(Icons.Filled.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("${playbackSpeed}x", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
          }
          Spacer(Modifier.height(4.dp))
        }
      }
    }
  }
}

private fun readInitialBrightness(context: Context, activity: Activity?): Float {
  val winVal = activity?.window?.attributes?.screenBrightness ?: -1f
  if (winVal in 0f..1f) return winVal
  val sysInt = runCatching {
    Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
  }.getOrDefault(128)
  return (sysInt / 255f).coerceIn(0.1f, 1f)
}

private fun formatVideoTimestamp(millis: Long): String {
  if (millis <= 0L) return "00:00"
  val totalSec = millis / 1000L
  val hours = totalSec / 3600L
  val mins = (totalSec % 3600L) / 60L
  val secs = totalSec % 60L
  return if (hours > 0L) {
    String.format(java.util.Locale.US, "%d:%02d:%02d", hours, mins, secs)
  } else {
    String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
  }
}
