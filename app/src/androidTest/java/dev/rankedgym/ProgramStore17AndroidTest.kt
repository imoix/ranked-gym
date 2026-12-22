package dev.rankedgym

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgramStore17AndroidTest {
    @Test fun workspaceAndLegacyMirrorApplyAtomicallyAndStaleCannotWrite() {
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val file="qa-program17-"+uid()
        val prefs=c.getSharedPreferences(file,0)
        try {
            val book=ExerciseBook()
            val day=PlanDay("Upper",listOf(Target("Bench press",3,8,42.0)))
            assertTrue(prefs.edit().putString("plan",planJson(listOf(day))).commit())
            val preview=migrateProgramWorkspace17(prefs,book,"program","Previous")
            assertNull(prefs.readProgramWorkspace17())
            val saved=prefs.saveProgramWorkspace17(null,preview,mirrorLegacyPlan=true,book=book)
            assertEquals(ProgramSaveStatus17.SAVED,saved.status)
            assertEquals(1L,prefs.readProgramWorkspace17()!!.generation)
            val stale=prefs.saveProgramWorkspace17(null,preview,mirrorLegacyPlan=true,book=book)
            assertEquals(ProgramSaveStatus17.STALE,stale.status)
            assertEquals(42.0,prefs.plan().single().items.single().kg!!,0.0)
            assertEquals(1L,prefs.readProgramWorkspace17()!!.generation)
        } finally {
            c.deleteSharedPreferences(file)
        }
    }
    @Test fun incompatibleLegacyBlockIsRetainedButNotReactivated() {
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val file="qa-program17-"+uid()
        val prefs=c.getSharedPreferences(file,0)
        try {
            val book=ExerciseBook()
            val old=planJson(listOf(PlanDay("Upper",listOf(Target("Bench press",3,8,42.0)))))
            val current=planJson(listOf(PlanDay("Upper",listOf(Target("Bench press",2,5,37.0)))))
            val legacy=TrainingBlock(old,20_000,listOf(old),true).encode()
            assertTrue(prefs.edit().putString("plan",current).putString("block",legacy).commit())
            val preview=migrateProgramWorkspace17(prefs,book,"program","Previous")
            assertEquals(2,preview.ledgers.size)
            assertEquals("program:old",preview.blocks.single().block.programId)
            assertTrue(preview.calendar("program").sequence.segments.isEmpty())
            assertEquals(legacy,prefs.getString("block",null))
            assertEquals(37.0,preview.active!!.days.single().slots.single().steps.first().goal.kg!!,0.0)
        } finally {
            c.deleteSharedPreferences(file)
        }
    }
}
