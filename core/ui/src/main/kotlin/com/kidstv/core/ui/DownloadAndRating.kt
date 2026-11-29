package com.kidstv.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kidstv.core.model.DownloadStatus
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.Video
import com.kidstv.core.model.YouTubeVideoSummary
import com.kidstv.core.model.ParentInsights
import com.kidstv.core.designsystem.KidsColors
import com.kidstv.core.common.Formatters

/** Progresso dos downloads em andamento (id do vídeo -> 0..1), lido pelas miniaturas. */
val LocalDownloadProgress = compositionLocalOf<Map<Long, Float>> { emptyMap() }

/** Selo no canto inferior direito da miniatura: baixado (ícone) ou baixando (anel de progresso). */
@Composable
fun DownloadBadge(video: Video, modifier: Modifier = Modifier) {
    val progress = LocalDownloadProgress.current[video.id]
    when {
        video.isDownloadedYouTube -> Surface(
            color = KidsColors.Secondary,
            shape = RoundedCornerShape(999.dp),
            modifier = modifier.size(26.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Baixado no aparelho",
                    tint = Color(0xFF052E16),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        progress != null || video.downloadStatus == DownloadStatus.QUEUED ||
            video.downloadStatus == DownloadStatus.DOWNLOADING -> Surface(
            color = Color.Black.copy(alpha = 0.72f),
            shape = RoundedCornerShape(999.dp),
            modifier = modifier.size(26.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (progress != null && progress > 0f) {
                    CircularProgressIndicator(
                        progress = { progress },
                        strokeWidth = 2.5.dp,
                        color = KidsColors.Secondary,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        color = KidsColors.Secondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/** Botões grandes de gostei / não gostei para a criança. */
@Composable
fun RatingButtons(
    rating: Int,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: androidx.compose.ui.unit.Dp = 48.dp
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledIconToggleButton(
            checked = rating > 0,
            onCheckedChange = { onLike() },
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = KidsColors.SurfaceVariant,
                contentColor = KidsColors.TextPrimary,
                checkedContainerColor = KidsColors.Secondary,
                checkedContentColor = Color(0xFF052E16)
            ),
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(Icons.Rounded.ThumbUp, contentDescription = if (rating > 0) "Gostei (marcado)" else "Gostei")
        }
        FilledIconToggleButton(
            checked = rating < 0,
            onCheckedChange = { onDislike() },
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = KidsColors.SurfaceVariant,
                contentColor = KidsColors.TextPrimary,
                checkedContainerColor = KidsColors.Danger,
                checkedContentColor = Color.White
            ),
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(Icons.Rounded.ThumbDown, contentDescription = if (rating < 0) "Não gostei (marcado)" else "Não gostei")
        }
    }
}

