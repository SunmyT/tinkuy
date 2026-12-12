package com.proyecto.myapplicationtinkuy.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
// Dibuja una tarjeta con información de una operación comercial.
internal fun CommerceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Line)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

// Muestra una fecha de una operación comercial en el formato de la interfaz.
internal fun commerceDate(millis: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("es-PE")).format(Date(millis))
