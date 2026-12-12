package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.data.remote.PublishedReview
import com.proyecto.myapplicationtinkuy.data.remote.ReviewSummary
import com.proyecto.myapplicationtinkuy.data.remote.reviewAuthorName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrderReviewsTest {
    @Test
    // Comprueba que el nombre público de una opinión use el primer nombre y la inicial del apellido.
    fun authorUsesOnlyTheFirstNameAndSurnameInitial() {
        assertEquals("Sunmy T.", reviewAuthorName(" Sunmy Isabel ", " Torres Díaz "))
        assertEquals("Ana Ñ.", reviewAuthorName("Ana Lucía", "Ñahui"))
        assertEquals("Ana", reviewAuthorName("Ana", " "))
        assertNull(reviewAuthorName("ana@example.test", "Torres"))
        assertNull(reviewAuthorName("", "Torres"))
    }

    @Test
    // Comprueba que las opiniones antiguas se cuenten sin asignarles nombres inventados.
    fun legacyReviewsCountWithoutAnInventedAuthor() {
        val summary = ReviewSummary(listOf(
            PublishedReview(5, "", "Ana Ñ.", null),
            PublishedReview(4, "Comentario anterior", null, null),
            PublishedReview(5, "", null, null)
        ))
        assertEquals(3, summary.count)
        assertEquals(mapOf(5 to 2, 4 to 1), summary.distribution)
        assertEquals(14.0 / 3, summary.average, 0.0001)
        assertNull(summary.reviews[1].authorName)
    }
}
