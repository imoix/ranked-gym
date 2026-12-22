package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class WorkoutFocus16Test {
    @Test fun scopedNotesNeverCrossIntoAnotherScopeOrExercise() {
        val notes = listOf(
            WorkoutNote16("PROGRAM", "push", "Workout plan reminder"),
            WorkoutNote16("MOVEMENT", "push", "Exercise cue"),
            WorkoutNote16("MOVEMENT", "rg002", "Different exercise"),
        )
        assertEquals("Workout plan reminder", notes.text16(scopedNote16("PROGRAM", "push")!!))
        assertEquals("Exercise cue", notes.text16(scopedNote16("MOVEMENT", "push")!!))
        assertEquals("", notes.text16(scopedNote16("MOVEMENT", "rg999")!!))
        assertNull(scopedNote16("SET", "does-not-own-this"))
        assertNull(scopedNote16("PROGRAM", null))
        assertNull(scopedNote16("MOVEMENT", " "))
    }

    @Test fun noteEditsPreserveTextWithoutMakingEmptyNotes() {
        assertNull(noteText16(" \n "))
        assertEquals("First line\nSecond line", noteText16(" First line\nSecond line "))
        assertEquals(1000, noteText16("n".repeat(1200))!!.length)
    }
}
