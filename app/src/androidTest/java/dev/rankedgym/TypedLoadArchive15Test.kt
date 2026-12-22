package dev.rankedgym

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Orthogonal to domain conversions: verify typed values actually survive Room and archives. */
class TypedLoadArchive15Test {
    @Test
    fun typedLoadUnitsAndNonStrengthSetsSurviveSaveRepeatAndArchive() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-typedload15-" + uid()
        val time = 1767441600000L
        val first = Session(id = "first-15", title = "QA work", started = time, ended = time+3600000, diaryZone = "UTC")
        val repeat = Session(id = "repeat-15", title = "QA repeat", started = time+86400000,
            ended = time+90000000, repeatId = first.id, diaryZone = "UTC")
        val kgBridge = TypedLoad15(LoadKind15.EXTERNAL, mass = 100.0, massUnit = MassUnit15.LB,
            entry = MassEntry15.EQUIPMENT, reps = 7)
        val timedLoad = TypedLoad15(LoadKind15.HOLD, seconds = 45)
        val assistedLoad = TypedLoad15(LoadKind15.COUNTERWEIGHT, mass = 25.0, massUnit = MassUnit15.KG,
            entry = MassEntry15.EQUIPMENT, reps = 6)
        val external = Effort(id = "work-15", session = first.id, name = "Bench press", muscle = Muscle.CHEST,
            kg = 0.0, reps = 1, recorded = time+1000).withLoad15(kgBridge)
        val timed = Effort(id = "hold-15", session = first.id, name = "QA hold", muscle = Muscle.ABS,
            kg = 0.0, reps = 1, recorded = time+2000).withLoad15(timedLoad)
        val assisted = Effort(id = "assist-15", session = first.id, name = "QA assistance", muscle = Muscle.LATS,
            kg = 0.0, reps = 1, recorded = time+3000).withLoad15(assistedLoad)
        val repeated = external.copy(id = "copy-15", session = repeat.id, recorded = repeat.started+1000)
        val db = Room.databaseBuilder(context, GymDb::class.java, name).build()
        try {
            val dao = db.journal()
            dao.insertSessions(listOf(first,repeat))
            listOf(external,timed,assisted,repeated).forEach { dao.save(it) }
            val rows = dao.readSets().associateBy(Effort::id)
            assertEquals(4, rows.size)
            assertEquals(kgBridge, rows.getValue(external.id).typedLoad15())
            assertEquals(45.359237, rows.getValue(external.id).kg, 1e-8)
            assertEquals(7, rows.getValue(external.id).rankReps15())
            assertEquals(kgBridge, rows.getValue(repeated.id).typedLoad15())
            assertEquals(rows.getValue(external.id).typedLoadJson, rows.getValue(repeated.id).typedLoadJson)
            val hold = rows.getValue(timed.id)
            assertEquals(timedLoad, hold.typedLoad15())
            assertEquals(45, hold.holdSeconds15())
            assertEquals(0, hold.rankReps15())
            assertEquals(0.0, hold.kg, 0.0)
            assertNull(hold.estimate())
            val counterweight = rows.getValue(assisted.id)
            assertEquals(assistedLoad, counterweight.typedLoad15())
            assertEquals(0.0, counterweight.kg, 0.0)
            assertNull(counterweight.estimate())
            val saved = dao.snapshot(emptyMap())
            val restored = ArchiveCodec.decode(ArchiveCodec.encode(saved))
            assertEquals(saved.sets.associateBy(Effort::id), restored.sets.associateBy(Effort::id))
            val contradicted = restored.copy(sets = restored.sets.map {
                if (it.id == external.id) it.copy(kg = it.kg + 1.0) else it
            })
            assertTrue(runCatching { ArchiveCodec.encode(contradicted) }.isFailure)
            assertEquals(rows, dao.readSets().associateBy(Effort::id))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
