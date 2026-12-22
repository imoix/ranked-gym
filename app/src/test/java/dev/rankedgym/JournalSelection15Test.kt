package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class JournalSelection15Test {
    @Test fun repeatsFollowStableIdentityEvenAfterRename() {
        val original = journalKey15("Жим лёжа", "same-id")
        val renamed = journalKey15("Мой жим", "same-id")
        val unrelated = journalKey15("Мой жим", "another-id")
        assertEquals(original, renamed)
        assertNotEquals(renamed, unrelated)
        assertEquals(listOf(1,2), JournalRules.remaining(listOf(original, original, unrelated), listOf(renamed)))
    }
    @Test fun literalLegacyNamesNeverCollideWithStableIds() {
        assertEquals(journalKey15("  Custom ", null), journalKey15("CUSTOM", null))
        assertNotEquals(journalKey15("code:same-id", null), journalKey15("arbitrary", "same-id"))
    }
}
