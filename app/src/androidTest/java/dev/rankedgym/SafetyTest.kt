package dev.rankedgym

import androidx.compose.ui.graphics.toArgb
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SafetyTest {
    @Test
    fun migrationEditRestoreAndDuplicate() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-" + uid()
        val old = ctx.openOrCreateDatabase(name, 0, null)
        val schema =
            org.json
                .JSONObject(
                    InstrumentationRegistry.getInstrumentation()
                        .context
                        .assets
                        .open("dev.rankedgym.GymDb/1.json")
                        .bufferedReader()
                        .use { it.readText() }
                )
                .getJSONObject("database")
                .getJSONArray("entities")
        for (i in 0 until schema.length()) {
            val table = schema.getJSONObject(i)
            fun applySql(stmt: String) =
                old.execSQL(stmt.replace("$" + "{TABLE_NAME}", table.getString("tableName")))
            applySql(table.getString("createSql"))
            val indices = table.optJSONArray("indices") ?: continue
            for (k in 0 until indices.length()) applySql(
                indices.getJSONObject(k).getString("createSql")
            )
        }
        old.execSQL("INSERT INTO Session VALUES('a','Push',1000,2000)")
        old.execSQL("INSERT INTO Effort VALUES('e','a','Bench press','CHEST',75,10,NULL,0,1000)")
        old.execSQL("INSERT INTO Entry VALUES('n','2026-01-01','',0,0,0,0,250,1000)")
        old.version = 1
        old.close()
        val db =
            Room.databaseBuilder(ctx, GymDb::class.java, name)
                .addMigrations(*GymDb.allMigrations())
                .build()
        try {
            val dao = db.journal()
            dao.freezeLegacyRankFacts(emptyMap(), java.time.ZoneId.systemDefault().id)
            val saved = dao.snapshot(emptyMap())
            assertEquals(250, saved.entries.single().water)
            val session = saved.sessions.single()
            val lift = saved.sets.single()
            assertFalse(
                dao.importHistory(
                    session.copy(id = "b"),
                    listOf(lift.copy(id = "f", session = "b")),
                )
            )
            assertNull(lift.restSec)
            assertEquals(exercise("Bench press")!!.id, lift.movementId)
            assertNull(lift.arms)
            dao.revise(
                session.copy(title = "New", note = "test"),
                listOf(lift.copy(kg = 80.0, rpe = 8, restSec = 96)),
            )
            dao.trash("a", now())
            assertNotNull(dao.snapshot(emptyMap()).sessions.single().deletedAt)
            dao.trash("a", null)
            dao.replaceAll(saved, emptyMap())
            assertTrue(runCatching { dao.snapshot(emptyMap()) }.exceptionOrNull() is IllegalStateException)
            val undo = ArchiveCodec.decode(dao.slot("rollback")!!)
            assertEquals(96L, undo.sets.single().restSec)
            assertEquals(8, undo.sets.single().rpe)
            assertEquals("test", undo.sessions.single().note)
            assertEquals("New", undo.sessions.single().title)
            assertEquals(80.0, undo.sets.single().kg, 0.0)
            assertNotNull(dao.slot("pending"))
            val prefs = ctx.getSharedPreferences(name, 0)
            try {
                dao.finishRestore(prefs)
                assertNull(dao.slot("pending"))
                assertEquals(75.0, dao.snapshot(emptyMap()).sets.single().kg, 0.0)
                val custom = PersonalMove("Local press", Muscle.CHEST, "D")
                val book =
                    ExerciseBook(
                        custom = listOf(custom),
                        stars = setOf(custom.id),
                        hidden = setOf("rg001"),
                    )
                val built =
                    planJson(
                        listOf(
                            PlanDay(
                                "My day",
                                listOf(
                                    Target(
                                        custom.name,
                                        1,
                                        9,
                                        42.5,
                                        listOf(SetGoal(10, 20.0, true), SetGoal(9, 42.5)),
                                    )
                                ),
                            )
                        )
                    )
                val shelf = ProgramShelf(mapOf("Plan" to built), mapOf("Day" to built))
                val schedule =
                    GymCalendar()
                        .revise(java.time.LocalDate.parse("2026-12-21"), mapOf(1 to "Push"))
                val personal =
                    saved.copy(
                        sets =
                            listOf(
                                lift.copy(
                                    name = custom.name,
                                    movementId = custom.id,
                                    rankContext = null,
                                    arms = Arms.ALTERNATE,
                                )
                            ),
                        settings =
                            mapOf(
                                "schedule" to schedule.encodeCalendar(),
                                "block" to
                                    TrainingBlock(built, 20000, listOf(built), false).encode(),
                                "missChoice" to "skip",
                                "growth" to
                                    encodeRules(
                                        mapOf(
                                            custom.id to
                                                GrowthRule(
                                                    false,
                                                    1.25,
                                                    percentages = listOf(65, 75, 55),
                                                    start = 20000,
                                                )
                                        )
                                    ),
                                "rack" to Rack(15.0, mapOf(10.0 to 2)).encodeRack(),
                                "library" to book.encode(),
                                "programShelf" to shelf.encode(book),
                                "plan" to samplePlan.replace("Bench press", custom.name),
                            ),
                    )
                val file = ArchiveCodec.encrypt(personal, "test-password")
                dao.replaceAll(ArchiveCodec.decrypt(file, "test-password"), prefs.portable())
                dao.finishRestore(prefs)
                assertEquals(schedule, prefs.schedule())
                assertEquals("skip", prefs.getString("missChoice", null))
                assertEquals(
                    built,
                    readBlock(prefs.getString("block", null), book)!!.weeks.single(),
                )
                assertEquals(
                    GrowthRule(false, 1.25, percentages = listOf(65, 75, 55), start = 20000),
                    decodeRules(prefs.getString("growth", null))[custom.id],
                )
                assertEquals(0xff181232L, AccentFill.toArgb().toLong() and 0xffffffffL)
                assertEquals(15.0, prefs.rack().bar, 0.0)
                assertEquals(book, prefs.book())
                assertEquals(shelf, readShelf(prefs.getString("programShelf", null), prefs.book()))
                assertEquals(
                    42.5,
                    parsePlan(shelf.days.getValue("Day"), book).single().items.single().kg!!,
                    0.0,
                )
                assertEquals(custom.name, prefs.plan().single().items.single().name)
                assertEquals(custom.asMovement(), dao.readSets().single().movement())
                dao.replaceAll(ArchiveCodec.decode(dao.slot("rollback")!!), prefs.portable())
                dao.finishRestore(prefs)
                assertEquals(ExerciseBook(), prefs.book())
                assertFalse(prefs.contains("programShelf"))
                assertEquals(GymCalendar(), prefs.schedule())
                assertEquals(lift, dao.readSets().single())
            } finally {
                ctx.deleteSharedPreferences(name)
            }
        } finally {
            db.close()
            ctx.deleteDatabase(name)
        }
        Unit
    }
}
