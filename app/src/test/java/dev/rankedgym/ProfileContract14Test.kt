package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

/** A14.01: prior profile keys survive, absence stays unknown, invalid input is rejected. */
class ProfileContract14Test {
    @Test fun legacyMigrationPreservesLocalValuesWithoutInventingBodyRecords() {
        val legacy = mapOf("name" to "A", "height" to "172,5", "weight" to "70.25", "goal" to "2",
            "en" to "true", "ready" to "true", "kcal" to "2100","water" to "1750",
            "glass" to "330", "restSeconds" to "90", "useRpe" to "true")
        val p = ProfileState14.fromLegacy(legacy)
        assertEquals("A",p.profile.name)
        assertEquals(172.5,p.profile.heightCm!!,0.0)
        assertEquals(70.25,p.profile.weightKg!!,0.0)
        assertEquals(2,p.profile.goal)
        assertTrue(p.settings.english)
        assertTrue(p.settings.useRpe)
        assertEquals(330,p.settings.glassMl)
        assertTrue(p.onboarding.complete)
        assertNull(p.profile.ageYears)
        val old = ArchiveCodec.decode("""{"settings":{"en":"true","ready":"true"}}""".encodeToByteArray())
        assertNull(old.profile14)
        assertTrue(old.bodyMeasurements.isEmpty())
    }

    @Test fun storedDraftCanBeInvalidWithoutDeclaringItAnAcceptedMeasurement() {
        val draft = OnboardingState14(step = "weight", draft = mapOf("weight" to "74,"), returnToReview = true)
        val data = Archive(profile14 = ProfileState14(onboarding=draft))
        val restored = ArchiveCodec.decode(ArchiveCodec.encode(data)).profile14!!
        assertEquals(draft,restored.onboarding)
        assertNull(restored.profile.weightKg)
        assertThrows(IllegalArgumentException::class.java) {
            Archive(profile14=ProfileState14(profile=Profile14(weightKg=Double.NaN))).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            Archive(profile14=ProfileState14(settings=ProfileSettings14(glassMl=0))).validate()
        }
    }

    @Test fun liveTimerAndRatingStayCompatibleWhileOtherSettingsAreOwnedByDataStore() {
        val typed = ProfileState14(settings=ProfileSettings14(english=true,restSeconds=60,useRpe=true,
            notificationCategories=emptySet(),facility="home",homeEquip=setOf("PU")))
        val live = typed.liveLegacySettings(mapOf("en" to "false","restSeconds" to "180","useRpe" to "false"))
        assertTrue(live.settings.english) // Old UI is a reader for migrated keys.
        assertEquals(180,live.settings.restSeconds)
        assertFalse(live.settings.useRpe)
        assertEquals("false",live.mirrors()["restAlerts"])
        assertEquals("home",live.settings.facility)
        assertEquals(setOf("PU"),live.settings.homeEquip)
    }

    @Test fun typedArchiveNormalizationPreservesPlanAndHonorsExplicitClears() {
        val legacy = mapOf("name" to "Old", "height" to "180", "weight" to "78.5",
            "goal" to "2", "plan" to samplePlan, "rack" to Rack(20.0,mapOf(10.0 to 2)).encodeRack(),
            "target:Bench press" to "90", "en" to "false")
        val typed = ProfileState14(profile=Profile14(weightKg=74.0),settings=ProfileSettings14(english=true))
        val normalized = legacy.withMirroredProfile14(typed)
        assertFalse(normalized.containsKey("name"))
        assertFalse(normalized.containsKey("height"))
        assertFalse(normalized.containsKey("goal"))
        assertEquals("74",normalized["weight"])
        assertEquals("true",normalized["en"])
        assertEquals(legacy.filterKeys { it in setOf("plan","rack","target:Bench press") },
            normalized.filterKeys { it in setOf("plan","rack","target:Bench press") })
        assertEquals(normalized.withMirroredProfile14(typed),normalized)
        val archive = Archive(created=123,settings=normalized,profile14=typed)
        assertEquals(archive,ArchiveCodec.decode(ArchiveCodec.encode(archive)))
    }

    @Test fun oldHeightAndAliasRemainPortableEvenWhenWizardWouldNotAcceptThemAsNewInput() {
        val alias = "A".repeat(128)
        val old = mapOf("name" to alias, "height" to "1")
        val migrated = ProfileState14.fromLegacy(old)
        assertEquals(alias,migrated.profile.name)
        assertEquals(1.0,migrated.profile.heightCm!!,0.0)
        assertEquals(old["name"], old.withMirroredProfile14(migrated)["name"])
        assertEquals("1",old.withMirroredProfile14(migrated)["height"])
    }
}
