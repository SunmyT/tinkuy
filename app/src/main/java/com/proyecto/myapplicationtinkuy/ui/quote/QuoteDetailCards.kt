package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.order.comparePrices
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.model.quote.ShopQuote
import com.proyecto.myapplicationtinkuy.ui.components.CommerceCard
import com.proyecto.myapplicationtinkuy.ui.components.OrderAmount
import com.proyecto.myapplicationtinkuy.ui.components.OriginalPrice
import com.proyecto.myapplicationtinkuy.ui.components.PriceDifference
import com.proyecto.myapplicationtinkuy.ui.components.ProductPhotoPlaceholder
import com.proyecto.myapplicationtinkuy.ui.components.Thumb
import com.proyecto.myapplicationtinkuy.ui.components.commerceDate
import com.proyecto.myapplicationtinkuy.ui.order.dateFormat
import com.proyecto.myapplicationtinkuy.ui.order.quantityLabel
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen
import java.time.LocalDate

@Composable
// Muestra los datos principales de la solicitud seleccionada.
internal fun QuoteDetailHeader(
    title: String,
    createdAt: Long,
    status: String,
    highlighted: Boolean,
    note: String? = null
) = CommerceCard {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.size(44.dp), shape = RoundedCornerShape(12.dp), color = TinkuyGreen.copy(alpha = 0.10f)) {
            Box(contentAlignment = Alignment.Center) { TinkuyIcon(AppIcon.Clipboard, tint = TinkuyGreen) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DetailTitle(title)
            if (createdAt > 0) {
                Text(commerceDate(createdAt), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            val accent = if (highlighted) TinkuyGreen else Muted
            Surface(shape = RoundedCornerShape(8.dp), color = accent.copy(alpha = 0.10f)) {
                Text(status, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = accent,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    note?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
}

@Composable
// Muestra el producto que se va a cotizar junto con sus datos principales.
internal fun QuoteProductCard(product: CatalogProduct?, quote: ShopQuote?, quantity: Int?) = CommerceCard {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val photo = Modifier.size(68.dp).clip(RoundedCornerShape(10.dp))
        if (product != null && product.imagePath.isNotBlank()) Thumb(product, photo) else ProductPhotoPlaceholder(photo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            DetailTitle(quote?.title?.takeIf { it.isNotBlank() && it != quote.productId }
                ?: product?.name?.takeIf { it.isNotBlank() }
                ?: "Producto solicitado")
            (quote?.producer?.takeIf { it.isNotBlank() } ?: product?.producer?.takeIf { it.isNotBlank() })?.let {
                Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
            quantity?.takeIf { it > 0 }?.let {
                Text("Cantidad solicitada: ${it.quantityLabel()}", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// Calcula el cambio de precio de la propuesta con los importes guardados.
internal fun Proposal.priceComparison(quantity: Int?) = (quantity ?: if (unitPriceCents > 0 && totalCents % unitPriceCents == 0L) {
    (totalCents / unitPriceCents).takeIf { it in 1..Int.MAX_VALUE }?.toInt()
} else null)?.let { comparePrices(originalUnitPriceCents, unitPriceCents, it) }

@Composable
// Muestra los importes y la comparación de precios de una propuesta.
internal fun ProposalPriceCard(proposal: Proposal, quantity: Int?, producerView: Boolean, canDecide: Boolean) = CommerceCard {
    DetailTitle("Resumen económico")
    val comparison = proposal.priceComparison(quantity)
    proposal.originalUnitPriceCents?.takeIf { it > 0 }?.let {
        OriginalPrice(it, strikeThrough = (comparison?.differenceCents ?: 0L) > 0)
    }
    OrderAmount("Precio unitario propuesto", proposal.unitPriceCents)
    comparison?.let {
        PriceDifference(it, showSavings = it.differenceCents < 0)
        if (it.differenceCents > 0) {
            val amount = formatCents(it.differenceCents)
            val message = when {
                producerView -> "Ahorro para el comprador: $amount"
                canDecide -> "¡Ahorrarás $amount!"
                proposal.status == ProposalStatus.ACCEPTED -> "¡Ahorraste $amount!"
                else -> "Ahorro ofrecido: $amount"
            }
            Text(message, color = TinkuyGreen, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
    HorizontalDivider(color = Line)
    OrderAmount(if (proposal.status == ProposalStatus.ACCEPTED) "Total acordado" else "Total de la propuesta",
        proposal.totalCents, emphasized = true)
}

@Composable
// Muestra las condiciones y los detalles guardados de la propuesta.
internal fun ProposalConditionsCard(proposal: Proposal, requestDetails: String?) {
    val expiry = runCatching { LocalDate.parse(proposal.validUntil) }.getOrNull()
    val details = proposal.details?.takeIf { it.isNotBlank() }
    val notes = requestDetails?.takeIf { it.isNotBlank() }
    if (proposal.estimatedDays <= 0 && expiry == null && details == null && notes == null) return
    CommerceCard {
        DetailTitle("Condiciones")
        if (proposal.estimatedDays > 0) {
            val days = proposal.estimatedDays
            DetailValue(AppIcon.Clock, "Plazo estimado", if (days == 1) "1 día" else "$days días")
        }
        expiry?.let { DetailValue(AppIcon.Calendar, "Vigente hasta", it.format(dateFormat)) }
        details?.let { DetailValue(AppIcon.Clipboard, "Detalles adicionales", it) }
        notes?.let { DetailValue(AppIcon.Clipboard, "Observaciones de la solicitud", it) }
    }
}

@Composable
// Muestra las notas que escribió el comprador en su solicitud.
internal fun RequestNotesCard(notes: String) {
    if (notes.isBlank()) return
    CommerceCard { DetailValue(AppIcon.Clipboard, "Observaciones de la solicitud", notes) }
}

@Composable
// Muestra las acciones correspondientes al estado y al papel de la cuenta.
internal fun ProposalDetailActions(enabled: Boolean, accept: () -> Unit, reject: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = accept, enabled = enabled, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = TinkuyGreen)) {
            Text("Aceptar propuesta")
        }
        val error = MaterialTheme.colorScheme.error
        OutlinedButton(onClick = reject, enabled = enabled, modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, if (enabled) error else Line),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = error)) {
            Text("Rechazar propuesta")
        }
    }
}

@Composable
// Presenta el título de un bloque de información del producto.
private fun DetailTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold)
}

@Composable
// Presenta un dato del producto junto a su etiqueta.
private fun DetailValue(icon: AppIcon, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TinkuyIcon(icon, Modifier.size(18.dp), tint = TinkuyGreen)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
