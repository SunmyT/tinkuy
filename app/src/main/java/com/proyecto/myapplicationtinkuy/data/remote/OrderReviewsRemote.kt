package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

internal data class ReviewTarget(val id: String, val lineIndex: Int = -1)
internal data class PublishedReview(val stars: Int, val comment: String, val authorName: String?, val date: Date?)
internal data class ReviewSummary(val reviews: List<PublishedReview>) {
    val count = reviews.size
    val distribution = reviews.groupingBy { it.stars }.eachCount()
    val average = if (count == 0) 0.0 else reviews.sumOf { it.stars }.toDouble() / count
}

internal data class ReviewDraft(val target: ReviewTarget, val stars: Int, val comment: String = "")

internal class OrderReviewsRemote @Inject constructor(private val firestore: FirebaseFirestore) {
    // Ubica la colección de opiniones del producto o del productor indicado.
    private fun collection(target: ReviewTarget) =
        firestore.collection(if (target.lineIndex >= 0) "products" else "publicProducers")
            .document(target.id).collection("reviews")

    // Consulta qué productos y qué productor ya fueron valorados en el pedido.
    suspend fun published(orderId: String, targets: List<ReviewTarget>): Set<ReviewTarget> = coroutineScope {
        targets.map { target ->
            async { target.takeIf { collection(it).document(orderId).get(Source.SERVER).await().exists() } }
        }.awaitAll().filterNotNull().toSet()
    }

    // Obtiene el nombre público del productor asociado al UID indicado.
    suspend fun producerName(uid: String): String =
        firestore.collection("publicProducers").document(uid).get().await().getString("name").orEmpty()

    // Publica las valoraciones nuevas en una transacción que respeta las ya registradas.
    suspend fun submit(orderId: String, buyerId: String, drafts: List<ReviewDraft>): Set<ReviewTarget> {
        require(drafts.isNotEmpty() && drafts.all { it.stars in 1..5 && it.comment.length <= 500 })
        val documents = drafts.associateWith { collection(it.target).document(orderId) }
        val profile = firestore.collection("users").document(buyerId)
        return firestore.runTransaction { transaction ->
            // Comprueba qué opiniones ya existen antes de escribir para que un reintento no las duplique.
            val missing = documents.filterValues { !transaction.get(it).exists() }
            if (missing.isNotEmpty()) {
                // Lee el perfil privado para guardar solo el nombre abreviado, sin publicar el UID.
                val account = transaction.get(profile)
                val author = reviewAuthorName(account.getString("names"), account.getString("surnames"))
                    ?: throw IllegalStateException("Incomplete review author")
                missing.forEach { (draft, document) ->
                    transaction.set(document, mapOf(
                        "authorName" to author,
                        "lineIndex" to draft.target.lineIndex,
                        "stars" to draft.stars,
                        "comment" to draft.comment.trim(),
                        "createdAt" to FieldValue.serverTimestamp()
                    ))
                }
            }
            drafts.map { it.target }.toSet()
        }.await()
    }

    // Calcula el promedio y la distribución a partir de las opiniones guardadas.
    suspend fun summary(target: ReviewTarget): ReviewSummary {
        val reviews = collection(target).orderBy("createdAt", Query.Direction.DESCENDING)
            .get().await().documents.mapNotNull { document ->
                val stars = document.getLong("stars")?.takeIf { it in 1L..5L }?.toInt()
                    ?: return@mapNotNull null
                PublishedReview(stars, document.getString("comment").orEmpty(),
                    document.getString("authorName"), document.getTimestamp("createdAt")?.toDate())
            }
        return ReviewSummary(reviews)
    }
}

private val reviewNamePart = Regex("[\\p{L}\\p{M}][\\p{L}\\p{M}'’-]*")
private val reviewNameWhitespace = Regex("[ \\t\\n\\r\\u000b\\u000c]+")

// Obtiene el primer nombre y la inicial del apellido a partir del perfil de la cuenta.
internal fun reviewAuthorName(names: String?, surnames: String?): String? {
    val first = names.orEmpty().trim().split(reviewNameWhitespace, limit = 2).first()
    if (!reviewNamePart.matches(first)) return null
    val surname = surnames.orEmpty().trim()
    if (surname.isEmpty()) return first
    val codePoint = surname.codePointAt(0)
    if (!Character.isLetter(codePoint)) return null
    return "$first ${String(Character.toChars(codePoint))}."
}
