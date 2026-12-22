package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RankMigrationTest {
    @Test
    fun alpha12MigrationKeepsHistoryAndCheckpoint() = runBlocking {
        withAlpha12 { fixture ->
            fixture.withDb { db ->
                val journal = db.journal()
                val saved = journal.snapshot(fixture.prefs.portable())
                assertEquals(GymDb.SCHEMA_VERSION,db.openHelper.readableDatabase.version)
                assertTrue(saved.sessions.all { it.diaryZone == fixture.zone.id })
                assertEquals(
                    fixture.sessions.associateBy(Session::id),
                    saved.sessions.associate { it.id to it.copy(diaryZone = null) },
                )
                assertEquals(fixture.entries, saved.entries)
                assertEquals(fixture.settings, saved.settings)
                assertArrayEquals(fixture.checkpoint, journal.slot("rollback"))
                val migrated = saved.sets.associateBy(Effort::id)
                assertEquals(fixture.efforts.map(Effort::id).toSet(), migrated.keys)
                fixture.efforts.forEach { old ->
                    val row = migrated.getValue(old.id)
                    assertFalse(row.assisted)
                    assertFalse(row.techniqueViolation)
                    assertEquals(old, row.copy(rankContext = null, rankZone = null))
                }
            }
        }
    }

    @Test
    fun deterministicRankSnapshotsFromFrozenFactsAcrossReopenAndRebuildOrder() = runBlocking {
        withAlpha12 { fixture ->
            val days = listOf(fixture.day.minusDays(1), fixture.day, fixture.day.plusDays(1), fixture.day.plusDays(900))
            val reason = "qa-rebuild"
            val reverse = fixture.withDb { db ->
                val journal = db.journal()
                journal.freezeLegacyRankFacts(fixture.settings, fixture.zone.id)
                val frozen = journal.readSets().associateBy(Effort::id)
                assertNotNull(frozen.getValue("work-12").rankContext)
                assertEquals(fixture.zone.id, frozen.getValue("work-12").rankZone)
                // A second startup must not re-interpret historical work after a profile change.
                journal.freezeLegacyRankFacts(
                    fixture.settings + ("target:Bench press" to "130"),
                    "UTC",
                )
                assertEquals(frozen, journal.readSets().associateBy(Effort::id))
                days.reversed().associateWith { journal.rebuildRankDay(it, reason) }
            }
            val ids = Muscle.entries.map(Muscle::name).toSet() + "BODY"
            reverse.forEach { (date, rows) ->
                assertEquals(ids.size, rows.size)
                assertEquals(ids, rows.map(RankSnapshotRow::groupId).toSet())
                assertTrue(rows.all {
                    val rp = it.rp
                    it.day == date.toString() && it.formulaVersion == RANK_FORMULA_VERSION &&
                        it.reason == reason && (rp == null || rp in 0..2099)
                })
            }
            assertTrue(reverse.getValue(days.first()).all { it.rp == null })
            val rated = reverse.getValue(fixture.day).associateBy(RankSnapshotRow::groupId)
            assertNotNull(rated.getValue("CHEST").rp)
            assertNotNull(rated.getValue("BODY").rp)
            assertNull(rated.getValue("CALVES").rp)
            val faded = reverse.getValue(days.last()).associateBy(RankSnapshotRow::groupId)
            assertEquals(0, faded.getValue("CHEST").rp)
            assertNull(faded.getValue("CALVES").rp)
            fixture.withDb { db ->
                val journal = db.journal()
                val archive = journal.snapshot(fixture.prefs.portable())
                val work = State(archive.sessions, archive.sets, archive.entries).rankWork()
                assertEquals(listOf("work-12"), work.map { it.eventId })
                assertEquals(90.0, work.single().reference!!, 0.0)
                assertEquals(fixture.zone.id, work.single().zoneId)
                // Read the persisted rank cache before issuing another rebuild.
                val stored = db.openHelper.readableDatabase.query(
                    "SELECT formulaVersion, day, groupId, rp, reason FROM RankSnapshotRow",
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(RankSnapshotRow(
                                cursor.getInt(0), cursor.getString(1), cursor.getString(2),
                                if (cursor.isNull(3)) null else cursor.getInt(3), cursor.getString(4),
                            ))
                        }
                    }
                }
                assertEquals(reverse.values.sumOf { it.size }, stored.size)
                assertEquals(reverse.values.flatten().toSet(), stored.toSet())
                assertEquals(reverse, days.associateWith { journal.rebuildRankDay(it, reason) })
            }
            // Independent full rebuild from the same original facts in chronological order.
            withAlpha12 { rebuilt ->
                val chronological = rebuilt.withDb { db ->
                    db.journal().freezeLegacyRankFacts(rebuilt.settings, rebuilt.zone.id)
                    days.associateWith { db.journal().rebuildRankDay(it, reason) }
                }
                assertEquals(reverse, chronological)
            }
        }
    }

    private suspend fun withAlpha12(block: suspend (Alpha12Fixture) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val fixture = Alpha12Fixture(context, "qa-rank-" + uid())
        try {
            val databaseSchema = instrumentation.context.assets
                .open("dev.rankedgym.GymDb/4.json").bufferedReader().use {
                    JSONObject(it.readText()).getJSONObject("database")
                }
            context.openOrCreateDatabase(fixture.name, Context.MODE_PRIVATE, null).use { old ->
                val entities = databaseSchema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    fun sql(template: String) = template.replace("$" + "{TABLE_NAME}", entity.getString("tableName"))
                    old.execSQL(sql(entity.getString("createSql")))
                    val indexes = entity.optJSONArray("indices") ?: continue
                    for (j in 0 until indexes.length()) old.execSQL(sql(indexes.getJSONObject(j).getString("createSql")))
                }
                val setup = databaseSchema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
                fixture.sessions.forEach {
                    old.execSQL(
                        "INSERT INTO Session (id,title,started,ended,deletedAt,note,repeatId) VALUES (?,?,?,?,?,?,?)",
                        arrayOf<Any?>(it.id,it.title,it.started,it.ended,it.deletedAt,it.note,it.repeatId),
                    )
                }
                fixture.efforts.forEach {
                    old.execSQL(
                        "INSERT INTO Effort (id,session,name,muscle,kg,reps,rir,warmup,recorded,note,restSec,rpe,movementId,kind,arms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        arrayOf<Any?>(it.id,it.session,it.name,it.muscle.name,it.kg,it.reps,it.rir,
                            if (it.warmup) 1 else 0,it.recorded,it.note,it.restSec,it.rpe,
                            it.movementId,it.kind.name,it.arms?.name),
                    )
                }
                fixture.entries.forEach {
                    old.execSQL(
                        "INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                        arrayOf<Any?>(it.id,it.day,it.name,it.kcal,it.protein,it.fat,it.carbs,it.water,it.stamped),
                    )
                }
                old.execSQL("INSERT INTO LocalSnapshot (slot,content) VALUES (?,?)",
                    arrayOf<Any?>("rollback", fixture.checkpoint))
                old.version = 4
            }
            val edit = fixture.prefs.edit()
            fixture.settings.forEach { (key, value) -> edit.putString(key, value) }
            assertTrue(edit.commit())
            block(fixture)
        } finally {
            context.deleteDatabase(fixture.name)
            context.deleteSharedPreferences(fixture.name)
        }
    }

    private class Alpha12Fixture(val context: Context, val name: String) {
        val day: LocalDate = LocalDate.of(2026, 9, 4)
        val zone: ZoneId = ZoneId.systemDefault()
        private val start = day.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val settings = mapOf("weight" to "70", "target:Bench press" to "90", "missChoice" to "skip")
        val sessions = listOf(
            Session(id = "finished-12", title = "Push", started = start, ended = start + 3_600_000,
                note = "An old note", repeatId = "source"),
            Session(id = "trashed-12", title = "Trashed", started = start + 4_000_000,
                ended = start + 5_000_000, deletedAt = start + 6_000_000),
            Session(id = "active-12", title = "Open", started = start + 7_000_000),
        )
        private val work = Effort(id = "work-12", session = "finished-12", name = "Bench press",
            muscle = Muscle.CHEST, kg = 75.0, reps = 10, rir = 2, recorded = start + 10_000,
            note = "Slow eccentric", restSec = 90, rpe = 8, movementId = exercise("Bench press")!!.id,
            kind = SetKind.TOP, arms = Arms.ALTERNATE)
        val efforts = listOf(
            work,
            work.copy(id = "warmup-12", kg = 20.0, warmup = true, kind = SetKind.WARMUP,
                recorded = start + 8_000, note = null, restSec = null),
            work.copy(id = "trash-set-12", session = "trashed-12", recorded = start + 4_010_000),
            work.copy(id = "active-set-12", session = "active-12", recorded = start + 7_010_000),
        )
        val entries = listOf(Entry(id = "water-12", day = day.toString(), water = 250, stamped = start))
        val checkpoint = ArchiveCodec.encode(Archive(created = start, settings = settings))

        suspend fun <T> withDb(block: suspend (GymDb) -> T): T {
            val db = Room.databaseBuilder(context, GymDb::class.java, name)
                .addMigrations(*GymDb.allMigrations())
                .build()
            return try {
                block(db)
            } finally {
                db.close()
            }
        }
    }
}
