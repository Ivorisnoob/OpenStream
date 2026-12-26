package com.ivor.openstream.domain.matching

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpellingGuessTest {
    @Test
    fun `is sure of titles that are a slip away`() {
        listOf(
            "incepton" to "Inception",
            "strnger things" to "Stranger Things",
            "avengers endgme" to "Avengers: Endgame",
            "naruot" to "Naruto",
            "spidermn" to "Spider-Man: No Way Home",
            "godfahter" to "The Godfather",
            "pokemon" to "Pokémon"
        ).forEach { (typed, title) ->
            assertTrue("$typed / $title", SpellingGuess.likeness(typed, title) >= SpellingGuess.SURE)
        }
    }

    @Test
    fun `is not sure of titles that only look a little like it`() {
        listOf("brigerton" to "The Twins of Brighton", "dedpool" to "Ded Moroz", "sqid game" to "Spy Game", "xqzvbn" to "Heat").forEach { (typed, title) ->
            assertTrue("$typed / $title", SpellingGuess.likeness(typed, title) < SpellingGuess.SURE)
        }
        assertTrue(SpellingGuess.likeness("avengers endgme", "Avengers: Endgame") > SpellingGuess.likeness("avengers endgme", "The Avengers"))
    }

    @Test
    fun `searches with the words that may be right, then with the start of the longest`() {
        assertEquals(listOf("things", "strnger", "strng", "str"), SpellingGuess.searches("strnger things"))
        assertEquals(listOf("incept", "ince"), SpellingGuess.searches("incepton"))
        assertEquals(listOf("dead", "wlking", "wlki", "wlk"), SpellingGuess.searches("the wlking dead"))
        assertEquals(emptyList<String>(), SpellingGuess.searches("a"))
    }
}
