package com.kidstv.feature.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kidstv.core.common.Formatters
import com.kidstv.core.data.sync.SyncSummary
import com.kidstv.core.designsystem.KidsColors
import com.kidstv.core.model.StorageSnapshot
import com.kidstv.core.network.TvSyncState
import com.kidstv.feature.remote.TvQrSessionState

/**
 * "Configurar c/ Celular": the two quick ways to fill the TV. Copy the child's phone library over
 * the Wi-Fi, or scan the QR code with any phone to add videos from a web page served by the TV.
 */
@Composable
internal fun TvSetupScreen(
    tvName: String,
    hasPinConfigured: Boolean,
    qrState: TvQrSessionState,
    syncState: TvSyncState,
    storage: StorageSnapshot,
    onRetry: () -> Unit,
    onOpenChannels: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Android TV gives the content ~690 dp next to the menu: both cards side by side.
        val wide = maxWidth >= 600.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Configurar a TV pelo celular", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Escolha um jeito. Os dois usam o Wi-Fi de casa: deixe o celular na mesma rede desta TV.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KidsColors.TextSecondary
                )
            }
            val phoneCard: @Composable (Modifier) -> Unit = { m ->
                CopyFromPhoneCard(tvName, qrState.url, syncState, onRetry, onOpenChannels, m)
            }
            val qrCard: @Composable (Modifier) -> Unit = { m ->
                QrCard(hasPinConfigured, qrState, 168.dp, m)
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    phoneCard(Modifier.weight(1f))
                    qrCard(Modifier.weight(1f))
                }
            } else {
                phoneCard(Modifier.fillMaxWidth())
                qrCard(Modifier.fillMaxWidth())
            }
            Text(
                text = "Espaço da TV para vídeos baixados: ${Formatters.formatBytes(storage.remainingAllowedBytes)} livres de " +
                    Formatters.formatBytes(storage.quotaBytes) + ".",
                style = MaterialTheme.typography.bodySmall,
                color = KidsColors.TextSecondary
            )
        }
    }
}

@Composable
private fun SetupCard(icon: ImageVector, title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KidsColors.Border),
        colors = CardDefaults.cardColors(containerColor = KidsColors.Surface),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = KidsColors.Primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun CopyFromPhoneCard(
    tvName: String,
    serverUrl: String?,
    syncState: TvSyncState,
    onRetry: () -> Unit,
    onOpenChannels: () -> Unit,
    modifier: Modifier
) {
    SetupCard(Icons.Rounded.PhoneAndroid, "Copiar do celular da criança", modifier) {
        Text(
            "O celular já tem os vídeos, canais e curtidas? Copie tudo para esta TV.",
            style = MaterialTheme.typography.bodyMedium
        )
        Step(1, "No KidTube do celular: Pais › Ajustes › Copiar biblioteca para a TV.")
        Step(2, "Escolha a TV \"$tvName\" e digite a senha dos pais desta TV.")
        if (serverUrl != null) {
            AddressChip(serverUrl.substringBefore("/?").removePrefix("http://"))
        } else {
            OutlinedButton(onClick = onRetry) { Text("Tentar de novo") }
        }
        SyncStatus(syncState, onOpenChannels)
    }
}

@Composable
private fun SyncStatus(state: TvSyncState, onOpenChannels: () -> Unit) {
    when (state) {
        TvSyncState.Idle -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = KidsColors.TextSecondary)
            Spacer(Modifier.width(10.dp))
            Text("Esperando o celular…", style = MaterialTheme.typography.bodyMedium, color = KidsColors.TextSecondary)
        }

        is TvSyncState.Receiving -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("Recebendo de ${state.sourceDevice}…", style = MaterialTheme.typography.bodyMedium)
        }

        is TvSyncState.Done -> Surface(
            color = KidsColors.Secondary.copy(alpha = 0.12f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, KidsColors.Secondary.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = KidsColors.Secondary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Copiado de ${state.summary.sourceDevice.ifBlank { "celular" }}",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(summaryText(state.summary), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onOpenChannels) { Text("Ver os canais") }
            }
        }

        is TvSyncState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = KidsColors.Danger)
            Spacer(Modifier.width(8.dp))
            Text(state.message, style = MaterialTheme.typography.bodyMedium, color = KidsColors.Danger)
        }
    }
}

internal fun summaryText(s: SyncSummary): String = buildList {
    add(countText(s.videosAdded, "vídeo novo", "vídeos novos") + if (s.videosAlreadyOnTv > 0) " (${countText(s.videosAlreadyOnTv, "já estava aqui", "já estavam aqui")})" else "")
    if (s.channelsCreated > 0) add(countText(s.channelsCreated, "canal criado", "canais criados"))
    if (s.channelsMerged > 0) add(countText(s.channelsMerged, "canal completado", "canais completados"))
    if (s.ratingsApplied > 0) add(countText(s.ratingsApplied, "curtida", "curtidas"))
    if (s.downloadsQueued > 0) add(countText(s.downloadsQueued, "download na fila", "downloads na fila"))
    if (s.pinApplied) add("mesma senha do celular")
}.joinToString(" • ")

private fun countText(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

@Composable
private fun QrCard(hasPinConfigured: Boolean, qrState: TvQrSessionState, qrSize: Dp, modifier: Modifier) {
    SetupCard(Icons.Rounded.QrCode2, "Sem o app no celular? QR Code", modifier) {
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.size(qrSize).align(Alignment.CenterHorizontally)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val bitmap = qrState.qrBitmap
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "QR Code para abrir a página da TV no celular",
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                } else {
                    Text(qrState.error ?: "Gerando QR Code…", color = Color.Black, modifier = Modifier.padding(12.dp))
                }
            }
        }
        Step(1, "Aponte a câmera de qualquer celular para o código.")
        Step(2, if (hasPinConfigured) "Digite a senha dos pais desta TV." else "Crie a senha dos pais.")
        Step(3, "Busque no YouTube, cole vários links e monte os canais.")
        Text(
            "No celular da criança com KidTube, a página também oferece copiar a biblioteca.",
            style = MaterialTheme.typography.bodySmall,
            color = KidsColors.TextSecondary
        )
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(color = KidsColors.PrimaryContainer, shape = RoundedCornerShape(50), modifier = Modifier.size(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text("$n", style = MaterialTheme.typography.labelLarge, color = KidsColors.TextPrimary)
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun AddressChip(address: String) {
    Surface(
        color = KidsColors.SurfaceVariant,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, KidsColors.Border)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("Endereço da TV (se o celular não achar)", style = MaterialTheme.typography.labelMedium, color = KidsColors.TextSecondary)
            Spacer(Modifier.height(2.dp))
            Text(address, style = MaterialTheme.typography.titleMedium, color = KidsColors.Primary)
        }
    }
}
