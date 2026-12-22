package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class Supplements21Test {
    private val day = "2026-12-21" // Monday
    private val card = SupplementCard21("fixture", "User fixture", "custom unit", 7.0,
        energyPerUnitKcal = 2.5, scheduleRaw = "1@540,1@720", createdAtMs = 100)
    private fun request(id:String, kind:String, units:Double?, slot:Int?=null) =
        SupplementRequest21(id, card.id, day, kind, units, slot, recordedAtMs = 200)

    @Test fun duplicateTakeAndSkipCannotConsumeTheSameOccurrenceTwice() {
        val first = request("take","TAKEN", 1.5, 540)
        val row = checkNotNull(planSupplementEvent21(card, emptyList(), first).row)
        val all = listOf(row)
        assertEquals(5.5, supplementRemaining21(card, all), 0.0)
        assertEquals(3.75, supplementEnergy21(all,day).exact!!, 0.0)
        assertEquals(SupplementResult21.ALREADY_RECORDED, planSupplementEvent21(card, all, first).result)
        assertEquals(SupplementResult21.CONFLICT, planSupplementEvent21(card, all, first.copy(units=2.0)).result)
        assertEquals(SupplementResult21.SLOT_RESOLVED,
            planSupplementEvent21(card, all, request("skip", "SKIPPED", null, 540)).result)
        val undo = checkNotNull(planSupplementUndo21(card,all,"take",300).row)
        assertEquals(7.0,supplementRemaining21(card,listOf(undo)),0.0)
        assertEquals(0.0,supplementEnergy21(listOf(undo),day).exact!!,0.0)
        assertEquals(SupplementResult21.ALREADY_RECORDED,planSupplementEvent21(card,listOf(undo),first).result)
        val skip = checkNotNull(planSupplementEvent21(card,listOf(undo),request("newskip","SKIPPED",null,540)).row)
        assertEquals(7.0,supplementRemaining21(card,listOf(undo,skip)),0.0)
        assertEquals(0.0,supplementEnergy21(listOf(undo,skip),day).exact!!,0.0)
    }

    @Test fun unknownCaloriesFreezeAndNoNegativeInventoryOrPartialUndo() {
        val unknown = card.copy(energyPerUnitKcal=null,openingUnits=0.0)
        assertEquals(SupplementResult21.INVENTORY,
            planSupplementEvent21(unknown,emptyList(),request("take","TAKEN",1.0)).result)
        val stock = checkNotNull(planSupplementEvent21(unknown,emptyList(),request("stock","STOCK",4.0)).row)
        val take = checkNotNull(planSupplementEvent21(unknown,listOf(stock),request("take","TAKEN",2.0)).row)
        assertEquals(2.0,supplementRemaining21(unknown,listOf(stock,take)),0.0)
        assertNull(supplementEnergy21(listOf(take),day).exact)
        assertEquals(1,supplementEnergy21(listOf(take),day).unknownCount)
        assertEquals(SupplementResult21.INVENTORY,planSupplementUndo21(unknown,listOf(stock,take),"stock",300).result)
        val replacement = unknown.copy(energyPerUnitKcal=9.0,label="Renamed")
        SupplementsArchive21(listOf(replacement),listOf(stock,take)).validate()
        assertNull(supplementEnergy21(listOf(take),day).exact) // old snapshot stays unknown
        assertEquals("User fixture",take.labelSnapshot)
    }

    @Test fun scheduleUsesLocalWeekdaysAndUnknownDoesNotZeroOutKnownEnergy() {
        assertEquals(listOf(540,720), supplementSlots21(card,LocalDate.parse(day)))
        assertTrue(supplementSlots21(card,LocalDate.parse(day).plusDays(1)).isEmpty())
        assertEquals(SupplementResult21.INVALID_SLOT,planSupplementEvent21(card,emptyList(),
            request("bad","SKIPPED",null,600)).result)
        val a=checkNotNull(planSupplementEvent21(card,emptyList(),request("a","TAKEN",1.0)).row)
        val unknown=checkNotNull(planSupplementEvent21(card.copy(energyPerUnitKcal=null),listOf(a),
            request("b","TAKEN",1.0)).row)
        assertEquals(2.5,supplementEnergy21(listOf(a,unknown),day).known,0.0)
        assertNull(supplementEnergy21(listOf(a,unknown),day).exact)
        assertEquals(0.0,supplementEnergy21(listOf(a,unknown),"2026-12-22").exact!!,0.0)
    }

    @Test fun mergingUsesSingleLedgerAndDoesNotInventOtherNutrients() {
        val original=dailyFood20(day, emptyList(),listOf(Entry(day=day,kcal=100,protein=10.0)))
        val known=checkNotNull(planSupplementEvent21(card,emptyList(),request("known","TAKEN",2.0)).row)
        val unknown=checkNotNull(planSupplementEvent21(card.copy(energyPerUnitKcal=null),listOf(known),
            request("unknown","TAKEN",1.0)).row)
        val merged=original.withSupplements21(listOf(known,known,unknown),day)
        assertEquals(105.0,merged.energyKcal.known,0.0)
        assertEquals(1,merged.energyKcal.unknownCount)
        assertNull(merged.energyKcal.exact)
        assertEquals(original.proteinG,merged.proteinG)
        assertEquals(original.fatG,merged.fatG)
        assertEquals(original.carbsG,merged.carbsG)
    }

    @Test fun localReminderSkipsResolvedSlotsAndQuietHours() {
        val zone=java.time.ZoneOffset.UTC
        fun epoch(s:String)=java.time.Instant.parse(s).toEpochMilli()
        val rules=listOf(SupplementSlot21(1,21*60),SupplementSlot21(1,23*60),SupplementSlot21(2,8*60))
        assertEquals(epoch("2026-12-21T21:00:00Z"), nextSupplementReminder21(rules,emptySet(),zone,
            epoch("2026-12-21T20:00:00Z"))!!)
        assertEquals(epoch("2026-12-22T08:00:00Z"), nextSupplementReminder21(
            rules, setOf("2026-12-21@1260"),zone,epoch("2026-12-21T20:00:00Z"),22*60,7*60)!!)
        assertEquals(540,parseSupplementMinute21("09:00"))
        assertNull(parseSupplementMinute21("24:00"))
    }
}
