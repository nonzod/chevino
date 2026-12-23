package app.chevino.ui.wine

import app.chevino.core.model.UserId
import app.chevino.core.model.Wine
import app.chevino.core.model.WineId
import org.junit.Assert.assertEquals
import org.junit.Test

class PriceSearchTest {
    private fun wine(producer: String, name: String) = Wine(WineId("w"), producer, name, createdBy = UserId("me"))

    @Test fun queryWithAndWithoutYear() {
        assertEquals("Gaja Barbaresco 2019", priceQuery(wine("Gaja", "Barbaresco"), 2019))
        assertEquals("Gaja Barbaresco", priceQuery(wine("Gaja", "Barbaresco"), null))
    }

    @Test fun queryDoesNotRepeatProducer() {
        assertEquals("Tenuta San Guido Sassicaia", priceTerms(wine("San Guido", "Tenuta San Guido Sassicaia")))
        assertEquals("Château Margaux", priceTerms(wine("Château Margaux", "margaux")))
        assertEquals("Sassicaia", priceTerms(wine("  ", " Sassicaia ")))
    }

    @Test fun urlsAreEncoded() {
        val w = wine("Château d'Yquem", "Lur & Saluces")
        assertEquals(
            "https://www.vivino.com/search/wines?q=Ch%C3%A2teau+d%27Yquem+Lur+%26+Saluces+2001",
            PriceSite.Vivino.url(w, 2001),
        )
        assertEquals(
            "https://www.wine-searcher.com/find/Ch%C3%A2teau+d%27Yquem+Lur+%26+Saluces/2001",
            PriceSite.WineSearcher.url(w, 2001),
        )
        assertEquals("https://www.wine-searcher.com/find/Gaja+Barbaresco", PriceSite.WineSearcher.url(wine("Gaja", "Barbaresco"), null))
    }
}
