package dev.rankedgym

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NutritionStorage21AndroidTest {
    @Test fun supplementLedgerAndArchiveRestoreAreAtomic() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDb::class.java).build()
        try {
            val dao = db.supplements21()
            val journal = db.journal()
            val day = "2026-12-21"
            val stamp = 1_797_720_000_000L
            val card = SupplementCard21("qa-card", "Synthetic product", "unit", 10.0, 7.5, createdAtMs = stamp)
            dao.saveSupplementCard21(card)
            val request = SupplementRequest21("qa-occurrence", card.id, day, "TAKEN", 2.0, recordedAtMs=stamp)
            assertEquals(SupplementResult21.RECORDED, dao.writeSupplement21(request))
            assertEquals(SupplementResult21.ALREADY_RECORDED, dao.writeSupplement21(request))
            val rows = dao.takenSupplementEvents21(day)
            assertEquals(1, rows.size)
            assertEquals(8.0, supplementRemaining21(card, rows), 0.0)
            assertEquals(15.0, supplementEnergy21(rows, day).exact!!, 0.0)
            assertTrue(journal.readEntriesForDay20(day).isEmpty())
            assertTrue(db.foodJournal20().mealsForDay20(day).isEmpty())
            val portable = ArchiveCodec.decode(ArchiveCodec.encode(journal.snapshot(emptyMap())))
            assertEquals(rows, portable.supplements21!!.events)
            assertEquals(SupplementResult21.UNDONE, dao.undoSupplement21(request.id,stamp + 5))
            assertEquals(SupplementResult21.ALREADY_UNDONE, dao.undoSupplement21(request.id,stamp + 6))
            assertEquals(0.0, supplementEnergy21(dao.takenSupplementEvents21(day),day).exact!!,0.0)
            journal.replaceAll(portable,emptyMap())
            assertEquals(portable.supplements21, dao.snapshotSupplements21())
            val prior = ArchiveCodec.decode(journal.slot("rollback")!!).supplements21!!
            assertNotNull(prior.events.single().undoneAtMs)
        } finally { db.close() }
    }

    @Test fun duplicateBarcodeConfirmationDoesNotOverwriteOrWriteMeals() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDb::class.java).build()
        try {
            val dao = db.foodJournal20()
            val product = FoodProduct20(
                source=FoodSource20.CUSTOM,sourceId="gtin-04006381333931",sourceRelease="local-1",
                nameEn="Synthetic original",nutrition=FoodNutrition20(FoodBasis20.PER_100_GRAMS, FoodNutrients20(95.0)),
            )
            val original = dao.putScannedFoodIfMissing21(product)
            val repeated = dao.putScannedFoodIfMissing21(product.copy(nameEn="Must not replace"))
            assertEquals(original,repeated)
            assertEquals(listOf(original),dao.readCatalogue20().custom)
            assertTrue(dao.snapshotFood20().meals.isEmpty())
        } finally { db.close() }
    }
}
