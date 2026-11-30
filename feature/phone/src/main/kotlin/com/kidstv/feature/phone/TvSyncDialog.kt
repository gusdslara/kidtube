package com.kidstv.feature.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kidstv.core.data.sync.LibraryPreview
import com.kidstv.core.data.sync.SyncOptions
import com.kidstv.core.data.sync.SyncSummary
import com.kidstv.core.designsystem.KidsColors
import com.kidstv.core.network.DiscoveredTv
import com.kidstv.feature.remote.TvSyncUiState

/**
 * "Copy library to the TV": pick the TV found on the Wi-Fi (or type its address), enter the TV's
 * parents' PIN, choose what goes along, and see what the TV received.
 */
@Composable
internal fun TvSyncDialog(
    state: TvSyncUiState,
    preview: LibraryPreview?,
    discoveredTvs: List<DiscoveredTv>,
    initialTvUrl: String?,
    onCopy: (tvUrl: String, pin: String, options: SyncOptions) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var manualEntry by rememberSaveable { mutableStateOf(initialTvUrl != null) }
    var typedUrl by rememberSaveable { mutableStateOf(initialTvUrl.orEmpty()) }
    var pin by rememberSaveable { mutableStateOf("") }
    var likes by rememberSaveable { mutableStateOf(true) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var downloads by rememberSaveable { mutableStateOf(false) }

    // The first TV found is picked for the parents (the usual case: one TV at home).
    LaunchedEffect(discoveredTvs) {
        if (selectedUrl == null && initialTvUrl == null) selectedUrl = discoveredTvs.firstOrNull()?.baseUrl
    }

    val working = state is TvSyncUiState.Working
    val targetUrl = if (manualEntry) typedUrl.trim() else selectedUrl.orEmpty()
    val canCopy = !working && targetUrl.isNotBlank() && pin.trim().length >= 4

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        icon = {
            Icon(
                imageVector = when (state) {
                    is TvSyncUiState.Done -> Icons.Rounded.CheckCircle
                    is TvSyncUiState.Failed -> Icons.Rounded.ErrorOutline
                    else -> Icons.Rounded.Tv
                },
                contentDescription = null,
                tint = when (state) {
                    is TvSyncUiState.Done -> KidsColors.Secondary
                    is TvSyncUiState.Failed -> KidsColors.Danger
                    else -> KidsColors.Primary
                }
            )
        },
        title = { Text(if (state is TvSyncUiState.Done) "Biblioteca copiada" else "Copiar biblioteca para a TV") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                when (state) {
                    is TvSyncUiState.Done -> SyncResult(state.summary)

                    is TvSyncUiState.Working -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(state.step, style = MaterialTheme.typography.bodyMedium)
                    }

                    else -> {
                        PreviewLine(preview)
                        TvPicker(
                            discoveredTvs = discoveredTvs,
                            selectedUrl = selectedUrl,
                            manualEntry = manualEntry,
                            typedUrl = typedUrl,
                            onSelect = {
                                selectedUrl = it
                                manualEntry = false
                            },
                            onToggleManual = { manualEntry = !manualEntry },
                            onTypeUrl = { typedUrl = it }
                        )
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isLetterOrDigit).take(12) },
                            label = { Text("Senha dos pais da TV") },
                            supportingText = { Text("A TV só recebe a cópia com a senha dela.") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Copiar também", style = MaterialTheme.typography.labelLarge, color = KidsColors.TextSecondary)
                        OptionRow("Curtidas da criança", "Ajudam a TV a sugerir vídeos parecidos.", likes) { likes = it }
                        OptionRow("Ajustes dos pais", "A mesma senha, o limite de espaço e a qualidade no 4G.", settings) { settings = it }
                        if ((preview?.downloaded ?: 0) > 0) {
                            OptionRow(
                                "Baixar na TV também",
                                if (preview?.downloaded == 1) {
                                    "O vídeo baixado aqui. Sem isso, a TV toca pela internet."
                                } else {
                                    "Os ${preview?.downloaded} vídeos baixados aqui. Sem isso, a TV toca pela internet."
                                },
                                downloads
                            ) { downloads = it }
                        }
                        if (state is TvSyncUiState.Failed) {
                            Text(state.message, color = KidsColors.Danger, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is TvSyncUiState.Done -> Button(onClick = onDismiss) { Text("Concluir") }

                else -> Button(
                    enabled = canCopy,
                    onClick = { onCopy(targetUrl, pin, SyncOptions(likes = likes, settings = settings, downloads = downloads)) }
                ) { Text("Copiar para a TV") }
            }
        },
        dismissButton = {
            if (state !is TvSyncUiState.Done) {
                TextButton(enabled = !working, onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

@Composable
private fun PreviewLine(preview: LibraryPreview?) {
    if (preview == null) {
        Text("Contando a biblioteca…", style = MaterialTheme.typography.bodyMedium, color = KidsColors.TextSecondary)
        return
    }
    Text(
        text = "${plural(preview.videos, "vídeo", "vídeos")} • ${plural(preview.channels, "canal", "canais")} • " +
            plural(preview.likes, "curtida", "curtidas"),
        style = MaterialTheme.typography.titleSmall
    )
    val notes = buildList {
        add("Downloads não são copiados: a TV toca pela internet ou baixa os dela.")
        if (preview.stayBehind == 1) add("1 vídeo salvo só neste celular fica de fora.")
        if (preview.stayBehind > 1) add("${preview.stayBehind} vídeos salvos só neste celular ficam de fora.")
        add("Nada da TV é apagado: a cópia só adiciona.")
    }
    Text(notes.joinToString(" "), style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
}

@Composable
private fun TvPicker(
    discoveredTvs: List<DiscoveredTv>,
    selectedUrl: String?,
    manualEntry: Boolean,
    typedUrl: String,
    onSelect: (String) -> Unit,
    onToggleManual: () -> Unit,
    onTypeUrl: (String) -> Unit
) {
    if (discoveredTvs.isEmpty()) {
        Text(
            "Procurando a TV no Wi-Fi… Na TV, abra Configurar c/ Celular (área dos pais), no mesmo Wi-Fi deste celular.",
            style = MaterialTheme.typography.bodySmall,
            color = KidsColors.TextSecondary
        )
    } else {
        Text("TV encontrada no Wi-Fi", style = MaterialTheme.typography.labelLarge, color = KidsColors.TextSecondary)
        discoveredTvs.forEach { tv ->
            val selected = !manualEntry && selectedUrl == tv.baseUrl
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(tv.baseUrl) })
            ) {
                RadioButton(selected = selected, onClick = null)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(tv.label, style = MaterialTheme.typography.bodyLarge)
                    Text(tv.baseUrl.removePrefix("http://"), style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
                }
            }
        }
    }
    TextButton(onClick = onToggleManual) {
        Text(if (manualEntry) "Escolher TV encontrada" else "A TV não aparece? Digitar o endereço")
    }
    if (manualEntry) {
        OutlinedTextField(
            value = typedUrl,
            onValueChange = onTypeUrl,
            label = { Text("Endereço da TV") },
            placeholder = { Text("192.168.1.50:8787") },
            supportingText = { Text("Aparece na tela Configurar c/ Celular da TV.") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun OptionRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SyncResult(summary: SyncSummary) {
    val lines = buildList {
        add("${plural(summary.videosAdded, "vídeo novo", "vídeos novos")} na TV" + if (summary.videosAlreadyOnTv > 0) " (${plural(summary.videosAlreadyOnTv, "já estava lá", "já estavam lá")})" else "")
        if (summary.channelsCreated > 0) add(plural(summary.channelsCreated, "canal criado", "canais criados"))
        if (summary.channelsMerged > 0) add(plural(summary.channelsMerged, "canal completado", "canais completados"))
        if (summary.ratingsApplied > 0) add(plural(summary.ratingsApplied, "curtida copiada", "curtidas copiadas"))
        if (summary.downloadsQueued > 0) add("${plural(summary.downloadsQueued, "vídeo", "vídeos")} baixando na TV")
        if (summary.pinApplied) add("A TV agora usa a mesma senha deste celular")
        if (summary.settingsApplied && !summary.pinApplied) add("Ajustes dos pais copiados")
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        Text(
            "A TV também ficou pareada: com o Modo TV ligado, os vídeos tocados aqui vão para ela.",
            style = MaterialTheme.typography.bodySmall,
            color = KidsColors.TextSecondary
        )
    }
}

internal fun plural(n: Int, one: String, many: String): String = if (n == 1) "1 $one" else "$n $many"
