package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RankAlgorithmTest {
    private val date = LocalDate.of(2026, 10, 15)
    private val g = Muscle.CHEST
    private fun set(id: String, ago: Int = 0, move: String = "press", kg: Double = 60.0, reps: Int = 1) =
        Work(move, date.minusDays(ago.toLong()), kg, reps, 2, mapOf(g to 1.0), eventId = id, sessionId = "s$ago")
    private fun grade(rows: List<Work>, day: LocalDate = date, p: RankPolicy13 = RankPolicy13()) =
        Ranks.calculate(rows, day, p).groups.getValue(g)

    @Test fun limitsAndExplicitReference() {
        assertNull(Ranks.calculate(listOf(set("a").copy(warmup = true)), date).body)
        for ((n, expected) in listOf(1 to 900, 2 to 960, 12 to 1260)) {
            val v = grade(listOf(set("x", reps = n).copy(reference = 100.0)))
            assertEquals(expected, v.strength)
            assertEquals(Calibration13.MANUAL, v.contributors.single().calibration)
        }
        val end = grade(listOf(set("a", reps = 13)))
        assertEquals(Calibration13.ENDURANCE, end.contributors.single().calibration)
        assertEquals(13, end.contributors.single().enduranceReps)
        assertNull(end.contributors.single().estimatedMaxKg)
        val clean = set("first")
        val flags = listOf(set("warm", kg=500.0).copy(warmup=true), set("assist",kg=500.0).copy(assisted=true),
            set("bad",kg=500.0).copy(techniqueViolation=true),set("hold",kg=500.0).copy(strengthEligible=false))
        assertEquals(600, grade(flags + clean).strength)
    }

    @Test fun contributionsAreDistinctReproducibleAndExplainable() {
        val x = set("x", move = "a").copy(reference = 100.0)
        val rows = listOf(x, x, set("y", move = "b", kg = 40.0).copy(reference = 100.0),
            set("z", move = "c", kg = 20.0).copy(reference = 100.0), x.copy(eventId="w",kg=10.0))
        val v = grade(rows)
        assertEquals(4, v.weekSets)
        assertEquals(3, v.contributors.size)
        assertEquals(listOf(.5,.3,.2), v.contributors.map { it.weight })
        assertEquals(690, v.strength)
        assertEquals(.5*v.strength+.2*v.volume+.15*v.consistency+.15*v.progress, v.weightedRaw, 1e-8)
        assertEquals(v, grade(rows.reversed()))
        assertEquals(1200, grade(listOf(set("a", ago=1), set("b",kg=120.0))).strength)
        assertEquals(600, grade(listOf(set("a", ago=1))).strength)
    }

    @Test fun independentProgressWindowsAndEquipment() {
        val early = set("base", ago=45)
        val recent = set("now", kg=90.0)
        assertEquals(2099, grade(listOf(early, recent)).progress)
        // Strong prior period and weak current: a 42-day rolling strength best cannot masquerade as recent progress.
        assertEquals(0, grade(listOf(early, set("p", ago=30,kg=120.0), recent)).progress)
        val swap = grade(listOf(early.copy(equipment="bar"), recent.copy(equipment="machine")))
        assertEquals(0, swap.progress)
        // Two implementations of one movement cannot occupy two of the three slots.
        assertEquals(1, swap.contributors.size)
    }

    @Test fun ageBoundariesAndPausedDayUnion() {
        val rows = listOf(set("a")); val start = date.plusDays(1)
        val policy = RankPolicy13(pauses = listOf(RankPause13(start,start.plusDays(9)), RankPause13(start.plusDays(5),start.plusDays(14),g)))
        assertEquals(15, grade(rows,date.plusDays(30),policy).effectiveIdle)
        assertEquals(1,grade(rows,date.plusDays(30),policy).penalty)
        for ((days,fee) in listOf(14 to 0,15 to 1,21 to 7,22 to 9,30 to 25,31 to 28,60 to 115,61 to 119)) {
            assertEquals(fee, grade(rows,date.plusDays(days.toLong())).penalty)
        }
        val before = Ranks.calculate(rows, date)
        val later = Ranks.calculate(rows,date.plusYears(2))
        assertEquals(0,later.groups.getValue(g).rp)
        assertTrue(later.groups.getValue(g).peak >= before.groups.getValue(g).rp)
        assertEquals(before, Ranks.history(rows,listOf(date,date.plusYears(2))).getValue(date))
        assertEquals(later, Ranks.history(rows,listOf(date,date.plusYears(2))).getValue(date.plusYears(2)))
        val floor = grade(rows,date.plusYears(2),RankPolicy13(floors=mapOf(g to 100)))
        assertEquals(100,floor.rp)
        assertEquals(0,grade(rows+set("return").copy(date=date.plusDays(90)),date.plusDays(90)).penalty)
    }
    @Test fun manualTargetEventIsDatedAndFullReplayEqualsIndividualReads() {
        val rows = listOf(set("x", ago=4))
        val targetDay = date.minusDays(2)
        val policy = RankPolicy13(calibrations=listOf(RankCalibration13("press",targetDay,60.0,"set"),
            RankCalibration13("press",date,null,"clear")))
        val dates = listOf(date.minusDays(4),targetDay,date)
        val snapshots = Ranks.history(rows,dates,policy)
        assertEquals(listOf(600,1500,600), dates.map { snapshots.getValue(it).groups.getValue(g).strength })
        assertEquals(snapshots[targetDay]!!.groups.getValue(g).rp,snapshots[date]!!.groups.getValue(g).peak)
        for(day in dates) assertEquals(Ranks.calculate(rows,day,policy), snapshots.getValue(day))
        assertTrue(snapshots[dates.first()]!!.groups.getValue(g).peak < snapshots[date]!!.groups.getValue(g).peak)
    }

    @Test fun recoveryKeepsOldEvidenceAndRejectsUnmeasuredLoads() {
        val rows=listOf(set("old",ago=9))
        val info=grade(rows).recoveryEstimate!!
        assertEquals(100,info.score)
        assertEquals(date.minusDays(9),info.factors.lastStimulus)
        assertEquals(0,info.factors.weeklyWorkingSets)
        assertTrue(Ranks.calculate(emptyList(),date).groups.isEmpty())
        val assisted=grade(listOf(set("a").copy(assisted=true))).recoveryEstimate!!
        assertNull(assisted.factors.knownWeeklyKgReps)
        val asContext=RankPolicy13(recoveryByDate=mapOf(date to RecoveryContext13(8,440,65)))
        assertEquals(65,grade(rows,p=asContext).recoveryEstimate!!.factors.context.selfRating)
        assertEquals(grade(rows).rp,grade(rows,p=asContext).rp)
    }

    @Test fun conflictingIdsQuarantinedAndBlankIdsPreserved() {
        val row=set("conflict")
        val conflict=row.copy(kg=90.0)
        assertNull(Ranks.calculate(listOf(row,conflict),date).body)
        assertEquals(2,grade(listOf(row.copy(eventId=""),row.copy(eventId=""))).weekSets)
        assertEquals(2119, Metrics.penalty(561))
        assertEquals(Int.MAX_VALUE, Metrics.penalty(Int.MAX_VALUE))
        assertNull(Metrics.maxKg(Double.MAX_VALUE,12))
    }

    @Test fun explicitComebackIsBoundedAndRepeatOpenAddsNothing() {
        val prior=List(12){ n -> set("old$n",ago=61,kg=100.0).copy(reference=100.0) }
        val rows=prior+set("returned",kg=73.0).copy(reference=100.0)
        val p=RankPolicy13(returnCreditPerSession=20)
        val base=grade(rows)
        val boosted=grade(rows,p=p)
        assertEquals(20,boosted.returnCredit)
        assertEquals(base.rp+20,boosted.rp)
        assertTrue(boosted.rp<=boosted.peak && boosted.rp<=boosted.ceiling)
        assertEquals(boosted,grade(rows+rows.last(),p=p))
        assertEquals(boosted.rp,grade(rows,p=p).rp)
        val other=RankPolicy13(pauses=listOf(RankPause13(date.minusDays(61),date,Muscle.LATS)))
        assertEquals(119,grade(prior,p=other).penalty)
    }
}
