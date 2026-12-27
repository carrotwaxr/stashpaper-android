package com.stashpaper.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidatesTest {
    private val pool = (1..10).map { "$it" }

    private fun candidates(seen: Set<String> = emptySet(), current: Set<String> = emptySet(), ids: List<String> = pool) =
        Candidates(seen, current, 1, { 2 }) { _, page -> Page(ids.size, ids.drop((page - 1) * 3).take(3)) }

    @Test fun skipsSeenAcrossPages() {
        val c = candidates(seen = setOf("1", "2", "3", "5"))
        assertEquals(listOf("4", "6", "7"), c.ids().take(3).toList())
        assertFalse(c.wrapped)
        assertEquals(1, c.finalSeed)
    }

    @Test fun startsANewCycleWhenThePoolRunsOut() {
        val c = candidates(seen = pool.toSet() - "10", current = setOf("1", "2"))
        assertEquals(listOf("10", "3", "4"), c.ids().take(3).toList())
        assertTrue(c.wrapped)
        assertEquals(2, c.finalSeed)
    }

    @Test fun smallPoolEndsWithoutRepeats() {
        val c = candidates(seen = pool.toSet(), current = setOf("1"))
        val ids = c.ids().toList()
        assertEquals(pool.toSet(), ids.toSet())
        assertEquals(pool.size, ids.size)
        assertEquals("1", ids.last())
    }

    @Test fun emptyPoolEnds() = assertEquals(emptyList<String>(), candidates(ids = emptyList()).ids().toList())

    @Test fun deckShowsEveryFileThenReshufflesWithoutARepeat() {
        var deck = Deck(listOf("a", "b", "c"), 0)
        deck = deck.next()
        assertEquals("b", deck.files[deck.index])
        deck = deck.next()
        val last = deck.files[deck.index]
        deck = deck.next { listOf("c", "a", "b") }
        assertNotEquals(last, deck.files[deck.index])
        assertEquals(setOf("a", "b", "c"), deck.files.toSet())
        assertEquals(Deck(listOf("a"), 0), Deck(listOf("a"), 0).next())
    }
}
