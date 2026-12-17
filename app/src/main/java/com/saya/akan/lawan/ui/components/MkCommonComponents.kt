package com.saya.akan.lawan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.AccentRose
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun FileTypeBadge(
  category: FileCategory,
  extension: String,
  modifier: Modifier = Modifier,
  size: Dp = 40.dp,
) {
  val (icon, tint, bgAlpha) = when (category) {
    FileCategory.FOLDER -> Triple(Icons.Filled.Folder, MaterialTheme.colorScheme.primary, 0.14f)
    FileCategory.APK -> Triple(Icons.Filled.Android, AccentEmerald, 0.16f)
    FileCategory.ARCHIVE -> Triple(Icons.Filled.Archive, AccentAmber, 0.16f)
    FileCategory.DEX -> Triple(Icons.Filled.Memory, AccentCyan, 0.16f)
    FileCategory.NATIVE_LIB -> Triple(Icons.Filled.SettingsApplications, AccentRose, 0.16f)
    FileCategory.CODE -> Triple(Icons.Filled.Code, AccentCyan, 0.14f)
    FileCategory.SMALI -> Triple(Icons.Filled.Code, AccentAmber, 0.14f)
    FileCategory.XML_ARSC -> Triple(Icons.Filled.DataObject, AccentEmerald, 0.14f)
    FileCategory.JSON -> Triple(Icons.Filled.DataObject, AccentCyan, 0.14f)
    FileCategory.TEXT -> Triple(Icons.Filled.Description, MaterialTheme.colorScheme.onSurface, 0.10f)
    FileCategory.IMAGE -> Triple(Icons.Filled.Image, AccentEmerald, 0.14f)
    FileCategory.AUDIO -> Triple(Icons.Filled.AudioFile, AccentAmber, 0.14f)
    FileCategory.VIDEO -> Triple(Icons.Filled.VideoFile, AccentRose, 0.14f)
    FileCategory.PDF -> Triple(Icons.Filled.PictureAsPdf, AccentRose, 0.16f)
    FileCategory.DOC_WORD -> Triple(Icons.Filled.Description, AccentCyan, 0.16f)
    FileCategory.DOC_EXCEL -> Triple(Icons.Filled.TableChart, AccentEmerald, 0.16f)
    FileCategory.DOC_PPT -> Triple(Icons.Filled.Slideshow, AccentAmber, 0.16f)
    FileCategory.CERT -> Triple(Icons.Filled.Security, AccentAmber, 0.16f)
    FileCategory.BINARY -> Triple(Icons.Filled.InsertDriveFile, MaterialTheme.colorScheme.onSurfaceVariant, 0.10f)
  }

  Surface(
    modifier = modifier.size(size),
    shape = RoundedCornerShape(10.dp),
    color = tint.copy(alpha = bgAlpha),
    border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
  ) {
    Box(contentAlignment = Alignment.Center) {
      if (category == FileCategory.FOLDER || extension.isBlank()) {
        Icon(
          imageVector = icon,
          contentDescription = category.name,
          tint = tint,
          modifier = Modifier.size(size * 0.56f),
        )
      } else {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = category.name,
            tint = tint,
            modifier = Modifier.size(size * 0.44f),
          )
          Text(
            text = extension.take(4).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
              fontFamily = MonoFontFamily,
              fontWeight = FontWeight.Bold,
            ),
            color = tint,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
fun MonochromeSectionCard(
  title: String,
  subtitle: String? = null,
  icon: ImageVector? = null,
  modifier: Modifier = Modifier,
  trailing: (@Composable () -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    tonalElevation = 1.dp,
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (icon != null) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (!subtitle.isNullOrBlank()) {
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (trailing != null) {
          trailing()
        }
      }
      Spacer(Modifier.height(10.dp))
      content()
    }
  }
}

@Composable
fun MonoTagChip(
  label: String,
  color: Color = MaterialTheme.colorScheme.primary,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(6.dp),
    color = color.copy(alpha = 0.12f),
    border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
      color = color,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
    )
  }
}
