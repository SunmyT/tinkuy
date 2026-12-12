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
import com.proyecto.myapplicationtinkuy.model.order.comparePrices
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.model.order.formatSolesInput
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
import com.proyecto.myapplicationtinkuy.ui.components.PriceDifference
import com.proyecto.myapplicationtinkuy.ui.components.OriginalPrice

// Devuelve la etiqueta en español de un estado de propuesta.
internal fun proposalStatusLabel(status: ProposalStatus): String = when (status) {
    ProposalStatus.PENDING -> "Pendiente"
    ProposalStatus.ACCEPTED -> "Aceptada"
    ProposalStatus.REJECTED -> "Rechazada"
    ProposalStatus.EXPIRED -> "Vencida"
    ProposalStatus.REPLACED -> "Reemplazada"
}

// Devuelve la etiqueta en español del estado de la cotización.
internal fun requestStatusLabel(status: QuoteRequestStatus): String = when (status) {
    QuoteRequestStatus.PENDING -> "Pendiente"
    QuoteRequestStatus.PROPOSED -> "Con propuesta"
    QuoteRequestStatus.ACCEPTED -> "Aceptada"
    QuoteRequestStatus.REJECTED -> "Rechazada"
    QuoteRequestStatus.CANCELED -> "Cancelada"
}

internal val QuoteRequest.isOpenForProposals: Boolean
    get() = status == QuoteRequestStatus.PENDING || status == QuoteRequestStatus.PROPOSED

@Composable
// Muestra las propuestas y solicitudes que corresponden al modo de la cuenta.
internal fun ProposalsScreen(
    go: (Screen) -> Unit,
    state: ProposalUiState,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    incoming: List<QuoteRequest>,
    sent: List<Proposal>,
    onSend: (QuoteRequest, Long, Long, String, String, String) -> Unit,
    producerMode: Boolean,
    producerLoading: Boolean,
    producerLoadFailed: Boolean,
    onRetry: () -> Unit,
    back: () -> Unit,
    products: Map<String, CatalogProduct>,
    openRecord: (Screen, String) -> Unit
) = Page(if (producerMode) Screen.ProducerQuotes else Screen.Proposals, go) {
    val enabled = !state.isSaving
    val today = LocalDate.now(java.time.ZoneId.of("America/Lima"))
    val blockingProposals = sent.filter { it.blocksNewProposal(today) }.groupBy { it.requestId }
    var replyTo by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header(if (producerMode) "Solicitudes recibidas" else "Propuestas recibidas", back = back)
        state.error?.let {
            Text(it, Modifier.padding(horizontal = 23.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
        }
        if (!producerMode && state.createdOrderId != null && state.error == null) {
            Text("Estamos verificando el stock y la aceptación en Firebase. El pedido aún no está confirmado.",
                Modifier.padding(horizontal = 23.dp, vertical = 8.dp), color = Muted)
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
                val product = products[request.productId]
                val productName = product?.name
                Text(productName ?: reference, style = MaterialTheme.typography.titleMedium)
                if (productName != null) Text(reference, color = Muted)
                Text("Cantidad: ${request.quantity}")
                Text("Stock disponible: ${product?.stock ?: "No verificable"}", color = Muted)
                if (product != null && request.quantity > product.stock) {
                    Text("Stock insuficiente para responder esta solicitud.", color = MaterialTheme.colorScheme.error)
                }
                if (request.details.isNotBlank()) Text(request.details)
                val response = blockingProposals[request.id]?.firstOrNull()
                val status = when {
                    !request.isOpenForProposals ->
                        requestStatusLabel(request.status)
                    response == null -> if (request.status == QuoteRequestStatus.PROPOSED) "Puede volver a responderse" else "Pendiente"
                    response.syncStatus == "PENDING_CREATE" -> "Respuesta pendiente de sincronización"
                    else -> "Solicitud respondida"
                }
                Text("${commerceDate(request.createdAt)} · $status", color = Muted)
                if (response == null && request.isOpenForProposals) {
                    OutlinedButton(enabled = enabled && product != null && request.quantity <= product.stock,
                        onClick = { replyTo = request.id }) { Text("Enviar propuesta") }
                }
                TextButton(onClick = { openRecord(Screen.NotificationRequest, request.id) }) { Text("Ver detalle") }
            }
        }
        if (sent.isNotEmpty()) Text("Tus propuestas", Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
        sent.forEach { proposal ->
            val request = incoming.find { it.id == proposal.requestId }
            CommerceCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(request?.let { products[it.productId]?.name } ?: "Propuesta #${proposal.id.take(8)}",
                    style = MaterialTheme.typography.titleMedium)
                ProposalSummary(proposal, request)
                TextButton(onClick = { openRecord(Screen.NotificationProposal, proposal.id) }) { Text("Ver detalle") }
            }
        }
        state.proposals.forEach { item ->
            ProposalCard(
                item = item,
                product = products[item.productId]?.takeIf { it.ownerId == item.proposal.producerId },
                enabled = enabled,
                open = { openRecord(Screen.NotificationProposal, item.proposal.id) },
                accept = { onAccept(item.proposal.id) },
                reject = { onReject(item.proposal.id) }
            )
        }
    }

    incoming.firstOrNull { it.id == replyTo }?.let { request ->
        PrepareProposalDialog(
            request, products[request.productId], today,
            enabled && request.isOpenForProposals && blockingProposals[request.id].isNullOrEmpty(),
            onClose = { replyTo = null },
            onSubmit = { price, original, days, until, details ->
                onSend(request, price, original, days, until, details)
                replyTo = null
            }
        )
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
// Muestra el formulario del productor para calcular y enviar una propuesta.
internal fun PrepareProposalDialog(
    request: QuoteRequest,
    product: CatalogProduct?,
    today: LocalDate,
    canSubmit: Boolean,
    onClose: () -> Unit,
    onSubmit: (Long, Long, String, String, String) -> Unit
) {
    val reference = product?.priceCents?.takeIf { it in 1..MAX_PROPOSAL_CENTS }
    var editedPrice by rememberSaveable(request.id) { mutableStateOf<String?>(null) }
    val price = editedPrice ?: reference?.let(::formatSolesInput).orEmpty()
    var days by rememberSaveable(request.id) { mutableStateOf("") }
    var until by rememberSaveable(request.id) { mutableStateOf<String?>(null) }
    var details by rememberSaveable(request.id) { mutableStateOf("") }
    var calendar by rememberSaveable(request.id) { mutableStateOf(false) }
    val cents = proposalPriceCents(price)
    val total = cents?.let { runCatching { Math.multiplyExact(it, request.quantity.toLong()) }.getOrNull() }
        ?.takeIf { it in 1..MAX_PROPOSAL_CENTS }
    val validDays = (days.toIntOrNull() ?: 0) > 0
    val date = until?.let(LocalDate::parse)
    val stockAllowsProposal = product != null && request.quantity <= product.stock
    val enabled = canSubmit && stockAllowsProposal && reference != null && total != null && validDays && date != null && !date.isBefore(today)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Preparar propuesta") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(product?.name ?: "Producto solicitado", style = MaterialTheme.typography.titleMedium)
                Text("Cantidad solicitada: ${request.quantity}")
                Text("Stock disponible: ${product?.stock ?: "No verificable"}")
                if (!stockAllowsProposal) {
                    Text("Stock insuficiente para esta cantidad.", color = MaterialTheme.colorScheme.error)
                }
                Text(reference?.let { "Precio original: ${formatCents(it)}" } ?: "Precio original no disponible")
                OutlinedTextField(
                    price, { editedPrice = it }, label = { Text("Precio unitario en soles") },
                    prefix = { Text("S/") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, isError = price.isNotBlank() && total == null
                )
                cents?.let { comparePrices(reference, it, request.quantity)?.let { comparison -> PriceDifference(comparison) } }
                Text(
                    total?.let { "Total: ${formatCents(it)}" } ?: "Total: —",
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
            TextButton(enabled = enabled, onClick = {
                val validUntil = until
                if (cents != null && reference != null && validUntil != null) {
                    onSubmit(cents, reference, days, validUntil, details)
                }
            }) {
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
                    // Comprueba si la fecha se puede elegir como vigencia de la propuesta.
                    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= earliest
                    // Comprueba si el año está dentro del rango del selector de fechas.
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
// Muestra los datos de la propuesta seleccionada.
private fun ProposalDetails(proposal: Proposal) {
    proposal.details?.takeIf { it.isNotBlank() }?.let {
        Text("Detalles de la propuesta", style = MaterialTheme.typography.labelLarge)
        Text(it)
    }
}

@Composable
// Muestra los importes y la comparación de precios de una propuesta.
private fun ProposalPrices(proposal: Proposal, quantity: Int?) {
    val unit = proposal.unitPriceCents
    val comparison = proposal.priceComparison(quantity)
    if (comparison != null) {
        proposal.originalUnitPriceCents?.let { OriginalPrice(it, strikeThrough = comparison.differenceCents > 0) }
    }
    Text("Precio unitario: ${formatCents(unit)}")
    comparison?.let { PriceDifference(it) }
}

@Composable
// Resume la cantidad, el precio y las condiciones de la propuesta.
private fun ProposalSummary(proposal: Proposal, request: QuoteRequest?) {
    ProposalPrices(proposal, request?.quantity)
    request?.let { Text("Cantidad: ${it.quantity}") }
    Text("Total: ${formatCents(proposal.totalCents)}", fontWeight = FontWeight.SemiBold)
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
// Muestra una propuesta y las acciones disponibles para la cuenta.
private fun ProposalCard(
    item: ProposalItem,
    product: CatalogProduct?,
    enabled: Boolean,
    open: () -> Unit,
    accept: () -> Unit,
    reject: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val thumbnail = Modifier.size(69.dp).clip(RoundedCornerShape(12.dp))
            if (product != null) Thumb(product, thumbnail)
            else com.proyecto.myapplicationtinkuy.ui.components.ProductPhotoPlaceholder(thumbnail)
            Column(Modifier.weight(1f)) {
                Text(item.title, fontSize = 17.sp)
                Text(item.producer, color = Muted, fontSize = 12.sp)
                Text(item.quantity.toString() + " unid. · " + formatCents(item.proposal.totalCents), fontSize = 14.sp)
            }
        }
        ProposalDecisionButtons(enabled, accept, reject, Modifier.padding(top = 12.dp))
        TextButton(onClick = open, modifier = Modifier.align(Alignment.End)) { Text("Ver detalle") }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = Line)
    }
}

@Composable
// Muestra las acciones para aceptar o rechazar una propuesta vigente.
private fun ProposalDecisionButtons(
    enabled: Boolean,
    accept: () -> Unit,
    reject: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BlackButton("Confirmar", Modifier.weight(1f), enabled = enabled, action = accept)
        OutlinedButton(onClick = reject, enabled = enabled, modifier = Modifier.weight(1f).height(47.dp)) {
            Text("Rechazar")
        }
    }
}
