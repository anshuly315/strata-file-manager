package app.strata.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStepsTest {
    @Test fun `the steps go lines, tiles, six card sizes, large`() {
        val views = (0..HomeSteps.last(6)).map { HomeSteps.view(it, 6) }
        assertEquals(listOf(HomeView.LINES, HomeView.TILES) + List(6) { HomeView.CARDS } + HomeView.LARGE, views)
    }

    @Test fun `a size kept from before lands on the same cards step`() {
        for (old in 0..5) assertEquals(old, HomeSteps.size(old + 2, 6, 2))
        assertEquals(2, HomeSteps.size(0, 6, 2))
        assertEquals(2, HomeSteps.size(1, 6, 2))
        assertEquals(4, HomeSteps.size(8, 6, 2))
    }

    @Test fun `a card's own size counts only in the cards view`() {
        assertEquals(CardSize.L, HomeSteps.card(HomeView.CARDS, "recent", CardSize.L))
        assertEquals(CardSize.M, HomeSteps.card(HomeView.CARDS, "recent", null))
        assertEquals(CardSize.S, HomeSteps.card(HomeView.TILES, "recent", CardSize.L))
        assertEquals(CardSize.M, HomeSteps.card(HomeView.TILES, "categories", null))
        assertEquals(CardSize.L, HomeSteps.card(HomeView.LARGE, "storage", CardSize.S))
    }

    /** A size picked in Tiles or Large takes Home to Cards with what was on screen; it used to change nothing. */
    @org.junit.Test
    fun leavingTilesOrLargeKeepsWhatEachCardShowed() {
        val ids = listOf("storage", "recent", "categories")
        val chosen = mapOf("recent" to CardSize.L)
        assertEquals(mapOf("storage" to CardSize.S, "recent" to CardSize.S, "categories" to CardSize.M), HomeSteps.keptSizes(HomeView.TILES, ids, chosen))
        assertEquals(ids.associateWith { CardSize.L }, HomeSteps.keptSizes(HomeView.LARGE, ids, chosen))
        assertEquals(chosen, HomeSteps.keptSizes(HomeView.LINES, ids, chosen))
        assertEquals(chosen, HomeSteps.keptSizes(HomeView.CARDS, ids, chosen))
        // In Cards the size chosen is the size drawn.
        assertEquals(CardSize.S, HomeSteps.card(HomeView.CARDS, "storage", CardSize.S))
    }
}
