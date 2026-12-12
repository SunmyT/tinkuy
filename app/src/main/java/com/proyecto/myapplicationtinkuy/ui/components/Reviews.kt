package com.proyecto.myapplicationtinkuy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.proyecto.myapplicationtinkuy.data.remote.OrderReviewsRemote
import com.proyecto.myapplicationtinkuy.data.remote.PublishedReview
import com.proyecto.myapplicationtinkuy.data.remote.ReviewDraft
import com.proyecto.myapplicationtinkuy.data.remote.ReviewSummary
import com.proyecto.myapplicationtinkuy.data.remote.ReviewTarget
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen
import java.text.DateFormat
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val ReviewGold = Color(0xFFA96E00)
private val ReviewGreen = TinkuyGreen.copy(alpha = 0.10f)
private val RatingLabels = listOf("Muy malo", "Malo", "Regular", "Bueno", "Excelente")

@Composable
// Muestra las opiniones verificadas y sus estadísticas, o el estado vacío.
internal fun PublicReviews(remote: OrderReviewsRemote, target: ReviewTarget, modifier: Modifier = Modifier) {
    val summary by key(target) {
        produceState<Result<ReviewSummary>?>(null, remote, target) {
            value = reviewResult { remote.summary(target) }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Opiniones de compradores", style = MaterialTheme.typography.titleSmall)
        val data = summary?.getOrNull()
        when {
            summary == null -> Text("Cargando opiniones…", style = MaterialTheme.typography.bodySmall, color = Muted)
            data == null -> Text("No se pudieron consultar las opiniones.", style = MaterialTheme.typography.bodySmall)
            data.count == 0 -> Text("Aún no hay opiniones", style = MaterialTheme.typography.bodySmall, color = Muted)
            else -> ReviewBreakdown(data)
        }
    }
}

@Composable
// Muestra el promedio, la distribución y las opiniones del destinatario.
private fun ReviewBreakdown(summary: ReviewSummary) {
    val average = NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(summary.average)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(average, style = MaterialTheme.typography.headlineMedium, color = TinkuyGreen, fontWeight = FontWeight.Bold)
        Column {
            ReviewStars(summary.average.roundToInt(), "$average de 5 estrellas")
            Text(if (summary.count == 1) "1 opinión" else "${summary.count} opiniones",
                style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
    for (stars in 5 downTo 1) {
        val count = summary.distribution[stars] ?: 0
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("$stars ★", color = ReviewGold, style = MaterialTheme.typography.labelSmall)
            LinearProgressIndicator(
                progress = { count.toFloat() / summary.count }, modifier = Modifier.weight(1f),
                color = ReviewGold, trackColor = Line
            )
            Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
    summary.reviews.forEach { review ->
        HorizontalDivider(color = Line)
        ReviewEntry(review)
    }
}

@Composable
// Muestra el autor público, las estrellas y los datos de una opinión verificada.
private fun ReviewEntry(review: PublishedReview) {
    val author = review.authorName?.takeIf(String::isNotBlank)
    val date = review.date?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(it) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        author?.let {
            val initials = it.split(' ').joinToString("") { part -> part.take(1) }.uppercase()
            Box(Modifier.size(36.dp).background(ReviewGreen, CircleShape), contentAlignment = Alignment.Center) {
                Text(initials, style = MaterialTheme.typography.labelMedium, color = TinkuyGreen)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            author?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ReviewStars(review.stars)
                date?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
            }
            Text("Compra verificada", style = MaterialTheme.typography.labelSmall, color = TinkuyGreen)
            if (review.comment.isNotBlank()) Text(review.comment, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
// Dibuja cinco estrellas para representar la puntuación de forma accesible.
private fun ReviewStars(stars: Int, description: String = "$stars de 5 estrellas") {
    Text("★".repeat(stars) + "☆".repeat(5 - stars), color = ReviewGold,
        modifier = Modifier.semantics { contentDescription = description })
}

@Composable
// Abre el formulario para valorar los productos del pedido y la atención del productor.
internal fun OrderReviewActions(order: ShopOrder, remote: OrderReviewsRemote, products: List<CatalogProduct>) {
    var open by rememberSaveable(order.id) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Dejar una opinión")
    }
    if (open && order.items.isNotEmpty()) ReviewForm(order, remote, products) { open = false }
}

@Composable
// Muestra el producto adquirido y permite valorar el producto y la atención.
private fun ReviewForm(order: ShopOrder, remote: OrderReviewsRemote, products: List<CatalogProduct>, close: () -> Unit) {
    val targets = remember(order) { order.items.mapIndexed { index, item -> ReviewTarget(item.productId, index) } }
    val producer = ReviewTarget(order.producerId)
    var index by rememberSaveable(order.id) { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    val previous by produceState<Result<Set<ReviewTarget>>?>(null, order.id, retry) {
        value = null
        value = reviewResult { remote.published(order.id, targets + producer) }
    }
    val producerName by produceState("", order.producerId) {
        value = reviewResult { remote.producerName(order.producerId) }.getOrDefault("")
    }
    var submitted by remember { mutableStateOf(emptySet<ReviewTarget>()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var producerStars by rememberSaveable(order.id) { mutableIntStateOf(0) }
    var productStars by rememberSaveable(order.id, index) { mutableIntStateOf(0) }
    var comment by rememberSaveable(order.id, index) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val target = targets[index]
    val item = order.items[index]
    val product = products.find { it.id == item.productId }
    val published = previous?.getOrNull().orEmpty() + submitted
    val productDone = target in published
    val producerDone = producer in published

    Dialog(onDismissRequest = { if (!saving) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.safeDrawingPadding().fillMaxSize()) {
                Header("Dejar una opinión", back = { if (!saving) close() })
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (targets.size > 1) {
                        order.items.forEachIndexed { position, line ->
                            FilterChip(selected = index == position, enabled = !saving, onClick = {
                                index = position
                                error = null
                            }, label = {
                                Text(if (targets[position] in published) "${line.productName} · Publicada" else line.productName)
                            })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CloudPhoto(product?.imagePath.orEmpty(), Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)),
                            ::ProductPhotoPlaceholder)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.productName, style = MaterialTheme.typography.titleMedium)
                            val name = producerName.ifBlank { product?.producer.orEmpty() }
                            if (name.isNotBlank()) Text(name, color = Muted, style = MaterialTheme.typography.bodySmall)
                            Text("Pedido entregado", color = TinkuyGreen, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    when {
                        previous == null -> Text("Consultando opiniones…", style = MaterialTheme.typography.bodySmall)
                        previous?.isFailure == true -> TextButton(onClick = { retry++ }) { Text("Reintentar consulta") }
                        else -> {
                            Text("¿Qué te pareció el producto?", style = MaterialTheme.typography.titleMedium)
                            if (productDone) {
                                Text("Opinión del producto publicada", color = TinkuyGreen)
                            } else {
                                RatingPicker(productStars, !saving, "producto") { productStars = it }
                                RatingLabels.getOrNull(productStars - 1)?.let { Text(it, color = Muted) }
                                OutlinedTextField(
                                    value = comment, onValueChange = { if (it.length <= 500) comment = it },
                                    modifier = Modifier.fillMaxWidth(), enabled = !saving, maxLines = 4,
                                    label = { Text("Cuéntanos tu experiencia") },
                                    placeholder = { Text("¿Qué te gustó del producto?") }
                                )
                            }
                            HorizontalDivider(color = Line)
                            Text("¿Cómo fue la atención del productor?", style = MaterialTheme.typography.titleMedium)
                            if (producerDone) {
                                Text("Valoración del productor publicada", color = TinkuyGreen)
                            } else {
                                Text("Valoración opcional", color = Muted, style = MaterialTheme.typography.bodySmall)
                                RatingPicker(producerStars, !saving, "productor") { rating ->
                                    producerStars = if (producerStars == rating) 0 else rating
                                }
                            }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (!productDone || !producerDone) {
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = TinkuyGreen),
                                    enabled = !saving && (if (productDone) producerStars > 0 else productStars > 0),
                                    onClick = {
                                        val drafts = buildList {
                                            if (!productDone) add(ReviewDraft(target, productStars, comment))
                                            if (!producerDone && producerStars > 0) add(ReviewDraft(producer, producerStars))
                                        }
                                        saving = true
                                        error = null
                                        scope.launch {
                                            try {
                                                submitted = submitted + remote.submit(order.id, order.buyerId, drafts)
                                                producerStars = 0
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: IllegalStateException) {
                                                error = "Revisa el nombre de tu perfil antes de publicar."
                                            } catch (_: Exception) {
                                                error = "No se pudo confirmar la publicación. Puedes reintentar."
                                            } finally {
                                                saving = false
                                            }
                                        }
                                    }
                                ) { Text(if (saving) "Publicando…" else "Publicar opinión") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
// Muestra cinco estrellas y comunica la puntuación seleccionada.
private fun RatingPicker(stars: Int, enabled: Boolean, target: String, choose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..5).forEach { rating ->
            IconButton(
                onClick = { choose(rating) }, enabled = enabled,
                modifier = Modifier.weight(1f).semantics {
                    contentDescription = "$rating de 5 estrellas para $target"
                    selected = rating == stars
                }
            ) {
                Text(if (rating <= stars) "★" else "☆", color = ReviewGold, fontSize = 28.sp)
            }
        }
    }
}

// Ejecuta una operación y transforma sus fallos en un resultado que puede mostrar la interfaz.
private suspend fun <T> reviewResult(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
