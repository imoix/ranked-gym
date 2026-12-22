package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class ProfileOnboardingTest {
    @Test fun existingFieldsAreNotAskedAgainUntilExplicitlyEditing() {
        val profile = Profile14(name = "Test", ageYears = 24)
        assertEquals(setOf("sex"), openSetupFields14(SetupStep14.BASIC, profile, false, emptyMap()))
        assertEquals(SetupStep14.BASIC.fields, openSetupFields14(SetupStep14.BASIC, profile, true, emptyMap()))
        assertEquals(SetupStep14.BODY,
            nextSetupStep14(SetupStep14.LANGUAGE, profile.copy(sex = "prefer_not"), emptyMap(), false))
    }

    @Test fun aStepCommitChangesOnlyItsOwnFieldsAndPreservesExistingInputs() {
        val profile = Profile14(name = "Original", ageYears = 24, heightCm = 177.0)
        val draft = mapOf("name" to "Ignored here", "weight" to "62,5", "experience" to "12")
        val next = profile.applySetupFields14(SetupStep14.BODY, draft)
        assertEquals("Original", next.name)
        assertEquals(profile.heightCm, next.heightCm)
        assertEquals(62.5, next.weightKg!!, 0.0)
        assertNull(next.experienceMonths)
        assertNull(next.applySetupFields14(SetupStep14.BASIC, mapOf("name" to "")).name)
    }

    @Test fun interruptedInvalidRawDraftNeverBecomesSavedProfileAndKnownCursorResumes() {
        assertFalse(setupFieldValid14("weight", "62,"))
        assertFalse(setupFieldValid14("height", "NaN"))
        assertFalse(setupFieldValid14("age", "0"))
        assertTrue(setupFieldValid14("experience", "0"))
        assertEquals(SetupStep14.BODY, SetupStep14.from("body"))
        assertEquals(SetupStep14.REVIEW, nextSetupStep14(SetupStep14.BODY, Profile14(), emptyMap(), true))
        assertEquals(SetupStep14.LANGUAGE, previousSetupStep14(SetupStep14.BODY, setOf("language")))
    }
}
