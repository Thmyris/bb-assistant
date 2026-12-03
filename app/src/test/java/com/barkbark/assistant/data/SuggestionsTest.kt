package com.barkbark.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionsTest {
    private var n = 0
    private fun row(text: String, t: Long, done: Boolean = false, deleted: Boolean = false) =
        ItemEntity("id${n++}", "L", text, done, createdAt = t, updatedAt = t, deleted = deleted)

    @Test fun nothingTypedSuggestsNothing() {
        assertEquals(emptyList<String>(), Suggestions.forInput(listOf(row("Milk", 1, deleted = true)), "  "))
    }

    @Test fun pastItemsMatchByStartOrWord() {
        val h = listOf(row("Oat milk", 1, deleted = true), row("Milk", 2, deleted = true), row("Bread", 3, deleted = true))
        assertEquals(listOf("Milk", "Oat milk"), Suggestions.forInput(h, "mi"))
    }

    @Test fun whatIsOnTheListIsLeftOut() {
        val h = listOf(row("Milk", 1, deleted = true), row("milk", 5), row("Mint", 2, deleted = true))
        assertEquals(listOf("Mint"), Suggestions.forInput(h, "m"))
    }

    @Test fun doneItemsAreSuggested() {
        assertEquals(listOf("Milk"), Suggestions.forInput(listOf(row("Milk", 1, done = true)), "mil"))
    }

    @Test fun oftenThenRecent() {
        val h = listOf(
            row("Butter", 1, deleted = true), row("Butter", 2, deleted = true),
            row("Bananas", 9, deleted = true), row("Beer", 5, deleted = true),
        )
        assertEquals(listOf("Butter", "Bananas", "Beer"), Suggestions.forInput(h, "b"))
    }

    @Test fun latestSpellingAndNoExactRepeat() {
        val h = listOf(row("tomatoes", 1, deleted = true), row("Tomatoes ", 4, deleted = true), row("Tea", 2, deleted = true))
        assertEquals(listOf("Tomatoes"), Suggestions.forInput(h, "to"))
        assertEquals(listOf("Tomatoes"), Suggestions.forInput(h, "t").take(1))
        assertEquals(emptyList<String>(), Suggestions.forInput(h, "TOMATOES"))
    }

    @Test fun limit() {
        val h = (1..10).map { row("Item $it", it.toLong(), deleted = true) }
        assertEquals(6, Suggestions.forInput(h, "item").size)
    }
}
