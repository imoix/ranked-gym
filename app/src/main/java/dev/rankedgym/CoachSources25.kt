package dev.rankedgym

import androidx.sqlite.db.SimpleSQLiteQuery
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun HealthAccess24?.allowedCoach25():Set<CoachField25> {
    val a=this ?: return emptySet()
    if(a.available!=HealthAvailability24.AVAILABLE)return emptySet()
    return coachHealth25.filterTo(mutableSetOf()){f->
        val k=HealthKind24.valueOf(f.name)
        k.readPermission in a.grants && a.rows.any{it.kind==k.name && it.enabled && it.status=="OK"}
    }
}

/** Never syncs, requests permissions, writes to Room, emits intent or reads clipboard.
 * Only data explicitly chosen in the editor is projected into a temporary DTO. */
internal suspend fun localCoachInput25(db:GymDb,s:State,p:ProfileState14,q:CoachSelect25,
    access:HealthAccess24?):CoachInput25=withContext(Dispatchers.IO){
    val selected=q.fields
    val allowed=(access.allowedCoach25() intersect selected)
    val scopeRows=s.history.filter{it.id in q.workoutKeys && it.rankDiaryDay() in q.from..q.through}
    val ids=scopeRows.map{it.id}.toSet()
    val rows=s.sets.filter{it.session in ids}.groupBy{it.session}
    val workouts=scopeRows.map{w->
        val all=rows[w.id].orEmpty()
        val scoped=all.filter{it.muscle in q.groups}.sortedWith(compareBy({it.recorded},{it.id}))
        val sets=scoped.map{e->
            val kg=if(CoachField25.LOAD !in selected) null else {
                val typed=e.typedLoad15()
                if(typed!=null)typed.strengthKg() else e.kg.takeIf{it>0.0 && e.kind.strength && !e.assisted && e.complex16Json==null}
            }
            CoachSet25(e.muscle,
                e.movementId?.takeIf{CoachField25.EXERCISE in selected && it in byCode},
                if(CoachField25.REPS in selected)e.repCount().takeIf{it>0} else null,kg,
                if(CoachField25.NOTES in selected)e.note else null)
        }
        CoachWorkout25(w.id,w.rankDiaryDay(),sets,
            if(CoachField25.NOTES in selected && scoped.size==all.size)w.note else null)
    }
    val meals=mutableListOf<CoachMeal25>()
    if(selected.any{it in coachFood25}){
        var d=q.from
        while(!d.isAfter(q.through)){
            for(m in db.foodJournal20().mealsForDay20(d.toString()).filter{it.deletedAtMs==null}){
                meals+=CoachMeal25(d,if(CoachField25.ENERGY in selected || CoachField25.PROTEIN in selected)m.portions.map{
                    CoachPortion25(if(CoachField25.ENERGY in selected)it.macros.energyKcal else null,
                        if(CoachField25.PROTEIN in selected)it.macros.proteinG else null)
                } else emptyList())
            };d=d.plusDays(1)
        }
    }
    val health=mutableListOf<CoachFact25>()
    if(access!=null && allowed.isNotEmpty()){
        // Grant refresh, without opening Health Connect or requesting consent.
        val grants=access.provider.grants()
        for(f in allowed.filter{HealthKind24.valueOf(it.name).readPermission in grants})
            health+=readCoachHealth25(db,access.zone,q.from,q.through,f)
    }
    CoachInput25(workouts,meals,health,if(CoachField25.NAME in selected)p.profile.name else null,
        if(CoachField25.LIMITATIONS in selected)p.profile.limitations else null,
        if(CoachField25.EXERCISE in selected)workouts.flatMap{it.sets}.mapNotNull{it.catalogId}.toSet().mapNotNull{id->
            byCode[id]?.let{id to if(q.english) it.en else it.name}
        }.toMap() else emptyMap())
}

private suspend fun readCoachHealth25(db:GymDb,zone:ZoneId,from:LocalDate,to:LocalDate,f:CoachField25):List<CoachFact25>{
    if(f==CoachField25.SLEEP || f==CoachField25.STEPS){
        val result=mutableListOf<CoachFact25>()
        var day=from
        while(!day.isAfter(to)){
            db.healthImport24().day24(f.name,day.toString(),zone.id)?.value?.let{result+=CoachFact25(day,f,it)}
            day=day.plusDays(1)
        }
        return result
    }
    // Only rows from the verified, current linked batch; never select origin, IDs, or unneeded detail.
    val hr=f==CoachField25.HEART_RATE
    val col=if(hr)"r.detail" else "r.value"
    val window=if(hr)"r.endMs >= ? AND r.startMs < ?" else "r.startMs >= ? AND r.startMs < ?"
    val query="SELECT r.startMs,"+col+" FROM HealthRow24 r JOIN HealthLink24 l ON l.kind=r.kind AND l.batch=r.batch WHERE l.enabled=1 AND l.status='OK' AND r.deleted=0 AND r.historicalUnverified=0 AND r.kind=? AND "+window+" ORDER BY r.startMs,r.id"
    val low=from.atStartOfDay(zone).toInstant().toEpochMilli()
    val high=to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val result=mutableListOf<CoachFact25>()
    // One reported daily observation for pulse: average of distinct actual timestamp/value pairs.
    val pulse=mutableMapOf<LocalDate,MutableSet<Pair<Instant,Double>>>()
    db.openHelper.readableDatabase.query(SimpleSQLiteQuery(query,arrayOf(f.name,low,high))).use{c->
        while(c.moveToNext()){
            if(c.isNull(1))continue
            if(hr){
                val arr=JSONObject(c.getString(1)).optJSONArray("samples") ?: continue
                for(i in 0 until arr.length()){
                    val tuple=arr.optJSONArray(i) ?: continue
                    val time=runCatching{Instant.parse(tuple.getString(0))}.getOrNull() ?: continue
                    val day=time.atZone(zone).toLocalDate();val value=tuple.optDouble(1)
                    if(day in from..to && value.isFinite() && value>0)pulse.getOrPut(day){mutableSetOf()}.add(time to value)
                }
            }else result+=CoachFact25(Instant.ofEpochMilli(c.getLong(0)).atZone(zone).toLocalDate(),f,c.getDouble(1))
        }
    }
    for((day,points) in pulse) if(points.isNotEmpty())result+=CoachFact25(day,f,
        Math.round(points.map{it.second}.average()*10)/10.0)
    return result
}