package com.proyecto.myapplicationtinkuy.ui.screens.quote

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.model.quote.MAX_QUOTE_NOTE_LENGTH
import com.proyecto.myapplicationtinkuy.model.quote.ShopQuote
import com.proyecto.myapplicationtinkuy.ui.components.BlackButton
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.components.Thumb
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
internal fun QuoteScreen(
    product: CatalogProduct,
    go: (Screen) -> Unit,
    isSaving: Boolean,
    error: String?,
    onSave: (requestId: String, quantity: Int, note: String) -> Unit
) = Page(Screen.Quote, go) {
    var quantityText by rememberSaveable(product.id) { mutableStateOf("1") }
    var note by rememberSaveable(product.id) { mutableStateOf("") }
    var requestId by rememberSaveable(product.id) { mutableStateOf(UUID.randomUUID().toString()) }
    var attempted by rememberSaveable(product.id) { mutableStateOf(false) }
    val quantity = quantityText.trim().toIntOrNull()?.takeIf { it > 0 }
    val quantityError = attempted && quantity == null

    Column(Modifier.fillMaxSize()) {
        Header("Solicitar cotización") { go(Screen.Detail) }

        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Thumb(product, Modifier.size(70.dp).clip(RoundedCornerShape(10.dp)))
                Column {
                    Text(product.name, style = MaterialTheme.typography.titleMedium, color = Ink)
                    Text(listOf(product.producer, product.region).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = Muted)
                }
            }

            OutlinedTextField(
                value = quantityText,
                onValueChange = { value ->
                    if (value != quantityText) {
                        quantityText = value
                        requestId = UUID.randomUUID().toString()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSaving,
                label = { Text("Cantidad requerida") },
                supportingText = if (quantityError) {
                    { Text("Ingresa una cantidad entera mayor que cero.") }
                } else null,
                isError = quantityError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                shape = RoundedCornerShape(12.dp)
            )

            OutlinedTextField(
                value = note,
                onValueChange = { value ->
                    if (value != note && value.length <= MAX_QUOTE_NOTE_LENGTH) {
                        note = value
                        requestId = UUID.randomUUID().toString()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSaving,
                label = { Text("Observaciones (opcional)") },
                supportingText = { Text("${note.length} / $MAX_QUOTE_NOTE_LENGTH") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp)
            )

            Text(
                "La solicitud quedará guardada en este dispositivo.",
                style = MaterialTheme.typography.bodyMedium,
                color = Muted
            )
            if (error != null) {
                Text(error, color = MaterialTheme.colorScheme.error)
            }
            BlackButton(
                label = if (isSaving) "Guardando…" else "Guardar solicitud",
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSaving
            ) {
                attempted = true
                if (quantity != null) onSave(requestId, quantity, note)
            }
        }
    }
}

@Composable
internal fun QuoteSavedScreen(go: (Screen) -> Unit) = Page(Screen.QuoteDone, go, bottom = false) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(
            "Solicitud guardada",
            color = Ink,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Tu solicitud se guardó en este dispositivo. Puedes consultarla en Mis cotizaciones.",
            color = Muted,
            textAlign = TextAlign.Center
        )
        BlackButton("Ver mis cotizaciones") { go(Screen.Requests) }
    }
}

@Composable
internal fun QuoteRequestsScreen(
    go: (Screen) -> Unit,
    quotes: List<ShopQuote>,
    message: String? = null,
    onBack: () -> Unit = { go(Screen.History) }
) = Page(Screen.Requests, go) {
    Column(Modifier.fillMaxSize()) {
        Header("Solicitudes de cotización", back = onBack)

        if (quotes.isEmpty()) {
            Text(message ?: "Aún no tienes solicitudes guardadas.", Modifier.padding(24.dp), color = Muted)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (message != null) item { Text(message, color = Muted) }
                items(quotes, key = { it.requestId }) { quote -> QuoteCard(quote) }
            }
        }
    }
}

@Composable
private fun QuoteCard(quote: ShopQuote) {
    val date = remember(quote.createdAtMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("es-PE"))
            .format(Date(quote.createdAtMillis))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(quote.title, style = MaterialTheme.typography.titleMedium, color = Ink)
            Text(quote.producer, style = MaterialTheme.typography.bodyMedium, color = Muted)
            val quantityLabel = if (quote.quantity == 1) "1 unidad" else "${quote.quantity} unidades"
            Text(quantityLabel, style = MaterialTheme.typography.bodyMedium, color = Ink)
            if (quote.note.isNotBlank()) {
                Text(quote.note, style = MaterialTheme.typography.bodyMedium, color = Ink)
            }
            Text("Guardada localmente · $date", style = MaterialTheme.typography.labelMedium, color = Muted)
        }
    }
}
