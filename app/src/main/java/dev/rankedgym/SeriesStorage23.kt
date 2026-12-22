package dev.rankedgym

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

private const val PLAN23="plan"
private const val FREEZE23="freeze"
private fun seriesDate23(s:String):LocalDate=LocalDate.parse(s).also {
    require(it.year in 1970..9999 && it.toString()==s)
}

/** Dated active schedule, not a fresh interpretation of all weeks using today's program.
 * Freeze rows hold explicit owner intent. No derived counts or synthetic workouts are persisted. */
@Serializable
@Entity(primaryKeys=["kind","day"])
data class SeriesStateRow23(val kind:String,val day:String,val workspace:String?,val freeTarget:Int?) {
    fun checked():SeriesStateRow23=apply {
        val date=seriesDate23(day)
        when(kind) {
            PLAN23 -> {
                require(freeTarget==null || freeTarget in 1..7)
                if(workspace!=null) {
                    val w=decodeProgramWorkspace17(workspace)
                    val id=requireNotNull(w.activeId)
                    require(w.ledgers.keys==setOf(id) && w.ledgers.getValue(id).versions.size==1 &&
                        w.blocks.isEmpty() && w.rules.isEmpty() && w.swaps.isEmpty() && w.receipts.isEmpty() &&
                        w.calendars.keys==setOf(id) && w.generation==0L)
                }
            }
            FREEZE23 -> require(date==seriesMonday23(date) && workspace==null && freeTarget==null)
            else -> error("Unknown weekly series record")
        }
    }
}

/** Read-only projection of an explicitly configured old PPL schedule (for example onboarding
 * alpha14). It neither accepts migration nor writes the active program/legacy preferences.
 * A malformed plan raises rather than silently overwriting the dated goal with "no plan". */
fun readSeriesWorkspace23(prefs:android.content.SharedPreferences,book:ExerciseBook):ProgramWorkspace17? {
    if(prefs.contains(PROGRAM_WORKSPACE_KEY17)) return requireNotNull(prefs.readProgramWorkspace17())
    if(!prefs.contains("plan") && !prefs.contains("block")) return null
    return migrateProgramWorkspace17(prefs,book,"legacy-series23","Legacy plan")
}

private fun activeCalendarWire23(w:ProgramWorkspace17?):String? {
    val p=w?.active ?: return null
    // Snapshot only the active plan/calendar; never duplicate the workspace's archives or journal.
    return encodeProgramWorkspace17(ProgramWorkspace17(ledgers=mapOf(p.programId to ProgramLedger17(listOf(p))),
        activeId=p.programId, calendars=mapOf(p.programId to w.calendar(p.programId))))
}

@Serializable
data class SeriesPortable23(val format:Int=1,val rows:List<SeriesStateRow23> = emptyList()) {
    fun validate():SeriesPortable23=apply {
        require(format==1 && rows.distinctBy { it.kind to it.day }.size==rows.size)
        rows.forEach { it.checked() }
    }
}

@Dao
interface SeriesDao23 {
    @Query("SELECT * FROM SeriesStateRow23 ORDER BY day, kind") fun observeSeries23():Flow<List<SeriesStateRow23>>
    @Query("SELECT * FROM SeriesStateRow23 ORDER BY day, kind") suspend fun allSeries23():List<SeriesStateRow23>
    @Query("SELECT * FROM SeriesStateRow23 WHERE kind='plan' ORDER BY day DESC LIMIT 1")
    suspend fun latestPlan23():SeriesStateRow23?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun putSeries23(row:SeriesStateRow23)
    @Query("DELETE FROM SeriesStateRow23 WHERE day=:day AND kind='freeze'") suspend fun unfreeze23(day:String)
    @Query("DELETE FROM SeriesStateRow23") suspend fun clearSeries23()
    /** Notify on confirmed plan/cadence changes and at first adoption. Don't rewrite past dates
     * after a timezone/clock rollback. Capturing twice is idempotent. */
    @Transaction suspend fun captureSeriesPlan23(effectiveDay:LocalDate,workspace:ProgramWorkspace17?,freeTarget:Int?=null) {
        val row=SeriesStateRow23(PLAN23,effectiveDay.toString(),activeCalendarWire23(workspace),freeTarget).checked()
        val last=latestPlan23()
        if(last!=null && (effectiveDay<seriesDate23(last.day) ||
                (last.workspace==row.workspace && last.freeTarget==freeTarget))) return
        putSeries23(row)
    }
    @Transaction suspend fun freezeWeek23(week:LocalDate,today:LocalDate,frozen:Boolean) {
        require(week==seriesMonday23(week) && week<=today)
        val row=SeriesStateRow23(FREEZE23,week.toString(),null,null).checked()
        if(frozen) putSeries23(row) else unfreeze23(row.day)
    }
    @Transaction suspend fun snapshotSeries23()=SeriesPortable23(rows=allSeries23()).validate()
    @Transaction suspend fun replaceSeries23(data:SeriesPortable23) {
        data.validate(); clearSeries23()
        data.rows.forEach { putSeries23(it) }
    }
}

fun createSeriesStorage23(db:SupportSQLiteDatabase)=db.execSQL(
    "CREATE TABLE IF NOT EXISTS SeriesStateRow23 (kind TEXT NOT NULL, day TEXT NOT NULL, workspace TEXT, freeTarget INTEGER, PRIMARY KEY(kind, day))"
)

/** Supply completed diary records (or the full list: pending/trash are filtered).
 * The stored diary zone, not the current phone zone, determines a journal record's date.
 * For old unbound/manual sessions, at most one scheduled occurrence can match that date. */
fun seriesSummary23(portable:SeriesPortable23,sessions:List<Session>,today:LocalDate):SeriesSummary23 {
    val rules=mutableMapOf<LocalDate,SeriesRule23>()
    val freezes=mutableSetOf<LocalDate>()
    require(portable.format==1)
    for(row in portable.rows) {
        val date=seriesDate23(row.day)
        when(row.kind) {
            PLAN23 -> {
                require(date !in rules)
                val w=row.workspace?.let(::decodeProgramWorkspace17)
                val p=w?.active
                rules[date]=SeriesRule23(p,p?.let{w.calendar(it.programId)},row.freeTarget)
            }
            FREEZE23 -> { row.checked(); require(freezes.add(date)) }
            else -> error("Unknown weekly series record")
        }
    }
    val workouts=sessions.asSequence().filter { it.ended!=null && it.deletedAt==null }.map { s ->
        val frozen=s.programDay17()
        val occurrence=frozen?.takeIf{it.scheduled}?.let{ SeriesOccurrence23(it.programId,it.day.id,it.source) }
        SeriesWorkout23(s.id,s.rankDiaryDay(),occurrence,allowDateMatch=s.frozenProgram17==null)
    }.toList()
    return Series23.replay(rules,workouts,freezes,today)
}