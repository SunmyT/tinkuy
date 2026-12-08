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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.quote.blocksNewProposal
import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_CENTS
import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_DETAILS
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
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
import androidx.compose.runtime.remember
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
import com.proyecto.myapplicationtinkuy.ui.components.CommerceCard
import com.proyecto.myapplicationtinkuy.ui.components.commerceDate
import com.proyecto.myapplicationtinkuy.ui.components.commerceMoney

internal fun proposalStatusLabel(status: ProposalStatus): String = when (status) {
    ProposalStatus.PENDING -> "Pendiente"
    ProposalStatus.ACCEPTED -> "Aceptada"
    ProposalStatus.REJECTED -> "Rechazada"
    ProposalStatus.EXPIRED -> "Vencida"
    ProposalStatus.REPLACED -> "Reemplazada"
}

internal fun requestStatusLabel(status: QuoteRequestStatus): String = when (status) {
    QuoteRequestStatus.PENDING -> "Pendiente"
    QuoteRequestStatus.PROPOSED -> "Con propuesta"
    QuoteRequestStatus.ACCEPTED -> "Aceptada"
    QuoteRequestStatus.REJECTED -> "Rechazada"
    QuoteRequestStatus.CANCELED -> "Cancelada"
}

@Composable
internal fun ProposalsScreen(
    go: (Screen) -> Unit,
    state: ProposalUiState,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    incoming: List<QuoteRequest>,
    sent: List<Proposal>,
    onSend: (QuoteRequest, String, String, String, String) -> Unit,
    producerMode: Boolean,
    producerLoading: Boolean,
    producerLoadFailed: Boolean,
    onRetry: () -> Unit,
    back: () -> Unit,
    products: Map<String, CatalogProduct>
) = Page(if (producerMode) Screen.ProducerQuotes else Screen.Proposals, go) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var sentDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = state.proposals.firstOrNull { it.proposal.id == selectedId }
    val enabled = !state.isSaving
    val today = LocalDate.now(java.time.ZoneId.of("America/Lima"))
    val blockingProposals = sent.filter { it.blocksNewProposal(today) }.groupBy { it.requestId }
    var replyTo by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header(if (producerMode) "Solicitudes recibidas" else "Propuestas recibidas", back = back)
        state.error?.let {
            Text(it, Modifier.padding(horizontal = 23.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
        }
        if (producerMode) when {
            producerLoading -> Text("Cargando solicitudes…", Modifier.padding(24.dp), color = Muted)
            producerLoadFailed -> Column(Modifier.padding(24.dp)) {
                Text("No pudimos cargar las solicitudes.")
                TextButton(onClick = onRetry) { Text("Reintentar") }
            }
            incoming.isEmpty() -> Text("Aún no tienes solicitudes recibidas.", Modifier.padding(24.dp), color = Muted)
        } else when {
            state.isLoading -> Text("Cargando propuestas…", Modifier.padding(24.dp), color = Muted)
            state.isEmpty -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("No tienes propuestas por revisar.", color = Muted)
            }
        }
        incoming.forEach { request ->
            CommerceCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                val reference = "Solicitud #${request.id.take(8)}"
                val productName = products[request.productId]?.name
                Text(productName ?: reference, style = MaterialTheme.typography.titleMedium)
                if (productName != null) Text(reference, color = Muted)
                Text("Cantidad: ${request.quantity}")
                if (request.details.isNotBlank()) Text(request.details)
                val response = blockingProposals[request.id]?.firstOrNull()
                val status = when {
                    request.status !in setOf(QuoteRequestStatus.PENDING, QuoteRequestStatus.PROPOSED) ->
                        requestStatusLabel(request.status)
                    response == null -> if (request.status == QuoteRequestStatus.PROPOSED) "Puede volver a responderse" else "Pendiente"
                    response.syncStatus == "PENDING_CREATE" -> "Respuesta pendiente de sincronización"
                    else -> "Solicitud respondida"
                }
                Text("${commerceDate(request.createdAt)} · $status", color = Muted)
                if (response == null && request.status in setOf(QuoteRequestStatus.PENDING, QuoteRequestStatus.PROPOSED)) {
                    OutlinedButton(enabled = enabled, onClick = { replyTo = request.id }) { Text("Enviar propuesta") }
                }
            }
        }
        if (sent.isNotEmpty()) Text("Tus propuestas", Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
        sent.forEach { proposal ->
            val request = incoming.find { it.id == proposal.requestId }
            CommerceCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(request?.let { products[it.productId]?.name } ?: "Propuesta #${proposal.id.take(8)}",
                    style = MaterialTheme.typography.titleMedium)
                ProposalSummary(proposal, request)
                TextButton(onClick = { sentDetailId = proposal.id }) { Text("Ver detalle") }
            }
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

    sent.find { it.id == sentDetailId }?.let { proposal ->
        val request = incoming.find { it.id == proposal.requestId }
        AlertDialog(
            onDismissRequest = { sentDetailId = null },
            title = { Text(request?.let { products[it.productId]?.name } ?: "Detalle de propuesta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Propuesta #${proposal.id.take(8)}")
                    ProposalSummary(proposal, request)
                    Text("Registrada: ${commerceDate(proposal.createdAt)}")
                    if (request != null && request.details.isNotBlank()) Text("Observaciones del comprador: ${request.details}")
                }
            },
            confirmButton = { TextButton(onClick = { sentDetailId = null }) { Text("Cerrar") } }
        )
    }

    incoming.firstOrNull { it.id == replyTo }?.let { request ->
        PrepareProposalDialog(
            request, products[request.productId], today, enabled && blockingProposals[request.id].isNullOrEmpty(),
            onClose = { replyTo = null },
            onSubmit = { price, days, until, details ->
                onSend(request, price, days, until, details)
                replyTo = null
            }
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
                    Text("Precio por unidad: " + commerceMoney(item.proposal.unitPriceCents))
                    Text("Plazo estimado: " + item.proposal.estimatedDays + " días")
                    Text("Vigente hasta: " + item.proposal.validUntil)
                    ProposalDetails(item.proposal)
                    Text("Total: " + commerceMoney(item.proposal.totalCents), fontWeight = FontWeight.SemiBold)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrepareProposalDialog(
    request: QuoteRequest,
    product: CatalogProduct?,
    today: LocalDate,
    canSubmit: Boolean,
    onClose: () -> Unit,
    onSubmit: (String, String, String, String) -> Unit
) {
    val reference = product?.priceCents?.takeIf { it > 0 }
    var editedPrice by rememberSaveable(request.id) { mutableStateOf<String?>(null) }
    val price = editedPrice ?: reference?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()
    var days by rememberSaveable(request.id) { mutableStateOf("") }
    var until by rememberSaveable(request.id) { mutableStateOf<String?>(null) }
    var details by rememberSaveable(request.id) { mutableStateOf("") }
    var calendar by rememberSaveable(request.id) { mutableStateOf(false) }
    val cents = proposalPriceCents(price)
    val total = cents?.let { runCatching { Math.multiplyExact(it, request.quantity.toLong()) }.getOrNull() }
        ?.takeIf { it in 1..MAX_PROPOSAL_CENTS }
    val validDays = (days.toIntOrNull() ?: 0) > 0
    val date = until?.let(LocalDate::parse)
    val enabled = canSubmit && total != null && validDays && date != null && !date.isBefore(today)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Preparar propuesta") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(product?.name ?: "Producto solicitado", style = MaterialTheme.typography.titleMedium)
                Text("Cantidad solicitada: ${request.quantity}")
                OutlinedTextField(
                    price, { editedPrice = it }, label = { Text("Precio unitario en soles") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, isError = price.isNotBlank() && total == null
                )
                if (reference != null && cents != null && cents < reference) {
                    val discount = (reference - cents).toDouble() * 100 / reference
                    Text("Descuento: " + String.format(java.util.Locale.forLanguageTag("es-PE"), "%.2f %%", discount))
                }
                Text(
                    total?.let { "Total: ${commerceMoney(it)}" } ?: "Total: —",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedTextField(
                    days, { days = it }, label = { Text("Plazo en días") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, isError = days.isNotBlank() && !validDays
                )
                OutlinedTextField(
                    details, { if (it.length <= MAX_PROPOSAL_DETAILS) details = it },
                    label = { Text("Detalles de la propuesta (opcional)") },
                    supportingText = { Text("${details.length}/$MAX_PROPOSAL_DETAILS") },
                    minLines = 2
                )
                OutlinedButton(onClick = { calendar = true }) {
                    Text(date?.let { "Vigencia: $it" } ?: "Seleccionar vigencia")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = enabled, onClick = { until?.let { onSubmit(price, days, it, details) } }) {
                Text("Guardar para envío")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } }
    )
    if (calendar) {
        val earliest = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = remember(earliest) {
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= earliest
                    override fun isSelectableYear(year: Int) = year >= today.year
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { calendar = false },
            confirmButton = {
                val selected = picker.selectedDateMillis
                TextButton(enabled = selected != null && selected >= earliest, onClick = {
                    until = selected?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toString() }
                    calendar = false
                }) { Text("Elegir") }
            },
            dismissButton = { TextButton(onClick = { calendar = false }) { Text("Cancelar") } }
        ) { DatePicker(state = picker, showModeToggle = false) }
    }
}

@Composable
private fun ProposalDetails(proposal: Proposal) {
    proposal.details?.takeIf { it.isNotBlank() }?.let {
        Text("Detalles de la propuesta", style = MaterialTheme.typography.labelLarge)
        Text(it)
    }
}

@Composable
internal fun ProposalSummary(proposal: Proposal, request: QuoteRequest?) {
    Text("Precio unitario: ${commerceMoney(proposal.unitPriceCents)}")
    request?.let { Text("Cantidad: ${it.quantity}") }
    Text("Total: ${commerceMoney(proposal.totalCents)}", fontWeight = FontWeight.SemiBold)
    Text("Plazo estimado: ${proposal.estimatedDays} días")
    Text("Vigencia: ${proposal.validUntil}")
    Text(if (proposal.syncStatus == "CREATE_REJECTED") "Envío rechazado" else proposalStatusLabel(proposal.status), color = Muted)
    ProposalDetails(proposal)
    Text(when (proposal.syncStatus) {
        "SYNCED" -> "Envío confirmado"
        "REMOTE_HISTORY" -> "Registro histórico"
        "CREATE_REJECTED" -> proposal.syncError ?: "No se pudo enviar la propuesta"
        else -> "Guardada · pendiente de sincronización"
    }, color = Muted)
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
                Text(item.quantity.toString() + " unid. · " + commerceMoney(item.proposal.totalCents), fontSize = 14.sp)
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
