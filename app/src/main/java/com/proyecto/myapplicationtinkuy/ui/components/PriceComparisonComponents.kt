package com.proyecto.myapplicationtinkuy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.model.order.PriceComparison
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen

@Composable
// Muestra el precio original cuando se conserva en el registro.
internal fun OriginalPrice(cents: Long, strikeThrough: Boolean) {
    Text(
        "Precio original: ${formatCents(cents)}",
        style = MaterialTheme.typography.bodySmall,
        color = Muted,
        textDecoration = if (strikeThrough) TextDecoration.LineThrough else TextDecoration.None
    )
}

@Composable
// Muestra el ahorro o incremento de una propuesta respecto del precio original.
internal fun PriceDifference(comparison: PriceComparison, showSavings: Boolean = true) {
    when {
        comparison.differenceCents > 0 -> {
            val percentage = comparison.percentage
            val label = if (percentage.startsWith("<")) percentage else "−$percentage"
            Text(
                "$label de descuento",
                Modifier.background(TinkuyGreen.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelMedium,
                color = TinkuyGreen
            )
            if (showSavings) Text("Ahorro: ${formatCents(comparison.differenceCents)}", color = TinkuyGreen)
        }
        comparison.differenceCents < 0 && showSavings -> Text(
            "Incremento (${comparison.percentage}): + ${formatCents(-comparison.differenceCents)}",
            color = Muted
        )
    }
}
