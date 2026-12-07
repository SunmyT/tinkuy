package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.proyecto.myapplicationtinkuy.model.quote.QuoteRequest
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.model.quote.QuoteRequestStatus
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.ui.components.BlackButton
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.components.Thumb
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import java.util.Locale

private fun money(cents: Long): String =
    "S/ " + String.format(Locale.US, "%d.%02d", cents / 100, cents % 100)

@Composable
internal fun ProposalsScreen(
    go: (Screen) -> Unit,
    state: ProposalUiState,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    incoming: List<QuoteRequest>,
    sent: List<Proposal>,
    onSend: (QuoteRequest, String, String, String) -> Unit,
    producerMode: Boolean,
    producerLoading: Boolean,
    producerLoadFailed: Boolean,
    onRetry: () -> Unit
) = Page(if (producerMode) Screen.ProducerQuotes else Screen.Proposals, go) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = state.proposals.firstOrNull { it.proposal.id == selectedId }
    val enabled = !state.isSaving
    var replyTo by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header(if (producerMode) "Solicitudes recibidas" else "Propuestas recibidas") { go(Screen.History) }
        state.error?.let {
            Text(it, Modifier.padding(horizontal = 23.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
        }
        val openRequests = incoming.filter { it.status == QuoteRequestStatus.PENDING || it.status == QuoteRequestStatus.PROPOSED }
        if (producerMode) when {
            producerLoading -> Text("Cargando solicitudes…", Modifier.padding(24.dp), color = Muted)
            producerLoadFailed -> Column(Modifier.padding(24.dp)) {
                Text("No pudimos cargar las solicitudes.")
                TextButton(onClick = onRetry) { Text("Reintentar") }
            }
            openRequests.isEmpty() -> Text("No tienes solicitudes pendientes.", Modifier.padding(24.dp), color = Muted)
        } else when {
            state.isLoading -> Text("Cargando propuestas…", Modifier.padding(24.dp), color = Muted)
            state.isEmpty -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("No tienes propuestas por revisar.", color = Muted)
            }
        }
        openRequests.forEach { request ->
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text("Solicitud recibida: ${request.productId} · ${request.quantity} unidades")
                Text(request.details)
                OutlinedButton(enabled = enabled, onClick = { replyTo = request.id }) { Text("Enviar propuesta") }
            }
        }
        if (sent.isNotEmpty()) Text("Tus propuestas", Modifier.padding(24.dp))
        sent.forEach { proposal ->
            val status = when (proposal.status) {
                ProposalStatus.PENDING -> "Pendiente"
                ProposalStatus.ACCEPTED -> "Aceptada"
                ProposalStatus.REJECTED -> "Rechazada"
                ProposalStatus.EXPIRED -> "Vencida"
            }
            Text(money(proposal.totalCents) + " · " + status, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        }
        state.proposals.forEach { item ->
            ProposalCard(
                item = item,
                enabled = enabled,
                open = { selectedId = item.proposal.id },
                accept = { onAccept(item.proposal.id) },
                reject = { onReject(item.proposal.id) }
            )
        }
    }

    incoming.firstOrNull { it.id == replyTo }?.let { request ->
        var price by rememberSaveable(request.id) { mutableStateOf("") }
        var days by rememberSaveable(request.id) { mutableStateOf("") }
        var until by rememberSaveable(request.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { replyTo = null },
            title = { Text("Preparar propuesta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(price, { price = it }, label = { Text("Precio unitario en soles") })
                    OutlinedTextField(days, { days = it }, label = { Text("Plazo en días") })
                    OutlinedTextField(until, { until = it }, label = { Text("Vigencia (AAAA-MM-DD)") })
                }
            },
            confirmButton = {
                TextButton(enabled = enabled, onClick = {
                    onSend(request, price, days, until)
                    replyTo = null
                }) { Text("Guardar para envío") }
            },
            dismissButton = { TextButton(onClick = { replyTo = null }) { Text("Cancelar") } }
        )
    }

    detail?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedId = null },
            title = { Text(item.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.producer)
                    Text("Cantidad: " + item.quantity)
                    Text("Precio por unidad: " + money(item.proposal.unitPriceCents))
                    Text("Plazo estimado: " + item.proposal.estimatedDays + " días")
                    Text("Vigente hasta: " + item.proposal.validUntil)
                    Text("Total: " + money(item.proposal.totalCents), fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = {
                TextButton(enabled = enabled, onClick = {
                    selectedId = null
                    onAccept(item.proposal.id)
                }) { Text("Aceptar propuesta") }
            },
            dismissButton = { TextButton(onClick = { selectedId = null }) { Text("Cerrar") } }
        )
    }
}

@Composable
private fun ProposalCard(
    item: ProposalItem,
    enabled: Boolean,
    open: () -> Unit,
    accept: () -> Unit,
    reject: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item.product?.let { Thumb(it, Modifier.size(69.dp).clip(RoundedCornerShape(12.dp))) }
            Column(Modifier.weight(1f)) {
                Text(item.title, fontSize = 17.sp)
                Text(item.producer, color = Muted, fontSize = 12.sp)
                Text(item.quantity.toString() + " unid. · " + money(item.proposal.totalCents), fontSize = 14.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BlackButton("Confirmar", Modifier.weight(1f), enabled = enabled, action = accept)
            OutlinedButton(onClick = reject, enabled = enabled, modifier = Modifier.weight(1f).height(47.dp)) {
                Text("Rechazar")
            }
        }
        TextButton(onClick = open, modifier = Modifier.align(Alignment.End)) { Text("Ver detalle") }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = Line)
    }
}
