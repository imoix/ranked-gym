package dev.rankedgym

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

private class WaterClock21(var timestamp:Instant,private val localZone:ZoneId):Clock() {
    override fun getZone():ZoneId=localZone
    override fun withZone(zone:ZoneId):Clock=WaterClock21(timestamp,zone)
    override fun instant():Instant=timestamp
}

/** Only synthetic rows and a private in-memory Room instance. No project DB or profile settings. */
class Water21RoomAndroidTest {
    private val date=LocalDate.of(2026,12,21)
    private val zone=ZoneId.of("Europe/Chisinau")

    private fun db():GymDb = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,GymDb::class.java,
    ).build()

    private suspend fun withDb(test:suspend (GymDb)->Unit) {
        val db=db()
        try { test(db) } finally { db.close() }
    }

    @Test fun independentWidgetInstancesDeduplicateAndUseCurrentDayAndGlass() = runBlocking<Unit> {
        withDb { db ->
            val clock=WaterClock21(date.atTime(23,59).atZone(zone).toInstant(),zone)
            val cmd=Water21Commands(db,clock)
            val oldGlass=250
            val newGlass=475
            val compact=cmd.buttonToken(41)
            val wide=cmd.buttonToken(42)
            assertNotEquals(compact,wide)
            assertEquals(compact,cmd.buttonToken(41))
            val writes=coroutineScope { List(8) { async { cmd.widgetGlass(41,compact,oldGlass) } }.awaitAll() }
            assertEquals(1,writes.count { it })
            assertFalse(cmd.widgetGlass(41,wide,oldGlass))
            val old=db.journal().readEntriesForDay20(date.toString()).single()
            assertEquals(oldGlass,old.water)
            val tomorrow=date.plusDays(1)
            clock.timestamp=tomorrow.atTime(0,1).atZone(zone).toInstant()
            assertTrue(cmd.widgetGlass(42,wide,newGlass))
            assertTrue(cmd.widgetGlass(41,cmd.buttonToken(41),newGlass))
            assertFalse(cmd.widgetGlass(41,compact,newGlass))
            assertEquals(old,db.journal().readEntriesForDay20(date.toString()).single())
            val current=waterProjection21(tomorrow,db.journal().readEntriesForDay20(tomorrow.toString()))
            assertEquals(950L,current.amountMl)
            val removed=checkNotNull(cmd.correct(current.portions.first(),0))
            assertEquals(475L,waterProjection21(tomorrow,db.journal().readEntries()).amountMl)
            assertFalse(cmd.widgetGlass(42,wide,newGlass))
            assertTrue(cmd.undo(removed))
            assertEquals(950L,waterProjection21(tomorrow,db.journal().readEntries()).amountMl)
            cmd.forgetButton(41)
            assertNotEquals(compact,cmd.buttonToken(41))
        }
    }

    @Test fun legacyMixedCorrectionUndoIsTransactionalAndArchiveOmitsButtonTokens() = runBlocking<Unit> {
        withDb { original ->
            val cmds=Water21Commands(original,Clock.fixed(date.atStartOfDay(zone).toInstant(),zone))
            val dao=original.journal()
            val historical=date.minusDays(1)
            val mixed=Entry(id="old-mixed",day=historical.toString(),name="Synthetic note",kcal=250,
                protein=25.0,water=325,stamped=1)
            dao.add(mixed)
            val correction=checkNotNull(cmds.correct(mixed,375))
            assertEquals(mixed.copy(water=375),dao.readEntry21(mixed.id))
            assertNull(cmds.correct(mixed,450))
            val removal=checkNotNull(cmds.correct(checkNotNull(correction.after),0))
            assertEquals(mixed.copy(water=0),dao.readEntry21(mixed.id))
            assertFalse(cmds.undo(correction))
            assertTrue(cmds.undo(removal))
            assertTrue(cmds.undo(correction))
            val extra=cmds.add(215,historical)
            assertEquals(historical.toString(),checkNotNull(extra.after).day)
            assertTrue(cmds.undo(extra))
            assertNull(dao.readEntry21(checkNotNull(extra.after).id))
            assertTrue(cmds.dropLegacyFood(mixed))
            assertEquals(mixed.copy(name="",kcal=0,protein=0.0),dao.readEntry21(mixed.id))
            val token=cmds.buttonToken(7)
            val archive=dao.snapshot(emptyMap())
            val bytes=ArchiveCodec.encode(archive)
            assertFalse(bytes.decodeToString().contains(token))
            val decoded=ArchiveCodec.decode(bytes)
            assertEquals(325,decoded.entries.single().water)
            assertEquals(historical.toString(),decoded.entries.single().day)
            val waterRow=decoded.entries.single()
            val preRestoreRemoval=checkNotNull(cmds.correct(waterRow,0))
            val unrelated=Entry(id="different-archive",day=date.toString(),water=125,stamped=2)
            dao.replaceAll(Archive(entries=listOf(unrelated)),emptyMap())
            assertFalse(cmds.undo(preRestoreRemoval))
            assertNull(dao.readEntry21(waterRow.id))
            assertFalse(cmds.widgetGlass(7,token,250))
            assertNotEquals(token,cmds.buttonToken(7))
            assertEquals(listOf(unrelated),dao.readEntries())
        }
    }
}