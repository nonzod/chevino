package app.chevino.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingTest {
    @Test
    fun `mezzi punti`() {
        val r = Rating(7)
        assertEquals(3.5, r.stars, 0.0)
        assertEquals(3, r.fullStars)
        assertTrue(r.hasHalf)
        assertEquals("3.5", r.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `sotto 1 stella non valido`() {
        Rating(1)
    }

    @Test
    fun `media arrotondata al mezzo punto`() {
        assertEquals(Rating(7), Rating.average(listOf(Rating(6), Rating(8), Rating(7))))
        assertEquals(Rating(9), Rating.average(listOf(Rating(8), Rating(9), Rating(9))))  // 4.33 -> 4.5
        assertNull(Rating.average(emptyList()))
    }

    @Test
    fun `fromStars limita al range`() {
        assertEquals(Rating(10), Rating.fromStars(7.0))
        assertEquals(Rating(2), Rating.fromStars(0.0))
    }
}
