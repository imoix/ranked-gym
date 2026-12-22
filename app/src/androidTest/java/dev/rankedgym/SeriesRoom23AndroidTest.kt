package dev.rankedgym

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@androidx.room.Dao abstract class SeriesFixtureDao23:SeriesDao23

@Database(entities=[SeriesStateRow23::class],version=1,exportSchema=false)
abstract class SeriesFixtureDb23:RoomDatabase() { abstract fun series():SeriesFixtureDao23 }

@RunWith(AndroidJUnit4::class)
class SeriesRoom23AndroidTest {
    @Test fun durableExplicitCadenceFreezeIdempotentArchiveAndFailedRestore() = runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(ctx,SeriesFixtureDb23::class.java).build()
        try {
            val dao=db.series()
            val monday=LocalDate.parse("2026-12-07")
            dao.captureSeriesPlan23(monday,null,2)
            dao.captureSeriesPlan23(monday.plusDays(1),null,2)
            dao.captureSeriesPlan23(monday.plusWeeks(1),null,5)
            dao.captureSeriesPlan23(monday,null,3) // backwards clock must not rewrite history
            dao.freezeWeek23(monday,monday.plusWeeks(1),true)
            dao.freezeWeek23(monday,monday.plusWeeks(1),true)
            val old=dao.snapshotSeries23()
            assertEquals(3,old.rows.size)
            val p=seriesSummary23(old,emptyList(),monday.plusWeeks(1))
            assertEquals(SeriesStatus23.FROZEN,p.weeks.first().status)
            assertEquals(listOf(2,5),p.weeks.map{it.target})
            assertTrue(runCatching { dao.replaceSeries23(old.copy(rows=old.rows+old.rows.first())) }.isFailure)
            assertEquals(old,dao.snapshotSeries23())
            dao.replaceSeries23(SeriesPortable23()); assertTrue(dao.snapshotSeries23().rows.isEmpty())
            dao.replaceSeries23(old); assertEquals(old,dao.snapshotSeries23())
            dao.freezeWeek23(monday,monday.plusWeeks(1),false)
            assertEquals(2,dao.snapshotSeries23().rows.size)
        } finally { db.close() }
    }
}