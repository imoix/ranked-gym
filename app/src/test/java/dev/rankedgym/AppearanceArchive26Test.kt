package dev.rankedgym

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AppearanceArchive26Test {
    @Test fun olderSolidAndGlassProfilesKeepTheirOwnModeAndDefaultLayout() {
        for(effect in listOf("solid","glass")) {
            val old=Json.decodeFromString<ProfileState14>("""{"settings":{"theme":"$effect"}}""").validate()
            assertNull(old.settings.appearance26)
            assertEquals(effect,old.settings.theme)
            assertEquals(Block26.entries.toList(),AppearanceDisk26().layout().visible)
        }
    }
    @Test fun portableRoundTripKeepsPaletteEffectFontAndStableBlockIds() {
        val disk=AppearanceDisk26("obsidian",highContrast=true,systemFont=true)
            .withLayout(Layout26().move(Block26.BODY,-1).toggle(Block26.RANK))
        val profile=ProfileState14(settings=ProfileSettings14(theme="solid",appearance26=disk))
        val decoded=ArchiveCodec.decode(ArchiveCodec.encode(Archive(profile14=profile)))
        assertEquals(profile,decoded.profile14)
        assertEquals(listOf(Block26.BODY,Block26.SERIES),decoded.profile14!!.settings.appearance26!!.layout().visible)
    }
    @Test fun malformedSettingsAreRejectedBeforeArchiveRestore() {
        for(invalid in listOf(AppearanceDisk26("bogus"),AppearanceDisk26(order=listOf("rank","body","body")),
            AppearanceDisk26(order=listOf("rank","body")),AppearanceDisk26(hidden=setOf("removed")))) {
            assertTrue(runCatching{ProfileState14(settings=ProfileSettings14(appearance26=invalid)).validate()}.isFailure)
        }
    }
}
