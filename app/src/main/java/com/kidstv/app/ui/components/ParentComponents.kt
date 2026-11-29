package com.kidstv.app.ui.components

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
import com.kidstv.app.data.db.DownloadStatus
import com.kidstv.app.data.db.PlaylistWithVideos
import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.youtube.YouTubeSearchResult
import com.kidstv.app.ui.ParentInsights
import com.kidstv.app.ui.YouTubeSearchUiState
import com.kidstv.app.ui.theme.KidsColors
import com.kidstv.app.util.Formatters

/** Progresso dos downloads em andamento (id do vídeo -> 0..1), lido pelas miniaturas. */
val LocalDownloadProgress = compositionLocalOf<Map<Long, Float>> { emptyMap() }

/** Selo no canto inferior direito da miniatura: baixado (ícone) ou baixando (anel de progresso). */
@Composable
fun DownloadBadge(video: VideoEntity, modifier: Modifier = Modifier) {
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

/**
 * Ponto único para os pais adicionarem vídeos: um só campo que busca no YouTube
 * ou, se receber um link do YouTube, adiciona o vídeo direto. Também abre o
 * seletor de vídeos salvos no aparelho. Cada resultado da busca pode ser
 * adicionado só para streaming ou adicionado e já baixado para tocar offline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YouTubeSearchPanel(
    state: YouTubeSearchUiState,
    catalogByYoutubeId: Map<String, VideoEntity>,
    playlists: List<PlaylistWithVideos>,
    interests: List<String>,
    onSearch: (String) -> Unit,
    onLoadMore: () -> Unit,
    onAdd: (YouTubeSearchResult, download: Boolean, playlistId: Long?) -> Unit,
    onDownloadExisting: (Long) -> Unit,
    onAddLink: (url: String, playlistId: Long?) -> Unit,
    onPickLocal: ((playlistId: Long?) -> Unit)?,
    modifier: Modifier = Modifier,
    onActivity: () -> Unit = {}
) {
    var query by remember(state.query) { mutableStateOf(state.query) }
    // Só uma prévia tocando por vez; e o vídeo aberto na tela "Assistir"
    var previewingId by remember(state.query) { mutableStateOf<String?>(null) }
    var watching by remember { mutableStateOf<YouTubeSearchResult?>(null) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val doSearch: (String) -> Unit = { q -> focusManager.clearFocus(); onSearch(q) }
    // Só trata como link quando parece URL do YouTube: palavras de 11 letras
    // (ex.: "dinossauros") também casariam com o padrão de ID puro.
    val isLink = remember(query) {
        query.contains("youtu", ignoreCase = true) &&
            com.kidstv.app.util.YouTubeUrlParser.extractVideoId(query) != null
    }
    var targetPlaylistId by remember { mutableStateOf<Long?>(null) }
    var showPlMenu by remember { mutableStateOf(false) }
    val addLink: () -> Unit = {
        if (isLink) {
            focusManager.clearFocus()
            onAddLink(query.trim(), targetPlaylistId)
            query = ""
        }
    }

    watching?.let { start ->
        YouTubeWatchDialog(
            start = start,
            catalogByYoutubeId = catalogByYoutubeId,
            playlists = playlists,
            targetPlaylistId = targetPlaylistId,
            onTargetPlaylistChange = { targetPlaylistId = it },
            onAdd = { r, download, plId -> onActivity(); onAdd(r, download, plId) },
            onDownloadExisting = { onActivity(); onDownloadExisting(it) },
            onActivity = onActivity,
            onDismiss = { watching = null }
        )
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Buscar no YouTube ou colar link") },
                    placeholder = { Text("Ex.: músicas infantis, dinossauros...") },
                    supportingText = if (isLink) {
                        { Text("Link do YouTube reconhecido: toque em Adicionar.") }
                    } else null,
                    singleLine = true,
                    leadingIcon = {
                        Icon(if (isLink) Icons.Rounded.Link else Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Limpar busca")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = if (isLink) ImeAction.Done else ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { doSearch(query) },
                        onDone = { addLink() }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLink) {
                        Button(onClick = addLink) {
                            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Adicionar")
                        }
                    } else {
                        Button(onClick = { doSearch(query) }, enabled = query.isNotBlank() && !state.isLoading) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Buscar")
                        }
                    }
                    if (playlists.isNotEmpty()) {
                        Box(modifier = Modifier.weight(1f)) {
                            val name = playlists.firstOrNull { it.playlist.id == targetPlaylistId }?.playlist?.name
                            OutlinedButton(onClick = { showPlMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (name != null) "Canal: $name" else "Só no Início",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DropdownMenu(expanded = showPlMenu, onDismissRequest = { showPlMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Só no Início (sem canal)") },
                                    onClick = { targetPlaylistId = null; showPlMenu = false }
                                )
                                playlists.forEach { pwv ->
                                    DropdownMenuItem(
                                        text = { Text("Canal ${pwv.playlist.channelNumber} • ${pwv.playlist.name}") },
                                        onClick = { targetPlaylistId = pwv.playlist.id; showPlMenu = false }
                                    )
                                }
                            }
                        }
                    }
                }
                if (onPickLocal != null) {
                    TextButton(
                        onClick = { onPickLocal(targetPlaylistId) },
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ou escolher vídeo salvo no aparelho")
                    }
                }
                if (interests.isNotEmpty()) {
                    Text(
                        "Sugestões a partir do que a criança gostou:",
                        style = MaterialTheme.typography.labelMedium,
                        color = KidsColors.TextSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        interests.forEach { term ->
                            OutlinedButton(
                                onClick = { query = term; doSearch(term) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(14.dp), tint = KidsColors.Danger)
                                Spacer(Modifier.width(4.dp))
                                Text(term, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        when {
            state.isLoading -> item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            state.error != null -> item {
                Text(state.error, color = KidsColors.Danger, style = MaterialTheme.typography.bodyMedium)
            }

            state.searched && state.results.isEmpty() -> item {
                Text("Nada encontrado para \"${state.query}\".", style = MaterialTheme.typography.bodyMedium)
            }

            !state.searched -> item {
                Text(
                    "A criança nunca vê esta busca: só o que você salvar aparece no app dela. " +
                        "Segure a miniatura (ou passe o mouse) para uma prévia sem som; toque para assistir com som e ver vídeos parecidos. " +
                        "\"Salvar\" toca por streaming; \"Baixar\" salva no aparelho para tocar mesmo sem internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = KidsColors.TextSecondary
                )
            }
        }

        items(state.results, key = { it.videoId }) { result ->
            YouTubeResultCard(
                result = result,
                existing = catalogByYoutubeId[result.videoId],
                previewing = previewingId == result.videoId,
                onPreviewChange = { on ->
                    previewingId = if (on) result.videoId else previewingId.takeIf { it != result.videoId }
                },
                onOpen = { previewingId = null; onActivity(); watching = result },
                onAdd = { download -> onAdd(result, download, targetPlaylistId) },
                onDownloadExisting = onDownloadExisting
            )
        }

        if (state.nextPage != null && state.results.isNotEmpty()) {
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (state.isLoadingMore) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    } else {
                        TextButton(onClick = onLoadMore) { Text("Carregar mais resultados") }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeResultCard(
    result: YouTubeSearchResult,
    existing: VideoEntity?,
    previewing: Boolean,
    onPreviewChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onAdd: (download: Boolean) -> Unit,
    onDownloadExisting: (Long) -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (previewing) KidsColors.Primary else KidsColors.Border),
        colors = CardDefaults.cardColors(containerColor = KidsColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Miniatura grande, como no YouTube: segurar = prévia sem som; tocar = assistir
            YouTubePreviewThumbnail(
                result = result,
                existing = existing,
                previewing = previewing,
                onPreviewChange = onPreviewChange,
                onOpen = onOpen,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Assistir", onClick = onOpen)
            ) {
                Text(result.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        result.channel ?: "YouTube",
                        result.viewCount.takeIf { it > 0 }?.let { "${Formatters.compactCount(it)} visualizações" }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = KidsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            YouTubeSaveActions(
                existing = existing,
                onSave = { onAdd(false) },
                onDownload = { onAdd(true) },
                onDownloadExisting = onDownloadExisting,
                modifier = Modifier.fillMaxWidth()
            )
            if (existing?.downloadStatus == DownloadStatus.FAILED && existing.downloadError != null) {
                Text(existing.downloadError, style = MaterialTheme.typography.bodySmall, color = KidsColors.Warning)
            }
        }
    }
}

/** Painel dos pais: o que a criança gostou, não gostou, mais viu e o que o app vai recomendar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParentInsightsPanel(
    insights: ParentInsights,
    onClearStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmClear by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(Icons.Rounded.Timer, "Tempo assistido", Formatters.formatDuration(insights.totalWatchMs), Modifier.weight(1f))
                StatTile(Icons.Rounded.SignalCellularAlt, "Vídeos vistos", insights.totalPlays.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(Icons.Rounded.ThumbUp, "Gostou", insights.liked.size.toString(), Modifier.weight(1f))
                StatTile(Icons.Rounded.ThumbDown, "Não gostou", insights.disliked.size.toString(), Modifier.weight(1f))
            }
        }
        if (insights.interests.isNotEmpty()) {
            item {
                InsightSection("Interesses percebidos") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        insights.interests.forEach {
                            Surface(color = KidsColors.PrimaryContainer, shape = RoundedCornerShape(999.dp)) {
                                Text(it, style = MaterialTheme.typography.labelMedium, color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
            }
        }
        item {
            InsightSection("Gostou") {
                VideoLines(insights.liked.map { it to null }, empty = "Nenhum \"gostei\" ainda.")
            }
        }
        item {
            InsightSection("Não gostou") {
                VideoLines(insights.disliked.map { it to null }, empty = "Nenhum \"não gostei\" ainda.")
            }
        }
        item {
            InsightSection("Mais assistidos") {
                VideoLines(
                    insights.mostWatched.map { (v, s) -> v to "${Formatters.formatDuration(s.totalWatchMs)} • ${s.playCount}x • terminou ${s.completedCount}x" },
                    empty = "Ainda sem dados de visualização."
                )
            }
        }
        if (insights.oftenSkipped.isNotEmpty()) {
            item {
                InsightSection("Costuma pular logo no começo") {
                    VideoLines(insights.oftenSkipped.map { (v, s) -> v to "pulou ${s.skipCount} de ${s.playCount} vezes" }, empty = "")
                }
            }
        }
        item {
            InsightSection("Próximas recomendações para a criança") {
                VideoLines(insights.topRecommended.map { it.video to it.reason }, empty = "Adicione vídeos ao catálogo.")
                Text(
                    "O app aprende com gostei/não gostei, com o que ela assiste até o fim, repete ou pula, e com títulos e canais parecidos. Tudo fica só neste aparelho.",
                    style = MaterialTheme.typography.bodySmall,
                    color = KidsColors.TextSecondary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        item {
            if (confirmClear) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Apagar curtidas e estatísticas?", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { confirmClear = false }) { Text("Cancelar") }
                    Button(
                        onClick = { confirmClear = false; onClearStats() },
                        colors = ButtonDefaults.buttonColors(containerColor = KidsColors.Danger)
                    ) { Text("Apagar") }
                }
            } else {
                TextButton(onClick = { confirmClear = true }) {
                    Text("Zerar curtidas e estatísticas", color = KidsColors.Danger)
                }
            }
        }
    }
}

@Composable
private fun StatTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier) {
    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, KidsColors.Border),
        colors = CardDefaults.cardColors(containerColor = KidsColors.Surface),
        modifier = modifier
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, tint = KidsColors.Primary, modifier = Modifier.size(20.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun InsightSection(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, KidsColors.Border),
        colors = CardDefaults.cardColors(containerColor = KidsColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun VideoLines(items: List<Pair<VideoEntity, String?>>, empty: String) {
    if (items.isEmpty()) {
        if (empty.isNotEmpty()) Text(empty, style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (video, detail) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VideoThumbnail(
                    video = video,
                    showLabel = false,
                    modifier = Modifier
                        .width(88.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp))
                )
                Column(Modifier.weight(1f)) {
                    Text(video.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (detail != null) {
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
